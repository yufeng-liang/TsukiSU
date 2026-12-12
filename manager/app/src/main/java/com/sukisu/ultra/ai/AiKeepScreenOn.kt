package com.sukisu.ultra.ai

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect

/**
 * 刷入期间保持屏幕常亮。
 *
 * 模块脚本常常停在「按音量键/电源键继续」等用户操作，这段等待可能有几十秒；屏幕自己熄掉之后
 * 用户看不到提示，脚本就一直挂在那里，最后只能超时。电源键本身是系统级熄屏键，App 拦不住
 * 也不该拦，这里只保证「用户没操作时屏幕不会自己黑」。
 *
 * 挂在 Activity 的 Window 上，而不是某个 View 上：刷入卡片在聊天 LazyColumn 里，用户上滑把卡片
 * 滚出视口后 item 会被回收，挂在 View 上的常亮随之失效，而刷入其实还在跑。Window 级别的标记
 * 不受列表回收影响，整页只有一个，也不需要引用计数。
 * 调用点只保留 AiChatScreen 一处，避免同一标记被多处 add/clear 互相踩。
 */
@Composable
internal fun AiKeepScreenOn(active: Boolean) {
    val activity = LocalActivity.current
    DisposableEffect(activity, active) {
        val window = activity?.window
        if (active) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            if (active) window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}
