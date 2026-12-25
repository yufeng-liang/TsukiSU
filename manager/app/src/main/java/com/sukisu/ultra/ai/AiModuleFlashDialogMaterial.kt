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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.sukisu.ultra.ui.util.stableSafeDrawing

/**
 * Material 3 版「模块刷入全屏浮层」。
 *
 * 从卡片点进来（[AiModuleFlashCardMaterial] 的 onOpen）：阶段英雄区 + 完整可滚动安装日志 + 底部操作区。
 * Dialog 写法与 AiFullscreenPagerDialog 一致：usePlatformDefaultWidth = false + decorFitsSystemWindows = false，
 * 自己用 WindowInsets.stableSafeDrawing 让开状态栏与手势区。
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
    onUninstall: (String) -> Unit,
    onCancel: () -> Unit,
    onAsk: () -> Unit,
    cleaned: Boolean = false,
) {
    if (!show) return
    val oneShotKey = remember(state?.id) { moduleFlashOneShotKey(state?.id) }
    // 与 Miuix 侧保持同一条 Frame 路径（内容自带圆角表面，不涉及 Sulog 的玻璃 Overlay 回退）：
    // 非一镜到底或无锚点时控制器退化为 progress=1，Frame 只画目标底色 + 0.32 自绘遮罩，
    // 不播放共享元素动画；见 Miuix 侧同名注释。
    val oneShot = rememberOneShotCardDialogController(oneShotKey, onDismiss)
    val requestClose = { oneShot.requestClose() }
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerLow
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
            targetCornerRadius = 28.dp,
            targetColor = surfaceColor,
            // 继承 main 的稳定系统栏 insets 方案：外层先让开系统栏、再留呼吸位，不随状态栏显隐抖动。
            containerModifier = Modifier
                .windowInsetsPadding(WindowInsets.stableSafeDrawing)
                .padding(horizontal = 16.dp, vertical = 20.dp),
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(28.dp),
                color = Color.Transparent,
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
                    // 刷入进行中把关闭按钮也禁掉，与「返回键 / 点外部都不关」保持一致，
                    // 否则用户仍能从这里把正在跑的进度关掉。
                    IconButton(onClick = requestClose, enabled = state?.isRunning != true) {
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
                        OutlinedButton(onClick = requestClose) {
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
                                // 成功态用语义绿、失败态用 error 红，和卡片里的阶段文字一致；
                                // 其余阶段沿用正文色。
                                color = when (state.phase) {
                                    // 成功态统一走品牌绿 #36D167，按底层 surface 明暗取同一档（M16）。
                                    AiModuleFlashPhase.SUCCESS -> aiModuleFlashSuccessLabelColor(MaterialTheme.colorScheme.surfaceContainerLow)
                                    AiModuleFlashPhase.FAILED -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.onSurface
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
                            // 错误原文可能很长，限 3 行省略，避免把日志和按钮挤出屏幕（M15）。
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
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
                        if (!followTail) {
                            // 不跟随时给一个回到底部的入口，否则用户想追上最新进度只能一路手滑。
                            FilledTonalButton(
                                onClick = {
                                    followTail = true
                                    scope.launch { scrollState.animateScrollTo(scrollState.maxValue) }
                                },
                                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                            ) {
                                Text(text = stringResource(R.string.ai_module_flash_scroll_latest))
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
                            // 清理过之后换成不可点的「已清理」+ 对勾，和卡片上的处理保持一致（M10）。
                            OutlinedButton(onClick = { onUninstall(state.moduleId) }, enabled = !cleaned) {
                                Icon(
                                    imageVector = if (cleaned) {
                                        Icons.Rounded.CheckCircle
                                    } else {
                                        Icons.Rounded.DeleteOutline
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = if (cleaned) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    },
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(
                                        if (cleaned) {
                                            R.string.ai_module_flash_cleanup_done
                                        } else {
                                            R.string.ai_module_flash_uninstall_residue
                                        },
                                    ),
                                    color = if (cleaned) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    },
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
                            FilledTonalButton(onClick = onAsk) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = stringResource(R.string.ai_module_flash_ask_assistant))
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
