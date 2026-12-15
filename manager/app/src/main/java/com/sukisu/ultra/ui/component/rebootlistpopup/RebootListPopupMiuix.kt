package com.sukisu.ultra.ui.component.rebootlistpopup

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.KsuIsValid
import com.sukisu.ultra.ui.component.ListPopupDefaults
import com.sukisu.ultra.ui.component.miuix.GlassActionMenuOrFallback
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem as GlassDropdownItem
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.blur.Backdrop


import top.yukonga.miuix.kmp.overlay.OverlayListPopup
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import com.sukisu.ultra.ui.component.miuix.DropdownItem

@Composable
fun RebootListPopupMiuix(
    modifier: Modifier = Modifier,
    alignment: PopupPositionProvider.Align = PopupPositionProvider.Align.TopEnd,
    // 显式传本页采样层：多个页面同时存活时，全局登记栈顶可能指向别的页面。
    backdrop: Backdrop? = null,
) {
    val showTopPopup = remember { mutableStateOf(false) }
    KsuIsValid {
        val onReboot = rememberRebootAction()
        val rebootOptions = getRebootListOption()
        val glassEntries = listOf(
            DropdownEntry(
                items = rebootOptions.map { option ->
                    GlassDropdownItem(
                        text = stringResource(option.labelRes),
                        onClick = {
                            showTopPopup.value = false
                            onReboot(option.reason)
                        },
                    )
                },
            ),
        )
        GlassActionMenuOrFallback(
            show = showTopPopup.value,
            onDismissRequest = { showTopPopup.value = false },
            anchorContent = {
                IconButton(
                    modifier = modifier,
                    onClick = { showTopPopup.value = true },
                    holdDownState = showTopPopup.value
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Close2),
                        contentDescription = stringResource(id = R.string.reboot),
                        tint = colorScheme.onBackground
                    )
                }
            },
            glassEntries = glassEntries,
            fallbackColumn = {
                rebootOptions.forEachIndexed { idx, option ->
                    RebootDropdownItem(
                        option = option,
                        showTopPopup = showTopPopup,
                        optionSize = rebootOptions.size,
                        index = idx,
                        onReboot = onReboot
                    )
                }
            },
            fallbackAlignment = alignment,
            backdrop = backdrop,
        )
    }
}

@Composable
fun RebootDropdownItem(
    option: RebootListOption,
    showTopPopup: MutableState<Boolean>,
    optionSize: Int,
    index: Int,
    onReboot: (String) -> Unit,
) {
    DropdownItem(
        text = stringResource(option.labelRes),
        optionSize = optionSize,
        onSelectedIndexChange = {
            showTopPopup.value = false
            onReboot(option.reason)
        },
        index = index
    )
}
