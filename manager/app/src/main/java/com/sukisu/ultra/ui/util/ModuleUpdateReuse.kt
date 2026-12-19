package com.sukisu.ultra.ui.util

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.RequiresApi
import com.sukisu.ultra.data.registry.ExpectedFile
import com.sukisu.ultra.data.registry.RegistryDownloadStore
import com.sukisu.ultra.data.registry.verifyFile
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.util.module.ZipUri
import com.sukisu.ultra.ui.util.module.sanitizeVersionString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 模块页更新包的本地复用。
 *
 * 场景：更新包下载完、刷写失败（或用户没刷完就返回），包仍留在本地；再次点「更新」时
 * 旧逻辑直接重新入队下载，公共 Download 目录里就会多出一份 `xxx (1).zip`。这里在真正
 * 下载前先找一份**同一目标更新**的已下载包：找到就直接交给刷写页，不再走网络。
 *
 * 两条下载通道的复用来源不同：
 * - 带 `expected`（size + sha256）的包落在应用私有 `registry_downloads/{sha}-{size}/`，
 *   路径由期望值唯一决定，复用前重新校验大小与 SHA-256；
 * - 不带哈希的旧通道落在公共 Download 目录（Q+ 走 MediaStore，旧系统走 cache/downloads），
 *   文件名会因重名被改成 `name (1).zip`，所以按文件名匹配候选，再解析包内 module.prop，
 *   要求模块 id 与目标版本都对得上才复用。损坏/过期/别的版本的包一律跳过，回退到重新下载。
 */
object ModuleUpdateReuse {

    /**
     * 查找可复用的已下载更新包；找不到返回 null（调用方按原流程下载）。
     * 内部会做文件 IO，必须在协程里调用；本身已切到 IO 线程。
     */
    suspend fun find(
        moduleId: String,
        fileName: String,
        expected: ExpectedFile?,
        targetVersion: String,
        targetVersionCode: Long,
    ): Uri? = withContext(Dispatchers.IO) {
        runCatching {
            if (expected != null) {
                val storeRoot = File(ksuApp.filesDir, RegistryDownloadStore.DIR_NAME)
                findVerifiedRegistryFile(storeRoot, fileName, expected)?.let { Uri.fromFile(it) }
            } else {
                findUnverifiedDownload(
                    context = ksuApp,
                    moduleId = moduleId,
                    fileName = fileName,
                    targetVersion = targetVersion,
                    targetVersionCode = targetVersionCode,
                )
            }
        }.onFailure {
            Log.w("ModuleUpdateReuse", "reuse lookup failed", it)
        }.getOrNull()
    }

    /**
     * 私有 registry 目录里已有且校验通过的目标文件；校验不通过视为损坏，顺手删掉让下载重来。
     */
    internal fun findVerifiedRegistryFile(
        storeRoot: File,
        fileName: String,
        expected: ExpectedFile,
    ): File? {
        val dir = File(storeRoot, RegistryDownloadStore.dirNameFor(expected))
        val target = File(dir, RegistryDownloadStore.sanitizeFileName(fileName))
        if (!target.isFile) return null
        val valid = runCatching { verifyFile(target, expected) }.isSuccess
        if (valid) return target
        try {
            RegistryDownloadStore.delete(storeRoot, target)
        } catch (_: Exception) {
            // best-effort：删不掉损坏旧包也不影响转去重新下载
        }
        return null
    }

    private fun findUnverifiedDownload(
        context: Context,
        moduleId: String,
        fileName: String,
        targetVersion: String,
        targetVersionCode: Long,
    ): Uri? {
        val candidates = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            queryMediaStoreCandidates(context, fileName)
        } else {
            cacheDownloadCandidates(context, fileName)
        }
        for (uri in candidates) {
            val info = runCatching {
                ZipUri.withLocalFile(context, uri) { file -> ModuleProp.parseModuleProp(file) }
            }.getOrNull()
            if (matchesUpdateTarget(info, moduleId, targetVersionCode, targetVersion)) {
                return uri
            }
        }
        return null
    }

    /** Q+ 公共 Download 目录里本应用留下的候选（按修改时间新→旧）。 */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun queryMediaStoreCandidates(context: Context, desiredName: String): List<Uri> {
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.IS_PENDING,
        )
        val uris = mutableListOf<Uri>()
        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val pathCol = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                val pendingCol = cursor.getColumnIndex(MediaStore.MediaColumns.IS_PENDING)
                if (idCol < 0 || nameCol < 0 || pathCol < 0) return@use
                while (cursor.moveToNext()) {
                    if (pendingCol >= 0 && cursor.getInt(pendingCol) != 0) continue
                    val name = cursor.getString(nameCol) ?: continue
                    if (!downloadNameMatches(name, desiredName)) continue
                    val path = cursor.getString(pathCol)?.trimEnd('/') ?: continue
                    if (path != Environment.DIRECTORY_DOWNLOADS) continue
                    uris += ContentUris.withAppendedId(collection, cursor.getLong(idCol))
                }
            }
        }.onFailure {
            Log.w("ModuleUpdateReuse", "query Downloads failed", it)
        }
        return uris
    }

    /** 旧系统（< Q）的公共下载实际落在 cache/downloads，进程重启后只能按文件扫描找回。 */
    private fun cacheDownloadCandidates(context: Context, desiredName: String): List<Uri> =
        File(context.cacheDir, "downloads").listFiles()
            ?.filter { it.isFile && downloadNameMatches(it.name, desiredName) }
            ?.sortedByDescending { it.lastModified() }
            ?.map { Uri.fromFile(it) }
            .orEmpty()
}

/**
 * 候选文件名是否是 [desiredName] 或其重名变体（`name (1).zip`、`name (2).zip`…）。
 * 规则与 `DownloadDestination` 落盘时生成唯一名字的规则一致，先做同样的显示名清洗。
 */
internal fun downloadNameMatches(displayName: String, desiredName: String): Boolean {
    val desired = sanitizeDownloadDisplayName(desiredName)
    if (displayName == desired) return true
    val dot = desired.lastIndexOf('.')
    val stem = if (dot > 0) desired.substring(0, dot) else desired
    val extension = if (dot > 0) desired.substring(dot) else ""
    val numbered = Regex("^${Regex.escape(stem)} \\(\\d+\\)${Regex.escape(extension)}$")
    return numbered.matches(displayName)
}

/** 包内 module.prop 是否就是本次要更新到的那个模块版本。 */
internal fun matchesUpdateTarget(
    prop: ModulePropInfo?,
    moduleId: String,
    targetVersionCode: Long,
    targetVersion: String,
): Boolean {
    if (prop == null || prop.id != moduleId) return false
    // updateJson 带 versionCode 时按数字比（最可靠）；没带才退回版本字符串比较。
    if (targetVersionCode > 0L) return prop.versionCode == targetVersionCode
    // targetVersion 来自 updateJson，在仓库解析时已做过 sanitizeVersionString；
    // 这里对 module.prop 的原始 version 采用同一口径，避免含空格/括号等字符的版本永远匹配不上。
    if (targetVersion.isBlank()) return false
    return sanitizeVersionString(prop.version.trim()) == sanitizeVersionString(targetVersion.trim())
}