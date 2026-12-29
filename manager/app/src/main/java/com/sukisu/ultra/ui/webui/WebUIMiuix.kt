package com.sukisu.ultra.ui.webui

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import android.content.Intent
import androidx.activity.result.ActivityResultLauncher
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField
import com.sukisu.ultra.ui.component.miuix.LocalGlassBackdrop
import top.yukonga.miuix.kmp.glass.glassDialogSurface
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogSurface
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogMotion

@Composable
fun HandleWebUIEventMiuix(
    webUIState: WebUIState,
    fileLauncher: ActivityResultLauncher<Intent>
) {
    when (val event = webUIState.uiEvent) {
        is WebUIEvent.ShowAlert -> {
            val showDialog = remember(event) { mutableStateOf(true) }
            MiuixAnimatedOverlayDialog(
                surface = miuixGlassDialogSurface(),
                motion = miuixGlassDialogMotion(),
                show = showDialog.value,
                content = { dismiss, dismissAfter ->
                    Column {
                        Text(event.message)
                        Spacer(Modifier.height(12.dp))
                        TextButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                dismissAfter {
                                    webUIState.onAlertResult()
                                    showDialog.value = false
                                }
                            },
                            text = stringResource(R.string.confirm),
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                    }
                }
            )
        }

        is WebUIEvent.ShowConfirm -> {
            val showDialog = remember(event) { mutableStateOf(true) }
            MiuixAnimatedOverlayDialog(
                surface = miuixGlassDialogSurface(),
                motion = miuixGlassDialogMotion(),
                show = showDialog.value,
                onDismissRequest = { webUIState.onConfirmResult(false) },
                content = { dismiss, dismissAfter ->
                    Column {
                        Text(event.message)
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TextButton(
                                onClick = {
                                    dismissAfter {
                                        webUIState.onConfirmResult(false)
                                        showDialog.value = false
                                    }
                                },
                                text = stringResource(android.R.string.cancel),
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(20.dp))
                            TextButton(
                                onClick = {
                                    dismissAfter {
                                        webUIState.onConfirmResult(true)
                                        showDialog.value = false
                                    }
                                },
                                text = stringResource(R.string.confirm),
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.textButtonColorsPrimary()
                            )
                        }
                    }
                }
            )
        }

        is WebUIEvent.ShowPrompt -> {
            val showDialog = remember(event) { mutableStateOf(true) }
            val promptText = remember(event) { mutableStateOf(event.defaultValue) }
            MiuixAnimatedOverlayDialog(
                surface = miuixGlassDialogSurface(),
                motion = miuixGlassDialogMotion(),
                show = showDialog.value,
                onDismissRequest = { webUIState.onPromptResult(null) },
                content = { dismiss, dismissAfter ->
                    Column {
                        // 与 Material 皮肤对齐：prompt 文案作为浮动标签，不再在输入框上方重复展示。
                        AppFloatingTextField(
                            glass = true,
                            value = promptText.value,
                            onValueChange = { promptText.value = it },
                            label = event.message,
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TextButton(
                                onClick = {
                                    dismissAfter {
                                        webUIState.onPromptResult(null)
                                        showDialog.value = false
                                    }
                                },
                                text = stringResource(android.R.string.cancel),
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(20.dp))
                            TextButton(
                                onClick = {
                                    dismissAfter {
                                        webUIState.onPromptResult(promptText.value)
                                        showDialog.value = false
                                    }
                                },
                                text = stringResource(R.string.confirm),
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.textButtonColorsPrimary()
                            )
                        }
                    }
                }
            )
        }

        is WebUIEvent.ShowFileChooser -> {
            LaunchedEffect(event) {
                try {
                    fileLauncher.launch(event.intent)
                } catch (_: Exception) {
                    webUIState.onFileChooserResult(null)
                }
            }
        }

        else -> {}
    }
}
