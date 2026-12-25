package com.sukisu.ultra.data.backup

import android.content.Context
import android.content.SharedPreferences
import com.sukisu.ultra.data.repository.NavTransitionPrefs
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
 * 写回的结果。
 *
 * [applied] 真正落下的键数，[removed] 覆盖模式下删掉的本机键数，[typeMismatch] 同名但类型
 * 变过、因而保留本机值的键数。三个数分开报：删掉的和没写进去的后果完全不同，混在一起说
 * 用户没法判断「到底哪些键成了归档里的值」。
 */
data class AppSettingsWriteResult(
    val applied: Int,
    val removed: Int = 0,
    val typeMismatch: Int = 0,
)

/**
 * 把快照写回本机，返回真正写下的键数。
 *
 * 恢复是「说到就做到」的操作：调用方要靠这个数字判断归档是不是白恢复了（全部键都被
 * 排除规则拦下时，界面不该报成功）。
 */
fun interface AppSettingsWriter {
    fun applyAll(snapshot: AppSettingsSnapshot): Int

    /**
     * 带恢复方式的写回。
     *
     * 默认等价于 [applyAll]（兼容：只覆盖归档里出现的键）。需要「覆盖」的实现重写它：
     * 覆盖会先删掉归档里没有的、允许恢复的键。
     */
    fun applyAllWithMode(
        snapshot: AppSettingsSnapshot,
        mode: RestoreMode,
    ): AppSettingsWriteResult = AppSettingsWriteResult(applyAll(snapshot))
}

/**
 * 把管理器自身的设置备成一个 JSON 归档。
 *
 * 与模块/分区不同，这里没有用户可勾的条目：所有白名单 prefs 打包成**一份**归档，内容
 * 确定性（无时间戳、键排序）让引擎的去重规则自然生效——设置没变时重复备份只记 skipped。
 *
 * 恢复有两种方式：兼容只覆盖归档里出现的键，本机独有的键保持不动（设置项随版本增删，
 * 整批替换会把新版本刚加的默认值抹成旧版本的样子）；覆盖则把本机独有的可恢复键也删掉，
 * 让本机的设置回到归档那一次的状态。凭据与备份去向两种方式都不动（见 [skipOnRestore]）。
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
    ): Result<RestoreOutcome> = restoreWithMode(entry, metaJson, content, RestoreMode.MERGE)

    override suspend fun restoreWithMode(
        entry: BackupEntry,
        metaJson: String?,
        content: InputStream,
        mode: RestoreMode,
    ): Result<RestoreOutcome> = runCatchingCancellable {
        val text = content.readEntryText(entry.fileName)
        val snapshot = runCatching { parse(text) }.getOrElse { error ->
            return@runCatchingCancellable RestoreOutcome(false, BackupReason.AppDataInvalid(error.message))
        }
        if (snapshot.isEmpty) {
            return@runCatchingCancellable RestoreOutcome(false, BackupReason.AppDataInvalid(null))
        }
        val result = writer.applyAllWithMode(snapshot, mode)
        // 一个键都没落下、也没删掉任何东西，说明这份归档里的键全被排除规则拦住了（多半是
        // 手改过的文件）。报成功会让用户以为设置已经恢复，重启后却发现什么都没变。
        if (result.applied == 0 && result.removed == 0 && result.typeMismatch == 0) {
            // 归档结构没问题，只是没有一个键需要落盘（都被排除规则拦住了，或本机类型不符）。
            // 这跟「文件坏了」是两件事，原因要分开报。
            return@runCatchingCancellable RestoreOutcome(false, BackupReason.NothingToRestore)
        }
        if (result.applied == 0 && result.removed == 0) {
            // 唯一"有事发生"的是类型不符的键，而那些键**没被改动**：说成"已恢复"是假的。
            return@runCatchingCancellable RestoreOutcome(
                false,
                BackupReason.RestoreWriteFailed(null),
                typeMismatch = result.typeMismatch,
            )
        }
        RestoreOutcome(true, removed = result.removed, typeMismatch = result.typeMismatch)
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
         * - `backup_webdav_url` / `backup_webdav_user`：WebDAV 服务器地址与用户名同样是
         *   备份去向凭据：地址指向外部服务、用户名是账号标识，跟着归档分享/上传等于泄露本机
         *   备份入口。恢复侧本来就拦这两个键（[RESTORE_BLOCKED_KEYS]），缺字段时保留本机现值，
         *   不会把本机配置盖空。
         * - `theme_store_token`：主题商店登录令牌，属于账号态，不该跟着设置走。
         * - `intent_token`：内部跳转令牌，一次性的，备份下来毫无意义。
         */
        private val SENSITIVE_KEYS = setOf(
            "backup_webdav_password",
            "backup_webdav_url",
            "backup_webdav_user",
            "theme_store_token",
            "intent_token",
        )

        /** 键名里带这些词的，按凭据处理：宁可漏备份一个开关，也不把密钥写进归档。 */
        private val SENSITIVE_MARKERS =
            listOf("password", "passwd", "secret", "token", "api_key", "apikey", "credential")

        /** 导出时剔除：凭据类键。 */
        fun isSensitive(key: String): Boolean {
            val lower = key.lowercase()
            return lower in SENSITIVE_KEYS || SENSITIVE_MARKERS.any { lower.contains(it) }
        }

        /**
         * 这份归档**完全不管**的键：导出不带、恢复不写、覆盖也不删。
         *
         * - `repo_sources`：模块仓库源有自己那份归档（[RepoConfigBackupSource]）。两份归档各存一份，
         *   按不同顺序恢复就会互相盖掉——一份说"A、B"，另一份说"B、C"，最后是哪个全看运气。
         * - `repo_coolapk_source_seeded`：酷安社区源「已经种过一次」的标记。它被清掉，下次进仓库页
         *   会把用户手动删掉的酷安源重新种回来。标记属于本机的运行历史，不是设置。
         */
        private val NEVER_TOUCHED_KEYS = setOf("repo_sources", "repo_coolapk_source_seeded")

        /**
         * 恢复时剔除：除了凭据类键，还有本机的备份目标配置（`backup_` 前缀）。
         *
         * 理由：WebDAV 地址/口令、自动备份开关、保留额度都是「这台设备怎么存备份」的配置。
         * 从另一台设备恢复时把它们盖掉，很可能直接指向一个连不上的地址，用户下一次备份
         * 就静默失败了——而这正是备份功能最不该出的错。
         */
        fun skipOnRestore(key: String): Boolean =
            isSensitive(key) ||
                key in NEVER_TOUCHED_KEYS ||
                key in RESTORE_BLOCKED_KEYS ||
                key in RESTORE_RUNTIME_KEYS ||
                RUNTIME_FLAG_PREFIXES.any { key.startsWith(it) }

        /** 导出时剔除：凭据 + 上面那份「完全不管”的清单。 */
        fun skipOnBackup(key: String): Boolean = isSensitive(key) || key in NEVER_TOUCHED_KEYS

        /**
         * 恢复时额外拦掉的**一次性 / 运行态**标记：这些不是一个「设置」，而是设备上发生过什么。
         *
         * 按前缀拦（键名后半段带 id / 时间戳，点不清）：
         * - `celebrated/`：某个专题的庆祝动画已经播过。清掉等于让用户重看一遍；
         * - `last_run:`：脚本上次运行时间与结果。清掉会让「上次运行」显示成从未运行。
         */
        private val RUNTIME_FLAG_PREFIXES = listOf("celebrated/", "last_run:")

        /**
         * 恢复时额外拦掉的**单点**运行态标记。
         *
         * - `pending_resume`：重启后要不要自动续跑。清掉是"重启后不续跑"，与用户的选择无关；
         * - `module_repo_disclaimer_accepted`：免责声明已读。清掉会再弹一次已经同意过的声明。
         */
        private val RESTORE_RUNTIME_KEYS = setOf(
            "pending_resume",
            "module_repo_disclaimer_accepted",
        )

        /**
         * 恢复时额外拦掉的键：本机的**备份去向**。
         *
         * 从另一台设备恢复时把 WebDAV 地址/账号盖掉，很可能直接指向一个连不上的地址，用户
         * 下一次备份就静默失败了——这正是备份功能最不该出的错。云配置同理。
         *
         * 但保留额度、自动备份开关、分区压缩这些**策略**要跟着恢复：它们不指向任何外部资源，
         * 而换机之后重新设一遍纯属白费力气。所以这里用点名而不是 `backup_` 前缀一网打尽。
         *
         * 另外几个存「本机文件路径」的键也在这个名单里（见下面的注释）：归档里没有那些文件，
         * 写过去只会得到一条坏路径，删掉又会让文件变成孤儿。
         */
        private val RESTORE_BLOCKED_KEYS = setOf(
            "backup_webdav_url",
            "backup_webdav_user",
            "backup_webdav_password",
            "backup_cloud_enabled",
            "backup_cloud_profiles",
            "backup_auto_last_record",
            // 这几个键存的是**本机文件路径**（背景图、动态壁纸、主页卡片图、主题草稿）。
            // 归档里只有字符串，没有那个文件：写到别的设备上就是一条指向空气的路径，
            // 而覆盖模式把它们删掉，文件还留在磁盘上没人引用——孤儿媒体。
            // 所以一律不动：路径留本机的，文件也就不会被孤立。
            "custom_bg_uri",
            "custom_bg_updated_at",
            "dynamic_wallpaper_path",
            "dynamic_wallpaper_updated_at",
            "home_card_image_path",
            "adaptive_theme_draft",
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
         * 把快照写回本机 prefs。
         *
         * 规矩只有三条，全部写在 [apply] 的注释里（这里不再复述：两处并列的清单必然会写岔）：
         * 检查 commit 返回值、类型不符跳过、覆盖只删「归档里没有且本来会被备份」的键。
         */
        fun writer(context: Context = ksuApp): AppSettingsWriter = object : AppSettingsWriter {
            override fun applyAll(snapshot: AppSettingsSnapshot): Int =
                apply(snapshot, RestoreMode.MERGE).applied

            override fun applyAllWithMode(
                snapshot: AppSettingsSnapshot,
                mode: RestoreMode,
            ): AppSettingsWriteResult = apply(snapshot, mode)

            /**
             * 两遍：先把每个文件的改动算完，再逐个 commit。
             *
             * 三件事都不能省：
             * - [SharedPreferences.Editor.commit] 的返回值必须检查。它失败时不抛异常，只返回 false
             *   （磁盘满、prefs 文件损坏），忽略返回值就会走到「已恢复 N 项」而一个键都没落盘。
             * - 类型不符的键跳过并**单独计数**。归档是旧版本写的、某个键后来换了类型时，硬写进去
             *   会让本机下一次 `getString`/`getInt` 抛 ClassCastException；而它既没写进去也没被删，
             *   不单独说一句，用户会以为「覆盖」之后每个键都是归档里的值。
             * - 覆盖模式只删「归档里没有、且本来就会被备份的」键：凭据、备份去向、运行态标记
             *   一律不动，否则一次恢复会把用户刚配好的 WebDAV 口令抹掉，下一次备份静默失败。
             *
             * 为什么先算完再落盘：安卓没有跨 prefs 文件的事务，落盘必然是一段一段的；但「算」
             * 阶段（读本机值、判类型）出错时不该已经写坏了一半文件。真落盘失败时也照实说：
             * 已经写了几个文件、还剩几个没写（[BackupReason.RestoreWritePartial]），
             * 用户才知道自己停在半完成状态、要不要再恢复一次。
             */
            private fun apply(snapshot: AppSettingsSnapshot, mode: RestoreMode): AppSettingsWriteResult {
                var mismatchedTotal = 0
                val staged = mutableListOf<StagedFile>()
                val legacyNavTransition = NavTransitionPrefs.isLegacyBackupSnapshot(snapshot.files)
                // 按 FILES 走而不是按 snapshot.files 走：归档里没提到的文件（备份时是空的），
                // 覆盖模式下同样要清掉本机后来加进去的键，否则「覆盖」只覆盖了一半。
                FILES.forEach { name ->
                    val values = snapshot.files[name].orEmpty()
                    val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
                    val all = prefs.all
                    val editor = prefs.edit()
                    var pending = 0
                    var removed = 0
                    var mismatched = 0
                    var internalCleanup = false
                    // 旧版本的转场风格/旧开关没有迁移标记；若只做 MERGE，本机已存在的
                    // KEY_MIGRATED=true 会把它们拦住，导致首次读取不再迁移。这里先把本机
                    // 标记、旧开关和旧风格都清掉，让快照里的值（或旧默认）重新经过
                    // NavTransitionPrefs.resolve。旧风格也要清：旧快照可能只存了旧开关
                    // 没存过风格，不能让本机的新 ONE_SHOT 残留盖过旧默认 AOSP。
                    if (name == NavTransitionPrefs.PREFS_NAME && legacyNavTransition) {
                        editor.remove(NavTransitionPrefs.KEY_MIGRATED)
                        editor.remove(NavTransitionPrefs.KEY_LEGACY_ONE_SHOT)
                        editor.remove(NavTransitionPrefs.KEY_STYLE)
                        internalCleanup = true
                    }
                    if (mode == RestoreMode.OVERWRITE) {
                        all.forEach { (key, raw) ->
                            if (skipOnRestore(key) || key in values) return@forEach
                            if (!isRestorableValue(raw)) return@forEach
                            editor.remove(key)
                            removed++
                        }
                    }
                    for ((key, value) in values) {
                        if (skipOnRestore(key)) continue
                        val existing = all[key]
                        if (existing != null && !sameType(existing, value)) {
                            // 保留本机值（写进去会让下次读取抛 ClassCastException），单独计数。
                            mismatched++
                            continue
                        }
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
                    mismatchedTotal += mismatched
                    if (pending == 0 && removed == 0 && !internalCleanup) return@forEach
                    staged += StagedFile(editor, pending, removed)
                }
                var applied = 0
                var removedTotal = 0
                staged.forEachIndexed { index, file ->
                    if (!file.editor.commit()) {
                        throw BackupReasonException(
                            BackupReason.RestoreWritePartial(
                                appliedFiles = index,
                                failedFiles = staged.size - index,
                                external = null,
                            ),
                        )
                    }
                    applied += file.applied
                    removedTotal += file.removed
                }
                return AppSettingsWriteResult(applied, removedTotal, mismatchedTotal)
            }
        }

        /** 一个 prefs 文件算完但还没落盘的那批改动。 */
        private class StagedFile(
            val editor: SharedPreferences.Editor,
            val applied: Int,
            val removed: Int,
        )

        /** 这个值本来会不会被备份：覆盖模式只删这一类的键，别把内部奇怪的类型一起抹了。 */
        private fun isRestorableValue(value: Any?): Boolean = when (value) {
            null -> false
            is String, is Int, is Long, is Float, is Boolean -> true
            is Set<*> -> value.all { it is String }
            else -> false
        }

        /** 类型是否一致：集合按「都是 Set」算，其它按运行时类型严格比对。 */
        private fun sameType(existing: Any, incoming: Any): Boolean =
            if (existing is Set<*> && incoming is Set<*>) true else existing::class == incoming::class

        private fun readPrefs(prefs: SharedPreferences): Map<String, Any> {
            val out = mutableMapOf<String, Any>()
            prefs.all.forEach { (key, raw) ->
                val value: Any = raw ?: return@forEach
                if (skipOnBackup(key)) return@forEach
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
