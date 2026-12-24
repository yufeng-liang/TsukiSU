package com.sukisu.ultra.ui.util

/**
 * 页面切换的转场风格，对应「主题设置 - 交互手势 - 转场风格」。
 *
 * 三种风格互斥：MIUIX / AOSP 只播放各自的基础转场；一镜到底（ONE_SHOT）接管整个 App，
 * 对绑定了来源组件的路由播放共享元素展开/收回转场，其余路由回落到 MiuixDefault。
 *
 * 值会写进 SharedPreferences（[com.sukisu.ultra.data.repository.SettingsRepository.navTransitionStyle]），
 * 所以下面是稳定的整数编号，不要跟着枚举顺序调整；读出来一律过 [fromValue]，越界就退回 MIUIX。
 */
enum class NavTransitionStyle(val value: Int) {
    /** MIUIX 默认：新页整宽从右侧滑入，下层四分之一宽度视差 + 轻微淡出。 */
    MIUIX(0),

    /** AOSP 跨 Activity：两页各滑 96dp，新页沿 83ms alpha 轨道淡入；预测性返回走卡片缩放。 */
    AOSP(1),

    /**
     * 一镜到底：使用 Miuix NavTransitions.expansion。卡片/列表项等来源展开为详情页，
     * 返回（含系统预测性返回手势）沿同一几何缩回来源；没有来源的页面回落 MiuixDefault。
     */
    ONE_SHOT(2),
    ;

    companion object {
        fun fromValue(value: Int): NavTransitionStyle =
            entries.firstOrNull { it.value == value } ?: MIUIX
    }
}
