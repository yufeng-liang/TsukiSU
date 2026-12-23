package com.sukisu.ultra.ai

import android.os.Build
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * 同步全屏 Dialog 自己窗口里的状态栏 / 导航栏图标深浅，并可按需隐藏状态栏。
 *
 * Compose 的 Dialog 跑在独立 Window 上，主题里的 WindowInsetsControllerCompat 只改了 Activity 的窗口，
 * 所以 decorFitsSystemWindows = false 的全屏弹层状态栏图标不会跟着页面反色（浅色页面上仍是白字，几乎看不见）。
 * 这里直接取内容 View 所在窗口的 controller 单独设置；Dialog 关闭后窗口随之销毁，Activity 自己的状态栏不受影响。
 * dispose 时会恢复状态栏显示并还原图标深浅，避免部分 ROM 残留沉浸态。
 *
 * 注意：隐藏 / 显示状态栏是整块屏幕的全局状态，在 Dialog 里 hide 之后 Activity 窗口拿到的实时 WindowInsets
 * 也会跟着变 0。所以宿主页面、公共骨架和浮层自己的控件都统一用 [com.sukisu.ultra.ui.util.StableInsets] 里
 * 的 stable* insets（*IgnoringVisibility）算留白，并且 MainActivity 在内容视图入口用
 * [com.sukisu.ultra.ui.util.stabilizeSystemBarInsets] 把整棵 Compose 树的系统栏 insets 固定成「一直显示时」
 * 的大小 —— 这样看图隐藏状态栏时，页面高度（包括 MIUIX TopAppBar 这类读库内实时 insets 的组件）才不会跳。
 *
 * Android 11（API 30）以下不支持上面的 insets 改写，隐藏状态栏会让宿主页面跟着变高变矮，
 * 所以低版本退化为「不隐藏状态栏」：图标常驻在顶部深色底上，但页面不跳。
 *
 * @param darkTheme true = 深色背景 → 系统栏用浅色图标；false = 浅色背景 → 系统栏用深色图标。
 * @param hideStatusBar true = 隐藏状态栏（全屏看图用，仅 Android 11+ 生效），下滑顶部可临时唤出。
 */
@Composable
internal fun DialogSystemBarAppearance(
    darkTheme: Boolean,
    hideStatusBar: Boolean = false,
) {
    val view = LocalView.current
    DisposableEffect(view, darkTheme, hideStatusBar) {
        var originalAppearance: Pair<Boolean, Boolean>? = null
        val apply: () -> Unit = {
            ViewCompat.getWindowInsetsController(view)?.let { controller ->
                if (originalAppearance == null) {
                    originalAppearance =
                        controller.isAppearanceLightStatusBars to controller.isAppearanceLightNavigationBars
                }
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
                if (hideStatusBar && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    controller.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(WindowInsetsCompat.Type.statusBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.statusBars())
                }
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
        onDispose {
            view.removeOnAttachStateChangeListener(listener)
            ViewCompat.getWindowInsetsController(view)?.let { controller ->
                controller.show(WindowInsetsCompat.Type.statusBars())
                originalAppearance?.let { (statusBarsLight, navigationBarsLight) ->
                    controller.isAppearanceLightStatusBars = statusBarsLight
                    controller.isAppearanceLightNavigationBars = navigationBarsLight
                }
            }
        }
    }
}