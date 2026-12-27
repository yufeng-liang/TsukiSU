package com.sukisu.ultra.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 多选分享的纯选择逻辑测试。
 *
 * 覆盖：本地路径收集与顺序、去重、远程 / content 路径丢弃、选择切换、全选上限、按候选顺序回选。
 * 实际文件分享依赖 FileProvider 与设备，不在单测范围。
 */
class AiMultiImageShareTest {

    private fun message(
        id: String,
        imagePath: String? = null,
        imagePaths: List<String> = emptyList(),
    ) = AiChatMessage(
        id = id,
        role = AiMessageRole.TOOL,
        content = "",
        imagePath = imagePath,
        imagePaths = imagePaths,
    )

    @Test
    fun `collect keeps local paths in occurrence order and dedupes`() {
        val messages = listOf(
            message("m1", imagePath = "/cache/ai-generated-a.png"),
            message("m2", imagePaths = listOf("/cache/mcp/b.jpg", "/cache/ai-generated-a.png")),
            message("m3", imagePaths = listOf("   ", "/cache/mcp/c.jpg")),
        )

        val collected = collectShareableImages(messages)

        assertEquals(
            listOf("/cache/ai-generated-a.png", "/cache/mcp/b.jpg", "/cache/mcp/c.jpg"),
            collected,
        )
    }

    @Test
    fun `collect drops http https and content schemes`() {
        val messages = listOf(
            message(
                "m1",
                imagePaths = listOf(
                    "https://example.com/a.png",
                    "http://example.com/b.jpg",
                    "content://media/external/images/c.jpg",
                    "/cache/local/d.png",
                ),
            ),
        )

        assertEquals(listOf("/cache/local/d.png"), collectShareableImages(messages))
    }

    @Test
    fun `collect caps at max images`() {
        val messages = listOf(
            message("m1", imagePaths = (1..25).map { "/cache/img-$it.png" }),
        )

        val collected = collectShareableImages(messages, max = 20)

        assertEquals(20, collected.size)
        assertEquals("/cache/img-1.png", collected.first())
        assertEquals("/cache/img-20.png", collected.last())
    }

    @Test
    fun `toggle adds and removes selection without exceeding max`() {
        var selected: Set<String> = emptySet()
        selected = toggleSelection(selected, "/a.png", max = 2)
        selected = toggleSelection(selected, "/b.png", max = 2)
        assertEquals(setOf("/a.png", "/b.png"), selected)

        // 已选再次点按取消；超上限的新路径加入被忽略。
        selected = toggleSelection(selected, "/a.png", max = 2)
        assertEquals(setOf("/b.png"), selected)
        selected = toggleSelection(selected, "/c.png", max = 2)
        assertEquals(setOf("/b.png", "/c.png"), selected)

        // 再次点已选中的路径是取消；名额释放后还能加入新路径。
        selected = toggleSelection(selected, "/b.png", max = 2)
        assertEquals(setOf("/c.png"), selected)
        selected = toggleSelection(selected, "/d.png", max = 2)
        assertEquals(setOf("/c.png", "/d.png"), selected)
    }

    @Test
    fun `selectAll respects max and selectedPathsInOrder follows candidate order`() {
        val paths = (1..5).map { "/cache/img-$it.png" }
        val all = selectAll(paths, max = 3)

        assertEquals(setOf("/cache/img-1.png", "/cache/img-2.png", "/cache/img-3.png"), all)

        val ordered = selectedPathsInOrder(paths, setOf("/cache/img-5.png", "/cache/img-2.png"))
        assertEquals(listOf("/cache/img-2.png", "/cache/img-5.png"), ordered)
    }

    @Test
    fun `empty input yields empty selection`() {
        assertTrue(collectShareableImages(emptyList()).isEmpty())
        assertTrue(selectedPathsInOrder(emptyList(), emptySet()).isEmpty())
        assertFalse(selectAll(emptyList()).isNotEmpty())
    }
}
