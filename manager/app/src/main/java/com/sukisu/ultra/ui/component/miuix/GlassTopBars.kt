package com.sukisu.ultra.ui.component.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.ui.component.bottombar.LocalRailCenterObstructionStart
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.LocalEnableProgressiveBlur
import com.sukisu.ultra.ui.theme.LocalTopBarStyle
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 页面图层采样器：玻璃档下由 BlurredBar 提供。
 *
 * 官方 GlassTopAppBar 需要自己拿到页面的 backdrop 才能实时采样滚动中的内容；为 null 时
 * （模糊被关掉或设备不支持 RenderEffect）官方会退回实心底，不会出现透明穿帮。
 */
val LocalGlassBarBackdrop = compositionLocalOf<Backdrop?> { null }

/**
 * 顶栏图标底板：复用官方 GlassIconButton 的按钮材质、描边与阴影。
 *
 * 页面既有调用点在 navigationIcon / actions 槽里传的是 40dp 的普通 IconButton（一个槽可能有多颗），
 * 这里统一把玻璃底板撑到 44dp，并把槽内图标按 24dp->28dp 放大；多颗时仍由同一块底板包成长胶囊。
 */
@Composable
private fun GlassTopBarIconSurface(
    visibility: (() -> Float)? = null,
    content: @Composable () -> Unit,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    var contentSize by remember { mutableStateOf(IntSize.Zero) }
    val hasContent = contentSize.width > 0 && contentSize.height > 0
    // 底板轮廓：单颗是正圆，多颗挤在一块是长胶囊。fallback 必须按同一个轮廓裁，
    // 否则没有 backdrop（关模糊 / 转场降级）时会画成一块方角矩形。
    val buttonShape = remember { GlassShape(GlassTopAppBarDefaults.ButtonSize / 2) }
    // 资料底板在白底状态下是隐形的（alpha 0），官方 GlassIconButton 也是这样：
    // 只有顶栏滚起来（keepMaterial）才真的跑玻璃着色器，静止时直接用实底。
    // 一直跑玻璃的话，每次转场都会让每颗图标每帧采样整页 backdrop，纯浪费 GPU。
    val materialVisible by remember(visibility) {
        derivedStateOf { (visibility?.invoke() ?: 1f) > 0.01f }
    }
    Box(
        modifier = if (hasContent) {
            Modifier.sizeIn(
                minWidth = GlassTopAppBarDefaults.ButtonSize,
                minHeight = GlassTopAppBarDefaults.ButtonSize,
            )
        } else {
            Modifier
        },
        contentAlignment = Alignment.Center,
    ) {
        // 只让底板跟随「按钮背景随滚动淡入」开关，图标本身保持常亮。
        Box(
            modifier = Modifier
                .matchParentSize()
                .then(
                    if (visibility != null) {
                        Modifier.graphicsLayer { alpha = visibility().coerceIn(0f, 1f) }
                    } else {
                        Modifier
                    }
                )
                .then(
                    if (materialVisible) {
                        Modifier.glassPanel(
                            backdrop = LocalGlassBarBackdrop.current,
                            shape = buttonShape,
                            // 玻璃材质和光学风格都按当前主题取，深色下不会套浅色高光变成亮圆。
                            style = GlassDefaults.style(isDark),
                            material = GlassTopAppBarDefaults.buttonMaterial(),
                            stroke = GlassTopAppBarDefaults.buttonStroke(),
                            shading = false,
                            fallback = Modifier.clip(buttonShape).background(GlassTopAppBarDefaults.buttonFill()),
                        )
                    } else {
                        Modifier.clip(buttonShape).background(GlassTopAppBarDefaults.buttonFill())
                    }
                ),
        )
        Box(
            modifier = Modifier
                .onSizeChanged { contentSize = it }
                .graphicsLayer {
                    val scale = 28f / 24f
                    scaleX = scale
                    scaleY = scale
                },
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

/**
 * 玻璃档顶栏：画法与折叠动画全部交给官方 GlassTopAppBar。
 *
 * 项目侧只保留两件事：把导航/动作按钮套进与 GlassIconButton 相同的玻璃底板（页面里
 * 70 多处调用点传的是普通 IconButton，直接裸放会缺少底板），以及沿用页面原本的
 * bottomContent（搜索胶囊）。
 */
@Composable
fun GlassMiuixTopAppBar(
    title: String,
    modifier: Modifier = Modifier,
    largeTitle: String = title,
    subtitle: String = "",
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    scrollBehavior: ScrollBehavior? = null,
    defaultWindowInsetsPadding: Boolean = true,
    bottomContent: @Composable () -> Unit = {},
    expandable: Boolean = true,
) {
    val iconVisibility = rememberFloatingPillVisibility(scrollBehavior)

    GlassTopAppBar(
        title = title,
        modifier = modifier,
        expandable = expandable,
        progressiveBlur = true,
        backdrop = LocalGlassBarBackdrop.current,
        // 宽屏折叠侧栏的胶囊会压住页面左缘：把它的末端交给顶栏，居中标题据此收窄避让。
        centerObstructionStart = LocalRailCenterObstructionStart.current(),
        largeTitle = largeTitle,
        subtitle = subtitle,
        scrollBehavior = scrollBehavior,
        defaultWindowInsetsPadding = defaultWindowInsetsPadding,
        navigationIcon = {
            // 根页面没有返回图标时不能留下空白玻璃圆；有图标时由底板统一撑到 44dp。
            GlassTopBarIconSurface(iconVisibility) { navigationIcon() }
        },
        actions = {
            // actions 为空时不能画出空白的玻璃圆，只有真正有按钮时才让 Row 撑出底板。
            GlassTopBarIconSurface(iconVisibility) {
                Row(
                    // 多颗 action 共用一块长胶囊时，首尾两颗图标要留出与单颗按钮相同的
                    // 4dp 内边距；否则胶囊边缘会贴着图标，观感比单颗按钮局促。
                    modifier = Modifier.padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            }
        },
        bottomContent = bottomContent,
    )
}

/**
 * 玻璃顶栏是否走官方实现。
 *
 * 官方 GlassTopAppBar 自带「渐进式」玻璃带（贴边模糊、向内过渡到清晰）。用户关掉
 * 「模糊」总开关、「渐进式背景模糊」或设备没有 RuntimeShader 时，这里让页面退回原本的
 * 悬浮栏，由 BlurredBar 接着按开关画均匀磨砂或实底，保证两个开关都被遵守。
 */
@Composable
internal fun progressiveGlassTopBarEnabled(): Boolean =
    LocalTopBarStyle.current.isGlass &&
        LocalEnableBlur.current &&
        LocalEnableProgressiveBlur.current &&
        isRuntimeShaderSupported()
