package com.sukisu.ultra.ui.util

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * 只保留 Scaffold 内边距的横向部分，纵向归零。
 *
 * `PullToRefresh` 会把下拉刷新的菊花摆在自己的**边界中央**，而它只吃 `contentPadding` 里的
 * 上边距。页面如果靠 `contentPadding` 的 start/end 来避让状态栏、挖孔或侧栏，菊花就会跟着
 * 往一边偏。改成「横向内边距挪到容器的 modifier 上、contentPadding 只留纵向」之后，
 * 菊花和列表都落在同一块可见区域里（对应上游 f7ddde0f9）。
 */
@Composable
internal fun PaddingValues.horizontalOnly(): PaddingValues = remember(this) {
    object : PaddingValues by this {
        override fun calculateTopPadding() = 0.dp
        override fun calculateBottomPadding() = 0.dp
    }
}

/** 只保留 Scaffold 内边距的纵向部分，横向归零；与 [horizontalOnly] 配对使用。 */
@Composable
internal fun PaddingValues.verticalOnly(): PaddingValues = remember(this) {
    object : PaddingValues by this {
        override fun calculateLeftPadding(layoutDirection: LayoutDirection) = 0.dp
        override fun calculateRightPadding(layoutDirection: LayoutDirection) = 0.dp
    }
}

/** 只替换纵向间距，其余沿用原 [PaddingValues]（供需要额外底部留白的页面使用）。 */
@Composable
internal fun PaddingValues.withVerticalPadding(extraTop: Dp = 0.dp, bottom: Dp? = null): PaddingValues =
    remember(this, extraTop, bottom) {
        object : PaddingValues by this {
            override fun calculateTopPadding() = this@withVerticalPadding.calculateTopPadding() + extraTop
            override fun calculateBottomPadding() = bottom ?: this@withVerticalPadding.calculateBottomPadding()
        }
    }
