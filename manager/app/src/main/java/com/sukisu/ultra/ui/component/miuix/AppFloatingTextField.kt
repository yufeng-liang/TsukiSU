package com.sukisu.ultra.ui.component.miuix

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 纯逻辑：浮动标签是否上浮到输入框上沿。
 *
 * 与 Miuix 官方 TextField 的 `labelState` 口径完全一致：只有输入框里有内容才上浮；
 * 空态即使聚焦也保持在框内（官方 TextField 就是这样）。自绘的「图标+标题」浮标必须
 * 复用同一口径，否则内部文字的 +8dp 顶移和浮标位置会对不上。
 * 单独暴露给 JVM 单测钉住这个交互口径。
 */
internal fun floatingLabelShouldFloat(value: String): Boolean = value.isNotEmpty()

/** Miuix TextField 内部用于触发 Floating 布局的占位标签（零宽空格，不可见）。 */
private const val MiuixLabelSentinel = "\u200B"

/** 多行字段的 maxLines 归一：singleLine 恒为 1，多行至少 1 行，防止调用方传 0/负数。 */
internal fun normalizedFieldMaxLines(singleLine: Boolean, maxLines: Int): Int =
    if (singleLine) 1 else maxLines.coerceAtLeast(1)

/**
 * 全 App 信息字段统一的浮动标签输入框（Miuix 与 Material 3 双主题一致）。
 *
 * - 空态：标签显示在输入框内（像提示词）；
 * - 有内容：标签上浮到输入框上沿并保持可见（Miuix 使用官方 TextField 的
 *   `useLabelAsPlaceholder = false` 浮标语义；Material 使用 OutlinedTextField 的 label）。
 * - 多行字段：`singleLine = false` + `maxLines` 限制最大高度，超出后输入框内部滚动。
 * - `labelLeadingIcon` 放在标签同一行左侧，不占用输入文字的左内边距（仓库地址链环 icon）。
 *
 * 组件负责输入框本身；字段说明/错误提示可通过 `supportingText` 传在框下渲染
 * （双主题等价；调用方也可以继续把提示放在组件外面，用于需要自定义排版的表单）。
 *
 * @param containerColor 仅 Miuix 生效：默认 null 用官方 `secondaryContainer` 填充底；
 * 传入 `Color.Transparent` 可让输入框无独立底色、融入所在 AppCard，与卡片内 Preference 行一致
 * （Material 的 OutlinedTextField 本身没有填充底色）。
 */
@Composable
fun AppFloatingTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 4,
    minLines: Int = 1,
    labelLeadingIcon: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    textStyle: TextStyle? = null,
    glass: Boolean = false,
    interactionSource: MutableInteractionSource? = null,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    isError: Boolean = false,
    supportingText: (@Composable () -> Unit)? = null,
    shape: Shape = MaterialTheme.shapes.large,
    containerColor: Color? = null,
) {
    val effectiveMaxLines = normalizedFieldMaxLines(singleLine, maxLines)
    // 玻璃对话框里的输入框沿用玻璃表面；普通页面仍走普通 TextField。
    val effectiveGlass = glass || isAppGlassDialogActive()
    when (LocalUiMode.current) {
        UiMode.Material -> {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = modifier,
                enabled = enabled,
                readOnly = readOnly,
                textStyle = textStyle ?: MaterialTheme.typography.bodyLarge,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                singleLine = singleLine,
                maxLines = effectiveMaxLines,
                minLines = if (singleLine) 1 else minLines,
                leadingIcon = leadingIcon,
                trailingIcon = trailingIcon,
                visualTransformation = visualTransformation,
                isError = isError,
                interactionSource = interactionSource,
                label = {
                    if (labelLeadingIcon != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            labelLeadingIcon()
                            MaterialText(text = label)
                        }
                    } else {
                        MaterialText(text = label)
                    }
                },
                supportingText = supportingText,
                shape = shape,
            )
        }

        UiMode.Miuix -> {
            val field: @Composable () -> Unit = {
                if (labelLeadingIcon == null) {
                    GlassTextFieldOrFallback(
                        value = value,
                        onValueChange = onValueChange,
                        glass = effectiveGlass,
                        modifier = modifier,
                        label = label,
                        useLabelAsPlaceholder = false,
                        enabled = enabled,
                        readOnly = readOnly,
                        textStyle = textStyle ?: MiuixTheme.textStyles.main,
                        keyboardOptions = keyboardOptions,
                        keyboardActions = keyboardActions,
                        singleLine = singleLine,
                        maxLines = effectiveMaxLines,
                        minLines = if (singleLine) 1 else minLines,
                        leadingIcon = leadingIcon,
                        trailingIcon = trailingIcon,
                        visualTransformation = visualTransformation,
                        borderColor = if (isError) MiuixTheme.colorScheme.error else null,
                        containerColor = containerColor,
                        onTextLayout = onTextLayout,
                        interactionSource = interactionSource,
                    )
                } else {
                    MiuixLabelLeadingTextField(
                        value = value,
                        onValueChange = onValueChange,
                        label = label,
                        labelLeadingIcon = labelLeadingIcon,
                        modifier = modifier,
                        enabled = enabled,
                        readOnly = readOnly,
                        singleLine = singleLine,
                        maxLines = effectiveMaxLines,
                        minLines = if (singleLine) 1 else minLines,
                        leadingIcon = leadingIcon,
                        trailingIcon = trailingIcon,
                        keyboardOptions = keyboardOptions,
                        keyboardActions = keyboardActions,
                        visualTransformation = visualTransformation,
                        textStyle = textStyle,
                        glass = effectiveGlass,
                        interactionSource = interactionSource,
                        onTextLayout = onTextLayout,
                        isError = isError,
                        containerColor = containerColor,
                    )
                }
            }
            if (supportingText == null) {
                field()
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    field()
                    CompositionLocalProvider(
                        LocalContentColor provides if (isError) {
                            MiuixTheme.colorScheme.error
                        } else {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        },
                    ) {
                        Box(modifier = Modifier.padding(start = 4.dp)) {
                            supportingText()
                        }
                    }
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun MiuixLabelLeadingTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    labelLeadingIcon: @Composable () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    readOnly: Boolean,
    singleLine: Boolean,
    maxLines: Int,
    minLines: Int,
    leadingIcon: (@Composable () -> Unit)?,
    trailingIcon: (@Composable () -> Unit)?,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    visualTransformation: VisualTransformation,
    textStyle: TextStyle?,
    glass: Boolean,
    interactionSource: MutableInteractionSource?,
    onTextLayout: (TextLayoutResult) -> Unit,
    isError: Boolean,
    containerColor: Color?,
) {
    val floating = floatingLabelShouldFloat(value)
    // 与 Miuix 官方 TextField（上传页字段用的就是它）完全对齐：
    //  · 内边距用官方默认 TextFieldDefaults.InsideMargin = DpSize(16.dp, 16.dp)，不额外加高；
    //  · 传入零宽哨兵 label，让官方 TextField 在有内容时把内部文字整体下移 insideMargin.height/2 (8dp)，
    //    空态保持 0dp——这一步官方组件替我们做，框高与上传页一致；
    //  · 浮标行高 16dp（icon 尺寸），垂直中心对准官方 10sp 浮标中心（约 14dp），故 top = 6dp；
    //    空态对准官方 17sp 标签（top = 16dp）。
    // 这样有内容时：浮标顶距 6dp、文字底距 8dp（官方同款），上下视觉对称。
    val labelTop by animateDpAsState(if (floating) 6.dp else 16.dp, label = "fieldLabelTop")
    val labelColor: Color = when {
        !enabled -> MiuixTheme.colorScheme.disabledOnSecondaryVariant
        isError -> MiuixTheme.colorScheme.error
        containerColor != null -> MiuixTheme.colorScheme.onSurfaceVariantSummary
        else -> MiuixTheme.colorScheme.onSecondaryContainer
    }
    val labelTextStyle: TextStyle = if (floating) {
        // 官方浮标：LabelFontSizeFloating = 10sp、Medium；显式不继承 main 的行高，避免把 16dp 行撑高。
        TextStyle(
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = labelColor,
        )
    } else {
        // 官方常态：LabelFontSizeNormal = 17sp、Medium（与 MiuixTheme.textStyles.main 同字号）。
        MiuixTheme.textStyles.main.copy(
            fontWeight = FontWeight.Medium,
            color = labelColor,
        )
    }
    Box {
        GlassTextFieldOrFallback(
            value = value,
            onValueChange = onValueChange,
            glass = glass,
            modifier = modifier.semantics { contentDescription = label },
            // 不传 insideMargin：走官方默认 DpSize(16.dp, 16.dp)，与上传页信息字段一致。
            insideMargin = null,
            label = MiuixLabelSentinel,
            useLabelAsPlaceholder = false,
            enabled = enabled,
            readOnly = readOnly,
            textStyle = textStyle ?: MiuixTheme.textStyles.main,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            singleLine = singleLine,
            maxLines = maxLines,
            minLines = minLines,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            visualTransformation = visualTransformation,
            borderColor = if (isError) MiuixTheme.colorScheme.error else null,
            containerColor = containerColor,
            onTextLayout = onTextLayout,
            interactionSource = interactionSource,
        )
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 16.dp, top = labelTop, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // 图标与标题同一行靠左；不拦截触摸，点击标签仍会落到下面的输入框。
            Box(
                modifier = Modifier.size(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                labelLeadingIcon()
            }
            MiuixText(
                text = label,
                style = labelTextStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}