package com.sukisu.ultra.ai

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import com.sukisu.ultra.ui.component.miuix.legacyKeyboardActionHandler
import com.sukisu.ultra.ui.component.miuix.legacyOnTextLayout
import com.sukisu.ultra.ui.component.miuix.legacyOutputTransformation
import com.sukisu.ultra.ui.component.miuix.legacyTextFieldLineLimits
import com.sukisu.ultra.ui.component.miuix.rememberBridgedTextFieldState
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.GlassTextFieldDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** AI 玻璃弹窗内可用的采样源，与 aiGlassDialogSurface 使用同一判定。 */
@Composable
internal fun aiGlassSurfaceBackdrop() =
    if (LocalAiTopBarMode.current == AiTopBarMode.FloatingGlass && isAiGlassEffectAvailable()) {
        (AiPageBackdropRegistry.current ?: LocalAiHostBackdrop.current())
            ?.takeIf { it.backdropCoordinates != null }
    } else {
        null
    }

/** TextFieldState 版本：与官方 state 版 GlassTextField 参数保持一致。 */
@Composable
fun AiGlassTextFieldOrFallback(
    state: TextFieldState,
    glass: Boolean = false,
    modifier: Modifier = Modifier,
    insideMargin: DpSize? = null,
    label: String = "",
    useLabelAsPlaceholder: Boolean = false,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    inputTransformation: InputTransformation? = null,
    textStyle: TextStyle = MiuixTheme.textStyles.main,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    lineLimits: TextFieldLineLimits = TextFieldLineLimits.Default,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
    cursorBrush: Brush = SolidColor(MiuixTheme.colorScheme.primary),
    outputTransformation: OutputTransformation? = null,
) {
    if (glass && aiGlassSurfaceBackdrop() != null) {
        GlassTextField(
            state = state,
            modifier = modifier,
            insideMargin = insideMargin ?: GlassTextFieldDefaults.InsideMargin,
            label = label,
            useLabelAsPlaceholder = useLabelAsPlaceholder,
            enabled = enabled,
            readOnly = readOnly,
            inputTransformation = inputTransformation,
            textStyle = textStyle,
            keyboardOptions = keyboardOptions,
            lineLimits = lineLimits,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            interactionSource = interactionSource,
            cursorBrush = cursorBrush,
            outputTransformation = outputTransformation,
        )
    } else {
        TextField(
            state = state,
            modifier = modifier,
            insideMargin = insideMargin ?: GlassTextFieldDefaults.InsideMargin,
            label = label,
            useLabelAsPlaceholder = useLabelAsPlaceholder,
            enabled = enabled,
            readOnly = readOnly,
            inputTransformation = inputTransformation,
            textStyle = textStyle,
            keyboardOptions = keyboardOptions,
            lineLimits = lineLimits,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            interactionSource = interactionSource,
            cursorBrush = cursorBrush,
            outputTransformation = outputTransformation,
        )
    }
}

/**
 * AI 玻璃弹窗/底部弹窗内的输入框包装。
 *
 * 有玻璃表面采样源时使用 GlassTextField；标准档或没有采样源时退回普通 TextField。
 * 内部使用官方 rc07 的 state: TextFieldState 重载，对外保留原有 value 调用方式。
 */
@Composable
fun AiGlassTextFieldOrFallback(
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
    onTextLayout: (TextLayoutResult) -> Unit = {},
    interactionSource: MutableInteractionSource? = null,
    cursorBrush: Brush = SolidColor(MiuixTheme.colorScheme.primary),
) {
    val state = rememberBridgedTextFieldState(value, onValueChange)
    val lineLimits = legacyTextFieldLineLimits(singleLine, minLines, maxLines)
    val outputTransformation = legacyOutputTransformation(visualTransformation)
    val onKeyboardAction = legacyKeyboardActionHandler(keyboardActions, keyboardOptions)
    val layoutCallback = legacyOnTextLayout(onTextLayout)
    if (glass && aiGlassSurfaceBackdrop() != null) {
        GlassTextField(
            state = state,
            modifier = modifier,
            insideMargin = insideMargin ?: GlassTextFieldDefaults.InsideMargin,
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
            insideMargin = insideMargin ?: GlassTextFieldDefaults.InsideMargin,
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

/** TextFieldValue 版本的兼容重载。 */
@Composable
fun AiGlassTextFieldOrFallback(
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
    onTextLayout: (TextLayoutResult) -> Unit = {},
    interactionSource: MutableInteractionSource? = null,
    cursorBrush: Brush = SolidColor(MiuixTheme.colorScheme.primary),
) {
    val state = rememberBridgedTextFieldState(value, onValueChange)
    val lineLimits = legacyTextFieldLineLimits(singleLine, minLines, maxLines)
    val outputTransformation = legacyOutputTransformation(visualTransformation)
    val onKeyboardAction = legacyKeyboardActionHandler(keyboardActions, keyboardOptions)
    val layoutCallback = legacyOnTextLayout(onTextLayout)
    if (glass && aiGlassSurfaceBackdrop() != null) {
        GlassTextField(
            state = state,
            modifier = modifier,
            insideMargin = insideMargin ?: GlassTextFieldDefaults.InsideMargin,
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
            insideMargin = insideMargin ?: GlassTextFieldDefaults.InsideMargin,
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