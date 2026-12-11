package com.sukisu.ultra.ui.util

/**
 * 页面切换的转场风格，对应「主题设置 - 交互手势 - 转场风格」。
 *
 * 值会写进 SharedPreferences（[com.sukisu.ultra.data.repository.SettingsRepository.navTransitionStyle]），
 * 所以下面是稳定的整数编号，不要跟着枚举顺序调整；读出来一律过 [fromValue]，越界就退回 MIUIX。
 */
enum class NavTransitionStyle(val value: Int) {
    /** MIUIX 默认：新页整宽从右侧滑入，下层四分之一宽度视差 + 轻微淡出。 */
    MIUIX(0),

    /** AOSP 跨 Activity：两页各滑 96dp，新页沿 83ms alpha 轨道淡入；预测性返回走卡片缩放。 */
    AOSP(1),
    ;

    companion object {
        fun fromValue(value: Int): NavTransitionStyle =
            entries.firstOrNull { it.value == value } ?: MIUIX
    }
}
