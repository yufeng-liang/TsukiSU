package com.sukisu.ultra.ui.screen.settings.zygisknext

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogMotion
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogSurface
import com.sukisu.ultra.ui.theme.backgroundAwareCardColors
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ui.viewmodel.ZygiskNextUiState
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

/** Root 与安全页 / 模块页空态共用的 Zygisk Next 推荐下载栏（Miuix 主题）。 */
@Composable
internal fun ZygiskNextCardMiuix(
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

    // 状态配色：已生效走统一成功绿卡片底（与主页「工作中」同款），
    // 但标题/正文/次要说明仍使用普通主题文字色，绿色只留给右下角大勾与右上角「已生效」标签。
    val activeContainer = if (isDark) UiSemanticColors.SuccessContainerDark else UiSemanticColors.SuccessContainerLight

    Column(Modifier.padding(top = 12.dp)) {
        // 外框按卡片圆角裁切：右下角大勾通过 offset 探出卡片边界，但只在圆角内露出，不会溢出到卡片外。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .squircleClip(CardDefaults.CornerRadius),
        ) {
            AppCard(
                modifier = Modifier.fillMaxWidth(),
                colors = if (isActive) {
                    backgroundAwareCardColors(color = activeContainer)
                } else {
                    backgroundAwareCardColors()
                },
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (isActive) {
                        // 与主页「工作中」卡完全同款：大圆环+勾放在右下角并向外偏移，从卡片边角探出一部分。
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
                        // 标题行：左侧标题/副标题保持整洁（不再放重复的勾图标），
                        // 右上角固定放动作按钮 / 进度 / 「已生效」标签，标题列可换行不挤压。
                        Row(verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f)) {
                                MiuixText(
                                    text = stringResource(R.string.settings_zygisk_next),
                                    style = MiuixTheme.textStyles.title4,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                MiuixText(
                                    text = stringResource(R.string.zygisk_next_recommend_tag),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            if (state.stage != ZygiskNextStage.SimilarInstalled) {
                                Spacer(Modifier.width(8.dp))
                            }
                            CardActionSlotMiuix(
                                state = state,
                                onDownload = onDownload,
                                onRetryRelease = onRetryRelease,
                                onInstall = onInstall,
                                onReboot = onReboot,
                                onCancelDownload = onCancelDownload,
                            )
                        }

                        if (state.stage == ZygiskNextStage.Recommended) {
                            MiuixText(
                                text = stringResource(R.string.zygisk_next_recommend_summary),
                                style = MiuixTheme.textStyles.body2,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                            MiuixText(
                                text = status,
                                style = MiuixTheme.textStyles.body2,
                                color = if (state.downloadError || state.releaseError != null && state.release == null) {
                                    colorScheme.error
                                } else {
                                    colorScheme.onSurfaceVariantSummary
                                },
                            )
                        } else {
                            MiuixText(
                                text = status,
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurface,
                            )
                            if (details.isNotBlank()) {
                                MiuixText(
                                    text = details,
                                    style = MiuixTheme.textStyles.body2,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .squircleClip(6.dp)
                                .clickable(role = Role.Button) { uriHandler.openUri(ZYGISK_NEXT_REPO_URL) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MiuixText(
                                text = stringResource(R.string.zygisk_next_source),
                                style = MiuixTheme.textStyles.footnote1,
                                color = colorScheme.primary,
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Rounded.OpenInNew,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 卡片右上角操作区：按状态给出主按钮 / 进度胶囊 / 成功徽标；纯信息状态不占位。 */
@Composable
private fun CardActionSlotMiuix(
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

        // 已装类似模块：纯信息状态，没有可执行动作。
        ZygiskNextStage.SimilarInstalled -> Unit

        ZygiskNextStage.Recommended -> {
            if (state.releaseLoading && state.release == null) {
                MiuixButton(
                    onClick = {},
                    enabled = false,
                    minHeight = 38.dp,
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    MiuixText(
                        text = stringResource(R.string.zygisk_next_action_preparing),
                        style = MiuixTheme.textStyles.body2,
                    )
                }
            } else if (state.releaseError != null && state.release == null) {
                MiuixButton(
                    onClick = onRetryRelease,
                    minHeight = 38.dp,
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    MiuixText(
                        text = stringResource(R.string.zygisk_next_action_retry),
                        style = MiuixTheme.textStyles.body2,
                    )
                }
            } else {
                MiuixButton(
                    onClick = onDownload,
                    minHeight = 38.dp,
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    MiuixText(
                        text = stringResource(
                            if (state.downloadError) R.string.zygisk_next_action_retry
                            else R.string.zygisk_next_action_download,
                        ),
                        style = MiuixTheme.textStyles.body2,
                    )
                }
            }
        }

        ZygiskNextStage.Downloading -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProgressFillCapsule(
                    progress = state.downloadProgress / 100f,
                    trackColor = colorScheme.secondaryContainer,
                    fillColor = colorScheme.primary,
                    contentColor = colorScheme.onSecondaryContainer,
                    stableContent = { pillContentColor ->
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                tint = pillContentColor,
                                modifier = Modifier.size(20.dp),
                            )
                            MiuixText(
                                modifier = Modifier.padding(start = 6.dp),
                                text = stringResource(R.string.module_update_progress_percent, 100),
                                color = pillContentColor,
                                fontWeight = FontWeight.Medium,
                                style = MiuixTheme.textStyles.body1,
                            )
                        }
                    },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            tint = it,
                            modifier = Modifier.size(20.dp),
                        )
                        MiuixText(
                            modifier = Modifier.padding(start = 6.dp),
                            text = stringResource(
                                R.string.module_update_progress_percent,
                                state.downloadProgress,
                            ),
                            color = it,
                            fontWeight = FontWeight.Medium,
                            style = MiuixTheme.textStyles.body1,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                MiuixTextButton(
                    text = stringResource(R.string.cancel),
                    onClick = onCancelDownload,
                )
            }
        }

        ZygiskNextStage.Downloaded -> {
            MiuixButton(
                onClick = onInstall,
                minHeight = 38.dp,
                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                MiuixText(
                    text = stringResource(R.string.zygisk_next_action_install),
                    style = MiuixTheme.textStyles.body2,
                )
            }
        }

        ZygiskNextStage.PendingRestart -> {
            MiuixButton(
                onClick = onReboot,
                minHeight = 38.dp,
                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                MiuixText(
                    text = stringResource(R.string.zygisk_next_action_reboot),
                    style = MiuixTheme.textStyles.body2,
                )
            }
        }
    }
}

/** 下载完成后的「是否立即安装」确认框（Miuix）。 */
@Composable
internal fun ZygiskNextInstallDialogMiuix(
    state: ZygiskNextUiState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    var lastState by remember { mutableStateOf(state) }
    if (state.showInstallPrompt) lastState = state
    val activeState = lastState
    val version = zygiskVersionLabel(activeState.downloadedVersion ?: activeState.release?.version)
    val message = if (version != null) {
        stringResource(R.string.zygisk_next_install_prompt_message, version)
    } else {
        stringResource(R.string.zygisk_next_install_prompt_message_no_version)
    }
    MiuixAnimatedOverlayDialog(
        show = state.showInstallPrompt,
        title = stringResource(R.string.zygisk_next_install_prompt_title),
        surface = miuixGlassDialogSurface(),
        motion = miuixGlassDialogMotion(),
        onDismissRequest = onDismiss,
        content = { dismiss, dismissAfter ->
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MiuixText(message)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MiuixTextButton(
                        text = stringResource(R.string.zygisk_next_install_prompt_later),
                        onClick = dismiss,
                        modifier = Modifier.weight(1f),
                        minHeight = 48.dp,
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    )
                    MiuixButton(
                        onClick = { dismissAfter { onConfirm() } },
                        modifier = Modifier.weight(1f),
                        minHeight = 48.dp,
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        colors = ButtonDefaults.buttonColorsPrimary(),
                    ) {
                        MiuixText(
                            text = stringResource(R.string.zygisk_next_install_prompt_confirm),
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                }
            }
        },
    )
}
