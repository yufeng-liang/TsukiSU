package com.sukisu.ultra.ui.screen.settings.zygisknext

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.ai.api.UiSemanticColors
import com.sukisu.ultra.ui.component.ProgressFillCapsule
import com.sukisu.ultra.ui.component.material.SegmentedColumn
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ui.viewmodel.ZygiskNextUiState

/** Root 与安全页 / 模块页空态共用的 Zygisk Next 推荐下载栏（Material 主题）。 */
@Composable
internal fun ZygiskNextCardMaterial(
    state: ZygiskNextUiState,
    onDownload: () -> Unit,
    onRetryRelease: () -> Unit,
    onInstall: () -> Unit,
    onReboot: () -> Unit,
    onCancelDownload: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val status = zygiskNextStatusSummary(state)
    val details = if (
        state.stage == ZygiskNextStage.Active || state.stage == ZygiskNextStage.SimilarInstalled
    ) {
        zygiskNextProviderDetails(state.providers)
    } else {
        ""
    }
    val isDark = isInDarkTheme()
    val isActive = state.stage == ZygiskNextStage.Active

    val activeContainer = if (isDark) UiSemanticColors.SuccessContainerDark else UiSemanticColors.SuccessContainerLight
    val cardShape = ListItemDefaults.segmentedShapes(0, 1).shape

    // 与主页「工作中」同款成功绿卡片底；文字仍用普通主题文字色，绿色只用于右下角大勾与卡片层次，不再放右上角「已生效」标签。
    Column(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 13.dp),
    ) {
        SegmentedColumn(
            content = listOf {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = cardShape,
                    color = if (isActive) activeContainer else MaterialTheme.colorScheme.surfaceBright,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    // 按卡片圆角裁切内容：右下角大勾 offset 探出边界后只在圆角内显示。
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(cardShape),
                    ) {
                        if (isActive) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircleOutline,
                                contentDescription = null,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .offset(27.dp, 31.dp)
                                    .size(150.dp),
                                tint = UiSemanticColors.SuccessLight,
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            // 标题行：左侧只放标题/副标题，右上角固定动作按钮 / 进度 / 「已生效」标签。
                            Row(verticalAlignment = Alignment.Top) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.settings_zygisk_next),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = stringResource(R.string.zygisk_next_recommend_tag),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (state.stage != ZygiskNextStage.SimilarInstalled) {
                                    Spacer(Modifier.width(8.dp))
                                }
                                CardActionSlotMaterial(
                                    state = state,
                                    onDownload = onDownload,
                                    onRetryRelease = onRetryRelease,
                                    onInstall = onInstall,
                                    onReboot = onReboot,
                                    onCancelDownload = onCancelDownload,
                                )
                            }

                            if (state.stage == ZygiskNextStage.Recommended) {
                                Text(
                                    text = stringResource(R.string.zygisk_next_recommend_summary),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = status,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (state.downloadError || state.releaseError != null && state.release == null) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            } else {
                                Text(
                                    text = status,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (details.isNotBlank()) {
                                    Text(
                                        text = details,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(role = Role.Button) { uriHandler.openUri(ZYGISK_NEXT_REPO_URL) }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.zygisk_next_source),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Rounded.OpenInNew,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
            },
        )
    }
}

/** 卡片右上角操作区：按状态给出主按钮 / 进度胶囊 / 成功徽标；纯信息状态不占位。 */
@Composable
private fun CardActionSlotMaterial(
    state: ZygiskNextUiState,
    onDownload: () -> Unit,
    onRetryRelease: () -> Unit,
    onInstall: () -> Unit,
    onReboot: () -> Unit,
    onCancelDownload: () -> Unit,
) {
    when (state.stage) {
        // 已生效：卡片正文已经写明「已生效，无需重复安装」，右上角不再放标签占位。
        ZygiskNextStage.Active -> Unit

        // 已装类似模块：纯信息状态，无可执行动作。
        ZygiskNextStage.SimilarInstalled -> Unit

        ZygiskNextStage.Recommended -> {
            if (state.releaseLoading && state.release == null) {
                Button(
                    onClick = {},
                    enabled = false,
                    modifier = Modifier.defaultMinSize(52.dp, 36.dp),
                    shape = ButtonDefaults.textShape,
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(stringResource(R.string.zygisk_next_action_preparing))
                }
            } else if (state.releaseError != null && state.release == null) {
                Button(
                    onClick = onRetryRelease,
                    modifier = Modifier.defaultMinSize(52.dp, 36.dp),
                    shape = ButtonDefaults.textShape,
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(stringResource(R.string.zygisk_next_action_retry))
                }
            } else {
                Button(
                    onClick = onDownload,
                    modifier = Modifier.defaultMinSize(52.dp, 36.dp),
                    shape = ButtonDefaults.textShape,
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(
                        stringResource(
                            if (state.downloadError) R.string.zygisk_next_action_retry
                            else R.string.zygisk_next_action_download,
                        ),
                    )
                }
            }
        }

        ZygiskNextStage.Downloading -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProgressFillCapsule(
                    progress = state.downloadProgress / 100f,
                    trackColor = MaterialTheme.colorScheme.secondaryContainer,
                    fillColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    stableContent = { pillContentColor ->
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                modifier = Modifier.size(20.dp),
                                imageVector = Icons.Outlined.Download,
                                contentDescription = null,
                                tint = pillContentColor,
                            )
                            Text(
                                modifier = Modifier.padding(start = 6.dp),
                                text = stringResource(R.string.module_update_progress_percent, 100),
                                color = pillContentColor,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            modifier = Modifier.size(20.dp),
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            tint = it,
                        )
                        Text(
                            modifier = Modifier.padding(start = 6.dp),
                            text = stringResource(
                                R.string.module_update_progress_percent,
                                state.downloadProgress,
                            ),
                            color = it,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = onCancelDownload) {
                    Text(stringResource(R.string.cancel))
                }
            }
        }

        ZygiskNextStage.Downloaded -> {
            Button(
                onClick = onInstall,
                modifier = Modifier.defaultMinSize(52.dp, 36.dp),
                shape = ButtonDefaults.textShape,
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                Text(stringResource(R.string.zygisk_next_action_install))
            }
        }

        ZygiskNextStage.PendingRestart -> {
            Button(
                onClick = onReboot,
                modifier = Modifier.defaultMinSize(52.dp, 36.dp),
                shape = ButtonDefaults.textShape,
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                Text(stringResource(R.string.zygisk_next_action_reboot))
            }
        }
    }
}

/** 下载完成后的「是否立即安装」确认框（Material）。 */
@Composable
internal fun ZygiskNextInstallDialogMaterial(
    state: ZygiskNextUiState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!state.showInstallPrompt) return
    val version = zygiskVersionLabel(state.downloadedVersion ?: state.release?.version)
    val message = if (version != null) {
        stringResource(R.string.zygisk_next_install_prompt_message, version)
    } else {
        stringResource(R.string.zygisk_next_install_prompt_message_no_version)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.zygisk_next_install_prompt_title)) },
        text = { Text(message) },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text(stringResource(R.string.zygisk_next_install_prompt_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.zygisk_next_install_prompt_later))
            }
        },
    )
}
