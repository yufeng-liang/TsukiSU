package com.sukisu.ultra.ui.util

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.TopAppBarScrollBehavior as MaterialTopAppBarScrollBehavior
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.basic.ScrollBehavior

/*
 * 让 Miuix 顶栏跟上「程序化滚动」。
 *
 * 手指拖动列表时，列表会把每一帧的滚动增量交给顶栏（嵌套滚动），大标题因此能自己收起；
 * 但 `scrollToItem` / `animateScrollToItem` / `bringIntoView` 是直接改列表位置的，
 * 一个字节的滚动增量都不会上报，于是顶栏还停在大标题展开态、内容却已经滑到它下面。
 * 顶栏在半透明玻璃档下没有实底，看起来就是「标题压着卡片」。
 *
 * 因此这类页面（Miuix 皮肤 + 列表用 contentPadding 而不是外层 padding，
 * 内容才会从栏下穿过）每做一次程序化滚动，都要手动把顶栏对齐一次。
 */

internal fun Float.isUsableTopBarLimit(): Boolean =
    isFinite() && this < 0f && this > -10_000f

/**
 * 按 [listState] 当前的真实位置，把顶栏直接写成「该收起」或「该展开」。
 *
 * 供 `scrollToItem` 这类瞬时跳转后调用：列表已经落位，顶栏一次写好即可，不用动画。
 */
internal fun ScrollBehavior.syncAfterListScroll(listState: LazyListState) {
    val barState = state
    // 顶栏还没量过时 heightOffsetLimit 是 -Float.MAX_VALUE 之类的哨兵值，写进去会把整条栏顶飞。
    val limit = barState.heightOffsetLimit
    if (!limit.isUsableTopBarLimit()) return
    val scrolled = listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
    barState.contentOffset = if (scrolled) limit else 0f
    barState.heightOffset = if (scrolled) limit else 0f
}

/**
 * 同上，给 `Modifier.verticalScroll` 的页面用：这类页面拿不到列表下标，只能看滚动偏移。
 */
internal fun ScrollBehavior.syncAfterScrollOffset(scrollState: ScrollState) {
    val barState = state
    val limit = barState.heightOffsetLimit
    if (!limit.isUsableTopBarLimit()) return
    val scrolled = scrollState.value > 0
    barState.contentOffset = if (scrolled) limit else 0f
    barState.heightOffset = if (scrolled) limit else 0f
}

/**
 * Material 3 版：按 [listState] 当前的真实位置，把大标题顶栏同步成「该收起」或「该展开」。
 *
 * `LargeFlexibleTopAppBar` + `exitUntilCollapsedScrollBehavior` 同样只接收嵌套滚动增量，
 * `scrollToItem` / `bringIntoView` 这类程序化滚动不会上报，必须手动对齐。
 */
internal fun MaterialTopAppBarScrollBehavior.syncAfterListScroll(listState: LazyListState) {
    val barState = state
    val limit = barState.heightOffsetLimit
    if (!limit.isUsableTopBarLimit()) return
    val scrolled = listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
    barState.contentOffset = if (scrolled) limit else 0f
    barState.heightOffset = if (scrolled) limit else 0f
}

/** Material 3 版：给 `Modifier.verticalScroll` 的页面按滚动偏移同步顶栏。 */
internal fun MaterialTopAppBarScrollBehavior.syncAfterScrollOffset(scrollState: ScrollState) {
    val barState = state
    val limit = barState.heightOffsetLimit
    if (!limit.isUsableTopBarLimit()) return
    val scrolled = scrollState.value > 0
    barState.contentOffset = if (scrolled) limit else 0f
    barState.heightOffset = if (scrolled) limit else 0f
}

/**
 * 立即把顶栏放回展开态（大标题）。
 *
 * 给「列表一定会回到顶部」的程序化滚动用：回顶这类操作列表从头到尾都在顶部，
 * 等滚动结束再读位置就太晚了，直接把栏放回去，视觉上跟列表一起复位。
 */
internal fun ScrollBehavior.expandTopBar() {
    state.heightOffset = 0f
    state.contentOffset = 0f
}

/**
 * 等一次程序化滚动真正结束，返回它是否真的滚动过。
 *
 * `bringIntoView` 是异步动画（请求发出后要等下一帧布局才开始滚动），所以不能写完就同步：
 * 必须等它启动、再等它停下，这时读到的位置才是落点。超时兜底，避免用户此时手动拖动
 * 或目标本来就在视野里导致协程一直挂着。
 */
internal suspend fun awaitProgrammaticScroll(isScrolling: () -> Boolean): Boolean {
    withFrameNanos { }
    val started = withTimeoutOrNull(FLOAT_WAIT_START_MS) {
        snapshotFlow { isScrolling() }.first { it }
    } != null
    if (started) {
        withTimeoutOrNull(FLOAT_WAIT_SETTLE_MS) {
            snapshotFlow { isScrolling() }.first { !it }
        }
    }
    return started
}

/** 动画滚动的启动等待上限：够覆盖 bringIntoView 的一帧延迟 + 组合时机。 */
private const val FLOAT_WAIT_START_MS = 600L

/** 滚动落定的等待上限：再长的滚动也不该拖住顶栏超过这个时间。 */
private const val FLOAT_WAIT_SETTLE_MS = 1_500L