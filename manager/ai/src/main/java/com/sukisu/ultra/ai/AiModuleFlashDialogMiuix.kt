package com.sukisu.ultra.ai

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sukisu.ultra.ai.api.AiModuleFlashPhase
import com.sukisu.ultra.ai.api.AiModuleFlashState
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

/**
 * Miuix 版「模块刷入全屏浮层」。
 *
 * 与 Material 版（AiModuleFlashDialogMaterial.kt）成对维护：阶段英雄区 + 完整可滚动安装日志 + 底部操作区。
 * 关闭只走右上角 X（刷入成功后底部不再放「关闭」，避免和「重启」并列时误触）。
 * [state] 为 null 表示当前没有刷入任务，浮层只显示「无任务」占位。
 */
@Composable
internal fun AiModuleFlashDialogMiuix(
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
        // 不铺满全屏：外层让开系统栏再留 16dp 呼吸位，里面是 squircle 圆角卡片，
        // 避免顶栏贴状态栏、按钮贴手势条。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                // miuix 页面水平边距 12.dp（AGENTS.md 第 2 节）。
                .padding(horizontal = 12.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .squircleBackground(color = colorScheme.surface, cornerRadius = 24.dp)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.ai_module_flash_card_title),
                    style = MiuixTheme.textStyles.title3,
                    color = colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
                // 关闭图标用 Material 的 X：miuix 的 Symbol.Close2 在 0.9.5-rc04 里画的是电源符号，
                // Symbol.Clear 是橡皮擦，两者都不是「关闭」语义。FlashMiuix.kt:130 已有同款混用先例。
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.ai_module_flash_close),
                        modifier = Modifier.padding(8.dp),
                        tint = colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            val idleLabel = stringResource(R.string.ai_module_flash_idle)
            if (state == null) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = idleLabel,
                    style = MiuixTheme.textStyles.body2,
                    color = colorScheme.onSurfaceVariantSummary,
                )
                Spacer(modifier = Modifier.weight(1f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(),
                        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.ai_module_flash_close),
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                }
            } else {
                val accent = aiModuleFlashAccentMiuix(state.phase)
                Spacer(modifier = Modifier.height(12.dp))
                // 英雄区：48dp 圆角阶段图标 + 阶段名 + 模块名。
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .squircleBackground(color = accent.container, cornerRadius = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        aiModuleFlashIconMiuix(
                            phase = state.phase,
                            modifier = Modifier.size(26.dp),
                            tint = accent.content,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(aiModuleFlashPhaseLabelResMiuix(state.phase)),
                            style = MiuixTheme.textStyles.title2,
                            // 成功态的阶段名用语义绿，和卡片里的「已完成」保持一致。
                            color = if (state.phase == AiModuleFlashPhase.SUCCESS) {
                                AiModuleFlashSuccessLabel
                            } else {
                                colorScheme.onBackground
                            },
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = state.displayName,
                            style = MiuixTheme.textStyles.body2,
                            color = colorScheme.onSurfaceVariantSummary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (state.awaitingKey && state.isRunning) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.ai_module_flash_awaiting_key_hint),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.primary,
                    )
                }
                if (state.phase == AiModuleFlashPhase.SUCCESS && state.needsReboot) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.ai_module_flash_needs_reboot),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.primary,
                    )
                }
                if (state.error.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = state.error,
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.error,
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.ai_module_flash_log_title),
                    style = MiuixTheme.textStyles.headline2,
                    color = colorScheme.onBackground,
                )
                Spacer(modifier = Modifier.height(6.dp))
                val logText = state.text.trim()
                val scrollState = rememberScrollState()
                // 日志实时增长：每次内容变化都贴到底部。
                LaunchedEffect(logText, scrollState.maxValue) {
                    scrollState.scrollTo(scrollState.maxValue)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .squircleBackground(color = colorScheme.surfaceContainer, cornerRadius = 12.dp)
                        .verticalScroll(scrollState)
                        .padding(12.dp),
                ) {
                    Text(
                        text = if (logText.isEmpty()) idleLabel else logText,
                        style = MiuixTheme.textStyles.footnote1,
                        fontFamily = FontFamily.Monospace,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.phase == AiModuleFlashPhase.DOWNLOADING) {
                        Button(
                            onClick = onCancel,
                            colors = ButtonDefaults.buttonColors(),
                            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                // 用 Material 的叉号：miuix 的 Symbol.Close2 画的是电源符号，语义不对。
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = colorScheme.onSecondaryVariant,
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = stringResource(R.string.ai_module_flash_cancel),
                                style = MiuixTheme.textStyles.button,
                            )
                        }
                    }
                    if (state.phase == AiModuleFlashPhase.FAILED) {
                        Button(
                            onClick = onUninstall,
                            colors = ButtonDefaults.buttonColors(),
                            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = colorScheme.error,
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = stringResource(R.string.ai_module_flash_uninstall_residue),
                                style = MiuixTheme.textStyles.button,
                                color = colorScheme.error,
                            )
                        }
                    }

                    if (state.phase == AiModuleFlashPhase.SUCCESS && state.needsReboot) {
                        // 唯一的底部主操作：纯图标圆形按钮（56dp 圆 = squircle 圆角 28dp），只表示重启。
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .squircleBackground(color = colorScheme.primary, cornerRadius = 28.dp)
                                .clickable(onClick = onReboot),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                                contentDescription = stringResource(
                                    if (softReboot) {
                                        R.string.ai_module_flash_reboot_soft
                                    } else {
                                        R.string.ai_module_flash_reboot
                                    },
                                ),
                                modifier = Modifier.size(26.dp),
                                tint = colorScheme.onPrimary,
                            )
                        }
                    }
                }
                }
            }
        }
    }
}
