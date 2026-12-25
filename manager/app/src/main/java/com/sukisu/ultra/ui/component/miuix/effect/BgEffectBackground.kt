// Mirrored from compose-miuix-ui example, with playback control extensions.

package com.sukisu.ultra.ui.component.miuix.effect

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ui.util.shouldShowSplitPane
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.floor

/**
 * OS3 动态背景（镜像官方 ForegroundBlur Demo 的 BgEffectBackground，当前工程只包含 OS3 着色器与预设）。
 *
 * 播放控制参数（默认值与官方一致，关于页不传时行为不变）：
 * @param active 当前是否处于可见/前台状态；false 时立即停帧并复位到首帧（不动画、不请求新帧）。
 * @param playDurationMillis 单次播放时长（毫秒）；> 0 时在时长到达后停在当前帧并停止请求新帧，
 *   0 表示沿用官方无限循环行为（关于页）。
 *
 * 当系统动画缩放为 0（减少动态效果）时自动退化为静态首帧；运行期切换也会跟随。
 */
@Composable
fun BgEffectBackground(
    dynamicBackground: Boolean,
    modifier: Modifier = Modifier,
    bgModifier: Modifier = Modifier,
    isFullSize: Boolean = false,
    effectBackground: Boolean = true,
    alpha: () -> Float = { 1f },
    active: Boolean = true,
    playDurationMillis: Long = 0L,
    content: @Composable BoxScope.() -> Unit,
) {
    if (!isRuntimeShaderSupported()) {
        Box(modifier = modifier, content = content)
        return
    }
    val reduceMotion = rememberReduceMotion()
    val wantsPlay = dynamicBackground && effectBackground && active && !reduceMotion
    var finished by remember { mutableStateOf(false) }
    LaunchedEffect(wantsPlay, playDurationMillis) {
        finished = false
        if (wantsPlay && playDurationMillis > 0L) {
            delay(playDurationMillis)
            finished = true
        }
    }
    val isPlaying = wantsPlay && !finished

    Box(
        modifier = modifier,
    ) {
        // Material 皮肤下 MiuixTheme 仍是默认浅色，不能拿它当动态底色的 fallback；
        // 否则深色模式的半透明动态渐变会叠在浅底上发白发灰。
        val surface = if (LocalUiMode.current == UiMode.Material) {
            MaterialTheme.colorScheme.surfaceContainer
        } else {
            MiuixTheme.colorScheme.surface
        }
        val deviceType = if (shouldShowSplitPane()) DeviceType.PAD else DeviceType.PHONE
        val isDarkTheme = isInDarkTheme()
        val painter = remember { BgEffectPainter() }

        val preset = remember(deviceType, isDarkTheme) {
            BgEffectConfig.get(deviceType, isDarkTheme)
        }

        val colorStage = remember { Animatable(0f) }

        LaunchedEffect(isPlaying, wantsPlay, preset) {
            if (!isPlaying) {
                // 播放按时长结束：停在当前颜色阶段；离开视图/切后台/减少动画：复位到首帧，回来重播。
                if (!wantsPlay) {
                    colorStage.snapTo(0f)
                }
                return@LaunchedEffect
            }
            val animatesColors = preset.colors1 !== preset.colors2 || preset.colors2 !== preset.colors3
            colorStage.snapTo(0f)
            if (!animatesColors) return@LaunchedEffect

            var targetStage = floor(colorStage.value) + 1f
            while (isActive) {
                // 浅色 preset 的 animSpeed < 1：颜色阶段停留更久，与着色器时间推进同步变慢。
                delay((preset.colorInterpPeriod * 500f / preset.animSpeed).toLong())
                colorStage.animateTo(
                    targetValue = targetStage,
                    animationSpec = spring(dampingRatio = 0.9f, stiffness = 35f),
                )
                targetStage += 1f
            }
        }

        Spacer(
            modifier = Modifier
                // 用 matchParentSize：帮助页 AI 卡片在 LazyColumn 中高度不受限，fillMaxSize 会量成 0 高，
                // 导致动态背景不绘制；matchParentSize 以内容（卡片 Row）撑开的最终高度为准。
                .matchParentSize()
                .then(bgModifier)
                .bgEffectDraw(
                    painter = painter,
                    preset = preset,
                    deviceType = deviceType,
                    isDarkTheme = isDarkTheme,
                    surface = surface,
                    effectBackground = effectBackground,
                    isFullSize = isFullSize,
                    playing = isPlaying,
                    resetOnStop = !wantsPlay,
                    colorStage = { colorStage.value },
                    alpha = alpha,
                ),
        )
        content()
    }
}

/** 系统「动画时长缩放」变为 0（关闭动画）时视为减少动态效果；运行期改动也会跟随。 */
@Composable
internal fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    fun read(): Boolean = Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    ) == 0f

    var reduceMotion by remember(context) { mutableStateOf(read()) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduceMotion = read()
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer,
        )
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return reduceMotion
}