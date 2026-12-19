package com.sukisu.ultra.ui.kernelFlash.util

import android.content.Context
import android.os.BatteryManager
import android.os.StatFs
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.util.module.ZipEntries
import java.io.File

/**
 * 刷内核前的环境预检结果。
 *
 * @property ok true 表示通过；否则 [messageRes] 与 [messageArgs] 可直接喂给
 *   [Context.getString] 展示给用户。
 */
internal data class PreflightCheck(
    val ok: Boolean,
    val messageRes: Int = 0,
    val messageArgs: List<Any> = emptyList(),
)

internal object FlashPreflight {
    /** 电量低于该百分比且未充电时阻止刷写。 */
    const val MIN_BATTERY_PERCENT = 30

    /** 剩余空间低于该 MB 时阻止刷写。 */
    const val MIN_FREE_SPACE_MB = 512

    /**
     * 校验内核包：不解压，只读 zip 中央目录里的条目名，要求同时存在
     * `anykernel.sh`（允许位于子目录）与 `META-INF/com/google/android/update-binary`。
     * 打不开或任一文件缺失时按无效包处理。
     *
     * 条目名走 [ZipEntries]（Commons Compress）：java.util.zip.ZipFile 遇到 XZ（method 95）
     * 条目的内核包会在打开阶段报 invalid CEN header，把正常包误判成无效包。
     */
    fun checkArchive(context: Context, zipFile: File): PreflightCheck {
        return try {
            val names = ZipEntries.entryNames(zipFile)
                ?: return PreflightCheck(ok = false, messageRes = R.string.kernel_flash_check_package_invalid)
            // Zip Slip 兜底：条目名含 `../`、绝对路径或 NUL 时直接判无效，
            // 避免解压阶段写出包目录。
            val hasUnsafeEntry = names.any { unsafeArchiveEntry(it) }
            val hasAnykernel = names.any { name ->
                !name.endsWith("/") && name.substringAfterLast('/') == "anykernel.sh"
            }
            val hasUpdateBinary = names.any { it == "META-INF/com/google/android/update-binary" }
            if (!hasUnsafeEntry && hasAnykernel && hasUpdateBinary) {
                PreflightCheck(ok = true)
            } else {
                PreflightCheck(ok = false, messageRes = R.string.kernel_flash_check_package_invalid)
            }
        } catch (_: Exception) {
            // 压缩包打不开 / 已损坏，按无效包处理
            PreflightCheck(ok = false, messageRes = R.string.kernel_flash_check_package_invalid)
        }
    }

    /** 归档条目名是否含路径穿越 / 绝对路径 / NUL 等不安全特征。 */
    private fun unsafeArchiveEntry(name: String): Boolean {
        if (name.indexOf('\u0000') >= 0) return true
        val normalized = name.replace('\\', '/')
        return normalized.startsWith("/") || normalized.contains("../")
    }

    /**
     * 校验电量：低于 [MIN_BATTERY_PERCENT] 且未充电时失败；
     * 取不到电池服务或容量读数时判通过，避免误伤模拟器 / 特殊 ROM。
     */
    fun checkBattery(context: Context): PreflightCheck {
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            ?: return PreflightCheck(ok = true)
        val capacity = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        // 模拟器 / 特殊 ROM 可能读不到容量（返回 -1），这里放行避免误伤
        if (capacity < 0) return PreflightCheck(ok = true)
        val charging = batteryManager.isCharging
        if (capacity < MIN_BATTERY_PERCENT && !charging) {
            return PreflightCheck(
                ok = false,
                messageRes = R.string.kernel_flash_check_battery_low,
                messageArgs = listOf(capacity, MIN_BATTERY_PERCENT),
            )
        }
        return PreflightCheck(ok = true)
    }

    /** 校验剩余空间：[dir] 不存在时回退到 [Context.filesDir]；可用 MB 低于阈值时失败。 */
    fun checkStorage(context: Context, dir: File): PreflightCheck {
        val target = if (dir.exists()) dir else context.filesDir
        val stat = StatFs(target.absolutePath)
        val availableMb = (stat.availableBytes / (1024L * 1024L)).toInt()
        if (availableMb < MIN_FREE_SPACE_MB) {
            return PreflightCheck(
                ok = false,
                messageRes = R.string.kernel_flash_check_storage_low,
                messageArgs = listOf(availableMb, MIN_FREE_SPACE_MB),
            )
        }
        return PreflightCheck(ok = true)
    }
}
