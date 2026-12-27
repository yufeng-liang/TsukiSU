package com.sukisu.ultra.ui.screen.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * 跨页锚点的交接点。
 *
 * 设置页收到锚点后先解析 [SettingsSection.pageFor]：落在一级页的直接滚动，落在二级页的
 * 把锚点连着所属页面存在这里再跳到目标页，目标页拿到后自己做滚动与高亮。
 * 用进程内单例而不是导航参数，是因为锚点只在这次跳转里有效，页面重建时不该再触发。
 *
 * 锚点记着页面归属：二级页只领取属于自己那一页的锚点，别页残留的锚点不会被顺手领走。
 *
 * 待处理锚点做成 Compose 状态而不是“进页面取一次”：目标二级页可能已经在返回栈里，
 * navigateTo/push 会直接复用旧页面而不是重建，只在创建时消费一次会导致第二次跳转收不到
 * 锚点、不滚动也不高亮。页面持续观察 [pending]，每次新请求都能重新触发；高亮结束后
 * 由页面调用 [clear] 清空，避免残留到下一次进入页面。
 */
object SettingsHighlight {

    data class Request(val page: SettingsPage, val anchor: String, val token: Long)

    private var nextToken = 0L

    /** 当前待处理的锚点；只有归一化后不属于本页的请求才会被页面忽略。 */
    var pending by mutableStateOf<Request?>(null)
        private set

    fun request(anchor: String) {
        val page = SettingsSection.pageFor(anchor)
        // 「关于」页没有滚动高亮机制（自更新开关只有一行），存进去只会永远挂着
        pending = if (page == SettingsPage.ABOUT) null else Request(page, anchor, ++nextToken)
    }

    /** 页面高亮结束或确认本页没有该行时清掉自己的请求；别的页面或新请求不受影响。 */
    fun clear(page: SettingsPage, anchor: String?) {
        if (anchor != null && pending?.page == page && pending?.anchor == anchor) {
            pending = null
        }
    }

    /**
     * 本页离开时清掉仍挂在本页名下的残留请求。
     *
     * 用户可能在两秒高亮结束前就返回，此时行级消费回调不会执行；不清掉的话，下次正常打开
     * 本页会被误当成带锚点跳转，又滚到并高亮上一次的目标。
     */
    fun clearPage(page: SettingsPage) {
        if (pending?.page == page) pending = null
    }
}

/**
 * 给二级设置页绑定本页的待高亮锚点。
 *
 * 返回的锚点字符串会随 [SettingsHighlight.pending] 变化自动触发重组与 LaunchedEffect；
 * 消费回调只清理当前页、当前锚点的请求，不会误清刚到达的新请求。
 */
@Composable
internal fun rememberSettingsHighlight(page: SettingsPage): Pair<String?, () -> Unit> {
    val request = SettingsHighlight.pending?.takeIf { it.page == page }
    val anchor = request?.anchor
    val onConsumed = remember(page, anchor) {
        { SettingsHighlight.clear(page, anchor) }
    }
    // 高亮未结束就返回时清掉残留，避免下次正常进入本页被误高亮。
    DisposableEffect(page) {
        onDispose { SettingsHighlight.clearPage(page) }
    }
    return anchor to onConsumed
}