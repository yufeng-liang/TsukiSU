package com.sukisu.ultra.ui.component.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.ui.theme.LocalTopBarPillFade
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.IconButtonDefaults
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 标记当前组合是否位于项目封装的玻璃顶栏 [GlassMiuixTopAppBar] 的槽位里。
 * 顶栏槽位里的 [TopBarIconButton] 据此选用官方 GlassIconButton。
 */
internal val LocalInGlassTopBar = compositionLocalOf { false }

/**
 * 玻璃顶栏右上角弹出菜单的锚点。
 *
 * 官方 GlassIconButton 必须自己拿到 [glassPopupAnchor] 修饰符才能在内部把按钮底板材质登记到
 * 锚点上；如果锚点挂在按钮外层的 Box 上，收起动画就没有按钮底板信息，会按菜单面板的描边
 * 回弹成一颗带边框的「按钮」。这里由外层菜单把锚点传进来，按钮负责把修饰符挂到
 * GlassIconButton 自身上，和官方 demo 的写法保持一致。
 */
internal val LocalTopBarPopupAnchor = compositionLocalOf<GlassPopupAnchor?> { null }

/**
 * 顶栏图标按钮：玻璃顶栏槽位里用官方 [GlassIconButton]（自动继承顶栏的采样源、材质、
 * 描边、阴影，以及滚动淡入和搜索切换时的缩放/模糊动效）；其他样式用官方 Miuix [IconButton]。
 *
 * 尺寸与官方 demo 对齐：玻璃顶栏按钮容器 44dp、图标 28dp；标准顶栏按钮容器 40dp、图标 24dp。
 * 玻璃档的图标放大通过局部缩放 Density 完成，调用方按标准 24dp 写图标即可，无需各自判断主题。
 */
@Composable
fun TopBarIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    holdDownState: Boolean = false,
    minWidth: Dp = IconButtonDefaults.MinWidth,
    minHeight: Dp = IconButtonDefaults.MinHeight,
    content: @Composable () -> Unit,
) {
    val popupAnchor = LocalTopBarPopupAnchor.current
    val anchorModifier = if (popupAnchor != null) {
        Modifier.glassPopupAnchor(
            anchor = popupAnchor,
            cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
            floating = true,
        )
    } else {
        Modifier
    }
    val anchoredContent: @Composable () -> Unit = {
        if (popupAnchor != null) {
            Box(Modifier.glassPopupAnchorContent(popupAnchor)) {
                content()
            }
        } else {
            content()
        }
    }
    if (LocalInGlassTopBar.current) {
        val glassContent: @Composable () -> Unit = {
            ScaledGlassTopBarContent(anchoredContent)
        }
        if (LocalTopBarPillFade.current && enabled) {
            GlassIconButton(
                onClick = onClick,
                modifier = modifier.then(anchorModifier),
                content = glassContent,
            )
        } else {
            // 官方 GlassIconButton 的底板显隐跟随顶栏滚动进度，没有强制常显的参数，也没有
            // enabled 参数；用户关掉「顶栏按钮背景随滚动淡入」或按钮禁用时，仍然使用官方
            // GlassIconButton（由它把按钮材质登记到弹出菜单锚点），再用 surfaceAlpha = 0
            // 隐藏官方底板，改由内容里的常显面板画同款材质；禁用态额外拦掉点击事件。
            GlassTopBarIconButtonAlwaysVisible(
                onClick = onClick,
                modifier = modifier,
                anchorModifier = anchorModifier,
                enabled = enabled,
                content = glassContent,
            )
        }
    } else {
        IconButton(
            onClick = onClick,
            modifier = modifier.then(anchorModifier),
            enabled = enabled,
            holdDownState = holdDownState,
            minWidth = minWidth,
            minHeight = minHeight,
        ) {
            anchoredContent()
        }
    }
}

/**
 * 玻璃弹出菜单收起动画使用的纯图标副本（官方 demo 的 anchorContent 只放 28dp 图标，
 * 不放整颗带底板的按钮，否则回弹途中会多画一层按钮边框）。
 */
@Composable
fun GlassPopupAnchorIcon(
    painter: Painter,
    contentDescription: String?,
    tint: Color = MiuixTheme.colorScheme.onSurface,
) {
    Icon(
        painter = painter,
        contentDescription = contentDescription,
        tint = tint,
        modifier = Modifier.size(GLASS_TOP_BAR_ICON_SIZE),
    )
}

/** 记录当前玻璃顶栏内容已按 28/24 放大的倍率，便于头像等固定尺寸内容反向抵消。 */
private val LocalGlassTopBarContentScale = compositionLocalOf { 1f }

/** 把玻璃顶栏里的 24dp 图标按 28/24 放大到官方 demo 的 28dp，矢量仍按目标像素绘制。 */
@Composable
private fun ScaledGlassTopBarContent(
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val scale = GLASS_TOP_BAR_ICON_SIZE.value / STANDARD_TOP_BAR_ICON_SIZE.value
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = density.density * scale,
            fontScale = density.fontScale,
        ),
        LocalGlassTopBarContentScale provides LocalGlassTopBarContentScale.current * scale,
        content = content,
    )
}

/**
 * 在已放大的玻璃顶栏内容里反向抵消缩放，让头像等本来就是 28dp 的内容保持真实尺寸；
 * 不在玻璃顶栏里时原样输出。
 */
@Composable
internal fun GlassTopBarUnscaledContent(
    content: @Composable () -> Unit,
) {
    val scale = LocalGlassTopBarContentScale.current
    if (scale == 1f) {
        content()
        return
    }
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = density.density / scale,
            fontScale = density.fontScale,
        ),
        LocalGlassTopBarContentScale provides 1f,
        content = content,
    )
}

private val GLASS_TOP_BAR_ICON_SIZE = 28.dp
private val STANDARD_TOP_BAR_ICON_SIZE = 24.dp

/**
 * 常显玻璃底板：复用官方 GlassTopAppBar 的按钮材质与描边（仅用于「关闭滚动淡入」或禁用态）。
 *
 * 真正负责点击、按压反馈和锚点登记的是内层官方 [GlassIconButton]；它的底板用
 * surfaceAlpha = 0 隐藏，避免滚动后叠画第二层底板，常显视觉由内容里的 glassPanel 提供。
 */
@Composable
private fun GlassTopBarIconButtonAlwaysVisible(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    anchorModifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val buttonShape = remember { GlassShape(GlassTopAppBarDefaults.ButtonSize / 2) }
    val disabledTouchModifier = if (enabled) {
        Modifier
    } else {
        Modifier
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                }
            }
            .semantics { disabled() }
    }
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.size(GlassTopAppBarDefaults.ButtonSize),
            contentAlignment = Alignment.Center,
        ) {
            // 底板画在官方按钮下方，避免盖住官方按钮的按压反馈；尺寸与按钮 44dp 一致。
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .glassPanel(
                        backdrop = LocalGlassBarBackdrop.current,
                        shape = buttonShape,
                        style = GlassDefaults.style(isDark),
                        material = GlassTopAppBarDefaults.buttonMaterial(),
                        stroke = GlassTopAppBarDefaults.buttonStroke(),
                        shading = false,
                        fallback = Modifier.clip(buttonShape).background(GlassTopAppBarDefaults.buttonFill()),
                    ),
            )
            GlassIconButton(
                onClick = { if (enabled) onClick() },
                modifier = anchorModifier.then(disabledTouchModifier),
                surfaceAlpha = 0f,
                content = content,
            )
        }
    }
}