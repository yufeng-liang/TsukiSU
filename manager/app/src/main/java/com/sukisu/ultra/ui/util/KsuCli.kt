@file:Suppress("RETURN_VALUE_NOT_USED")

package com.sukisu.ultra.ui.util

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Parcelable
import android.os.SystemClock
import android.provider.OpenableColumns
import android.system.Os
import android.util.Log
import com.topjohnwu.superuser.CallbackList
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.ShellUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.parcelize.Parcelize
import com.sukisu.ultra.BuildConfig
import com.sukisu.ultra.Natives
import com.sukisu.ultra.R
import com.sukisu.ultra.core.tasks.BootKernelVersion
import com.sukisu.ultra.core.tasks.ExtractImage
import com.sukisu.ultra.core.tasks.ProbeResult
import com.sukisu.ultra.core.utils.DataSourceChannel
import com.sukisu.ultra.data.modulezip.ModuleZipArchive
import com.sukisu.ultra.data.registry.DownloadVerificationException
import com.sukisu.ultra.data.registry.RegistryDownloadStore
import com.sukisu.ultra.data.registry.copyForInstall
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.navigation3.ZipType
import com.sukisu.ultra.ui.navigation3.detectFromZipStream
import com.sukisu.ultra.ui.screen.susfs.util.SuSFSConfig
import com.sukisu.ultra.ui.util.module.ZipSafety
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

/**
 * @author weishu
 * @date 2023/1/1.
 */
private const val TAG = "KsuCli"

fun getKsuDaemonPath(): String {
    return ksuApp.applicationInfo.nativeLibraryDir + File.separator + "libksud.so"
}

// Single-quote a value for safe interpolation
fun String.shellQuote(): String = "'" + replace("'", "'\\''") + "'"

data class FlashResult(val code: Int, val err: String, val showReboot: Boolean, val outputFile: File? = null) {
    constructor(result: Shell.Result, showReboot: Boolean) : this(result.code, result.err.joinToString("\n"), showReboot)
    constructor(result: Shell.Result) : this(result, result.isSuccess)
}

object KsuCli {
    private val shellLock = Any()

    @Volatile
    private var defaultShell: Shell = createRootShell()

    @Volatile
    private var globalMntShell: Shell = createRootShell(true)

    private val _rootShellGeneration = MutableStateFlow(0)

    /**
     * 共享 root shell 每次被重建时递增。
     *
     * 界面层（如 MainActivity 的 isFullFeatured）观察它来重新计算派生状态，避免 shell 重建后
     * 仍沿用失效期间的假值。正常 root 可用时不会变化。
     */
    val rootShellGeneration: StateFlow<Int> = _rootShellGeneration.asStateFlow()

    val SHELL: Shell get() = obtainRootShell(globalMnt = false)
    val GLOBAL_MNT_SHELL: Shell get() = obtainRootShell(globalMnt = true)

    internal fun obtainRootShell(globalMnt: Boolean): Shell {
        val current = if (globalMnt) globalMntShell else defaultShell
        // status >= 0：Shell 对象仍可用（root shell 或降级的非 root shell）。只有 UNKNOWN(-1)
        // 表示 libsu 已释放/进程已死，这种对象不会自愈，直接重建；非 root 场景不重试，避免 su 风暴。
        if (current.getStatus() != Shell.UNKNOWN) return current
        synchronized(shellLock) {
            val latest = if (globalMnt) globalMntShell else defaultShell
            if (latest.getStatus() != Shell.UNKNOWN) return latest
            Log.w(TAG, "root shell died (globalMnt=$globalMnt), recreating")
            val fresh = createRootShell(globalMnt)
            if (globalMnt) globalMntShell = fresh else defaultShell = fresh
            runCatching { latest.close() }
            _rootShellGeneration.value += 1
            Log.w(TAG, "root shell recreated (globalMnt=$globalMnt, isRoot=${fresh.isRoot})")
            return fresh
        }
    }
}

fun getRootShell(globalMnt: Boolean = false): Shell {
    return if (globalMnt) KsuCli.GLOBAL_MNT_SHELL else {
        KsuCli.SHELL
    }
}

inline fun <T> withNewRootShell(
    globalMnt: Boolean = false,
    block: Shell.() -> T
): T {
    return createRootShell(globalMnt).use(block)
}

fun Uri.getFileName(context: Context): String? = runCatching {
    context.contentResolver.query(
        this,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null,
    )?.use { cursor ->
        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
    }
}.getOrNull()

fun createRootShell(globalMnt: Boolean = false): Shell {
    Shell.enableVerboseLogging = BuildConfig.DEBUG
    val builder = Shell.Builder.create()
    return try {
        if (globalMnt) {
            builder.build(getKsuDaemonPath(), "debug", "su", "-g")
        } else {
            builder.build(getKsuDaemonPath(), "debug", "su")
        }
    } catch (e: Throwable) {
        Log.w(TAG, "ksu failed: ", e)
        try {
            if (globalMnt) {
                builder.build("su", "-mm")
            } else {
                builder.build("su")
            }
        } catch (e: Throwable) {
            Log.e(TAG, "su failed: ", e)
            builder.build("sh")
        }
    }
}

fun execKsud(args: String, newShell: Boolean = false, globalMnt: Boolean = false): Boolean {
    return if (newShell) {
        withNewRootShell(globalMnt = globalMnt) {
            ShellUtils.fastCmdResult(this, "${getKsuDaemonPath()} $args")
        }
    } else {
        ShellUtils.fastCmdResult(getRootShell(globalMnt), "${getKsuDaemonPath()} $args")
    }
}

suspend fun getFeatureStatus(feature: String): String = withContext(Dispatchers.IO) {
    val shell = getRootShell()
    val out = shell.newJob()
        .add("${getKsuDaemonPath()} feature check $feature").to(ArrayList<String>(), null).exec().out
    out.firstOrNull()?.trim().orEmpty()
}

suspend fun getFeaturePersistValue(feature: String): Long? = readFeatureValue("--config $feature")

// Current value in kernel
suspend fun getFeatureValue(feature: String): Long? = readFeatureValue(feature)

private suspend fun readFeatureValue(args: String): Long? = withContext(Dispatchers.IO) {
    val shell = getRootShell()
    val out = shell.newJob()
        .add("${getKsuDaemonPath()} feature get $args").to(ArrayList<String>(), null).exec().out
    val valueLine = out.firstOrNull { it.trim().startsWith("Value:") } ?: return@withContext null
    valueLine.substringAfter("Value:").trim().toLongOrNull()
}

/** 单个内核 feature 的读取结果：生效状态、内核当前值、持久化配置值。 */
data class FeatureState(
    val status: String,
    val kernelValue: Long? = null,
    val configValue: Long? = null,
)

/** `feature list` 的单行格式：[ENABLED (1)] su_compat (ID=0) [FORCED] */
private val FEATURE_LIST_LINE =
    Regex("""^\[(ENABLED|DISABLED|NOT_SUPPORTED)(?:\s*\((\d+)\))?]\s+(\S+)\s+\(ID=\d+\)(.*)$""")

private fun parseFeatureList(out: List<String>): Map<String, FeatureState> {
    val states = mutableMapOf<String, FeatureState>()
    for (line in out) {
        val match = FEATURE_LIST_LINE.find(line.trim()) ?: continue
        val state = match.groupValues[1]
        val value = match.groupValues[2]
        val name = match.groupValues[3]
        val suffix = match.groupValues[4]
        val status = when {
            suffix.contains("[FORCED]") -> "forced"
            suffix.contains("[MODULE_MANAGED]") -> "managed"
            state == "NOT_SUPPORTED" -> "unsupported"
            else -> "supported"
        }
        val kernelValue = if (state == "NOT_SUPPORTED") null else value.ifBlank { "0" }.toLongOrNull()
        states[name] = FeatureState(status = status, kernelValue = kernelValue)
    }
    return states
}

/**
 * 批量读取多个 feature 的状态。
 *
 * 以前每个 feature 都各跑一次 `feature check` 和 `feature get`，设置页 8 个 feature 就是十几次
 * root shell 往返，只能先画默认值再等结果回来改写（表现为开关「先关后开」）。这里压成两条命令：
 * `feature list` 一条进程拿全部 status 与内核值，再用一个 shell job 以 `echo @@<id>` 作分隔符
 * 批量读 `feature get --config <id>`。list 解析不出来（旧内核/旧 ksud）时退回逐个 `feature check`。
 */
suspend fun loadFeatureStates(ids: List<String>): Map<String, FeatureState> = withContext(Dispatchers.IO) {
    if (ids.isEmpty()) return@withContext emptyMap()
    val daemon = getKsuDaemonPath()
    val shell = getRootShell()
    val listed = shell.newJob()
        .add("$daemon feature list").to(ArrayList<String>(), null).exec().out
    val states = parseFeatureList(listed).toMutableMap()
    for (id in ids) {
        if (states.containsKey(id)) continue
        val status = getFeatureStatus(id)
        if (status.isNotEmpty()) states[id] = FeatureState(status)
    }
    // 一个 job 里批量读各 feature 的持久化配置值，用 @@<id> 作分隔符切段
    val script = buildString {
        append("for f in ").append(ids.joinToString(" ")).append("; do echo \"@@\$f\"; ")
        append(daemon).append(" feature get --config \$f; done")
    }
    val configOut = shell.newJob().add(script).to(ArrayList<String>(), null).exec().out
    val configs = mutableMapOf<String, Long>()
    var current: String? = null
    for (line in configOut) {
        val text = line.trim()
        if (text.startsWith("@@")) {
            current = text.removePrefix("@@")
            continue
        }
        if (!text.startsWith("Value:")) continue
        val value = text.substringAfter("Value:").trim().toLongOrNull() ?: continue
        val key = current ?: continue
        configs[key] = value
    }
    ids.mapNotNull { id -> states[id]?.let { id to it.copy(configValue = configs[id]) } }.toMap()
}

/**
 * 在当前 root shell 里跑一次 `ksud install`，把 daemon 装进 kernel 侧。
 *
 * 返回是否成功：与 [execKsud] 口径一致（进程退出码为 0 才算成功）。原先这里只打日志、
 * 把结果吞掉，调用方拿不到失败信号；现在把布尔值交出去，调用方必须显示失败原因，
 * 不能把「没装上 daemon」当成装好了。目前没有调用点（安装流程走 KernelFlashState 里的
 * 同一句命令），保留它是为了以后复用同一口径。
 */
fun install(): Boolean {
    val start = SystemClock.elapsedRealtime()
    val libadbroot = File(ksuApp.applicationInfo.nativeLibraryDir, "libadbroot.so").absolutePath
    val result = execKsud("install --libadbroot $libadbroot --data-path ${ksuApp.applicationInfo.deviceProtectedDataDir}", true)
    Log.w(TAG, "install result: $result, cost: ${SystemClock.elapsedRealtime() - start}ms")
    return result
}

/**
 * 读模块列表。
 *
 * [requireSuccess] 为真时，命令失败会直接抛异常、并且原样返回输出（不把空输出补成 `[]`）。
 * 列表页必须用这种严格模式：进程被杀后 daemon 还没起来时，宽松模式会返回空数组，
 * 页面就“成功地”显示成「没有模块」，看起来像模块全丢了。
 */
fun listModules(requireSuccess: Boolean = false): String {
    val shell = getRootShell()
    // 非 root shell 执行 module list 可能退出码为 0、输出为空。调用方会把
    // 这个空串当成「确实一个模块都没装」，然后清空列表。这里必须显式失败，
    // 让上层保留上一次的模块列表并提示 root 异常。
    if (requireSuccess) {
        check(shell.isRoot) { "root shell is not root" }
    }

    val result = shell.newJob()
        .add("${getKsuDaemonPath()} module list").to(ArrayList(), null).exec()
    if (requireSuccess) {
        check(result.isSuccess) { "ksud module list failed with code ${result.code}" }
    }
    val output = result.out.joinToString("\n")
    return if (requireSuccess) output else output.ifBlank { "[]" }
}

fun getModuleCount(): Int {
    val result = listModules()
    runCatching {
        val array = JSONArray(result)
        return array.length()
    }.getOrElse { return 0 }
}

fun getSuperuserCount(): Int {
    return Natives.getSuperuserCount()
}

fun toggleModule(id: String, enable: Boolean): Boolean {
    if (!MODULE_ID_REGEX.matches(id)) {
        Log.w(TAG, "reject unsafe module id: $id")
        return false
    }
    val quoted = id.shellQuote()
    val cmd = if (enable) {
        "module enable $quoted"
    } else {
        "module disable $quoted"
    }
    val result = execKsud(cmd, true)
    Log.i(TAG, "$cmd result: $result")
    return result
}

fun undoUninstallModule(id: String): Boolean {
    if (!MODULE_ID_REGEX.matches(id)) {
        Log.w(TAG, "reject unsafe module id: $id")
        return false
    }
    val cmd = "module undo-uninstall ${id.shellQuote()}"
    val result = execKsud(cmd, true)
    Log.i(TAG, "undo uninstall module $id result: $result")
    return result
}

fun uninstallModule(id: String): Boolean {
    if (!MODULE_ID_REGEX.matches(id)) {
        Log.w(TAG, "reject unsafe module id: $id")
        return false
    }
    val cmd = "module uninstall ${id.shellQuote()}"
    val result = execKsud(cmd, true)
    Log.i(TAG, "uninstall module $id result: $result")
    return result
}

private fun flashWithIO(
    cmd: String,
    onStdout: (String) -> Unit,
    onStderr: (String) -> Unit
): Shell.Result {

    val stdoutCallback: CallbackList<String?> = object : CallbackList<String?>() {
        override fun onAddElement(s: String?) {
            onStdout(s ?: "")
        }
    }

    val stderrCallback: CallbackList<String?> = object : CallbackList<String?>() {
        override fun onAddElement(s: String?) {
            onStderr(s ?: "")
        }
    }

    return withNewRootShell {
        newJob().add(cmd).to(stdoutCallback, stderrCallback).exec()
    }
}

fun flashModule(
    uri: Uri,
    onStdout: (String) -> Unit,
    onStderr: (String) -> Unit,
    deleteSourceOnSuccess: Boolean = false,
    /**
     * 装成功后要不要把这份 zip 留一份给上传页用。
     *
     * 不给默认值：默认值会在这里读一次设置（SharedPreferences 的磁盘 I/O），而默认参数
     * 在**每次调用**时求值、且发生在任何显式传参之前——备份恢复那条路明明传了 false，
     * 也要先白读一遍。由调用方显式决定（见 FlashUtils / KsuModuleRestorer）。
     */
    archiveSource: Boolean,
    /**
     * 来源（模块商店）声明的模块 id；非空时必须与 zip 内 module.prop 的 id 一致，
     * 否则拒绝安装（索引/下载链被换包后的最后一道闸，防装错/覆盖别的模块）。
     */
    expectedModuleId: String? = null,
): FlashResult {
    // Registry downloads live in app-private storage and carry their expected size + SHA-256;
    // the exact copy handed to ksud is re-hashed right before installing.
    val storeRoot = File(ksuApp.filesDir, RegistryDownloadStore.DIR_NAME)
    val expected = if (uri.scheme == ContentResolver.SCHEME_FILE) {
        uri.path?.let { RegistryDownloadStore.expectedFor(storeRoot, File(it)) }
    } else {
        null
    }
    val file = File.createTempFile("module-", ".zip", ksuApp.cacheDir)
    try {
        try {
            val input = ksuApp.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")
            input.use { copyForInstall(it, file, expected) }
        } catch (e: IOException) {
            Log.w("KernelSU", "module $uri not installed: ${e.message}")
            if (e is DownloadVerificationException) {
                // Corrupted or tampered after download: never keep it around for a retry.
                uri.path?.let { RegistryDownloadStore.delete(storeRoot, File(it)) }
            }
            val message = "! ${e.message ?: "Failed to read module"}"
            onStderr(message)
            return FlashResult(1, message, false)
        }
        // 结构预检：在交给 ksud 解压安装之前拦下缺少 module.prop / install.sh 等标识的无效包，
        // 避免等解压到一半才报错。AnyKernel3 内核包不走这条安装路径。
        if (!isKernelSuModuleZip(file)) {
            val invalidMessage = ksuApp.getString(R.string.module_zip_invalid_title) + "\n" +
                ksuApp.getString(R.string.module_zip_invalid_message)
            onStderr("! $invalidMessage")
            return FlashResult(1, invalidMessage, false)
        }
        // zip 条目安全：拒绝路径穿越、盘符、NUL 字节与符号链接条目（App 侧第二道防线）。
        val unsafeEntry = ZipSafety.firstUnsafeEntryReason(file)
        if (unsafeEntry != null) {
            val unsafeMessage = ksuApp.getString(R.string.module_zip_invalid_title) + "\n" +
                ksuApp.getString(R.string.module_zip_unsafe_entry, unsafeEntry)
            onStderr("! $unsafeMessage")
            return FlashResult(1, unsafeMessage, false)
        }
        // 解析 module.prop：id 必须合法；与已装同 id 版本比较，拒绝把更低版本覆盖上去。
        val prop = ModuleProp.parseModuleProp(file)
        if (prop == null || !MODULE_ID_REGEX.matches(prop.id)) {
            val invalidMessage = ksuApp.getString(R.string.module_zip_invalid_title) + "\n" +
                ksuApp.getString(R.string.module_zip_invalid_message)
            onStderr("! $invalidMessage")
            return FlashResult(1, invalidMessage, false)
        }
        if (!expectedModuleId.isNullOrEmpty() && prop.id != expectedModuleId) {
            val mismatchMessage = ksuApp.getString(
                R.string.module_zip_id_mismatch, expectedModuleId, prop.id
            )
            onStderr("! $mismatchMessage")
            return FlashResult(1, mismatchMessage, false)
        }
        val installedVersion = installedModuleVersionCode(prop.id)
        if (installedVersion != null && installedVersion > prop.versionCode) {
            val downgradeMessage = ksuApp.getString(
                R.string.module_zip_downgrade, prop.id, prop.versionCode, installedVersion
            )
            onStderr("! $downgradeMessage")
            return FlashResult(1, downgradeMessage, false)
        }
        val cmd = "module install ${file.absolutePath}"
        val result = flashWithIO("${getKsuDaemonPath()} $cmd", onStdout, onStderr)
        Log.i("KernelSU", "install module $uri result: $result")
        // 安装失败：清掉 modules_update/<id> 半成品；绝不触碰已装目录 /data/adb/modules。
        if (!result.isSuccess) cleanFailedModuleUpdate(prop.id, onStderr)
        // 先算「装完要不要重启」再归档：moduleNeedsReboot 还要读这份 zip 里的 module.prop，
        // 而下面的归档可能会把这份临时副本直接搬走。
        val needsReboot = result.isSuccess && moduleNeedsReboot(file)
        if (archiveSource && result.isSuccess) {
            // 装成功了就留一份原始包：上传页要用的正是这个字节，而用户当初挑它的那个 SAF
            // 授权已经随进程失效，事后再让他找一遍路径是不现实的。consumeSource = true 让
            // 归档把这份临时副本改名搬走（同一个 cacheDir/filesDir 分区，比再复制几十 MB 便宜）；
            // 留存是 best-effort，失败只是「上传时得手动挑」，绝不能影响这次安装的结论。
            //
            // 但失败必须说出来：跟「装完删源」一起开时，留存失败等于两头落空——原文件删了、
            // 留存也没有，用户下次上传只能凭记忆找包。静默失败让这件事无从察觉。
            val kept = ModuleZipArchive.default().store(
                file,
                consumeSource = true,
                onFailure = { e -> Log.w("KernelSU", "module zip not kept: ${e.message}") },
            )
            if (kept == null) onStdout(ksuApp.getString(R.string.module_zip_archive_failed))
        }
        if (shouldDeleteSourceAfterInstall(deleteSourceOnSuccess, result.isSuccess)) {
            val name = runCatching { uri.getFileName(ksuApp) }.getOrNull()
                ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()
            val deleted = deleteInstalledModuleZip(uri)
            // The flash screen only renders stdout, so report both outcomes there.
            onStdout(
                ksuApp.getString(
                    if (deleted) R.string.module_zip_deleted else R.string.module_zip_delete_failed,
                    name,
                )
            )
        }
        return FlashResult(result, needsReboot)
    } finally {
        file.delete()
    }
}

private val MODULE_ID_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9._-]+$")

// A hot installed module goes live without leaving the "update" flag behind
private fun moduleNeedsReboot(zip: File): Boolean {
    val id = runCatching {
        ZipFile(zip).use { archive ->
            val entry = archive.getEntry("module.prop") ?: return@use null
            archive.getInputStream(entry).bufferedReader().useLines { lines ->
                lines.map { it.trim() }.firstOrNull { it.startsWith("id=") }?.substringAfter('=')?.trim()
            }
        }
    }.getOrNull()
    if (id == null || !MODULE_ID_REGEX.matches(id)) return true
    val dir = "/data/adb/modules/$id"
    // Any failure to check counts as needing a reboot
    return !ShellUtils.fastCmdResult(getRootShell(), "[ -d $dir ] && [ ! -e $dir/update ]")
}

/** 已装同 id 模块的 versionCode；读不到或列表里没有返回 null。 */
private fun installedModuleVersionCode(id: String): Long? = runCatching {
    val array = JSONArray(listModules(requireSuccess = false))
    for (i in 0 until array.length()) {
        val obj = array.getJSONObject(i)
        if (obj.optString("id") == id) return obj.optLong("versionCode", 0L)
    }
    null
}.getOrNull()

/**
 * 安装失败后清理 `/data/adb/modules_update/<id>` 半成品目录。
 * 只清更新目录，已装模块目录 `/data/adb/modules/<id>` 不在此操作范围内；
 * 清理失败要在日志与界面可见，不静默吞掉。
 */
private fun cleanFailedModuleUpdate(id: String, onStderr: (String) -> Unit) {
    val target = "/data/adb/modules_update/${id.shellQuote()}"
    val res = flashWithIO("rm -rf $target", {}, {})
    if (res.isSuccess) {
        Log.i("KernelSU", "cleaned failed module update: $id")
    } else {
        val message = "! Failed to clean failed module update: $id"
        Log.w("KernelSU", message)
        onStderr(message)
    }
}

/**
 * 安装前预检：判断已落盘的 ZIP 是否为一个模块包。
 * 复用 [detectFromZipStream] 判定结构，仅在结果为 [ZipType.MODULE] 时返回 true；
 * AnyKernel3 内核包走独立刷写流程，不经过这里，结构损坏或缺少 module.prop / install.sh
 * 等模块标识的包一律按无效处理。
 */
internal fun isKernelSuModuleZip(file: File): Boolean = runCatching {
    FileInputStream(file).use { input ->
        ZipInputStream(input).use { detectFromZipStream(it) == ZipType.MODULE }
    }
}.getOrDefault(false)

fun runModuleAction(
    moduleId: String, onStdout: (String) -> Unit, onStderr: (String) -> Unit
): Boolean {
    if (!MODULE_ID_REGEX.matches(moduleId)) {
        Log.e(TAG, "runModuleAction: rejecting invalid module id: $moduleId")
        return false
    }
    val stdoutCallback: CallbackList<String?> = object : CallbackList<String?>() {
        override fun onAddElement(s: String?) {
            onStdout(s ?: "")
        }
    }

    val stderrCallback: CallbackList<String?> = object : CallbackList<String?>() {
        override fun onAddElement(s: String?) {
            onStderr(s ?: "")
        }
    }

    val result = withNewRootShell(true) {
        newJob().add("${getKsuDaemonPath()} module action ${moduleId.shellQuote()}")
            .to(stdoutCallback, stderrCallback).exec()
    }

    Log.i("KernelSU", "Module runAction result: $result")

    return result.isSuccess
}

/**
 * Runs a prepared one-shot script command (see ScriptCommand) in a new root shell in the
 * global mount namespace, like a module action. Returns the exit code.
 */
fun runOneshotScript(
    command: String, onStdout: (String) -> Unit, onStderr: (String) -> Unit
): Int {
    val stdoutCallback: CallbackList<String?> = object : CallbackList<String?>() {
        override fun onAddElement(s: String?) {
            onStdout(s ?: "")
        }
    }

    val stderrCallback: CallbackList<String?> = object : CallbackList<String?>() {
        override fun onAddElement(s: String?) {
            onStderr(s ?: "")
        }
    }

    val result = withNewRootShell(true) {
        newJob().add(command).to(stdoutCallback, stderrCallback).exec()
    }
    Log.i(TAG, "one-shot script exit code: ${result.code}")
    return result.code
}

/** Removes a script's extraction directory, including files the script created as root. */
fun removeAsRoot(path: String): Boolean {
    return ShellUtils.fastCmdResult(getRootShell(), "rm -rf ${path.shellQuote()}")
}

fun restoreBoot(
    onStdout: (String) -> Unit, onStderr: (String) -> Unit
): FlashResult {
    val result = flashWithIO("${getKsuDaemonPath()} boot-restore -f", onStdout, onStderr)
    return FlashResult(result)
}

fun uninstallPermanently(
    onStdout: (String) -> Unit, onStderr: (String) -> Unit
): FlashResult {
    val result = flashWithIO("${getKsuDaemonPath()} uninstall --package-name ${ksuApp.packageName}", onStdout, onStderr)
    return FlashResult(result)
}

@Parcelize
sealed class LkmSelection : Parcelable {
    @Parcelize
    data class LkmUri(val uri: Uri) : LkmSelection()

    @Parcelize
    data class KmiString(val value: String) : LkmSelection()

    @Parcelize
    data object KmiNone : LkmSelection()
}

private fun writeLkmFile(lkm: LkmSelection): File? {
    if (lkm !is LkmSelection.LkmUri) return null
    val file = File(ksuApp.cacheDir, "kernelsu-tmp-lkm.ko")
    ksuApp.contentResolver.openInputStream(lkm.uri)?.use { input ->
        file.outputStream().use { output -> input.copyTo(output) }
    }
    return file
}

private fun bootPatchFlags(
    allowShell: Boolean,
    enableAdb: Boolean,
    forceBackup: Boolean,
    blockModules: String,
): String = buildString {
    if (allowShell) append(" --allow-shell")
    if (enableAdb) append(" --enable-adbd")
    if (forceBackup) append(" --backup")
    // Names are validated in the UI before install; pass them through without
    // mutating. Drop the flag entirely (never inject) if anything slips through.
    val names = parseBlockModules(blockModules)
    if (names.isNotEmpty() && names.all(::isValidBlockModuleName)) {
        append(" --block-module ${names.joinToString(",")}")
    }
}

private fun String.shellArg(): String = "'${replace("'", "'\\''")}'"

fun installBoot(
    bootUri: Uri?,
    lkm: LkmSelection,
    ota: Boolean,
    partition: String?,
    allowShell: Boolean,
    enableAdb: Boolean,
    forceBackup: Boolean,
    blockModules: String,
    spoofRelease: String,
    spoofVersion: String,
    onStdout: (String) -> Unit,
    onStderr: (String) -> Unit,
    kpmEnabled: Boolean = false,
    kpmUndo: Boolean = false,
    kpmBoot: Uri? = null,
    outputDir: File? = null,
): FlashResult {
    if (kpmEnabled) return installBootWithKpm(
        bootUri, lkm, ota, partition, allowShell, enableAdb, forceBackup,
        blockModules, spoofRelease, spoofVersion, kpmBoot, onStdout, onStderr, kpmUndo,
    )
    val resolver = ksuApp.contentResolver

    val bootFile = bootUri?.let { uri ->
        with(resolver.openInputStream(uri)) {
            val bootFile = File(ksuApp.cacheDir, "boot.img")
            bootFile.outputStream().use { output ->
                this?.copyTo(output)
            }

            bootFile
        }
    }

    var cmd = "boot-patch"

    cmd += if (bootFile == null) {
        // no boot.img, use -f to flash
        " -f"
    } else {
        " -b ${bootFile.absolutePath.shellArg()}"
    }
    cmd += bootPatchFlags(allowShell, enableAdb, forceBackup, blockModules)

    cmd += " --spoof-release ${spoofRelease.trim().shellArg()}"
    cmd += " --spoof-version ${spoofVersion.trim().shellArg()}"

    if (ota) {
        cmd += " -u"
    }

    val lkmFile = writeLkmFile(lkm)
    if (lkmFile != null) {
        cmd += " -m ${lkmFile.absolutePath.shellArg()}"
    } else if (lkm is LkmSelection.KmiString) {
        cmd += " --kmi ${lkm.value.shellArg()}"
    }

    if (bootFile != null) {
        val downloadsDir =
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val destination = outputDir ?: downloadsDir
        cmd += " -o ${destination.absolutePath.shellArg()}"
        if (outputDir != null) cmd += " --out-name lkm-patched.img"
    }

    partition?.let { part ->
        cmd += " --partition ${part.shellArg()}"
    }

    val result = flashWithIO("${getKsuDaemonPath()} $cmd", onStdout, onStderr)
    Log.i("KernelSU", "install boot result: ${result.isSuccess}")

    bootFile?.delete()
    lkmFile?.delete()

    // if boot uri is empty, it is direct install, when success, we should show reboot button
    val showReboot = bootUri == null && result.isSuccess // we create a temporary val here, to avoid calc showReboot double
    if (showReboot) { // because we decide do not update ksud when startActivity
        install() // install ksud here
    }
     return FlashResult(result.code, result.err.joinToString("\n"), showReboot,
        outputDir?.let { File(it, "lkm-patched.img") }?.takeIf { result.isSuccess })
}

fun downloadBoot(
    url: String,
    partition: String,
    lkm: LkmSelection,
    allowShell: Boolean,
    enableAdb: Boolean,
    forceBackup: Boolean,
    blockModules: String,
    spoofRelease: String,
    spoofVersion: String,
    onStdout: (String) -> Unit,
    onStderr: (String) -> Unit,
    kpmEnabled: Boolean = false,
    kpmUndo: Boolean = false,
    kpmBoot: Uri? = null,
): FlashResult {
    val bootFile = File(ksuApp.cacheDir, "download-boot.img")
    var probedKmi: String?
    try {
        onStdout("- Downloading and extracting boot image")
        val channel = DataSourceChannel(newDownloadClient(), url)
        val magic = readMagic(channel)
        val image = ExtractImage(bootFile, onStdout)
        // Extract the KMI here while the payload is open. ZipFile closes the
        // channel it is built on, so probe on a separate channel.
        val probeChannel = DataSourceChannel(newDownloadClient(), url)
        probedKmi = probeChannel.use { probeChannel ->
            if (magic == "CrAU") {
                ExtractImage.probePayload(
                    probeChannel,
                    withKmi = lkm is LkmSelection.KmiNone,
                    onProgress = onStdout,
                ).kmi
            } else {
                ExtractImage.probe(
                    probeChannel,
                    withKmi = lkm is LkmSelection.KmiNone,
                    onProgress = onStdout,
                ).kmi
            }
        }
        if (magic == "CrAU") {
            image.consumePayload(channel, partition)
        } else {
            image.consume(channel, partition)
        }
    } catch (e: Exception) {
        bootFile.delete()
        return FlashResult(-1, e.message ?: "Download failed", false)
    }

    // init_boot/vendor_boot carry no kernel, so their KMI comes from the
    // payload's boot probe and must be passed explicitly. A remote download
    // is unrelated to this device, so ksud must not use the local kernel.
    val autoKmi = if (lkm is LkmSelection.KmiNone) {
        (probedKmi ?: BootKernelVersion.parseKmiFromBoot(bootFile))?.also {
            onStdout("- Auto detected KMI: $it")
        }
    } else {
        null
    }
    if (autoKmi == null && lkm is LkmSelection.KmiNone) {
        bootFile.delete()
        return FlashResult(-1, "Failed to determine KMI from the package", false)
    }

    if (kpmEnabled) {
        try {
            var selectedBoot = kpmBoot
            var downloadedKernelBoot: File? = null
            if (selectedBoot == null && partition != "boot") {
                downloadedKernelBoot = File.createTempFile("kpm-remote-boot-", ".img", ksuApp.cacheDir)
                val kernelChannel = DataSourceChannel(newDownloadClient(), url)
                val extractor = ExtractImage(downloadedKernelBoot, onStdout)
                if (readMagic(kernelChannel) == "CrAU") extractor.consumePayload(kernelChannel, "boot")
                else extractor.consume(kernelChannel, "boot")
                selectedBoot = Uri.fromFile(downloadedKernelBoot)
            }
            try {
                val resolvedLkm = autoKmi?.let { LkmSelection.KmiString(it) } ?: lkm
                return installBootWithKpm(Uri.fromFile(bootFile), resolvedLkm, false, partition,
                    allowShell, enableAdb, forceBackup, blockModules, spoofRelease, spoofVersion,
                    selectedBoot, onStdout, onStderr, kpmUndo)
            } finally {
                downloadedKernelBoot?.delete()
            }
        } catch (e: Exception) {
            return FlashResult(1, e.message ?: "Cannot prepare remote boot for KPM", false)
        } finally {
            bootFile.delete()
        }
    }

    var cmd = "${getKsuDaemonPath()} boot-patch -b ${bootFile.absolutePath.shellArg()}"
    cmd += bootPatchFlags(allowShell, enableAdb, forceBackup, blockModules)

    cmd += " --spoof-release ${spoofRelease.trim().shellArg()}"
    cmd += " --spoof-version ${spoofVersion.trim().shellArg()}"

    val lkmFile = writeLkmFile(lkm)
    if (lkmFile != null) {
        cmd += " -m ${lkmFile.absolutePath.shellArg()}"
    } else if (lkm is LkmSelection.KmiString) {
        cmd += " --kmi ${lkm.value.shellArg()}"
    }
    if (autoKmi != null) cmd += " --kmi ${autoKmi.shellArg()}"
    cmd += " --partition ${partition.shellArg()}"
    // ksud defaults to cwd, which is read-only in the su session; use Downloads.
    val downloadsDir =
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    cmd += " -o $downloadsDir"

    val stdoutCallback: CallbackList<String?> = object : CallbackList<String?>() {
        override fun onAddElement(s: String?) {
            onStdout(s ?: "")
        }
    }
    val stderrCallback: CallbackList<String?> = object : CallbackList<String?>() {
        override fun onAddElement(s: String?) {
            onStderr(s ?: "")
        }
    }

    val result = Shell.getShell().newJob().add(cmd).to(stdoutCallback, stderrCallback).exec()
    lkmFile?.delete()
    bootFile.delete()
    return FlashResult(result, false)
}

suspend fun probeRemoteBootPartitions(url: String): ProbeResult = withContext(Dispatchers.IO) {
    Log.d(TAG, "probe start: $url")
    val channel = DataSourceChannel(newDownloadClient(), url)
    Log.d(TAG, "probe connected, size=${channel.size()}")
    val magic = readMagic(channel)
    Log.d(TAG, "probe magic: $magic")
    // Only list the partitions here; the KMI is extracted later when the
    // payload is downloaded for patching.
    val result = if (magic == "CrAU") {
        ExtractImage.probePayload(channel, withKmi = false)
    } else {
        ExtractImage.probe(channel, withKmi = false)
    }
    Log.d(TAG, "probe partitions: ${result.partitions}")
    result
}

private fun newDownloadClient(): OkHttpClient {
    return OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()
}

private fun readMagic(channel: DataSourceChannel): String {
    val buffer = ByteBuffer.allocate(4)
    channel.read(buffer)
    channel.position(0)
    return String(buffer.array(), StandardCharsets.ISO_8859_1)
}

fun reboot(reason: String = "") {
    if (reason == "soft_reboot") {
        execKsud("soft-reboot", newShell = true, globalMnt = true)
        return
    }
    val shell = getRootShell()
    if (reason == "recovery") {
        // KEYCODE_POWER = 26, hide incorrect "Factory data reset" message
        ShellUtils.fastCmd(shell, "/system/bin/input keyevent 26")
    }
    ShellUtils.fastCmd(shell, "/system/bin/svc power reboot $reason || /system/bin/reboot $reason")
}

fun rootAvailable(): Boolean {
    val shell = getRootShell()
    return shell.isRoot
}

suspend fun getCurrentKmi(): String = withContext(Dispatchers.IO) {
    val shell = getRootShell()
    val cmd = "boot-info current-kmi"
    ShellUtils.fastCmd(shell, "${getKsuDaemonPath()} $cmd")
}

suspend fun getSupportedKmis(): List<String> = withContext(Dispatchers.IO) {
    val shell = getRootShell()
    val cmd = "boot-info supported-kmis"
    val out = shell.newJob().add("${getKsuDaemonPath()} $cmd").to(ArrayList(), null).exec().out
    out.filter { it.isNotBlank() }.map { it.trim() }
}

suspend fun isAbDevice(): Boolean = withContext(Dispatchers.IO) {
    val shell = getRootShell()
    val cmd = "boot-info is-ab-device"
    ShellUtils.fastCmd(shell, "${getKsuDaemonPath()} $cmd").trim().toBoolean()
}

suspend fun getDefaultPartition(): String = withContext(Dispatchers.IO) {
    val shell = getRootShell()
    if (shell.isRoot) {
        val cmd = "boot-info default-partition"
        ShellUtils.fastCmd(shell, "${getKsuDaemonPath()} $cmd").trim()
    } else {
        if (!Os.uname().release.contains("android12-")) "init_boot" else "boot"
    }
}

suspend fun getSlotSuffix(ota: Boolean): String = withContext(Dispatchers.IO) {
    val shell = getRootShell()
    val cmd = if (ota) {
        "boot-info slot-suffix --ota"
    } else {
        "boot-info slot-suffix"
    }
    ShellUtils.fastCmd(shell, "${getKsuDaemonPath()} $cmd").trim()
}

suspend fun getAvailablePartitions(): List<String> = withContext(Dispatchers.IO) {
    val shell = getRootShell()
    val cmd = "boot-info available-partitions"
    val out = shell.newJob().add("${getKsuDaemonPath()} $cmd").to(ArrayList(), null).exec().out
    out.filter { it.isNotBlank() }.map { it.trim() }
}

fun hasMagisk(): Boolean {
    val shell = getRootShell(true)
    val result = shell.newJob().add("which magisk").exec()
    Log.i(TAG, "has magisk: ${result.isSuccess}")
    return result.isSuccess
}

fun isSepolicyValid(rules: String?): Boolean {
    if (rules == null) {
        return true
    }
    val shell = getRootShell()
    val result =
        shell.newJob().add("${getKsuDaemonPath()} sepolicy check ${rules.shellQuote()}").to(ArrayList(), null)
            .exec()
    return result.isSuccess
}

fun getSepolicy(pkg: String): String {
    val shell = getRootShell()
    val result =
        shell.newJob().add("${getKsuDaemonPath()} profile get-sepolicy ${pkg.shellQuote()}").to(ArrayList(), null)
            .exec()
    // sepolicy 规则正文属于脚本配置，不整段打进 logcat；只留退出码与行数摘要便于排查。
    Log.i(TAG, "sepolicy read: code=${result.code}, outLines=${result.out.size}, errLines=${result.err.size}")
    return result.out.joinToString("\n")
}

fun setSepolicy(pkg: String, rules: String): Boolean {
    val shell = getRootShell()
    val result = shell.newJob().add("${getKsuDaemonPath()} profile set-sepolicy ${pkg.shellQuote()} ${rules.shellQuote()}")
        .to(ArrayList(), null).exec()
    Log.i(TAG, "set sepolicy result: ${result.code}")
    return result.isSuccess
}

fun listAppProfileTemplates(): List<String> {
    val shell = getRootShell()
    return shell.newJob().add("${getKsuDaemonPath()} profile list-templates").to(ArrayList(), null)
        .exec().out
}

fun getAppProfileTemplate(id: String): String {
    val shell = getRootShell()
    return shell.newJob().add("${getKsuDaemonPath()} profile get-template ${id.shellQuote()}")
        .to(ArrayList(), null).exec().out.joinToString("\n")
}

fun setAppProfileTemplate(id: String, template: String): Boolean {
    val shell = getRootShell()
    val cmd = """${getKsuDaemonPath()} profile set-template ${id.shellQuote()} ${template.shellQuote()}"""
    return shell.newJob().add(cmd)
        .to(ArrayList(), null).exec().isSuccess
}

fun deleteAppProfileTemplate(id: String): Boolean {
    val shell = getRootShell()
    return shell.newJob().add("${getKsuDaemonPath()} profile delete-template ${id.shellQuote()}")
        .to(ArrayList(), null).exec().isSuccess
}

fun forceStopApp(packageName: String, userId: Int? = null) {
    val shell = getRootShell()
    val userArg = userId?.let { " --user $it" } ?: ""
    val result = shell.newJob().add("am force-stop$userArg ${packageName.shellQuote()}").exec()
    Log.i(TAG, "force stop $packageName result: $result")
}

fun launchApp(packageName: String, userId: Int? = null) {
    val shell = getRootShell()
    val userArg = userId?.let { " --user $it" } ?: ""
    val result =
        shell.newJob()
            .add("cmd package resolve-activity --brief$userArg ${packageName.shellQuote()} | tail -n 1 | xargs cmd activity start-activity$userArg -n")
            .exec()
    Log.i(TAG, "launch $packageName result: $result")
}

fun restartApp(packageName: String, userId: Int? = null) {
    forceStopApp(packageName, userId)
    launchApp(packageName, userId)
}

// A single module name as accepted by ksud's --block-module parser.
private fun isValidBlockModuleName(name: String): Boolean =
    name.isNotEmpty() && name.length <= 64 &&
        name.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' }


fun parseBlockModules(input: String): List<String> =
    input.split(',').map { it.trim() }.filter { it.isNotEmpty() }

// The kernel copies the block_modules= value into a 256-byte buffer, leaving
// 255 bytes; a longer list would be silently truncated, leaving some modules
// unblocked. Reject it here too.
private const val MAX_BLOCK_MODULES_LEN = 255


fun isBlockModulesValid(input: String): Boolean {
    val names = parseBlockModules(input)
    return names.all(::isValidBlockModuleName) &&
        names.joinToString(",").length <= MAX_BLOCK_MODULES_LEN
}

// Known vendor anti-root kernel modules that `--block-module` is meant for.
internal val KNOWN_BLOCKABLE_MODULES = listOf(
    "vr", "vklp", "oplus_secure_guard", "oplus_secure_guard_new", "mkp"
)

// The module worth pre-filling on this vendor's devices; nothing for others.
private fun vendorDefaultBlockModule(): String? = when (Build.MANUFACTURER.lowercase()) {
    "oneplus" -> "oplus_secure_guard_new"
    "vivo" -> "vr"
    else -> null
}

// Return the vendor's default anti-root module if it is currently loaded on
// this device (per /proc/modules), so the install screen pre-fills only that
// one. A module other modules use is left out: blocking it keeps its users
// from loading as well, so ksuinit refuses to block it in first stage anyway.
suspend fun getLoadedBlockableModules(): List<String> = withContext(Dispatchers.IO) {
    val default = vendorDefaultBlockModule() ?: return@withContext emptyList()
    val shell = getRootShell()
    val out = shell.newJob().add("cat /proc/modules").to(ArrayList(), null).exec().out
    // <name> <size> <refcount> <used by, or "-"> <state> <address>
    val unused = out.mapNotNull { line ->
        val fields = line.trim().split(Regex("\\s+"))
        fields.getOrNull(0)?.takeIf { fields.getOrNull(3) == "-" }
    }.toHashSet()
    listOf(default).filter { it in unused }
}

private fun installBootWithKpm(
    bootUri: Uri?, lkm: LkmSelection, ota: Boolean, partition: String?,
    allowShell: Boolean, enableAdb: Boolean, forceBackup: Boolean, blockModules: String,
    spoofRelease: String, spoofVersion: String, kpmBoot: Uri?,
    onStdout: (String) -> Unit, onStderr: (String) -> Unit,
    kpmUndo: Boolean,
): FlashResult {
    fun failIfNeeded(result: FlashResult): Boolean {
        if (result.code != 0) onStderr(result.err)
        return result.code != 0
    }
    if (bootUri == null) {
        if (ota) return FlashResult(1, "Combined KPM installation to the inactive slot is not supported yet; no changes made", false)
        // Do not discover an invalid manual boot only after updating LKM.
        if (kpmBoot != null) {
            try {
                val header = ByteArray(64)
                val input = ksuApp.contentResolver.openInputStream(kpmBoot)
                    ?: error("Cannot open the selected boot.img")
                input.use { java.io.DataInputStream(it).readFully(header) }
                check(String(header, 0, 8, Charsets.US_ASCII) == "ANDROID!" &&
                    ByteBuffer.wrap(header).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(8) > 0) {
                    "Select boot.img containing a kernel, not init_boot.img"
                }
            } catch (e: Exception) {
                return FlashResult(1, e.message ?: "Cannot read manual boot.img", false)
            }
        }
        val lkmResult = installBoot(null, lkm, false, partition, allowShell, enableAdb, forceBackup,
            blockModules, spoofRelease, spoofVersion, onStdout, onStderr, kpmEnabled = false)
        if (failIfNeeded(lkmResult)) return lkmResult
        onStdout("- LKM installation completed. Starting additional KPM operation.")
        if (kpmBoot != null) onStdout("- Manual boot selected: KPM output will be exported, not flashed to the device.")
        val result = patchKpmBoot(kpmBoot, onStdout, onStderr, undo = kpmUndo)
        return result.copy(showReboot = result.code == 0 && lkmResult.showReboot)
    }
    val work = File.createTempFile("lkm-kpm-", ".dir", ksuApp.cacheDir)
    check(work.delete() && work.mkdirs()) { "Cannot create combined patch directory" }
    return try {
        if (kpmBoot == null) {
            val header = ByteArray(64)
            val count = ksuApp.contentResolver.openInputStream(bootUri)?.use { input ->
                java.io.DataInputStream(input).readFully(header)
                header.size
            } ?: 0
            check(count == header.size && String(header, 0, 8, Charsets.US_ASCII) == "ANDROID!" &&
                ByteBuffer.wrap(header).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(8) > 0) {
                "Selected image has no boot kernel. Expand manual boot selection and choose the matching boot.img."
            }
        }
        val lkmResult = installBoot(bootUri, lkm, ota, partition, allowShell, enableAdb, forceBackup,
            blockModules, spoofRelease, spoofVersion, onStdout, onStderr,
            kpmEnabled = false, outputDir = work)
        if (failIfNeeded(lkmResult)) return lkmResult
        val lkmOutput = lkmResult.outputFile ?: File(work, "lkm-patched.img")
        check(lkmOutput.isFile) { "LKM patched image was not produced" }
        check(flashWithIO("chmod 644 ${SuSFSConfig.shellQuote(lkmOutput.absolutePath)}", onStdout, onStderr).isSuccess) {
            "Cannot read LKM output"
        }
        val kpmInput = kpmBoot ?: Uri.fromFile(lkmOutput)
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        check(downloads.exists() || downloads.mkdirs()) { "Cannot create Downloads directory" }
        val finalOutput = File(downloads, "SukiSU_KPM_boot_${System.currentTimeMillis()}.img")
        val result = patchKpmBoot(kpmInput, onStdout, onStderr, finalOutput, undo = kpmUndo)
        if (kpmBoot != null || result.code != 0) {
            // A separate init_boot/vendor_boot artifact must not disappear
            // when the temporary directory is cleaned up.
            val savedLkm = File(downloads, "SukiSU_LKM_${System.currentTimeMillis()}.img")
            check(flashWithIO("chmod 644 ${SuSFSConfig.shellQuote(lkmOutput.absolutePath)}", onStdout, onStderr).isSuccess) { "Cannot export LKM output" }
            lkmOutput.copyTo(savedLkm)
            onStdout("- LKM output: ${savedLkm.absolutePath}")
        }
        result
    } catch (e: Exception) {
        val message = e.message ?: "Combined LKM/KPM operation failed"
        onStderr(message)
        FlashResult(1, message, false)
    } finally {
        removeAsRoot(work.absolutePath)
    }
}

// Extension helpers (mirror the feature helpers above). The ksud
// subcommand is `extension <get|set|check|list|...>`.
//
// All probe helpers go through withNewRootShell() rather than the
// shared KsuCli.SHELL, so callers can fan out concurrently without
// racing on a single shell's command queue (each shell accepts
// exactly one command at a time, and libsu's job output is a
// per-shell buffer).

suspend fun getExtensionStatus(extension: String): String = withContext(Dispatchers.IO) {
    val out = withNewRootShell {
        newJob()
            .add("${getKsuDaemonPath()} extension check $extension")
            .to(ArrayList<String>(), null)
            .exec()
            .out
    }
    out.firstOrNull()?.trim().orEmpty()
}

suspend fun getExtensionPersistValue(extension: String): Long? = readExtensionValue("--config $extension")

suspend fun getExtensionValue(extension: String): Long? = readExtensionValue(extension)

private suspend fun readExtensionValue(args: String): Long? = withContext(Dispatchers.IO) {
    val out = withNewRootShell {
        newJob()
            .add("${getKsuDaemonPath()} extension get $args")
            .to(ArrayList<String>(), null)
            .exec()
            .out
    }
    out.firstOrNull { it.trim().startsWith("Value:") }
        ?.substringAfter("Value:")
        ?.trim()
        ?.toLongOrNull()
}

/**
 * Pull the state of every extension in a single `ksud extension list`
 * shell call, then parse the trailing `EXTENSION_LIST_V1 ...` machine
 * block that the kernel-side CLI prints after the human-readable part.
 *
 * ABI 2+ kernels additionally emit `EXTENSION_LIST_V3` rows built from the
 * kernel's handler table. When those are present they are the whole answer:
 * they include handlers this build has no [ExtensionId] for, and they carry
 * every field, so no V1/V2 merge is needed. One shell pays the libksud.so
 * startup + root handshake + teardown cost once per refresh, and the parse
 * is linear in the number of extensions.
 */
suspend fun getExtensionOverview(): Map<String, ExtensionOverviewEntry> = withContext(Dispatchers.IO) {
    val out = withNewRootShell {
        newJob()
            .add("${getKsuDaemonPath()} extension list")
            .to(ArrayList<String>(), null)
            .exec()
            .out
    }
    parseExtensionOverview(out)
}

/**
 * Toggle a sticky extension's value through the kernel.
 *
 * The numeric id comes from the kernel's own handler table, so this works
 * for extensions this manager build has no compiled-in id for; ksud
 * resolves it through KSU_EXTENSION_ENUM before falling back to its static
 * table. Passing the id (rather than the wire name) also keeps an
 * unknown extension's name out of the shell command line.
 */
suspend fun setExtensionValue(extensionId: Int, value: Long): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
        val result = withNewRootShell {
            newJob()
                .add("${getKsuDaemonPath()} extension set $extensionId $value")
                .to(ArrayList<String>(), null)
                .exec()
        }
        check(result.isSuccess) {
            result.err.joinToString("\n").ifBlank { "extension set failed (${result.code})" }
        }
    }
}

/**
 * One row of the `ksud extension list` machine block. Field names match the
 * on-wire format exactly.
 *
 * The kernel decides what each extension can do and ksud forwards it, so the
 * capability fields ([sticky], [persistent], [perUid], [needsReboot]) are
 * read from the output instead of being derived from [ExtensionId]. They stay
 * at their defaults when the kernel predates extension ABI 1 and only the V1
 * row is available.
 */
data class ExtensionOverviewEntry(
    val name: String,
    val id: Int,
    val supported: Boolean,
    val forced: Boolean,
    val value: Long,
    val managed: Boolean,
    val sticky: Boolean,
    
    val apiVersion: Int = 0,
    
    val persistent: Boolean = false,
    
    val perUid: Boolean = false,
    
    val needsReboot: Boolean = false,
)

private val EXT_V1_LINE = Regex(
    """^EXTENSION_LIST_V1\s+name=(\S+)\s+id=(\d+)\s+supported=(\d+)\s+forced=(\d+)\s+value=(\d+)\s+managed=(\d+)\s+sticky=(\d+)\s*$"""
)

private val EXT_V2_LINE = Regex(
    """^EXTENSION_LIST_V2\s+name=(\S+)\s+id=(\d+)\s+caps=0x([0-9a-fA-F]+)\s+api=(\d+)\s+sticky=(\d+)\s+persist=(\d+)\s+per_uid=(\d+)\s+reboot=(\d+)\s*$"""
)

/**
 * ABI 2+ rows. They enumerate the kernel's handler table, so a V3 row can
 * exist for an extension this manager has never heard of. Every field is
 * present, which is why the parser returns the V3 set as-is instead of
 * merging it with V1/V2.
 */
private val EXT_V3_LINE = Regex(
    """^EXTENSION_LIST_V3\s+name=(\S+)\s+id=(\d+)\s+caps=0x([0-9a-fA-F]+)\s+api=(\d+)\s+supported=(\d+)\s+forced=(\d+)\s+value=(\d+)\s+managed=(\d+)\s+sticky=(\d+)\s+persist=(\d+)\s+per_uid=(\d+)\s+reboot=(\d+)\s*$"""
)

internal fun parseExtensionOverview(lines: List<String>): Map<String, ExtensionOverviewEntry> {
    val parsed = LinkedHashMap<String, ExtensionOverviewEntry>()
    // V2 rows travel separately so V1 keeps its frozen layout for older
    // consumers. They are merged by wire name once the block is read,
    // which also makes the parser order-independent.
    val caps = HashMap<String, ExtensionOverviewEntry>()
    val enumerated = LinkedHashMap<String, ExtensionOverviewEntry>()
    for (line in lines) {
        if (line.startsWith("EXTENSION_LIST_END")) break
        // A `EXTENSION_LIST_V1 ...` line is the first line of an
        // extension row; parse it directly. We don't gate on a
        // separate "entered the block" flag because the very first
        // V1 line is the one that starts the block.
        if (line.startsWith("EXTENSION_LIST_V1")) {
            val m = EXT_V1_LINE.matchEntire(line) ?: continue
            val entry = ExtensionOverviewEntry(
                name = m.groupValues[1],
                id = m.groupValues[2].toIntOrNull() ?: continue,
                supported = m.groupValues[3] == "1",
                forced = m.groupValues[4] == "1",
                value = m.groupValues[5].toLongOrNull() ?: 0L,
                managed = m.groupValues[6] == "1",
                sticky = m.groupValues[7] == "1",
            )
            parsed[entry.name] = entry
            continue
        }
        if (line.startsWith("EXTENSION_LIST_V2")) {
            val m = EXT_V2_LINE.matchEntire(line) ?: continue
            val name = m.groupValues[1]
            caps[name] = ExtensionOverviewEntry(
                name = name,
                id = m.groupValues[2].toIntOrNull() ?: continue,
                supported = false, // V1 owns these; only the caps fields are read
                forced = false,
                value = 0L,
                managed = false,
                sticky = m.groupValues[5] == "1",
                apiVersion = m.groupValues[4].toIntOrNull() ?: 0,
                persistent = m.groupValues[6] == "1",
                perUid = m.groupValues[7] == "1",
                needsReboot = m.groupValues[8] == "1",
            )
            continue
        }
        if (line.startsWith("EXTENSION_LIST_V3")) {
            val m = EXT_V3_LINE.matchEntire(line) ?: continue
            val entry = ExtensionOverviewEntry(
                name = m.groupValues[1],
                id = m.groupValues[2].toIntOrNull() ?: continue,
                supported = m.groupValues[5] == "1",
                forced = m.groupValues[6] == "1",
                value = m.groupValues[7].toLongOrNull() ?: 0L,
                managed = m.groupValues[8] == "1",
                sticky = m.groupValues[9] == "1",
                apiVersion = m.groupValues[4].toIntOrNull() ?: 0,
                persistent = m.groupValues[10] == "1",
                perUid = m.groupValues[11] == "1",
                needsReboot = m.groupValues[12] == "1",
            )
            enumerated[entry.name] = entry
            continue
        }
    }
    // V3 is authoritative when present: it includes handlers the static
    // enum does not know about, and it carries every field itself.
    if (enumerated.isNotEmpty()) return enumerated
    if (caps.isEmpty()) return parsed
    return parsed.mapValues { (name, entry) ->
        val v2 = caps[name] ?: return@mapValues entry
        entry.copy(
            sticky = v2.sticky,
            apiVersion = v2.apiVersion,
            persistent = v2.persistent,
            perUid = v2.perUid,
            needsReboot = v2.needsReboot,
        )
    }
}

// KPM控制
// KPM module names may contain spaces ("ABC EFG"): always pass names, paths and
// args through shellQuote, otherwise the shell splits them into multiple argv and
// ksud (clap) only takes the first token, so info/unload/control hit the wrong
// module or fail.
fun loadKpmModule(path: String, args: String? = null): Boolean {
    val shell = getRootShell()
    val cmd = "${getKsuDaemonPath()} kpm load ${SuSFSConfig.shellQuote(path)} ${SuSFSConfig.shellQuote(args ?: "")}"
    return ShellUtils.fastCmdResult(shell, cmd)
}

fun unloadKpmModule(name: String): Boolean {
    val shell = getRootShell()
    val cmd = "${getKsuDaemonPath()} kpm unload ${SuSFSConfig.shellQuote(name)}"
    return ShellUtils.fastCmdResult(shell, cmd)
}

fun getKpmModuleCount(): Int {
    val shell = getRootShell()
    val cmd = "${getKsuDaemonPath()} kpm num"
    val result = ShellUtils.fastCmd(shell, cmd)
    return result.trim().toIntOrNull() ?: 0
}

fun runCmd(shell: Shell, cmd: String): String {
    return shell.newJob()
        .add(cmd)
        .to(mutableListOf<String>(), null)
        .exec().out
        .joinToString("\n")
}

/**
 * 同 [runCmd]，但把 stderr 也拼进结果。
 *
 * ksud 失败时把原因写在 stderr（内核 errno、找不到包名、扩展不支持等），
 * 只留 stdout 上层就只剩一句「ksud command failed」，没法判断该重试还是该放弃。
 */
fun runCmdWithErr(shell: Shell, cmd: String): String {
    val out = mutableListOf<String>()
    val err = mutableListOf<String>()
    shell.newJob()
        .add(cmd)
        .to(out, err)
        .exec()
    return (out + err).filter { it.isNotBlank() }.joinToString("\n")
}

suspend fun streamFile(path: String): List<String> = withContext(Dispatchers.IO) {
    val shell = getRootShell()
    val outLines = mutableListOf<String>()

    val stdoutCallback: CallbackList<String?> = object : CallbackList<String?>() {
        override fun onAddElement(s: String?) {
            if (s != null) outLines.add(s)
        }
    }

    val stderrCallback: CallbackList<String?> = object : CallbackList<String?>() {
        override fun onAddElement(s: String?) {
            // ignore stderr for now
        }
    }

    shell.newJob().add("cat ${path.shellQuote()} || true").to(stdoutCallback, stderrCallback).exec()
    outLines
}

fun listKpmModules(): String {
    return listKpmModules(getRootShell().newJob().add("${getKsuDaemonPath()} kpm list"))
}

internal fun listKpmModules(job: Shell.Job): String {
    val result = job.to(ArrayList(), ArrayList()).exec()
    check(result.isSuccess) {
        result.err.joinToString("\n").ifBlank { "KPM list failed (${result.code})" }
    }
    // ksud can report a kernel error on stdout while exiting successfully.
    check(result.out.none { it.trimStart().startsWith("Failed to get kpm list:") }) {
        result.out.joinToString("\n")
    }
    return result.out.joinToString("\n").trim()
}

fun getKpmModuleInfo(name: String): String {
    val shell = getRootShell()
    val cmd = "${getKsuDaemonPath()} kpm info ${SuSFSConfig.shellQuote(name)}"
    return try {
        runCmd(shell, cmd).trim()
    } catch (e: Exception) {
        Log.e(TAG, "Failed to get KPM module info: $name", e)
        ""
    }
}

fun controlKpmModule(name: String, args: String? = null): Int {
    val shell = getRootShell()
    val cmd = "${getKsuDaemonPath()} kpm control ${SuSFSConfig.shellQuote(name)} ${SuSFSConfig.shellQuote(args ?: "")}"
    val result = runCmd(shell, cmd)
    return result.trim().toIntOrNull() ?: -1
}

data class KpmRunResult(
    val code: Int,
    val output: String,
    val error: String,
)

/** 读取模块导出的命令清单（kcmd 名字 + usage），一行一条。 */
fun getKpmCommands(name: String): String {
    val shell = getRootShell()
    val cmd = "${getKsuDaemonPath()} kpm commands ${SuSFSConfig.shellQuote(name)}"
    return runCmd(shell, cmd).trim()
}

/** 读取模块整体帮助文本。 */
fun getKpmHelp(name: String): String {
    val shell = getRootShell()
    val cmd = "${getKsuDaemonPath()} kpm help ${SuSFSConfig.shellQuote(name)}"
    return runCmd(shell, cmd).trim()
}

/** 执行模块里的命令；`--json` 让 ksud 在最后一行输出 {code,output}。 */
fun runKpmModule(name: String, args: String): KpmRunResult {
    val shell = getRootShell()
    val cmd = "${getKsuDaemonPath()} kpm run --json ${SuSFSConfig.shellQuote(name)} " +
            SuSFSConfig.shellQuote(args)
    val result = shell.newJob().add(cmd).to(ArrayList(), ArrayList()).exec()
    val stdout = result.out.joinToString("\n").trim()
    val jsonLine = stdout.lineSequence().lastOrNull { it.trimStart().startsWith("{") }
    if (jsonLine != null) {
        runCatching {
            val obj = JSONObject(jsonLine)
            return KpmRunResult(
                code = obj.optInt("code", -1),
                output = obj.optString("output", ""),
                error = result.err.joinToString("\n"),
            )
        }
    }
    return KpmRunResult(
        code = result.code,
        output = stdout,
        error = result.err.joinToString("\n"),
    )
}

/** 抓 dmesg 里与该模块相关的内核日志尾部，供执行期间实时显示。 */
suspend fun readKpmKernelLog(moduleId: String): List<String> = withContext(Dispatchers.IO) {
    runCatching {
        val shell = getRootShell()
        val output = runCmd(shell, "dmesg | tail -n 120")
        output.lineSequence()
            .filter { it.contains(moduleId, ignoreCase = true) || it.contains("kpm", ignoreCase = true) }
            .toList()
            .takeLast(40)
    }.getOrDefault(emptyList())
}

fun getKpmVersion(): String {
    val shell = getRootShell()
    val cmd = "${getKsuDaemonPath()} kpm version"
    val result = ShellUtils.fastCmd(shell, cmd)
    return result.trim()
}

/** Which host is currently serving the KPM ABI. */
enum class KpmHost {
    /** kpimg is embedded in the boot kernel: the boot image has the KPM patch. */
    BootImage,

    /** A separately loaded kpm.ko serves KPM; the boot image has no KPM patch. */
    Module,

    /** No KPM host is reachable. */
    None,

    /** A host cannot report its identity, or the probe failed. */
    Unknown,
}

suspend fun getKpmHost(): KpmHost = withContext(Dispatchers.IO) {
    val result = getRootShell().newJob()
        .add("${getKsuDaemonPath()} kpm host")
        .to(ArrayList<String>(), null)
        .exec()
    if (!result.isSuccess) {
        KpmHost.Unknown
    } else {
        when (result.out.lastOrNull { it.isNotBlank() }?.trim()) {
            "boot" -> KpmHost.BootImage
            "module" -> KpmHost.Module
            "none" -> KpmHost.None
            else -> KpmHost.Unknown
        }
    }
}

fun listKpmModulesJson(): String {
    val shell = getRootShell()
    val cmd = "${getKsuDaemonPath()} kpm list --json"
    return runCmd(shell, cmd).trim()
}

fun installKpmModule(
    path: String,
    id: String,
    stage: String?,
    args: String?,
    load: Boolean,
): Boolean {
    val cmd = buildString {
        append("${getKsuDaemonPath()} kpm install")
        if (!stage.isNullOrBlank()) append(" --stage ${SuSFSConfig.shellQuote(stage)}")
        // 空串是合法参数，用于清掉旧的 load args，不能按 null 处理。
        if (args != null) append(" --args ${SuSFSConfig.shellQuote(args)}")
        if (load) append(" --load")
        append(" --id ${SuSFSConfig.shellQuote(id)}")
        append(" -- ${SuSFSConfig.shellQuote(path)}")
    }
    return ShellUtils.fastCmdResult(getRootShell(), cmd)
}

fun uninstallKpmModule(id: String): Boolean {
    val cmd = "${getKsuDaemonPath()} kpm uninstall -- ${SuSFSConfig.shellQuote(id)}"
    return ShellUtils.fastCmdResult(getRootShell(), cmd)
}

fun setKpmModule(
    id: String,
    enabled: Boolean?,
    stage: String?,
    args: String?,
    order: Int?,
): Boolean {
    val cmd = buildString {
        append("${getKsuDaemonPath()} kpm set")
        enabled?.let { append(" --enabled $it") }
        if (!stage.isNullOrBlank()) append(" --stage ${SuSFSConfig.shellQuote(stage)}")
        args?.let { append(" --args ${SuSFSConfig.shellQuote(it)}") }
        order?.let { append(" --order $it") }
        append(" -- ${SuSFSConfig.shellQuote(id)}")
    }
    return ShellUtils.fastCmdResult(getRootShell(), cmd)
}

fun getKpmConfigJson(id: String): String {
    val cmd = "${getKsuDaemonPath()} kpm config get ${SuSFSConfig.shellQuote(id)} --json"
    return runCmd(getRootShell(), cmd).trim()
}

fun setKpmConfig(id: String, file: String, apply: Boolean): Boolean {
    val cmd = buildString {
        append("${getKsuDaemonPath()} kpm config set ${SuSFSConfig.shellQuote(id)}")
        append(" --file ${SuSFSConfig.shellQuote(file)}")
        if (apply) append(" --apply")
    }
    return ShellUtils.fastCmdResult(getRootShell(), cmd)
}

fun captureKpmConfig(id: String, apply: Boolean): Boolean {
    val cmd = buildString {
        append("${getKsuDaemonPath()} kpm config capture ${SuSFSConfig.shellQuote(id)}")
        if (apply) append(" --apply")
    }
    return ShellUtils.fastCmdResult(getRootShell(), cmd)
}

fun clearKpmConfig(id: String): Boolean {
    val cmd = "${getKsuDaemonPath()} kpm config clear ${SuSFSConfig.shellQuote(id)}"
    return ShellUtils.fastCmdResult(getRootShell(), cmd)
}

fun reloadKpmModule(id: String): Boolean {
    val cmd = "${getKsuDaemonPath()} kpm reload ${SuSFSConfig.shellQuote(id)}"
    return ShellUtils.fastCmdResult(getRootShell(), cmd)
}

fun getSuSFSStatus(): String {
    val shell = getRootShell()
    return ShellUtils.fastCmd(shell, "${getKsuDaemonPath()} susfs status").trim()
}

fun getSuSFSVersion(): String {
    val shell = getRootShell()
    val result = ShellUtils.fastCmd(shell, "${getKsuDaemonPath()} susfs version")
    return result
}

fun getSuSFSVariant(): String {
    val shell = getRootShell()
    return ShellUtils.fastCmd(shell, "${getKsuDaemonPath()} susfs variant").trim()
}

fun getSuSFSImplementation(): String {
    val shell = getRootShell()
    return ShellUtils.fastCmd(shell, "${getKsuDaemonPath()} susfs implementation").trim()
}

fun getSuSFSFeatures(): String {
    val shell = getRootShell()
    val cmd = "${getKsuDaemonPath()} susfs features"
    return runCmd(shell, cmd)
}

fun spoofKernelUname(release: String, version: String): Boolean {
    fun shellQuote(value: String): String = "'${value.replace("'", "'\\''")}'"

    val shell = getRootShell()
    val cmd = "${getKsuDaemonPath()} kernel spoof-uname --release ${shellQuote(release)} --version ${shellQuote(version)}"
    val result = ShellUtils.fastCmdResult(shell, cmd)
    Log.i(TAG, "kernel spoof-uname result: $result")
    return result
}

fun spoofCpu(
    cpu: Int,
    midr: String,
    bogomips: Int,
    hwcap: String,
    hwcap2: String,
): Boolean {
    val shell = getRootShell()
    fun shellQuote(value: String): String = "'${value.replace("'", "'\\''")}'"
    val cmd = buildString {
        append("${getKsuDaemonPath()} kernel spoof-cpu")
        append(" --cpu $cpu")
        append(" --midr ${shellQuote(midr)}")
        if (bogomips > 0) append(" --bogomips $bogomips")
        if (hwcap.isNotBlank()) append(" --hwcap ${shellQuote(hwcap)}")
        if (hwcap2.isNotBlank()) append(" --hwcap2 ${shellQuote(hwcap2)}")
    }
    val result = ShellUtils.fastCmdResult(shell, cmd)
    Log.i(TAG, "kernel spoof-cpu result: $result")
    return result
}

fun addUmountPath(path: String, flags: Int): Boolean {
    val shell = getRootShell()
    val flagsArg = if (flags >= 0) "--flags $flags" else ""
    val cmd = "${getKsuDaemonPath()} umount add ${path.ksuShellQuote()} $flagsArg"
    val result = ShellUtils.fastCmdResult(shell, cmd)
    Log.i(TAG, "add umount path $path result: $result")
    return result
}

fun removeUmountPath(path: String): Boolean {
    val shell = getRootShell()
    val cmd = "${getKsuDaemonPath()} umount remove ${path.ksuShellQuote()}"
    val result = ShellUtils.fastCmdResult(shell, cmd)
    Log.i(TAG, "remove umount path $path result: $result")
    return result
}


private fun String.ksuShellQuote(): String = "'" + replace("'", "'\\''") + "'"

fun listUmountPaths(): String {
    val shell = getRootShell()
    val cmd = "${getKsuDaemonPath()} umount list"
    return try {
        runCmd(shell, cmd).trim()
    } catch (e: Exception) {
        Log.e(TAG, "Failed to list umount paths", e)
        ""
    }
}

fun clearCustomUmountPaths(): Boolean {
    val shell = getRootShell()
    val cmd = "${getKsuDaemonPath()} umount clear-custom"
    val result = ShellUtils.fastCmdResult(shell, cmd)
    Log.i(TAG, "clear custom umount paths result: $result")
    return result
}

fun saveUmountConfig(): Boolean {
    val shell = getRootShell()
    val cmd = "${getKsuDaemonPath()} umount save"
    val result = ShellUtils.fastCmdResult(shell, cmd)
    Log.i(TAG, "save umount config result: $result")
    return result
}

fun applyUmountConfigToKernel(): Boolean {
    val shell = getRootShell()
    val cmd = "${getKsuDaemonPath()} umount apply"
    val result = ShellUtils.fastCmdResult(shell, cmd)
    Log.i(TAG, "apply umount config to kernel result: $result")
    return result
}

data class BootConfig(
    val allowShell: Boolean = false,
    val spoofRelease: String = "",
    val spoofVersion: String = "",
)

// 读取镜像中的 ksu_config 参数
suspend fun getBootConfig(): BootConfig = withContext(Dispatchers.IO) {
    val shell = getRootShell()
    val cmd = "${getKsuDaemonPath()} boot-info read-config"
    val out = shell.newJob().add(cmd).to(ArrayList(), null).exec().out

    var allowShell = false
    var spoofRelease = ""
    var spoofVersion = ""

    for (line in out) {
        when {
            line.startsWith("allow_shell=") -> allowShell = line.substringAfter("=").trim() == "1"
            line.startsWith("spoof_release=") -> {
                spoofRelease = parseQuotedValue(line.substringAfter("spoof_release="))
            }
            line.startsWith("spoof_version=") -> {
                spoofVersion = parseQuotedValue(line.substringAfter("spoof_version="))
            }
        }
    }

    BootConfig(allowShell, spoofRelease, spoofVersion)
}

private fun parseQuotedValue(value: String): String {
    val trimmed = value.trim()
    val inner = when {
        trimmed.length >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"") ->
            trimmed.substring(1, trimmed.length - 1)
        trimmed.length >= 2 && trimmed.startsWith("'") && trimmed.endsWith("'") ->
            trimmed.substring(1, trimmed.length - 1)
        else -> trimmed
    }
    // ksud boot-patch escapes '"' and '\' inside quoted values; undo it here
    if ('\\' !in inner) return inner
    val sb = StringBuilder(inner.length)
    var i = 0
    while (i < inner.length) {
        val c = inner[i]
        if (c == '\\' && i + 1 < inner.length && (inner[i + 1] == '"' || inner[i + 1] == '\\')) {
            sb.append(inner[i + 1])
            i += 2
        } else {
            sb.append(c)
            i += 1
        }
    }
    return sb.toString()
}

data class DynamicManagerEntry(val packageName: String, val certSize: Int, val hash: String, val uid: Int)
data class DynamicManagerState(val enabled: Boolean, val entries: List<DynamicManagerEntry>)
data class DynamicManagerSignature(val certSize: Int, val hash: String)

/** 内核扩展 op，与 uapi/manager.h 的 KSU_MANAGER_* 对齐。 */
private const val DM_OP_GET = 0
private const val DM_OP_ADD = 1
private const val DM_OP_REMOVE = 2
private const val DM_OP_SET_ENABLED = 3

/**
 * 直接调用内核的动态管理器扩展。
 *
 * 设备上的 ksud 可能没有 `manager` 子命令（老版本），只有这条原生通道能保证功能可用。
 * 返回 null 表示原生调用不可用（库没加载 / 内核没有该扩展 / 解析失败）。
 */
private fun nativeDynamicManagerCall(
    op: Int,
    enabled: Boolean = false,
    packageName: String? = null,
    certSize: Int = 0,
    appid: Int = 0,
    hash: String? = null,
): Pair<Int, List<String>>? {
    val raw = runCatching {
        Natives.dynamicManagerCall(op, enabled, packageName, certSize, appid, hash)
    }.onFailure { android.util.Log.w("PkgRenameDM", "native op=$op 抛异常", it) }
        .getOrNull() ?: return null.also { android.util.Log.w("PkgRenameDM", "native op=$op 返回 null") }
    val lines = raw.split('\n')
    val rc = lines.firstOrNull()?.removePrefix("rc:")?.toIntOrNull()
    if (rc != 0) {
        android.util.Log.w("PkgRenameDM", "op=$op pkg=$packageName uid=$appid rc=$rc raw=${raw.take(200)}")
    }
    if (rc == null) return null
    return rc to lines.drop(1)
}

private fun parseDynamicManagerState(lines: List<String>): DynamicManagerState {
    val enabled = lines.firstOrNull { it.startsWith("enabled:") }?.substringAfter(':')?.trim() == "1"
    val entries = lines.filter { it.isNotBlank() && !it.startsWith("enabled:") }.mapNotNull { line ->
        val fields = line.split('\t')
        if (fields.size < 4) return@mapNotNull null
        DynamicManagerEntry(
            packageName = fields[0],
            certSize = fields[1].toIntOrNull() ?: return@mapNotNull null,
            hash = fields[2],
            uid = fields[3].toIntOrNull() ?: return@mapNotNull null,
        )
    }
    return DynamicManagerState(enabled, entries)
}

/** 用 root 查目标包的 appid（uid % 100000）：原生 ADD 需要调用方给出 uid。 */
private suspend fun lookupAppId(packageName: String): Int? = withContext(Dispatchers.IO) {
    // 设备上 su 环境里的 PATH 未必含 stat/grep，所以一律走 /system/bin 绝对路径；
    // 再退一步直接读系统维护的 packages.list（内核自己也是从这份文件查 uid 的）。
    val shell = getRootShell()
    val dataDir = "/data/data/" + packageName
    val viaStat = runCmdWithErr(shell, "/system/bin/stat -c %u " + dataDir.ksudShellArg())
    val viaList = if (viaStat.trim().toIntOrNull() == null) {
        val grepPattern = ("^" + packageName + " ").ksudShellArg()
        runCmdWithErr(shell, "/system/bin/grep -m1 $grepPattern /data/system/packages.list")
    } else {
        ""
    }
    if (viaStat.trim().toIntOrNull() == null && viaList.isBlank()) {
        android.util.Log.w("PkgRenameDM", "查不到 " + packageName + " 的 appid：" + viaStat.take(160))
    }
    val fromStat = viaStat.trim().toIntOrNull()
    val fromList = viaList.lineSequence()
        .map { it.trim() }
        .firstOrNull { it.startsWith(packageName + " ") }
        ?.split(' ')
        ?.getOrNull(1)
        ?.toIntOrNull()
    // 普通应用（含分身）的 uid 落在 10000..99999；stat 读错、读到系统进程或残片时宁可当查不到，
    // 也不要把垃圾 appid 送进内核（内核只校验「不是 KSU_INVALID_APPID」）。
    (fromStat ?: fromList)?.takeIf { it in 10000..99999 }?.let { it % 100000 }
}

private suspend fun runDynamicManagerCommand(vararg args: String): String = withContext(Dispatchers.IO) {
    val command = "${getKsuDaemonPath()} " + args.joinToString(" ") { it.ksudShellArg() }
    val output = runCmdWithErr(getRootShell(), "$command; printf '\\n__KSUD_EXIT_CODE__:%s' $? ")
    // runCmdWithErr 把 stderr 拼在 stdout 之后，退出码标记因此不在末尾，不能锚定 $ 匹配
    val marker = Regex("__KSUD_EXIT_CODE__:(\\d+)").find(output)
        ?: error("ksud 没有返回退出码，输出：" + output.takeLast(300))
    if (marker.groupValues[1] != "0") {
        val detail = output.substringBefore(marker.value).trim()
        error(detail.ifBlank { "ksud 执行失败（退出码 " + marker.groupValues[1] + "）" })
    }
    output.substringBefore(marker.value)
}

private fun String.ksudShellArg(): String = "'${replace("'", "'\\''")}'"

private const val DM_STATE_FILE = "/data/adb/ksu/.dynamic_managers"

/** 内核 struct ksu_manager_entry 的对齐后大小：4 + 4 + 128 + 65 = 201，按 4 字节对齐补到 204。 */
private const val DM_ENTRY_SIZE = 204

/** 写盘串行化：并发写同一份状态会产生前后半段来自不同快照的错文件。 */
private val dmPersistLock = Mutex()

/**
 * 内核明确表示「这个通道不支持 / 调用者不是管理器」时才退回 ksud。
 *
 * 其它错误码（-EINVAL 参数不合法、-ENOSPC 表满 16 条、-ENOMEM）说明请求本身有问题，
 * 退回 ksud 只会把它掩盖成「ksud 执行失败（退出码 2）」，真实原因被丢掉。
 */
private fun Int.dmMayFallbackToKsud(): Boolean = this == -1 || this == -38 || this == -95

/**
 * 把内存里的动态管理器状态写回 [/data/adb/ksu/.dynamic_managers]。
 *
 * 内核的 ksu_dynamic_manager_set 只改内存、从不落盘（kernel/ 里对该文件只有 O_RDONLY 的读），
 * 写盘原本是 ksud 的 `manager` 子命令干的活；设备上的老 ksud 没有这个子命令，
 * 所以登记完必须由 App 自己按 struct dynamic_manager_state 的布局写一次，否则重启后条目消失。
 */
private suspend fun persistDynamicManagers(): Boolean = dmPersistLock.withLock {
    withContext(Dispatchers.IO) {
        val state = runCatching { getDynamicManagers() }.getOrNull() ?: return@withContext false
        val blob = encodeDynamicManagerState(state)
        val app = com.sukisu.ultra.ksuApp
        // 缓存目录里的临时文件名带随机后缀：两次写盘撞同一个文件会写出
        // 「前半 A 快照、后半 B 快照」的错文件，长度对但内容错
        val source = java.io.File(
            app.cacheDir,
            "dynamic_managers." + java.util.UUID.randomUUID() + ".bin",
        )
        val staged = DM_STATE_FILE + ".tmp"
        try {
            source.writeBytes(blob)
            // 先 cp 成目标目录下的 .tmp（cp 会让新文件拿到 /data/adb/ksu 的 SELinux 上下文，
            // 直接 mv 过去会留着 app_data_file 上下文，内核可能读不到），
            // 再 sync 落盘、最后同目录 mv 覆盖 —— 覆盖这一步是原子的。
            val cmd = "/system/bin/cp " + source.absolutePath.ksudShellArg() + " " + staged +
                " && /system/bin/chmod 600 " + staged +
                " && /system/bin/sync" +
                " && /system/bin/mv -f " + staged + " " + DM_STATE_FILE +
                " && /system/bin/stat -c %s " + DM_STATE_FILE
            val written = runCmdWithErr(getRootShell(), cmd).trim().toIntOrNull()
            if (written != blob.size) {
                android.util.Log.w(
                    "PkgRenameDM",
                    "状态文件写盘失败，期望 ${blob.size} 字节，实际 " + written,
                )
                return@withContext false
            }
            true
        } finally {
            source.delete()
            // 失败时把目标目录里的半成品也清掉，别留一个内核下次读盘会撞上的 .tmp
            runCatching {
                runCmdWithErr(getRootShell(), "/system/bin/rm -f " + staged)
            }
        }
    }
}

/**
 * 按 struct dynamic_manager_state 打包：magic("DKSM") / version / enabled / count / entries[16]。
 * 固定写满 16 条，内核读盘时按定长 struct 一次读完，尾巴必须补零。
 */
private fun encodeDynamicManagerState(state: DynamicManagerState): ByteArray {
    val out = java.nio.ByteBuffer.allocate(16 + DM_ENTRY_SIZE * 16)
        .order(java.nio.ByteOrder.LITTLE_ENDIAN)
    out.putInt(0x4d534b44) // 内核里的 DYNAMIC_MANAGER_MAGIC
    out.putInt(1) // DYNAMIC_MANAGER_VERSION
    out.putInt(if (state.enabled) 1 else 0)
    out.putInt(state.entries.size.coerceAtMost(16))
    state.entries.take(16).forEach { entry ->
        out.putInt(entry.certSize)
        out.putInt(entry.uid)
        putFixedAscii(out, entry.packageName, 128)
        putFixedAscii(out, entry.hash, 65)
        out.put(ByteArray(3)) // 结构体 4 字节对齐的填充
    }
    return out.array()
}

/** 写定长字符串，超出截断、不足补零；末尾至少留一个 0 给内核的 strnlen。 */
private fun putFixedAscii(out: java.nio.ByteBuffer, value: String, size: Int) {
    val bytes = value.toByteArray(Charsets.UTF_8)
    val n = bytes.size.coerceAtMost(size - 1)
    out.put(bytes, 0, n)
    out.put(ByteArray(size - n))
}
/**
 * 目标包是否真的装在了设备上。
 *
 * 读 /data/system/packages.list（root），不受 Android 11 起的包可见性限制；
 * 换包名恢复流程用它判断「安装器被取消」与「装上但没登记」这两种情况。
 */
suspend fun isPackageInstalled(packageName: String): Boolean = lookupAppId(packageName) != null

suspend fun getDynamicManagers(): DynamicManagerState {
    nativeDynamicManagerCall(DM_OP_GET)?.let { (rc, lines) ->
        if (rc == 0) return parseDynamicManagerState(lines)
    }
    val lines = runDynamicManagerCommand("manager", "list").lines()
    val enabled = lines.firstOrNull { it.startsWith("enabled:") }
        ?.substringAfter(':')?.trim()?.toBooleanStrictOrNull() ?: false
    // 不按位置丢首行：多印一行警告就会连第一条真实条目一起丢掉。
    val entries = lines.filter { it.isNotBlank() && !it.startsWith("enabled:") }.mapNotNull { line ->
        val fields = line.split('\t')
        if (fields.size < 4) return@mapNotNull null
        DynamicManagerEntry(
            packageName = fields[0],
            certSize = fields[1].toIntOrNull() ?: return@mapNotNull null,
            hash = fields[2],
            uid = fields[3].toIntOrNull() ?: return@mapNotNull null,
        )
    }
    return DynamicManagerState(enabled, entries)
}

/** 返回值表示状态是否真的落到 /data/adb/ksu/.dynamic_managers（否则重启后开关会弹回去）。 */
suspend fun setDynamicManagersEnabled(enabled: Boolean): Boolean {
    val native = nativeDynamicManagerCall(DM_OP_SET_ENABLED, enabled = enabled)
    if (native != null) {
        if (native.first == 0) return persistDynamicManagers()
        if (!native.first.dmMayFallbackToKsud()) error("内核拒绝设置动态管理器开关（rc=${native.first}）")
    }
    // ksud 自己负责落盘，走到这里就算成功
    runDynamicManagerCommand("manager", "set-enabled", enabled.toString())
    return true
}

/** 返回值表示状态是否真的落到 /data/adb/ksu/.dynamic_managers。 */
suspend fun removeDynamicManager(packageName: String): Boolean {
    val native = nativeDynamicManagerCall(DM_OP_REMOVE, packageName = packageName)
    if (native != null) {
        if (native.first == 0) return persistDynamicManagers()
        if (!native.first.dmMayFallbackToKsud()) error("内核拒绝删除动态管理器（rc=${native.first}）")
    }
    runDynamicManagerCommand("manager", "remove", packageName)
    return true
}

suspend fun getDynamicManagerSignature(apkPath: String): DynamicManagerSignature {
    val output = runDynamicManagerCommand("debug", "get-sign", apkPath)
    val size = Regex("size:\\s*(0x[0-9a-fA-F]+|[0-9]+)").find(output)?.groupValues?.get(1)
        ?: error("Could not parse signature size")
    val certSize = if (size.startsWith("0x")) size.substring(2).toLong(16).toInt() else size.toInt()
    val hash = Regex("hash:\\s*([0-9a-fA-F]{64})").find(output)?.groupValues?.get(1)
        ?: error("Could not parse signature hash")
    return DynamicManagerSignature(certSize, hash)
}

/**
 * 登记一个动态管理器。
 *
 * 返回 true 表示内核已接受且状态文件已落盘；返回 false 表示内核已经认了这条，
 * 但状态文件没写成功（重启后会丢）—— 调用方要据此拒绝卸载旧管理器。
 */
suspend fun addDynamicManager(packageName: String, signature: DynamicManagerSignature): Boolean {
    // 原生通道需要自己给出目标包的 appid；查不到（例如包刚装好、还没建数据目录）再退回 ksud
    val appid = lookupAppId(packageName)
    if (appid != null) {
        val native = nativeDynamicManagerCall(
            DM_OP_ADD,
            packageName = packageName,
            certSize = signature.certSize,
            appid = appid,
            hash = signature.hash,
        )
        if (native != null) {
            if (native.first == 0) return persistDynamicManagers()
            if (!native.first.dmMayFallbackToKsud()) {
                // 参数被内核判错 / 表满：退 ksud 只会变成「退出码 2」，把真实错误码埋掉
                error("内核拒绝登记新包名（rc=${native.first}）")
            }
        }
    }
    runDynamicManagerCommand("manager", "add", packageName, signature.certSize.toString(), signature.hash)
    return true
}
data class ZygiskProcess(
    val name: String = "",
    val pid: Int = 0,
) {
    /** "zygiskd64 · PID 1234"; name is the executable ksud found under /proc/<pid>/exe. */
    val label: String
        get() = when {
            name.isEmpty() -> "PID $pid"
            pid > 0 -> "$name · PID $pid"
            else -> name
        }
}

data class ZygoteAbiStatus(
    /// `32` or `64`.
    val abi: String = "",
    /// `injected`, `not_injected` or `unknown`.
    val status: String = "",
)

data class BuiltinZygiskStatus(
    val enabled: Boolean = false,
    val monitorRunning: Boolean = false,
    /// The monitor is still alive but has released the zygote it injected into.
    val monitorDetached: Boolean = false,
    val daemonRunning: Boolean = false,
    /// Whether any ABI's zygote carries the loader. Without it the modules are not
    /// usable yet, even with the monitor and a daemon running.
    val zygoteInjected: Boolean = false,
    /// ksud's own verdict: monitor, daemon and zygote injection all in place.
    val fullyActive: Boolean = false,
    /// Per-ABI zygote state, so the dashboard can tell 32-bit and 64-bit apart.
    val zygotes: List<ZygoteAbiStatus> = emptyList(),
    val monitor: ZygiskProcess? = null,
    val daemons: List<ZygiskProcess> = emptyList(),
    val version: String = "",
)

data class BuiltinZygiskConfig(
    val anonymousMemory: Boolean = false,
    val customLinker: Boolean = false,
    /// Release PID 1 from the monitor's ptrace after injection.
    val detachInitAfterBoot: Boolean = false,
    /// "yukiplt" or "lsplt"
    val pltEngine: String = "yukiplt",
)

fun getBuiltinZygiskConfig(): BuiltinZygiskConfig {
    return runCatching {
        val shell = getRootShell()
        val out = ShellUtils.fastCmd(shell, "${getKsuDaemonPath()} zygisk config get").trim()
        val json = org.json.JSONObject(out)
        BuiltinZygiskConfig(
            anonymousMemory = json.optString("anonymous_memory") == "1",
            customLinker = json.optString("custom_linker") == "1",
            detachInitAfterBoot = json.optString("detach_init_after_boot") == "1",
            pltEngine = json.optString("plt_engine", "yukiplt").ifEmpty { "yukiplt" },
        )
    }.getOrDefault(BuiltinZygiskConfig())
}

fun setBuiltinZygiskConfig(key: String, value: String): Boolean {
    return runCatching {
        val shell = getRootShell()
        val out = ShellUtils.fastCmd(shell, "${getKsuDaemonPath()} zygisk config set ${key.shellQuote()} ${value.shellQuote()}").trim()
        out == "true"
    }.getOrDefault(false)
}

fun getBuiltinZygiskStatus(): BuiltinZygiskStatus {
    return runCatching {
        val shell = getRootShell()
        val out = ShellUtils.fastCmd(shell, "${getKsuDaemonPath()} zygisk status").trim()
        val json = org.json.JSONObject(out)
        val daemons = json.optJSONArray("daemons")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.toZygiskProcess()
            }
        }.orEmpty()
        val zygotes = json.optJSONArray("zygotes")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { zygote ->
                    ZygoteAbiStatus(
                        abi = zygote.optString("abi", ""),
                        status = zygote.optString("status", ""),
                    )
                }
            }
        }.orEmpty()
        BuiltinZygiskStatus(
            enabled = json.optBoolean("enabled", false),
            monitorRunning = json.optBoolean("monitor_running", false),
            monitorDetached = json.optBoolean("monitor_detached", false),
            daemonRunning = json.optBoolean("daemon_running", false),
            zygoteInjected = json.optBoolean("zygote_injected", false),
            fullyActive = json.optBoolean("fully_active", false),
            zygotes = zygotes,
            monitor = json.optJSONObject("monitor")?.toZygiskProcess(),
            daemons = daemons,
            version = json.optString("version", ""),
        )
    }.getOrDefault(BuiltinZygiskStatus())
}

private fun org.json.JSONObject.toZygiskProcess(): ZygiskProcess =
    ZygiskProcess(
        name = optString("name", ""),
        pid = optInt("pid", 0),
    )

data class ZygiskProcesses(
    val monitors: List<ZygiskProcess> = emptyList(),
    val daemons: List<ZygiskProcess> = emptyList(),
)

/// Monitor and daemon processes of `target`: `builtin` or an installed module's id.
fun getZygiskProcesses(target: String): ZygiskProcesses {
    return runCatching {
        val shell = getRootShell()
        val out = ShellUtils.fastCmd(
            shell,
            "${getKsuDaemonPath()} zygisk processes ${target.ksudShellArg()}"
        ).trim()
        val json = org.json.JSONObject(out)
        ZygiskProcesses(
            monitors = json.optJSONArray("monitors").toZygiskProcessList(),
            daemons = json.optJSONArray("daemons").toZygiskProcessList(),
        )
    }.getOrDefault(ZygiskProcesses())
}

private fun org.json.JSONArray?.toZygiskProcessList(): List<ZygiskProcess> =
    this?.let { array ->
        (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.toZygiskProcess()
        }
    }.orEmpty()

/// One Zygisk module the built-in is serving, with the processes it reaches.
data class InjectedZygiskModule(
    val id: String = "",
    val name: String = "",
    val version: String = "",
    /// `zygisk` for the Magisk API, `next` for the Zygisk Next API.
    val type: String = "zygisk",
    /// ABIs whose daemon loaded it: `32` and/or `64`.
    val abi: List<String> = emptyList(),
    /// Injection targets a Zygisk Next module declares, as plain names or paths.
    val targets: List<String> = emptyList(),
    val companion: Boolean = false,
    /// `injected`, `loaded`, `failed` or `unknown`.
    val state: String = "unknown",
    val processes: List<InjectedZygiskProcess> = emptyList(),
)

data class InjectedZygiskProcess(
    val name: String = "",
    val pid: Int = 0,
    /// `companion` or `target`.
    val kind: String = "",
) {
    val label: String get() = "$name · PID $pid"
}

/// The modules the built-in is serving, as the monitor and the daemons report them.
fun getInjectedZygiskModules(): List<InjectedZygiskModule> {
    return runCatching {
        val shell = getRootShell()
        val out = ShellUtils.fastCmd(shell, "${getKsuDaemonPath()} zygisk modules").trim()
        val modules = org.json.JSONObject(out).optJSONArray("modules") ?: return emptyList()
        (0 until modules.length()).mapNotNull { index ->
            modules.optJSONObject(index)?.toInjectedZygiskModule()
        }
    }.getOrDefault(emptyList())
}

private fun org.json.JSONObject.toInjectedZygiskModule(): InjectedZygiskModule =
    InjectedZygiskModule(
        id = optString("id", ""),
        name = optString("name", ""),
        version = optString("version", ""),
        type = optString("type", "zygisk"),
        abi = optJSONArray("abi").toStringList(),
        targets = optJSONArray("targets").toStringList(),
        companion = optBoolean("companion", false),
        state = optString("state", "unknown"),
        processes = optJSONArray("processes")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { process ->
                    InjectedZygiskProcess(
                        name = process.optString("name", ""),
                        pid = process.optInt("pid", 0),
                        kind = process.optString("kind", ""),
                    )
                }
            }
        }.orEmpty(),
    )

private fun org.json.JSONArray?.toStringList(): List<String> =
    this?.let { array ->
        (0 until array.length()).mapNotNull { index ->
            array.optString(index).ifEmpty { null }
        }
    }.orEmpty()

fun setBuiltinZygiskEnabled(enabled: Boolean): Boolean {
    val shell = getRootShell()
    val action = if (enabled) "on" else "off"
    val out = ShellUtils.fastCmd(shell, "${getKsuDaemonPath()} zygisk $action").trim()
    return out == "true"
}

/// The id ksud uses for the embedded implementation in `zygisk switch`.
const val BUILTIN_ZYGISK_TARGET = "builtin"

/// Hand the running system to the built-in or to an installed provider module. The switch
/// is userspace only, so it takes effect at once and returns whether ksud accepted it.
fun switchToZygisk(target: String): Boolean {
    return runCatching {
        val shell = getRootShell()
        val out = ShellUtils.fastCmd(
            shell,
            "${getKsuDaemonPath()} zygisk switch ${target.ksudShellArg()}"
        ).trim()
        out == "true"
    }.getOrDefault(false)
}

data class ZygiskImplementationInfo(
    // "running", "reboot", "disabled" or "none"; ksud decides, the app localizes.
    val state: String = "none",
    // "builtin" or the provider module's id, what `switchToZygisk` takes.
    val id: String = "",
    val name: String = "",
    val version: String = "",
    // Ids (directory or declared id) of the installed provider modules: only those can
    // be switched to.
    val providers: List<String> = emptyList(),
)

/// The Zygisk implementation ksud reports, including its built-in one. Reading this is
/// independent of the module list, which only describes what is on disk.
fun getZygiskImplementationInfo(): ZygiskImplementationInfo {
    return runCatching {
        val shell = getRootShell()
        val out = ShellUtils.fastCmd(shell, "${getKsuDaemonPath()} zygisk info").trim()
        val json = org.json.JSONObject(out)
        ZygiskImplementationInfo(
            state = json.optString("state", "none"),
            id = json.optString("id", ""),
            name = json.optString("name", ""),
            version = json.optString("version", ""),
            providers = json.optJSONArray("providers").toStringList(),
        )
    }.getOrDefault(ZygiskImplementationInfo())
}
