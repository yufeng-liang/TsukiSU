package com.sukisu.ultra.ui.screen.upload

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import top.yukonga.miuix.kmp.squircle.squircleClip
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults as MaterialButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogMotion
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogSurface
import com.sukisu.ultra.ui.component.rendered
import com.sukisu.ultra.ui.theme.miuixSuccessColor
import top.yukonga.miuix.kmp.basic.ButtonDefaults as ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator as MiuixCircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator as MiuixLinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

/**
 * 上传中 / 上传结果弹窗。
 *
 * 以前进度和结果挂在表单最底部，表单本身有好几张卡，用户点完「上传」停在屏幕中间时
 * 根本看不到下面已经开始传了，也不知道什么时候出了结果。现在只要在提交中或出了结果，
 * 就用弹窗把状态直接推到眼前；提交中不允许点外面 / 按返回关掉（要停只能点「取消本次上传」），
 * 出了结果允许关闭，关闭后状态仍留在表单里不丢。
 */
@Composable
internal fun ModuleUploadOutcomeDialog(
    show: Boolean = true,
    state: ModuleUploadFormState,
    onOpenStore: () -> Unit,
    onCancelSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    when (LocalUiMode.current) {
        UiMode.Miuix -> UploadOutcomeDialogMiuix(show, state, onOpenStore, onCancelSubmit, onDismiss)
        UiMode.Material -> UploadOutcomeDialogMaterial(show, state, onOpenStore, onCancelSubmit, onDismiss)
    }
}

// ---------------------------------------------------------------------------
// Miuix
// ---------------------------------------------------------------------------

@Composable
private fun UploadOutcomeDialogMiuix(
    show: Boolean,
    state: ModuleUploadFormState,
    onOpenStore: () -> Unit,
    onCancelSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val inFlight = state.preparingSubmit || state.submitting
    val outcome = state.outcome
    val haptic = LocalHapticFeedback.current
    val maxHeight = LocalWindowInfo.current.containerDpSize.height * 0.62f
    MiuixAnimatedOverlayDialog(
        show = show,
        surface = miuixGlassDialogSurface(),
        motion = miuixGlassDialogMotion(),
        // 提交在飞时不提供关闭：只能点弹窗里的「取消本次上传」。
        // 成功结果也不响应点外部 / 返回：PR 链接和收录进度都在这里，误触关掉要重新找回；
        // 失败结果可以点外部关，反正底部按钮还能再传一次。
        onDismissRequest = onDismiss,
        dismissOnOutsideTap = !(inFlight || outcome is UploadOutcome.Success),
        content = { dismiss, dismissAfter ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // 只有中间内容滚动；取消 / 关闭按钮固定在底部，模块多时也不用滑到底才能点。
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    when {
                        inFlight -> UploadingBodyMiuix(state)
                        outcome is UploadOutcome.Success -> SuccessBodyMiuix(
                            outcome = outcome,
                            onOpenStore = { dismissAfter { onOpenStore() } },
                        )

                        outcome is UploadOutcome.Failure -> FailureBodyMiuix(outcome)
                    }
                }
                when {
                    inFlight -> MiuixTextButton(
                        modifier = Modifier.fillMaxWidth(),
                        text = stringResource(R.string.module_upload_submit_cancel),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            onCancelSubmit()
                        },
                        colors = ButtonDefaults.textButtonColors(
                            color = Color.Transparent,
                            textColor = colorScheme.error,
                        ),
                    )

                    outcome != null -> MiuixButton(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            dismiss()
                        },
                        cornerRadius = 12.dp,
                        colors = ButtonDefaults.buttonColorsPrimary(),
                    ) {
                        MiuixText(text = stringResource(R.string.close))
                    }
                }
            }
        },
    )
}

@Composable
private fun MiuixDialogHeader(
    accent: Color,
    icon: (@Composable () -> Unit)?,
    title: String,
    subtitle: String? = null,
    titleColor: Color = colorScheme.onSurface,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            icon?.invoke()
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MiuixText(
                text = title,
                style = MiuixTheme.textStyles.title4,
                fontWeight = FontWeight.Medium,
                color = titleColor,
            )
            if (!subtitle.isNullOrBlank()) {
                MiuixText(
                    text = subtitle,
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun UploadingBodyMiuix(state: ModuleUploadFormState) {
    // 远程仓库导入提交后：没有本机字节可传，等的是 GitHub Actions 归档 + 开 PR，
    // 所以不走百分比 / 字节进度，只给不确定进度条与「后台归档中」文案。
    if (state.remoteArchiving) {
        MiuixDialogHeader(
            accent = colorScheme.primary,
            icon = {
                MiuixCircularProgressIndicator(
                    progress = null,
                    size = 22.dp,
                    strokeWidth = 2.5.dp,
                )
            },
            title = stringResource(R.string.module_upload_repo_import_archiving_title),
            subtitle = stringResource(R.string.module_upload_repo_import_archiving),
        )
        MiuixLinearProgressIndicator(
            modifier = Modifier.fillMaxWidth(),
            progress = null,
        )
        UploadingItemsMiuix(state)
        return
    }
    val total = if (state.totalBytes > 0L) state.totalBytes else state.items.sumOf { it.sizeBytes }
    val title = stringResource(
        if (state.preparingSubmit) R.string.module_upload_preparing_submit else R.string.module_upload_submitting,
    )
    val subtitle = stringResource(
        R.string.module_upload_submitting_bytes,
        state.items.size,
        ModuleUploadRules.formatBytes(total),
    )
    MiuixDialogHeader(
        accent = colorScheme.primary,
        icon = {
            MiuixCircularProgressIndicator(
                progress = null,
                size = 22.dp,
                strokeWidth = 2.5.dp,
            )
        },
        title = title,
        subtitle = subtitle,
    )

    if (state.submitting) {
        if (state.totalBytes > 0L) {
            val ratio = (state.bytesSent.toFloat() / state.totalBytes).coerceIn(0f, 1f)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    MiuixText(
                        text = "${(ratio * 100).toInt()}%",
                        style = MiuixTheme.textStyles.title4,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.primary,
                    )
                    Spacer(Modifier.weight(1f))
                    MiuixText(
                        text = "${ModuleUploadRules.formatBytes(state.bytesSent)} / " +
                            ModuleUploadRules.formatBytes(state.totalBytes),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
                MiuixLinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    progress = ratio,
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MiuixLinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    progress = null,
                )
                MiuixText(
                    text = stringResource(
                        R.string.module_upload_uploaded_unknown,
                        ModuleUploadRules.formatBytes(state.bytesSent),
                    ),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }

    UploadingItemsMiuix(state)
}

/** 弹窗里列出这一批要传的模块：名字 + 版本，让用户知道「传的是哪些」。 */
@Composable
private fun UploadingItemsMiuix(state: ModuleUploadFormState) {
    if (state.items.isEmpty()) return
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 14.dp,
        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        colors = CardDefaults.defaultColors(color = colorScheme.surfaceContainer),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.items.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MiuixText(
                        modifier = Modifier.weight(1f),
                        text = item.name.ifBlank { item.id },
                        style = MiuixTheme.textStyles.body2,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                    )
                    MiuixText(
                        text = "v${item.versionCode}",
                        style = MiuixTheme.textStyles.footnote2,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

@Composable
private fun SuccessBodyMiuix(
    outcome: UploadOutcome.Success,
    onOpenStore: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val haptic = LocalHapticFeedback.current
    val success = miuixSuccessColor()
    // 成功标题按换行拆成两行：第一行「已上传 N 个模块」当主标题，第二行
    // 「自动检查通过后收录」放副标题。原来挤成一行时会在窄屏从字中间折行（「收/录」分家）。
    val titleLines = outcome.message.rendered().split("\n", limit = 2)
    MiuixDialogHeader(
        accent = success,
        icon = {
            MiuixIcon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Ok),
                contentDescription = null,
                tint = success,
                modifier = Modifier.size(22.dp),
            )
        },
        title = titleLines[0],
        subtitle = titleLines.getOrNull(1),
    )

    outcome.prUrl?.let { url ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .squircleClip(12.dp)
                .background(colorScheme.surfaceContainer)
                .clickable(onClickLabel = stringResource(R.string.module_upload_open_pr)) {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    runCatching { uriHandler.openUri(url) }
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MiuixIcon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Link),
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            MiuixText(
                modifier = Modifier.weight(1f),
                text = stringResource(R.string.module_upload_result_pr, url),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.primary,
                textDecoration = TextDecoration.Underline,
            )
        }
    }

    outcome.progress.forEach { item ->
        Card(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 14.dp,
            insideMargin = PaddingValues(12.dp),
            colors = CardDefaults.defaultColors(color = colorScheme.surfaceContainer),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(colorScheme.primary),
                    )
                    MiuixText(
                        text = stringResource(
                            R.string.module_upload_progress_version,
                            item.id,
                            item.versionCode,
                        ),
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurface,
                    )
                }
                UploadProgressStepsMiuix(item = item)
                UploadProgressActionsMiuix(
                    item = item,
                    onOpenStore = onOpenStore,
                )
            }
        }
    }

    BatchResultItemsMiuix(outcome.items)
}

@Composable
private fun FailureBodyMiuix(outcome: UploadOutcome.Failure) {
    MiuixDialogHeader(
        accent = colorScheme.error,
        icon = {
            MiuixIcon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                contentDescription = null,
                tint = colorScheme.error,
                modifier = Modifier.size(22.dp),
            )
        },
        title = outcome.message.rendered(),
    )
    BatchResultItemsMiuix(outcome.items)
}

// ---------------------------------------------------------------------------
// Material
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UploadOutcomeDialogMaterial(
    show: Boolean,
    state: ModuleUploadFormState,
    onOpenStore: () -> Unit,
    onCancelSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val inFlight = state.preparingSubmit || state.submitting
    val outcome = state.outcome
    val haptic = LocalHapticFeedback.current
    val maxHeight = LocalWindowInfo.current.containerDpSize.height * 0.66f
    if (show) BasicAlertDialog(
        onDismissRequest = { if (!inFlight) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !inFlight,
            dismissOnClickOutside = !inFlight,
        ),
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .padding(vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // 只有中间内容滚动；取消 / 关闭按钮固定在底部，模块多时也不用滑到底才能点。
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    when {
                        inFlight -> UploadingBodyMaterial(state)
                        outcome is UploadOutcome.Success -> SuccessBodyMaterial(
                            outcome = outcome,
                            onOpenStore = onOpenStore,
                        )

                        outcome is UploadOutcome.Failure -> FailureBodyMaterial(outcome)
                    }
                }
                when {
                    inFlight -> TextButton(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            onCancelSubmit()
                        },
                        colors = MaterialButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                    ) {
                        Text(stringResource(R.string.module_upload_submit_cancel))
                    }

                    outcome != null -> Button(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .height(46.dp),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            onDismiss()
                        },
                    ) {
                        Text(stringResource(R.string.close))
                    }
                }
            }
        }
    }
}

@Composable
private fun MaterialDialogHeader(
    accent: Color,
    title: String,
    subtitle: String? = null,
    icon: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            icon?.invoke()
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun UploadingBodyMaterial(state: ModuleUploadFormState) {
    // 远程仓库导入提交后：等 GitHub Actions 归档 + 开 PR，没有本机上传字节进度，
    // 用不确定进度条 + 归档文案，与 Miuix 分支保持同一套状态语义。
    if (state.remoteArchiving) {
        MaterialDialogHeader(
            accent = MaterialTheme.colorScheme.primary,
            title = stringResource(R.string.module_upload_repo_import_archiving_title),
            subtitle = stringResource(R.string.module_upload_repo_import_archiving),
            icon = {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.5.dp,
                )
            },
        )
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        UploadingItemsMaterial(state)
        return
    }
    val total = if (state.totalBytes > 0L) state.totalBytes else state.items.sumOf { it.sizeBytes }
    val title = stringResource(
        if (state.preparingSubmit) R.string.module_upload_preparing_submit else R.string.module_upload_submitting,
    )
    val subtitle = stringResource(
        R.string.module_upload_submitting_bytes,
        state.items.size,
        ModuleUploadRules.formatBytes(total),
    )
    MaterialDialogHeader(
        accent = MaterialTheme.colorScheme.primary,
        title = title,
        subtitle = subtitle,
        icon = {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.5.dp,
            )
        },
    )

    if (state.submitting) {
        if (state.totalBytes > 0L) {
            val ratio = (state.bytesSent.toFloat() / state.totalBytes).coerceIn(0f, 1f)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        text = "${(ratio * 100).toInt()}%",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "${ModuleUploadRules.formatBytes(state.bytesSent)} / " +
                            ModuleUploadRules.formatBytes(state.totalBytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    progress = { ratio },
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = stringResource(
                        R.string.module_upload_uploaded_unknown,
                        ModuleUploadRules.formatBytes(state.bytesSent),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    UploadingItemsMaterial(state)
}

/** 弹窗里列出这一批要传的模块：名字 + 版本，让用户知道「传的是哪些」。 */
@Composable
private fun UploadingItemsMaterial(state: ModuleUploadFormState) {
    if (state.items.isEmpty()) return
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.items.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        modifier = Modifier.weight(1f),
                        text = item.name.ifBlank { item.id },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Text(
                        text = "v${item.versionCode}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SuccessBodyMaterial(
    outcome: UploadOutcome.Success,
    onOpenStore: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val haptic = LocalHapticFeedback.current
    val titleLines = outcome.message.rendered().split("\n", limit = 2)
    MaterialDialogHeader(
        accent = MaterialTheme.colorScheme.primary,
        title = titleLines[0],
        subtitle = titleLines.getOrNull(1),
        icon = {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
        },
    )

    outcome.prUrl?.let { url ->
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = stringResource(R.string.module_upload_open_pr)) {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        runCatching { uriHandler.openUri(url) }
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Link,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    modifier = Modifier.weight(1f),
                    text = stringResource(R.string.module_upload_result_pr, url),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    textDecoration = TextDecoration.Underline,
                )
            }
        }
    }

    outcome.progress.forEach { item ->
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                    Text(
                        text = stringResource(
                            R.string.module_upload_progress_version,
                            item.id,
                            item.versionCode,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                UploadProgressStepsMaterial(item = item)
                UploadProgressActionsMaterial(
                    item = item,
                    onOpenStore = onOpenStore,
                )
            }
        }
    }

    BatchResultItemsMaterial(outcome.items)
}

@Composable
private fun FailureBodyMaterial(outcome: UploadOutcome.Failure) {
    MaterialDialogHeader(
        accent = MaterialTheme.colorScheme.error,
        title = outcome.message.rendered(),
        icon = {
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(22.dp),
            )
        },
    )
    BatchResultItemsMaterial(outcome.items)
}