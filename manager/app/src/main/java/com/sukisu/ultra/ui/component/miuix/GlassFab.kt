package com.sukisu.ultra.ui.component.miuix

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.glass.GlassFloatingActionButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 与 Miuix `FloatingActionButton` 同签名的玻璃版 FAB。
 *
 * 各页面只要把 `import top.yukonga.miuix.kmp.basic.FloatingActionButton`
 * 换成 `import com.sukisu.ultra.ui.component.miuix.FloatingActionButton`，
 * 采样源自动取当前页登记的 backdrop（[LocalGlassBackdrop]）；backdrop 为空时
 * 官方组件会退化成实心主色，行为与老设备一致。
 *
 * 保留 `shape`/`shadowElevation` 参数只是为了让调用点不用改：玻璃 FAB 的圆角与
 * 阴影由官方材质统一管理，传进来的值不再生效。
 */
@Composable
@Suppress("UNUSED_PARAMETER")
fun FloatingActionButton(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    containerColor: Color = MiuixTheme.colorScheme.primary,
    shadowElevation: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    if (onLongClick == null) {
        GlassFloatingActionButton(
            onClick = onClick,
            modifier = modifier,
            backdrop = LocalGlassBackdrop,
            fill = containerColor,
            content = content,
        )
    } else {
        // 官方玻璃 FAB 只暴露单击，长按交给内容层自己处理，同时保留玻璃外观。
        GlassFloatingActionButton(
            onClick = {},
            modifier = modifier,
            backdrop = LocalGlassBackdrop,
            fill = containerColor,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick),
                contentAlignment = Alignment.Center,
            ) {
                content()
            }
        }
    }
}
