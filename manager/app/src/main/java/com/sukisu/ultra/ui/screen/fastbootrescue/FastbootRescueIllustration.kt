package com.sukisu.ultra.ui.screen.fastbootrescue

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.theme.isInDarkTheme

/**
 * 说明页插画的配色，由 Material / Miuix 两套主题各自把语义色映射进来。
 * 插画本身不读取任何主题单例，保证两套皮肤、深浅色和自定义配色下的观感一致。
 */
@Immutable
internal data class RescueIllustrationPalette(
    val accent: Color,
    val phoneBody: Color,
    val phoneScreen: Color,
    val onSurface: Color,
    val calloutSurface: Color,
    val keyMuted: Color,
    /** 机身外沿与侧键的描边色（已带透明度）。 */
    val phoneStroke: Color,
    /** 屏幕玻璃边缘的描边色（已带透明度）。 */
    val screenStroke: Color,
    /** 说明气泡的轻投影色（已带透明度）。 */
    val calloutShadow: Color,
)

/**
 * 按当前明暗组装插画配色，两套皮肤只传各自的语义色。
 *
 * 深浅色差异集中在这里，避免两个调用点各写一份后再次漂移：
 * - 投影一律用黑色压暗。深色模式下 onSurface 是浅色，拿它当阴影会变成一圈灰白光晕。
 * - 深色下机身与屏幕描边换成低透明度的 onSurface 细边（微亮轮廓），不再直接透出中性灰的
 *   outline——深色卡片上那种灰线会像发白的硬边框。
 */
@Composable
internal fun rememberRescueIllustrationPalette(
    accent: Color,
    phoneScreen: Color,
    calloutSurface: Color,
    onSurface: Color,
    outline: Color,
): RescueIllustrationPalette {
    val dark = isInDarkTheme()
    return remember(accent, phoneScreen, calloutSurface, onSurface, outline, dark) {
        if (dark) {
            RescueIllustrationPalette(
                accent = accent,
                phoneBody = onSurface.copy(alpha = 0.10f),
                phoneScreen = phoneScreen,
                onSurface = onSurface,
                calloutSurface = calloutSurface,
                keyMuted = outline.copy(alpha = 0.55f),
                phoneStroke = onSurface.copy(alpha = 0.14f),
                screenStroke = onSurface.copy(alpha = 0.07f),
                calloutShadow = Color.Black.copy(alpha = 0.30f),
            )
        } else {
            RescueIllustrationPalette(
                accent = accent,
                phoneBody = onSurface.copy(alpha = 0.09f),
                phoneScreen = phoneScreen,
                onSurface = onSurface,
                calloutSurface = calloutSurface,
                keyMuted = outline.copy(alpha = 0.5f),
                phoneStroke = outline.copy(alpha = 0.35f),
                screenStroke = outline.copy(alpha = 0.19f),
                calloutShadow = Color.Black.copy(alpha = 0.07f),
            )
        }
    }
}

/**
 * fastbootd 救援说明页的顶部示意图。
 *
 * 画面结构：左侧一台中性灰机身、窄边框的简约手机，右侧紧挨着三颗独立侧键：
 * 音量上键高亮并在右侧直接标注「音量上键 连按 3 次」，下方依次是音量下键、电源键；
 * 右下角的说明气泡用一条不带圆点的曲线箭头指向屏幕中的 fastbootd 标识。
 * 纯 Canvas 矢量绘制，不依赖位图资源。
 */
@Composable
internal fun FastbootRescueIllustration(
    palette: RescueIllustrationPalette,
    modifier: Modifier = Modifier,
) {
    val volumeUpLabel = stringResource(R.string.fastboot_rescue_diagram_press)
    val resultLabel = stringResource(R.string.fastboot_rescue_diagram_result)
    val screenLabel = stringResource(R.string.fastboot_rescue_diagram_screen)
    val volumeDownLabel = stringResource(R.string.fastboot_rescue_diagram_volume_down)
    val powerLabel = stringResource(R.string.fastboot_rescue_diagram_power)
    val description = stringResource(R.string.fastboot_rescue_illustration_desc)

    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val maxResultTextWidthPx = with(density) { 108.dp.roundToPx() }
    val maxUpLabelWidthPx = with(density) { 132.dp.roundToPx() }
    val maxKeyLabelWidthPx = with(density) { 66.dp.roundToPx() }

    val resultStyle = TextStyle(
        color = palette.onSurface,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 16.5.sp,
    )
    val upLabelStyle = TextStyle(
        color = palette.accent,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.SemiBold,
    )
    val keyLabelStyle = TextStyle(
        color = palette.onSurface.copy(alpha = 0.62f),
        fontSize = 10.sp,
        fontWeight = FontWeight.Medium,
    )
    val screenStyle = TextStyle(
        color = palette.accent,
        fontSize = 9.5.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.Monospace,
    )

    val resultLayout = remember(textMeasurer, resultLabel, resultStyle, maxResultTextWidthPx) {
        textMeasurer.measure(
            text = resultLabel,
            style = resultStyle,
            constraints = Constraints(maxWidth = maxResultTextWidthPx),
        )
    }
    val screenLayout = remember(textMeasurer, screenLabel, screenStyle) {
        textMeasurer.measure(text = screenLabel, style = screenStyle)
    }
    val volumeUpLayout = remember(textMeasurer, volumeUpLabel, upLabelStyle, maxUpLabelWidthPx) {
        textMeasurer.measure(
            text = volumeUpLabel,
            style = upLabelStyle,
            constraints = Constraints(maxWidth = maxUpLabelWidthPx),
        )
    }
    val volumeDownLayout = remember(textMeasurer, volumeDownLabel, keyLabelStyle, maxKeyLabelWidthPx) {
        textMeasurer.measure(
            text = volumeDownLabel,
            style = keyLabelStyle,
            constraints = Constraints(maxWidth = maxKeyLabelWidthPx),
        )
    }
    val powerLayout = remember(textMeasurer, powerLabel, keyLabelStyle, maxKeyLabelWidthPx) {
        textMeasurer.measure(
            text = powerLabel,
            style = keyLabelStyle,
            constraints = Constraints(maxWidth = maxKeyLabelWidthPx),
        )
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1.42f)
            .semantics { contentDescription = description },
    ) {
        val w = size.width
        val h = size.height

        // ── 手机尺寸基准 ───────────────────────────────────────────────────────
        val phoneH = h * 0.82f
        val phoneW = phoneH * 0.48f
        val phoneCenterX = w * 0.255f
        val phoneLeft = phoneCenterX - phoneW / 2f
        val phoneTop = h * 0.09f
        val phoneRight = phoneLeft + phoneW
        val phoneBottom = phoneTop + phoneH

        // ── 手机机身：中性色平面机身，不使用渐变填充，也不加底部投影 ───────────────
        val bodyRadiusPx = phoneW * 0.22f
        val bodyRadius = CornerRadius(bodyRadiusPx, bodyRadiusPx)
        drawRoundRect(
            color = palette.phoneBody,
            topLeft = Offset(phoneLeft, phoneTop),
            size = Size(phoneW, phoneH),
            cornerRadius = bodyRadius,
        )
        drawRoundRect(
            color = palette.phoneStroke,
            topLeft = Offset(phoneLeft, phoneTop),
            size = Size(phoneW, phoneH),
            cornerRadius = bodyRadius,
            style = Stroke(width = 1.1.dp.toPx()),
        )

        // ── 屏幕：窄边框全面屏 + 居中挖孔前摄，屏幕本身保持纯色 ───────────────────
        // 上下边框按与左右相同的像素厚度收缩，四边等宽。
        val bezel = phoneW * 0.045f
        val screenLeft = phoneLeft + bezel
        val screenTop = phoneTop + bezel
        val screenRight = phoneRight - bezel
        val screenBottom = phoneBottom - bezel
        val screenSize = Size(screenRight - screenLeft, screenBottom - screenTop)
        val screenRadiusPx = phoneW * 0.18f
        val screenRadius = CornerRadius(screenRadiusPx, screenRadiusPx)
        val screenCenterX = (screenLeft + screenRight) / 2f

        drawRoundRect(
            color = palette.phoneScreen,
            topLeft = Offset(screenLeft, screenTop),
            size = screenSize,
            cornerRadius = screenRadius,
        )
        drawRoundRect(
            color = palette.screenStroke,
            topLeft = Offset(screenLeft, screenTop),
            size = screenSize,
            cornerRadius = screenRadius,
            style = Stroke(width = 0.8.dp.toPx()),
        )

        // 挖孔前摄
        val cameraCenter = Offset(screenCenterX, screenTop + 7.dp.toPx())
        drawCircle(
            color = palette.onSurface.copy(alpha = 0.48f),
            radius = 2.1.dp.toPx(),
            center = cameraCenter,
        )
        drawCircle(
            color = palette.phoneScreen.copy(alpha = 0.55f),
            radius = 0.7.dp.toPx(),
            center = Offset(cameraCenter.x - 0.65.dp.toPx(), cameraCenter.y - 0.65.dp.toPx()),
        )

        // 屏幕中央：电源符号（主色强调点）
        val powerCenter = Offset(screenCenterX, screenTop + screenSize.height * 0.34f)
        val powerRadius = screenSize.width * 0.19f
        drawCircle(
            color = palette.accent.copy(alpha = 0.10f),
            radius = screenSize.width * 0.32f,
            center = powerCenter,
        )
        drawArc(
            color = palette.accent,
            startAngle = -56f,
            sweepAngle = 292f,
            useCenter = false,
            topLeft = Offset(powerCenter.x - powerRadius, powerCenter.y - powerRadius),
            size = Size(powerRadius * 2f, powerRadius * 2f),
            style = Stroke(width = 2.1.dp.toPx(), cap = StrokeCap.Round),
        )
        drawLine(
            color = palette.accent,
            start = Offset(powerCenter.x, powerCenter.y - powerRadius - 2.4.dp.toPx()),
            end = Offset(powerCenter.x, powerCenter.y - powerRadius * 0.10f),
            strokeWidth = 2.1.dp.toPx(),
            cap = StrokeCap.Round,
        )

        // 屏幕中的 fastbootd 胶囊标签
        val pillCenterY = screenTop + screenSize.height * 0.63f
        val pillTextW = screenLayout.size.width.toFloat()
        val pillTextH = screenLayout.size.height.toFloat()
        val pillPadH = 8.dp.toPx()
        val pillPadV = 4.5.dp.toPx()
        val pillLeft = screenCenterX - pillTextW / 2f - pillPadH
        val pillTop = pillCenterY - pillTextH / 2f - pillPadV
        val pillW = pillTextW + pillPadH * 2f
        val pillH = pillTextH + pillPadV * 2f
        val pillRadius = CornerRadius(pillH / 2f, pillH / 2f)
        drawRoundRect(
            color = palette.accent.copy(alpha = 0.14f),
            topLeft = Offset(pillLeft, pillTop),
            size = Size(pillW, pillH),
            cornerRadius = pillRadius,
        )
        drawRoundRect(
            color = palette.accent.copy(alpha = 0.30f),
            topLeft = Offset(pillLeft, pillTop),
            size = Size(pillW, pillH),
            cornerRadius = pillRadius,
            style = Stroke(width = 0.8.dp.toPx()),
        )
        drawText(
            textLayoutResult = screenLayout,
            topLeft = Offset(screenCenterX - pillTextW / 2f, pillCenterY - pillTextH / 2f),
        )

        // Home 指示条
        drawRoundRect(
            color = palette.onSurface.copy(alpha = 0.16f),
            topLeft = Offset(screenCenterX - 11.dp.toPx(), screenBottom - 7.dp.toPx()),
            size = Size(22.dp.toPx(), 2.4.dp.toPx()),
            cornerRadius = CornerRadius(1.2.dp.toPx(), 1.2.dp.toPx()),
        )

        // ── 侧边按键：音量上键（高亮）、音量下键、电源键，三颗独立绘制 ───────────
        val keyW = 5.4.dp.toPx()
        val keyLeft = phoneRight - 1.dp.toPx()
        val keyRadius = CornerRadius(keyW / 2f, keyW / 2f)

        val upKeyH = phoneH * 0.115f
        val upKeyTop = phoneTop + phoneH * 0.185f
        val upKeyCenter = Offset(keyLeft + keyW / 2f, upKeyTop + upKeyH / 2f)

        val downKeyTop = upKeyTop + upKeyH + 3.dp.toPx()
        val downKeyH = upKeyH
        val downKeyCenterY = downKeyTop + downKeyH / 2f

        val powerKeyTop = phoneTop + phoneH * 0.565f
        val powerKeyH = upKeyH * 0.95f
        val powerKeyCenterY = powerKeyTop + powerKeyH / 2f

        // 音量上键的按压波纹与柔光（先画，按键压在最上层）
        drawRoundRect(
            color = palette.accent.copy(alpha = 0.18f),
            topLeft = Offset(keyLeft - keyW * 0.75f, upKeyTop - 4.5.dp.toPx()),
            size = Size(keyW * 2.5f, upKeyH + 9.dp.toPx()),
            cornerRadius = CornerRadius(keyW * 1.2f, keyW * 1.2f),
        )
        val ringRadii = listOf(9.dp, 13.5.dp)
        val ringAlphas = listOf(0.22f, 0.10f)
        for (i in ringRadii.indices) {
            drawCircle(
                color = palette.accent.copy(alpha = ringAlphas[i]),
                radius = ringRadii[i].toPx(),
                center = upKeyCenter,
                style = Stroke(width = 1.2.dp.toPx()),
            )
        }

        // 音量下键（未触发，次要色）
        drawRoundRect(
            color = palette.keyMuted,
            topLeft = Offset(keyLeft, downKeyTop),
            size = Size(keyW, downKeyH),
            cornerRadius = keyRadius,
        )
        drawRoundRect(
            color = palette.phoneStroke,
            topLeft = Offset(keyLeft, downKeyTop),
            size = Size(keyW, downKeyH),
            cornerRadius = keyRadius,
            style = Stroke(width = 0.7.dp.toPx()),
        )

        // 电源键（未触发，次要色）
        drawRoundRect(
            color = palette.keyMuted,
            topLeft = Offset(keyLeft, powerKeyTop),
            size = Size(keyW, powerKeyH),
            cornerRadius = keyRadius,
        )
        drawRoundRect(
            color = palette.phoneStroke,
            topLeft = Offset(keyLeft, powerKeyTop),
            size = Size(keyW, powerKeyH),
            cornerRadius = keyRadius,
            style = Stroke(width = 0.7.dp.toPx()),
        )

        // 音量上键（高亮主色）
        drawRoundRect(
            color = palette.accent,
            topLeft = Offset(keyLeft, upKeyTop),
            size = Size(keyW, upKeyH),
            cornerRadius = keyRadius,
        )

        // ── 按键右侧直接标注：音量上键用高亮胶囊，其余两颗为次要文字 ─────────────
        val keyLabelX = phoneRight + 16.dp.toPx()
        val upChipPadH = 8.dp.toPx()
        val upChipPadV = 4.5.dp.toPx()
        val upChipLeft = keyLabelX
        val upChipTop = upKeyCenter.y - volumeUpLayout.size.height / 2f - upChipPadV
        val upChipW = volumeUpLayout.size.width + upChipPadH * 2f
        val upChipH = volumeUpLayout.size.height + upChipPadV * 2f
        val upChipRadius = CornerRadius(9.dp.toPx(), 9.dp.toPx())
        drawRoundRect(
            color = palette.accent.copy(alpha = 0.10f),
            topLeft = Offset(upChipLeft, upChipTop),
            size = Size(upChipW, upChipH),
            cornerRadius = upChipRadius,
        )
        drawRoundRect(
            color = palette.accent.copy(alpha = 0.24f),
            topLeft = Offset(upChipLeft, upChipTop),
            size = Size(upChipW, upChipH),
            cornerRadius = upChipRadius,
            style = Stroke(width = 0.9.dp.toPx()),
        )
        drawText(
            textLayoutResult = volumeUpLayout,
            topLeft = Offset(upChipLeft + upChipPadH, upChipTop + upChipPadV),
        )
        drawText(
            textLayoutResult = volumeDownLayout,
            topLeft = Offset(keyLabelX, downKeyCenterY - volumeDownLayout.size.height / 2f),
        )
        drawText(
            textLayoutResult = powerLayout,
            topLeft = Offset(keyLabelX, powerKeyCenterY - powerLayout.size.height / 2f),
        )

        // ── 右下说明气泡 + 指向屏幕 fastbootd 的无圆点曲线箭头 ───────────────────
        val calloutPadH = 10.dp.toPx()
        val calloutPadV = 9.dp.toPx()
        val calloutLeft = w * 0.535f

        val resultBoxW = resultLayout.size.width + calloutPadH * 2f
        val resultBoxH = resultLayout.size.height + calloutPadV * 2f
        val resultBoxTop = h - resultBoxH - 9.dp.toPx()

        // 箭头先画，气泡压在上面，线头自然收进气泡边缘
        drawCurvedArrow(
            start = Offset(calloutLeft, resultBoxTop + resultBoxH / 2f),
            end = Offset(pillLeft + pillW + 3.5.dp.toPx(), pillCenterY),
            color = palette.accent,
        )

        drawCalloutBox(
            left = calloutLeft,
            top = resultBoxTop,
            width = resultBoxW,
            height = resultBoxH,
            palette = palette,
        )
        drawText(
            textLayoutResult = resultLayout,
            topLeft = Offset(calloutLeft + calloutPadH, resultBoxTop + calloutPadV),
        )
    }
}

private fun DrawScope.drawCalloutBox(
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    palette: RescueIllustrationPalette,
) {
    val radius = CornerRadius(14.dp.toPx(), 14.dp.toPx())
    // 轻投影
    drawRoundRect(
        color = palette.calloutShadow,
        topLeft = Offset(left, top + 2.5.dp.toPx()),
        size = Size(width, height),
        cornerRadius = radius,
    )
    drawRoundRect(
        color = palette.calloutSurface,
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = radius,
    )
    drawRoundRect(
        color = palette.accent.copy(alpha = 0.26f),
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = radius,
        style = Stroke(width = 1.dp.toPx()),
    )
}

private fun DrawScope.drawCurvedArrow(
    start: Offset,
    end: Offset,
    color: Color,
) {
    val dx = end.x - start.x
    val dy = end.y - start.y
    val control = Offset(start.x + dx * 0.55f, start.y + dy * 0.10f)
    val path = Path().apply {
        moveTo(start.x, start.y)
        quadraticTo(control.x, control.y, end.x, end.y)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
    )

    // 只保留箭头头部，终点不再叠加圆点，避免和箭头重叠
    val delta = end - control
    val length = delta.getDistance()
    if (length > 0f) {
        val dir = delta / length
        val perp = Offset(-dir.y, dir.x)
        val headLength = 7.dp.toPx()
        val headWidth = 3.6.dp.toPx()
        val base = end - dir * headLength
        val head = Path().apply {
            moveTo(end.x, end.y)
            lineTo(base.x + perp.x * headWidth, base.y + perp.y * headWidth)
            lineTo(base.x - perp.x * headWidth, base.y - perp.y * headWidth)
            close()
        }
        drawPath(path = head, color = color)
    }
}
