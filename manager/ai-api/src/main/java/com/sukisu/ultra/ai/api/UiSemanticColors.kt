package com.sukisu.ultra.ai.api

import androidx.compose.ui.graphics.Color

/**
 * App 与 AI 模块共用的语义色。
 *
 * Miuix 色板没有 success token，但「成功」状态必须统一为绿色；
 * 这里固定深浅两档，避免各页面各写一套绿、导致同一状态出现不同色调。
 */
object UiSemanticColors {
    /** 浅色背景上的成功绿，白字对比度约 5:1。 */
    val SuccessLight = Color(0xFF2E7D32)

    /** 深色背景上的成功绿，保证深色卡片上仍然清晰。 */
    val SuccessDark = Color(0xFF7BD88F)

    /** 绿色容器上的文字与图标色。 */
    val SuccessContent = Color(0xFFFFFFFF)

    /** Home 状态卡的浅色成功容器。 */
    val SuccessContainerLight = Color(0xFFDFFAE4)

    /** Home 状态卡的深色成功容器。 */
    val SuccessContainerDark = Color(0xFF1A3825)

    /** 浅色成功标签底色。 */
    val SuccessTagLight = Color(0xFFB8E8C5)

    /** 深色成功标签底色。 */
    val SuccessTagDark = Color(0xFF315D3E)

    /** 浅色成功标签文字色。 */
    val OnSuccessTagLight = Color(0xFF164A29)

    /** 深色成功标签文字色。 */
    val OnSuccessTagDark = Color(0xFFB8E8C5)

    /** 浅色警告容器：用于 Notice 级别的提示卡。 */
    val WarningContainerLight = Color(0xFFFDF0D5)

    /** 深色警告容器。 */
    val WarningContainerDark = Color(0xFF3A2C10)

    /** 浅色警告容器上的文字与图标。 */
    val WarningContentLight = Color(0xFF6B4A00)

    /** 深色警告容器上的文字与图标。 */
    val WarningContentDark = Color(0xFFFFD180)
}
