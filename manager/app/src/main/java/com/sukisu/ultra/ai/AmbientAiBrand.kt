package com.sukisu.ultra.ai

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.miuix.effect.BgEffectBackground
import com.sukisu.ultra.ui.theme.isInDarkTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import androidx.compose.ui.graphics.BlendMode as ComposeBlendMode

/**
 * 首页 AI 图标与帮助页「问 AI」卡片统一使用的 5 秒流动性时长。
 * 播完停在当前帧；离开视图/切后台取消协程并回到首帧，回来重新播放 5 秒。
 */
internal const val AMBIENT_PLAY_DURATION_MS = 5000L

/** 宿主页面通过它告知 AI 卡片当前是否在可见页（例如首页是否处于当前底栏 Tab）。 */
internal val LocalAiAmbientVisible = staticCompositionLocalOf { true }

/** 返回当前视图是否处于前台可播放状态；离开页面/切后台后会变回 false。 */
@Composable
internal fun rememberAmbientResumedActive(): Boolean {
    val owner = LocalLifecycleOwner.current
    var active by remember(owner) {
        mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, _ ->
            active = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val visible = LocalAiAmbientVisible.current
    return active && visible
}

/** 不支持 OS3 动态背景时的静态品牌渐变兜底。 */
internal val AiBrandFallbackGradient = listOf(
    Color(0xFF4C6FFF),
    Color(0xFF6C5CE7),
    Color(0xFF9B5CFF),
)

/**
 * MIUIX 官方 ForegroundBlur Demo 的 OS3 动态背景只在 RuntimeShader 可用时生效；
 * 关于页沿用 Android 15（VANILLA_ICE_CREAM）门槛，这里保持一致，低版本回退静态渐变。
 */
@Composable
internal fun rememberDynamicBgEffectEnabled(): Boolean = remember {
    isRuntimeShaderSupported() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM
}

/**
 * 圆形 AI 品牌标识的动态背景：MIUIX BgEffectBackground（OS3 蓝-粉-紫动态渐变），
 * 进入/回到视图播放 5 秒后停在当前帧，不再请求新帧。
 */
@Composable
internal fun AiAmbientAvatar(
    modifier: Modifier = Modifier,
    size: Dp,
    active: Boolean,
    content: @Composable (logoBlendModifier: Modifier) -> Unit,
) {
    val effectEnabled = rememberDynamicBgEffectEnabled()
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(AiBrandFallbackGradient)),
        contentAlignment = Alignment.Center,
    ) {
        if (effectEnabled) {
            val backdrop = rememberLayerBackdrop()
            val logoBlend = rememberLogoBlendColors()
            val logoBlendModifier = Modifier.textureBlur(
                backdrop = backdrop,
                shape = RoundedCornerShape(0.dp),
                blurRadius = 100f,
                colors = BlurColors(blendColors = logoBlend),
                contentBlendMode = ComposeBlendMode.DstIn,
                enabled = true,
            )
            BgEffectBackground(
                dynamicBackground = true,
                modifier = Modifier.matchParentSize(),
                bgModifier = Modifier.layerBackdrop(backdrop),
                isFullSize = true,
                active = active,
                playDurationMillis = AMBIENT_PLAY_DURATION_MS,
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    content(logoBlendModifier)
                }
            }
        } else {
            content(Modifier)
        }
    }
}

/**
 * 背景层的 logo blend 配置，基础口径对齐 MIUIX 官方 ForegroundBlurDemo / AboutPage。
 * 浅色保持原有深灰 + Lab 绿通道；深色在原有基础上统一提亮灰阶、提高 LinearLight 白色占比
 * （保留 Lab 绿通道质感），让头像星星与帮助页「问 AI」卡片文字/星标/箭头都更白、更醒目。
 */
@Composable
internal fun rememberLogoBlendColors(): List<BlendColorEntry> {
    val isDark = isInDarkTheme()
    return remember(isDark) {
        if (isDark) {
            listOf(
                BlendColorEntry(Color(0xffd8d8d8), BlurBlendMode.ColorDodge),
                BlendColorEntry(Color(0x80f2f2f2), BlurBlendMode.LinearLight),
                BlendColorEntry(Color(0xff1af500), BlurBlendMode.Lab),
            )
        } else {
            listOf(
                BlendColorEntry(Color(0xcc4a4a4a), BlurBlendMode.ColorBurn),
                BlendColorEntry(Color(0xff4f4f4f), BlurBlendMode.LinearLight),
                BlendColorEntry(Color(0xff1af200), BlurBlendMode.Lab),
            )
        }
    }
}

/**
 * 帮助页「问 AI」卡片挂 oneShotSource 时的底色：
 * - 动态 shader 可用时与 [BgEffectBackground] 底层表面色一致（shader blob 外只露出这层底色）；
 * - 回退静态品牌渐变时取渐变中间色近似整体主色，避免蓝紫卡片在展开头被中性表面色洗白。
 */
@Composable
internal fun ambientAiCardOneShotContainerColor(): Color {
    if (!rememberDynamicBgEffectEnabled()) return AiBrandFallbackGradient[1]
    return if (LocalUiMode.current == UiMode.Material) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MiuixTheme.colorScheme.surface
    }
}

/**
 * 帮助页「问 AI」卡片：MIUIX OS3 动态背景 + Logo Blend 文字层。
 *
 * [content] 收到的 Modifier 需要贴到标题/副标题等文字上；它让文字通过
 * `textureBlur(backdrop, contentBlendMode = DstIn)` 采样动态背景并套用 logo blend 颜色，
 * 而不是普通白字/黑字。动态背景与文字共用同一个 backdrop：背景通过
 * `bgModifier = Modifier.layerBackdrop(backdrop)` 录入，文字再采样它。
 *
 * 播电策略由 [BgEffectBackground] 负责：进入播放 5 秒后停住；[active] 变 false
 * （切后台、离屏）立即停帧并复位，再次变 true 时重新播放 5 秒；系统关闭动画时静态回退。
 */
@Composable
internal fun AiAmbientCardBackdrop(
    modifier: Modifier,
    active: Boolean,
    shape: Shape = RoundedCornerShape(28.dp),
    content: @Composable (logoBlendModifier: Modifier) -> Unit,
) {
    val effectEnabled = rememberDynamicBgEffectEnabled()
    if (effectEnabled) {
        val backdrop = rememberLayerBackdrop()
        val logoBlend = rememberLogoBlendColors()
        // 与 AboutMiuix 同口径：首帧 backdrop 尚未 attach、坐标未就绪时 textureBlur 采不到背景内容，
        // 坐标就绪前回退普通纯色文字，背景 attach 后再挂 blend。
        val logoBlendEnabled = backdrop.backdropCoordinates != null
        val logoBlendModifier = if (logoBlendEnabled) {
            Modifier.textureBlur(
                backdrop = backdrop,
                shape = RoundedCornerShape(0.dp),
                blurRadius = 100f,
                colors = BlurColors(blendColors = logoBlend),
                contentBlendMode = ComposeBlendMode.DstIn,
                enabled = true,
            )
        } else {
            Modifier
        }
        BgEffectBackground(
            dynamicBackground = true,
            modifier = modifier.clip(shape),
            bgModifier = Modifier.layerBackdrop(backdrop),
            isFullSize = true,
            active = active,
            playDurationMillis = AMBIENT_PLAY_DURATION_MS,
        ) {
            content(logoBlendModifier)
        }
    } else {
        // 不支持 OS3 RuntimeShader 的设备退回静态品牌渐变；文字用主题色保证可读。
        Box(
            modifier = modifier
                .clip(shape)
                .background(Brush.linearGradient(AiBrandFallbackGradient)),
        ) {
            content(Modifier)
        }
    }
}