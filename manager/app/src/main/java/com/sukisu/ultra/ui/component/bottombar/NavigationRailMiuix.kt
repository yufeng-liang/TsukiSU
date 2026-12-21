package com.sukisu.ultra.ui.component.bottombar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.sukisu.ultra.Natives
import com.sukisu.ultra.R
import com.sukisu.ultra.data.repository.SettingsRepositoryImpl
import com.sukisu.ultra.ui.LocalMainPagerState
import com.sukisu.ultra.ui.theme.backgroundAwareColor
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.util.isGlassSampleReady
import top.yukonga.miuix.kmp.basic.NavigationRail
import top.yukonga.miuix.kmp.basic.NavigationRailItem
import top.yukonga.miuix.kmp.basic.NavigationRailValue
import top.yukonga.miuix.kmp.basic.rememberNavigationRailState
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassNavigationRail
import top.yukonga.miuix.kmp.glass.GlassNavigationRailState
import top.yukonga.miuix.kmp.glass.rememberGlassNavigationRailState
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun NavigationRailMiuix(
    navigationBadge: NavigationBadgeState,
    modifier: Modifier = Modifier,
) {
    val fullFeatured = Natives.isFullFeatured()
    if (!fullFeatured) return

    val mainState = LocalMainPagerState.current

    val items = BottomBarDestination.entries.map { destination ->
        Pair(customText(destination.textKey), destination.icon)
    }
    val settingsRepo = remember { SettingsRepositoryImpl() }
    val state = rememberNavigationRailState(
        initialValue = if (settingsRepo.navigationRailExpanded) {
            NavigationRailValue.Expanded
        } else {
            NavigationRailValue.Collapsed
        },
    )
    LaunchedEffect(state.currentValue) {
        settingsRepo.navigationRailExpanded = state.isExpanded
    }

    NavigationRail(
        modifier = modifier,
        state = state,
        color = backgroundAwareColor(MiuixTheme.colorScheme.surface),
        expandContentDescription = stringResource(R.string.nav_rail_expand),
        collapseContentDescription = stringResource(R.string.nav_rail_collapse),
    ) {
        items.forEachIndexed { index, (label, icon) ->
            NavigationRailItem(
                selected = mainState.selectedPage == index,
                onClick = {
                    mainState.animateToPage(index)
                },
                icon = icon,
                label = label,
                badge = navigationBadgeFor(index, navigationBadge),
            )
        }
    }
}

/**
 * 折叠态侧栏「胶囊末端」的横坐标，供顶栏收窄居中标题用。
 *
 * 侧栏收起时那条玻璃胶囊会压在页面左缘上，居中大标题可能被它盖住；侧栏把末端位置
 * 公布出来，顶栏据此收窄标题，而不是让标题钻到胶囊下面（对应上游 1669b9933）。
 */
internal val LocalRailCenterObstructionStart = compositionLocalOf<() -> Dp> { { Dp.Unspecified } }

/**
 * 记住官方玻璃侧栏的展开状态，并在展开/收起变化时写回设置。
 */
@Composable
fun rememberGlassNavigationRailMiuixState(): GlassNavigationRailState {
    val settingsRepo = remember { SettingsRepositoryImpl() }
    val state = rememberGlassNavigationRailState(
        initialExpanded = settingsRepo.navigationRailExpanded,
    )
    LaunchedEffect(state.expanded) {
        settingsRepo.navigationRailExpanded = state.expanded
    }
    return state
}

/**
 * Miuix 宽屏下的官方 GlassNavigationRail 侧栏。
 *
 * 面板是浮层：调用方应把它放在记录 backdrop 的 pager 子树之外，并通过 [state] 的
 * progress 在 layout/draw 阶段让页面避让，避免每帧动画触发组合重组。
 */
@Composable
fun GlassNavigationRailMiuix(
    navigationBadge: NavigationBadgeState,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    state: GlassNavigationRailState = rememberGlassNavigationRailMiuixState(),
) {
    val fullFeatured = Natives.isFullFeatured()
    if (!fullFeatured) return

    val mainState = LocalMainPagerState.current
    val glassNavigationItems = BottomBarDestination.entries.mapIndexed { index, destination ->
        val label = customText(destination.textKey)
        GlassNavigationItem(
            icon = destination.icon,
            label = label,
            contentDescription = label,
            badge = navigationBadgeFor(index, navigationBadge),
        )
    }

    GlassNavigationRail(
        items = glassNavigationItems,
        selectedIndex = mainState.selectedPage,
        onSelect = { mainState.animateToPage(it) },
        // 首帧/录屏层尚未 attach 时坐标为 null，传给 null 让官方组件回退实底，避免透明。
        backdrop = backdrop?.takeIf { it.isGlassSampleReady() },
        modifier = modifier,
        state = state,
        selectedColor = MiuixTheme.colorScheme.primary,
        expandContentDescription = stringResource(R.string.nav_rail_expand),
        collapseContentDescription = stringResource(R.string.nav_rail_collapse),
    )
}
