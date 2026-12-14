package com.sukisu.ultra.ui.component.miuix

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassFloatingActionButton
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 与 Miuix `FloatingActionButton` 同签名的玻璃版 FAB。
 *
 * 各页面只要把 `import top.yukonga.miuix.kmp.basic.FloatingActionButton`
 * 换成 `import com.sukisu.ultra.ui.component.miuix.FloatingActionButton`，
 * 采样源优先使用调用方传入的当前页面录制层；未传时回退到全局采样源。
 * FAB 位于 AppScaffold 的独立浮层槽位，不在页面内容 layerBackdrop 的录制子树内，不会形成自采样。
 * 没有可用的采样源、或迷雾开关关闭时，退化为实心主色按钮。
 *
 * `shape`/`shadowElevation` 只用于无玻璃时的实色回退；玻璃分支的圆角与阴影
 * 由官方材质统一管理。
 */
@Composable
fun FloatingActionButton(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    shape: Shape = CircleShape,
    containerColor: Color = MiuixTheme.colorScheme.primary,
    shadowElevation: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    // FAB 在 AppScaffold 的独立浮层槽位，不在页面 layerBackdrop 录制子树内；
    // 优先使用调用方传入的当前页面采样层（多页共存时全局 holder 可能指向别的页面），
    // 普通背景直接用页面层，自定义背景才叠加应用背景，避免按钮采成透明。
    val effectiveBackdrop = rememberPageGlassBackdrop(backdrop ?: LocalGlassBackdrop)
    val useGlass = isAppGlassEffectAvailable(effectiveBackdrop)
    if (useGlass && onLongClick == null) {
        GlassFloatingActionButton(
            onClick = onClick,
            modifier = modifier,
            backdrop = effectiveBackdrop,
            fill = containerColor,
            content = content,
        )
    } else if (useGlass) {
        // 官方玻璃 FAB 只暴露单击，长按交给内容层自己处理，同时保留玻璃外观。
        GlassFloatingActionButton(
            onClick = {},
            modifier = modifier,
            backdrop = effectiveBackdrop,
            fill = containerColor,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // 涟漪画在节点的矩形边界里，不裁就变成方块压在圆形按钮上（四个角最明显）。
                    .clip(CircleShape)
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick),
                contentAlignment = Alignment.Center,
            ) {
                content()
            }
        }
    } else {
        // 没有可用的应用背景层或迷雾关闭时，保持实心主色，避免浅色页面上出现
        // “白色透明圆＋白加号”这种几乎看不见的按钮。
        Surface(
            shape = shape,
            color = containerColor,
            contentColor = MiuixTheme.colorScheme.onPrimary,
            shadowElevation = shadowElevation.coerceAtLeast(2.dp),
            // 官方玻璃 FAB 内部固定 56.dp；实色回退也必须固定尺寸，
            // 否则 AppScaffold 的 floatingActionButton 槽会用最大约束把它拉成整屏大圆。
            modifier = modifier.size(56.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // 涟漪画在节点的矩形边界里，不裁就变成方块压在圆形按钮上（四个角最明显）。
                    .clip(CircleShape)
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick),
                contentAlignment = Alignment.Center,
            ) {
                content()
            }
        }
    }
}
