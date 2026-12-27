package com.sukisu.ultra.ai

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sukisu.ultra.R
import com.sukisu.ultra.ai.api.AiModuleFlashPhase
import com.sukisu.ultra.ai.api.AiModuleFlashState
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ui.util.DisableDialogDimBehind
import com.sukisu.ultra.ui.util.OneShotCardDialogFrame
import com.sukisu.ultra.ui.util.rememberOneShotCardDialogController
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import com.sukisu.ultra.ui.util.stableSafeDrawing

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
    onUninstall: (String) -> Unit,
    onCancel: () -> Unit,
    onAsk: () -> Unit,
    cleaned: Boolean = false,
) {
    if (!show) return
    val oneShotKey = remember(state?.id) { moduleFlashOneShotKey(state?.id) }
    // 本弹窗用 squircle 自绘表面，不像 SulogMiuix 使用官方玻璃 OverlayDialog，因此 Material /
    // Miuix 都保留同一条 Frame 路径：禁用/无锚点时控制器退化为无动画，targetColor 透明所以
    // 不画底板，只画 0.32 自绘遮罩（稳态表面由内容 squircle 自绘），不会出现平台遮罩和
    // Frame 遮罩叠加，也不影响 Sulog 的玻璃回退。
    val oneShot = rememberOneShotCardDialogController(oneShotKey, onDismiss)
    val requestClose = { oneShot.requestClose() }
    val surfaceColor = colorScheme.surface
    Dialog(
        onDismissRequest = requestClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            // 刷入进行中（含等用户按音量键）禁止返回键关浮层：
            // 日志是唯一的进度来源，一按返回就丢了，用户会以为任务也没了。
            // 没有任务时（state == null）照常允许返回，别拦着一个空浮层。
            dismissOnBackPress = state?.isRunning != true,
            // 点浮层外部同样不关：刷入时误触外面一下就丢掉进度，比误触关闭按钮更容易发生。
            dismissOnClickOutside = state?.isRunning != true,
        ),
    ) {
        DialogSystemBarAppearance(darkTheme = isInDarkTheme())
        DisableDialogDimBehind()
        OneShotCardDialogFrame(
            controller = oneShot,
            targetCornerRadius = 24.dp,
            // 插值底板只负责动画中的底色连续性；稳态由内容自己画 squircle 表面，
            // 这样 miuix 页面里的轮廓与普通 Miuix 弹窗保持一致（不是普通 RRect）。
            targetColor = androidx.compose.ui.graphics.Color.Transparent,
            // 继承 main 的稳定系统栏 insets 方案：外层先让开系统栏、再留呼吸位，不随状态栏显隐抖动。
            containerModifier = Modifier
                .windowInsetsPadding(WindowInsets.stableSafeDrawing)
                // miuix 页面水平边距 12.dp（AGENTS.md 第 2 节）。
                .padding(horizontal = 12.dp, vertical = 16.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .squircleBackground(color = surfaceColor, cornerRadius = 24.dp)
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
                // 刷入进行中把关闭按钮也禁掉，与「返回键 / 点外部都不关」保持一致。
                IconButton(onClick = requestClose, enabled = state?.isRunning != true) {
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
                        onClick = requestClose,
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
                            // 成功态用 Miuix 预设主色、失败态用 error 红，和卡片里的阶段文字一致；
                            // 其余阶段沿用正文色。
                            color = when (state.phase) {
                                AiModuleFlashPhase.SUCCESS -> aiModuleFlashSuccessLabelColor(colorScheme.surface)
                                AiModuleFlashPhase.FAILED -> colorScheme.error
                                else -> colorScheme.onBackground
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
                        // 错误原文可能很长，限 3 行省略，避免把日志和按钮挤出屏幕（M15）。
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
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
                val scope = rememberCoroutineScope()
                // 只在用户本来就贴着底部时才自动跟随新日志：
                // 之前每次内容变化都无条件 scrollTo(maxValue)，用户上滑去读 Error 会被不停拽回底部（D2）。
                var followTail by remember { mutableStateOf(true) }
                LaunchedEffect(scrollState.isScrollInProgress) {
                    // 手指离开屏幕时记下这一刻是否还在底部，作为后续日志要不要跟随的依据。
                    if (!scrollState.isScrollInProgress) {
                        followTail = scrollState.maxValue - scrollState.value < 48
                    }
                }
                LaunchedEffect(logText, scrollState.maxValue) {
                    if (followTail) scrollState.scrollTo(scrollState.maxValue)
                }
                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            // 横屏下 weight 分到的剩余高度可能极小，给个下限保证至少看得到几行日志（M14）。
                            // 不能配 fillMaxSize：那样高度被 weight 的固定约束锁死，下限会被夹回 0。
                            .heightIn(min = 96.dp)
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
                    if (!followTail) {
                        // 不跟随时给一个回到底部的入口，否则用户想追上最新进度只能一路手滑。
                        Button(
                            onClick = {
                                followTail = true
                                scope.launch { scrollState.animateScrollTo(scrollState.maxValue) }
                            },
                            colors = ButtonDefaults.buttonColors(),
                            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.ai_module_flash_scroll_latest),
                                style = MiuixTheme.textStyles.footnote1,
                            )
                        }
                    }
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
                        // 清理过之后换成不可点的「已清理」+ 对勾，和卡片上的处理保持一致（M10）。
                        Button(
                            onClick = { onUninstall(state.moduleId) },
                            enabled = !cleaned,
                            colors = ButtonDefaults.buttonColors(),
                            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            if (cleaned) {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Ok),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = colorScheme.onSurfaceVariantSummary,
                                )
                            } else {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = colorScheme.error,
                                )
                            }
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = stringResource(
                                    if (cleaned) {
                                        R.string.ai_module_flash_cleanup_done
                                    } else {
                                        R.string.ai_module_flash_uninstall_residue
                                    },
                                ),
                                style = MiuixTheme.textStyles.button,
                                color = if (cleaned) colorScheme.onSurfaceVariantSummary else colorScheme.error,
                            )
                        }
                    }
                    // 终态都给「发送给AI」：成功、失败、被中断（进程被杀/用户取消）都能让 AI 接着分析日志。
                    // CANCELLED 之前一个按钮都没有，用户完全无从下手（D1/D3/M17）。
                    if (
                        state.phase == AiModuleFlashPhase.SUCCESS ||
                        state.phase == AiModuleFlashPhase.FAILED ||
                        state.phase == AiModuleFlashPhase.CANCELLED
                    ) {
                        Button(
                            onClick = onAsk,
                            colors = ButtonDefaults.buttonColors(),
                            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Search),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = colorScheme.onSecondaryVariant,
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = stringResource(R.string.ai_module_flash_ask_assistant),
                                style = MiuixTheme.textStyles.button,
                            )
                        }
                    }

                    if (state.phase == AiModuleFlashPhase.SUCCESS && state.needsReboot) {
                        // 唯一的底部主操作：纯图标圆形按钮（56dp 圆 = squircle 圆角 28dp），只表示重启。
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                // squircleSurface = 填充 + 裁剪，水波纹贴合圆形按钮而不是铺成方块。
                                .squircleSurface(color = colorScheme.primary, cornerRadius = 28.dp)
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
