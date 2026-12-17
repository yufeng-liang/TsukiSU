package com.sukisu.ultra.ui.kernelFlash.state

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.PowerManager
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.kernelFlash.KernelFlashGlobalLock
import com.sukisu.ultra.ui.kernelFlash.KernelFlashSessionStore
import com.sukisu.ultra.ui.kernelFlash.util.AnyKernelPatcher
import com.sukisu.ultra.ui.kernelFlash.util.BootBackup
import com.sukisu.ultra.ui.kernelFlash.util.FlashPreflight
import com.sukisu.ultra.ui.kernelFlash.util.KpmTools
import com.sukisu.ultra.ui.util.getKsuDaemonPath
import com.sukisu.ultra.ui.util.getRootShell
import com.sukisu.ultra.ui.util.execKsud
import com.sukisu.ultra.ui.util.rootAvailable
import com.sukisu.ultra.ui.navigation3.deleteExternalZipCache
import com.topjohnwu.superuser.ShellUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream


/**
 * @author ShirkNeko
 * @date 2025/5/31.
 */
data class FlashState(
    val isFlashing: Boolean = false,
    val isCompleted: Boolean = false,
    val isCanceled: Boolean = false,
    val progress: Float = 0f,
    val currentStep: String = "",
    val logs: List<String> = emptyList(),
    val error: String = "",
    /** 最近一次有新输出（日志 / 步骤）的时间戳，0 表示还没开始；用于判断静默超时。 */
    val lastOutputAt: Long = 0L,
)

class HorizonKernelState {
    private val _state = MutableStateFlow(FlashState())
    val state: StateFlow<FlashState> = _state.asStateFlow()

    /** 当前在跑的刷写线程；取消入口通过它转发给线程内部的停止标记。 */
    @Volatile
    var activeWorker: HorizonKernelWorker? = null
        private set

    fun attach(worker: HorizonKernelWorker) {
        activeWorker = worker
    }

    /** 对外暴露的取消入口：置停止标记、中断线程并销毁子进程。 */
    fun cancel() {
        activeWorker?.cancel()
    }

    fun updateProgress(progress: Float) {
        _state.update { it.copy(progress = progress) }
    }

    fun updateStep(step: String) {
        _state.update { it.copy(currentStep = step, lastOutputAt = System.currentTimeMillis()) }
    }

    fun addLog(log: String) {
        _state.update {
            it.copy(logs = it.logs + log, lastOutputAt = System.currentTimeMillis())
        }
    }

    fun setError(error: String) {
        _state.update { it.copy(isFlashing = false, isCompleted = false, error = error) }
    }

    fun setCanceled() {
        // 取消既不算成功也不算失败：结果页据此展示「已取消」，避免误导用户以为内核已写入。
        _state.update {
            it.copy(isFlashing = false, isCompleted = false, isCanceled = true, error = "")
        }
    }

    fun tryStartFlashing(): Boolean {
        val current = _state.value
        return !(current.isFlashing || current.isCompleted || current.isCanceled || current.error.isNotEmpty()) &&
            _state.compareAndSet(current, FlashState(isFlashing = true))
    }

    /** 用户在确认弹窗里取消：把占位的进行中状态退回未开始，下次进页可重新发起。 */
    fun resetForCancel() {
        _state.update { FlashState() }
    }

    fun completeFlashing() {
        _state.update { it.copy(isFlashing = false, isCompleted = true, progress = 1f) }
    }
}

/** 刷写被用户主动取消时抛出，和普通错误区分开，结束路径才会写成「已取消」。 */
private class FlashCanceledException(message: String) : Exception(message)

class HorizonKernelWorker(
    private val context: Context,
    private val state: HorizonKernelState,
    private val uri: Uri,
    private val slot: String? = null,
    private val kpmPatchEnabled: Boolean = false,
    private val kpmUndoPatch: Boolean = false
) : Thread() {
    private val sessionDir = File(context.filesDir, "kernel_flash")
    private val filePath = File(sessionDir, "kernel.zip").absolutePath
    private val binaryPath = File(sessionDir, "META-INF/com/google/android/update-binary").absolutePath
    private val workDir = File(sessionDir, "work").absolutePath
    private var originalSlot: String? = null
    private var backupFile: File? = null

    /** 取消标记：cancel() 置位，线程在各安全点检查后退出。 */
    @Volatile
    private var cancelRequested = false

    /** 当前正在执行的子进程，取消时一并销毁，避免 root 进程残留继续写分区。 */
    @Volatile
    private var activeProcess: Process? = null

    /** 刷写期间持有，防止息屏后 CPU 休眠拖住安装脚本；释放逻辑见 finally。 */
    private var wakeLock: PowerManager.WakeLock? = null

    /** WakeLock 兜底超时：正常结束会提前释放，这里只防泄漏。 */
    private companion object {
        const val WAKE_LOCK_TIMEOUT_MS = 30L * 60 * 1000
        const val WAKE_LOCK_TAG = "TsukiSU:KernelFlash"
    }

    fun cancel() {
        cancelRequested = true
        interrupt()
        activeProcess?.let { runCatching { it.destroy() } }
    }

    private fun acquireWakeLock() {
        runCatching {
            val pm = context.getSystemService(PowerManager::class.java)
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
                setReferenceCounted(false)
                acquire(WAKE_LOCK_TIMEOUT_MS)
            }
        }
    }

    private fun releaseWakeLock() {
        // 释放前必须判 isHeld：重复释放会抛 IllegalStateException；置空避免再次释放。
        wakeLock?.let { runCatching { if (it.isHeld) it.release() } }
        wakeLock = null
    }

    /** 在可安全中断的位置检查取消；已取消就抛专用异常，走取消结束路径。 */
    private fun checkCanceled() {
        if (cancelRequested) throw FlashCanceledException("Flashing canceled")
    }

    /** 同时刷新内存状态与磁盘记录的步骤 / 进度：进程被杀后下次进页能读到上次停在哪一步。 */
    private fun showStep(step: String, progress: Float) {
        state.updateStep(step)
        state.updateProgress(progress)
        KernelFlashSessionStore.updateStepProgress(context, step, progress)
    }

    override fun run() {
        var failure: Exception? = null
        var ksudFailure: String? = null
        var canceled = false

        acquireWakeLock()
        KernelFlashSessionStore.markRunning(context, "", 0f)
        try {
            state.updateStep(context.getString(R.string.horizon_preparing))
            showStep(context.getString(R.string.horizon_cleaning_files), 0.1f)
            if (!rootAvailable()) {
                throw IOException(context.getString(R.string.root_required))
            }
            require(slot == null || slot == "a" || slot == "b") { "Invalid target slot" }

            showStep(context.getString(R.string.kernel_flash_checking_environment), 0.15f)
            val batteryCheck = FlashPreflight.checkBattery(context)
            if (!batteryCheck.ok) {
                throw IOException(context.getString(batteryCheck.messageRes, *batteryCheck.messageArgs.toTypedArray()))
            }
            val storageCheck = FlashPreflight.checkStorage(context, context.filesDir)
            if (!storageCheck.ok) {
                throw IOException(context.getString(storageCheck.messageRes, *storageCheck.messageArgs.toTypedArray()))
            }

            cleanup()
            if (!sessionDir.mkdirs()) throw IOException("Failed to create flash directory")

            checkCanceled()
            showStep(context.getString(R.string.horizon_copying_files), 0.2f)
            copy()

            if (!File(filePath).exists()) {
                throw IOException(context.getString(R.string.horizon_copy_failed))
            }

            val archiveCheck = FlashPreflight.checkArchive(context, File(filePath))
            if (!archiveCheck.ok) {
                throw IOException(context.getString(archiveCheck.messageRes, *archiveCheck.messageArgs.toTypedArray()))
            }

            checkCanceled()
            showStep(context.getString(R.string.horizon_extracting_tool), 0.4f)
            getBinary()

            // 备份成功后 BootBackup 会再打一行带真实分区名的日志
            checkCanceled()
            showStep(context.getString(R.string.kernel_flash_backing_up_boot_generic), 0.45f)
            val bootBackup = BootBackup.backupBoot(context, slot) { state.addLog(it) }
            backupFile = bootBackup
            state.addLog(context.getString(R.string.kernel_flash_boot_backup_done, bootBackup.absolutePath))

            // KPM修补
            if (kpmPatchEnabled || kpmUndoPatch) {
                checkCanceled()
                showStep(context.getString(R.string.kpm_preparing_tools), 0.5f)
                val tools = KpmTools.prepare(context, File(workDir))

                showStep(
                    if (kpmUndoPatch) context.getString(R.string.kpm_undoing_patch)
                    else context.getString(R.string.kpm_applying_patch),
                    0.55f
                )
                performKpmPatch(tools)
            }

            checkCanceled()
            showStep(context.getString(R.string.horizon_patching_script), 0.6f)
            patch()

            showStep(context.getString(R.string.horizon_flashing), 0.7f)

            try {
                if (isAbDevice() && slot != null) {
                    showStep(context.getString(R.string.horizon_getting_original_slot), 0.72f)
                    originalSlot = ShellUtils.fastCmd(getRootShell(), "getprop ro.boot.slot_suffix")
                        .trim().takeIf { it == "_a" || it == "_b" }
                        ?: throw IOException("Unable to read original slot")
                    showStep(context.getString(R.string.horizon_setting_target_slot), 0.74f)
                    requireCommand(true, "resetprop -n ro.boot.slot_suffix _$slot")
                }
                flash()
            } finally {
                originalSlot?.let {
                    state.updateStep(context.getString(R.string.horizon_restoring_original_slot))
                    requireCommand(true, "resetprop ro.boot.slot_suffix ${shellQuote(it)}")
                }
            }

            checkCanceled()
            try {
                // 直接调 execKsud 并检查返回值：install() 把执行结果吞成 Unit，
                // 非零退出码在那边只会留一条日志，这里必须把失败显性化。
                val libadbroot = File(context.applicationInfo.nativeLibraryDir, "libadbroot.so").absolutePath
                val ksudInstallOk = execKsud(
                    "install --libadbroot ${shellQuote(libadbroot)} --data-path ${shellQuote(context.applicationInfo.deviceProtectedDataDir)}",
                    true,
                )
                if (!ksudInstallOk) {
                    ksudFailure = context.getString(
                        R.string.kernel_flash_ksud_update_failed,
                        context.getString(R.string.horizon_unknown_error),
                    )
                    state.addLog(ksudFailure)
                }
            } catch (e: Exception) {
                // ksud 更新失败不能静默跳过：把原因写进日志和结果页，内核虽已写入，
                // 但管理器 / 模块环境可能不完整，必须让用户看见。
                val reason = e.message ?: e.javaClass.simpleName
                ksudFailure = context.getString(R.string.kernel_flash_ksud_update_failed, reason)
                state.addLog(ksudFailure)
            }
        } catch (e: Exception) {
            if (cancelRequested) canceled = true else failure = e
        } finally {
            releaseWakeLock()
            try {
                cleanup()
            } catch (e: Exception) {
                state.addLog("Failed to clean flash directory: ${e.message}")
            }
            deleteExternalZipCache(context, uri)

            when {
                canceled -> {
                    state.setCanceled()
                    KernelFlashSessionStore.markCanceled(context)
                }
                failure != null -> {
                    val baseMessage = failure.message ?: context.getString(R.string.horizon_unknown_error)
                    val backup = backupFile
                    val errorMessage = if (backup != null) {
                        "$baseMessage\n\n" + context.getString(R.string.kernel_flash_backup_hint, backup.absolutePath)
                    } else {
                        baseMessage
                    }
                    state.setError(errorMessage)
                    KernelFlashSessionStore.markFailed(context)
                }
                ksudFailure != null -> {
                    state.setError(ksudFailure)
                    KernelFlashSessionStore.markFailed(context)
                }
                else -> {
                    state.updateStep(context.getString(R.string.horizon_flash_complete_status))
                    state.completeFlashing()
                    KernelFlashSessionStore.markSuccess(context)
                }
            }
            // 刷写会话结束（成功 / 失败 / 取消）后释放进程级互斥锁，避免死锁。
            KernelFlashGlobalLock.release(state)
        }
    }

    /**
     * 执行KPM修补操作
     */
    private fun performKpmPatch(tools: KpmTools) {
        try {
            // 创建临时解压目录
            val extractDir = "$workDir/extracted"
            File(extractDir).mkdirs()

            // 解压压缩包到临时目录
            val unzipResult = runCommand(true, "cd ${shellQuote(extractDir)} && unzip -o ${shellQuote(filePath)}")
            if (unzipResult != 0) {
                throw IOException(context.getString(R.string.kpm_extract_zip_failed))
            }

            // 查找Image文件
            val findImageResult = try {
                val shell = getRootShell()
                ShellUtils.fastCmd(shell, "find ${shellQuote(extractDir)} -name '*Image*' -type f").trim()
            } catch (_: Exception) {
                throw IOException(context.getString(R.string.kpm_image_file_not_found))
            }
            if (findImageResult.isBlank()) {
                throw IOException(context.getString(R.string.kpm_image_file_not_found))
            }

            val images = findImageResult.lines().filter { it.isNotBlank() }
            check(images.size == 1) { "Multiple kernel Images found; cannot determine which one to patch" }
            val imageFile = images.single().trim()

            state.addLog(context.getString(R.string.kpm_found_image_file, imageFile))

            // Keep tools outside the ZIP tree so package files cannot be overwritten.
            val patched = File(workDir, "kernel.patched")
            var undoSkipped = false
            try {
                tools.patch(File(imageFile), patched, kpmUndoPatch) { requireCommand(true, it) }
            } catch (e: Exception) {
                // An unpatched AnyKernel3 package has nothing to undo. Keep its
                // original kernel and continue flashing instead of treating the
                // expected no-op as a fatal KPM failure.
                if (!kpmUndoPatch) throw e
                undoSkipped = true
                state.addLog(context.getString(R.string.kpm_undo_patch_not_found))
                requireCommand(true, "rm -f ${shellQuote(patched.absolutePath)} && cp ${shellQuote(imageFile)} ${shellQuote(patched.absolutePath)}")
            }
            requireCommand(true, "mv ${shellQuote(patched.absolutePath)} ${shellQuote(imageFile)}")
            if (!undoSkipped) {
                state.addLog(context.getString(
                    if (kpmUndoPatch) R.string.kpm_undo_patch_success else R.string.kpm_patch_success
                ))
            }

            // 重新打包ZIP文件
            val originalFileName = File(filePath).name
            val patchedFilePath = "$workDir/patched_$originalFileName"

            repackZipFolder(extractDir, patchedFilePath)

            // 替换原始文件
            requireCommand(true, "mv ${shellQuote(patchedFilePath)} ${shellQuote(filePath)}")

            state.addLog(context.getString(R.string.kpm_file_repacked))

        } catch (e: Exception) {
            state.addLog(context.getString(R.string.kpm_patch_operation_failed, e.message))
            throw e
        } finally {
            // 清理临时文件
            runCommand(true, "rm -rf ${shellQuote(workDir)}")
        }
    }

    private fun repackZipFolder(sourceDir: String, zipFilePath: String) {
        try {
            val buffer = ByteArray(1024)
            val sourceFolder = File(sourceDir)

            FileOutputStream(zipFilePath).use { fos ->
                ZipOutputStream(fos).use { zos ->
                    sourceFolder.walkTopDown().forEach { file ->
                        if (file.isFile) {
                            val relativePath = file.relativeTo(sourceFolder).path
                            val zipEntry = ZipEntry(relativePath)
                            zos.putNextEntry(zipEntry)

                            file.inputStream().use { fis ->
                                var length: Int
                                while (fis.read(buffer).also { length = it } > 0) {
                                    zos.write(buffer, 0, length)
                                }
                            }

                            zos.closeEntry()
                        }
                    }
                }
            }
        } catch (e: Exception) {
            throw IOException("Failed to create zip file: ${e.message}", e)
        }
    }

    // 检查设备是否为AB分区设备
    private fun isAbDevice(): Boolean {
        return try {
            val shell = getRootShell()
            val abUpdate = ShellUtils.fastCmd(shell, "getprop ro.build.ab_update").trim()
            if (!abUpdate.toBoolean()) return false

            val slotSuffix = ShellUtils.fastCmd(shell, "getprop ro.boot.slot_suffix").trim()
            slotSuffix.isNotEmpty()
        } catch (_: Exception) {
            false
        }
    }

    private fun cleanup() {
        if (sessionDir.exists()) {
            requireCommand(true, "rm -rf ${shellQuote(sessionDir.absolutePath)}")
        }
    }

    private fun copy() {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException(context.getString(R.string.horizon_copy_failed))
        input.use {
            FileOutputStream(filePath).use { output -> it.copyTo(output) }
        }
    }

    private fun getBinary() {
        requireCommand(false, "unzip ${shellQuote(filePath)} '*/update-binary' -d ${shellQuote(sessionDir.absolutePath)}")
        if (!File(binaryPath).exists()) {
            throw IOException("Failed to extract update-binary")
        }
    }

    @SuppressLint("StringFormatInvalid")
    private fun patch() {
        val kernelVersion = try {
            val shell = getRootShell()
            ShellUtils.fastCmd(shell, "cat /proc/version")
        } catch (_: Exception) {
            ""
        }
        val versionRegex = """\d+\.\d+\.\d+""".toRegex()
        val version = kernelVersion.let { versionRegex.find(it) }?.value ?: ""
        // 不再按内核版本挑预编译 mkbootfs：那两个二进制一个 32 位 ARM 静态、
        // 一个依赖 /system/bin/linker64，在任何一类设备上都可能跑不起来。
        // 统一写 wrapper 转发给 APK 内的 ksud，架构天然与设备一致。
        val ksudPath = getKsuDaemonPath()
        if (!File(ksudPath).isFile) {
            throw IOException("Bundled ksud is unavailable: $ksudPath")
        }
        val toolFile = File(sessionDir, "mkbootfs")
        toolFile.writeText(AnyKernelPatcher.buildMkbootfsWrapper(ksudPath))
        state.addLog("${context.getString(R.string.kernel_version_log, version)} ${context.getString(R.string.tool_version_log, "ksud")}")
        val binaryFile = File(binaryPath)
        val patchedBinary = AnyKernelPatcher.injectMkbootfsCopy(
            binaryFile.readText(),
            toolFile.absolutePath,
        )
        val tempBinary = File(binaryFile.parentFile, "${binaryFile.name}.tmp")
        tempBinary.writeText(patchedBinary)
        if (!tempBinary.renameTo(binaryFile)) {
            throw IOException("Failed to update update-binary")
        }
    }

    private fun flash() {
        val process = ProcessBuilder("su")
            .redirectErrorStream(true)
            .start()
        activeProcess = process

        try {
            process.outputStream.bufferedWriter().use { writer ->
                writer.write("export POSTINSTALL=${shellQuote(sessionDir.absolutePath)}\n")

                // 写入槽位信息到临时文件
                slot?.let { selectedSlot ->
                    writer.write("echo \"$selectedSlot\" > ${sessionDir.absolutePath}/bootslot\n")
                }

                // 构建刷写命令
                val flashCommand = buildString {
                    append("sh ${shellQuote(binaryPath)} 3 1 ${shellQuote(filePath)}")
                    if (slot != null) {
                        append(" \"$(cat ${sessionDir.absolutePath}/bootslot)\"")
                    }
                    append("\n")
                }

                writer.write(flashCommand)
                writer.write("exit $?\n")
                writer.flush()
            }

            // AnyKernel3 的非 ui_print 输出（tar/cpio/mount 的报错都在这里）先留在环形缓冲，
            // 失败时回灌进日志，避免用户只看到一句「刷写失败」。
            val nonUiLines = Array(40) { "" }
            var nonUiCount = 0
            process.inputStream.bufferedReader().use { reader ->
                reader.lineSequence().forEach { line ->
                    if (line.startsWith("ui_print")) {
                        val logMessage = line.removePrefix("ui_print").trim()
                        state.addLog(logMessage)

                        when {
                            logMessage.contains("extracting", ignoreCase = true) -> {
                                state.updateProgress(0.75f)
                            }
                            logMessage.contains("installing", ignoreCase = true) -> {
                                state.updateProgress(0.85f)
                            }
                            logMessage.contains("complete", ignoreCase = true) -> {
                                state.updateProgress(0.95f)
                            }
                        }
                    } else if (line.isNotBlank()) {
                        nonUiLines[nonUiCount % nonUiLines.size] = line
                        nonUiCount++
                    }
                }
            }
            checkCanceled()
            if (process.waitFor() != 0) {
                val total = nonUiCount.coerceAtMost(nonUiLines.size)
                val start = if (nonUiCount > nonUiLines.size) nonUiCount % nonUiLines.size else 0
                for (i in 0 until total) {
                    state.addLog(nonUiLines[(start + i) % nonUiLines.size])
                }
                throw IOException(context.getString(R.string.flash_failed_message))
            }
        } finally {
            activeProcess = null
            process.destroy()
        }
    }

    private fun shellQuote(value: String): String = "'" + value.replace("'", "'\"'\"'") + "'"

    private fun requireCommand(su: Boolean, cmd: String) {
        if (runCommand(su, cmd) != 0) throw IOException("Command failed: $cmd")
    }

    private fun runCommand(su: Boolean, cmd: String): Int? {
        return try {
            val process = ProcessBuilder(if (su) "su" else "sh", "-c", cmd)
                .redirectErrorStream(true)
                .start()
            activeProcess = process
            try {
                process.inputStream.bufferedReader().use { reader ->
                    reader.forEachLine { state.addLog(it) }
                }
                process.waitFor()
            } finally {
                activeProcess = null
                process.destroy()
            }
        } catch (e: Exception) {
            state.addLog("Command failed: ${e.message}")
            null
        }
    }
}
