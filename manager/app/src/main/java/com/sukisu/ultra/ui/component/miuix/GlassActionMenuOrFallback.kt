package com.sukisu.ultra.ui.component.miuix

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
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
    val backdrop = rememberAppGlassBackdrop()
    if (isAppGlassEffectAvailable(backdrop)) {
        val anchor = rememberGlassPopupAnchor()
        Box(modifier) {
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
