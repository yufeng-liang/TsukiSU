package com.sukisu.ultra.ui.util

import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.nav.transition.navGraphicsTransition

/**
 * Navigation transition used while a custom background image is active.
 *
 * Keeps the standard miuix slide/parallax, but fades the covered page out as it gets covered.
 * Since pages render transparently over the global background, this prevents the previous
 * destination from showing through once the transition has settled.
 */
val BackgroundNavTransition = navGraphicsTransition { scope ->
    val width = scope.layoutSize.width.toFloat()
    val depth = scope.relativeDepth
    val rtl = scope.layoutDirection == LayoutDirection.Rtl
    if (depth <= 0f) {
        translationX = ((if (rtl) -1f else 1f) * (-depth).coerceIn(0f, 1f) * width).roundToInt().toFloat()
    } else {
        val progress = depth.coerceIn(0f, 1f)
        translationX = (if (rtl) 1f else -1f) * progress * width * 0.25f
        // 推入时让旧页随进度淡出，而不是瞬间 alpha=0：后者在自定义背景（页面本身透明）
        // 下只剩新页滑入，观感像“闪一下就过去了”。渐隐到 0 同样不会在转场结束后残留旧页。
        alpha = 1f - progress
    }
}
