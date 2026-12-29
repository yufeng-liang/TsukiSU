package com.sukisu.ultra.ui.component.miuix

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.layout.DialogMotion
import top.yukonga.miuix.kmp.layout.DialogSurfaceScope
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.glass.glassDialogSurface

/**
 * miuix 普通弹窗的玻璃表面。
 *
 * 只有「悬浮玻璃」档且当前页登记了采样源时才返回玻璃表面；标准档、悬浮档返回 null，
 * OverlayDialog 退回原来的不透明底，档位口径与顶栏保持一致。
 *
 * [backdrop] 是可选的本页采样源；不传时沿用全局登记的栈顶页面层。页面能拿到自己的
 * 录制层时（例如弹窗里有二级下拉，可能把别的层压到栈顶）建议显式传入，锁定到本页。
 */
@Composable
fun miuixGlassDialogSurface(backdrop: Backdrop? = null) =
    if (isAppGlassDialogActive()) {
        rememberPageGlassBackdrop(backdrop ?: LocalGlassBackdrop)?.let { glassDialogSurface(backdrop = it) }
    } else {
        null
    }

/** 玻璃弹窗的官方动效：只有玻璃表面真正启用时才用 [DialogMotion.Glass]。 */
@Composable
fun miuixGlassDialogMotion(): DialogMotion =
    if (isAppGlassDialogActive()) DialogMotion.Glass else DialogMotion.Default

/**
 * 玻璃对话框容器，直接透传 MIUIX 官方 [OverlayDialog] 的 `show` 时机。
 *
 * 官方 demo 的写法是：弹窗组合常驻（不写 `if (visible) OverlayDialog(show = true, ...)`），
 * 点击外部、系统返回、取消或确认时，同一次点击里同时把业务状态改掉、把 `show` 置为 false；
 * [OverlayDialog] 组合仍然存活，于是会检测到 `show` 由 true 变 false 并正常播放退场动画。
 *
 * 本封装只做两件事：
 * 1. 要求调用方把弹窗常驻在组合树上，并用 `show` 显式驱动显隐（关闭时不要立刻卸载组合）；
 * 2. 保留 `dismiss` / `dismissAfter` 回调形状：二者都会立即触发外部 [onDismissRequest]
 *    或业务动作（不再延迟到动画结束），由调用方在同一次点击里把 `show` 置为 false。
 */
@Composable
fun MiuixAnimatedOverlayDialog(
    show: Boolean,
    onDismissRequest: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    title: String? = null,
    titleColor: Color = DialogDefaults.titleColor(),
    summary: String? = null,
    summaryColor: Color = DialogDefaults.summaryColor(),
    backgroundColor: Color = DialogDefaults.backgroundColor(),
    enableWindowDim: Boolean = true,
    outsideMargin: DpSize = DialogDefaults.outsideMargin,
    insideMargin: DpSize = DialogDefaults.insideMargin,
    defaultWindowInsetsPadding: Boolean = true,
    renderInRootScaffold: Boolean = true,
    maxWidth: Dp = DialogDefaults.MaxWidth,
    largeScreen: Boolean? = null,
    cornerRadius: Dp? = null,
    dimColor: Color = MiuixTheme.colorScheme.windowDimming,
    motion: DialogMotion = miuixGlassDialogMotion(),
    surface: (@Composable DialogSurfaceScope.() -> Modifier)? = miuixGlassDialogSurface(),
    dismissEnabled: Boolean = true,
    dismissOnOutsideTap: Boolean = true,
    content: @Composable (dismiss: () -> Unit, dismissAfter: (() -> Unit) -> Unit) -> Unit,
) {
    val latestOnDismissRequest by rememberUpdatedState(onDismissRequest)
    val latestDismissEnabled by rememberUpdatedState(dismissEnabled)
    val dismiss: () -> Unit = remember {
        { if (latestDismissEnabled) latestOnDismissRequest?.invoke() }
    }
    val dismissAfter: (() -> Unit) -> Unit = remember {
        { action -> if (latestDismissEnabled) action() }
    }

    OverlayDialog(
        show = show,
        modifier = modifier,
        title = title,
        titleColor = titleColor,
        summary = summary,
        summaryColor = summaryColor,
        backgroundColor = backgroundColor,
        enableWindowDim = enableWindowDim,
        onDismissRequest = if (onDismissRequest == null || !dismissOnOutsideTap) null else dismiss,
        outsideMargin = outsideMargin,
        insideMargin = insideMargin,
        defaultWindowInsetsPadding = defaultWindowInsetsPadding,
        renderInRootScaffold = renderInRootScaffold,
        maxWidth = maxWidth,
        largeScreen = largeScreen,
        cornerRadius = cornerRadius,
        dimColor = dimColor,
        motion = motion,
        surface = surface,
    ) {
        content(dismiss, dismissAfter)
    }
}
