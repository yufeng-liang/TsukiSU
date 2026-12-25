package com.sukisu.ultra.ui.util

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.material.LocalListItemShapes
import com.sukisu.ultra.ui.theme.backgroundAwareColor
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.transition.NavTransition
import top.yukonga.miuix.kmp.nav.transition.NavTransitionCorners
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 一镜到底（共享元素展开转场）启用标记。
 *
 * 只在「转场风格」选到 [NavTransitionStyle.ONE_SHOT] 且当前页面不透明（没有自定义背景）时为 true；
 * [NavTransitionStyle.MIUIX] / [NavTransitionStyle.AOSP] 下为 false，卡片/弹窗/玻璃等全部走原样式，
 * 不会把一镜到底叠加到另外两种风格上。
 *
 * 与 SharedViewDemo/SharedViewKit 的「源组件 → 目标页整页展开、返回时缩回源组件」同一套语义：
 * - 源卡片用 [oneShotSource] 绑定目标路由，记录它在窗口里的实时位置 / 颜色 / 圆角；
 * - 目标页在 `entry(transition = ...)` 上挂 [rememberOneShotNavTransition]，从源矩形展开到全屏；
 * - 返回（含系统预测性返回手势）时按源组件当前实时位置收回，松手取消回弹、提交后完成 pop；
 *   源已滚出/不可见时由库回落为居中缩放淡出；
 * - 目标页背景必须是不透明且与 `containerColor` 一致的页面底色，否则库会退回到默认 MIUIX 转场。
 *
 * 未启用一镜到底（MIUIX / AOSP 风格，或自定义背景导致的降级）时 [oneShotSource] 直接返回原
 * Modifier，不产生任何节点开销。
 */
val LocalOneShotTransitionEnabled = compositionLocalOf { false }

/** 目标页容器色：与 Material `ExpressiveScaffold` / Miuix `AppScaffold` 的默认 page 底色保持一致。 */
@Composable
fun oneShotPageContainerColor(): Color = when (LocalUiMode.current) {
    UiMode.Miuix -> MiuixTheme.colorScheme.surface
    UiMode.Material -> MaterialTheme.colorScheme.surfaceContainer
}

/**
 * 每个页面级 entry（以及风格为一镜到底时的全局 NavDisplay）拿一个 Expansion 转场实例：
 * 挂了 [oneShotSource] 的路由从源矩形展开，其余路由回落到全局基础转场 / MiuixDefault。
 * 未启用（MIUIX / AOSP 或自定义背景）时返回 null，entry 自动继承基础转场。
 */
@Composable
fun rememberOneShotNavTransition(enabled: Boolean): NavTransition? {
    val containerColor = oneShotPageContainerColor()
    return remember(enabled, containerColor) {
        if (enabled) {
            NavTransitions.expansion(containerColor = containerColor, cornerRadius = 28.dp)
        } else {
            null
        }
    }
}

/**
 * 给圆角卡片类源组件绑定一镜到底。
 *
 * 必须放在外层 padding 之后、组件自身 surface/clip 之前；[containerColor] 与
 * [cornerRadius] 要填卡片实际的底色与圆角，锚点才和静止态严丝合缝。
 */
@Composable
fun Modifier.oneShotSource(
    route: NavKey?,
    containerColor: Color,
    cornerRadius: Dp,
    sourceKey: String? = null,
): Modifier {
    if (route == null || !LocalOneShotTransitionEnabled.current) return this
    return navTransitionSource(
        route = route,
        containerColor = containerColor,
        cornerRadius = cornerRadius,
        corners = NavTransitionCorners(cornerRadius),
        sourceKey = sourceKey,
    )
}

/**
 * Material 分段列表项（设置 / 主题页的 SegmentedListItem 入口行）的一镜到底源绑定。
 *
 * SegmentedListItem 的底色为 backgroundAwareColor(surfaceBright)，形状由外层 SegmentedColumn / SegmentedItem
 * 通过 [LocalListItemShapes] 给出（首段 / 中间段 / 末段圆角不同），这里直接复用同一形状，
 * 锚点轮廓才能和静止态的分段卡片严丝合缝。
 */
@Composable
fun Modifier.listItemOneShotSource(
    route: NavKey?,
    sourceKey: String? = null,
): Modifier {
    if (route == null || !LocalOneShotTransitionEnabled.current) return this
    val shape = LocalListItemShapes.current?.shape ?: MaterialTheme.shapes.large
    return oneShotSource(
        route = route,
        containerColor = backgroundAwareColor(MaterialTheme.colorScheme.surfaceBright),
        shape = shape,
        sourceKey = sourceKey,
    )
}

/** 与 [oneShotSource] 相同，但用组件自身的 [Shape]（Material 卡片/分段列表项）描述轮廓。 */
@Composable
fun Modifier.oneShotSource(
    route: NavKey?,
    containerColor: Color,
    shape: Shape,
    sourceKey: String? = null,
): Modifier {
    if (route == null || !LocalOneShotTransitionEnabled.current) return this
    return navTransitionSource(
        route = route,
        containerColor = containerColor,
        shape = shape,
        sourceKey = sourceKey,
    )
}