package com.sukisu.ultra.ui.component.miuix

import androidx.compose.runtime.Composable
import com.sukisu.ultra.ui.theme.LocalAppBackgroundBackdrop
import com.sukisu.ultra.ui.theme.LocalDynamicWallpaperFrameBackdrop
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.LocalTopBarStyle
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.material.isRenderEffectSupported
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

/**
 * 当前页面可安全用于玻璃浮层的采样源。
 *
 * 优先使用页面登记的 LocalGlassBackdrop；没有页面录制层时才回退到壁纸帧或应用背景层。
 * 下拉/动作菜单的弹层由 MiuixPopupHost 放在页面录制子树之外，因此不会把弹层自身录进采样源。
 */
@Composable
fun rememberAppGlassBackdrop(): Backdrop? =
    LocalGlassBackdrop
        ?: LocalDynamicWallpaperFrameBackdrop.current
        ?: LocalAppBackgroundBackdrop.current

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
        LocalGlassBackdrop != null
