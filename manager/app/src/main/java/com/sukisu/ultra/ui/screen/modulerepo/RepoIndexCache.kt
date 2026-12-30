package com.sukisu.ultra.ui.screen.modulerepo

import android.util.Log
import com.sukisu.ultra.data.model.Author
import com.sukisu.ultra.data.model.AutoCheckInfo
import com.sukisu.ultra.data.model.MmrlModuleInfo
import com.sukisu.ultra.data.model.MmrlVersion
import com.sukisu.ultra.data.model.RegistryModuleInfo
import com.sukisu.ultra.data.model.ReleaseAsset
import com.sukisu.ultra.data.model.RepoModule
import com.sukisu.ultra.ksuApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * 商店索引的磁盘快照（私有文件，JSON）。
 *
 * 背景：索引整份从网络拉，冷启动 / 断网时没有任何本地兜底，只能看空列表或错误页。
 * 这里在一次成功拉取后把模块列表写一份到私有文件；启动时先读快照垫底并打「离线/缓存」
 * 标记，网络回来再覆盖。
 *
 * ── 失效与安全 ────────────────────────────────────────────────────────────────
 *
 * - 损坏 / 解析不出的快照直接删掉，不崩、不留半截；
 * - 超过 [MAX_BYTES] 的文件视为被替换或异常，删除后回退到无缓存；
 * - 超过 [TTL_MS]（7 天）视为过期，删除重拉；
 * - 空列表不写快照：远端临时故障返回空数组不能盖掉上一次的好缓存。
 *
 * 只缓存列表渲染用得到的字段；详情页 README / RELEASES 是进页面后另外拉的，不进这份快照。
 * 不做增量分页（分页属于已判定「不做」的范围）。
 */
object RepoIndexCache {

    private const val TAG = "RepoIndexCache"

    private const val FILE_NAME = "repo-index-cache.json"

    /** 快照超过这个大小直接丢弃：正常索引几百条也就几百 KB。 */
    private const val MAX_BYTES = 4L * 1024 * 1024

    /** 磁盘快照保留 7 天，过期视为没有缓存。 */
    private const val TTL_MS = 7L * 24 * 60 * 60 * 1000

    /**
     * 快照结构版本；旧版本解析不出就整份丢弃。
     *
     * v2：模块新增 `updateJson`（投稿时从更新地址推断源码仓库的兜底线索），
     * 旧快照没有该键，升版本让旧缓存直接重拉而不是带着空字段继续用。
     * v3：模块新增 `iconUrl`（列表图标地址），同样让没有图标的旧快照直接重拉一次，
     * 免得升级后首屏一直等到下次联网刷新才出图标。
     */
    private const val SCHEMA_VERSION = 3

    private const val KEY_SCHEMA = "schemaVersion"
    private const val KEY_SAVED_AT = "savedAt"
    private const val KEY_COUNT = "moduleCount"
    private const val KEY_MODULES = "modules"

    /** 一次成功拉取后的索引快照。 */
    data class Snapshot(val modules: List<RepoModule>, val savedAt: Long)

    private fun cacheFile(): File = File(ksuApp.filesDir, FILE_NAME)

    /**
     * 读磁盘快照；命中返回垫底列表与保存时间，未命中 / 损坏 / 过期 / 超大返回 null。
     * 读文件在 IO 线程做，不在主线程碰磁盘。
     */
    suspend fun peek(): Snapshot? = withContext(Dispatchers.IO) {
        runCatching {
            val file = cacheFile()
            if (!file.isFile) return@runCatching null
            if (file.length() > MAX_BYTES) {
                Log.w(TAG, "索引快照超过 ${MAX_BYTES / 1024}KB，已删除（${file.length()} bytes）")
                runCatching { file.delete() }
                return@runCatching null
            }
            val wrapper = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return@runCatching null
            if (wrapper.optInt(KEY_SCHEMA, 0) != SCHEMA_VERSION) return@runCatching null
            val savedAt = wrapper.optLong(KEY_SAVED_AT, 0L)
            if (savedAt <= 0L || System.currentTimeMillis() - savedAt > TTL_MS) {
                Log.w(TAG, "索引快照已过期，删除后重新拉取")
                runCatching { file.delete() }
                return@runCatching null
            }
            val arr = wrapper.optJSONArray(KEY_MODULES) ?: JSONArray()
            val list = ArrayList<RepoModule>(arr.length())
            for (i in 0 until arr.length()) {
                val row = arr.optJSONObject(i) ?: continue
                decodeModule(row)?.let { list.add(it) }
            }
            if (list.isEmpty()) return@runCatching null
            Snapshot(list, savedAt)
        }.getOrNull()
    }

    /**
     * 写一份索引快照。空列表不覆盖已有好缓存；写盘失败只记日志，不影响本次界面。
     */
    suspend fun save(modules: List<RepoModule>) {
        if (modules.isEmpty()) return
        withContext(Dispatchers.IO) {
            runCatching {
                val arr = JSONArray()
                modules.forEach { arr.put(encodeModule(it)) }
                val wrapper = JSONObject()
                    .put(KEY_SCHEMA, SCHEMA_VERSION)
                    .put(KEY_SAVED_AT, System.currentTimeMillis())
                    .put(KEY_COUNT, arr.length())
                    .put(KEY_MODULES, arr)
                cacheFile().writeText(wrapper.toString())
            }.onFailure { Log.w(TAG, "写入索引快照失败", it) }
        }
    }

    // ---- RepoModule 编解码 -----------------------------------------------------

    // 编解码本身是纯函数（不碰文件 / ksuApp），放开到 internal 供 JVM 单测做往返验证。
    internal fun encodeModule(m: RepoModule): JSONObject {
        val json = JSONObject()
        json.put("moduleId", m.moduleId)
        json.put("moduleName", m.moduleName)
        json.put("authors", m.authors)
        json.put("summary", m.summary)
        json.put("metamodule", m.metamodule)
        json.put("zygisk", m.zygisk)
        json.put("stargazerCount", m.stargazerCount)
        json.put("likes", m.likes)
        json.put("updatedAt", m.updatedAt)
        json.put("createdAt", m.createdAt)
        json.put("latestRelease", m.latestRelease)
        json.put("latestReleaseTime", m.latestReleaseTime)
        json.put("latestVersionCode", m.latestVersionCode)
        json.put("latestPrerelease", m.latestPrerelease)
        json.put("sourceId", m.sourceId)
        json.put("sourceName", m.sourceName)
        json.put("source", m.source)
        json.put("uploader", m.uploader)
        json.put("coolapkUid", m.coolapkUid)
        json.put("submittedAt", m.submittedAt)
        json.put("authorCoolapkUrl", m.authorCoolapkUrl)
        json.put("authorGithubUrl", m.authorGithubUrl)
        json.put("repoUrl", m.repoUrl)
        json.put("updateJson", m.updateJson)
        // null 时 put 会直接移除该键，反序列化按缺省 null 处理（与 zipUrlFallback 同写法）。
        json.put("iconUrl", m.iconUrl)
        json.put("repoVerified", m.repoVerified)
        json.put("verified", m.verified)
        json.put("repoCheckedAt", m.repoCheckedAt)
        json.put("repoLicense", m.repoLicense)
        json.put("repoCoversLatest", m.repoCoversLatest)

        m.autoCheck?.let { autoCheck ->
            val featuresArr = JSONArray()
            autoCheck.features.forEach { featuresArr.put(it) }
            json.put(
                "autoCheck",
                JSONObject()
                    .put("risk", autoCheck.risk)
                    .put("features", featuresArr)
                    .put("checkedAt", autoCheck.checkedAt)
            )
        }

        val authorsArr = JSONArray()
        m.authorList.forEach { authorsArr.put(JSONObject().put("name", it.name).put("link", it.link)) }
        json.put("authorList", authorsArr)

        val alternatesArr = JSONArray()
        m.alternateSourceNames.forEach { alternatesArr.put(it) }
        json.put("alternateSourceNames", alternatesArr)

        m.latestAsset?.let { asset ->
            json.put(
                "latestAsset",
                JSONObject()
                    .put("name", asset.name)
                    .put("downloadUrl", asset.downloadUrl)
                    .put("size", asset.size)
                    .put("sha256", asset.sha256)
            )
        }

        m.mmrl?.let { mmrl ->
            val versionsArr = JSONArray()
            mmrl.versions.forEach { v ->
                versionsArr.put(
                    JSONObject()
                        .put("version", v.version)
                        .put("versionCode", v.versionCode)
                        .put("timestamp", v.timestamp)
                        .put("time", v.time)
                        .put("zipUrl", v.zipUrl)
                        .put("zipUrlFallback", v.zipUrlFallback)
                        .put("changelogUrl", v.changelogUrl)
                        .put("size", v.size)
                        .put("repoTag", v.repoTag)
                        .put("repoDigest", v.repoDigest)
                        .put("sha256", v.sha256)
                        .put("auto", v.auto)
                        .put("autoVia", v.autoVia)
                        .put("prerelease", v.prerelease)
                )
            }
            json.put(
                "mmrl",
                JSONObject()
                    .put("readmeUrl", mmrl.readmeUrl)
                    .put("supportUrl", mmrl.supportUrl)
                    .put("versions", versionsArr)
            )
        }

        m.registry?.let { registry ->
            json.put(
                "registry",
                JSONObject()
                    .put("baseUrl", registry.baseUrl)
                    .put("detailUrl", registry.detailUrl)
            )
        }
        return json
    }

    private fun decodeAutoCheck(row: JSONObject?): AutoCheckInfo? {
        if (row == null) return null
        val risk = row.optString("risk", "").trim().lowercase(Locale.ROOT)
        if (risk !in AutoCheckInfo.RISKS) return null
        val checkedAt = row.optLong("checkedAt", 0L)
        if (checkedAt <= 0L) return null
        val keys = HashSet<String>()
        val arr = row.optJSONArray("features")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                arr.optString(i, "").trim().takeIf { it in AutoCheckInfo.FEATURE_KEYS }?.let { keys.add(it) }
            }
        }
        return AutoCheckInfo(
            risk = risk,
            features = AutoCheckInfo.FEATURE_KEYS.filter { it in keys },
            checkedAt = checkedAt,
        )
    }

    internal fun decodeModule(j: JSONObject): RepoModule? {
        val moduleId = j.optString("moduleId", "").trim()
        val moduleName = j.optString("moduleName", "").trim()
        if (moduleId.isEmpty() && moduleName.isEmpty()) return null

        val authorsArr = j.optJSONArray("authorList") ?: JSONArray()
        val authorList = ArrayList<Author>(authorsArr.length())
        for (i in 0 until authorsArr.length()) {
            val row = authorsArr.optJSONObject(i) ?: continue
            authorList.add(Author(row.optString("name", ""), row.optString("link", "")))
        }

        val alternatesArr = j.optJSONArray("alternateSourceNames") ?: JSONArray()
        val alternateSourceNames = ArrayList<String>(alternatesArr.length())
        for (i in 0 until alternatesArr.length()) {
            alternatesArr.optString(i).takeIf { it.isNotEmpty() }?.let { alternateSourceNames.add(it) }
        }

        val assetRow = j.optJSONObject("latestAsset")
        val latestAsset = assetRow?.let {
            ReleaseAsset(
                name = it.optString("name", ""),
                downloadUrl = it.optString("downloadUrl", ""),
                size = it.optLong("size", 0L),
                sha256 = it.optString("sha256", ""),
            )
        }

        val mmrlRow = j.optJSONObject("mmrl")
        val mmrl = mmrlRow?.let { mmrlJson ->
            val versionsArr = mmrlJson.optJSONArray("versions") ?: JSONArray()
            val versions = ArrayList<MmrlVersion>(versionsArr.length())
            for (i in 0 until versionsArr.length()) {
                val v = versionsArr.optJSONObject(i) ?: continue
                versions.add(
                    MmrlVersion(
                        version = v.optString("version", ""),
                        versionCode = v.optLong("versionCode", 0L),
                        timestamp = v.optLong("timestamp", 0L),
                        time = v.optString("time", ""),
                        zipUrl = v.optString("zipUrl", ""),
                        zipUrlFallback = v.optString("zipUrlFallback", null),
                        changelogUrl = v.optString("changelogUrl", null),
                        size = v.optLong("size", 0L),
                        repoTag = v.optString("repoTag", ""),
                        repoDigest = v.optString("repoDigest", ""),
                        sha256 = v.optString("sha256", ""),
                        auto = v.optBoolean("auto", false),
                        autoVia = v.optString("autoVia", ""),
                        prerelease = v.optBoolean("prerelease", false),
                    )
                )
            }
            MmrlModuleInfo(
                readmeUrl = mmrlJson.optString("readmeUrl", null),
                supportUrl = mmrlJson.optString("supportUrl", null),
                versions = versions,
            )
        }

        val registryRow = j.optJSONObject("registry")
        val registry = registryRow?.let {
            RegistryModuleInfo(
                baseUrl = it.optString("baseUrl", ""),
                detailUrl = it.optString("detailUrl", ""),
            )
        }

        val autoCheck = decodeAutoCheck(j.optJSONObject("autoCheck"))

        return RepoModule(
            moduleId = moduleId,
            moduleName = moduleName,
            authors = j.optString("authors", ""),
            authorList = authorList,
            summary = j.optString("summary", ""),
            metamodule = j.optBoolean("metamodule", false),
            zygisk = j.optBoolean("zygisk", false),
            stargazerCount = j.optInt("stargazerCount", 0),
            likes = j.optInt("likes", 0),
            updatedAt = j.optString("updatedAt", ""),
            createdAt = j.optString("createdAt", ""),
            latestRelease = j.optString("latestRelease", ""),
            latestReleaseTime = j.optString("latestReleaseTime", ""),
            latestVersionCode = j.optLong("latestVersionCode", 0L),
            latestPrerelease = j.optBoolean("latestPrerelease", false),
            latestAsset = latestAsset,
            sourceId = j.optString("sourceId", ""),
            sourceName = j.optString("sourceName", ""),
            source = j.optString("source", ""),
            uploader = j.optString("uploader", ""),
            coolapkUid = j.optString("coolapkUid", ""),
            submittedAt = j.optLong("submittedAt", 0L),
            authorCoolapkUrl = j.optString("authorCoolapkUrl", ""),
            authorGithubUrl = j.optString("authorGithubUrl", ""),
            repoUrl = j.optString("repoUrl", ""),
            updateJson = j.optString("updateJson", ""),
            iconUrl = j.optString("iconUrl", "").trim().takeIf { it.isNotEmpty() },
            repoVerified = j.optBoolean("repoVerified", false),
            verified = j.optBoolean("verified", false),
            repoCheckedAt = j.optLong("repoCheckedAt", 0L),
            repoLicense = j.optString("repoLicense", ""),
            repoCoversLatest = j.optBoolean("repoCoversLatest", false),
            autoCheck = autoCheck,
            alternateSourceNames = alternateSourceNames,
            mmrl = mmrl,
            registry = registry,
        )
    }
}
