package com.sukisu.ultra.ui.component.miuix

import androidx.compose.foundation.text.KeyboardActionScope
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 把 Miuix rc07 已废弃的 value/onValueChange TextField 调用桥接到官方
 * state: TextFieldState 重载，调用方 API 保持不变。
 */
@Composable
internal fun rememberBridgedTextFieldState(
    value: String,
    onValueChange: (String) -> Unit,
): TextFieldState {
    val state = remember { TextFieldState(value) }
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val externalValue = rememberUpdatedState(value)
    val lastValue = remember { mutableStateOf(value) }

    LaunchedEffect(value) {
        lastValue.value = value
        if (state.text.toString() != value) {
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }
            .distinctUntilChanged()
            .collect { text ->
                if (text == lastValue.value) return@collect
                lastValue.value = text
                currentOnValueChange(text)
                awaitParentRecomposition()
                // 父级可能过滤/截断输入（甚至没有改变外部 value，因此不会重组）。
                // 等父级完成一次重组后仍不接受本次文本时，把内部状态回滚到外部值，
                // 避免输入框显示被拒绝的字符而表单状态还停留在旧值。
                val external = externalValue.value
                if (state.text.toString() == text && external != text) {
                    lastValue.value = external
                    state.applyRejectedExternalText(external)
                }
            }
    }
    return state
}

@Composable
internal fun rememberBridgedTextFieldState(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
): TextFieldState {
    val state = remember { TextFieldState(value.text, value.selection) }
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val externalValue = rememberUpdatedState(value)
    val lastValue = remember { mutableStateOf(value) }

    LaunchedEffect(value) {
        lastValue.value = value
        state.applyExternalValue(value)
    }
    LaunchedEffect(state) {
        snapshotFlow {
            TextFieldValue(
                text = state.text.toString(),
                selection = state.selection,
            )
        }
            .distinctUntilChanged()
            .collect { textFieldValue ->
                if (textFieldValue == lastValue.value) return@collect
                val target = textFieldValue
                lastValue.value = target
                currentOnValueChange(target)
                awaitParentRecomposition()
                val external = externalValue.value
                val current = TextFieldValue(
                    text = state.text.toString(),
                    selection = state.selection,
                )
                // 父级拒绝或改写文本/光标时同步回外部值；保留父级给出的 selection，
                // 不再把光标一律挪到末尾。
                if (current == target && external != target) {
                    lastValue.value = external
                    state.applyExternalValue(external)
                }
            }
    }
    return state
}

/** 等待父级状态写入经过一次重组反映到 rememberUpdatedState。 */
private suspend fun awaitParentRecomposition() {
    withFrameNanos { }
    withFrameNanos { }
}

private fun TextFieldState.applyRejectedExternalText(text: String) {
    val currentSelection = selection
    val lengthDelta = text.length - this.text.length
    val targetSelection = TextRange(
        start = (currentSelection.start + lengthDelta).coerceIn(0, text.length),
        end = (currentSelection.end + lengthDelta).coerceIn(0, text.length),
    )
    edit {
        replace(0, length, text)
        selection = targetSelection
    }
}

private fun TextFieldState.applyExternalValue(value: TextFieldValue) {
    val targetSelection = value.selection.clampedTo(value.text.length)
    if (text.toString() == value.text) {
        if (selection != targetSelection) {
            edit { selection = targetSelection }
        }
    } else {
        edit {
            replace(0, length, value.text)
            selection = targetSelection
        }
    }
}

private fun TextRange.clampedTo(maxLength: Int): TextRange =
    TextRange(
        start = start.coerceIn(0, maxLength),
        end = end.coerceIn(0, maxLength),
    )

internal fun legacyTextFieldLineLimits(
    singleLine: Boolean,
    minLines: Int,
    maxLines: Int,
): TextFieldLineLimits = if (singleLine) {
    TextFieldLineLimits.SingleLine
} else if (maxLines == Int.MAX_VALUE) {
    TextFieldLineLimits.Default
} else {
    TextFieldLineLimits.MultiLine(
        minHeightInLines = minLines.coerceAtLeast(1),
        maxHeightInLines = maxLines.coerceAtLeast(minLines.coerceAtLeast(1)),
    )
}

internal fun legacyOutputTransformation(
    visualTransformation: VisualTransformation,
): OutputTransformation? = when (visualTransformation) {
    is PasswordVisualTransformation -> OutputTransformation {
        val length = length
        if (length > 0) {
            replace(0, length, "\u2022".repeat(length))
        }
    }
    else -> null
}

private object NoOpKeyboardActionScope : KeyboardActionScope {
    override fun defaultKeyboardAction(imeAction: ImeAction) = Unit
}

internal fun legacyKeyboardActionHandler(
    keyboardActions: KeyboardActions,
    keyboardOptions: KeyboardOptions,
): KeyboardActionHandler? {
    val callback = when (keyboardOptions.imeAction) {
        ImeAction.Done -> keyboardActions.onDone
        ImeAction.Go -> keyboardActions.onGo
        ImeAction.Next -> keyboardActions.onNext
        ImeAction.Previous -> keyboardActions.onPrevious
        ImeAction.Search -> keyboardActions.onSearch
        ImeAction.Send -> keyboardActions.onSend
        else -> null
    }
    val hasAnyAction = keyboardActions.onDone != null ||
        keyboardActions.onGo != null ||
        keyboardActions.onNext != null ||
        keyboardActions.onPrevious != null ||
        keyboardActions.onSearch != null ||
        keyboardActions.onSend != null
    if (callback == null && !hasAnyAction) return null
    return KeyboardActionHandler { performDefaultAction ->
        if (callback != null) {
            callback.invoke(NoOpKeyboardActionScope)
        } else {
            performDefaultAction()
        }
    }
}

internal fun legacyOnTextLayout(
    onTextLayout: (TextLayoutResult) -> Unit,
): (Density.(getResult: () -> TextLayoutResult?) -> Unit) =
    { getResult -> getResult()?.let(onTextLayout) }