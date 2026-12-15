package com.sukisu.ultra.ui.component.miuix

import androidx.compose.runtime.Composable
import top.yukonga.miuix.kmp.blur.Backdrop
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
