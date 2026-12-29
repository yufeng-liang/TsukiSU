package com.sukisu.ultra.ui.component.miuix

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.filter.FilterNumber
import top.yukonga.miuix.kmp.basic.BasicComponentColors
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun SuperEditArrow(
    modifier: Modifier = Modifier,
    title: String,
    titleColor: BasicComponentColors = BasicComponentDefaults.titleColor(),
    defaultValue: Int = -1,
    summaryColor: BasicComponentColors = BasicComponentDefaults.summaryColor(),
    startAction: @Composable (() -> Unit)? = null,
    insideMargin: PaddingValues = BasicComponentDefaults.InsideMargin,
    enabled: Boolean = true,
    // 把输入文本解析成提交值；返回 null 表示非法，弹窗保留并展示 invalidMessage，不回退成 0。
    validator: (String) -> Int? = { raw -> raw.trim().toIntOrNull() },
    invalidMessage: String = "",
    onValueChange: ((Int) -> Unit)? = null
) {
    val showDialog = remember { mutableStateOf(false) }

    ArrowPreference(
        title = title,
        titleColor = titleColor,
        summary = defaultValue.toString(),
        summaryColor = summaryColor,
        startAction = startAction,
        modifier = modifier,
        insideMargin = insideMargin,
        onClick = {
            showDialog.value = true
        },
        holdDownState = showDialog.value,
        enabled = enabled
    )

    EditDialog(
        title = title,
        show = showDialog.value,
        onDismissRequest = { showDialog.value = false },
        dialogTextFieldValue = defaultValue,
        validator = validator,
        invalidMessage = invalidMessage,
        onValueChange = {
            onValueChange?.invoke(it)
        }
    )

}

@Composable
private fun EditDialog(
    title: String,
    show: Boolean,
    onDismissRequest: () -> Unit,
    dialogTextFieldValue: Int,
    validator: (String) -> Int?,
    invalidMessage: String,
    onValueChange: (Int) -> Unit,
) {
    val filter = remember(dialogTextFieldValue) { FilterNumber(dialogTextFieldValue) }
    var error by remember { mutableStateOf(false) }

    MiuixAnimatedOverlayDialog(surface = miuixGlassDialogSurface(),
    motion = miuixGlassDialogMotion(),
        show = show,
        title = title,
        onDismissRequest = {
            error = false
            onDismissRequest()
            filter.setInputValue(dialogTextFieldValue.toString())
        },
        content = { onDismissRequest, dismissAfter ->
            GlassTextFieldOrFallback(
                glass = true,
                modifier = Modifier.padding(bottom = 16.dp),
                value = filter.getInputValue(),
                maxLines = 1,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                ),
                onValueChange = {
                    filter.onValueChange()(it)
                    error = false
                }
            )
            if (error && invalidMessage.isNotEmpty()) {
                Text(
                    text = invalidMessage,
                    color = MiuixTheme.colorScheme.error,
                    style = MiuixTheme.textStyles.footnote2,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }
            Row(
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                GlassDialogButtonOrFallback(
                    text = stringResource(android.R.string.cancel),
                    onClick = {
                        error = false
                        onDismissRequest()
                        filter.setInputValue(dialogTextFieldValue.toString())
                    },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(20.dp))
                GlassDialogButtonOrFallback(
                    text = stringResource(R.string.confirm),
                    onClick = {
                        val parsed = validator(filter.getInputValue().text)
                        if (parsed == null) {
                            // 非法输入：留在弹窗里提示，不提交、不静默落 0。
                            error = true
                        } else {
                            onValueChange(parsed)
                            onDismissRequest()
                        }
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                )
            }
        }
    )
}
