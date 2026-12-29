package com.sukisu.ultra.ai

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog
import top.yukonga.miuix.kmp.squircle.squircleClip
import com.sukisu.ultra.R

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import androidx.compose.runtime.LaunchedEffect

/**
 * 待发送消息队列面板（Material 主题）。
 *
 * 放在输入框上方、底部浮层内部；列表最高 132dp，加上标题和边距后整体不超过 180dp，
 * 不会遮挡下方的输入框。
 */
@Composable
fun AiQueuedMessagesPanelMaterial(
    messages: List<AiQueuedMessage>,
    paused: Boolean,
    onResume: () -> Unit,
    onEdit: (String, String) -> Unit,
    onDelete: (String) -> Unit,
) {
    if (messages.isEmpty()) return
    var editing by remember { mutableStateOf<AiQueuedMessage?>(null) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp),
    ) {
        Column(
            modifier = Modifier.padding(start = 12.dp, top = 6.dp, end = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.ai_queue_title, messages.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (paused) {
                    Text(
                        text = stringResource(R.string.ai_queue_paused),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                    TextButton(
                        onClick = onResume,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) {
                        Text(stringResource(R.string.ai_queue_resume))
                    }
                }
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = if (paused) 96.dp else 132.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(messages, key = { it.id }) { message ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceBright,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, top = 4.dp, bottom = 4.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                if (message.text.isNotBlank()) {
                                    Text(
                                        text = message.text,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (message.images.isNotEmpty()) {
                                    Text(
                                        text = stringResource(
                                            R.string.ai_queue_image_count,
                                            message.images.size,
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (message.files.isNotEmpty()) {
                                    Text(
                                        text = stringResource(
                                            R.string.ai_queue_file_count,
                                            message.files.size,
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            IconButton(
                                onClick = { editing = message },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = stringResource(R.string.ai_queue_edit),
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = { onDelete(message.id) },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.ai_queue_delete),
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    editing?.let { message ->
        AiQueueEditDialogMaterial(
            message = message,
            onDismiss = { editing = null },
            onSave = { text ->
                onEdit(message.id, text)
                editing = null
            },
        )
    }
}

@Composable
private fun AiQueueEditDialogMaterial(
    message: AiQueuedMessage,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var text by remember(message.id) { mutableStateOf(message.text) }
    AiExpressiveDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ai_queue_edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 5,
                    placeholder = { Text(stringResource(R.string.ai_chat_input_hint)) },
                )
                if (message.images.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.ai_queue_image_count, message.images.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (message.files.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.ai_queue_file_count, message.files.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(text) },
                enabled = text.trim().isNotEmpty(),
            ) {
                Text(stringResource(R.string.ai_queue_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.ai_queue_cancel))
            }
        },
    )
}

/**
 * 待发送消息队列面板（Miuix 主题）。
 *
 * 与 Material 版本保持同样的信息层级与 180dp 上限，全部使用 Miuix 组件和 token。
 */
@Composable
fun AiQueuedMessagesPanelMiuix(
    messages: List<AiQueuedMessage>,
    paused: Boolean,
    onResume: () -> Unit,
    onEdit: (String, String) -> Unit,
    onDelete: (String) -> Unit,
) {
    if (messages.isEmpty()) return
    var editing by remember { mutableStateOf<AiQueuedMessage?>(null) }
    AiAppCard(modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MiuixText(
                    text = stringResource(R.string.ai_queue_title, messages.size),
                    style = MiuixTheme.textStyles.body2,
                    color = colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.weight(1f),
                )
                if (paused) {
                    MiuixText(
                        text = stringResource(R.string.ai_queue_paused),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.primary,
                    )
                    MiuixTextButton(
                        text = stringResource(R.string.ai_queue_resume),
                        onClick = onResume,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = if (paused) 96.dp else 132.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(messages, key = { it.id }) { message ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .squircleClip(12.dp)
                            .background(colorScheme.surfaceContainerHigh)
                            .padding(start = 10.dp, top = 4.dp, bottom = 4.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            if (message.text.isNotBlank()) {
                                MiuixText(
                                    text = message.text,
                                    style = MiuixTheme.textStyles.body2,
                                    color = colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (message.images.isNotEmpty()) {
                                MiuixText(
                                    text = stringResource(
                                        R.string.ai_queue_image_count,
                                        message.images.size,
                                    ),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            if (message.files.isNotEmpty()) {
                                MiuixText(
                                    text = stringResource(
                                        R.string.ai_queue_file_count,
                                        message.files.size,
                                    ),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                        MiuixIconButton(
                            onClick = { editing = message },
                            modifier = Modifier.size(32.dp),
                        ) {
                            MiuixIcon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = stringResource(R.string.ai_queue_edit),
                                modifier = Modifier.size(16.dp),
                                tint = colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        MiuixIconButton(
                            onClick = { onDelete(message.id) },
                            modifier = Modifier.size(32.dp),
                        ) {
                            MiuixIcon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.ai_queue_delete),
                                modifier = Modifier.size(16.dp),
                                tint = colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
    var lastEditing by remember { mutableStateOf(editing) }
    if (editing != null) lastEditing = editing
    lastEditing?.let { message ->
        AiQueueEditDialogMiuix(
            show = editing != null,
            message = message,
            onDismiss = { editing = null },
            onSave = { text ->
                onEdit(message.id, text)
                editing = null
            },
        )
    }
}

@Composable
private fun AiQueueEditDialogMiuix(
    show: Boolean = true,
    message: AiQueuedMessage,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var text by remember(message.id) { mutableStateOf(message.text) }
    LaunchedEffect(show, message.id) {
        if (show) text = message.text
    }
    MiuixAnimatedOverlayDialog(surface = aiGlassDialogSurface(), 
    motion = aiGlassDialogMotion(),
        show = show,
        title = stringResource(R.string.ai_queue_edit_title),
        onDismissRequest = onDismiss,
        content = { onDismiss, dismissAfter ->
            AiGlassTextFieldOrFallback(
                glass = true,
                value = text,
                onValueChange = { text = it },
                label = stringResource(R.string.ai_queue_edit_title),
                useLabelAsPlaceholder = true,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth(),
            )
            if (message.images.isNotEmpty()) {
                MiuixText(
                    text = stringResource(R.string.ai_queue_image_count, message.images.size),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            if (message.files.isNotEmpty()) {
                MiuixText(
                    text = stringResource(R.string.ai_queue_file_count, message.files.size),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MiuixTextButton(
                    text = stringResource(R.string.ai_queue_cancel),
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                MiuixTextButton(
                    text = stringResource(R.string.ai_queue_save),
                    onClick = { dismissAfter { onSave(text) } },
                    enabled = text.trim().isNotEmpty(),
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        },
    )
}
