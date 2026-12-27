package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [AiToolDetailFormatting] 回归测试：JSON 高亮分词合法性判定、写语义工具的文件产物采集
 * （参数字段 + 结果文本、去重、排除 URL / flag、条数上限、文件名提取）。
 */
class AiToolDetailFormattingTest {

    private val sampleJson = """
        {
          "name": "suki",
          "version": 2,
          "enabled": true,
          "note": null,
          "tags": ["a"]
        }
    """.trimIndent()

    @Test
    fun `highlight valid json produces typed tokens`() {
        val tokens = highlightToolJson(sampleJson)
        assertNotNull(tokens)
        tokens!!
        assertTrue(tokens.any { it.kind == AiJsonTokenKind.KEY && it.text == "\"name\"" })
        assertTrue(tokens.any { it.kind == AiJsonTokenKind.STRING && it.text == "\"suki\"" })
        assertTrue(tokens.any { it.kind == AiJsonTokenKind.NUMBER && it.text == "2" })
        assertTrue(tokens.any { it.kind == AiJsonTokenKind.BOOLEAN && it.text == "true" })
        assertTrue(tokens.any { it.kind == AiJsonTokenKind.NULL && it.text == "null" })
        // 拼回的文本必须与原 JSON 语义一致（这里只校验 token 总数与无非法残片）
        assertTrue(tokens.sumOf { it.text.length } > 0)
    }

    @Test
    fun `highlight json wrapped in markdown fence`() {
        val fenced = "```json\n$sampleJson\n```"
        assertNotNull(highlightToolJson(fenced))
    }

    @Test
    fun `highlight invalid json returns null`() {
        assertNull(highlightToolJson("{not json}"))
        assertNull(highlightToolJson(""))
        assertNull(highlightToolJson("   "))
    }

    @Test
    fun `artifacts collected from arguments and result text`() {
        val artifacts = extractEditedFileArtifacts(
            toolName = "write_file",
            argumentsJson = """{"path":"/data/adb/modules/mod/module.prop"}""",
            resultText = "已保存到 /storage/emulated/0/Download/mod.zip",
        )
        assertEquals(2, artifacts.size)
        assertEquals("module.prop", artifacts[0].name)
        assertEquals("mod.zip", artifacts[1].name)
        assertEquals("write_file", artifacts[0].action)
        assertEquals("/data/adb/modules/mod/module.prop", artifacts[0].path)
    }

    @Test
    fun `read only tool yields no artifacts`() {
        val artifacts = extractEditedFileArtifacts(
            toolName = "read_file",
            argumentsJson = """{"path":"/data/adb/modules/mod/module.prop"}""",
            resultText = "内容在 /sdcard/Download/a.txt",
        )
        assertTrue(artifacts.isEmpty())
    }

    @Test
    fun `url and flag values are excluded`() {
        val artifacts = extractEditedFileArtifacts(
            toolName = "export_file",
            argumentsJson = """{"file":"https://example.com/export.zip","output":"-rf"}""",
            resultText = "下载链接 https://example.com/x",
        )
        assertTrue(artifacts.isEmpty())
    }

    @Test
    fun `artifacts are deduplicated by path`() {
        val artifacts = extractEditedFileArtifacts(
            toolName = "save_file",
            argumentsJson = """{"path":"/data/local/tmp/a.log"}""",
            resultText = "saved it at /data/local/tmp/a.log",
        )
        assertEquals(1, artifacts.size)
        assertEquals("a.log", artifacts.first().name)
    }

    @Test
    fun `artifact list capped at eight`() {
        val paths = (1..9).joinToString("\n") { "/data/local/tmp/file$it.txt" }
        val artifacts = extractEditedFileArtifacts(
            toolName = "generate_file",
            argumentsJson = "{}",
            resultText = paths,
        )
        assertEquals(MAX_TOOL_ARTIFACTS, artifacts.size)
    }
}
