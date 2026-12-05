package com.sukisu.ultra.ai

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView

/**
 * 刷入期间保持屏幕常亮。
 *
 * 模块脚本常常停在「按音量键/电源键继续」等用户操作，这段等待可能有几十秒；屏幕自己熄掉之后
 * 用户看不到提示，脚本就一直挂在那里，最后只能超时。电源键本身是系统级熄屏键，App 拦不住
 * 也不该拦，这里只保证「用户没操作时屏幕不会自己黑」。
 *
 * 用计数器而不是直接赋值：卡片与全屏浮层可能同时处于活跃状态，任何一方销毁时都不能替另一方
 * 关掉常亮。
 */
private var keepScreenOnHolders = 0

@Composable
internal fun AiKeepScreenOn(active: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, active) {
        if (active) {
            keepScreenOnHolders++
            view.keepScreenOn = true
        }
        onDispose {
            if (active) {
                keepScreenOnHolders = (keepScreenOnHolders - 1).coerceAtLeast(0)
                if (keepScreenOnHolders == 0) view.keepScreenOn = false
            }
        }
    }
}
