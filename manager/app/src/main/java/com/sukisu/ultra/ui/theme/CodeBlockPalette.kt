package com.sukisu.ultra.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * 代码块 / shell 命令高亮调色板（theme 层集中定义）。
 *
 * 底色跟随明暗主题：深色主题是近黑底 + 亮色高亮，浅色主题是浅灰底 + 深色高亮。
 * 两档颜色都按各自底色调过对比度，不能只换背景不换字色，否则浅色模式下会出现深灰字压黑底。
 *
 * 命令高亮的语义槽顺序：命令名 / 管道与重定向 / 选项 / 路径 / 普通文本。
 */

/** 深色主题代码块底色：近黑。 */
val CodeBlockBackgroundDark = Color(0xFF11151C)

/** 浅色主题代码块底色：浅灰。 */
val CodeBlockBackgroundLight = Color(0xFFF5F7FA)

/** 浅色主题代码块边框：浅色底上描一圈浅灰边，避免底色和页面背景糊在一起。 */
val CodeBlockBorderLight = Color(0xFFD8DEE9)

/**
 * shell 高亮的语义色槽。
 *
 * @property command 命令名
 * @property operator 管道与重定向（`|`、`>`、`&&`、`;`）
 * @property option 选项（以 `-` 开头的参数）
 * @property path 路径（以 `/` 开头）
 * @property plain 普通文本
 */
data class CommandHighlightColors(
    val command: Color,
    val operator: Color,
    val option: Color,
    val path: Color,
    val plain: Color,
)

/** 亮色主题下的一档：文字整体压深，保证在浅底上可读。 */
val CommandHighlightColorsLight = CommandHighlightColors(
    command = Color(0xFF0369A1),
    operator = Color(0xFF475569),
    option = Color(0xFFB91C1C),
    path = Color(0xFF15803D),
    plain = Color(0xFF1F2937),
)

/** 暗色主题下的一档：保持原有深底高亮观感。 */
val CommandHighlightColorsDark = CommandHighlightColors(
    command = Color(0xFF7DD3FC),
    operator = Color(0xFF94A3B8),
    option = Color(0xFFFCA5A5),
    path = Color(0xFF86EFAC),
    plain = Color(0xFFE5E7EB),
)
