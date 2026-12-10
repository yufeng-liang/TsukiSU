package com.sukisu.ultra.ui.component.miuix

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.basic.BasicComponentColors
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.DropdownColors
import top.yukonga.miuix.kmp.basic.DropdownDefaults
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 玻璃下拉设置项的兼容包装。
 *
 * 玻璃档且存在安全的页面背景采样源时使用官方 GlassDropdownPreference；否则保留
 * OverlayDropdownPreference 的实色弹层，避免在标准档强制玻璃或自采样拖影。
 *
 * 注意：官方 GlassPopupVisuals 只暴露容器色等少量字段，dropdownColors 的 item 内容色
 * 无法映射到玻璃档；玻璃档仅 containerColor 生效，其余颜色只在普通档有效。
 */
@Composable
fun GlassDropdownPreferenceOrFallback(
    items: List<String>,
    selectedIndex: Int,
    title: String,
    modifier: Modifier = Modifier,
    titleColor: BasicComponentColors = BasicComponentDefaults.titleColor(),
    summary: String? = null,
    summaryColor: BasicComponentColors = BasicComponentDefaults.summaryColor(),
    dropdownColors: DropdownColors = DropdownDefaults.dropdownColors(),
    startAction: @Composable (() -> Unit)? = null,
    bottomAction: (@Composable () -> Unit)? = null,
    insideMargin: PaddingValues = BasicComponentDefaults.InsideMargin,
    maxHeight: Dp? = null,
    enabled: Boolean = true,
    showValue: Boolean = true,
    renderInRootScaffold: Boolean = true,
    // 页面可传入专用采样层（例如主题色环境光），不传则沿用页面/应用背景。
    backdropOverride: Backdrop? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null,
    onSelectedIndexChange: ((Int) -> Unit)? = null,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    // 优先采样当前页面自己的录制层；普通背景直接复用页面层，
    // 自定义背景才叠加应用背景，避免下拉弹层采成透明残影。
    val backdrop = rememberPageGlassBackdrop(backdropOverride ?: LocalGlassBackdrop)
    // 采样层本身也可能还没 attach（翻页/导航切换时序）：Miuix 的 drawBackdrop 此时直接返回，
    // 弹层只剩材质叠层，页面文字就会从玻璃下面透出来。采不到内容时退回不透明弹层底，
    // 宁可少一次模糊，也不能透出下层。
    val sampleReady = backdrop != null && backdrop.backdropCoordinates != null
    if (isAppGlassEffectAvailable(backdrop) && sampleReady) {
        GlassDropdownPreference(
            onSelectedIndexChange = { onSelectedIndexChange?.invoke(it) },
            items = items,
            selectedIndex = selectedIndex,
            title = title,
            backdrop = backdrop,
            modifier = modifier,
            enabled = enabled,
            showValue = showValue,
            renderInRootScaffold = renderInRootScaffold,
            titleColor = titleColor,
            summary = summary,
            summaryColor = summaryColor,
            visuals = GlassPopupDefaults.visuals(
                style = GlassDefaults.style(isDark),
                material = GlassMaterials.popupViewGlass(isDark),
                containerColor = dropdownColors.containerColor,
            ),
            startAction = startAction,
            bottomAction = bottomAction,
            insideMargin = insideMargin,
            sizing = GlassPopupSizing(
                maxHeight = maxHeight ?: GlassPopupDefaults.MaxHeight,
            ),
            onExpandedChange = onExpandedChange,
        )
    } else {
        OverlayDropdownPreference(
            items = items,
            selectedIndex = selectedIndex,
            title = title,
            modifier = modifier,
            titleColor = titleColor,
            summary = summary,
            summaryColor = summaryColor,
            dropdownColors = dropdownColors,
            startAction = startAction,
            bottomAction = bottomAction,
            insideMargin = insideMargin,
            maxHeight = maxHeight,
            enabled = enabled,
            showValue = showValue,
            renderInRootScaffold = renderInRootScaffold,
            onExpandedChange = onExpandedChange,
            onSelectedIndexChange = onSelectedIndexChange,
        )
    }
}
