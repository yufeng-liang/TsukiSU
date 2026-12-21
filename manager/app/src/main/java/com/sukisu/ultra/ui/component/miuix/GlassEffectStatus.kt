package com.sukisu.ultra.ui.component.miuix

import androidx.compose.runtime.Composable
import com.sukisu.ultra.ui.theme.LocalAppBackgroundBackdrop
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalDynamicWallpaperFrameBackdrop
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.LocalTopBarStyle
import com.sukisu.ultra.ui.util.isGlassSampleReady
import com.sukisu.ultra.ui.util.rememberBackdropWithAppBackground
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.material.isRenderEffectSupported
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

/**
 * 当前页面可安全用于玻璃浮层的采样源。
 *
 * 优先使用页面登记的 LocalGlassBackdrop，并叠加应用背景层：自定义背景下页面录制层
 * 未绘制的地方是全透明的，若只采样页面层，FAB 和下拉菜单会玻璃成透明残影。
 * 没有页面录制层时才回退到壁纸帧或应用背景层。
 * 下拉/动作菜单的弹层由 MiuixPopupHost 放在页面录制子树之外，因此不会把弹层自身录进采样源。
 *
 * [pageBackdrop] 供调用方显式传入本页采样源。LocalGlassBackdrop 是全局单槽登记，
 * 主页 HorizontalPager 会同时组合多个 tab 页，最后组合的页面会覆盖它；tab 页内
 * 顶栏组件若依赖全局值，就会采到别的页面录制层，表现为搜索框没有内容模糊。
 */
@Composable
fun rememberAppGlassBackdrop(
    pageBackdrop: Backdrop? = LocalGlassBackdrop,
): Backdrop? =
    rememberBackdropWithAppBackground(pageBackdrop)
        ?: LocalDynamicWallpaperFrameBackdrop.current?.takeIf { it.isGlassSampleReady() }
        ?: LocalAppBackgroundBackdrop.current?.takeIf { it.isGlassSampleReady() }

/**
 * 页面本地玻璃采样源：普通背景直接复用页面录制层；自定义背景或动态壁纸下，
 * 页面层未绘制区域是全透明的，才叠加应用背景层。
 *
 * 这样既不会在普通背景下重新引入合成 Backdrop 的采空问题，也不会在自定义背景下
 * 把菜单、FAB、下拉和玻璃弹窗采成透明残影。
 */
@Composable
fun rememberPageGlassBackdrop(pageBackdrop: Backdrop? = LocalGlassBackdrop): Backdrop? {
    // 页面层还没 attach 到录制节点时（首帧、分页/加载态）坐标为空，直接拿去采样会得到
    // 空白图层，玻璃就会发透；这里统一视为不可用，交给下面的应用背景兜底或实色回退。
    val recordedPageBackdrop = pageBackdrop?.takeIf { it.isGlassSampleReady() }
    val combined = rememberAppGlassBackdrop(recordedPageBackdrop)
    val pageIsOpaque = LocalBackgroundImagePath.current.isEmpty() &&
        LocalDynamicWallpaperFrameBackdrop.current == null &&
        LocalAppBackgroundBackdrop.current == null
    return if (recordedPageBackdrop != null && pageIsOpaque) recordedPageBackdrop else combined
}

/**
 * 只含应用背景的采样源，供已经在页面录制子树内、不能再采样页面 backdrop 的玻璃组件使用。
 *
 * 页面内的控件（例如内核模块页搜索框）自身位于页面 layerBackdrop 的录制范围内，
 * 再采样同一个 backdrop 会形成自采样递归，真机上会直接栈溢出闪退。
 * 这类控件只取壁纸帧或应用背景层；两者都没有时返回 null，由调用方退回实色样式。
 */
@Composable
fun rememberAppBackgroundGlassBackdrop(): Backdrop? =
    LocalDynamicWallpaperFrameBackdrop.current?.takeIf { it.isGlassSampleReady() }
        ?: LocalAppBackgroundBackdrop.current?.takeIf { it.isGlassSampleReady() }

/** 玻璃浮层是否满足当前主题、模糊开关与设备渲染能力。 */
@Composable
fun isAppGlassEffectAvailable(backdrop: Backdrop?): Boolean =
    LocalTopBarStyle.current.isGlass &&
        LocalEnableBlur.current &&
        isRenderEffectSupported() &&
        isRuntimeShaderSupported() &&
        backdrop != null

/** 当前页面是否正在使用玻璃对话框表面；用于输入框等只跟随对话框材质的组件。 */
@Composable
fun isAppGlassDialogActive(): Boolean =
    LocalTopBarStyle.current.isGlass &&
        LocalEnableBlur.current &&
        isRenderEffectSupported() &&
        isRuntimeShaderSupported() &&
        rememberPageGlassBackdrop() != null
