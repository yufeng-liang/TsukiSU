package com.sukisu.ultra.ui.util

import android.os.Build
import android.view.View
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.ui.Modifier
import androidx.core.view.WindowInsetsCompat
import java.util.WeakHashMap

/**
 * 「按系统栏显示时的尺寸算」的稳定系统栏 insets。
 *
 * 全屏看图会把状态栏隐藏（沉浸式）。系统栏显隐是整块屏幕的全局状态：隐藏期间各窗口拿到的实时
 * WindowInsets 里 statusBars 会变成 0，页面若直接读实时的 systemBars / safeDrawing /
 * statusBarsPadding()，padding 就会跟着变，页面高度跳一下；退出看图时状态栏回来又跳回去。
 *
 * 这里的 *IgnoringVisibility 系列取的是「该系统栏就算一直显示时会占多大」，不随显隐变化。
 * 页面骨架、顶栏、底栏、浮层控件统一用它留白，状态栏临时隐藏 / 显示时布局保持不动。
 * 键盘（ime）没有这个版本，而且键盘弹起本就该改布局，所以下面组合 safeDrawing 时 ime 仍取实时值。
 */
val WindowInsets.Companion.stableSystemBars: WindowInsets
    @Composable
    @NonRestartableComposable
    @OptIn(ExperimentalLayoutApi::class)
    get() = WindowInsets.systemBarsIgnoringVisibility

/** [WindowInsets.statusBars] 的稳定版：状态栏隐藏时仍按显示时的高度算。 */
val WindowInsets.Companion.stableStatusBars: WindowInsets
    @Composable
    @NonRestartableComposable
    @OptIn(ExperimentalLayoutApi::class)
    get() = WindowInsets.statusBarsIgnoringVisibility

/** [WindowInsets.navigationBars] 的稳定版：导航栏隐藏时仍按显示时的高度算。 */
val WindowInsets.Companion.stableNavigationBars: WindowInsets
    @Composable
    @NonRestartableComposable
    @OptIn(ExperimentalLayoutApi::class)
    get() = WindowInsets.navigationBarsIgnoringVisibility

/** [WindowInsets.safeDrawing] 的稳定版：系统栏取显示时的尺寸，ime（键盘）仍保持实时。 */
val WindowInsets.Companion.stableSafeDrawing: WindowInsets
    @Composable
    @NonRestartableComposable
    @OptIn(ExperimentalLayoutApi::class)
    get() = WindowInsets.systemBarsIgnoringVisibility
        .union(WindowInsets.ime)
        .union(WindowInsets.displayCutout)

/**
 * Material3 的 `WindowInsets.systemBarsForVisualComponents`（= systemBars ∪ displayCutout）的稳定版。
 * Scaffold / TopAppBar 的默认 insets 用的就是它，替换成这个版本后默认参数也稳定。
 */
val WindowInsets.Companion.stableSystemBarsForVisualComponents: WindowInsets
    @Composable
    @NonRestartableComposable
    @OptIn(ExperimentalLayoutApi::class)
    get() = stableSystemBars.union(WindowInsets.displayCutout)

@Composable
fun Modifier.stableSystemBarsPadding(): Modifier =
    windowInsetsPadding(WindowInsets.stableSystemBars)

@Composable
fun Modifier.stableStatusBarsPadding(): Modifier =
    windowInsetsPadding(WindowInsets.stableStatusBars)

@Composable
fun Modifier.stableNavigationBarsPadding(): Modifier =
    windowInsetsPadding(WindowInsets.stableNavigationBars)

@Composable
fun Modifier.stableSafeDrawingPadding(): Modifier =
    windowInsetsPadding(WindowInsets.stableSafeDrawing)

/**
 * 模块 WebUI 通过 JS `fullScreen(true)` 在同一个 Activity 窗口里隐藏系统栏，并希望页面拿到实时 insets
 * （状态栏隐藏后顶部立刻变 0）自己铺满全屏。这是全项目唯一需要绕过「系统栏 insets 稳定化」的场景：
 * 置为 true 时 MainActivity 的根拦截器只对它所在的那个窗口原样放行实时 insets；退出全屏 / 离开 WebUI 页面时复位。
 *
 * 按窗口（DecorView）分别记录：新 Activity 实例天然是默认关闭状态，弱引用表也不会持有已销毁的窗口。
 * 按约定只在主线程读写；下面仍对弱引用表加锁，防御异常跨线程调用或并发访问。
 */
private val passthroughWindows = WeakHashMap<View, Boolean>()
private val passthroughLock = Any()

fun setSystemBarInsetsPassthrough(decorView: View, passthrough: Boolean) {
    synchronized(passthroughLock) {
        if (passthrough) {
            passthroughWindows[decorView] = true
        } else {
            passthroughWindows.remove(decorView)
        }
    }
}

fun isSystemBarInsetsPassthrough(decorView: View): Boolean = synchronized(passthroughLock) {
    passthroughWindows[decorView] == true
}

/**
 * 把一个窗口的实时 [WindowInsetsCompat] 改写成「状态栏 / 导航栏一直可见」的稳定版本：
 * 可见性强制为 true，尺寸取显示时的大小（getInsetsIgnoringVisibility），键盘 ime 等其余类型原样保留。
 *
 * 用途：挂在 Activity 内容视图（android.R.id.content）的 OnApplyWindowInsetsListener 上，
 * 让整棵 Compose 树（包括 MIUIX TopAppBar 这类内部直接写死 WindowInsets.systemBars、参数改不掉的
 * 第三方组件）拿到的系统栏 insets 始终稳定。只在 Android 11（API 30）及以上生效——低版本没有
 * WindowInsets.Builder.setInsets(type) / setVisible，compat 的覆写对状态栏不生效，原样返回。
 */
fun stabilizeSystemBarInsets(insets: WindowInsetsCompat): WindowInsetsCompat {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return insets
    val statusBars = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars())
    val navigationBars = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars())
    return WindowInsetsCompat.Builder(insets)
        .setInsets(WindowInsetsCompat.Type.statusBars(), statusBars)
        .setVisible(WindowInsetsCompat.Type.statusBars(), true)
        .setInsets(WindowInsetsCompat.Type.navigationBars(), navigationBars)
        .setVisible(WindowInsetsCompat.Type.navigationBars(), true)
        .build()
}