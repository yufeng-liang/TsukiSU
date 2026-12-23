package com.sukisu.ultra.ui.component.miuix

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.layout.DialogMotion
import top.yukonga.miuix.kmp.glass.glassDialogSurface

/**
 * miuix 普通弹窗的玻璃表面。
 *
 * 只有「悬浮玻璃」档且当前页登记了采样源时才返回玻璃表面；标准档、悬浮档返回 null，
 * OverlayDialog 退回原来的不透明底，档位口径与顶栏保持一致。
 *
 * [backdrop] 是可选的本页采样源；不传时沿用全局登记的栈顶页面层。页面能拿到自己的
 * 录制层时（例如弹窗里有二级下拉，可能把别的层压到栈顶）建议显式传入，锁定到本页。
 */
@Composable
fun miuixGlassDialogSurface(backdrop: Backdrop? = null) =
    if (isAppGlassDialogActive()) {
        rememberPageGlassBackdrop(backdrop ?: LocalGlassBackdrop)?.let { glassDialogSurface(backdrop = it) }
    } else {
        null
    }

/** 玻璃弹窗的官方动效：只有玻璃表面真正启用时才用 [DialogMotion.Glass]。 */
@Composable
fun miuixGlassDialogMotion(): DialogMotion =
    if (isAppGlassDialogActive()) DialogMotion.Glass else DialogMotion.Default

/**
 * 在采样 backdrop 前按 [scrimColor] 压暗，效果与 miuix 库内 `ScrimBackdrop` 一致。
 *
 * 库内的 `ScrimBackdrop` 是 internal，而 `glassPanel` 是公开 API；窗口内一镜到底玻璃弹层
 * 直接调用 `glassPanel` 时，需要用本类把 backdrop 预压暗，才能让采样到的页面亮度与
 * 弹层外部遮罩保持一致，避免玻璃面板比周围背景偏亮。
 */
@Stable
internal class GlassScrimBackdrop(
    private val backdrop: Backdrop,
    private val scrimColor: () -> Color,
    private val scale: State<Float>? = null,
) : Backdrop by backdrop {
    // 宿主带缩放动画时，采样层要把缩放反向抵消，保持背景世界坐标对齐（对齐库内 ScrimBackdrop）。
    private val scaleOnlyLayerBlock: GraphicsLayerScope.() -> Unit = {
        scale?.let {
            scaleX *= it.value
            scaleY *= it.value
        }
    }

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
        downscaleFactor: Float,
    ) {
        with(backdrop) {
            drawBackdrop(
                density = density,
                coordinates = coordinates,
                layerBlock = when {
                    scale == null -> layerBlock
                    layerBlock == null -> scaleOnlyLayerBlock
                    else -> {
                        {
                            layerBlock.invoke(this)
                            scaleOnlyLayerBlock.invoke(this)
                        }
                    }
                },
                downscaleFactor = downscaleFactor,
            )
        }
        val color = scrimColor()
        if (color.alpha <= 0f) return
        val padding = (density as? BackdropEffectScope)?.padding ?: 0f
        // 录制层按 downscaleFactor 缩放，padding 也要同步缩放，否则边缘会留一圈未压暗的细边。
        val scaledPadding = padding / downscaleFactor
        drawRect(
            color = color,
            topLeft = Offset(-scaledPadding, -scaledPadding),
            size = Size(size.width + scaledPadding * 2f, size.height + scaledPadding * 2f),
            blendMode = BlendMode.SrcAtop,
        )
    }
}
