package com.sukisu.ultra.ui.component.miuix

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 纯逻辑：浮动标签是否应上浮到输入框上沿。
 *
 * 有内容必须上浮（否则填完后看不出字段叫什么）；聚焦时也上浮，避免光标压住空态标签。
 * 单独暴露给 JVM 单测钉住这个交互口径。
 */
internal fun floatingLabelShouldFloat(value: String, focused: Boolean): Boolean =
    value.isNotEmpty() || focused

/** 多行字段的 maxLines 归一：singleLine 恒为 1，多行至少 1 行，防止调用方传 0/负数。 */
internal fun normalizedFieldMaxLines(singleLine: Boolean, maxLines: Int): Int =
    if (singleLine) 1 else maxLines.coerceAtLeast(1)

/**
 * 全 App 信息字段统一的浮动标签输入框（Miuix 与 Material 3 双主题一致）。
 *
 * - 空态：标签显示在输入框内（像提示词）；
 * - 聚焦/有内容：标签上浮到输入框上沿并保持可见（Miuix 使用官方 TextField 的
 *   `useLabelAsPlaceholder = false` 浮标语义；Material 使用 OutlinedTextField 的 label）。
 * - 多行字段：`singleLine = false` + `maxLines` 限制最大高度，超出后输入框内部滚动。
 * - `labelLeadingIcon` 放在标签同一行左侧，不占用输入文字的左内边距（仓库地址链环 icon）。
 *
 * 组件负责输入框本身；字段说明/错误提示可通过 `supportingText` 传在框下渲染
 * （双主题等价；调用方也可以继续把提示放在组件外面，用于需要自定义排版的表单）。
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
) {
    val resolvedInteraction = interactionSource ?: remember { MutableInteractionSource() }
    val focused by resolvedInteraction.collectIsFocusedAsState()
    val floating = floatingLabelShouldFloat(value, focused)
    // 垂直内边距在空态/浮起态保持不变：否则聚焦时输入框会突然长高一截。
    val labelTop by animateDpAsState(if (floating) 5.dp else 16.dp, label = "fieldLabelTop")
    val labelColor: Color = when {
        !enabled -> MiuixTheme.colorScheme.disabledOnSecondaryVariant
        isError -> MiuixTheme.colorScheme.error
        else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    Box {
        GlassTextFieldOrFallback(
            value = value,
            onValueChange = onValueChange,
            glass = glass,
            modifier = modifier.semantics { contentDescription = label },
            insideMargin = DpSize(16.dp, 20.dp),
            label = "",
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
            onTextLayout = onTextLayout,
            interactionSource = resolvedInteraction,
        )
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 16.dp, top = labelTop, end = 16.dp)
                .then(
                    if (floating) {
                        Modifier.alpha(0.92f)
                    } else {
                        Modifier
                    }
                ),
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
                style = if (floating) {
                    MiuixTheme.textStyles.footnote2
                } else {
                    MiuixTheme.textStyles.main
                },
                fontWeight = if (floating) FontWeight.Medium else FontWeight.Normal,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}