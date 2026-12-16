package com.sukisu.ultra.ui.screen.extensions

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.util.CustomTextKey
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.component.RevealAnimatedVisibility
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.screen.settings.tools.SpoofCpuParams
import com.sukisu.ultra.ui.screen.settings.tools.spoofCpuPresetList
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextButton
import com.sukisu.ultra.ui.component.miuix.TopAppBar
import top.yukonga.miuix.kmp.blur.layerBackdrop


import com.sukisu.ultra.ui.component.miuix.GlassDropdownPreferenceOrFallback as OverlayDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles

/**
 * CPU 身份伪装（Miuix 皮肤）。
 *
 * 版式向「扩展功能」列表页与商店页看齐：
 * - 卡片水平 12dp、卡片之间 12dp；卡片内边距 16dp；
 * - 三级字号：区块标题 18sp（title4，中性色，主色只留给可点控件）→ 正文/取值 14sp（body2）
 *   → 字段名与说明 13sp（footnote1 + 次要色）；
 * - 表单末端的「应用」用 miuix 主色实底按钮（50dp / 16dp 圆角），和换名页、商店页的主动作一致，
 *   不再用「透明底 + 主色字」的整宽文字按钮（那样看着像链接，也不像一条主操作）。
 */
@Composable
internal fun CpuSpoofMiuix(s: CpuSpoofState, a: CpuSpoofActions) {
    val scroll = MiuixScrollBehavior()
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val enableBlur = LocalEnableBlur.current
    val backdrop = rememberBlurBackdrop(enableBlur)
    val blurActive = backdrop != null
    val barColor = if (blurActive || hasCustomBackground) Color.Transparent else colorScheme.surface

    AppScaffold(
        topBar = {
            BlurredBar(backdrop) {
                TopAppBar(
                    title = customText(CustomTextKey.EXTENSION_CPU_SPOOF),
                    color = barColor,
                    navigationIcon = {
                        IconButton(onClick = a.onBack) {
                            val layoutDirection = LocalLayoutDirection.current
                            Icon(
                                modifier = Modifier.graphicsLayer {
                                    if (layoutDirection == LayoutDirection.Rtl) scaleX = -1f
                                },
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                                contentDescription = null,
                                tint = colorScheme.onBackground,
                            )
                        }
                    },
                    scrollBehavior = scroll,
                )
            }
        },
    ) { padding ->
        Box(modifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(scroll.nestedScrollConnection)
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(padding)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (s.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                CpuSpoofCurrentSectionMiuix(s)
                CpuSpoofParamsSectionMiuix(s, a)
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun CpuSpoofCurrentSectionMiuix(s: CpuSpoofState) {
    val info = s.currentInfo
    CpuSpoofSectionMiuix(R.string.spoof_cpu_section_current) {
        when {
            s.loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
            info == null -> Text(
                text = stringResource(R.string.spoof_cpu_current_unavailable),
                color = colorScheme.error,
                style = textStyles.body2,
            )
            else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CpuSpoofInfoRowMiuix(R.string.spoof_cpu_field_midr, info.midrHex)
                CpuSpoofInfoRowMiuix(R.string.spoof_cpu_field_bogomips, info.bogomips.toString())
                CpuSpoofInfoRowMiuix(R.string.spoof_cpu_field_hwcap, info.hwcap)
                CpuSpoofInfoRowMiuix(R.string.spoof_cpu_field_hwcap2, info.hwcap2)
                CpuSpoofInfoRowMiuix(R.string.spoof_cpu_field_cores, info.coreCount.toString())
            }
        }
    }
}

/** 键值行：字段名压到 13sp 次要色，取值用 14sp 等宽字，两级的差别靠字号 + 颜色同时表达。 */
@Composable
private fun CpuSpoofInfoRowMiuix(label: Int, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(label),
            style = textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.weight(1f),
        )
        SelectionContainer {
            Text(
                text = value.ifBlank { "—" },
                style = textStyles.body2,
                fontFamily = FontFamily.Monospace,
                color = colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun CpuSpoofParamsSectionMiuix(s: CpuSpoofState, a: CpuSpoofActions) {
    val info = s.currentInfo
    val coreCount = info?.coreCount ?: 8
    val enabled = !s.busy
    var selectedPreset by remember(info) { mutableStateOf("custom") }
    var midr by remember(info) { mutableStateOf(info?.midrHex ?: "0x0") }
    var bogomips by remember(info) { mutableStateOf(info?.bogomips?.toString() ?: "0") }
    var hwcap by remember(info) { mutableStateOf(info?.hwcap ?: "0x0") }
    var hwcap2 by remember(info) { mutableStateOf(info?.hwcap2 ?: "0x0") }
    var selectedCores by remember(info) { mutableStateOf((0 until coreCount).toList()) }
    val haptic = LocalHapticFeedback.current
    val allCoresSelected = selectedCores.size == coreCount
    var advancedExpanded by remember { mutableStateOf(false) }

    val presetList = spoofCpuPresetList()
    val presetLabels = presetList.map { preset ->
        preset.coreTypeRes?.let { stringResource(it, preset.model) }
            ?: stringResource(R.string.spoof_cpu_midr_custom)
    }

    CpuSpoofSectionMiuix(R.string.spoof_cpu_section_params) {
        Text(
            text = stringResource(R.string.spoof_cpu_warning),
            color = colorScheme.error,
            style = textStyles.body2,
        )

        // miuix 的 preference 自带 16dp 内边距，塞进已经留了 16dp 的卡片里就变成 32dp：
        // 标题会比上面的警告文字、下面的输入框都往右缩一截。这里把水平内边距归零，
        // 让「预设 SoC」这一行和其余内容共用同一条左边线。
        // summary 留空：右侧已经显示当前选中项，再写一遍就变成两个「自定义」。
        OverlayDropdownPreference(
            title = stringResource(R.string.spoof_cpu_midr_preset_label),
            items = presetLabels,
            selectedIndex = presetList.indexOfFirst { it.id == selectedPreset }.coerceAtLeast(0),
            onSelectedIndexChange = { index ->
                val preset = presetList[index]
                selectedPreset = preset.id
                if (preset.midrHex != "custom") midr = preset.midrHex
            },
            insideMargin = PaddingValues(horizontal = 0.dp, vertical = 8.dp),
            enabled = enabled,
        )

        TextField(
            value = midr,
            onValueChange = {
                midr = it
                selectedPreset = "custom"
            },
            label = stringResource(R.string.spoof_cpu_field_midr),
            // 标签常显：填了值以后也不能变成一个没有标题的灰盒子。
            useLabelAsPlaceholder = false,
            singleLine = true,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.spoof_cpu_field_cores),
                    style = textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.weight(1f),
                )
                // 纯文本按钮：去掉 Miuix TextButton 默认的胶囊底色，只在右侧显示主色文字。
                TextButton(
                    text = stringResource(
                        if (allCoresSelected) R.string.spoof_cpu_cores_deselect_all
                        else R.string.spoof_cpu_cores_select_all
                    ),
                    colors = ButtonDefaults.textButtonColors(
                        color = Color.Transparent,
                        disabledColor = Color.Transparent,
                        textColor = colorScheme.primary,
                    ),
                    onClick = {
                        selectedCores = if (allCoresSelected) {
                            emptyList()
                        } else {
                            (0 until coreCount).toList()
                        }
                    },
                    enabled = enabled,
                    minWidth = 0.dp,
                    minHeight = 0.dp,
                    insideMargin = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                )
            }

            // 核心选择条：和 KPM / 商店页的选项胶囊同一套尺寸（100dp 圆角、14/6 内边距），
            // 胶囊左边缘与卡片里的正文对齐，不再各自一套大小。
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                repeat(coreCount) { index ->
                    val selected = index in selectedCores
                    TextButton(
                        text = stringResource(R.string.spoof_cpu_cores_format, index),
                        colors = if (selected) {
                            ButtonDefaults.textButtonColorsPrimary()
                        } else {
                            ButtonDefaults.textButtonColors()
                        },
                        onClick = {
                            selectedCores = if (selected) selectedCores - index else selectedCores + index
                        },
                        enabled = enabled,
                        minWidth = 0.dp,
                        minHeight = 0.dp,
                        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        cornerRadius = 100.dp,
                        modifier = Modifier.semantics { this.selected = selected },
                    )
                }
            }
        }

        // 高级参数：整行可点的文本标题 + 右侧展开/收起图标，与 Miuix 其他可折叠区块一致
        // （收起 ExpandList / 展开 CollapseList，图标随状态直接切换）。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled) {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    advancedExpanded = !advancedExpanded
                }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.spoof_cpu_advanced),
                style = textStyles.body1,
                color = colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Icon(
                painter = rememberSymbolPainter(
                    if (advancedExpanded) MiuixIcons.Symbol.CollapseList
                    else MiuixIcons.Symbol.ExpandList
                ),
                contentDescription = stringResource(R.string.expand),
                modifier = Modifier.size(16.dp),
                tint = colorScheme.onSurfaceVariantActions,
            )
        }

        RevealAnimatedVisibility(
            visible = advancedExpanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(
                    value = bogomips,
                    onValueChange = { bogomips = it },
                    label = stringResource(R.string.spoof_cpu_field_bogomips),
                    useLabelAsPlaceholder = false,
                    singleLine = true,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextField(
                    value = hwcap,
                    onValueChange = { hwcap = it },
                    label = stringResource(R.string.spoof_cpu_field_hwcap),
                    useLabelAsPlaceholder = false,
                    singleLine = true,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextField(
                    value = hwcap2,
                    onValueChange = { hwcap2 = it },
                    label = stringResource(R.string.spoof_cpu_field_hwcap2),
                    useLabelAsPlaceholder = false,
                    singleLine = true,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // 主操作单独隔开 8dp（卡片内统一 12dp 节奏 → 与上文相隔 20dp），别让它贴在最后一个输入框上。
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                a.onApply(
                    SpoofCpuParams(
                        cpuIndices = selectedCores,
                        midrHex = midr,
                        bogomips = bogomips.toIntOrNull() ?: 0,
                        hwcapHex = hwcap,
                        hwcap2Hex = hwcap2,
                    )
                )
            },
            enabled = enabled && selectedCores.isNotEmpty(),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            colors = ButtonDefaults.buttonColorsPrimary(),
            cornerRadius = 16.dp,
        ) {
            Text(stringResource(R.string.spoof_cpu_apply))
        }
    }
}

/**
 * 区块卡片：标题 18sp、中性色（主色留给按钮与开关），卡片内边距 16dp，
 * 内部节奏 12dp —— 与换名页、隐藏环境向导卡的卡片口径一致。
 */
@Composable
private fun CpuSpoofSectionMiuix(title: Int, content: @Composable ColumnScope.() -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(title),
                style = textStyles.title4,
                color = colorScheme.onSurface,
            )
            content()
        }
    }
}