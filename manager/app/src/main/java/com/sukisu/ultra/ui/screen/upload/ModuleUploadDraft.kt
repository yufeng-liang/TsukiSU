package com.sukisu.ultra.ui.screen.upload

import android.content.Context
import com.sukisu.ultra.ksuApp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 投稿表单的私有草稿：进程被杀 / 重建后不丢「挑了哪几个包、填了哪些出处链接」。
 *
 * ── 边界（刻意不记的东西）─────────────────────────────────────────────────────
 *
 * 下面这些**绝不**进草稿：
 * - `nonce`、会话令牌、身份验证串、口令确认标记（`confirmedSetKey`）：凭据与承诺，
 *   取舍见 [ModuleUploadPrefs]；草稿里放一份等于把能冒充身份的东西复制到第二处。
 * - 勾选承诺（`consent`）：这一次上传的知情确认，恢复后默认回到未勾，不能跨进程
 *   替用户提前签字。
 * - 收录状态 / 归属结论：服务端读数，恢复后由 `checkManual` 重新问一遍，不照搬旧结论。
 *
 * 草稿只写应用私有 prefs（不进云备份）；提交成功后立刻清掉，避免下一批把上一批的
 * 出处又带一遍。
 */
object ModuleUploadDraft {

    private const val PREFS_NAME = "module_upload_draft"
    private const val KEY_ITEMS = "items_v1"

    /** 把当前表单的包与可编辑字段写进草稿；列表为空时清掉草稿。 */
    fun save(items: List<UploadZip>) {
        val prefs = runCatching {
            ksuApp.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }.getOrNull() ?: return
        // 远程仓库导入项（remote != null）本机没有文件、票据也只在服务端短期有效，
        // 不进草稿：进程重建后直接丢弃，用户重新获取即可。只持久化本地 zip。
        val localItems = items.filterNot { it.remote != null }
        if (localItems.isEmpty()) {
            runCatching { prefs.edit().remove(KEY_ITEMS).apply() }
            return
        }
        val arr = JSONArray()
        localItems.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("path", item.path)
                    put("fileName", item.fileName)
                    put("id", item.id)
                    put("name", item.name)
                    put("version", item.version)
                    put("versionCode", item.versionCode)
                    put("author", item.author)
                    put("description", item.description)
                    put("sha256", item.sha256)
                    put("sizeBytes", item.sizeBytes)
                    put("source", item.source)
                    put("authorCoolapkUrl", item.authorCoolapkUrl)
                    put("authorGithubUrl", item.authorGithubUrl)
                    put("repoUrl", item.repoUrl)
                    put("indexRepoUrl", item.indexRepoUrl)
                    put("indexAuthorCoolapkUrl", item.indexAuthorCoolapkUrl)
                    put("indexAuthorGithubUrl", item.indexAuthorGithubUrl)
                    put("updateJson", item.updateJson)
                    put("repoFromUpdate", item.repoFromUpdate)
                },
            )
        }
        runCatching { prefs.edit().putString(KEY_ITEMS, arr.toString()).apply() }
    }

    /**
     * 读回草稿；只保留暂存文件仍然存在的那几枚。文件已经被清掉 / 换了路径的那枚直接
     * 丢弃 —— 恢复一个指向空文件的包，表单上只会显示一个坏条目。
     */
    fun restore(): List<UploadZip> {
        val raw = runCatching {
            ksuApp.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_ITEMS, null)
        }.getOrNull() ?: return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = runCatching { arr.getJSONObject(i) }.getOrNull() ?: continue
                val path = obj.string("path")
                // 显式跳过远程项的合成键与任何带 remote 标记的脏数据：草稿从不写它们，
                // 这里再挡一道，避免把 `remote:<ticket>` 当成文件路径去 File(...).isFile。
                if (obj.optBoolean("remote", false) ||
                    path.startsWith(RemoteZip.PATH_PREFIX) ||
                    path.isEmpty() || !File(path).isFile
                ) {
                    continue
                }
                add(
                    UploadZip(
                        path = path,
                        fileName = obj.string("fileName"),
                        id = obj.string("id"),
                        name = obj.string("name"),
                        version = obj.string("version"),
                        versionCode = obj.long("versionCode"),
                        author = obj.string("author"),
                        description = obj.string("description"),
                        sha256 = obj.string("sha256"),
                        sizeBytes = obj.long("sizeBytes"),
                        source = obj.string("source"),
                        authorCoolapkUrl = obj.string("authorCoolapkUrl"),
                        authorGithubUrl = obj.string("authorGithubUrl"),
                        repoUrl = obj.string("repoUrl"),
                        indexRepoUrl = obj.string("indexRepoUrl"),
                        indexAuthorCoolapkUrl = obj.string("indexAuthorCoolapkUrl"),
                        indexAuthorGithubUrl = obj.string("indexAuthorGithubUrl"),
                        updateJson = obj.string("updateJson"),
                        repoFromUpdate = obj.string("repoFromUpdate"),
                        // 状态 / 归属 / 承诺 / 口令全部回到默认，不照搬旧结论。
                    ),
                )
            }
        }
    }

    /** 提交成功后调用：草稿不再有意义，留着只会污染下一批。 */
    fun clear() {
        runCatching {
            ksuApp.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().remove(KEY_ITEMS).apply()
        }
    }

    private fun JSONObject.string(key: String): String =
        runCatching { optString(key, "") }.getOrDefault("").orEmpty()

    private fun JSONObject.long(key: String): Long =
        runCatching { optLong(key, 0L) }.getOrDefault(0L)
}
