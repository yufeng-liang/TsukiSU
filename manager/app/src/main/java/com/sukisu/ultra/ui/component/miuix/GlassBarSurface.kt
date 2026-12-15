package com.sukisu.ultra.ui.component.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 吸底操作栏的玻璃底板。
 *
 * 有页面 backdrop 时走官方 `glassPanel`（采样滚动内容、去掉折射与阴影，保持
 * 「扁平玻璃条」观感）；没有 backdrop（老设备 / 关掉模糊）时退回原来的实底
 * 背景，视觉与改动前一致。
 *
 * [backdrop] 传 null 时回落到全局登记的页面层（`LocalGlassBackdrop` 栈顶）；
 * 页面能拿到自己的录制层时应显式传入，避免二级页推入 / 返回的过渡窗口里
 * 采到上一页的内容。
 */
@Composable
fun GlassBarSurface(
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    content: @Composable () -> Unit,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    // 页面 layerBackdrop 在自定义壁纸下只录到列表内容，底部操作栏位于录制子树外，
    // 直接采样会把空白处透成壁纸；叠加应用背景层后再交给 glassPanel，避免吸底栏发透。
    val resolvedBackdrop = rememberPageGlassBackdrop(backdrop ?: LocalGlassBackdrop)
    Box(
        modifier = modifier
            // 不能垫不透明容器色：垫了之后玻璃采样被冲淡，吸底栏看起来就是一块实色。
            // 观感差异由 glassPanel 自己的材质与描边提供，没有 backdrop 时走 fallback。
            .glassPanel(
            backdrop = resolvedBackdrop,
            shape = GlassShape(0.dp),
            style = GlassDefaults.style(isDark),
            material = GlassMaterials.puredThinGlass(isDark),
            stroke = GlassEdgeStrokes.forTheme(isDark),
            // 边框用主题描边
            shading = false,
            fallback = Modifier.background(MiuixTheme.colorScheme.surface),
        ),
    ) {
        content()
    }
}
