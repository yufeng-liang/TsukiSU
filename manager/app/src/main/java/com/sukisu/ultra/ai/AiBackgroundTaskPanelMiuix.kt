package com.sukisu.ultra.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ui.util.stableSafeDrawing
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

/**
 * Miuix 版「后台任务面板」。
 *
 * 与 Material 版（AiBackgroundTaskPanelMaterial.kt）成对维护：任务列表、状态 / 进度、
 * 可滚动日志、可取消按钮或不可取消说明；空列表显示占位文案。只读宿主状态。
 */
@Composable
internal fun AiBackgroundTaskPanelMiuix(
    tasks: List<AiBackgroundTask>,
    onCancel: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        DialogSystemBarAppearance(darkTheme = isInDarkTheme())
        Box(
            modifier = modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.stableSafeDrawing)
                .padding(horizontal = 16.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .squircleBackground(color = colorScheme.surface, cornerRadius = 28.dp)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.ai_background_tasks),
                        style = MiuixTheme.textStyles.title3,
                        color = colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.ai_close),
                            modifier = Modifier.padding(8.dp),
                            tint = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.ai_background_tasks_note),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                )

                if (tasks.isEmpty()) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.ai_background_task_empty),
                            style = MiuixTheme.textStyles.body2,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        tasks.forEach { task ->
                            AiBackgroundTaskCardMiuix(task, onCancel)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiBackgroundTaskStatusIconMiuix(status: AiBackgroundTaskStatus) {
    when (status) {
        AiBackgroundTaskStatus.RUNNING -> CircularProgressIndicator(
            modifier = Modifier.size(22.dp),
            size = 22.dp,
        )

        AiBackgroundTaskStatus.SUCCEEDED -> Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = stringResource(R.string.ai_background_task_status_succeeded),
            tint = colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )

        AiBackgroundTaskStatus.FAILED -> Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = stringResource(R.string.ai_background_task_status_failed),
            tint = colorScheme.error,
            modifier = Modifier.size(22.dp),
        )

        AiBackgroundTaskStatus.CANCELLED -> Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.ai_background_task_status_cancelled),
            tint = colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun AiBackgroundTaskCardMiuix(
    task: AiBackgroundTask,
    onCancel: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .squircleBackground(color = colorScheme.surfaceContainer, cornerRadius = 16.dp)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AiBackgroundTaskStatusIconMiuix(task.status)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.title,
                    style = MiuixTheme.textStyles.body1,
                    color = colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = task.progressLabel(),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }

        if (task.log.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .squircleBackground(
                        color = colorScheme.surfaceContainerHigh,
                        cornerRadius = 12.dp,
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp),
            ) {
                Text(
                    text = task.log,
                    style = MiuixTheme.textStyles.footnote1,
                    fontFamily = FontFamily.Monospace,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (task.canCancel) {
                Button(
                    onClick = { onCancel(task.id) },
                    colors = ButtonDefaults.buttonColors(),
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.ai_background_task_cancel),
                        style = MiuixTheme.textStyles.button,
                    )
                }
            } else if (task.cancelHint.isNotBlank()) {
                Text(
                    text = task.cancelHint,
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}
