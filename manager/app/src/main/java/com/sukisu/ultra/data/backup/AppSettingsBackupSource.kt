package com.sukisu.ultra.data.backup

import android.content.Context
import android.content.SharedPreferences
import com.sukisu.ultra.ksuApp
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.time.Instant

/**
 * 一份「管理器设置」快照：pref 文件名 → 键 → 值。
 *
 * 只收 SharedPreferences 原生支持的六种类型（String/Int/Long/Float/Boolean/Set<String>）。
 * 其他类型（序列化对象、字节数组）一律不带走：写回时还原不出同样的形状，硬编码转换
 * 只会让恢复后的值看起来对、用起来错。
 */
data class AppSettingsSnapshot(val files: Map<String, Map<String, Any>>) {

    /** 一个键都没有：没有「设置」可备份，不产生归档。 */
    val isEmpty: Boolean get() = files.values.all { it.isEmpty() }

    /** 这次快照带走的键总数，给进度和结果表用。 */
    val keyCount: Int get() = files.values.sumOf { it.size }

    companion object {
        val EMPTY = AppSettingsSnapshot(emptyMap())
    }
}

fun interface AppSettingsReader {
    fun read(): AppSettingsSnapshot
}

/**
 * 把快照写回本机，返回真正写下的键数。
 *
 * 恢复是「说到就做到」的操作：调用方要靠这个数字判断归档是不是白恢复了（全部键都被
 * 排除规则拦下时，界面不该报成功）。
 */
fun interface AppSettingsWriter {
    fun applyAll(snapshot: AppSettingsSnapshot): Int
}

/**
 * 把管理器自身的设置备成一个 JSON 归档。
 *
 * 与模块/分区不同，这里没有用户可勾的条目：所有白名单 prefs 打包成**一份**归档，内容
 * 确定性（无时间戳、键排序）让引擎的去重规则自然生效——设置没变时重复备份只记 skipped。
 *
 * 恢复不整批替换：只覆盖归档里出现的键，本机独有的键保持不动。设置项随版本增删，
 * 整批替换会把新版本刚加的默认值抹成旧版本的样子。
 */
class AppSettingsBackupSource(
    private val reader: AppSettingsReader,
    private val writer: AppSettingsWriter,
    private val clock: () -> Instant = { Instant.now() },
) : BackupSource {

    override val kind: BackupKind = BackupKind.APP_SETTINGS

    override suspend fun export(
        selected: Set<String>?,
        onPacking: (PackingProgress) -> Unit,
    ): Result<ExportOutcome> = runCatchingCancellable {
        // selected 对这份源没有意义（没有可勾的条目），忽略——与 boot/repo 同一约定。
        val snapshot = reader.read()
        // 一个键都没有就没有「设置」可备份：交空结果，而不是给用户一条空 JSON 的记录。
        if (snapshot.isEmpty) return@runCatchingCancellable ExportOutcome()
        onPacking(PackingProgress(1, 1))
        val json = render(snapshot).toByteArray(Charsets.UTF_8)
        ExportOutcome(
            listOf(
                BackupArtifact(
                    kind = kind,
                    entryId = ENTRY_ID,
                    fileName = ArchiveNaming.appSettingsArchiveName(ArchiveNaming.timestamp(clock())),
                    metaFileName = null,
                    sizeBytes = json.size.toLong(),
                    sha256 = ByteArrayInputStream(json).use { it.sha256Hex() },
                    metaJson = null,
                    openContent = { ByteArrayInputStream(json) },
                ),
            ),
        )
    }

    override suspend fun restore(
        entry: BackupEntry,
        metaJson: String?,
        content: InputStream,
    ): Result<RestoreOutcome> = runCatchingCancellable {
        val text = content.use { it.readBytes().toString(Charsets.UTF_8) }
        val snapshot = runCatching { parse(text) }.getOrElse { error ->
            return@runCatchingCancellable RestoreOutcome(false, BackupReason.AppDataInvalid(error.message))
        }
        if (snapshot.isEmpty) {
            return@runCatchingCancellable RestoreOutcome(false, BackupReason.AppDataInvalid(null))
        }
        val applied = writer.applyAll(snapshot)
        // 一个键都没落下，说明这份归档里的键全被排除规则拦住了（多半是手改过的文件）。
        // 报成功会让用户以为设置已经恢复，重启后却发现什么都没变。
        if (applied == 0) {
            // 归档结构没问题，只是没有一个键需要落盘（都被排除规则拦住了，或本机类型不符）。
            // 这跟「文件坏了」是两件事，原因要分开报。
            return@runCatchingCancellable RestoreOutcome(false, BackupReason.NothingToRestore)
        }
        RestoreOutcome(true)
    }

    companion object {
        const val ENTRY_ID = "app-settings"

        /**
         * 值得备份的 prefs。只列白名单：管理器里的 prefs 有十几个，其中会话缓存、试用
         * 计时、上传草稿、encrypted 凭据都不该跟着备份跑（详见各条的排除理由）。
         *
         * - `settings`：语言、外观、行为开关、备份/自动备份偏好（含 WebDAV 地址）。
         * - `proxy_prefs`：GitHub 代理模式与固定节点。
         * - `column_wizard`：首页卡片列的布局与向导进度。
         * - `oneshot_scripts`：用户自己加的一次性脚本。
         */
        val FILES: List<String> = listOf("settings", "proxy_prefs", "column_wizard", "oneshot_scripts")

        /**
         * 无论如何都不进归档的键。
         *
         * - `backup_webdav_password`：WebDAV 口令（[CredentialCipher] 加密存放）。归档会进共享
         *   存储或云端，把凭据一起带走等于换了个地方存明文。
         * - `theme_store_token`：主题商店登录令牌，属于账号态，不该跟着设置走。
         * - `intent_token`：内部跳转令牌，一次性的，备份下来毫无意义。
         */
        private val SENSITIVE_KEYS = setOf("backup_webdav_password", "theme_store_token", "intent_token")

        /** 键名里带这些词的，按凭据处理：宁可漏备份一个开关，也不把密钥写进归档。 */
        private val SENSITIVE_MARKERS =
            listOf("password", "passwd", "secret", "token", "api_key", "apikey", "credential")

        /** 导出时剔除：凭据类键。 */
        fun isSensitive(key: String): Boolean {
            val lower = key.lowercase()
            return lower in SENSITIVE_KEYS || SENSITIVE_MARKERS.any { lower.contains(it) }
        }

        /**
         * 恢复时剔除：除了凭据类键，还有本机的备份目标配置（`backup_` 前缀）。
         *
         * 理由：WebDAV 地址/口令、自动备份开关、保留额度都是「这台设备怎么存备份」的配置。
         * 从另一台设备恢复时把它们盖掉，很可能直接指向一个连不上的地址，用户下一次备份
         * 就静默失败了——而这正是备份功能最不该出的错。
         */
        fun skipOnRestore(key: String): Boolean = isSensitive(key) || key in RESTORE_BLOCKED_KEYS

        /**
         * 恢复时额外拦掉的键：本机的**备份去向**。
         *
         * 从另一台设备恢复时把 WebDAV 地址/账号盖掉，很可能直接指向一个连不上的地址，用户
         * 下一次备份就静默失败了——这正是备份功能最不该出的错。云配置同理。
         *
         * 但保留额度、自动备份开关、分区压缩这些**策略**要跟着恢复：它们不指向任何外部资源，
         * 而换机之后重新设一遍纯属白费力气。所以这里用点名而不是 `backup_` 前缀一网打尽。
         */
        private val RESTORE_BLOCKED_KEYS = setOf(
            "backup_webdav_url",
            "backup_webdav_user",
            "backup_webdav_password",
            "backup_cloud_enabled",
            "backup_cloud_profiles",
            "backup_auto_last_record",
        )

        /**
         * 归档格式：
         * `{"schema":"sukisu.app-settings.backup","version":1,"files":{"settings":{"string":{…},"int":{…},"long":{…},"float":{…},"boolean":{…},"stringSet":{"k":["a"]}}}}`
         *
         * 按类型分桶是必须的：JSON 只有 number，分不出 Int 与 Long，更分不出 Float 与
         * Double。写回时类型错了，SharedPreferences 会抛 ClassCastException——而这错误
         * 会在应用下一次读设置时才爆出来。
         */
        fun render(snapshot: AppSettingsSnapshot): String {
            val files = JSONObject()
            snapshot.files.toSortedMap().forEach { (name, values) ->
                if (values.isEmpty()) return@forEach
                val buckets = JSONObject()
                values.toSortedMap().forEach { (key, value) ->
                    when (value) {
                        is String -> bucket(buckets, "string").put(key, value)
                        is Int -> bucket(buckets, "int").put(key, value)
                        is Long -> bucket(buckets, "long").put(key, value)
                        is Float -> bucket(buckets, "float").put(key, value.toDouble())
                        is Boolean -> bucket(buckets, "boolean").put(key, value)
                        is Set<*> -> {
                            val array = JSONArray()
                            value.filterIsInstance<String>().sorted().forEach { array.put(it) }
                            bucket(buckets, "stringSet").put(key, array)
                        }
                        else -> Unit
                    }
                }
                if (buckets.length() > 0) files.put(name, buckets)
            }
            return JSONObject()
                .put("schema", SCHEMA)
                .put("version", VERSION)
                .put("files", files)
                .toString(2)
        }

        /** 结构不对就抛：恢复侧把异常折成 [BackupReason.AppDataInvalid]。 */
        fun parse(text: String): AppSettingsSnapshot {
            val root = JSONObject(text)
            require(root.optString("schema") == SCHEMA) { "unknown schema: ${root.optString("schema")}" }
            require(root.optInt("version", -1) == VERSION) { "unknown version: ${root.optInt("version", -1)}" }
            val filesObj = root.optJSONObject("files") ?: return AppSettingsSnapshot.EMPTY
            val files = mutableMapOf<String, Map<String, Any>>()
            filesObj.keys().forEach { name ->
                // 只认白名单：手改过的归档不该有能力往任意 prefs 里写键。
                require(name in FILES) { "unknown prefs: $name" }
                val values = readBuckets(filesObj.getJSONObject(name))
                if (values.isNotEmpty()) files[name] = values
            }
            return AppSettingsSnapshot(files)
        }

        /** 按 [FILES] 读本机 prefs。 */
        fun reader(context: Context = ksuApp): AppSettingsReader = AppSettingsReader {
            AppSettingsSnapshot(
                FILES.associateWith { name ->
                    readPrefs(context.getSharedPreferences(name, Context.MODE_PRIVATE))
                },
            )
        }

        /**
         * 把快照写回本机 prefs，逐文件 commit。
         *
         * 两件事都不能省：
         * - [SharedPreferences.Editor.commit] 的返回值必须检查。它失败时不抛异常，只返回 false
         *   （磁盘满、prefs 文件损坏），忽略返回值就会走到「已恢复 N 项」而一个键都没落盘。
         * - 类型不符的键跳过。归档是旧版本写的、某个键后来换了类型时，硬写进去会让本机下一次
         *   `getString`/`getInt` 抛 ClassCastException，而那错误要到用户点开对应界面才爆。
         */
        fun writer(context: Context = ksuApp): AppSettingsWriter = AppSettingsWriter { snapshot ->
            var applied = 0
            snapshot.files.forEach { (name, values) ->
                if (name !in FILES || values.isEmpty()) return@forEach
                val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
                val editor = prefs.edit()
                var pending = 0
                for ((key, value) in values) {
                    if (skipOnRestore(key)) continue
                    val existing = prefs.all[key]
                    if (existing != null && !sameType(existing, value)) continue
                    when (value) {
                        is String -> editor.putString(key, value)
                        is Int -> editor.putInt(key, value)
                        is Long -> editor.putLong(key, value)
                        is Float -> editor.putFloat(key, value)
                        is Boolean -> editor.putBoolean(key, value)
                        is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                        else -> continue
                    }
                    pending++
                }
                if (pending == 0) return@forEach
                if (!editor.commit()) {
                    throw BackupReasonException(BackupReason.WriteFailed(name, null))
                }
                applied += pending
            }
            applied
        }

        /** 类型是否一致：集合按「都是 Set」算，其它按运行时类型严格比对。 */
        private fun sameType(existing: Any, incoming: Any): Boolean =
            if (existing is Set<*> && incoming is Set<*>) true else existing::class == incoming::class

        private fun readPrefs(prefs: SharedPreferences): Map<String, Any> {
            val out = mutableMapOf<String, Any>()
            prefs.all.forEach { (key, raw) ->
                val value: Any = raw ?: return@forEach
                if (isSensitive(key)) return@forEach
                when (value) {
                    is String, is Int, is Long, is Float, is Boolean -> out[key] = value
                    is Set<*> -> {
                        val strings = value.filterIsInstance<String>()
                        if (strings.size == value.size) out[key] = strings.toSet()
                    }
                    else -> Unit
                }
            }
            return out
        }

        private fun readBuckets(buckets: JSONObject): Map<String, Any> {
            val out = mutableMapOf<String, Any>()
            val stringObj = buckets.optJSONObject("string")
            stringObj?.keys()?.forEach { key -> out[key] = stringObj.getString(key) }
            val intObj = buckets.optJSONObject("int")
            intObj?.keys()?.forEach { key -> out[key] = intObj.getInt(key) }
            val longObj = buckets.optJSONObject("long")
            longObj?.keys()?.forEach { key -> out[key] = longObj.getLong(key) }
            val floatObj = buckets.optJSONObject("float")
            floatObj?.keys()?.forEach { key -> out[key] = floatObj.getDouble(key).toFloat() }
            val booleanObj = buckets.optJSONObject("boolean")
            booleanObj?.keys()?.forEach { key -> out[key] = booleanObj.getBoolean(key) }
            val setObj = buckets.optJSONObject("stringSet")
            setObj?.keys()?.forEach { key ->
                val array = setObj.getJSONArray(key)
                out[key] = List(array.length()) { i -> array.getString(i) }.toSet()
            }
            return out
        }

        private fun bucket(buckets: JSONObject, name: String): JSONObject =
            buckets.optJSONObject(name) ?: JSONObject().also { buckets.put(name, it) }

        private const val SCHEMA = "sukisu.app-settings.backup"
        private const val VERSION = 1
    }
}
