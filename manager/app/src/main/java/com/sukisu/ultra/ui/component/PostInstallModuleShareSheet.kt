package com.sukisu.ultra.ui.component

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.material.CompactSheetDragHandle
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.screen.module.ModulePostInstallShareUiState
import com.sukisu.ultra.ui.screen.module.PostInstallShareCandidate
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.CardDefaults as MiuixCardDefaults
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.CheckCircle
import top.yukonga.miuix.kmp.icon.symbol.Share as MiuixShareIcon
import top.yukonga.miuix.kmp.nav.gesture.WindowNavigationEventBridge
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * 安装后分享的底部浮层宿主：根据当前主题分派到 Material / Miuix 各自的官方底部浮层组件。
 *
 * 两套主题共用同一份内容和选择状态，只是外壳与配色遵循各自的设计语言。
 */
@Composable
fun PostInstallModuleShareSheet(
    uiMode: com.sukisu.ultra.ui.UiMode,
    state: ModulePostInstallShareUiState,
    onToggle: (String) -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    when (uiMode) {
        com.sukisu.ultra.ui.UiMode.Material -> {
            if (state.visible) {
                MaterialPostInstallShareSheet(state, onToggle, onShare, onDismiss)
            }
        }

        com.sukisu.ultra.ui.UiMode.Miuix -> {
            // Miuix 的 OverlayBottomSheet 要求常驻组合里靠 show 驱动进出场动画，不能 if 包住。
            MiuixPostInstallShareSheet(state, onToggle, onShare, onDismiss)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MaterialPostInstallShareSheet(
    state: ModulePostInstallShareUiState,
    onToggle: (String) -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    // 点底部按钮时先播完 Material 自带的收起动画再改状态，避免卡片瞬间消失；
    // 下滑 / 点遮罩 / 返回键由 ModalBottomSheet 自己播完动画后才回调 onDismissRequest。
    val animateClose: (() -> Unit) -> Unit = { action ->
        if (!closing) {
            closing = true
            scope.launch {
                try {
                    sheetState.hide()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 动画本身失败也照常执行后续动作，不能把用户点的按钮吞掉。
                }
                action()
            }
        }
    }
    ModalBottomSheet(
        onDismissRequest = { if (!closing) onDismiss() },
        sheetState = sheetState,
        // 与 App 内其他 Material 底部浮层一致：浮层用 surfaceContainer，卡片用 surfaceBright 拉开层次。
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        dragHandle = { CompactSheetDragHandle() },
    ) {
        WindowNavigationEventBridge()
        MaterialShareContent(
            state = state,
            onToggle = onToggle,
            onShare = { animateClose(onShare) },
            onDismiss = { animateClose(onDismiss) },
        )
    }
}

@Composable
private fun MiuixPostInstallShareSheet(
    state: ModulePostInstallShareUiState,
    onToggle: (String) -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    // 不覆盖 outsideMargin / insideMargin：沿用 Miuix 官方默认（贴底全宽、内容左右 24dp），
    // 与 Material 侧及 Miuix 官方 demo 保持一致。
    OverlayBottomSheet(
        show = state.visible,
        onDismissRequest = onDismiss,
    ) {
        MiuixShareContent(state, onToggle, onShare, onDismiss)
    }
}

@Composable
private fun MaterialShareContent(
    state: ModulePostInstallShareUiState,
    onToggle: (String) -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    val candidates = state.candidates
    val haptic = LocalHapticFeedback.current
    val subtitle = if (candidates.size > 1) {
        stringResource(R.string.post_install_share_subtitle_multi, candidates.size)
    } else {
        stringResource(R.string.post_install_share_subtitle_single)
    }
    val actionLabel = if (candidates.size > 1 && state.selectedIds.isNotEmpty()) {
        stringResource(R.string.post_install_share_action_multi, state.selectedIds.size)
    } else {
        stringResource(R.string.post_install_share_action)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(top = 4.dp, bottom = 24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.post_install_share_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // 模块很多时只让候选列表在内部滚动，标题和底部操作按钮保持可见，
                // 不会出现按钮被长列表顶到屏幕外、必须滑到底才能点的情况。
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            candidates.forEach { candidate ->
                MaterialShareRow(
                    candidate = candidate,
                    selected = candidate.id in state.selectedIds,
                    onToggle = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onToggle(candidate.id)
                    },
                )
            }
        }
        ShareFootnoteMaterial(
            showSelectedCount = candidates.size > 1,
            selectedCount = state.selectedIds.size,
            note = stringResource(R.string.post_install_share_note),
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onDismiss()
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text(stringResource(R.string.post_install_share_later))
            }
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onShare()
                },
                enabled = state.selectedIds.isNotEmpty(),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(actionLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun MaterialShareRow(
    candidate: PostInstallShareCandidate,
    selected: Boolean,
    onToggle: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        },
        label = "shareRowBorder",
    )
    Surface(
        onClick = onToggle,
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                this.selected = selected
                role = Role.Checkbox
            },
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceBright,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = borderColor,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModuleInitialBadge(
                name = candidate.name.ifBlank { candidate.id },
                background = MaterialTheme.colorScheme.surfaceContainerHighest,
                foreground = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = candidate.name.ifBlank { candidate.id },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = candidateMeta(candidate),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            Crossfade(targetState = selected, label = "materialShareCheck") { checked ->
                if (checked) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .border(
                                width = 1.5.dp,
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                                shape = CircleShape,
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun MiuixShareContent(
    state: ModulePostInstallShareUiState,
    onToggle: (String) -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    val candidates = state.candidates
    val colorScheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val subtitle = if (candidates.size > 1) {
        stringResource(R.string.post_install_share_subtitle_multi, candidates.size)
    } else {
        stringResource(R.string.post_install_share_subtitle_single)
    }
    val actionLabel = if (candidates.size > 1 && state.selectedIds.isNotEmpty()) {
        stringResource(R.string.post_install_share_action_multi, state.selectedIds.size)
    } else {
        stringResource(R.string.post_install_share_action)
    }
    Column(
        // 横向 24dp 由 OverlayBottomSheet 的官方默认 insideMargin 提供，内容区不再重复加。
        // 整张内容可滚动：模块多、横屏或字体放大时按钮不会顶出屏幕。
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(top = 4.dp, bottom = 24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                MiuixIcon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.MiuixShareIcon),
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                MiuixText(
                    text = stringResource(R.string.post_install_share_title),
                    style = MiuixTheme.textStyles.title2,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                )
                Spacer(Modifier.height(3.dp))
                MiuixText(
                    text = subtitle,
                    style = MiuixTheme.textStyles.body2,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // 同 Material 侧：候选列表超出一屏时内部滚动，按钮始终留在浮层底部可见。
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            candidates.forEach { candidate ->
                MiuixShareRow(
                    candidate = candidate,
                    selected = candidate.id in state.selectedIds,
                    onToggle = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onToggle(candidate.id)
                    },
                )
            }
        }
        ShareFootnoteMiuix(
            showSelectedCount = candidates.size > 1,
            selectedCount = state.selectedIds.size,
            note = stringResource(R.string.post_install_share_note),
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MiuixTextButton(
                text = stringResource(R.string.post_install_share_later),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onDismiss()
                },
                modifier = Modifier.weight(1f),
                minHeight = 48.dp,
                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                colors = MiuixButtonDefaults.textButtonColors(textColor = colorScheme.primary),
            )
            MiuixButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onShare()
                },
                enabled = state.selectedIds.isNotEmpty(),
                modifier = Modifier.weight(1f),
                minHeight = 48.dp,
                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                colors = MiuixButtonDefaults.buttonColorsPrimary(),
            ) {
                MiuixText(
                    text = actionLabel,
                    style = MiuixTheme.textStyles.button,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MiuixShareRow(
    candidate: PostInstallShareCandidate,
    selected: Boolean,
    onToggle: () -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                this.selected = selected
                role = Role.Checkbox
            },
        cornerRadius = 18.dp,
        insideMargin = PaddingValues(0.dp),
        // 浮层自身有独立底色：不用随自定义背景变半透明的 backgroundAwareCardColors，
        // 否则卡片会透出浮层下面的壁纸，显得发灰发脏；这里显式使用不透明卡片色。
        colors = MiuixCardDefaults.defaultColors(),
        pressFeedbackType = PressFeedbackType.Sink,
        showIndication = false,
        onClick = onToggle,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModuleInitialBadge(
                name = candidate.name.ifBlank { candidate.id },
                background = colorScheme.secondaryContainer,
                foreground = colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                MiuixText(
                    text = candidate.name.ifBlank { candidate.id },
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                MiuixText(
                    text = candidateMeta(candidate),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(10.dp))
            Crossfade(targetState = selected, label = "miuixShareCheck") { checked ->
                if (checked) {
                    MiuixIcon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.CheckCircle),
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .border(
                                width = 1.5.dp,
                                color = colorScheme.onSurfaceVariantSummary.copy(alpha = 0.45f),
                                shape = CircleShape,
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun ModuleInitialBadge(
    name: String,
    background: Color,
    foreground: Color,
) {
    val trimmed = name.trim()
    val initial = if (trimmed.isEmpty()) {
        "M"
    } else {
        String(Character.toChars(trimmed.codePointAt(0))).uppercase()
    }
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = initial,
            style = androidx.compose.ui.text.TextStyle(
                color = foreground,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
            ),
        )
    }
}

@Composable
private fun ShareFootnoteMaterial(
    showSelectedCount: Boolean,
    selectedCount: Int,
    note: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
    ) {
        // 说明文字独占整行，避免多模块时右侧已选计数把末尾一两个字挤到第二行形成孤字。
        Text(
            text = note,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (showSelectedCount) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.post_install_share_selected, selectedCount),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.End),
            )
        }
    }
}

@Composable
private fun ShareFootnoteMiuix(
    showSelectedCount: Boolean,
    selectedCount: Int,
    note: String,
) {
    val colorScheme = MiuixTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
    ) {
        // 同 Material 侧：说明文字占满整行，已选计数单独右对齐，避免中文出现“息。”孤字换行。
        MiuixText(
            text = note,
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
        if (showSelectedCount) {
            Spacer(Modifier.height(2.dp))
            MiuixText(
                text = stringResource(R.string.post_install_share_selected, selectedCount),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.primary,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.End),
            )
        }
    }
}

private fun candidateMeta(candidate: PostInstallShareCandidate): String {
    val version = candidate.version.trim()
    val author = candidate.author.trim()
    return listOfNotNull(
        version.takeIf { it.isNotEmpty() }?.let { "v$it" },
        author.takeIf { it.isNotEmpty() },
    ).joinToString(" · ")
}

