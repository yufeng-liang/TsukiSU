package com.sukisu.ultra.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sukisu.ultra.ai.api.AiModuleFlashPhase
import com.sukisu.ultra.ai.api.AiModuleFlashState

/**
 * Material 3 版「模块刷入全屏浮层」。
 *
 * 从卡片点进来（[AiModuleFlashCardMaterial] 的 onOpen）：阶段英雄区 + 完整可滚动安装日志 + 底部操作区。
 * Dialog 写法与 AiFullscreenPagerDialog 一致：usePlatformDefaultWidth = false + decorFitsSystemWindows = false，
 * 自己用 WindowInsets.safeDrawing 让开状态栏与手势区。
 * 关闭只走右上角 X（刷入成功后底部不再放「关闭」，避免和「重启」并列时误触）。
 * [state] 为 null 表示当前没有刷入任务，浮层只显示「无任务」占位。
 */
@Composable
internal fun AiModuleFlashDialogMaterial(
    show: Boolean,
    state: AiModuleFlashState?,
    softReboot: Boolean,
    onDismiss: () -> Unit,
    onReboot: () -> Unit,
    onUninstall: () -> Unit,
    onCancel: () -> Unit,
) {
    if (!show) return
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // 不铺满全屏：外层先让开系统栏、再留 20dp 呼吸位，里面是一张圆角卡片。
        // 之前 fillMaxSize 直接顶到状态栏和手势条，在 2400px 高的真机上非常压。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.ai_module_flash_card_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.ai_module_flash_close),
                        )
                    }
                }
                val idleLabel = stringResource(R.string.ai_module_flash_idle)
                if (state == null) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = idleLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        OutlinedButton(onClick = onDismiss) {
                            Text(text = stringResource(R.string.ai_module_flash_close))
                        }
                    }
                } else {
                    val accent = aiModuleFlashAccentMaterial(state.phase)
                    Spacer(modifier = Modifier.height(12.dp))
                    // 英雄区：48dp 圆角阶段图标 + 阶段名 + 模块名，一眼看清「现在到哪一步了」。
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(accent.container),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = aiModuleFlashIconMaterial(state.phase),
                                contentDescription = null,
                                tint = accent.content,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(aiModuleFlashPhaseLabelResMaterial(state.phase)),
                                style = MaterialTheme.typography.headlineSmall,
                                // 成功态的阶段名用语义绿，和卡片里的「已完成」保持一致。
                                color = if (state.phase == AiModuleFlashPhase.SUCCESS) {
                                    AiModuleFlashSuccessLabel
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = state.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (state.awaitingKey && state.isRunning) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.ai_module_flash_awaiting_key_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (state.phase == AiModuleFlashPhase.SUCCESS && state.needsReboot) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.ai_module_flash_needs_reboot),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (state.error.isNotBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = state.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.ai_module_flash_log_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val logText = state.text.trim()
                    val scrollState = rememberScrollState()
                    // 日志实时增长：每次内容变化都贴到底部，用户不用手动追。
                    LaunchedEffect(logText, scrollState.maxValue) {
                        scrollState.scrollTo(scrollState.maxValue)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .verticalScroll(scrollState)
                            .padding(12.dp),
                    ) {
                        Text(
                            text = if (logText.isEmpty()) idleLabel else logText,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (state.phase == AiModuleFlashPhase.DOWNLOADING) {
                            OutlinedButton(onClick = onCancel) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = stringResource(R.string.ai_module_flash_cancel))
                            }
                        }
                        if (state.phase == AiModuleFlashPhase.FAILED) {
                            OutlinedButton(onClick = onUninstall) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.error,
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.ai_module_flash_uninstall_residue),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }

                        if (state.phase == AiModuleFlashPhase.SUCCESS && state.needsReboot) {
                            // 唯一的底部主操作：纯图标圆形按钮（圆形 = 一次性的、明确的重启动作）。
                            FilledIconButton(
                                onClick = onReboot,
                                modifier = Modifier.size(56.dp),
                                shape = CircleShape,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(
                                        if (softReboot) {
                                            R.string.ai_module_flash_reboot_soft
                                        } else {
                                            R.string.ai_module_flash_reboot
                                        },
                                    ),
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                    }
                }
                }
            }
        }
    }
}
