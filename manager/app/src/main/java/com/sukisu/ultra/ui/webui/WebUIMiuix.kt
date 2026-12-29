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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
    var lastDialogEvent by remember { mutableStateOf<WebUIEvent?>(null) }
    val dialogVisible = remember { mutableStateOf(false) }
    val promptText = remember { mutableStateOf("") }
    val currentEvent = webUIState.uiEvent

    LaunchedEffect(currentEvent) {
        when (val event = currentEvent) {
            is WebUIEvent.ShowAlert, is WebUIEvent.ShowConfirm -> {
                lastDialogEvent = event
                dialogVisible.value = true
            }

            is WebUIEvent.ShowPrompt -> {
                lastDialogEvent = event
                promptText.value = event.defaultValue
                dialogVisible.value = true
            }

            is WebUIEvent.ShowFileChooser -> {
                try {
                    fileLauncher.launch(event.intent)
                } catch (_: Exception) {
                    webUIState.onFileChooserResult(null)
                }
            }

            else -> Unit
        }
    }

    val event = lastDialogEvent ?: return
    val dismissRequest: (() -> Unit)? = when (event) {
        is WebUIEvent.ShowConfirm -> {
            {
                dialogVisible.value = false
                webUIState.onConfirmResult(false)
            }
        }

        is WebUIEvent.ShowPrompt -> {
            {
                dialogVisible.value = false
                webUIState.onPromptResult(null)
            }
        }

        else -> null
    }

    MiuixAnimatedOverlayDialog(
        surface = miuixGlassDialogSurface(),
        motion = miuixGlassDialogMotion(),
        show = dialogVisible.value && currentEvent != null,
        onDismissRequest = dismissRequest,
        content = { _, _ ->
            when (event) {
                is WebUIEvent.ShowAlert -> {
                    Column {
                        Text(event.message)
                        Spacer(Modifier.height(12.dp))
                        TextButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                dialogVisible.value = false
                                webUIState.onAlertResult()
                            },
                            text = stringResource(R.string.confirm),
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                    }
                }

                is WebUIEvent.ShowConfirm -> {
                    Column {
                        Text(event.message)
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TextButton(
                                onClick = {
                                    dialogVisible.value = false
                                    webUIState.onConfirmResult(false)
                                },
                                text = stringResource(android.R.string.cancel),
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(20.dp))
                            TextButton(
                                onClick = {
                                    dialogVisible.value = false
                                    webUIState.onConfirmResult(true)
                                },
                                text = stringResource(R.string.confirm),
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.textButtonColorsPrimary()
                            )
                        }
                    }
                }

                is WebUIEvent.ShowPrompt -> {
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
                                    dialogVisible.value = false
                                    webUIState.onPromptResult(null)
                                },
                                text = stringResource(android.R.string.cancel),
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(20.dp))
                            TextButton(
                                onClick = {
                                    val value = promptText.value
                                    dialogVisible.value = false
                                    webUIState.onPromptResult(value)
                                },
                                text = stringResource(R.string.confirm),
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.textButtonColorsPrimary()
                            )
                        }
                    }
                }

                else -> Unit
            }
        }
    )
}
