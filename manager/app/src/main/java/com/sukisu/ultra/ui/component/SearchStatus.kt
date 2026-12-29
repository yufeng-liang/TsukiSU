package com.sukisu.ultra.ui.component

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import top.yukonga.miuix.kmp.glass.glassSearchBarTransition
import top.yukonga.miuix.kmp.glass.rememberGlassSearchBarAlpha
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import com.sukisu.ultra.ui.theme.LocalTopBarStyle

@Stable
data class SearchStatus(
    val label: String,
    val searchText: String = "",
    val current: Status = Status.COLLAPSED,
    val offsetY: Dp = 0.dp,
    val resultStatus: ResultStatus = ResultStatus.DEFAULT
) {
    fun isExpand() = current == Status.EXPANDED
    fun isCollapsed() = current == Status.COLLAPSED
    fun shouldExpand() = current == Status.EXPANDED || current == Status.EXPANDING
    fun shouldCollapsed() = current == Status.COLLAPSED || current == Status.COLLAPSING
    fun isAnimatingExpand() = current == Status.EXPANDING

    fun onAnimationComplete(): SearchStatus {
        return when (current) {
            Status.EXPANDING -> copy(current = Status.EXPANDED)
            Status.COLLAPSING -> copy(searchText = "", current = Status.COLLAPSED)
            else -> this
        }
    }

    @Composable
    fun TopAppBarAnim(
        modifier: Modifier = Modifier,
        visible: Boolean = shouldCollapsed(),
        backgroundColor: Color = Color.Transparent,
        content: @Composable () -> Unit
    ) {
        val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
        val topBarStyle = LocalTopBarStyle.current
        val bg = if (topBarStyle.isFloating || hasCustomBackground) {
            Color.Transparent
        } else {
            backgroundColor
        }
        // 官方 GlassSearchOverlay 在进入/退出搜索时，会把顶栏动作区做 400ms 缩放 +
        // 150ms/120ms 模糊和透明度过渡。这里按同样参数驱动页面顶栏，避免 App 搜索栏
        // 返回时只有搜索层在动、底下的顶栏瞬间跳回。
        val searchExpanded = shouldExpand()
        val searchBarAlpha = rememberGlassSearchBarAlpha(searchExpanded)
        // 非玻璃档沿用官方同一套 150ms 透明度曲线：搜索展开/收起时顶栏（连同假搜索条）
        // 必须淡入淡出，而不是收起一开始就直接出现、收尾再整块跳回来。
        val topBarAlpha by animateFloatAsState(
            targetValue = if (visible) 1f else 0f,
            animationSpec = tween(
                durationMillis = 150,
                easing = if (visible) {
                    CubicBezierEasing(0.26f, 0f, 0.6f, 0.2f)
                } else {
                    CubicBezierEasing(0f, 0f, 0.67f, 1f)
                },
            ),
            label = "SearchTopAppBarAlpha",
        )
        Box(modifier = modifier) {
            if (bg != Color.Transparent) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(bg)
                )
            }
            Box(
                modifier = if (topBarStyle.isGlass) {
                    Modifier.glassSearchBarTransition(
                        expanded = searchExpanded,
                        barAlpha = { searchBarAlpha.value },
                    )
                } else {
                    Modifier.graphicsLayer { alpha = topBarAlpha }
                }
            ) { content() }
        }
    }

    enum class Status { EXPANDED, EXPANDING, COLLAPSED, COLLAPSING }
    enum class ResultStatus { DEFAULT, EMPTY, LOAD, SHOW }
}
