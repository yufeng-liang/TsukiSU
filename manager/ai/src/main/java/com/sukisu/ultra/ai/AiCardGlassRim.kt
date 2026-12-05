package com.sukisu.ultra.ai

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.edgeStroke
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * ai 模块卡片用的玻璃高光，参数与 app 模块的 [appCardGlassRim] 完全一致：
 * 官方 [GlassEdgeStrokes.forTheme] 描边，不做额外加强。
 *
 * ai 是独立模块、不能引用 app 的 ui 组件，所以这里保留一份同参实现。
 */
@Composable
fun Modifier.aiCardGlassRim(cornerRadius: Dp): Modifier {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    return edgeStroke(
        shape = RoundedCornerShape(cornerRadius),
        stroke = GlassEdgeStrokes.forTheme(isDark),
    )
}