package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 只测纯逻辑的 match/打分：不联网，条目由测试自己构造。
 * 真实的 chunqiu-answers.json 结构见 DetectorAnswer。
 */
class DetectorAnswersTest {

    private fun entry(
        id: String,
        title: String,
        chapter: String = "一、属性与系统状态",
        aliases: List<String> = emptyList(),
        detect: String = "",
        cause: String = "",
    ) = DetectorAnswer(
        id = id,
        title = title,
        aliases = aliases,
        chapter = chapter,
        detect = detect,
        cause = cause,
    )

    @Test
    fun exactTitleOutranksAliasHeavyEntry() {
        val exact = entry("a", "TEE 损坏")
        val aliasHeavy = entry(
            id = "b",
            title = "ZZZZZZ",
            chapter = "七、Keystore 与密钥证明",
            aliases = listOf("tee", "root", "magisk", "xposed", "abcd"),
        )
        // 别名条目只靠 "tee" 拿 20 分过阈值，但必须排在标题精确命中的条目之后。
        val hits = DetectorAnswers.match("TEE 损坏", listOf(aliasHeavy, exact))
        assertEquals(listOf("a", "b"), hits.map { it.id })
    }

    @Test
    fun aliasAccumulationIsCapped() {
        // 5 个 alias 全部命中：未封顶会是 100，封顶 60 后仍低于标题包含的 100。
        val aliasHeavy = entry(
            id = "b",
            title = "ZZZZZZ",
            aliases = listOf("root", "tee", "magisk", "xposed", "abcd"),
        )
        val titleHit = entry("a", "root tee")
        val hits = DetectorAnswers.match("root tee magisk xposed abcd", listOf(aliasHeavy, titleHit))
        assertEquals(listOf("a", "b"), hits.map { it.id })
        // 单靠 alias 也能过阈值，不至于因为压 alias 就完全搜不到。
        assertEquals(
            listOf("b"),
            DetectorAnswers.match("root tee magisk xposed abcd", listOf(aliasHeavy)).map { it.id },
        )
    }

    @Test
    fun aliasOnlyBelowThresholdIsDropped() {
        // 单字符 alias 不计分（数据里也存在这种短别名），标题又不沾边，应低于阈值。
        val noise = entry("a", "ZZZZZZ", aliases = listOf("a"))
        assertTrue(DetectorAnswers.match("abcd", listOf(noise)).isEmpty())
    }

    @Test
    fun blankQueryReturnsNothing() {
        assertTrue(DetectorAnswers.match("   ", listOf(entry("a", "root"))).isEmpty())
    }

    @Test
    fun foldsSameFamilyVariantsInOneChapter() {
        val entries = listOf(
            entry("a", "Mount Detector(2)", chapter = "二、挂载视图与文件系统一致性"),
            entry("b", "Mount Detector(3)", chapter = "二、挂载视图与文件系统一致性"),
            entry("c", "Mount Detector(4)", chapter = "二、挂载视图与文件系统一致性"),
        )
        assertEquals(listOf("a"), DetectorAnswers.match("Mount Detector", entries).map { it.id })
    }

    @Test
    fun keepsSimilarTitlesFromDifferentChapters() {
        val entries = listOf(
            entry("a", "Miscellaneous Check(2)", chapter = "十、其它"),
            entry("b", "Miscellaneous Check(4/5/6/7/8/9)", chapter = "二、挂载视图与文件系统一致性"),
        )
        assertEquals(
            listOf("a", "b"),
            DetectorAnswers.match("Miscellaneous Check", entries).map { it.id },
        )
    }

    @Test
    fun capsResultsPerChapter() {
        val entries = listOf(
            entry("a", "属性异常 A", aliases = listOf("属性异常")),
            entry("b", "属性异常 B", aliases = listOf("属性异常")),
            entry("c", "属性异常 C", aliases = listOf("属性异常")),
        )
        assertEquals(2, DetectorAnswers.match("属性异常", entries).size)
    }

    @Test
    fun respectsLimit() {
        val entries = (0..5).map { index ->
            entry("id$index", "红项$index", chapter = "章节$index", aliases = listOf("红项"))
        }
        assertEquals(3, DetectorAnswers.match("红项", entries, limit = 3).size)
        assertEquals(5, DetectorAnswers.match("红项", entries).size)
    }

    @Test
    fun parsesLiveMarkdownIntoEntries() {
        val md = """
            # 春秋检测项解决方案（跟进最新版本）中文版

            > 核对版本：4.6.6（79）更新：2026-12-12

            ## 说明与反馈

            <details><summary><b>声明</b></summary>
            前端声明
            </details>

            ## 检测项正文

            ## 一、属性、构建信息与文本配置

            <details><summary><b>Bootloader unlock / 解锁属性</b></summary>

            #### 检测方式

            读取 `ro.boot.flash.locked` 等属性。

            #### 解决办法

            - **真解锁设备**：隐藏解锁状态。

            </details>

            <details><summary><b>待补充项</b></summary>

            待补充

            </details>

            ## 附录

            <details><summary><b>附录 A：风险包名</b></summary>

            不应进入结果

            </details>
        """.trimIndent()

        val (version, date) = DetectorAnswers.parseMarkdownHeader(md)
        assertEquals("4.6.6（79）", version)
        assertEquals("2026-12-12", date)

        val entries = DetectorAnswers.parseMarkdown(md)
        assertEquals(listOf("Bootloader unlock / 解锁属性", "待补充项"), entries.map { it.title })

        val first = entries[0]
        assertEquals("一、属性、构建信息与文本配置", first.chapter)
        assertTrue(first.detect.contains("ro.boot.flash.locked"))
        assertTrue(first.fix.any { it.contains("隐藏解锁状态") })
        assertTrue("unlocked" in first.deviceTypes)
        assertTrue("ro.boot.flash.locked" in first.aliases)
        assertTrue("Bootloader unlock / 解锁属性" in first.aliases)

        val second = entries[1]
        assertTrue(second.detect.isBlank())
        assertTrue(second.fix.first().contains("待补充"))
        assertTrue(entries.none { it.title.contains("附录") })
    }

    @Test
    fun parsesInlineBoldLabelsAndFallbackChapters() {
        val md = """
            ## 一、属性、构建信息与文本配置

            <details><summary><b>kernelsu detected</b></summary>

            **检测方式：**
            检测到内核模块痕迹

            **解决办法：**
            更新管理器至最新 CI

            </details>
        """.trimIndent()

        val entries = DetectorAnswers.parseMarkdown(md)
        assertEquals(1, entries.size)
        val only = entries.single()
        assertEquals("一、属性、构建信息与文本配置", only.chapter)
        assertEquals("检测到内核模块痕迹", only.detect)
        assertTrue(only.cause.isBlank())
        assertTrue(only.fix.any { it.contains("更新管理器") })
        assertTrue(only.id.isNotBlank())
    }

    @Test
    fun stripsVersionAnnotationFromTitleAndKeepsAlias() {
        val md = """
            ## 检测项正文

            ## 六、用户态 Root 与进程异常

            <details><summary><b>检测未完成（151 · 4.6.5 新增）</b></summary>

            #### 检测方式

            检测器未能在限定时间内完成检查。

            #### 解决办法

            重新运行检测并放行后台权限。

            </details>
        """.trimIndent()

        val entries = DetectorAnswers.parseMarkdown(md)
        assertEquals(1, entries.size)
        val only = entries.single()
        assertEquals("检测未完成", only.title)
        assertTrue("检测未完成（151 · 4.6.5 新增）" in only.aliases)
        // 检测器界面上显示的是不带版本标注的红项原文，必须能检索到这一条。
        assertEquals(1, DetectorAnswers.match("检测未完成", entries).size)
        // 粘贴手册里带标注的完整标题也能命中。
        assertEquals(1, DetectorAnswers.match("检测未完成（151 · 4.6.5 新增）", entries).size)
    }
}
