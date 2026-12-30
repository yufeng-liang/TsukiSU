package com.sukisu.ultra.ui.screen.home

import androidx.annotation.StringRes
import com.sukisu.ultra.R
import com.sukisu.ultra.getKernelVersion
import com.sukisu.ultra.ui.screen.flash.FlashIt
import com.sukisu.ultra.ui.screen.susfs.util.SuSFSManager
import com.sukisu.ultra.ui.util.BootConfig
import com.sukisu.ultra.ui.util.LkmSelection
import com.sukisu.ultra.ui.util.getAvailablePartitions
import com.sukisu.ultra.ui.util.getBootConfig
import com.sukisu.ultra.ui.util.getCurrentKmi
import com.sukisu.ultra.ui.util.getDefaultPartition
import com.sukisu.ultra.ui.util.rootAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 主页「内嵌 LKM 有可用更新」横幅的一键更新准备逻辑。
 *
 * 目标是让点横幅的体验等价于「安装页 → 直接安装 → 不改任何选项 → 下一步」：
 * 使用默认分区、内置 LKM（KmiNone）、KPM 跟随内核、不屏蔽模块、不开高级选项，
 * 并保留引导镜像里已有的伪装版本号/允许 shell 配置。
 * 任何无法安全自动决定的场景都返回 [LkmQuickUpdateFallback]，由界面回退到安装页手动处理。
 */
internal enum class LkmQuickUpdateFallback(@StringRes val messageRes: Int) {
    SAFE_MODE(R.string.lkm_quick_update_fallback_safe_mode),
    LATE_LOAD(R.string.lkm_quick_update_fallback_late_load),
    NOT_BUNDLED_LKM(R.string.lkm_quick_update_fallback_not_lkm),
    NOT_GKI(R.string.lkm_quick_update_fallback_not_gki),
    NO_ROOT(R.string.lkm_quick_update_fallback_no_root),
    UNKNOWN_KMI(R.string.lkm_quick_update_fallback_unknown_kmi),
    UNKNOWN_PARTITION(R.string.lkm_quick_update_fallback_unknown_partition),
    PROBE_FAILED(R.string.lkm_quick_update_fallback_probe_failed),
}

internal sealed interface LkmQuickUpdateResult {
    data class Ready(val flashIt: FlashIt.FlashBoot) : LkmQuickUpdateResult
    data class Fallback(val reason: LkmQuickUpdateFallback) : LkmQuickUpdateResult
}

internal data class LkmQuickUpdateSnapshot(
    val isSafeMode: Boolean,
    val isLateLoadMode: Boolean,
    val lkmMode: Boolean?,
    val isLkmBundled: Boolean,
    val isGkiDevice: Boolean,
    val hasRoot: Boolean,
    val currentKmi: String,
    val availablePartitions: List<String>,
    val defaultPartition: String,
    val bootConfig: BootConfig = BootConfig(),
    val spoofFallbackRelease: String = "",
    val spoofFallbackVersion: String = "",
)

/** 只依赖界面状态的预检：命中即直接回退安装页，不必再跑 root shell 探测。 */
internal fun lkmQuickUpdatePrecheck(
    isSafeMode: Boolean,
    isLateLoadMode: Boolean,
    lkmMode: Boolean?,
    isLkmBundled: Boolean,
    isGkiDevice: Boolean? = null,
    hasRoot: Boolean? = null,
): LkmQuickUpdateFallback? = when {
    isSafeMode -> LkmQuickUpdateFallback.SAFE_MODE
    isLateLoadMode -> LkmQuickUpdateFallback.LATE_LOAD
    lkmMode != true || !isLkmBundled -> LkmQuickUpdateFallback.NOT_BUNDLED_LKM
    isGkiDevice == false -> LkmQuickUpdateFallback.NOT_GKI
    hasRoot == false -> LkmQuickUpdateFallback.NO_ROOT
    else -> null
}

/** 纯函数：由探测结果组装等价于安装页默认「直接安装」的刷写参数。 */
internal fun buildLkmQuickUpdate(snapshot: LkmQuickUpdateSnapshot): LkmQuickUpdateResult {
    with(snapshot) {
        lkmQuickUpdatePrecheck(
            isSafeMode = isSafeMode,
            isLateLoadMode = isLateLoadMode,
            lkmMode = lkmMode,
            isLkmBundled = isLkmBundled,
            isGkiDevice = isGkiDevice,
            hasRoot = hasRoot,
        )?.let { return LkmQuickUpdateResult.Fallback(it) }

        if (currentKmi.isBlank()) {
            return LkmQuickUpdateResult.Fallback(LkmQuickUpdateFallback.UNKNOWN_KMI)
        }
        if (defaultPartition.isBlank()) {
            return LkmQuickUpdateResult.Fallback(LkmQuickUpdateFallback.UNKNOWN_PARTITION)
        }

        // 与安装页默认分区选择一致：优先默认分区；不在可用列表里时退回列表首项，列表为空则直接用默认分区。
        val partition = availablePartitions
            .getOrNull(availablePartitions.indexOf(defaultPartition).coerceAtLeast(0))
            ?: defaultPartition

        // 保留引导镜像里已有的伪装配置（与安装页预填逻辑一致）：任一项非空即整体开启并原样写回；
        // 缺失的一项用当前 SuSFS 值补齐。两项都为空时传空串，让 ksud 清掉不存在的旧配置。
        val spoofEnabled = bootConfig.spoofRelease.isNotEmpty() || bootConfig.spoofVersion.isNotEmpty()
        val spoofRelease = if (spoofEnabled) {
            bootConfig.spoofRelease.ifEmpty { spoofFallbackRelease }.trim()
        } else {
            ""
        }
        val spoofVersion = if (spoofEnabled) {
            bootConfig.spoofVersion.ifEmpty { spoofFallbackVersion }.trim()
        } else {
            ""
        }

        return LkmQuickUpdateResult.Ready(
            FlashIt.FlashBoot(
                boot = null,
                lkm = LkmSelection.KmiNone,
                ota = false,
                partition = partition,
                allowShell = bootConfig.allowShell,
                enableAdb = false,
                backup = false,
                blockModules = "",
                spoofRelease = spoofRelease,
                spoofVersion = spoofVersion,
                kpmEnabled = false,
                kpmUndo = false,
                kpmBoot = null,
                oneClickLkmUpdate = true,
            )
        )
    }
}

/** 收集设备探测结果并生成一键更新参数；任何探测异常都回退到安装页。 */
internal suspend fun prepareLkmQuickUpdate(
    isSafeMode: Boolean,
    isLateLoadMode: Boolean,
    lkmMode: Boolean?,
    isLkmBundled: Boolean,
): LkmQuickUpdateResult {
    lkmQuickUpdatePrecheck(
        isSafeMode = isSafeMode,
        isLateLoadMode = isLateLoadMode,
        lkmMode = lkmMode,
        isLkmBundled = isLkmBundled,
    )?.let { return LkmQuickUpdateResult.Fallback(it) }

    return try {
        withContext(Dispatchers.IO) {
            val isGki = getKernelVersion().isGKI()
            if (!isGki) {
                return@withContext LkmQuickUpdateResult.Fallback(LkmQuickUpdateFallback.NOT_GKI)
            }
            val hasRoot = rootAvailable()
            if (!hasRoot) {
                return@withContext LkmQuickUpdateResult.Fallback(LkmQuickUpdateFallback.NO_ROOT)
            }
            val currentKmi = getCurrentKmi().trim()
            if (currentKmi.isBlank()) {
                return@withContext LkmQuickUpdateResult.Fallback(LkmQuickUpdateFallback.UNKNOWN_KMI)
            }
            val defaultPartition = getDefaultPartition().trim()
            if (defaultPartition.isBlank()) {
                return@withContext LkmQuickUpdateResult.Fallback(LkmQuickUpdateFallback.UNKNOWN_PARTITION)
            }
            val availablePartitions = getAvailablePartitions()
            val bootConfig = getBootConfig()

            var spoofFallbackRelease = ""
            var spoofFallbackVersion = ""
            val spoofEnabled = bootConfig.spoofRelease.isNotEmpty() || bootConfig.spoofVersion.isNotEmpty()
            if (spoofEnabled && (bootConfig.spoofRelease.isEmpty() || bootConfig.spoofVersion.isEmpty())) {
                spoofFallbackRelease = SuSFSManager.getKernelSpoofRelease()
                spoofFallbackVersion = SuSFSManager.getKernelSpoofVersion()
            }

            buildLkmQuickUpdate(
                LkmQuickUpdateSnapshot(
                    isSafeMode = isSafeMode,
                    isLateLoadMode = isLateLoadMode,
                    lkmMode = lkmMode,
                    isLkmBundled = isLkmBundled,
                    isGkiDevice = isGki,
                    hasRoot = hasRoot,
                    currentKmi = currentKmi,
                    availablePartitions = availablePartitions,
                    defaultPartition = defaultPartition,
                    bootConfig = bootConfig,
                    spoofFallbackRelease = spoofFallbackRelease,
                    spoofFallbackVersion = spoofFallbackVersion,
                )
            )
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        LkmQuickUpdateResult.Fallback(LkmQuickUpdateFallback.PROBE_FAILED)
    }
}
