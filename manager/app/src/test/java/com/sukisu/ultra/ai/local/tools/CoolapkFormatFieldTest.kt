package com.sukisu.ultra.ai.local.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// 短字段清洗 / 脱敏 / 帖子 ID 解析的口径约束：
// - 脱敏只留首尾两位，uid 与设备标识不原样进上下文；
// - 简介、说明这类短字段去 HTML、压单行后按统一上限截断；
// - 帖子 ID 只接受纯数字或 /feed/<id> 链接，不再从整段文案里抓任意长数字串（P3-31/P3-32）。
class CoolapkFormatFieldTest {

    @Test
    fun maskSecretKeepsOnlyHeadAndTail() {
        assertEquals("空", CoolapkFormat.maskSecret(""))
        assertEquals("1***", CoolapkFormat.maskSecret("12345"))
        assertEquals("12***12", CoolapkFormat.maskSecret("123456789012"))
    }

    @Test
    fun fieldLineStripsHtmlOneLineAndCapsLength() {
        val html = "<b>你好</b>\n世界\t第二段".repeat(30)
        val out = CoolapkFormat.fieldLine(html)
        // 换行 / 制表压成空格，HTML 标签被剥掉
        assertEquals(false, out.contains("<b>"))
        assertEquals(false, out.contains("\n"))
        // 超过上限时截断并带省略号，长度不超过上限 + 省略号
        assertEquals(true, out.length <= COOLAPK_FIELD_MAX + 1)
        assertEquals("…", out.takeLast(1))
    }

    @Test
    fun extractFeedIdAcceptsNumberOrFeedUrlOnly() {
        assertEquals(12345678L, CoolapkFormat.extractFeedId("12345678"))
        assertEquals(12345678L, CoolapkFormat.extractFeedId("https://www.coolapk.com/feed/12345678?from=share"))
        // 自由文案里的版本号、时间戳不再被当成帖子 ID
        assertNull(CoolapkFormat.extractFeedId("酷安版本 16.2.0 发布啦"))
        assertNull(CoolapkFormat.extractFeedId("分享于 2026-12-19 10:30:01，编号 1734567890123"))
        assertNull(CoolapkFormat.extractFeedId(""))
    }
}
