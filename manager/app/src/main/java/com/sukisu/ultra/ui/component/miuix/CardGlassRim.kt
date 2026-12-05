package com.sukisu.ultra.ui.component.miuix

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.edgeStroke
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 卡片玻璃高光：在卡片内容之上描一圈官方 EdgeStroke（[GlassEdgeStrokes.forTheme]）。
 *
 * 不用整个 glassPanel 是因为玻璃面板会用「模糊背景 + GlassMaterial 着色层」重画卡片身体，
 * 把卡片自己的底色盖掉（深色主题下就是纯黑）；这里只借用官方描边材质，底色仍由 CardColors 决定。
 */
@Composable
fun Modifier.appCardGlassRim(cornerRadius: Dp = CardDefaults.CornerRadius): Modifier {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    return edgeStroke(
        shape = RoundedCornerShape(cornerRadius),
        stroke = GlassEdgeStrokes.forTheme(isDark),
    )
}