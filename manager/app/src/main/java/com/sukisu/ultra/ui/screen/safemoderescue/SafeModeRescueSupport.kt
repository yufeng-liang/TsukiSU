package com.sukisu.ultra.ui.screen.safemoderescue

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sukisu.ultra.Natives
import com.sukisu.ultra.ui.util.getRootShell
import com.topjohnwu.superuser.ShellUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 当前设备对音量键安全模式（救砖）的真实支持情况。 */
internal data class SafeModeRescueSupport(
    /** 本次开机是否已经处于安全模式（Natives.isSafeMode）。 */
    val safeModeActive: Boolean,
    /** 是否以越狱模式（late-load）运行；该模式下内核会直接忽略音量键安全模式。 */
    val lateLoadMode: Boolean,
    val kernel: Boolean,
    val ksud: Boolean,
) {
    val runtimeOk: Boolean get() = !lateLoadMode

    val allSupported: Boolean get() = runtimeOk && kernel && ksud
}

/**
 * 检测当前环境是否满足音量键安全模式的条件，口径与内核/ksud 实际实现保持一致：
 * - 当前状态：读取 `Natives.isSafeMode`；
 * - 运行模式：越狱模式（late-load）下 `ksu_is_safe_mode()` 直接返回 false，按键不生效；
 * - 内核：已加载的内核/模块符号表里存在 `CHECK_SAFEMODE` 的处理函数或判断函数；
 * - ksud：设备上实际会随开机运行的 `/data/adb/ksud` 二进制包含安全模式分支的日志字符串。
 */
internal suspend fun detectSafeModeRescueSupport(): SafeModeRescueSupport =
    withContext(Dispatchers.IO) {
        val safeModeActive = runCatching { Natives.isSafeMode }.getOrDefault(false)
        val lateLoadMode = runCatching { Natives.isLateLoadMode }.getOrDefault(false)
        val kernel = runCatching {
            ShellUtils.fastCmdResult(
                getRootShell(),
                "grep -q -e do_check_safemode -e ksu_is_safe_mode /proc/kallsyms",
            )
        }.getOrDefault(false)
        val ksud = runCatching {
            ShellUtils.fastCmdResult(
                getRootShell(),
                "grep -a -q 'safe mode, skip post-fs-data scripts' /data/adb/ksud 2>/dev/null || " +
                    "grep -a -q 'safe mode, skip post-fs-data scripts' /data/adb/ksu/bin/ksud 2>/dev/null",
            )
        }.getOrDefault(false)
        SafeModeRescueSupport(
            safeModeActive = safeModeActive,
            lateLoadMode = lateLoadMode,
            kernel = kernel,
            ksud = ksud,
        )
    }

/** 进入说明页时检测一次；返回 null 表示还在检测中。 */
@Composable
internal fun rememberSafeModeRescueSupport(): SafeModeRescueSupport? {
    var support by remember { mutableStateOf<SafeModeRescueSupport?>(null) }
    LaunchedEffect(Unit) {
        support = detectSafeModeRescueSupport()
    }
    return support
}
