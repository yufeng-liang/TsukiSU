package com.sukisu.ultra.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.sukisu.ultra.ui.theme.isInDarkTheme

/**
 * 胶囊进度填充：背景为轨道色，前景按进度从左到右实心填充。
 *
 * 内容会绘制两层：未填充部分使用调用方传入的 contentColor；已填充部分裁切后使用白色，
 * 保证图标和百分比在实心填充区域上仍有清晰对比度。
 *
 * 用在模块更新/模块仓库下载按钮上；胶囊按内容尺寸自适应，调用方可以用 padding
 * 控制大小，不再要求与按钮同尺寸。
 */
@Composable
fun ProgressFillCapsule(
    progress: Float,
    trackColor: Color,
    fillColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(50),
    /** 不可见的定宽占位内容（通常是最大样例，例如「100%」）；与 [content] 同结构时胶囊宽度不会随数字位数抖动。 */
    stableContent: (@Composable (Color) -> Unit)? = null,
    content: @Composable (Color) -> Unit,
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 220),
        label = "ProgressFillCapsule",
    )
    val isDarkTheme = isInDarkTheme()
    Box(
        modifier = modifier
            .clip(shape)
            .drawWithContent {
                drawRect(trackColor)
                if (animatedProgress > 0f) {
                    val fillSize = Size(size.width * animatedProgress, size.height)
                    drawRect(
                        color = fillColor,
                        size = fillSize,
                    )
                    // 深色主题下主题色通常偏亮，叠一层暗色遮罩后再放白字，避免白字发灰看不清。
                    if (isDarkTheme) {
                        drawRect(
                            color = Color.Black.copy(alpha = 0.55f),
                            size = fillSize,
                        )
                    }
                }
                drawContent()
            },
        contentAlignment = Alignment.Center,
    ) {
        if (stableContent != null) {
            Box(
                modifier = Modifier
                    .graphicsLayer { alpha = 0f }
                    .clearAndSetSemantics { }
            ) {
                stableContent(contentColor)
            }
        }
        content(contentColor)

        // 第二层内容只绘制在实心填充区域内，并用白色覆盖，形成随进度推进的对比色裁切效果。
        // 它只是视觉副本，清掉语义，避免读屏把同一段「下载中 42%」读两遍。
        Box(
            modifier = Modifier
                .matchParentSize()
                .clearAndSetSemantics { }
                .drawWithContent {
                    if (animatedProgress > 0f) {
                        clipRect(right = size.width * animatedProgress) {
                            this@drawWithContent.drawContent()
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            content(Color.White)
        }
    }
}
