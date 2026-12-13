package com.sukisu.ultra.ui.screen.modulerepo

import android.content.Context
import androidx.core.content.edit
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.util.ModuleComments
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 评论草稿的本地持久化（SharedPreferences）。
 *
 * 背景：评论输入框原先只活在 Composable 的 remember 里，切页面、进程重建（系统回收后
 * 回来）就丢。这里按「模块 id + 版本」为键把未提交的草稿落盘，提交成功后清掉该键；
 * 两个主题（Material / Miuix）共用这一份存储，不各自记一份。
 *
 * ── 容量与清理 ────────────────────────────────────────────────────────────────
 *
 * 草稿只是临时输入，不是历史记录：最多保留 [MAX_DRAFTS] 条，超出时按保存时间最早的
 * 优先剔除（LRU 式淘汰）。每条文本再按评论长度上限截一道，避免一条超长输入把 prefs
 * 撑大。条目损坏（JSON 解析不出）时按「没存过」处理，并顺手删掉坏键，不留半截数据。
 *
 * 只存草稿文本，键里带身份维度（见 [scopedKey]）：换账号 / 登出后再回到同一模块，
 * 不会看到上一个人没提交完的内容。身份拿不到（游客）时用固定标记 `anon` 单独隔离。
 */
object CommentDraftStore {

    private const val PREFS_NAME = "comment_drafts"
    private const val KEY_PREFIX = "draft:"

    /** 身份拿不到时（未登录）的占位标记；和真实 UID 分桶，互不干扰。 */
    private const val IDENTITY_ANONYMOUS = "anon"

    /** 最多记住多少条草稿；超出按 savedAt 最旧的淘汰。 */
    private const val MAX_DRAFTS = 30

    private const val KEY_SAVED_AT = "savedAt"
    private const val KEY_TEXT = "text"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * 拼一个草稿键（只到模块维度）：模块 id 为空时退化成只用版本，两者都空时返回空串
     * （调用方不存草稿）。落盘用的完整键还要再拼上身份，见 [scopedKey]。
     */
    fun draftKey(moduleId: String, version: String): String {
        val id = moduleId.trim()
        val ver = version.trim()
        return when {
            id.isNotEmpty() && ver.isNotEmpty() -> "$KEY_PREFIX$id@$ver"
            id.isNotEmpty() -> "$KEY_PREFIX$id"
            ver.isNotEmpty() -> "$KEY_PREFIX$ver"
            else -> ""
        }
    }

    /**
     * 把模块维度的键加上身份前缀：`draft:<身份>:<id@版本>`。
     *
     * 身份为空（游客 / 会话还没读到）时统一落进 `anon` 桶，避免「没登录的人」和「上一个人」
     * 共用一格。老版本留下的无身份键（`draft:<id@版本>`）不再被读取，交给上面的容量淘汰清掉。
     */
    private fun scopedKey(draftKey: String, identity: String): String {
        if (draftKey.isEmpty()) return ""
        val tag = identity.trim().ifEmpty { IDENTITY_ANONYMOUS }
        return "$KEY_PREFIX$tag:${draftKey.removePrefix(KEY_PREFIX)}"
    }

    /** 读取草稿；没有、损坏或键为空时返回空串。 */
    suspend fun load(draftKey: String, identity: String = ""): String {
        val key = scopedKey(draftKey, identity)
        if (key.isEmpty()) return ""
        return withContext(Dispatchers.IO) {
            runCatching {
                val raw = prefs(ksuApp).getString(key, null) ?: return@runCatching ""
                val entry = JSONObject(raw)
                entry.optString(KEY_TEXT)
            }.getOrElse {
                // 坏条目：删掉，别让它一直占容量。
                runCatching { prefs(ksuApp).edit { remove(key) } }
                ""
            }
        }
    }

    /**
     * 保存草稿；传入空串等于清掉该键。超出容量先淘汰最旧的一条，再写新的。
     */
    suspend fun save(draftKey: String, identity: String = "", text: String) {
        val key = scopedKey(draftKey, identity)
        if (key.isEmpty()) return
        withContext(Dispatchers.IO) {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) {
                prefs(ksuApp).edit { remove(key) }
                return@withContext
            }
            val clipped = clippedToLimit(trimmed)
            val editor = prefs(ksuApp).edit()
            // 容量守卫：现有条数超过上限时，按 savedAt 升序删掉最旧的，直到只剩上限 -1。
            val all = prefs(ksuApp).all
            val stale = all.keys
                .filter { it.startsWith(KEY_PREFIX) && it != key }
                .map { existing ->
                    val savedAt = runCatching {
                        JSONObject(all[existing] as? String ?: "{}").optLong(KEY_SAVED_AT, 0L)
                    }.getOrDefault(0L)
                    existing to savedAt
                }
                .sortedBy { it.second }
            val excess = stale.size - (MAX_DRAFTS - 1)
            if (excess > 0) {
                stale.take(excess).forEach { (existing, _) -> editor.remove(existing) }
            }
            val entry = JSONObject()
                .put(KEY_SAVED_AT, System.currentTimeMillis())
                .put(KEY_TEXT, clipped)
            editor.putString(key, entry.toString())
            editor.apply()
        }
    }

    /** 提交成功后清掉该模块的草稿。 */
    suspend fun clear(draftKey: String, identity: String = "") {
        val key = scopedKey(draftKey, identity)
        if (key.isEmpty()) return
        withContext(Dispatchers.IO) {
            prefs(ksuApp).edit { remove(key) }
        }
    }

    private fun clippedToLimit(text: String): String {
        val limit = ModuleComments.MAX_COMMENT_LENGTH
        if (ModuleComments.codePointLength(text) <= limit) return text
        val builder = StringBuilder()
        var count = 0
        var i = 0
        while (i < text.length && count < limit) {
            val cp = text.codePointAt(i)
            builder.appendCodePoint(cp)
            i += Character.charCount(cp)
            count++
        }
        return builder.toString()
    }
}
