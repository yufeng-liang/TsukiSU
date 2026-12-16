package com.sukisu.ultra.ai

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop

/**
 * 模糊引擎的共享内部入口。
 *
 * 历史上 Material 分支直接 import miuix blur 包的引擎函数（rememberLayerBackdrop / layerBackdrop /
 * progressiveTextureBlur / drawBackdrop 等），两套主题各自耦合引擎 API。这里把这些引擎入口收敛到本文件，
 * Material 文件只调本文件暴露的 `ai*` 入口，不再直接依赖 miuix blur 包；视觉效果与行为保持不变。
 *
 * 注意：本文件仍然是引擎的薄封装，不重新实现模糊算法；引擎升级时只改这一层。
 */

/** 引擎图层背景对象的内部别名，跨分支统一类型。 */
internal typealias AiBackdrop = LayerBackdrop

/** 记录当前页面内容到图层，供模糊控件采样；[backgroundColor] 为录制兜底底色。 */
@Composable
internal fun aiRememberLayerBackdrop(backgroundColor: Color = Color.Unspecified): AiBackdrop =
    rememberLayerBackdrop(backgroundColor = backgroundColor)

/** 把内容标记到给定图层背景上（引擎 layerBackdrop 的共享入口）。 */
internal fun Modifier.aiLayerBackdrop(backdrop: AiBackdrop): Modifier = this.layerBackdrop(backdrop)

/**
 * 渐进式（渐变）背景模糊（引擎 progressiveTextureBlur 的共享入口）。
 *
 * @param backdrop 提供被模糊背景内容的图层对象。
 * @param shape 模糊区域裁切形状。
 * @param blurRadius 满强度时的模糊半径（dp）。
 * @param gradient 模糊强度的渐变方向与衰减段。
 */
internal fun Modifier.aiProgressiveTextureBlur(
    backdrop: AiBackdrop,
    shape: Shape,
    blurRadius: Float,
    gradient: ProgressiveBlur,
): Modifier = this.progressiveTextureBlur(
    backdrop = backdrop,
    shape = shape,
    blurRadius = blurRadius,
    gradient = gradient,
)

/**
 * 直接走引擎 drawBackdrop 管线（引擎 drawBackdrop 的共享入口）。
 *
 * @param backdrop 提供被模糊背景内容的图层对象。
 * @param shape 模糊区域裁切形状提供者。
 * @param effects 在背景图层上配置模糊 / 配色 / 混合等效果。
 * @param onDrawSurface 在内容之上绘制的表面回调（如叠加底色）。
 */
internal fun Modifier.aiDrawBackdrop(
    backdrop: AiBackdrop,
    shape: () -> Shape,
    effects: BackdropEffectScope.() -> Unit,
    onDrawSurface: (DrawScope.() -> Unit)? = null,
): Modifier = this.drawBackdrop(
    backdrop = backdrop,
    shape = shape,
    effects = effects,
    onDrawSurface = onDrawSurface,
)

/** 构造一段渐进模糊渐变（引擎 ProgressiveBlur 的共享工厂）。 */
internal fun aiProgressiveBlur(
    angle: Float = 90f,
    startFraction: Float = 0f,
    endFraction: Float = 1f,
    curve: Float = 1f,
): ProgressiveBlur = ProgressiveBlur(
    angle = angle,
    startFraction = startFraction,
    endFraction = endFraction,
    curve = curve,
)

/** 背景图层上的高斯模糊快捷入口（引擎 BackdropEffectScope.blur 的共享入口）。 */
internal fun BackdropEffectScope.aiBlur(radiusX: Float, radiusY: Float = radiusX) = blur(radiusX, radiusY)
