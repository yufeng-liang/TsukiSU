package com.sukisu.ultra.ui.screen.fastbootrescue

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sukisu.ultra.ui.util.getRootShell
import com.sukisu.ultra.ui.util.getSystemProperty
import com.topjohnwu.superuser.ShellUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 当前设备对 fastbootd 救援模式的真实支持情况。 */
internal data class FastbootRescueSupport(
    val dynamicPartitions: Boolean,
    val kernel: Boolean,
    val ksud: Boolean,
) {
    val allSupported: Boolean get() = dynamicPartitions && kernel && ksud
}

internal fun isDynamicPartitionsEnabled(value: String): Boolean =
    value.trim().lowercase() in setOf("1", "y", "yes", "on", "true")

/**
 * 检测当前环境是否满足救援模式的条件，口径与 ksud 启动时保持一致：
 * - 动态分区：读取 `ro.boot.dynamic_partitions`；
 * - 内核：已加载的内核/模块符号表里存在 `CHECK_FASTBOOTD` 的处理函数或判断函数；
 * - ksud：设备上实际会随开机运行的 `/data/adb/ksud` 二进制包含救援分支的日志字符串。
 */
internal suspend fun detectFastbootRescueSupport(): FastbootRescueSupport =
    withContext(Dispatchers.IO) {
        val dynamicPartitions = isDynamicPartitionsEnabled(
            getSystemProperty("ro.boot.dynamic_partitions"),
        )
        val kernel = runCatching {
            ShellUtils.fastCmdResult(
                getRootShell(),
                "grep -q -e do_check_fastbootd -e ksu_is_fastbootd_requested /proc/kallsyms",
            )
        }.getOrDefault(false)
        val ksud = runCatching {
            ShellUtils.fastCmdResult(
                getRootShell(),
                "grep -a -q 'fastbootd rescue' /data/adb/ksud 2>/dev/null || " +
                    "grep -a -q 'fastbootd rescue' /data/adb/ksu/bin/ksud 2>/dev/null",
            )
        }.getOrDefault(false)
        FastbootRescueSupport(
            dynamicPartitions = dynamicPartitions,
            kernel = kernel,
            ksud = ksud,
        )
    }

/** 进入说明页时检测一次；返回 null 表示还在检测中。 */
@Composable
internal fun rememberFastbootRescueSupport(): FastbootRescueSupport? {
    var support by remember { mutableStateOf<FastbootRescueSupport?>(null) }
    LaunchedEffect(Unit) {
        support = detectFastbootRescueSupport()
    }
    return support
}
