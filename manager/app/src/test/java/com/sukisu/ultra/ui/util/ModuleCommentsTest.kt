
package com.sukisu.ultra.ui.util

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [ModuleComments] 纯解析逻辑的单测：网络层不在单测里碰（依赖真机 OkHttp 调用栈），
 * 只保证「服务端 JSON → 数据类」的契约钉得死：字段名、默认值、楼中楼嵌套、游标。
 */
class ModuleCommentsTest {

    @Test
    fun `parseCommentPage maps comments cursor and replies`() {
        val body = JSONObject(
            """
            {
              "ok": true,
              "comments": [
                {
                  "id": "c1",
                  "uid": "10001",
                  "nickname": "xiaomo",
                  "avatar": "https://example.com/a1.png",
                  "content": "nice",
                  "created_at": "2026-11-14T08:00:00Z",
                  "replies": [
                    {
                      "id": "r1",
                      "uid": "10002",
                      "nickname": "chai",
                      "avatar": "",
                      "content": "same",
                      "reply_to_nickname": "xiaomo",
                      "created_at": "2026-11-14T09:00:00Z"
                    }
                  ]
                },
                {
                  "id": "c2",
                  "uid": "10003",
                  "nickname": "guest",
                  "avatar": "",
                  "content": "",
                  "created_at": "2026-11-14T07:00:00Z",
                  "replies": []
                }
              ],
              "next_cursor": "CUR-42"
            }
            """.trimIndent()
        )

        val page = ModuleComments.parseCommentPage(body)
        assertEquals(2, page.comments.size)
        assertEquals("CUR-42", page.nextCursor)

        val first = page.comments[0]
        assertEquals("c1", first.id)
        assertEquals("10001", first.uid)
        assertEquals("xiaomo", first.nickname)
        assertEquals("nice", first.content)
        assertEquals(1, first.replies.size)
        // 楼中楼的「@谁」前缀靠这个字段，服务端不给时为空串
        assertEquals("xiaomo", first.replies[0].replyToNickname)
        assertEquals("chai", first.replies[0].nickname)

        // 已删除的顶级评论：content 为空串，UI 层据此画「已删除」占位
        assertTrue(page.comments[1].content.isEmpty())
        assertEquals(0, page.comments[1].replies.size)
    }

    @Test
    fun `parseCommentPage tolerates missing cursor and null replies`() {
        val body = JSONObject(
            """
            {
              "ok": true,
              "comments": [
                {"id": "c1", "uid": "u", "nickname": "n", "content": "hello", "created_at": "2026-01-01T00:00:00Z"}
              ]
            }
            """.trimIndent()
        )

        val page = ModuleComments.parseCommentPage(body)
        assertEquals(1, page.comments.size)
        assertEquals("", page.nextCursor)
        assertEquals(0, page.comments[0].replies.size)
    }

    @Test
    fun `parseComment drops rows without id`() {
        val row = JSONObject("""{"uid": "u", "nickname": "n", "content": "x"}""")
        assertNull(ModuleComments.parseComment(row))
    }

    @Test
    fun `parseMyComment maps deleted flag and module binding`() {
        val pageJson = JSONObject(
            """
            {
              "ok": true,
              "comments": [
                {"id": "mc1", "module_id": "zygisk_assistant", "content": "good", "created_at": "2026-11-01T10:00:00Z", "deleted": false},
                {"id": "mc2", "module_id": "cert_bridge", "content": "x", "created_at": "2026-11-02T10:00:00Z", "deleted": true}
              ],
              "next_cursor": ""
            }
            """.trimIndent()
        )

        val rows = pageJson.optJSONArray("comments")!!
        val first = ModuleComments.parseMyComment(rows.optJSONObject(0)!!)!!
        val second = ModuleComments.parseMyComment(rows.optJSONObject(1)!!)!!
        assertEquals("zygisk_assistant", first.moduleId)
        assertEquals(false, first.deleted)
        assertEquals("cert_bridge", second.moduleId)
        assertEquals(true, second.deleted)
    }

    @Test
    fun `parsePostedComment reads the wrapped comment object`() {
        val body = JSONObject(
            """
            {
              "ok": true,
              "comment": {"id": "new1", "uid": "me", "nickname": "me", "content": "first!", "created_at": "2026-11-15T00:00:00Z", "replies": []}
            }
            """.trimIndent()
        )

        val posted = ModuleComments.parsePostedComment(body)!!
        assertEquals("new1", posted.id)
        assertEquals("me", posted.uid)
        assertEquals("me", posted.nickname)
        assertEquals("first!", posted.content)
        assertEquals(0, posted.replies.size)
    }

    @Test
    fun `comment page cache hits inside ttl and expires after it`() {
        ModuleComments.clearCommentPageCache()
        val page = ModuleComments.CommentPage(
            comments = listOf(
                ModuleComments.CommentItem(
                    id = "c1",
                    uid = "10001",
                    nickname = "xiaomo",
                    avatar = "",
                    content = "hello",
                    createdAt = "2026-11-15T00:00:00Z",
                )
            ),
            nextCursor = "CUR-2",
            total = 7,
        )
        val at = 10_000L
        ModuleComments.cacheCommentPage("mod_a", page, at)

        assertEquals(page, ModuleComments.cachedCommentPage("mod_a", at + 1L))
        // 过期后不再命中，且读取时顺手清掉（之后再从同一时刻前查也查不到）
        assertNull(
            ModuleComments.cachedCommentPage(
                "mod_a",
                at + ModuleComments.COMMENT_PAGE_CACHE_TTL_MS,
            )
        )
        assertNull(ModuleComments.cachedCommentPage("mod_a", at + 1L))

        ModuleComments.cacheCommentPage("mod_a", page, at)
        ModuleComments.invalidateCommentPage("mod_a")
        assertNull(ModuleComments.cachedCommentPage("mod_a", at + 1L))
    }

    // ── 静态评论快照：truncated 与回落决策 ─────────────────────────────────

    @Test
    fun `parseCommentPage reads truncated flag and defaults false`() {
        val truncated = ModuleComments.parseCommentPage(
            JSONObject(
                """
                {"ok":true,"comments":[{"id":"c1","uid":"u","nickname":"n","content":"x"}],
                 "next_cursor":"CUR-9","truncated":true}
                """.trimIndent(),
            ),
        )
        assertTrue(truncated.truncated)
        assertEquals("CUR-9", truncated.nextCursor)

        val normal = ModuleComments.parseCommentPage(
            JSONObject("""{"ok":true,"comments":[],"next_cursor":null}"""),
        )
        assertFalse(normal.truncated)
    }

    @Test
    fun `staticPageUsable decides worker fallback by truncation and cursor`() {
        // 未截断：直接用
        assertTrue(
            ModuleComments.staticPageUsable(
                ModuleComments.CommentPage(emptyList(), "", 0, truncated = false),
            ),
        )
        // 截断但有游标：首屏可用，翻页走 Worker
        assertTrue(
            ModuleComments.staticPageUsable(
                ModuleComments.CommentPage(emptyList(), "CUR-2", 0, truncated = true),
            ),
        )
        // 截断且无游标（字节截断、无法续翻）：整体回落 Worker 首屏
        assertFalse(
            ModuleComments.staticPageUsable(
                ModuleComments.CommentPage(emptyList(), "", 0, truncated = true),
            ),
        )
    }

    // ── /my-likes 整份集合解析与缓存 ────────────────────────────────────────

    @Test
    fun `parseMyLikes dedupes and tolerates missing or wrong typed ids`() {
        val ids = ModuleComments.parseMyLikes(
            JSONObject("""{"ok":true,"ids":["a","b","a"," c ","", 7, null]}"""),
        )
        // 非字符串元素（7/null）忽略；trim 后去重
        assertEquals(setOf("a", "b", "c"), ids)
        assertEquals(emptySet<String>(), ModuleComments.parseMyLikes(JSONObject("""{"ok":true}""")))
        assertEquals(emptySet<String>(), ModuleComments.parseMyLikes(JSONObject("""{"ids":"nope"}""")))
    }

    @Test
    fun `my likes cache is scoped by uid and ttl and cleared with like cache`() {
        ModuleComments.clearLikeStateCache()
        assertNull(ModuleComments.cachedMyLikedIds("u1"))

        val at = 5_000L
        ModuleComments.cacheMyLikes("u1", setOf("a", "b"), at)
        assertEquals(setOf("a", "b"), ModuleComments.cachedMyLikedIds("u1", at + 1L))
        // 换号读不到上一个人的集合
        assertNull(ModuleComments.cachedMyLikedIds("u2", at + 1L))
        // 过期失效
        assertNull(
            ModuleComments.cachedMyLikedIds("u1", at + ModuleComments.MY_LIKES_CACHE_TTL_MS),
        )

        ModuleComments.cacheMyLikes("u1", setOf("a"), at)
        // 写操作乐观更新：点赞加入、取消移除
        ModuleComments.applyMyLikeWrite("b", true)
        assertEquals(setOf("a", "b"), ModuleComments.cachedMyLikedIds("u1", at + 1L))
        ModuleComments.applyMyLikeWrite("a", false)
        assertEquals(setOf("b"), ModuleComments.cachedMyLikedIds("u1", at + 1L))

        // 没有已加载集合时写操作不误建缓存
        ModuleComments.clearMyLikes()
        ModuleComments.applyMyLikeWrite("z", true)
        assertNull(ModuleComments.cachedMyLikedIds("u1", at + 1L))

        // clearLikeStateCache 同时清整份集合（换号/登出）
        ModuleComments.cacheMyLikes("u1", setOf("a"), at)
        ModuleComments.clearLikeStateCache()
        assertNull(ModuleComments.cachedMyLikedIds("u1", at + 1L))
    }

    @Test
    fun `cacheMyLikes drops stale per-module fallback like cache`() {
        ModuleComments.clearLikeStateCache()
        // 模拟 /my-likes 失败时逐枚 GET /likes 回落写入的旧结论（m1 当时未赞）
        ModuleComments.cacheLikeState("m1", ModuleComments.LikeState(liked = false, likeCount = 7))
        assertEquals(7, ModuleComments.cachedLikeState("m1")?.likeCount)

        // 整份集合成功落地（m1 实际已赞）：旧的逐枚结论必须作废，
        // 否则列表 collector 可能用旧缓存把整份集合里的红心改回去
        ModuleComments.cacheMyLikes("u1", setOf("m1"), 1_000L)
        assertNull(ModuleComments.cachedLikeState("m1"))
        assertEquals(setOf("m1"), ModuleComments.cachedMyLikedIds("u1", 1_001L))

        ModuleComments.clearLikeStateCache()
    }

    @Test
    fun `guest like state never marks liked and keeps index count`() {
        val guest = ModuleComments.guestLikeState(128)
        assertFalse(guest.liked)
        assertEquals(128, guest.likeCount)
        // 负数计数兜底为 0，不把 -1（未知）写进 UI
        assertEquals(0, ModuleComments.guestLikeState(-1).likeCount)
    }
}