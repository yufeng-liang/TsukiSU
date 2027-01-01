package com.sukisu.ultra.ai

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button as MaterialButton
import androidx.compose.material3.ButtonDefaults as MaterialButtonDefaults
import androidx.compose.material3.CircularProgressIndicator as MaterialCircularProgressIndicator
import androidx.compose.material3.IconButton as MaterialIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.Surface as MaterialSurface
import androidx.compose.material3.Text as MaterialText
import androidx.compose.material3.TextButton as MaterialTextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import com.sukisu.ultra.R
import kotlin.math.roundToInt
import com.sukisu.ultra.ui.component.material.ExpressiveSlider
import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.CardDefaults as MiuixCardDefaults
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.Slider as MiuixSlider
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 加号面板「上下文」页与压缩/编辑弹窗共用的只读快照。
 * 所有字段都直接来自 AiChatUiState，不在 UI 层做任何推导性缓存。
 */
@Immutable
data class AiContextSheetState(
    val usage: AiContextUsage? = null,
    val contextWindow: Int = 0,
    val totalTurns: Int = 0,
    val summary: String = "",
    val summaryTurns: Int = 0,
    val autoCompressEnabled: Boolean = true,
    val autoCompressThreshold: Float = AiContextCompressionSettings.DEFAULT_THRESHOLD,
    val isCompressing: Boolean = false,
    val isSending: Boolean = false,
    val historyEnabled: Boolean = true,
) {
    val percent: Int?
        get() = if (usage != null && contextWindow > 0) aiContextPercent(usage.totalTokens, contextWindow) else null

    val fraction: Float
        get() = if (usage != null && contextWindow > 0) {
            (usage.totalTokens.toFloat() / contextWindow).coerceIn(0f, 1f)
        } else {
            0f
        }

    val remainingTokens: Int
        get() = if (usage != null && contextWindow > 0) (contextWindow - usage.totalTokens).coerceAtLeast(0) else 0

    /** 还没被摘要覆盖、可以参与压缩的轮次。 */
    val availableTurns: Int
        get() = (totalTurns - summaryTurns).coerceAtLeast(0)
}

/** 圆环/文字颜色档位：0 = 无数据，1 = 正常，2 = 偏高，3 = 接近上限。 */
internal fun aiContextLevel(percent: Int?): Int = when {
    percent == null -> 0
    percent >= 90 -> 3
    percent >= 70 -> 2
    else -> 1
}

/** 常驻圆环与详情页共用：轨道 + 从 12 点方向开始的进度弧。 */
@Composable
internal fun AiContextRing(
    fraction: Float,
    color: Color,
    trackColor: Color,
    strokeWidth: Dp,
    modifier: Modifier = Modifier,
) {
    val animated by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 420),
        label = "aiContextRing",
    )
    Canvas(modifier = modifier) {
        val stroke = strokeWidth.toPx()
        val inset = stroke / 2f
        val arcSize = Size(
            width = (size.width - stroke).coerceAtLeast(0f),
            height = (size.height - stroke).coerceAtLeast(0f),
        )
        val topLeft = Offset(inset, inset)
        drawArc(
            color = trackColor,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        if (animated > 0.001f) {
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * animated,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
internal fun aiContextLevelColorMaterial(level: Int): Color {
    val scheme = MaterialTheme.colorScheme
    return when (level) {
        3 -> scheme.error
        // 动态取色下 tertiary 可能是任意色相，表达不了「偏高」；统一取语义色表的琥珀色。
        2 -> AiUsageColors.Warning
        1 -> scheme.primary
        else -> scheme.outlineVariant
    }
}

internal fun aiContextLevelColorMiuix(
    level: Int,
    primary: Color,
    error: Color,
    track: Color,
): Color = when (level) {
    3 -> error
    // Miuix 的 secondary 是浅灰底色而不是强调色，这里取语义色表的琥珀色。
    2 -> AiUsageColors.Warning
    1 -> primary
    else -> track
}

private fun summaryPreview(summary: String): String {
    val compact = summary.replace(Regex("\\s+"), " ").trim()
    return if (compact.length > 180) compact.take(180) + "…" else compact
}

private fun thresholdPercentLabel(threshold: Float): Int =
    (AiContextCompressionSettings.normalizeThreshold(threshold) * 100f).roundToInt()

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AiContextPageMaterial(
    state: AiContextSheetState,
    onRequestCompress: () -> Unit,
    onCancelCompress: () -> Unit,
    onSetAutoCompress: (Boolean, Float) -> Unit,
    onEditSummary: () -> Unit,
    onClearSummary: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val level = aiContextLevel(state.percent)
    val ringColor = aiContextLevelColorMaterial(level)
    Column(
        // 外层加号面板本身可滚动，这里不再套一层滚动，避免嵌套滚动抢手势。
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 用量总览
        MaterialSurface(
            shape = RoundedCornerShape(18.dp),
            color = scheme.surfaceBright,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(
                    modifier = Modifier.size(64.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AiContextRing(
                        fraction = state.fraction,
                        color = if (state.percent == null) scheme.outlineVariant else ringColor,
                        trackColor = scheme.surfaceContainerHighest,
                        strokeWidth = 5.dp,
                        modifier = Modifier.fillMaxSize(),
                    )
                    MaterialText(
                        text = state.percent?.let { stringResource(R.string.ai_context_percent, it) }
                            ?: "—",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        // 文字始终用正文色保证小字号对比度，状态色交给圆环表达。
                        color = if (state.percent == null) scheme.onSurfaceVariant else scheme.onSurface,
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    MaterialText(
                        text = stringResource(R.string.ai_context_usage_heading),
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurface,
                    )
                    when {
                        state.usage == null -> {
                            MaterialText(
                                text = stringResource(R.string.ai_context_usage_no_data),
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        state.contextWindow <= 0 -> {
                            MaterialText(
                                text = stringResource(
                                    R.string.ai_context_dialog_usage_unknown_window,
                                    formatCompactTokens(state.usage.totalTokens),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        else -> {
                            val percent = state.percent ?: 0
                            MaterialText(
                                text = stringResource(
                                    R.string.ai_context_dialog_usage_percent,
                                    percent,
                                    formatCompactTokens(state.usage.totalTokens),
                                    formatCompactTokens(state.contextWindow),
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurface,
                            )
                            MaterialText(
                                text = stringResource(
                                    R.string.ai_context_usage_remaining,
                                    formatCompactTokens(state.remainingTokens),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (state.usage != null) {
                        MaterialText(
                            text = stringResource(
                                R.string.ai_context_usage_last_reply,
                                formatCompactTokens(state.usage.promptTokens),
                                formatCompactTokens(state.usage.outputTokens),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // 上次请求输入构成
        MaterialSurface(
            shape = RoundedCornerShape(18.dp),
            color = scheme.surfaceBright,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MaterialText(
                    text = stringResource(R.string.ai_context_parts_heading),
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSurface,
                )
                val usage = state.usage
                val parts = usage?.parts?.takeIf { it.total > 0 }?.scaledTo(usage.promptTokens)
                if (parts == null) {
                    MaterialText(
                        text = stringResource(R.string.ai_context_parts_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                } else {
                    val partColors = AiUsageColors.Parts
                    AiContextPartsBar(
                        parts = parts,
                        contextWindow = state.contextWindow,
                        colors = partColors,
                        trackColor = scheme.surfaceContainerHighest,
                    )
                    val legend = listOf(
                        Triple(parts.system, partColors[0], R.string.ai_usage_context_system),
                        Triple(parts.tools, partColors[1], R.string.ai_usage_context_tools),
                        Triple(parts.history, partColors[2], R.string.ai_usage_context_history),
                        Triple(parts.toolResults, partColors[3], R.string.ai_usage_context_tool_results),
                        Triple(parts.user, partColors[4], R.string.ai_usage_context_user),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        legend.forEach { (tokens, color, labelRes) ->
                            if (tokens > 0) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Box(
                                        modifier = Modifier.size(7.dp).background(color, CircleShape),
                                    )
                                    MaterialText(
                                        text = stringResource(
                                            R.string.ai_usage_legend,
                                            stringResource(labelRes),
                                            formatCompactTokens(tokens),
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 摘要检查点
        MaterialSurface(
            shape = RoundedCornerShape(18.dp),
            color = scheme.surfaceBright,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MaterialText(
                    text = stringResource(R.string.ai_context_checkpoint_heading),
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSurface,
                )
                if (state.summary.isBlank()) {
                    MaterialText(
                        text = stringResource(R.string.ai_context_checkpoint_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                } else {
                    MaterialText(
                        text = stringResource(
                            R.string.ai_context_checkpoint_meta,
                            state.summaryTurns,
                            state.totalTurns,
                            state.summary.length,
                            formatCompactTokens(estimateTextTokens(state.summary)),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    MaterialText(
                        text = summaryPreview(state.summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurface,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        MaterialTextButton(
                            onClick = onEditSummary,
                            enabled = !state.isSending && !state.isCompressing,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            MaterialText(
                                text = stringResource(R.string.ai_context_summary_edit),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        MaterialTextButton(
                            onClick = onRequestCompress,
                            enabled = state.historyEnabled && state.availableTurns > 0 && !state.isSending && !state.isCompressing,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            MaterialText(
                                text = stringResource(R.string.ai_context_summary_recompress),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        MaterialTextButton(
                            onClick = onClearSummary,
                            enabled = !state.isSending && !state.isCompressing,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f),
                            colors = MaterialButtonDefaults.textButtonColors(contentColor = scheme.error),
                        ) {
                            MaterialText(
                                text = stringResource(R.string.ai_context_summary_clear),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // 自动压缩
        MaterialSurface(
            shape = RoundedCornerShape(18.dp),
            color = scheme.surfaceBright,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        MaterialText(
                            text = stringResource(R.string.ai_context_auto_compress),
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface,
                        )
                        MaterialText(
                            text = stringResource(R.string.ai_context_auto_compress_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    AiExpressiveSwitch(
                        checked = state.autoCompressEnabled,
                        onCheckedChange = { onSetAutoCompress(it, state.autoCompressThreshold) },
                    )
                }
                val autoCompressEnabled = state.autoCompressEnabled
                val disabledAlpha = 0.38f
                val sliderState = rememberSliderState(
                    value = AiContextCompressionSettings.normalizeThreshold(state.autoCompressThreshold),
                    steps = 8,
                    trackRange = AiContextCompressionSettings.THRESHOLD_MIN..AiContextCompressionSettings.THRESHOLD_MAX,
                )
                val sliderValue = sliderState.value
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MaterialText(
                        text = stringResource(R.string.ai_context_auto_threshold),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (autoCompressEnabled) {
                            scheme.onSurface
                        } else {
                            scheme.onSurface.copy(alpha = disabledAlpha)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    MaterialText(
                        text = stringResource(
                            R.string.ai_context_percent,
                            thresholdPercentLabel(sliderValue),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (autoCompressEnabled) {
                            scheme.primary
                        } else {
                            scheme.primary.copy(alpha = disabledAlpha)
                        },
                    )
                }
                ExpressiveSlider(
                    state = sliderState,
                    enabled = autoCompressEnabled,
                    onValueChangeFinished = {
                        if (autoCompressEnabled) {
                            onSetAutoCompress(
                                true,
                                AiContextCompressionSettings.normalizeThreshold(sliderState.value),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                val hintPercent = state.percent
                val thresholdNow = thresholdPercentLabel(sliderValue)
                val reached = autoCompressEnabled && hintPercent != null &&
                    state.contextWindow > 0 && hintPercent >= thresholdNow
                val hint = when {
                    !autoCompressEnabled -> stringResource(
                        R.string.ai_context_auto_threshold_hint,
                        thresholdNow,
                    )
                    state.contextWindow <= 0 -> stringResource(R.string.ai_context_auto_threshold_unavailable)
                    reached -> stringResource(R.string.ai_context_auto_threshold_now)
                    else -> stringResource(
                        R.string.ai_context_auto_threshold_hint,
                        thresholdNow,
                    )
                }
                MaterialText(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    // 小字用正文色保证对比度；是否已达阈值由圆环颜色和文案表达。
                    color = when {
                        !autoCompressEnabled -> scheme.onSurfaceVariant.copy(alpha = disabledAlpha)
                        reached -> scheme.onSurface
                        else -> scheme.onSurfaceVariant
                    },
                )
            }
        }

        // 手动压缩：按钮直接作为页面底部独立操作行，不再包在卡片里。
        if (state.isCompressing) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MaterialCircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                    MaterialText(
                        text = stringResource(R.string.ai_context_compressing),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
                MaterialTextButton(
                    onClick = onCancelCompress,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    MaterialText(text = stringResource(R.string.ai_context_compress_cancel))
                }
            }
        } else {
            val canCompress = state.historyEnabled && !state.isSending && state.availableTurns > 0
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MaterialButton(
                    onClick = onRequestCompress,
                    enabled = canCompress,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    MaterialText(text = stringResource(R.string.ai_context_compress_action))
                }
                if (!canCompress) {
                    MaterialText(
                        text = when {
                            !state.historyEnabled ->
                                stringResource(R.string.ai_context_compress_disabled_persistence)
                            state.isSending ->
                                stringResource(R.string.ai_context_compress_disabled_sending)
                            else ->
                                stringResource(R.string.ai_context_compress_disabled_none)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(2.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AiContextPageMiuix(
    state: AiContextSheetState,
    onRequestCompress: () -> Unit,
    onCancelCompress: () -> Unit,
    onSetAutoCompress: (Boolean, Float) -> Unit,
    onEditSummary: () -> Unit,
    onClearSummary: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val level = aiContextLevel(state.percent)
    val ringColor = aiContextLevelColorMiuix(
        level = level,
        primary = scheme.primary,
        error = scheme.error,
        track = scheme.onSurfaceVariantSummary,
    )
    val trackColor = scheme.surfaceContainerHighest
    val muted = scheme.onSurfaceVariantSummary
    // 外层加号面板本身可滚动，这里不再套一层滚动，避免嵌套滚动抢手势。
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AiPlusCard(
            modifier = Modifier.fillMaxWidth(),
            insideMargin = PaddingValues(16.dp),
            colors = MiuixCardDefaults.defaultColors(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(modifier = Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                    AiContextRing(
                        fraction = state.fraction,
                        color = if (state.percent == null) muted.copy(alpha = 0.35f) else ringColor,
                        trackColor = trackColor,
                        strokeWidth = 5.dp,
                        modifier = Modifier.fillMaxSize(),
                    )
                    MiuixText(
                        text = state.percent?.let { stringResource(R.string.ai_context_percent, it) } ?: "—",
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Medium,
                        // 文字始终用正文色保证小字号对比度，状态色交给圆环表达。
                        color = if (state.percent == null) muted else scheme.onSurface,
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    MiuixText(
                        text = stringResource(R.string.ai_context_usage_heading),
                        style = MiuixTheme.textStyles.title4,
                        color = scheme.onSurface,
                    )
                    val usage = state.usage
                    when {
                        usage == null -> MiuixText(
                            text = stringResource(R.string.ai_context_usage_no_data),
                            style = MiuixTheme.textStyles.footnote1,
                            color = muted,
                        )
                        state.contextWindow <= 0 -> MiuixText(
                            text = stringResource(
                                R.string.ai_context_dialog_usage_unknown_window,
                                formatCompactTokens(usage.totalTokens),
                            ),
                            style = MiuixTheme.textStyles.footnote1,
                            color = muted,
                        )
                        else -> {
                            MiuixText(
                                text = stringResource(
                                    R.string.ai_context_dialog_usage_percent,
                                    state.percent ?: 0,
                                    formatCompactTokens(usage.totalTokens),
                                    formatCompactTokens(state.contextWindow),
                                ),
                                style = MiuixTheme.textStyles.footnote1,
                                color = scheme.onSurface,
                            )
                            MiuixText(
                                text = stringResource(
                                    R.string.ai_context_usage_remaining,
                                    formatCompactTokens(state.remainingTokens),
                                ),
                                style = MiuixTheme.textStyles.footnote2,
                                color = muted,
                            )
                        }
                    }
                    if (usage != null) {
                        MiuixText(
                            text = stringResource(
                                R.string.ai_context_usage_last_reply,
                                formatCompactTokens(usage.promptTokens),
                                formatCompactTokens(usage.outputTokens),
                            ),
                            style = MiuixTheme.textStyles.footnote2,
                            color = muted,
                        )
                    }
                }
            }
        }

        AiPlusCard(
            modifier = Modifier.fillMaxWidth(),
            insideMargin = PaddingValues(16.dp),
            colors = MiuixCardDefaults.defaultColors(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MiuixText(
                    text = stringResource(R.string.ai_context_parts_heading),
                    style = MiuixTheme.textStyles.title4,
                    color = scheme.onSurface,
                )
                val usage = state.usage
                val parts = usage?.parts?.takeIf { it.total > 0 }?.scaledTo(usage.promptTokens)
                if (parts == null) {
                    MiuixText(
                        text = stringResource(R.string.ai_context_parts_empty),
                        style = MiuixTheme.textStyles.footnote1,
                        color = muted,
                    )
                } else {
                    val partColors = AiUsageColors.Parts
                    AiContextPartsBar(
                        parts = parts,
                        contextWindow = state.contextWindow,
                        colors = partColors,
                        trackColor = trackColor,
                    )
                    val legend = listOf(
                        Triple(parts.system, partColors[0], R.string.ai_usage_context_system),
                        Triple(parts.tools, partColors[1], R.string.ai_usage_context_tools),
                        Triple(parts.history, partColors[2], R.string.ai_usage_context_history),
                        Triple(parts.toolResults, partColors[3], R.string.ai_usage_context_tool_results),
                        Triple(parts.user, partColors[4], R.string.ai_usage_context_user),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        legend.forEach { (tokens, color, labelRes) ->
                            if (tokens > 0) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Box(Modifier.size(7.dp).background(color, CircleShape))
                                    MiuixText(
                                        text = stringResource(
                                            R.string.ai_usage_legend,
                                            stringResource(labelRes),
                                            formatCompactTokens(tokens),
                                        ),
                                        style = MiuixTheme.textStyles.footnote2,
                                        color = muted,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        AiPlusCard(
            modifier = Modifier.fillMaxWidth(),
            insideMargin = PaddingValues(16.dp),
            colors = MiuixCardDefaults.defaultColors(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MiuixText(
                    text = stringResource(R.string.ai_context_checkpoint_heading),
                    style = MiuixTheme.textStyles.title4,
                    color = scheme.onSurface,
                )
                if (state.summary.isBlank()) {
                    MiuixText(
                        text = stringResource(R.string.ai_context_checkpoint_none),
                        style = MiuixTheme.textStyles.footnote1,
                        color = muted,
                    )
                } else {
                    MiuixText(
                        text = stringResource(
                            R.string.ai_context_checkpoint_meta,
                            state.summaryTurns,
                            state.totalTurns,
                            state.summary.length,
                            formatCompactTokens(estimateTextTokens(state.summary)),
                        ),
                        style = MiuixTheme.textStyles.footnote1,
                        color = muted,
                    )
                    MiuixText(
                        text = summaryPreview(state.summary),
                        style = MiuixTheme.textStyles.footnote1,
                        color = scheme.onSurface,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        MiuixTextButton(
                            text = stringResource(R.string.ai_context_summary_edit),
                            onClick = onEditSummary,
                            enabled = !state.isSending && !state.isCompressing,
                            modifier = Modifier.weight(1f),
                            insideMargin = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                            colors = MiuixButtonDefaults.textButtonColors(),
                        )
                        MiuixTextButton(
                            text = stringResource(R.string.ai_context_summary_recompress),
                            onClick = onRequestCompress,
                            enabled = state.historyEnabled && state.availableTurns > 0 && !state.isSending && !state.isCompressing,
                            modifier = Modifier.weight(1f),
                            insideMargin = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                            colors = MiuixButtonDefaults.textButtonColorsPrimary(),
                        )
                        MiuixTextButton(
                            text = stringResource(R.string.ai_context_summary_clear),
                            onClick = onClearSummary,
                            enabled = !state.isSending && !state.isCompressing,
                            modifier = Modifier.weight(1f),
                            insideMargin = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                            colors = com.sukisu.ultra.ui.component.miuix.destructiveTextButtonColorsMiuix(),
                        )
                    }
                }
            }
        }

        AiPlusCard(
            modifier = Modifier.fillMaxWidth(),
            insideMargin = PaddingValues(16.dp),
            colors = MiuixCardDefaults.defaultColors(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        MiuixText(
                            text = stringResource(R.string.ai_context_auto_compress),
                            style = MiuixTheme.textStyles.title4,
                            color = scheme.onSurface,
                        )
                        MiuixText(
                            text = stringResource(R.string.ai_context_auto_compress_desc),
                            style = MiuixTheme.textStyles.footnote1,
                            color = muted,
                        )
                    }
                    MiuixSwitch(
                        checked = state.autoCompressEnabled,
                        onCheckedChange = { onSetAutoCompress(it, state.autoCompressThreshold) },
                    )
                }
                val autoCompressEnabled = state.autoCompressEnabled
                val disabledAlpha = 0.38f
                var sliderValue by remember(state.autoCompressThreshold) {
                    mutableFloatStateOf(AiContextCompressionSettings.normalizeThreshold(state.autoCompressThreshold))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MiuixText(
                        text = stringResource(R.string.ai_context_auto_threshold),
                        style = MiuixTheme.textStyles.body2,
                        color = if (autoCompressEnabled) {
                            scheme.onSurface
                        } else {
                            scheme.onSurface.copy(alpha = disabledAlpha)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    MiuixText(
                        text = stringResource(
                            R.string.ai_context_percent,
                            thresholdPercentLabel(sliderValue),
                        ),
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.Medium,
                        color = if (autoCompressEnabled) {
                            scheme.primary
                        } else {
                            scheme.primary.copy(alpha = disabledAlpha)
                        },
                    )
                }
                MiuixSlider(
                    value = sliderValue,
                    enabled = autoCompressEnabled,
                    onValueChange = { if (autoCompressEnabled) sliderValue = it },
                    onValueChangeFinished = {
                        if (autoCompressEnabled) {
                            onSetAutoCompress(
                                true,
                                AiContextCompressionSettings.normalizeThreshold(sliderValue),
                            )
                        }
                    },
                    valueRange = AiContextCompressionSettings.THRESHOLD_MIN..AiContextCompressionSettings.THRESHOLD_MAX,
                    steps = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
                val thresholdPercent = thresholdPercentLabel(sliderValue)
                val currentPercent = state.percent
                val reached = autoCompressEnabled && state.contextWindow > 0 &&
                    currentPercent != null && currentPercent >= thresholdPercent
                val hint = when {
                    !autoCompressEnabled -> stringResource(
                        R.string.ai_context_auto_threshold_hint,
                        thresholdPercent,
                    )
                    state.contextWindow <= 0 -> stringResource(R.string.ai_context_auto_threshold_unavailable)
                    reached -> stringResource(R.string.ai_context_auto_threshold_now)
                    else -> stringResource(R.string.ai_context_auto_threshold_hint, thresholdPercent)
                }
                MiuixText(
                    text = hint,
                    style = MiuixTheme.textStyles.footnote1,
                    // 小字用正文色保证对比度；是否已达阈值由圆环颜色和文案表达。
                    color = when {
                        !autoCompressEnabled -> muted.copy(alpha = disabledAlpha)
                        reached -> scheme.onSurface
                        else -> muted
                    },
                )
            }
        }

        // 手动压缩：按钮直接作为页面底部独立操作行，不再包在卡片里。
        if (state.isCompressing) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    top.yukonga.miuix.kmp.basic.CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        size = 18.dp,
                        colors = top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults.progressIndicatorColors(
                            foregroundColor = scheme.onSurfaceVariantActions,
                            backgroundColor = Color.Transparent,
                        ),
                        strokeWidth = 2.dp,
                    )
                    MiuixText(
                        text = stringResource(R.string.ai_context_compressing),
                        style = MiuixTheme.textStyles.body2,
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
                MiuixTextButton(
                    text = stringResource(R.string.ai_context_compress_cancel),
                    onClick = onCancelCompress,
                    modifier = Modifier.fillMaxWidth(),
                    colors = MiuixButtonDefaults.textButtonColors(),
                )
            }
        } else {
            val canCompress = state.historyEnabled && !state.isSending && state.availableTurns > 0
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MiuixButton(
                    onClick = onRequestCompress,
                    enabled = canCompress,
                    modifier = Modifier.fillMaxWidth(),
                    colors = MiuixButtonDefaults.buttonColors(),
                ) {
                    MiuixText(
                        text = stringResource(R.string.ai_context_compress_action),
                        style = MiuixTheme.textStyles.button,
                    )
                }
                if (!canCompress) {
                    MiuixText(
                        text = when {
                            !state.historyEnabled ->
                                stringResource(R.string.ai_context_compress_disabled_persistence)
                            state.isSending ->
                                stringResource(R.string.ai_context_compress_disabled_sending)
                            else ->
                                stringResource(R.string.ai_context_compress_disabled_none)
                        },
                        style = MiuixTheme.textStyles.footnote1,
                        color = muted,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun ContextCompressDialogBodyMaterial(
    state: AiContextSheetState,
    keep: Int,
    onKeepChange: (Int) -> Unit,
    note: String,
    onNoteChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val available = state.availableTurns
    val safeKeep = keep.coerceIn(0, available)
    val compressCount = (available - safeKeep).coerceAtLeast(0)
    val keepDecLabel = stringResource(R.string.ai_context_compress_keep_dec)
    val keepIncLabel = stringResource(R.string.ai_context_compress_keep_inc)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { MaterialText(text = stringResource(R.string.ai_context_compress_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MaterialText(
                    text = stringResource(R.string.ai_context_compress_dialog_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                val usageText = when {
                    state.usage == null -> stringResource(R.string.ai_context_dialog_usage_no_data)
                    state.contextWindow > 0 -> stringResource(
                        R.string.ai_context_dialog_usage_percent,
                        state.percent ?: 0,
                        formatCompactTokens(state.usage.totalTokens),
                        formatCompactTokens(state.contextWindow),
                    )
                    else -> stringResource(
                        R.string.ai_context_dialog_usage_unknown_window,
                        formatCompactTokens(state.usage.totalTokens),
                    )
                }
                MaterialText(
                    text = usageText,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                MaterialText(
                    text = stringResource(R.string.ai_context_compress_keep_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.onSurface,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    MaterialIconButton(
                        onClick = { if (safeKeep > 0) onKeepChange(safeKeep - 1) },
                        enabled = safeKeep > 0,
                    ) {
                        MaterialText(
                            text = "−",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.clearAndSetSemantics {
                                contentDescription = keepDecLabel
                            },
                        )
                    }
                    MaterialText(
                        text = safeKeep.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                    MaterialIconButton(
                        onClick = { if (safeKeep < available) onKeepChange(safeKeep + 1) },
                        enabled = safeKeep < available,
                    ) {
                        MaterialText(
                            text = "+",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.clearAndSetSemantics {
                                contentDescription = keepIncLabel
                            },
                        )
                    }
                }
                MaterialText(
                    text = if (compressCount <= 0) {
                        stringResource(R.string.ai_context_compress_no_turns)
                    } else {
                        stringResource(R.string.ai_context_compress_plan, compressCount, safeKeep)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (compressCount > 0) scheme.primary else scheme.error,
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = {
                        if (it.length <= AiContextCompression.MAX_ADDITIONAL_PROMPT_CHARS) onNoteChange(it)
                    },
                    label = { MaterialText(stringResource(R.string.ai_context_compress_note_label)) },
                    placeholder = { MaterialText(stringResource(R.string.ai_context_compress_note_hint)) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            MaterialTextButton(
                onClick = onConfirm,
                enabled = compressCount > 0 && !state.isCompressing,
            ) {
                MaterialText(text = stringResource(R.string.ai_context_compress_confirm))
            }
        },
        dismissButton = {
            MaterialTextButton(onClick = onDismiss) {
                MaterialText(text = stringResource(R.string.ai_context_cancel))
            }
        },
    )
}

@Composable
internal fun AiContextCompressDialogMaterial(
    state: AiContextSheetState,
    onDismiss: () -> Unit,
    onConfirm: (additionalPrompt: String, keepRecentTurns: Int) -> Unit,
) {
    var keep by remember { mutableIntStateOf(0) }
    var note by remember { mutableStateOf("") }
    ContextCompressDialogBodyMaterial(
        state = state,
        keep = keep,
        onKeepChange = { keep = it },
        note = note,
        onNoteChange = { note = it },
        onDismiss = onDismiss,
        onConfirm = { onConfirm(note.trim(), keep) },
    )
}

@Composable
internal fun AiContextCompressDialogMiuix(
    visible: Boolean,
    state: AiContextSheetState,
    onDismiss: () -> Unit,
    onConfirm: (additionalPrompt: String, keepRecentTurns: Int) -> Unit,
) {
    val haptics = rememberAiHaptics()
    val scheme = MiuixTheme.colorScheme
    val muted = scheme.onSurfaceVariantSummary
    var keep by remember { mutableIntStateOf(0) }
    var note by remember { mutableStateOf("") }
    // 每次真正打开时重置输入：关闭动画播放期间保留旧值，避免内容在退场时跳变。
    androidx.compose.runtime.LaunchedEffect(visible) {
        if (visible) {
            keep = 0
            note = ""
        }
    }
    val available = state.availableTurns
    val safeKeep = keep.coerceIn(0, available)
    val compressCount = (available - safeKeep).coerceAtLeast(0)
    val keepDecLabel = stringResource(R.string.ai_context_compress_keep_dec)
    val keepIncLabel = stringResource(R.string.ai_context_compress_keep_inc)
    MiuixAnimatedOverlayDialog(
        surface = aiGlassDialogSurface(),
        motion = aiGlassDialogMotion(),
        show = visible,
        title = stringResource(R.string.ai_context_compress_dialog_title),
        onDismissRequest = onDismiss,
        content = { dismiss, dismissAfter ->
            // 表单区限高滚动，底部按钮固定不动，避免键盘/大字号把确认按钮顶出屏幕。
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MiuixText(
                        text = stringResource(R.string.ai_context_compress_dialog_desc),
                        style = MiuixTheme.textStyles.footnote1,
                        color = muted,
                    )
                    val usageText = when {
                        state.usage == null -> stringResource(R.string.ai_context_dialog_usage_no_data)
                        state.contextWindow > 0 -> stringResource(
                            R.string.ai_context_dialog_usage_percent,
                            state.percent ?: 0,
                            formatCompactTokens(state.usage.totalTokens),
                            formatCompactTokens(state.contextWindow),
                        )
                        else -> stringResource(
                            R.string.ai_context_dialog_usage_unknown_window,
                            formatCompactTokens(state.usage.totalTokens),
                        )
                    }
                    MiuixText(
                        text = usageText,
                        style = MiuixTheme.textStyles.footnote1,
                        color = muted,
                    )
                    MiuixText(
                        text = stringResource(R.string.ai_context_compress_keep_label),
                        style = MiuixTheme.textStyles.body2,
                        color = scheme.onSurface,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MiuixIconButton(
                            onClick = {
                                haptics.tap()
                                if (safeKeep > 0) keep = safeKeep - 1
                            },
                            enabled = safeKeep > 0,
                        ) {
                            MiuixText(
                                text = "−",
                                style = MiuixTheme.textStyles.title3,
                                color = if (safeKeep > 0) scheme.onSurface else muted.copy(alpha = 0.4f),
                                modifier = Modifier.clearAndSetSemantics {
                                    contentDescription = keepDecLabel
                                },
                            )
                        }
                        MiuixText(
                            text = safeKeep.toString(),
                            style = MiuixTheme.textStyles.title3,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                        MiuixIconButton(
                            onClick = {
                                haptics.tap()
                                if (safeKeep < available) keep = safeKeep + 1
                            },
                            enabled = safeKeep < available,
                        ) {
                            MiuixText(
                                text = "+",
                                style = MiuixTheme.textStyles.title3,
                                color = if (safeKeep < available) scheme.onSurface else muted.copy(alpha = 0.4f),
                                modifier = Modifier.clearAndSetSemantics {
                                    contentDescription = keepIncLabel
                                },
                            )
                        }
                    }
                    MiuixText(
                        text = if (compressCount <= 0) {
                            stringResource(R.string.ai_context_compress_no_turns)
                        } else {
                            stringResource(R.string.ai_context_compress_plan, compressCount, safeKeep)
                        },
                        style = MiuixTheme.textStyles.body2,
                        color = if (compressCount > 0) scheme.primary else scheme.error,
                    )
                    AiGlassTextFieldOrFallback(
                        value = note,
                        onValueChange = {
                            if (it.length <= AiContextCompression.MAX_ADDITIONAL_PROMPT_CHARS) note = it
                        },
                        glass = true,
                        label = stringResource(R.string.ai_context_compress_note_label),
                        useLabelAsPlaceholder = true,
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MiuixTextButton(
                        text = stringResource(R.string.ai_context_cancel),
                        onClick = {
                            haptics.tap()
                            dismiss()
                        },
                        modifier = Modifier.weight(1f),
                        insideMargin = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    )
                    MiuixTextButton(
                        text = stringResource(R.string.ai_context_compress_confirm),
                        onClick = {
                            haptics.tap()
                            dismissAfter { onConfirm(note.trim(), safeKeep) }
                        },
                        enabled = compressCount > 0 && !state.isCompressing,
                        modifier = Modifier.weight(1f),
                        insideMargin = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        colors = MiuixButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        },
    )
}

@Composable
internal fun AiContextEditSummaryDialogMaterial(
    initialText: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var text by remember(initialText) { mutableStateOf(initialText) }
    var showError by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { MaterialText(text = stringResource(R.string.ai_context_summary_edit_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        if (showError && it.isNotBlank()) showError = false
                    },
                    placeholder = { MaterialText(stringResource(R.string.ai_context_summary_edit_hint)) },
                    isError = showError,
                    minLines = 6,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
                )
                if (showError) {
                    MaterialText(
                        text = stringResource(R.string.ai_context_summary_empty_error),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.error,
                    )
                }
            }
        },
        confirmButton = {
            MaterialTextButton(
                onClick = {
                    if (text.isBlank()) {
                        showError = true
                    } else {
                        onSave(text)
                    }
                },
            ) {
                MaterialText(text = stringResource(R.string.ai_context_save))
            }
        },
        dismissButton = {
            MaterialTextButton(onClick = onDismiss) {
                MaterialText(text = stringResource(R.string.ai_context_cancel))
            }
        },
    )
}

@Composable
internal fun AiContextEditSummaryDialogMiuix(
    visible: Boolean,
    initialText: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val haptics = rememberAiHaptics()
    val scheme = MiuixTheme.colorScheme
    var text by remember { mutableStateOf(initialText) }
    var showError by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(visible) {
        if (visible) {
            text = initialText
            showError = false
        }
    }
    MiuixAnimatedOverlayDialog(
        surface = aiGlassDialogSurface(),
        motion = aiGlassDialogMotion(),
        show = visible,
        title = stringResource(R.string.ai_context_summary_edit_title),
        onDismissRequest = onDismiss,
        content = { dismiss, dismissAfter ->
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // 输入区限高滚动，底部按钮固定不动，长摘要或键盘弹起时也能稳定保存/取消。
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AiGlassTextFieldOrFallback(
                        value = text,
                        onValueChange = {
                            text = it
                            if (showError && it.isNotBlank()) showError = false
                        },
                        glass = true,
                        label = stringResource(R.string.ai_context_summary_edit_hint),
                        useLabelAsPlaceholder = true,
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 6,
                        maxLines = 10,
                    )
                    if (showError) {
                        MiuixText(
                            text = stringResource(R.string.ai_context_summary_empty_error),
                            style = MiuixTheme.textStyles.footnote1,
                            color = scheme.error,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MiuixTextButton(
                        text = stringResource(R.string.ai_context_cancel),
                        onClick = {
                            haptics.tap()
                            dismiss()
                        },
                        modifier = Modifier.weight(1f),
                        insideMargin = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    )
                    MiuixTextButton(
                        text = stringResource(R.string.ai_context_save),
                        onClick = {
                            haptics.tap()
                            if (text.isBlank()) {
                                showError = true
                            } else {
                                dismissAfter { onSave(text) }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        insideMargin = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        colors = MiuixButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        },
    )
}
