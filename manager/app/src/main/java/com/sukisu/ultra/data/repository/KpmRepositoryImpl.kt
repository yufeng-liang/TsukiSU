package com.sukisu.ultra.data.repository

import android.content.Context
import android.util.Log
import com.sukisu.ultra.data.model.KpmConfig
import com.sukisu.ultra.data.model.KpmModule
import com.sukisu.ultra.data.model.KpmOverview
import com.sukisu.ultra.ui.util.KpmRunResult
import com.sukisu.ultra.ui.util.captureKpmConfig
import com.sukisu.ultra.ui.util.clearKpmConfig
import com.sukisu.ultra.ui.util.controlKpmModule
import com.sukisu.ultra.ui.util.getKpmCommands
import com.sukisu.ultra.ui.util.getKpmConfigJson
import com.sukisu.ultra.ui.util.getKpmHelp
import com.sukisu.ultra.ui.util.getKpmModuleInfo
import com.sukisu.ultra.ui.util.installKpmModule
import com.sukisu.ultra.ui.util.listKpmModules
import com.sukisu.ultra.ui.util.listKpmModulesJson
import com.sukisu.ultra.ui.util.loadKpmModule
import com.sukisu.ultra.ui.util.readKpmKernelLog
import com.sukisu.ultra.ui.util.reloadKpmModule
import com.sukisu.ultra.ui.util.runKpmModule
import com.sukisu.ultra.ui.util.setKpmConfig
import com.sukisu.ultra.ui.util.setKpmModule
import com.sukisu.ultra.ui.util.uninstallKpmModule
import com.sukisu.ultra.ui.util.unloadKpmModule
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class KpmRepositoryImpl : KpmRepository {

    companion object {
        private const val TAG = "KpmRepository"

        /** 配置临时文件前缀 / 后缀，只清理本应用 cacheDir 下该前缀的文件。 */
        private const val CONFIG_TEMP_PREFIX = "kpm-config-"
        private const val CONFIG_TEMP_SUFFIX = ".conf"

        /**
         * 只清理存留超过该阈值的临时文件：避免删掉另一个并发 setConfig 正在写入的文件。
         * 正常路径 `finally` 会自己删；这里兜底进程被回收 / 根命令中断后遗留的陈旧文件。
         */
        private const val STALE_CONFIG_TEMP_AGE_MS = 5 * 60_000L
    }

    override suspend fun getModuleOverview(): Result<KpmOverview> = withContext(Dispatchers.IO) {
        runCatching { parseOverview(listKpmModulesJson()) }.recoverCatching { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "kpm list --json unavailable, falling back to kpm list", error)
            legacyOverview()
        }
    }

    override suspend fun getModuleInfo(moduleId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching { getKpmModuleInfo(moduleId) }
    }

    override suspend fun loadModule(path: String, args: String?): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching { if (!loadKpmModule(path, args)) throw Exception("Failed to load module") }
    }

    override suspend fun unloadModule(moduleId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching { if (!unloadKpmModule(moduleId)) throw Exception("Failed to unload module") }
    }

    override suspend fun controlModule(moduleId: String, args: String?): Result<Int> = withContext(Dispatchers.IO) {
        runCatching { controlKpmModule(moduleId, args) }
    }

    override suspend fun getModuleCommands(moduleId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching { getKpmCommands(moduleId) }
    }

    override suspend fun getModuleHelp(moduleId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching { getKpmHelp(moduleId) }
    }

    override suspend fun runModule(moduleId: String, args: String): Result<KpmRunResult> =
        withContext(Dispatchers.IO) { runCatching { runKpmModule(moduleId, args) } }

    override suspend fun readKernelLog(moduleId: String): List<String> = readKpmKernelLog(moduleId)

    override suspend fun installModule(
        context: Context,
        tempFile: File,
        moduleId: String,
        stage: String?,
        args: String?,
        load: Boolean,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (!installKpmModule(tempFile.absolutePath, moduleId, stage, args, load)) {
                throw Exception("ksud kpm install was rejected")
            }
        }
    }

    override suspend fun uninstallModule(moduleId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching { if (!uninstallKpmModule(moduleId)) throw Exception("ksud kpm uninstall was rejected") }
    }

    override suspend fun setModule(
        moduleId: String,
        enabled: Boolean?,
        stage: String?,
        args: String?,
        order: Int?,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (!setKpmModule(moduleId, enabled, stage, args, order)) {
                throw Exception("ksud kpm set was rejected")
            }
        }
    }

    override suspend fun getConfig(moduleId: String): Result<KpmConfig> = withContext(Dispatchers.IO) {
        runCatching {
            val obj = JSONObject(getKpmConfigJson(moduleId))
            KpmConfig(
                exists = obj.optBoolean("exists", false),
                size = obj.optLong("size", 0),
                content = obj.optString("content", ""),
            )
        }
    }

    override suspend fun setConfig(
        context: Context,
        moduleId: String,
        text: String,
        apply: Boolean,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(text.toByteArray(Charsets.UTF_8).size <= 64 * 1024) {
                "KPM configuration exceeds the 64 KiB limit"
            }
            cleanStaleConfigTempFiles(context.cacheDir)
            val temp = File.createTempFile(CONFIG_TEMP_PREFIX, CONFIG_TEMP_SUFFIX, context.cacheDir)
            try {
                temp.writeText(text)
                if (!setKpmConfig(moduleId, temp.absolutePath, apply)) {
                    throw Exception("ksud kpm config set was rejected")
                }
            } finally {
                temp.delete()
            }
        }
    }

    /**
     * 清理上次进程 / 根命令中断后遗留的 `kpm-config-*.conf` 临时文件。
     *
     * 范围限定本应用 cacheDir、本前缀；带年龄阈值，不碰另一个并发操作刚创建、正在写入的文件。
     * 单个文件删除失败不影响本次保存，只按陈旧残留忽略。
     */
    private fun cleanStaleConfigTempFiles(cacheDir: File) {
        val now = System.currentTimeMillis()
        runCatching {
            cacheDir.listFiles()?.forEach { file ->
                if (file.isFile &&
                    file.name.startsWith(CONFIG_TEMP_PREFIX) &&
                    file.name.endsWith(CONFIG_TEMP_SUFFIX) &&
                    now - file.lastModified() >= STALE_CONFIG_TEMP_AGE_MS
                ) {
                    file.delete()
                }
            }
        }
    }

    override suspend fun captureConfig(moduleId: String, apply: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching { if (!captureKpmConfig(moduleId, apply)) throw Exception("ksud kpm config capture was rejected") }
    }

    override suspend fun clearConfig(moduleId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching { if (!clearKpmConfig(moduleId)) throw Exception("ksud kpm config clear was rejected") }
    }

    override suspend fun reloadModule(moduleId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching { if (!reloadKpmModule(moduleId)) throw Exception("ksud kpm reload was rejected") }
    }

    private fun parseOverview(raw: String): KpmOverview {
        val obj = JSONObject(raw)
        val array = obj.optJSONArray("modules") ?: JSONArray()
        val modules = buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optString("id")
                if (id.isBlank()) continue
                add(
                    KpmModule(
                        id = id,
                        name = item.optString("name", id),
                        version = item.optString("version", ""),
                        author = item.optString("author", ""),
                        description = item.optString("description", ""),
                        args = item.optString("args", ""),
                        enabled = item.optBoolean("enabled", true),
                        installed = item.optBoolean("installed", true),
                        loaded = item.optBoolean("loaded", false),
                        hasAction = item.optBoolean("hasAction", false),
                        bootStage = item.optString("bootStage", "post-fs-data"),
                        hasConfig = item.optBoolean("hasConfig", false),
                        configSize = item.optLong("configSize", 0),
                        order = item.optInt("order", 100),
                    ),
                )
            }
        }.sortedWith(compareBy<KpmModule> { it.id.lowercase() }.thenBy { it.id })
        return KpmOverview(
            configSupported = obj.optBoolean("configSupported", false),
            host = obj.optString("host", "unknown"),
            modules = modules,
        )
    }

    private fun legacyOverview(): KpmOverview {
        val names = listKpmModules().lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .toList()
        val modules = names.mapNotNull { name ->
            try {
                parseKpmInfo(name, getKpmModuleInfo(name))
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                Log.e(TAG, "Error processing module $name", error)
                null
            }
        }.sortedWith(compareBy<KpmModule> { it.id.lowercase() }.thenBy { it.id })
        // 标记降级：结构化接口不可用，调用方需要把兼容模式提示出来，而不是当作正常数据
        return KpmOverview(configSupported = false, host = "legacy", modules = modules, degraded = true)
    }

}