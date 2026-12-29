package com.sukisu.ultra.ai

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.miuix.miuixReadableCheckboxColors
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ui.util.stableSafeDrawing
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Checkbox as MiuixCheckbox
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme



/** 多选助手图片后一次性分享；Material 版。 */
@Composable
internal fun AiMultiImageShareDialogMaterial(
    paths: List<String>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onSelectAll: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ai_share_images_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
            ) {
                paths.forEachIndexed { index, path ->
                    val checked = path in selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggle(path) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = checked, onCheckedChange = { onToggle(path) })
                        Text(
                            text = path.substringAfterLast('/').ifBlank { stringResource(R.string.ai_share_image_name, index + 1) },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onShare, enabled = selected.isNotEmpty()) {
                Text(stringResource(R.string.ai_share_selected, selected.size))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onSelectAll, enabled = selected.size < paths.size) {
                    Text(stringResource(R.string.ai_select_all))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.ai_cancel))
                }
            }
        },
    )
}

/** 多选助手图片后一次性分享；Miuix 版。 */
@Composable
internal fun AiMultiImageShareDialogMiuix(
    paths: List<String>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onSelectAll: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        DialogSystemBarAppearance(darkTheme = isInDarkTheme())
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.stableSafeDrawing)
                .padding(horizontal = 24.dp, vertical = 16.dp)
                .squircleBackground(color = colorScheme.surface, cornerRadius = 24.dp)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MiuixText(
                text = stringResource(R.string.ai_share_images_title),
                style = MiuixTheme.textStyles.title3,
                color = colorScheme.onBackground,
            )
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
            ) {
                paths.forEachIndexed { index, path ->
                    val checked = path in selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggle(path) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MiuixCheckbox(
                            checked = checked,
                            onCheckedChange = { onToggle(path) },
                            colors = miuixReadableCheckboxColors(),
                        )
                        MiuixText(
                            text = path.substringAfterLast('/').ifBlank { stringResource(R.string.ai_share_image_name, index + 1) },
                            style = MiuixTheme.textStyles.body2,
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                MiuixTextButton(
                    text = stringResource(R.string.ai_select_all),
                    onClick = onSelectAll,
                    enabled = selected.size < paths.size,
                )
                MiuixTextButton(
                    text = stringResource(R.string.ai_cancel),
                    onClick = onDismiss,
                )
                MiuixTextButton(
                    text = stringResource(R.string.ai_share_selected, selected.size),
                    onClick = onShare,
                    enabled = selected.isNotEmpty(),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}
