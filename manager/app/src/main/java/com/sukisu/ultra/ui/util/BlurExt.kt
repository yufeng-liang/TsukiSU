package com.sukisu.ultra.ui.util

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import com.sukisu.ultra.ui.component.liquid.CombinedBackdrop
import com.sukisu.ultra.ui.component.liquid.rememberCombinedBackdrop
import com.sukisu.ultra.ui.component.miuix.LocalGlassBarBackdrop
import com.sukisu.ultra.ui.component.miuix.progressiveGlassTopBarEnabled
import com.sukisu.ultra.ui.component.miuix.registerGlassBackdrop
import com.sukisu.ultra.ui.theme.LocalAppBackgroundBackdrop
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalCardBackgroundAlpha
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.LocalEnableProgressiveBlur
import androidx.compose.ui.graphics.graphicsLayer
import com.sukisu.ultra.ui.theme.LocalDynamicWallpaperFrameBackdrop
import com.sukisu.ultra.ui.theme.LocalTopBarBandProgress
import com.sukisu.ultra.ui.theme.LocalTopBarStyle
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.material.isRenderEffectSupported
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Blur radius shared by the standard bar blur and its progressive variant. */
const val BarBlurRadius: Float = 25f

/**
 * Stronger radius for the floating styles: their chrome is translucent glass, so the frost has
 * to read clearly against the content scrolling underneath rather than fading into a surface
 * coloured band.
 */
const val FloatingBarBlurRadius: Float = 38f

/**
 * The glass style uses the same frost as floating but a clearer, softer band, so it keeps reading
 * as glass instead of collapsing into the plain floating treatment once blur is enabled.
 */
const val GlassBarBlurRadius: Float = 46f

/**
 * Solid-enough tint layered over the bar blur. Over a custom background the cards already use
 * [LocalCardBackgroundAlpha], so the bar follows them; without one the tint has to be strong
 * enough to keep the bar chrome readable while content scrolls underneath.
 */
const val OpaqueBarTintAlpha = 0.87f

@Composable
fun rememberBlurBackdrop(
    enableBlur: Boolean,
    allowProgressive: Boolean = true,
    // 横向 pager 中不可见的 tab 页仍然常驻组合，不能把自己登记的采样层盖到当前页头上。
    registerForOverlays: Boolean = true,
    // Material 页面需要传入 Material surface；Miuix 页面沿用 Miuix surface。
    // 不传时保持原有行为。
    surfaceColor: Color? = null,
): LayerBackdrop? {
    // 渐进模糊只是「模糊风格」，不能绕过「模糊」总开关：总开关关掉时连采样层都不录，
    // 顶栏/玻璃带自然退回实底。玻璃档也只是外观，同样受这两个开关约束。
    val progressiveBlur = enableBlur &&
        allowProgressive &&
        LocalEnableProgressiveBlur.current &&
        isRuntimeShaderSupported()
    if (!enableBlur && !progressiveBlur) return null
    if (!isRenderEffectSupported()) return null
    // 转场期间照常录页面图层。曾经在这里判断 `navScope.isRunning` 就 return null，
    // 想让那 450ms 动画里省掉每帧重录——实测对帧耗时没有可测收益，代价却是转场中顶栏/底栏
    // 从玻璃变实底、按钮底板掉成方角，与官方 demo 的观感不一致（demo 转场时玻璃一直在）。
    // 观感优先，这里不做任何降级。
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val resolvedSurfaceColor = surfaceColor ?: MiuixTheme.colorScheme.surface
    // Without a custom background the layer has to be opaque on its own. With one, the page
    // stays transparent so the wallpaper shows through, and BlurredBar adds the wallpaper
    // back underneath when it samples this layer.
    // rc06 起 rememberLayerBackdrop 不再接收 onDraw：纯色填充改用 backgroundColor，
    // 录制内容本身由 modifier 自动采集。
    val backdrop = rememberLayerBackdrop(
        backgroundColor = if (hasCustomBackground) Color.Unspecified else resolvedSurfaceColor,
    )
    // 浮层（对话框/底部弹窗/吸底栏）不在页面录制子树里，必须登记后才能取到同一份采样源。
    registerGlassBackdrop(backdrop, enabled = registerForOverlays)
    return backdrop
}

/**
 * Stacks the app background under the page layer captured by [backdrop].
 *
 * Over a custom background the page layer is transparent wherever the page paints nothing, and
 * blurring those pixels bleeds black into the bar. The background image fills exactly those
 * pixels, so drawing both layers reproduces what is really on screen behind the bar.
 *
 * Returns null when only the page layer is available; [BlurredBar] then falls back to a plain
 * translucent surface instead of blurring an incomplete backdrop.
 */
/**
 * 采样层（包括合成层里的每一份子层）是否都已 attach 到真实布局节点。
 * 未 attach 的 LayerBackdrop 坐标为 null，直接采样会得到空白画面（玻璃发透）；
 * 合成层只要有一边还没挂载，也要等它真正录到内容后再启用玻璃。
 */
fun Backdrop.isGlassSampleReady(): Boolean =
    backdropCoordinates != null && when (this) {
        is CombinedBackdrop -> first.isGlassSampleReady() && second.isGlassSampleReady()
        else -> true
    }

@Composable
fun rememberBackdropWithAppBackground(backdrop: Backdrop?): Backdrop? {
    // 已经把应用背景/动态壁纸叠进去的合成层直接复用，避免上层组件再次包一层合成导致重复采样。
    if (backdrop is CombinedBackdrop) {
        return backdrop.takeIf { it.isGlassSampleReady() }
    }
    // A dynamic wallpaper can never be captured live; its renderer exports frame snapshots as a
    // record-only layer instead. Use that in place of the still-image capture whenever present.
    // The page layer stays mandatory: without it the caller has already decided there is no
    // usable blur (unsupported effect or blur switched off).
    //
    // A LayerBackdrop that is not attached to any layout node has no coordinates yet; drawing it
    // produces an empty sample (visible as transparent glass). Treat an unattached page layer the
    // same as missing so every caller falls back to an opaque surface until it is recorded.
    val recordedBackdrop = backdrop?.takeIf { it.isGlassSampleReady() }
    val dynamicFrame = LocalDynamicWallpaperFrameBackdrop.current?.takeIf { it.isGlassSampleReady() }
    if (dynamicFrame != null && recordedBackdrop != null) {
        return rememberCombinedBackdrop(dynamicFrame, recordedBackdrop)
    }
    if (recordedBackdrop == null) return null
    val appBackground = LocalAppBackgroundBackdrop.current?.takeIf { it.isGlassSampleReady() }
    if (appBackground != null) return rememberCombinedBackdrop(appBackground, recordedBackdrop)
    // Over a custom background the page layer alone is transparent wherever nothing is drawn,
    // so leaving it out is only safe when the layer was filled with the opaque surface color.
    return recordedBackdrop.takeIf { LocalBackgroundImagePath.current.isEmpty() }
}

/**
 * Modifier that paints the progressive edge blur behind a bar.
 *
 * The blur ramps from [gradient]'s strong edge (usually the screen edge) to a fully sharp,
 * full-resolution clear end, so content fades out of blur instead of meeting the bar with a hard
 * line. Works over a custom background (the wallpaper is layered under the page capture) and
 * without one (the page layer is opaque, so only scrolling content changes).
 *
 * [shape] clips the effect, so a floating pill only blurs inside its own outline and leaves the
 * page elements around it untouched.
 */
@Composable
fun rememberProgressiveBarBlurModifier(
    backdrop: Backdrop?,
    gradient: ProgressiveBlur,
    tint: Color,
    tintAlpha: Float,
    blurRadius: Float = BarBlurRadius,
    shape: Shape = RectangleShape,
): Modifier {
    if (!isRuntimeShaderSupported()) return Modifier
    val effectiveBackdrop = rememberBackdropWithAppBackground(backdrop) ?: return Modifier
    return remember(effectiveBackdrop, gradient, tint, tintAlpha, blurRadius, shape) {
        Modifier.progressiveTextureBlur(
            backdrop = effectiveBackdrop,
            shape = shape,
            blurRadius = blurRadius,
            gradient = gradient,
            colors = BlurColors(
                blendColors = listOf(BlendColorEntry(color = tint.copy(alpha = tintAlpha))),
            ),
        )
    }
}

/**
 * 均匀磨砂版本的底栏模糊：整块胶囊使用同一个模糊半径，不做边缘渐进。
 *
 * M3 的顶栏不使用模糊带；悬浮底栏在「模糊 + 渐进模糊」同时开启时也保持均匀磨砂，
 * 不使用 [rememberProgressiveBarBlurModifier] 的渐变效果。
 */
@Composable
fun rememberUniformBarBlurModifier(
    backdrop: Backdrop?,
    tint: Color,
    tintAlpha: Float,
    blurRadius: Float = BarBlurRadius,
    shape: Shape = RectangleShape,
): Modifier {
    if (!isRuntimeShaderSupported()) return Modifier
    val effectiveBackdrop = rememberBackdropWithAppBackground(backdrop) ?: return Modifier
    return remember(effectiveBackdrop, tint, tintAlpha, blurRadius, shape) {
        Modifier.textureBlur(
            backdrop = effectiveBackdrop,
            shape = shape,
            blurRadius = blurRadius,
            colors = BlurColors(
                blendColors = listOf(BlendColorEntry(color = tint.copy(alpha = tintAlpha))),
            ),
        )
    }
}

@Composable
fun BlurredBar(
    backdrop: LayerBackdrop?,
    modifier: Modifier = Modifier,
    scrollBehavior: ScrollBehavior? = null,
    blurActive: Boolean? = null,
    progressiveGradient: ProgressiveBlur = ProgressiveBlur.Top,
    // 只有顶栏才交给官方玻璃带；页底导航栏这类「不是顶栏」的 BlurredBar 必须继续用自己的模糊。
    glassTopBar: Boolean = true,
    // 底部导航栏要「均匀」磨砂，不跟顶栏的渐进模糊；关掉后走 textureBlur 整条均匀。
    allowProgressiveBlur: Boolean = true,
    content: @Composable () -> Unit,
) {
    val isScrolled by remember(scrollBehavior) {
        derivedStateOf {
            scrollBehavior?.state?.collapsedFraction?.let { it > 0.01f } ?: true
        }
    }
    val topBarStyle = LocalTopBarStyle.current
    val floating = topBarStyle.isFloating
    // A floating bar has no page surface of its own, so it keeps sampling whatever scrolls under
    // it even at rest. The frost itself follows the blur switches; choosing the glass style only
    // changes the chrome (translucent pills and rim), never the blur mode.
    val effectiveBlurActive = floating || (blurActive ?: (scrollBehavior == null || isScrolled))
    // 「模糊」总开关：关掉后无论渐进开关、档位、外部传入的采样层如何，都不再画模糊。
    val blurEnabled = LocalEnableBlur.current
    val progressiveBlur = blurEnabled && LocalEnableProgressiveBlur.current && isRuntimeShaderSupported()
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val cardAlpha = LocalCardBackgroundAlpha.current
    val surfaceColor = MiuixTheme.colorScheme.surface
    val blurBackdrop = rememberBackdropWithAppBackground(backdrop)
    val baseTintAlpha = when {
        floating && hasCustomBackground -> (cardAlpha * 0.6f).coerceIn(0.22f, 0.5f)
        floating -> 0.16f
        hasCustomBackground -> cardAlpha
        else -> OpaqueBarTintAlpha
    }
    // Glass stays distinct from plain floating even with the same blur switches: it keeps a
    // softer frost with much less tint, so the content reads through the band.
    // 只有顶栏玻璃带才用更淡的霜；底部导航栏等非顶栏 BlurredBar 保持原来的不透明度。
    val glassBand = glassTopBar && topBarStyle.isGlass
    val tintAlpha = if (glassBand) baseTintAlpha * 0.55f else baseTintAlpha
    val blurRadius = when {
        glassBand -> GlassBarBlurRadius
        floating -> FloatingBarBlurRadius
        else -> BarBlurRadius
    }

    if (glassTopBar && progressiveGlassTopBarEnabled()) {
        // 玻璃档把整条栏交给官方 GlassTopAppBar：它自己采样页面图层画玻璃带。这里只把采样器
        // （含壁纸叠加）交给它，并且不再叠一层自研模糊，否则两层模糊互相冲淡，滚到深处会发灰。
        CompositionLocalProvider(LocalGlassBarBackdrop provides blurBackdrop) {
            Box(modifier = modifier) {
                content()
            }
        }
        return
    }

    val blurModifier = when {
        progressiveBlur && allowProgressiveBlur && blurBackdrop != null -> {
            // The gradient itself is always installed; the band's alpha follows the collapse so
            // it is invisible at rest and fades in as content scrolls underneath.
            rememberProgressiveBarBlurModifier(
                backdrop = backdrop,
                gradient = progressiveGradient,
                tint = surfaceColor,
                tintAlpha = tintAlpha,
                blurRadius = blurRadius,
            )
        }
        progressiveBlur && allowProgressiveBlur -> {
            // No sampleable wallpaper/page layer (for example a dynamic wallpaper whose frame
            // could not be captured). Keep the bar readable instead of leaving it transparent.
            Modifier.background(surfaceColor.copy(alpha = tintAlpha))
        }
        blurEnabled && blurBackdrop != null && effectiveBlurActive -> Modifier.textureBlur(
            backdrop = blurBackdrop,
            shape = RectangleShape,
            blurRadius = blurRadius,
            colors = BlurColors(
                blendColors = listOf(
                    BlendColorEntry(color = surfaceColor.copy(tintAlpha)),
                ),
            ),
        )
        hasCustomBackground -> {
            // 自定义背景但没有实时模糊（设备不支持或被用户关掉）：静止态也要画一层卡片底色，
            // 否则顶栏全透明，滚动内容会直接穿到标题底下
            Modifier.background(surfaceColor.copy(alpha = cardAlpha))
        }
        !blurEnabled -> {
            // 「模糊」总开关关掉，但调用方仍塞了采样层（例如 ai 悬浮栏）：画实底，不留透明洞。
            Modifier.background(surfaceColor)
        }
        blurBackdrop == null -> {
            // 顶栏模糊关掉（或设备不支持/采样层尚未挂载）时必须自己画底色。
            // 早先这里判断的是原始 backdrop；采样层还没 attach 时 blurBackdrop 为空但
            // backdrop 非空，会落到空 Modifier，配合 TopAppBar 透明色让整条 bar 发透。
            Modifier.background(surfaceColor)
        }
        else -> Modifier
    }

    // Fade the frost with the collapse so the band appears while content scrolls under the bar
    // and fades out again when the list returns to the top. The no-blur scrim branches stay
    // constant so the floating chrome remains readable at rest.
    val bandVisible = progressiveBlur || (blurEnabled && blurBackdrop != null && effectiveBlurActive)
    // Pages that do not pass their scroll behavior here still publish the bar's collapse through
    // LocalTopBarBandProgress, so the band fades everywhere a large bar is collapsing.
    val bandProgress = LocalTopBarBandProgress.current
    val bandAlpha: () -> Float = remember(scrollBehavior, bandProgress) {
        {
            val state = scrollBehavior?.state
            when {
                state == null -> bandProgress.fraction.coerceIn(0f, 1f)
                state.heightOffsetLimit == 0f -> 1f
                else -> (state.collapsedFraction * 3f).coerceIn(0f, 1f)
            }
        }
    }
    Box(modifier = modifier) {
        // Separate full-size layer: the fade must only affect the band, never the bar content on
        // top of it.
        Box(
            modifier = Modifier
                .matchParentSize()
                // The layer must wrap the blur modifier (outermost) for the alpha to apply.
                .graphicsLayer { alpha = if (bandVisible) bandAlpha() else 1f }
                .then(blurModifier),
        )
        content()
    }
}
