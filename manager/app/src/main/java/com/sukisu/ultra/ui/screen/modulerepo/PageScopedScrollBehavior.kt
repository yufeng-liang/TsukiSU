package com.sukisu.ultra.ui.screen.modulerepo

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import top.yukonga.miuix.kmp.basic.ScrollBehavior

/**
 * 详情页每个 tab 各自挂一份带门禁的 ScrollBehavior：所有 tab 共用一个顶栏状态，
 * 但 HorizontalPager 会把所有页面保活，非当前页残留的惯性滚动或后续滚动事件不能
 * 再改写共享顶栏；这里直接吞掉它们的滚动与惯性，顺便把残留 fling 停在原地，
 * 避免切回来时顶栏快照和 LazyColumn 的实际位置对不上。
 */
internal class PageGatedNestedScrollConnection(
    private val delegate: NestedScrollConnection,
    private val isActive: () -> Boolean,
) : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        if (isActive()) delegate.onPreScroll(available, source) else available

    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset = if (isActive()) delegate.onPostScroll(consumed, available, source) else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity =
        if (isActive()) delegate.onPreFling(available) else available

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
        if (isActive()) delegate.onPostFling(consumed, available) else Velocity.Zero
}

@Stable
internal class PageScopedMiuixScrollBehavior(
    private val delegate: ScrollBehavior,
    isActive: () -> Boolean,
) : ScrollBehavior {
    override val state get() = delegate.state
    override val isPinned: Boolean get() = delegate.isPinned
    override val snapAnimationSpec: AnimationSpec<Float>? get() = delegate.snapAnimationSpec
    override val flingAnimationSpec: DecayAnimationSpec<Float>? get() = delegate.flingAnimationSpec
    override val nestedScrollConnection: NestedScrollConnection =
        PageGatedNestedScrollConnection(delegate.nestedScrollConnection, isActive)
}

@OptIn(ExperimentalMaterial3Api::class)
@Stable
internal class PageScopedTopAppBarScrollBehavior(
    private val delegate: TopAppBarScrollBehavior,
    isActive: () -> Boolean,
) : TopAppBarScrollBehavior {
    override val state get() = delegate.state
    override val isPinned: Boolean get() = delegate.isPinned
    override val snapAnimationSpec: AnimationSpec<Float>? get() = delegate.snapAnimationSpec
    override val flingAnimationSpec: DecayAnimationSpec<Float>? get() = delegate.flingAnimationSpec
    override val nestedScrollConnection: NestedScrollConnection =
        PageGatedNestedScrollConnection(delegate.nestedScrollConnection, isActive)
}