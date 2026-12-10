package com.sukisu.ultra.ai.api

import androidx.compose.ui.graphics.Color

/**
 * App 与 AI 模块共用的语义色。
 *
 * Miuix 色板没有 success token，但「成功」状态必须统一为绿色；
 * 这里统一为一档品牌绿 #36D167，避免各页面各写一套绿、导致同一状态出现不同色调。
 */
object UiSemanticColors {
    /** 统一成功绿：勾选、成功标签、状态点都用这一档，深浅主题一致。 */
    val SuccessLight = Color(0xFF36D167)

    /** 与 SuccessLight 相同；保留双档命名，避免调用方按主题分支时出现两种绿。 */
    val SuccessDark = Color(0xFF36D167)

    /** 亮绿底上的文字与图标色：深墨绿；白字在 #36D167 上对比度只有约 2:1。 */
    val SuccessContent = Color(0xFF04240D)

    /** Home 状态卡的浅色成功容器。 */
    val SuccessContainerLight = Color(0xFFDFFAE4)

    /** Home 状态卡的深色成功容器。 */
    val SuccessContainerDark = Color(0xFF1A3825)

    /** 成功标签底色（含「自定义 LKM」徽标）：与成功绿统一。 */
    val SuccessTagLight = Color(0xFF36D167)

    /** 深色成功标签底色：同样使用统一成功绿。 */
    val SuccessTagDark = Color(0xFF36D167)

    /** 浅色成功标签文字色：亮绿底配墨绿字。 */
    val OnSuccessTagLight = Color(0xFF04240D)

    /** 深色成功标签文字色：亮绿底配墨绿字。 */
    val OnSuccessTagDark = Color(0xFF04240D)

    /** 浅色警告容器：用于 Notice 级别的提示卡。 */
    val WarningContainerLight = Color(0xFFFFF0DB)

    /** 深色警告容器。 */
    val WarningContainerDark = Color(0xFF3E2F1B)

    /** 浅色警告容器上的文字与图标。 */
    val WarningContentLight = Color(0xFFF5A623)

    /** 深色警告容器上的文字与图标。 */
    val WarningContentDark = Color(0xFFF5A623)
}
