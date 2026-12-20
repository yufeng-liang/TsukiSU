package com.sukisu.ultra.ai

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat

/**
 * 同步全屏 Dialog 自己窗口里的状态栏 / 导航栏图标深浅。
 *
 * Compose 的 Dialog 跑在独立 Window 上，主题里的 WindowInsetsControllerCompat 只改了 Activity 的窗口，
 * 所以 decorFitsSystemWindows = false 的全屏弹层状态栏图标不会跟着页面反色（浅色页面上仍是白字，几乎看不见）。
 * 这里直接取内容 View 所在窗口的 controller 单独设置；Dialog 关闭后窗口随之销毁，不需要恢复。
 *
 * @param darkTheme true = 深色背景 → 系统栏用浅色图标；false = 浅色背景 → 系统栏用深色图标。
 */
@Composable
internal fun DialogSystemBarAppearance(darkTheme: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, darkTheme) {
        val apply: () -> Unit = {
            ViewCompat.getWindowInsetsController(view)?.let { controller ->
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
        val listener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                apply()
            }

            override fun onViewDetachedFromWindow(v: View) = Unit
        }
        apply()
        view.addOnAttachStateChangeListener(listener)
        onDispose { view.removeOnAttachStateChangeListener(listener) }
    }
}