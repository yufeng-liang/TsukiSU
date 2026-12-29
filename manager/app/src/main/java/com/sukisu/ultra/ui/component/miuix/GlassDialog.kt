package com.sukisu.ultra.ui.component.miuix

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
 * 带退场动画保障的玻璃对话框容器。
 *
 * MIUIX 的 [OverlayDialog] 只有在组合仍然存活、且 `show` 从 true 变成 false 时才会播放退场动画。
 * 项目里大量弹窗写成 `if (visible) OverlayDialog(show = true, ...)`，点击外部或取消后父级状态
 * 立刻变为 false，把整个弹窗组合直接移除，退场动画来不及运行就消失了。
 *
 * 这个封装把“请求关闭”和“真正从界面移除”拆成两步：
 * 1. [content] 收到一个 `dismiss` 回调，点击外部、返回键或取消按钮都先调用它；
 * 2. 容器先把内部的 `show` 置为 false，让 [OverlayDialog] 正常播放退场动画；
 * 3. 动画结束（`onDismissFinished`）后才调用外部 [onDismissRequest]，父级这时再移除弹窗。
 *
 * 对于一直组合、直接传 `show = state` 的调用方，外部把 show 置 false 也会照常触发退场动画，
 * 只是不再重复通知 [onDismissRequest]。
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
    var visible by remember { mutableStateOf(show) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val latestOnDismissRequest by rememberUpdatedState(onDismissRequest)
    val latestDismissEnabled by rememberUpdatedState(dismissEnabled)

    LaunchedEffect(show) {
        if (show) {
            visible = true
            pendingAction = null
        } else {
            visible = false
        }
    }

    val requestDismiss: ((() -> Unit)?) -> Unit = remember {
        { action ->
            if (latestDismissEnabled && visible) {
                pendingAction = action ?: latestOnDismissRequest
                visible = false
            }
        }
    }

    val dismiss: () -> Unit = remember { { requestDismiss(null) } }

    val dismissAfter: (() -> Unit) -> Unit = remember { { action -> requestDismiss(action) } }

    OverlayDialog(
        show = visible,
        modifier = modifier,
        title = title,
        titleColor = titleColor,
        summary = summary,
        summaryColor = summaryColor,
        backgroundColor = backgroundColor,
        enableWindowDim = enableWindowDim,
        onDismissRequest = if (onDismissRequest == null || !dismissOnOutsideTap) null else dismiss,
        onDismissFinished = {
            val action = pendingAction
            if (action != null) {
                pendingAction = null
                action()
            }
        },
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
