package com.sukisu.ultra.ui.kernelFlash.util

import android.content.Context
import android.os.Environment
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.util.rootAvailable
import com.sukisu.ultra.ui.util.shellQuote
import com.sukisu.ultra.ui.util.withNewRootShell
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

internal object BootBackup {

    /**
     * 把目标槽位的 boot 分区备份到 Downloads 目录。
     *
     * @param targetSlot 目标槽位（"a"/"b"）；为 null 时读取当前活动槽位，允许空串（非 A/B 设备）。
     * @param onLog 进度与结果日志回调。
     * @return 备份文件。
     * @throws IOException 任一步骤失败时抛出，调用方应据此中止刷写，不做静默返回。
     */
    fun backupBoot(context: Context, targetSlot: String?, onLog: (String) -> Unit): File {
        check(rootAvailable()) { context.getString(R.string.root_required) }

        // 1. 确定槽位后缀：显式传入优先；否则读取当前活动槽位（允许空串，非 A/B 设备）
        val suffix = if (targetSlot != null) "_$targetSlot" else read("getprop ro.boot.slot_suffix")
        val partitionName = "boot$suffix"
        onLog(context.getString(R.string.kernel_flash_backing_up_boot, partitionName))

        // 2. 按 KpmBootPatch 的方式解析原始块设备路径
        val device = resolveDevice(partitionName)

        // 3. 选择可写输出目录，逐级回退到应用私有目录
        val outputDir = pickOutputDir(context, onLog)
        check(outputDir.isDirectory || outputDir.mkdirs()) { "Cannot create backup directory" }
        val backup = File(outputDir, "SukiSU_boot${suffix}_backup_${System.currentTimeMillis()}.img")

        try {
            // 先在应用侧占位：root 的 `cat > file` 只截断内容、不改属主，
            // 这样文件仍属于应用 UID，后面才能自己打开做精确 fsync。
            runCatching { backup.createNewFile() }

            // 4. 用 root shell 把原始设备镜像写入备份文件；路径均做单引号转义
            exec("cat ${device.shellQuote()} > ${backup.absolutePath.shellQuote()}")

            // 5. 校验：非空、长度与设备一致、内容逐字节一致、刷盘落盘
            check(backup.length() > 0) { "Boot backup is empty" }
            // blockdev 在部分 ROM 上不存在，取不到尺寸时以 cmp 的结果为准
            val deviceSize = runCatching { readSize("blockdev --getsize64 ${device.shellQuote()}") }.getOrNull()
            if (deviceSize != null) {
                check(backup.length() == deviceSize) { "Boot backup size mismatch" }
            }
            exec("cmp -s ${device.shellQuote()} ${backup.absolutePath.shellQuote()}")
            // 应用拥有该文件时做精确刷盘；否则（占位失败，文件属主为 root）退回全局 sync
            val synced = runCatching { RandomAccessFile(backup, "rw").use { it.fd.sync() } }.isSuccess
            if (!synced) exec("sync")
        } catch (e: Exception) {
            // 备份是 root 写的，普通删除可能失败；再兜一次 root 删除，避免留下半截 img
            runCatching { if (backup.exists()) backup.delete() }
            runCatching { exec("rm -f ${backup.absolutePath.shellQuote()}") }
            throw IOException(context.getString(R.string.kernel_flash_boot_backup_failed), e)
        }

        onLog(context.getString(R.string.kernel_flash_boot_backup_done, backup.absolutePath))
        return backup
    }

    /** 依次尝试两个 by-name 路径，readlink -f 后校验必须落在 /dev/block/ 下且不含换行。 */
    private fun resolveDevice(partitionName: String): String {
        // 注意：libsu 托管 shell 里不要用 `exit`，否则会在收集退出码前终止 shell。
        val device = read(
            "boot_device=''; for p in /dev/block/by-name/$partitionName " +
                "/dev/block/bootdevice/by-name/$partitionName; do " +
                "if [ -b \"\$p\" ]; then boot_device=\$(readlink -f \"\$p\") && break; fi; done; " +
                "[ -n \"\$boot_device\" ] && [ -b \"\$boot_device\" ] && printf '%s\\n' \"\$boot_device\""
        )
        check(device.startsWith("/dev/block/") && !device.contains('\n')) { "Invalid boot device" }
        return device
    }

    /** 选择可写目录：公共 Downloads → 应用外部私有目录 → 应用内部私有目录。 */
    private fun pickOutputDir(context: Context, onLog: (String) -> Unit): File {
        val publicDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (publicDownloads.isDirectory && publicDownloads.canWrite()) {
            return publicDownloads
        }

        val externalApp = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        if (externalApp != null) {
            externalApp.mkdirs()
            if (externalApp.isDirectory && externalApp.canWrite()) {
                onLog("Public Downloads unavailable; backup falls back to app external storage")
                return externalApp
            }
        }

        onLog("External storage unavailable; backup falls back to app private storage")
        return context.filesDir
    }

    /** 执行一条 root 命令，失败时抛出异常。 */
    private fun exec(cmd: String) {
        val result = withNewRootShell { newJob().add(cmd).exec() }
        check(result.isSuccess) { "Command failed (${result.code}): $cmd" }
    }

    /** 读取一条命令的标准输出并去除首尾空白。 */
    private fun read(cmd: String): String = withNewRootShell {
        val stdout = ArrayList<String>()
        val stderr = ArrayList<String>()
        val result = newJob().add(cmd).to(stdout, stderr).exec()
        if (!result.isSuccess) {
            error("Command failed (exit ${result.code}): $cmd")
        }
        stdout.joinToString("\n").trim()
    }

    /** 读取命令输出并解析为字节数，解析失败时抛出异常。 */
    private fun readSize(cmd: String): Long {
        val raw = read(cmd)
        return raw.toLongOrNull() ?: error("Cannot parse device size: $raw")
    }
}
