package com.sukisu.ultra.ui.component.bottombar

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cottage
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.ultra.Natives
import com.sukisu.ultra.ui.LocalMainPagerState
import com.sukisu.ultra.ui.component.FloatingBottomBar
import com.sukisu.ultra.ui.component.FloatingBottomBarItem
import com.sukisu.ultra.ui.theme.LocalEnableFloatingBottomBar
import com.sukisu.ultra.ui.theme.LocalEnableFloatingBottomBarBlur
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.LocalEnableProgressiveBlur
import com.sukisu.ultra.ui.util.CustomTextKey
import com.sukisu.ultra.ui.util.customText
import top.yukonga.miuix.kmp.basic.Badge
import top.yukonga.miuix.kmp.basic.BadgedBox
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.LocalContentColor as MiuixLocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.sukisu.ultra.ui.util.stableNavigationBars
import java.io.File

@Composable
fun BottomBarMiuix(
    backdrop: Backdrop?,
    navigationBadge: NavigationBadgeState,
    modifier: Modifier,
) {
    val fullFeatured = Natives.isFullFeatured()
    if (!fullFeatured) return

    val mainState = LocalMainPagerState.current
    val enableFloatingBottomBar = LocalEnableFloatingBottomBar.current
    val enableFloatingBottomBarBlur = LocalEnableFloatingBottomBarBlur.current
    val blurEnabled = LocalEnableBlur.current
    // 「模糊」总开关优先：关掉后底栏也不画渐进带。
    val progressiveBlur = LocalEnableBlur.current &&
        LocalEnableProgressiveBlur.current &&
        isRuntimeShaderSupported()
    // 液态玻璃关闭时，模糊开/关都改用官方 GlassNavigationBar：
    // 模糊开启时使用均匀玻璃；模糊关闭时 backdrop 传 null，由官方组件回退实色。
    // 不沿用自研栏的渐进模糊/拖动镜头/色差/重力高光。
    val useGlassNavigationBar = enableFloatingBottomBar && !enableFloatingBottomBarBlur

    val bottomBarIcons = rememberBottomBarIconPaths()
    val bottomBarLabels = BottomBarDestination.entries.map { destination -> customText(destination.textKey) }
    val items = remember(bottomBarIcons, bottomBarLabels) {
        BottomBarDestination.entries.mapIndexed { index, destination ->
            Triple(
                destination,
                bottomBarLabels[index],
                bottomBarIcons[destination.key],
            )
        }
    }
    // 采样源已由 MainScreen 按「应用背景 + 当前页整页层」叠好传进来：底栏直接复用它，
    // 不再让 pager 外层单独录一层全屏内容。
    val glassBackdrop = backdrop
    // 「模糊」开关关掉（或页面还没登记采样层）时兜底用的空层：没有节点往它录内容，
    // 采样结果为空，玻璃组件自动退回不透明底，避免给 FloatingBottomBar 传 null。
    val emptyBackdrop = rememberLayerBackdrop()
    // The bar sits in its own bottom slot, so a tap that misses a destination must not reach the
    // page behind it.
    val guardedModifier = modifier.pointerInput(Unit) {
        detectTapGestures { }
    }
    if (!enableFloatingBottomBar) {
        // Docked: a single glass capsule, centred and capped, with the page scrolling under it.
        // 「模糊」总开关仍然优先：关掉后 backdrop 传 null，胶囊回退到不透明底色。
        // 默认的内置向量图标走官方 GlassNavigationBar（胶囊、拖拽镜头、指示器弹簧随 Miuix 演进）；
        // 只有用户给某个 tab 配了自定义图标图片时才保留 GlassDockMiuix（官方 item.icon 只接受 ImageVector）。
        val hasCustomIcons = remember(items) {
            items.any { (_, _, iconPath) ->
                iconPath?.takeIf { it.isNotBlank() }?.let(::File)?.isFile == true
            }
        }
        val dockBackdrop = glassBackdrop?.takeIf { blurEnabled && isRuntimeShaderSupported() }
        if (hasCustomIcons) {
            GlassDockMiuix(
                items = items.mapIndexed { index, (destination, label, iconPath) ->
                    GlassDockItem(
                        icon = destination.icon,
                        iconPath = iconPath,
                        label = label,
                        contentDescription = label,
                        badge = navigationBadgeFor(index, navigationBadge),
                    )
                },
                selectedIndex = mainState.selectedPage,
                onSelect = { mainState.animateToPage(it) },
                backdrop = dockBackdrop,
                modifier = guardedModifier
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 400.dp),
            )
        } else {
            GlassNavigationBar(
                items = items.mapIndexed { index, (destination, label, _) ->
                    GlassNavigationItem(
                        icon = destination.icon,
                        label = label,
                        contentDescription = label,
                        badge = navigationBadgeFor(index, navigationBadge),
                    )
                },
                selectedIndex = mainState.selectedPage,
                onSelect = { mainState.animateToPage(it) },
                backdrop = dockBackdrop,
                modifier = guardedModifier
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 400.dp),
                selectedColor = MiuixTheme.colorScheme.primary,
            )
        }
    } else if (useGlassNavigationBar) {
        val glassNavigationItems = items.mapIndexed { index, (destination, label, _) ->
            GlassNavigationItem(
                icon = destination.icon,
                label = label,
                contentDescription = label,
                badge = navigationBadgeFor(index, navigationBadge),
            )
        }
        GlassNavigationBar(
            items = glassNavigationItems,
            selectedIndex = mainState.selectedPage,
            onSelect = { mainState.animateToPage(it) },
            backdrop = if (blurEnabled) glassBackdrop else null,
            modifier = modifier.padding(horizontal = 28.dp),
            selectedColor = MiuixTheme.colorScheme.primary,
            capsuleMaxWidth = 400.dp,
        )
    } else {
        val bottomPadding = WindowInsets.stableNavigationBars.asPaddingValues().calculateBottomPadding()
            .let { inset -> if (inset != 0.dp) 8.dp + inset else 28.dp }
        FloatingBottomBar(
            modifier = modifier
                .pointerInput(Unit) {
                    detectTapGestures { }
                }
                .padding(start = 28.dp, end = 28.dp, bottom = bottomPadding),
            selectedIndex = mainState.selectedPage,
            onSelected = { mainState.animateToPage(it) },
            backdrop = glassBackdrop ?: emptyBackdrop,
            tabsCount = items.size,
            // 模糊总开关关闭或采样层还没就绪时走实底，不能让空图层把胶囊画成透明。
            isBlurEnabled = blurEnabled && enableFloatingBottomBarBlur && glassBackdrop != null,
            progressiveBlur = progressiveBlur && glassBackdrop != null,
        ) { activateTab ->
            items.forEachIndexed { index, (destination, label, iconPath) ->
                FloatingBottomBarItem(
                    selected = mainState.selectedPage == index,
                    onClick = {
                        activateTab(index)
                    },
                    modifier = Modifier.defaultMinSize(minWidth = 76.dp)
                ) {
                    // Icon and label take LocalContentColor so the FloatingBottomBar backdrop copy
                    // can recolor them to the accent tone inside the indicator pill.
                    val badge = navigationBadgeFor(index, navigationBadge, floating = true)
                    val icon: @Composable () -> Unit = {
                        BottomBarIconContent(
                            icon = destination.icon,
                            iconPath = iconPath,
                            contentDescription = label,
                            tint = MiuixLocalContentColor.current,
                        )
                    }
                    if (badge != null) {
                        BadgedBox(badge = { badge() }) { icon() }
                    } else {
                        icon()
                    }
                    Text(
                        text = label,
                        style = MiuixTheme.textStyles.footnote2,
                        lineHeight = 14.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

enum class BottomBarDestination(
    val textKey: CustomTextKey,
    val icon: ImageVector,
    val key: String,
) {
    Home(CustomTextKey.PAGE_HOME, Icons.Rounded.Cottage, "home"),
    SuperUser(CustomTextKey.PAGE_SUPERUSER, Icons.Rounded.Security, "superuser"),
    Module(CustomTextKey.PAGE_MODULES, Icons.Rounded.Extension, "module"),
    Setting(CustomTextKey.PAGE_SETTINGS, Icons.Rounded.Settings, "setting")
}

internal fun navigationBadgeFor(
    index: Int,
    state: NavigationBadgeState,
    floating: Boolean = false,
): (@Composable () -> Unit)? {
    val badge = badgeFor(index, state) ?: return null
    return when (badge.tone) {
        BadgeTone.Alert -> {
            {
                Badge {
                    Text(badge.count.toString())
                }
            }
        }

        BadgeTone.Accent -> {
            {
                Badge(
                    containerColor = if (floating) MiuixTheme.colorScheme.primaryContainer else MiuixTheme.colorScheme.primary,
                    contentColor = if (floating) MiuixTheme.colorScheme.onPrimaryContainer else MiuixTheme.colorScheme.onPrimary,
                ) {
                    Text(badge.count.toString())
                }
            }
        }
    }
}
