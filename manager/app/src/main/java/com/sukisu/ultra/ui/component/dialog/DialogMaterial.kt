package com.sukisu.ultra.ui.component.dialog

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sukisu.ultra.data.registry.RegistryUrls
import com.sukisu.ultra.ui.component.markdown.MarkdownContent
import com.sukisu.ultra.ui.component.material.ExpressiveDialog
import com.sukisu.ultra.ui.component.material.destructiveTextButtonColors

@Composable
fun LoadingDialogMaterial(
    showDialog: MutableState<Boolean>,
) {
    if (showDialog.value) {
        Dialog(
            onDismissRequest = { },
            // Keep the dialog non-dismissible
            properties = DialogProperties(
                dismissOnClickOutside = false,
                dismissOnBackPress = false,
            )
        ) {
            Surface(
                modifier = Modifier.size(100.dp), shape = MaterialTheme.shapes.extraLarge
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingIndicator()
                }
            }
        }
    }
}

@Composable
fun ConfirmDialogMaterial(
    visuals: ConfirmDialogVisuals,
    confirm: () -> Unit,
    dismiss: () -> Unit,
    showDialog: MutableState<Boolean>
) {
    if (showDialog.value) {
        // 长内容（更新日志等）不限制高度时会一路撑到状态栏；封顶窗口高度的 80%，正文内部滚动。
        val maxDialogHeight = LocalWindowInfo.current.containerDpSize.height * 0.8f
        val textContent: (@Composable () -> Unit)? = if (visuals.isLoading) {
            {
                Box(
                    modifier = Modifier.fillMaxWidth().height(96.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingIndicator()
                }
            }
        } else {
            val content = visuals.content
            if (content != null) {
                {
                    when {
                        // Registry content (and any HTML, which only comes from the registry) is rendered locked down.
                        visuals.isRestricted || visuals.isHtml -> MarkdownContent(
                            content = content,
                            isMarkdown = !visuals.isHtml,
                            restrictedBaseUrl = if (visuals.isRestricted) RegistryUrls.DEFAULT_BASE_URL else null,
                        )
                        visuals.isMarkdown -> MarkdownContent(content = content, isMarkdown = true)
                        else -> Text(text = content)
                    }
                }
            } else {
                null
            }
        }
        ExpressiveDialog(
            onDismissRequest = {
                dismiss()
                showDialog.value = false
            },
            modifier = Modifier.heightIn(max = maxDialogHeight),
            title = { Text(visuals.title) },
            text = textContent,
            confirmButton = {
                if (!visuals.isLoading) {
                    TextButton(
                        onClick = {
                            confirm()
                            showDialog.value = false
                        },
                        colors = if (visuals.isDestructive) {
                            // 删除 / 卸载 / 清空类确认：红字，别用主色
                            destructiveTextButtonColors()
                        } else {
                            ButtonDefaults.textButtonColors()
                        }
                    ) {
                        Text(visuals.confirm ?: stringResource(id = android.R.string.ok))
                    }
                }
            },
            dismissButton = if (visuals.isLoading || visuals.hideDismiss) null else {
                {
                    TextButton(
                        onClick = {
                            dismiss()
                            showDialog.value = false
                        }
                    ) {
                        Text(visuals.dismiss ?: stringResource(id = android.R.string.cancel))
                    }
                }
            }
        )
    }
}
