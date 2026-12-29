package com.sukisu.ultra.ui.component.miuix

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.overlay.OverlayListPopup
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.PopupLayout
import com.sukisu.ultra.ui.component.ListPopupDefaults

/**
 * 顶栏图标动作菜单的玻璃包装。
 *
 * 玻璃档使用官方 GlassIconDropdownMenu（内部含 GlassTransformPopup 的锚点变换）；
 * 标准档继续使用 OverlayListPopup，锚点内容与菜单内容由调用方分别提供。
 */
@Composable
fun GlassActionMenuOrFallback(
    show: Boolean,
    onDismissRequest: () -> Unit,
    anchorContent: @Composable () -> Unit,
    glassEntries: List<DropdownEntry>,
    fallbackColumn: @Composable () -> Unit,
    glassAnchorIcon: @Composable () -> Unit,
    backdrop: Backdrop? = null,
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.End,
    fallbackAlignment: PopupPositionProvider.Align = PopupPositionProvider.Align.TopEnd,
) {
    // 菜单弹层由 MiuixPopupHost 放在页面录制子树之外，可安全采样当前页面自己的录制层；
    // 普通背景直接用页面层，自定义背景才叠加应用背景，避免菜单采成透明残影。
    val effectiveBackdrop = rememberPageGlassBackdrop(backdrop ?: LocalGlassBackdrop)
    // 只有顶栏本身确实走官方 GlassTopAppBar（渐进式模糊开启）时，槽位里的按钮才是官方
    // GlassIconButton 并登记了锚点材质；否则顶栏已退回普通/悬浮栏，菜单也必须退回非玻璃
    // 弹层，否则收起动画拿不到锚点材质，又会把菜单描边回弹成带边框的按钮。
    val inGlassTopBar = LocalInGlassTopBar.current
    if (inGlassTopBar && isAppGlassEffectAvailable(effectiveBackdrop)) {
        val anchor = rememberGlassPopupAnchor()
        // 菜单必须挂在根 Scaffold 的全屏弹层里：顶栏 actions 的 Box 只有按钮大小，
        // GlassIconDropdownMenu 内部的 matchParentSize 会被裁成按钮尺寸，菜单根本显示不出来。
        // 关闭后延迟卸载，给 GlassTransformPopup 留出退场动画时间。
        val menuVisible = remember { mutableStateOf(show) }
        LaunchedEffect(show) {
            if (show) {
                menuVisible.value = true
            } else {
                delay(450)
                menuVisible.value = false
            }
        }
        Box(modifier) {
            // 锚点通过 CompositionLocal 交给 TopBarIconButton，让 GlassIconButton 自己挂上
            // glassPopupAnchor 并把按钮底板材质登记到锚点上（与官方 demo 写法一致）。
            // 否则收起时弹层拿不到按钮材质，会按菜单描边回弹成带边框的按钮。
            CompositionLocalProvider(LocalTopBarPopupAnchor provides anchor) {
                anchorContent()
            }
        }
        PopupLayout(
            visible = menuVisible,
            enterTransition = EnterTransition.None,
            exitTransition = ExitTransition.None,
            enableWindowDim = false,
            enableBackHandler = false,
            renderInRootScaffold = true,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                GlassIconDropdownMenu(
                    show = show,
                    onDismissRequest = onDismissRequest,
                    anchor = anchor,
                    anchorContent = glassAnchorIcon,
                    entries = glassEntries,
                    backdrop = effectiveBackdrop,
                    horizontalAlignment = horizontalAlignment,
                )
            }
        }
    } else {
        Box(modifier) {
            anchorContent()
            OverlayListPopup(
                show = show,
                popupPositionProvider = ListPopupDefaults.MenuPositionProvider,
                alignment = fallbackAlignment,
                onDismissRequest = onDismissRequest,
                content = {
                    ListPopupColumn {
                        fallbackColumn()
                    }
                },
            )
        }
    }
}
