package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiStarterCardsTest {

    @Test
    fun parsesFencedJsonAndSanitizesFields() {
        val raw = """
            ```json
            {"cards":[
              {"title":"**设备体检**","prompt":"帮我检查设备状态，有哪些没配好？","emoji":"📱"},
              {"title":"备份","prompt":"帮我备份模块配置","icon":"backup"},
              {"title":"未知图标","prompt":"检查一下系统日志并导出报告","icon":"not-an-icon"},
              {"title":"非法emoji","prompt":"帮我看看主题配色并换一个风格","emoji":"not an emoji"},
              {"title":"多词emoji","prompt":"检查已安装模块的兼容性","emoji":"📱 设备"}
            ]}
            ```
        """.trimIndent()
        val cards = parseAiStarterCards(raw)
        assertEquals(5, cards.size)
        assertEquals("设备体检", cards[0].title)
        assertEquals("帮我检查设备状态，有哪些没配好？", cards[0].prompt)
        assertEquals("📱", cards[0].emoji)
        assertEquals(AiPromptIcon.BACKUP.emoji, cards[1].emoji)
        assertEquals(AiPromptIcon.SPARKLE.emoji, cards[2].emoji)
        // emoji 字段不合法时按 icon 字段回落；没有可用分类时用 ✨。
        assertEquals(AiPromptIcon.SPARKLE.emoji, cards[3].emoji)
        assertEquals(AiPromptIcon.SPARKLE.emoji, cards[4].emoji)
        assertEquals(null, sanitizeStarterEmoji("abc"))
        assertEquals(null, sanitizeStarterEmoji("📱📦"))
        assertEquals(null, sanitizeStarterEmoji("\uFE0F"))
        assertEquals("🛡️", sanitizeStarterEmoji("🛡️"))
        assertEquals("👨‍💻", sanitizeStarterEmoji("👨‍💻"))
        assertEquals("🇨🇳", sanitizeStarterEmoji("🇨🇳"))
    }

    @Test
    fun acceptsBareArrayAndDropsInvalidOrExcludedEntries() {
        val raw = """
            [
              {"title":"设备体检","prompt":"检查设备状态"},
              {"title":"设备 体检","prompt":"重复标题应被丢弃"},
              {"title":"新卡片","prompt":"这是一条正常长度的提示词"},
              {"title":"","prompt":"没有标题"},
              {"title":"没提示","prompt":""},
              {"title":"{\"a\":1}","prompt":"提示词里不应该出现 JSON"},
              {"title":"短","prompt":"不行"}
            ]
        """.trimIndent()
        val cards = parseAiStarterCards(raw, excludedTitles = setOf("设备体检"))
        assertEquals(1, cards.size)
        assertEquals("新卡片", cards[0].title)
    }

    @Test
    fun truncatesOverlongPromptAndCapsCardCount() {
        val longPrompt = "帮我检查这台设备的隐藏环境状态并把每一项都解释清楚".repeat(10)
        val raw = buildString {
            append("[")
            repeat(10) { index ->
                if (index > 0) append(",")
                append("""{"title":"卡片$index","prompt":"第${index}项：$longPrompt","icon":"shield"}""")
            }
            append("]")
        }
        val cards = parseAiStarterCards(raw, maxCards = 8)
        assertEquals(8, cards.size)
        assertTrue(cards.all { it.prompt.length <= 140 })
        assertTrue(cards.all { it.emoji == AiPromptIcon.SHIELD.emoji })
    }

    @Test
    fun malformedJsonReturnsEmptyInsteadOfThrowing() {
        assertTrue(parseAiStarterCards("not json").isEmpty())
        assertTrue(parseAiStarterCards("{\"cards\":\"oops\"}").isEmpty())
        assertTrue(parseAiStarterCards("").isEmpty())
    }
}