package com.sukisu.ultra.ui.component.miuix

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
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
    backdrop: Backdrop? = null,
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.End,
    fallbackAlignment: PopupPositionProvider.Align = PopupPositionProvider.Align.TopEnd,
) {
    // 菜单弹层由 MiuixPopupHost 放在页面录制子树之外，可安全采样当前页面自己的录制层；
    // 合成 Backdrop 在 Miuix 玻璃着色器上可能采到空像素，导致菜单透明。
    val effectiveBackdrop = backdrop ?: LocalGlassBackdrop ?: rememberAppGlassBackdrop()
    if (isAppGlassEffectAvailable(effectiveBackdrop)) {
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
            // 先真实渲染锚点，GlassIconDropdownMenu 只负责菜单与过渡副本。
            // 否则首次 show=false 时锚点内容根本不存在，顶栏图标会等到第一次展开后才出现。
            Box(
                modifier = Modifier.glassPopupAnchor(
                    anchor = anchor,
                    cornerRadius = 20.dp,
                    floating = true,
                ),
            ) {
                // 标记图标内容，收起时图标会从菜单头部按官方 GlassTransformPopup 的轨迹回弹到按钮原位。
                Box(Modifier.glassPopupAnchorContent(anchor)) {
                    anchorContent()
                }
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
                    anchorContent = anchorContent,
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
