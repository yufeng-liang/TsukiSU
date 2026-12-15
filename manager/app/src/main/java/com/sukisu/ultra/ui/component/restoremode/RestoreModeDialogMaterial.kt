package com.sukisu.ultra.ui.component.restoremode

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.data.backup.RestoreMode
import com.sukisu.ultra.ui.component.material.SegmentedColumn
import com.sukisu.ultra.ui.component.material.SegmentedRadioItem
import com.sukisu.ultra.ui.component.material.destructiveTextButtonColors

@Composable
fun RestoreModeDialogMaterial(
    show: Boolean,
    hasPartition: Boolean,
    onDismissRequest: () -> Unit,
    onConfirm: (RestoreMode) -> Unit,
) {
    if (!show) return
    // 默认兼容：它是「只加不删」的那一边，手滑点确认也不会删掉本机独有内容。
    // 用 remember 而不是 rememberSaveable：这张单的语义是「每次都重新问一遍」，上次选了覆盖
    // 不等于这次也要覆盖。saveable 会跨配置变更把上次的选择带回来，与这里的意思相反。
    var picked by remember { mutableStateOf(RestoreMode.MERGE) }
    val destructive = picked == RestoreMode.OVERWRITE

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = {
            Text(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                text = stringResource(R.string.backup_restore_mode_title),
                textAlign = TextAlign.Center,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.backup_restore_mode_intro),
                    style = MaterialTheme.typography.bodyMedium,
                )
                SegmentedColumn(
                    content = RestoreMode.entries.map { mode ->
                        {
                            // 无障碍：这一组是单选。`SegmentedRadioItem` 内部只挂了 onClick，
                            // 读屏会念成普通按钮；在外面包一层合并语义，告诉它是「单选按钮 +
                            // 选中/未选中」。Miuix 侧用的是 RadioButtonPreference，自带这两种语义。
                            Box(
                                modifier = Modifier.semantics(mergeDescendants = true) {
                                    role = Role.RadioButton
                                    // 这里不能写成裸 `selected =`：会撞上语义作用域的同名属性，
                                    // 所以状态变量叫 picked，语义属性用 this 显式指过去。
                                    this.selected = picked == mode
                                },
                            ) {
                                SegmentedRadioItem(
                                    title = stringResource(mode.titleRes()),
                                    summary = stringResource(mode.descRes()),
                                    selected = picked == mode,
                                    onClick = { picked = mode },
                                )
                            }
                        }
                    },
                )
                if (hasPartition) {
                    Text(
                        text = stringResource(R.string.backup_restore_mode_partition_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(picked) },
                // 选了覆盖就把「恢复」变成红色：这一下会删东西，按钮本身该有区别。
                colors = if (destructive) {
                    destructiveTextButtonColors()
                } else {
                    ButtonDefaults.textButtonColors()
                },
            ) {
                Text(stringResource(R.string.backup_restore))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

/** 两种模式的标题/说明在 Material 与 Miuix 两套实现里共用，避免两边说法不一致。 */
internal fun RestoreMode.titleRes(): Int = when (this) {
    RestoreMode.MERGE -> R.string.backup_restore_mode_merge_title
    RestoreMode.OVERWRITE -> R.string.backup_restore_mode_overwrite_title
}

internal fun RestoreMode.descRes(): Int = when (this) {
    RestoreMode.MERGE -> R.string.backup_restore_mode_merge_desc
    RestoreMode.OVERWRITE -> R.string.backup_restore_mode_overwrite_desc
}
