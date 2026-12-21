package com.sukisu.ultra.ui.component.miuix

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.sukisu.ultra.ui.theme.LocalAppBackgroundBackdrop
import com.sukisu.ultra.ui.theme.LocalDynamicWallpaperFrameBackdrop
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.LocalTopBarStyle
import com.sukisu.ultra.ui.theme.backgroundAwareColor
import com.sukisu.ultra.ui.util.isGlassSampleReady
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.material.isRenderEffectSupported
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

/**
 * 设置页分段选择器的玻璃档包装。
 *
 * [GlassSegmentedTabRow] 必须传入非空 [Backdrop]；模糊关闭、设备不支持渲染或不是玻璃顶栏时，
 * 或没有可采样的应用背景时，退回原来的 [TabRowWithContour] 实色轨道，保证观感与改造前一致。
 */
@Composable
fun GlassSegmentedTabRowOrFallback(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
) {
    // 设置页内容通常位于 Modifier.layerBackdrop(backdrop) 的录制子树内，直接采样页面
    // backdrop 会把玻璃轨道自身录进去，产生自采样拖影；默认改用应用背景层作为安全采样源。
    // 玻璃档只是外观，仍受“模糊总开关”和设备能力约束；官方纹理模糊依赖 RuntimeShader，
    // 因此同时检查 RenderEffect 与 RuntimeShader，任一不满足都退回实色轨道。
    val effectiveBackdrop = if (LocalEnableBlur.current && isRenderEffectSupported() && isRuntimeShaderSupported()) {
        (backdrop ?: rememberGlassTabBackdrop())?.takeIf { it.isGlassSampleReady() }
    } else {
        null
    }
    if (LocalTopBarStyle.current.isGlass && effectiveBackdrop != null) {
        GlassSegmentedTabRow(
            tabs = tabs,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            backdrop = effectiveBackdrop,
            modifier = modifier.fillMaxWidth(),
        )
    } else {
        TabRowWithContour(
            tabs = tabs,
            selectedTabIndex = selectedIndex,
            onTabSelected = onSelect,
            modifier = modifier,
            colors = TabRowDefaults.tabRowColors(
                backgroundColor = backgroundAwareColor(colorScheme.surfaceContainerHighest),
                selectedBackgroundColor = backgroundAwareColor(colorScheme.surfaceContainer),
            ),
        )
    }
}

/** 不包含页面内容的背景采样源：壁纸/动态壁纸帧优先；两者都不可用时返回 null。 */
@Composable
private fun rememberGlassTabBackdrop(): LayerBackdrop? {
    val dynamicFrame = LocalDynamicWallpaperFrameBackdrop.current
    val appBackground = LocalAppBackgroundBackdrop.current
    return dynamicFrame ?: appBackground
}
