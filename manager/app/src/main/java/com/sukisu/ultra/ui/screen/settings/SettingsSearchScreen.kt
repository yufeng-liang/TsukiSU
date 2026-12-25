package com.sukisu.ultra.ui.screen.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.navigation3.Navigator
import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.viewmodel.MainActivityViewModel
import com.sukisu.ultra.ui.viewmodel.MainPagerConfig

/**
 * 设置搜索页。搜索结果都是二级设置项：跳转前先把锚点交给 [SettingsHighlight]，再用
 * navigateTo 打开目标二级页——目标不在返回栈里时会新压入，返回键能回到搜索结果继续
 * 点下一条；目标已在返回栈里时直接退回已有页面，避免 push 被幂等跳过。
 */
@Composable
fun SettingsSearchScreen(navigator: Navigator) {
    val activityOwner = LocalActivity.current as? ViewModelStoreOwner
    val mainViewModel: MainActivityViewModel = if (activityOwner != null) {
        viewModel(viewModelStoreOwner = activityOwner)
    } else {
        viewModel()
    }
    val onPick: (SettingsSearchEntry) -> Unit = { entry ->
        if (entry.page == SettingsPage.APPEARANCE) {
            // 一级页不换页：切回设置 Tab 并滚到那一行。搜索页可能从帮助页等上层进入，
            // 不能只 pop 一层，否则会停在帮助页而不是设置 Tab。
            mainViewModel.openMainPage(MainPagerConfig.LAST_PAGE_INDEX, entry.anchor)
            navigator.popUntil { it is Route.Main }
        } else {
            // 其余页先存锚点再跳：目标二级页可能已在返回栈里（例如从该页进帮助再进设置搜索），
            // 用 navigateTo 回到已有页面或新压入，避免 push 被幂等跳过导致点了没反应。
            SettingsHighlight.request(entry.anchor)
            navigator.navigateTo(settingsRouteFor(entry.page))
        }
    }
    when (LocalUiMode.current) {
        UiMode.Miuix -> SettingsSearchMiuix(
            entries = SettingsSearchIndex.entries,
            onBack = { navigator.pop() },
            onPick = onPick,
        )
        UiMode.Material -> SettingsSearchMaterial(
            entries = SettingsSearchIndex.entries,
            onBack = { navigator.pop() },
            onPick = onPick,
        )
    }
}
