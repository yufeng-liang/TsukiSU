package com.sukisu.ultra.ai
import com.sukisu.ultra.R

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import com.sukisu.ultra.ai.api.AiModuleFlashPhase
import com.sukisu.ultra.ai.api.AiModuleFlashState
import com.sukisu.ultra.ui.util.oneShotDialogSource
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

/**
 * Miuix 版「模块刷入进度卡片」。
 *
 * 与 Material 版（AiModuleFlashCardMaterial.kt）成对维护：这里只用 top.yukonga.miuix 的组件与
 * MiuixTheme.colorScheme / textStyles，圆角一律走 squircle（Card 自身 cornerRadius 与 squircleBorder）。
 * 整卡点击进全屏浮层（[onOpen]），卡内按钮各自独立，不会连带触发打开。
 */
@Composable
internal fun AiModuleFlashCardMiuix(
    state: AiModuleFlashState,
    softReboot: Boolean,
    onOpen: () -> Unit,
    onReboot: () -> Unit,
    /** 带上这条刷入自己的模块 id：全局 flashState 可能已被别的任务覆盖，删错目标代价很大。 */
    onUninstall: (String) -> Unit,
    onAsk: () -> Unit,
    onCancel: () -> Unit,
    cleaned: Boolean = false,
) {
    // 等待用户按键时整卡高亮描边：这是唯一「现在必须人动手」的时刻，要在聊天流里一眼看见。
    // 同 Material 版：收尾之后即使日志尾巴仍能匹配按键提示，也不再高亮。
    val highlight = state.awaitingKey && state.isRunning
    val accent = aiModuleFlashAccentMiuix(state.phase)
    val oneShotKey = moduleFlashOneShotKey(state.id)
    val containerColor = colorScheme.surfaceContainer
    Card(
        onClick = onOpen,
        cornerRadius = 16.dp,
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        // 聊天页背景是 surface：卡片取 surfaceContainer 比它高一档，深浅两套主题下都能拉出边界。
        // 与 Material 侧（AiModuleFlashCardMaterial 用 surfaceContainer）保持同一方向，避免一套凸一套凹。
        colors = CardDefaults.defaultColors(color = containerColor),
        pressFeedbackType = PressFeedbackType.Sink,
        showIndication = true,
        modifier = Modifier
            .fillMaxWidth()
            // 水平边距交给聊天列表的 contentPadding（miuix 14.dp）：工具执行卡与设置卡都不自己加，
            // 这里再叠一层会让刷入卡片比正文窄一圈。
            .padding(horizontal = 0.dp, vertical = 6.dp)
            // 阶段切换会同时换掉进度条、日志盒与按钮行：整块高度一次跳完太硬，交给内容动画过渡。
            // 口径与思考链卡片（AiTurnBlockMiuix 的 tween(220)）一致，避免同一条消息里两种节奏。
            .animateContentSize(animationSpec = tween(220))
            .then(
                if (highlight) {
                    Modifier.squircleBorder(
                        width = 2.dp,
                        color = colorScheme.primary,
                        cornerRadius = 16.dp,
                    )
                } else {
                    Modifier
                },
            )
            .oneShotDialogSource(
                originKey = oneShotKey,
                cornerRadius = 16.dp,
                containerColor = containerColor,
            ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // 阶段图标块：用阶段容器色做底，一眼分辨「下载中 / 刷入中 / 成功 / 失败」。
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .squircleBackground(color = accent.container, cornerRadius = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                aiModuleFlashIconMiuix(
                    phase = state.phase,
                    modifier = Modifier.size(20.dp),
                    tint = accent.content,
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.displayName,
                    style = MiuixTheme.textStyles.headline2,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(aiModuleFlashPhaseLabelResMiuix(state.phase)),
                    style = MiuixTheme.textStyles.footnote2,
                    color = accent.label,
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            // 右侧箭头提示「整卡可点开看完整日志」。
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                contentDescription = stringResource(R.string.ai_module_flash_open),
                modifier = Modifier.size(20.dp),
                tint = colorScheme.onSurfaceVariantSummary,
            )
        }
        when (state.phase) {
            AiModuleFlashPhase.DOWNLOADING -> {
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { state.progress.coerceIn(0, 100) / 100f },
                    modifier = Modifier.fillMaxWidth(),
                    // 与 Material 侧的 6dp 对齐：miuix 默认也是 6dp，但两侧都显式写，
                    // 以后上游改默认值时两套主题才不会一粗一细。
                    height = 6.dp,
                )
            }

            AiModuleFlashPhase.FLASHING -> {
                Spacer(modifier = Modifier.height(10.dp))
                // 刷入阶段没有可用百分比，progress 传 null 走不确定动画。
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    progress = null,
                    height = 6.dp,
                )
            }

            else -> Unit
        }
        if (highlight) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.ai_module_flash_awaiting_key_hint),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.primary,
            )
        }
        if (state.phase == AiModuleFlashPhase.FAILED && state.error.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            // 失败原因以前只在浮层里能看到：卡片上只有红字「失败」，用户不点开就不知道错在哪。
            Text(
                text = state.error,
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.error,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            // 退出码只能说明「装失败了」，下一步该干什么得有人告诉用户，否则只能干看着红字。
            Text(
                text = stringResource(R.string.ai_module_flash_failed_hint),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
        val tail = aiModuleFlashLogTailMiuix(state.text)
        if (tail.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            // 日志尾巴放进浅色盒子，和正文区分开，也更像「控制台输出」。
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .squircleBackground(color = colorScheme.surfaceContainerHigh, cornerRadius = 10.dp)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text(
                    text = tail,
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                    fontFamily = FontFamily.Monospace,
                    // 跑的时候至少占满 4 行：脚本每吐一行都让盒子长高一点，聊天气泡跟着跳一下，
                    // 是之前最刺眼的抖动来源。4 行以内高度不变，超过 4 行由外层
                    // animateContentSize 平滑长到 6 行封顶。跑完就不再撑高，历史卡片不留大片空白。
                    minLines = if (state.isRunning) 4 else 1,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // CANCELLED 也要给按钮：进程被中断（后台被杀/用户取消）同样是终态，
        // 用户需要能把它交给 AI 分析，之前这一态整卡没有任何操作入口（D3/M17）。
        if (
            state.phase == AiModuleFlashPhase.SUCCESS ||
            state.phase == AiModuleFlashPhase.FAILED ||
            state.phase == AiModuleFlashPhase.CANCELLED ||
            state.phase == AiModuleFlashPhase.DOWNLOADING
        ) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.phase == AiModuleFlashPhase.FAILED) {
                    // 失败后最常见的是「残留要清掉」，用次要色按钮 + 错误色文字，避免误触成主操作。
                    // 清完就换成不可点的「已清理」+ 对勾：让用户看得见这件事已经办过，不必再点。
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
                            color = if (cleaned) {
                                colorScheme.onSurfaceVariantSummary
                            } else {
                                colorScheme.error
                            },
                        )
                    }
                }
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
                    // 唯一的主操作：主色实心按钮 + 重启图标，视觉上压过其余次操作。
                    Button(
                        onClick = onReboot,
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(
                            text = stringResource(
                                if (softReboot) {
                                    R.string.ai_module_flash_reboot_soft
                                } else {
                                    R.string.ai_module_flash_reboot
                                },
                            ),
                            style = MiuixTheme.textStyles.button,
                            color = colorScheme.onPrimary,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 阶段配色：容器色 + 图标内容色 + 阶段文字色，卡片与浮层共用。
 *
 * [label] 默认跟 [content] 走；只有成功态需要拆开——图标块是深绿底白勾，
 * 而阶段文字直接排在卡片背景上，必须用亮一档的绿才看得清。
 */
internal data class AiModuleFlashAccentMiuix(
    val container: Color,
    val content: Color,
    val label: Color = content,
)

/** 阶段 → 配色 token。 */
@Composable
internal fun aiModuleFlashAccentMiuix(phase: AiModuleFlashPhase): AiModuleFlashAccentMiuix =
    when (phase) {
        AiModuleFlashPhase.DOWNLOADING -> AiModuleFlashAccentMiuix(
            colorScheme.primaryContainer,
            colorScheme.onPrimaryContainer,
        )

        AiModuleFlashPhase.FLASHING -> AiModuleFlashAccentMiuix(
            colorScheme.tertiaryContainer,
            colorScheme.onTertiaryContainer,
        )

        // 成功态统一用 Miuix 预设主色，与下载/刷入的中性容器色区分。
        AiModuleFlashPhase.SUCCESS -> AiModuleFlashAccentMiuix(
            AiModuleFlashSuccessContainer,
            AiModuleFlashSuccessContent,
            aiModuleFlashSuccessLabelColor(colorScheme.surfaceContainer),
        )

        // 失败态图标与文字都用纯 error 红：onErrorContainer 在深色主题下接近白/浅红，
        // 一眼看不出是错误，用户反馈「叉号不够红、错误文字也不红」。
        AiModuleFlashPhase.FAILED -> AiModuleFlashAccentMiuix(
            colorScheme.error,
            colorScheme.onError,
            colorScheme.onError,
        )

        AiModuleFlashPhase.CANCELLED -> AiModuleFlashAccentMiuix(
            colorScheme.surfaceVariant,
            colorScheme.onSurfaceVariantSummary,
        )
    }

/**
 * 阶段 → 语义图标。
 *
 * miuix 符号图标与 Material 矢量图标是两个不同体系（painter vs imageVector），
 * 所以这里直接画出来，而不是返回一个图标对象——否则 when 分支会退化成 Any。
 * 失败/取消故意用 Material 的叉号：miuix 0.9.5-rc04 的 Symbol.Close2 画的是电源符号。
 */
@Composable
internal fun aiModuleFlashIconMiuix(
    phase: AiModuleFlashPhase,
    modifier: Modifier = Modifier,
    tint: Color,
) {
    when (phase) {
        AiModuleFlashPhase.DOWNLOADING -> Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Download),
            contentDescription = null,
            modifier = modifier,
            tint = tint,
        )

        AiModuleFlashPhase.FLASHING -> Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
            contentDescription = null,
            modifier = modifier,
            tint = tint,
        )

        AiModuleFlashPhase.SUCCESS -> Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Ok),
            contentDescription = null,
            modifier = modifier,
            tint = tint,
        )

        // 失败与取消是两个不同结论：失败要警示（ErrorOutline 感叹号），取消只是「没做成」（叉号）。
        // 之前两态合并成同一个叉号，用户分不清是刷挂了还是自己取消的（M11）。
        AiModuleFlashPhase.FAILED -> Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            modifier = modifier,
            tint = tint,
        )

        AiModuleFlashPhase.CANCELLED -> Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = null,
            modifier = modifier,
            tint = tint,
        )
    }
}

/** 阶段 → 文案资源。文案已存在于 ai/src/main/res/values/strings.xml，勿新增。 */
internal fun aiModuleFlashPhaseLabelResMiuix(phase: AiModuleFlashPhase): Int = when (phase) {
    AiModuleFlashPhase.DOWNLOADING -> R.string.ai_module_flash_phase_downloading
    AiModuleFlashPhase.FLASHING -> R.string.ai_module_flash_phase_flashing
    AiModuleFlashPhase.SUCCESS -> R.string.ai_module_flash_phase_success
    AiModuleFlashPhase.FAILED -> R.string.ai_module_flash_phase_failed
    AiModuleFlashPhase.CANCELLED -> R.string.ai_module_flash_phase_cancelled
}

/** 取日志末尾 [maxLines] 行非空内容，卡片上只放最新进展，完整日志去浮层看。 */
internal fun aiModuleFlashLogTailMiuix(text: String, maxLines: Int = 6): String =
    text.trim()
        .lines()
        .filter { it.isNotBlank() }
        .takeLast(maxLines)
        .joinToString(separator = "\n")
