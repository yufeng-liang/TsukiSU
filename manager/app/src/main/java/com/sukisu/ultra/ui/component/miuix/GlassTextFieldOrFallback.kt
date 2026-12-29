package com.sukisu.ultra.ui.component.miuix

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.DpSize
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.GlassTextFieldDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 玻璃对话框内的输入框包装。
 *
 * 只有当前页面真正使用玻璃对话框表面时才用 GlassTextField；标准/悬浮非玻璃档退回普通
 * TextField，避免半透明玻璃配色落在不透明弹窗上造成对比度不足。
 * 内部使用官方 rc07 的 state: TextFieldState 重载，对外保留原有 value 调用方式。
 */
@Composable
fun GlassTextFieldOrFallback(
    value: String,
    onValueChange: (String) -> Unit,
    glass: Boolean = false,
    modifier: Modifier = Modifier,
    insideMargin: DpSize? = null,
    label: String = "",
    useLabelAsPlaceholder: Boolean = false,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = MiuixTheme.textStyles.main,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    borderColor: Color? = null,
    containerColor: Color? = null,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    interactionSource: MutableInteractionSource? = null,
    cursorBrush: Brush = SolidColor(borderColor ?: MiuixTheme.colorScheme.primary),
) {
    val state = rememberBridgedTextFieldState(value, onValueChange)
    val lineLimits = legacyTextFieldLineLimits(singleLine, minLines, maxLines)
    val outputTransformation = legacyOutputTransformation(visualTransformation)
    val onKeyboardAction = legacyKeyboardActionHandler(keyboardActions, keyboardOptions)
    val layoutCallback = legacyOnTextLayout(onTextLayout)
    if (glass && isAppGlassDialogActive()) {
        GlassTextField(
            state = state,
            modifier = modifier,
            insideMargin = insideMargin ?: GlassTextFieldDefaults.InsideMargin,
            colors = if (borderColor != null) {
                GlassTextFieldDefaults.textFieldColors(borderColor = borderColor)
            } else {
                GlassTextFieldDefaults.textFieldColors()
            },
            label = label,
            useLabelAsPlaceholder = useLabelAsPlaceholder,
            enabled = enabled,
            readOnly = readOnly,
            textStyle = textStyle,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            lineLimits = lineLimits,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            onTextLayout = layoutCallback,
            interactionSource = interactionSource,
            cursorBrush = cursorBrush,
            outputTransformation = outputTransformation,
        )
    } else {
        TextField(
            state = state,
            modifier = modifier,
            insideMargin = insideMargin ?: TextFieldDefaults.InsideMargin,
            colors = miuixTextFieldColors(borderColor = borderColor, containerColor = containerColor),
            label = label,
            useLabelAsPlaceholder = useLabelAsPlaceholder,
            enabled = enabled,
            readOnly = readOnly,
            textStyle = textStyle,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            lineLimits = lineLimits,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            onTextLayout = layoutCallback,
            interactionSource = interactionSource,
            cursorBrush = cursorBrush,
            outputTransformation = outputTransformation,
        )
    }
}

/**
 * 普通 Miuix TextField 的配色：默认沿用官方 `secondaryContainer` 填充底；
 * 传入 [containerColor] 时改用指定底色并把浮动标签切到卡片上的常规摘要色
 * （例如传 `Color.Transparent` 融入 AppCard，与卡片内其他 Preference 行底色一致）。
 */
@Composable
private fun miuixTextFieldColors(borderColor: Color?, containerColor: Color?) =
    when {
        containerColor != null -> TextFieldDefaults.textFieldColors(
            backgroundColor = containerColor,
            labelColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            borderColor = borderColor ?: MiuixTheme.colorScheme.primary,
        )

        borderColor != null -> TextFieldDefaults.textFieldColors(borderColor = borderColor)
        else -> TextFieldDefaults.textFieldColors()
    }

/** TextFieldValue 版本的兼容重载，行为与普通 TextField 完全一致。 */
@Composable
fun GlassTextFieldOrFallback(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    glass: Boolean = false,
    modifier: Modifier = Modifier,
    insideMargin: DpSize? = null,
    label: String = "",
    useLabelAsPlaceholder: Boolean = false,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = MiuixTheme.textStyles.main,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    borderColor: Color? = null,
    containerColor: Color? = null,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    interactionSource: MutableInteractionSource? = null,
    cursorBrush: Brush = SolidColor(borderColor ?: MiuixTheme.colorScheme.primary),
) {
    val state = rememberBridgedTextFieldState(value, onValueChange)
    val lineLimits = legacyTextFieldLineLimits(singleLine, minLines, maxLines)
    val outputTransformation = legacyOutputTransformation(visualTransformation)
    val onKeyboardAction = legacyKeyboardActionHandler(keyboardActions, keyboardOptions)
    val layoutCallback = legacyOnTextLayout(onTextLayout)
    if (glass && isAppGlassDialogActive()) {
        GlassTextField(
            state = state,
            modifier = modifier,
            insideMargin = insideMargin ?: GlassTextFieldDefaults.InsideMargin,
            colors = if (borderColor != null) {
                GlassTextFieldDefaults.textFieldColors(borderColor = borderColor)
            } else {
                GlassTextFieldDefaults.textFieldColors()
            },
            label = label,
            useLabelAsPlaceholder = useLabelAsPlaceholder,
            enabled = enabled,
            readOnly = readOnly,
            textStyle = textStyle,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            lineLimits = lineLimits,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            onTextLayout = layoutCallback,
            interactionSource = interactionSource,
            cursorBrush = cursorBrush,
            outputTransformation = outputTransformation,
        )
    } else {
        TextField(
            state = state,
            modifier = modifier,
            insideMargin = insideMargin ?: TextFieldDefaults.InsideMargin,
            colors = miuixTextFieldColors(borderColor = borderColor, containerColor = containerColor),
            label = label,
            useLabelAsPlaceholder = useLabelAsPlaceholder,
            enabled = enabled,
            readOnly = readOnly,
            textStyle = textStyle,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            lineLimits = lineLimits,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            onTextLayout = layoutCallback,
            interactionSource = interactionSource,
            cursorBrush = cursorBrush,
            outputTransformation = outputTransformation,
        )
    }
}