package com.sukisu.ultra.ui.component.miuix

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.sukisu.ultra.ui.theme.backgroundAwareCardColors
import top.yukonga.miuix.kmp.basic.CardColors
import top.yukonga.miuix.kmp.basic.CardDefaults

/**
 * 玻璃分组卡：与 [AppCard] 共用同一套底色与玻璃描边，仅作为语义化别名保留。
 *
 * 早期版本在这里用 glassPanel 画整块玻璃，但玻璃面板会用「模糊背景 + GlassMaterial 着色层」
 * 重画卡片身体，把卡片底色压成页面背景色（深色主题下就是纯黑），导致设置页卡片和主页卡片
 * 对不上。现在描边统一由 [appCardGlassRim] 提供，所有卡片观感一致。
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = CardDefaults.CornerRadius,
    insideMargin: PaddingValues = CardDefaults.InsideMargin,
    colors: CardColors = backgroundAwareCardColors(),
    content: @Composable ColumnScope.() -> Unit,
) {
    AppCard(
        modifier = modifier,
        cornerRadius = cornerRadius,
        insideMargin = insideMargin,
        colors = colors,
        content = content,
    )
}