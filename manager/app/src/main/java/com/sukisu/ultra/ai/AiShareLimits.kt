package com.sukisu.ultra.ai

/*
 * 分享 / 导出共用的文本与视觉安全上限。
 * 纯 Kotlin 常量与纯函数放在独立文件，便于 JVM 单测直接校验；
 * 图片渲染侧与 Markdown 导出侧各自引用同一口径，避免两套逻辑漂移。
 */

internal const val SHARE_PAGE_WIDTH = 1080

// 1080 × 7200 ARGB_8888 单页约 31 MB；页面逐页绘制并立即 recycle，峰值只保留一页。
internal const val SHARE_PAGE_MAX_HEIGHT = 7200

internal const val SHARE_IMAGE_MAX_HEIGHT = 1600
internal const val SHARE_IMAGE_MAX_DECODE_SIDE = 1920
internal const val SHARE_IMAGE_MAX_BYTES = 20L * 1024 * 1024
internal const val SHARE_IMAGE_MAX_URL = 8192

// 单次渲染内所有解码位图（用户附图 + Markdown 图 + 工具图）的像素总量预算：约 32 MB。
internal const val SHARE_TOTAL_IMAGE_PIXELS = 8_000_000L

internal const val SHARE_BODY_TEXT_LIMIT = 20_000
internal const val SHARE_PROCESS_TEXT_LIMIT = 20_000
internal const val SHARE_TOOL_TEXT_LIMIT = 4_000

/** 分享图文本截断：超限时截断并给出省略提示，避免超长思考 / 正文 / 工具记录拖垮排版与内存。 */
internal fun truncateShareText(text: String, limit: Int): String {
    if (text.length <= limit) return text
    var cut = limit.coerceIn(0, text.length)
    if (cut in 1 until text.length &&
        Character.isHighSurrogate(text[cut - 1]) &&
        Character.isLowSurrogate(text[cut])
    ) {
        cut -= 1
    }
    return text.substring(0, cut) + "\n…（内容过长已截断）"
}

/** 解码预算纯判断：所有已加载位图加上这张候选图的像素总量不超过 [SHARE_TOTAL_IMAGE_PIXELS]。 */
internal fun shareDecodeWithinBudget(usedPixels: Long, width: Int, height: Int): Boolean {
    if (width <= 0 || height <= 0) return false
    val pixels = width.toLong() * height.toLong()
    return pixels > 0 && usedPixels + pixels <= SHARE_TOTAL_IMAGE_PIXELS
}