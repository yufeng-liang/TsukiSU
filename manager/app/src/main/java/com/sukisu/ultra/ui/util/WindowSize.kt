package com.sukisu.ultra.ui.util

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density

/**
 * 是否进入「列表 + 详情」双栏布局。
 *
 * 阈值按**可用宽度**算，而不是窗口宽度：横屏时状态栏/挖孔会吃掉左右两侧的空间，
 * 用窗口宽度判断会让一台刚好卡在 840dp 的设备误开双栏（对应上游 8c779e589 的一部分）。
 */
@Composable
fun shouldShowSplitPane(): Boolean {
    val density = Density(LocalResources.current.displayMetrics.density)
    val direction = LocalLayoutDirection.current
    val safeInsets = WindowInsets.systemBars
        .union(WindowInsets.captionBar)
        .union(WindowInsets.displayCutout)
    val availableWidth = LocalWindowInfo.current.containerSize.width -
        safeInsets.getLeft(density, direction) - safeInsets.getRight(density, direction)
    val widthDp = availableWidth / density.density
    val heightDp = LocalWindowInfo.current.containerSize.height / density.density
    return widthDp >= 840f || (widthDp >= 600f && heightDp / widthDp < 1.2f)
}
