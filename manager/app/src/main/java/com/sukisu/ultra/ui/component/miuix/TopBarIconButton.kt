package com.sukisu.ultra.ui.component.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import com.sukisu.ultra.ui.theme.LocalTopBarPillFade
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.IconButtonDefaults
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 标记当前组合是否位于项目封装的玻璃顶栏 [GlassMiuixTopAppBar] 的槽位里。
 * 顶栏槽位里的 [TopBarIconButton] 据此选用官方 GlassIconButton。
 */
internal val LocalInGlassTopBar = compositionLocalOf { false }

/**
 * 顶栏图标按钮：玻璃顶栏槽位里用官方 [GlassIconButton]（自动继承顶栏的采样源、材质、
 * 描边、阴影，以及滚动淡入和搜索切换时的缩放/模糊动效）；其他样式与禁用态用官方
 * Miuix [IconButton]。
 */
@Composable
fun TopBarIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    holdDownState: Boolean = false,
    minWidth: Dp = IconButtonDefaults.MinWidth,
    minHeight: Dp = IconButtonDefaults.MinHeight,
    content: @Composable () -> Unit,
) {
    if (LocalInGlassTopBar.current) {
        if (LocalTopBarPillFade.current && enabled) {
            GlassIconButton(
                onClick = onClick,
                modifier = modifier,
                content = content,
            )
        } else {
            // 官方 GlassIconButton 的底板显隐跟随顶栏滚动进度，没有强制常显的参数，也没有
            // enabled 参数；用户关掉「顶栏按钮背景随滚动淡入」或按钮禁用时，沿用同款
            // 材质/描边把底板常显地画出来，内容按调用方给定尺寸直接绘制，不再二次缩放。
            GlassTopBarIconSurfaceAlwaysVisible {
                IconButton(
                    onClick = onClick,
                    modifier = modifier,
                    enabled = enabled,
                    holdDownState = holdDownState,
                    minWidth = minWidth,
                    minHeight = minHeight,
                    content = content,
                )
            }
        }
    } else {
        IconButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            holdDownState = holdDownState,
            minWidth = minWidth,
            minHeight = minHeight,
            content = content,
        )
    }
}

/**
 * 常显玻璃底板：复用官方 GlassTopAppBar 的按钮材质、描边与阴影（仅用于「关闭滚动淡入」）。
 */
@Composable
private fun GlassTopBarIconSurfaceAlwaysVisible(
    content: @Composable () -> Unit,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    var contentSize by remember { mutableStateOf(IntSize.Zero) }
    val hasContent = contentSize.width > 0 && contentSize.height > 0
    val buttonShape = remember { GlassShape(GlassTopAppBarDefaults.ButtonSize / 2) }
    Box(
        modifier = if (hasContent) {
            Modifier.sizeIn(
                minWidth = GlassTopAppBarDefaults.ButtonSize,
                minHeight = GlassTopAppBarDefaults.ButtonSize,
            )
        } else {
            Modifier
        },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .glassPanel(
                    backdrop = LocalGlassBarBackdrop.current,
                    shape = buttonShape,
                    style = GlassDefaults.style(isDark),
                    material = GlassTopAppBarDefaults.buttonMaterial(),
                    stroke = GlassTopAppBarDefaults.buttonStroke(),
                    shading = false,
                    fallback = Modifier.clip(buttonShape).background(GlassTopAppBarDefaults.buttonFill()),
                ),
        )
        Box(
            modifier = Modifier.onSizeChanged { contentSize = it },
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}