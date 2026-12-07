package com.sukisu.ultra.ui.component.miuix

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.overlay.OverlayListPopup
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
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.End,
    fallbackAlignment: PopupPositionProvider.Align = PopupPositionProvider.Align.TopEnd,
) {
    // 菜单弹层由 MiuixPopupHost 放在页面录制子树之外；采样页面层与应用背景层的
    // 合成结果可保留玻璃，也不会把菜单自身录进采样源。
    val backdrop = rememberAppGlassBackdrop()
    if (isAppGlassEffectAvailable(backdrop)) {
        val anchor = rememberGlassPopupAnchor()
        Box(modifier) {
            // 先真实渲染锚点，GlassIconDropdownMenu 只负责菜单与过渡副本。
            // 否则首次 show=false 时锚点内容根本不存在，顶栏图标会等到第一次展开后才出现。
            Box(
                modifier = Modifier.glassPopupAnchor(
                    anchor = anchor,
                    cornerRadius = 20.dp,
                ),
            ) {
                anchorContent()
            }
            GlassIconDropdownMenu(
                show = show,
                onDismissRequest = onDismissRequest,
                anchor = anchor,
                anchorContent = anchorContent,
                entries = glassEntries,
                backdrop = backdrop,
                horizontalAlignment = horizontalAlignment,
            )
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
