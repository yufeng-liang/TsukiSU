package com.sukisu.ultra.ai

import com.sukisu.ultra.ai.api.AiNavigationTarget
import com.sukisu.ultra.ai.host.ManagerAiTarget
import com.sukisu.ultra.ui.component.bottombar.BottomBarDestination

/**
 * 助手消息里的「前往…」导航卡片标题排法。
 *
 * 短标题保持「[图标] 前往 页面名 [箭头]」一行紧凑排版；当页面名太长、单行放不下时，
 * 改成上下两行：第一行只留图标、动作短标签（前往 / 去设置）和右箭头；页面名独占
 * 下一行并完整换行，不再夹在左右图标之间被截断。
 */
internal enum class AiNavigationTitleMode {
    Compact,
    Stacked,
}

/** 目标是设置项（底栏设置页或助手设置页的分组落点）时，动作短标签用「去设置」。 */
internal fun isSettingsNavigationTarget(target: AiNavigationTarget?): Boolean {
    if (target == null) return false
    if (target.settingsFocus != null) return true
    return target is ManagerAiTarget.Tab && target.destination == BottomBarDestination.Setting
}

/**
 * 测量出单行紧凑标题宽度后决定排法。
 *
 * [targetLabel] 为空时没有页面名可另起一行，始终保持紧凑；只有单行放不下才堆叠。
 * 0.5px 容差避免测量取整导致刚好放下的标题误判为超宽。
 */
internal fun aiNavigationTitleMode(
    targetLabel: String,
    compactLabelWidthPx: Float,
    availableCompactWidthPx: Float,
): AiNavigationTitleMode {
    if (targetLabel.isBlank()) return AiNavigationTitleMode.Compact
    return if (compactLabelWidthPx > availableCompactWidthPx + 0.5f) {
        AiNavigationTitleMode.Stacked
    } else {
        AiNavigationTitleMode.Compact
    }
}