package com.sukisu.ultra.ui.component.bottombar

import top.yukonga.miuix.kmp.theme.LocalContentColor as MiuixLocalContentColor
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import com.sukisu.ultra.ui.theme.LocalEnableFloatingBottomBarBlur
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.component.FloatingBottomBarItem
import com.sukisu.ultra.ui.component.FloatingBottomBar
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.gestures.detectTapGestures
import android.os.Build
import com.sukisu.ultra.ui.component.RevealAnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.Natives
import com.sukisu.ultra.ui.LocalMainPagerState
import com.sukisu.ultra.ui.theme.backgroundAwareColor
import com.sukisu.ultra.ui.util.CustomTextKey
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.util.rememberUniformBarBlurModifier

@Composable
fun BottomBarMaterial(
    backdrop: Backdrop,
    navigationBadge: NavigationBadgeState,
    modifier: Modifier = Modifier,
) {
    val fullFeatured = Natives.isFullFeatured()
    if (!fullFeatured) return

    val mainPagerState = LocalMainPagerState.current
    val bottomBarIcons = rememberBottomBarIconPaths()
    // M3 悬浮底栏不参与模糊：整条底栏保持均匀实色，避免沿着屏幕底部出现
    // 上清下糊的接缝。模糊开关仍只作用于顶栏。

    val items = listOf(
        MaterialNavItem(CustomTextKey.PAGE_HOME, Icons.Filled.Home, Icons.Outlined.Home, bottomBarIcons["home"]),
        MaterialNavItem(CustomTextKey.PAGE_SUPERUSER, Icons.Filled.Shield, Icons.Outlined.Shield, bottomBarIcons["superuser"]),
        MaterialNavItem(CustomTextKey.PAGE_MODULES, Icons.Filled.Extension, Icons.Outlined.Extension, bottomBarIcons["module"]),
        MaterialNavItem(CustomTextKey.PAGE_SETTINGS, Icons.Filled.Settings, Icons.Outlined.Settings, bottomBarIcons["setting"])
    )

    if (LocalEnableFloatingBottomBarBlur.current && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        LiquidBottomBarMaterial(
            backdrop = backdrop,
            items = items,
            navigationBadge = navigationBadge,
            modifier = modifier,
        )
        return
    }

    // Pages already reserve bottomInnerPadding, so the pill floats over scrolled content.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.systemBars.union(WindowInsets.displayCutout).only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                )
            )
            .padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        val pillColor = backgroundAwareColor(MaterialTheme.colorScheme.surfaceContainerHighest)
        Surface(
            modifier = Modifier.widthIn(max = 480.dp),
            shape = CircleShape,
            color = pillColor,
            shadowElevation = 6.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .padding(horizontal = 8.dp)
                    .selectableGroup(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEachIndexed { index, item ->
                    val selected = mainPagerState.selectedPage == index
                    FloatingNavItem(
                        selected = selected,
                        label = customText(item.label),
                        icon = if (selected) item.selectedIcon else item.unselectedIcon,
                        iconPath = item.iconPath,
                        badge = badgeFor(index, navigationBadge),
                        progressiveBlur = false,
                        onClick = {
                            if (!selected) {
                                mainPagerState.animateToPage(index)
                            }
                        },
                    )
                }
            }
        }
    }
}

// Liquid glass variant: reuses the Miuix FloatingBottomBar (lens, highlight, draggable indicator)
// with Material colors.
@Composable
private fun LiquidBottomBarMaterial(
    backdrop: Backdrop,
    items: List<MaterialNavItem>,
    navigationBadge: NavigationBadgeState,
    modifier: Modifier,
) {
    val mainPagerState = LocalMainPagerState.current
    val bottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        .let { inset -> if (inset != 0.dp) 8.dp + inset else 28.dp }

    FloatingBottomBar(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures { }
            }
            .padding(start = 28.dp, end = 28.dp, bottom = bottomPadding),
        selectedIndex = mainPagerState.selectedPage,
        onSelected = { mainPagerState.animateToPage(it) },
        backdrop = backdrop,
        tabsCount = items.size,
        isBlurEnabled = false,
        progressiveBlur = false,
        progressiveBlurEffect = false,
        accentColor = MaterialTheme.colorScheme.primary,
        tabContentColor = MaterialTheme.colorScheme.onSurface,
        surfaceContainer = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) { activateTab ->
        items.forEachIndexed { index, item ->
            val selected = mainPagerState.selectedPage == index
            FloatingBottomBarItem(
                selected = selected,
                onClick = { activateTab(index) },
                modifier = Modifier.defaultMinSize(minWidth = 76.dp)
            ) {
                // The bar recolors its indicator copy through the Miuix content color; forward it to Material.
                CompositionLocalProvider(LocalContentColor provides MiuixLocalContentColor.current) {
                    NavigationIconWithBadge(
                        icon = if (selected) item.selectedIcon else item.unselectedIcon,
                        iconPath = item.iconPath,
                        contentDescription = customText(item.label),
                        badge = badgeFor(index, navigationBadge),
                    )
                    Text(
                        text = customText(item.label),
                        fontSize = 11.sp,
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

private data class MaterialNavItem(
    val label: CustomTextKey,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val iconPath: String?,
)

@Composable
private fun FloatingNavItem(
    selected: Boolean,
    label: String,
    icon: ImageVector,
    iconPath: String?,
    badge: NavBadge?,
    progressiveBlur: Boolean = false,
    onClick: () -> Unit,
) {
    // With the progressive pill the unselected items must not paint an opaque capsule, otherwise
    // they would punch solid holes through the blur.
    val containerColor by animateColorAsState(
        targetValue = when {
            selected -> MaterialTheme.colorScheme.primary
            progressiveBlur -> Color.Transparent
            else -> MaterialTheme.colorScheme.surfaceContainerHighest
        },
        label = "nav_item_container"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "nav_item_content"
    )

    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Row(
            modifier = Modifier
                .height(48.dp)
                .clip(CircleShape)
                .background(containerColor)
                .selectable(selected = selected, onClick = onClick, role = Role.Tab)
                .animateContentSize()
                .padding(horizontal = if (selected) 16.dp else 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NavigationIconWithBadge(
                icon = icon,
                iconPath = iconPath,
                contentDescription = if (selected) null else label,
                badge = badge,
            )
            RevealAnimatedVisibility(
                visible = selected,
                enter = fadeIn() + expandHorizontally(),
                exit = fadeOut() + shrinkHorizontally(),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun NavigationIconWithBadge(
    icon: ImageVector,
    contentDescription: String?,
    badge: NavBadge?,
    iconPath: String? = null,
) {
    if (badge != null) {
        BadgedBox(
            badge = {
                when (badge.tone) {
                    BadgeTone.Alert -> Badge {
                        Text(badge.count.toString())
                    }

                    BadgeTone.Accent -> Badge(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        Text(badge.count.toString())
                    }
                }
            }
        ) {
            BottomBarIconContent(
                icon = icon,
                iconPath = iconPath,
                contentDescription = contentDescription,
                tint = LocalContentColor.current,
            )
        }
    } else {
        BottomBarIconContent(
            icon = icon,
            iconPath = iconPath,
            contentDescription = contentDescription,
            tint = LocalContentColor.current,
        )
    }
}
