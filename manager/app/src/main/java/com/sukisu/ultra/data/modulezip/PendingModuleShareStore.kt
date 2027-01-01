package com.sukisu.ultra.data.modulezip

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.util.CheckStatus
import com.sukisu.ultra.ui.util.ModulePropInfo
import org.json.JSONArray
import org.json.JSONObject

/**
 * 安装成功、等待重启后再询问「要不要分享」的模块记录。
 *
 * 为什么不复用 [ModuleZipArchive] 目录本身：留存目录是「所有装过且还没被淘汰的包」，
 * 用户可能早就通过手动上传分享过，或者那个包是更新前的旧版本；而这里只记**本次安装**
 * 且还没问过的那几枚。重启前装多个模块时按 id 去重，只保留最后一次安装的版本。
 *
 * [installedBootCount] / [installedElapsed] 用来判断「装完之后设备确实重启过」：
 * 同一个开机周期内回到 APP 不打扰，重启后才提示。
 */
data class PendingModuleShareEntry(
    val id: String,
    val name: String,
    val version: String,
    val versionCode: Long,
    val author: String,
    val description: String,
    val updateJson: String,
    val installedAt: Long,
    val installedBootCount: Int,
    val installedElapsed: Long,
    /** 本次安装是否必须重启后才生效；热安装的模块不需要等下一次开机就能询问分享。 */
    val needsReboot: Boolean = true,
    /**
     * 原始包是不是只为了这次分享临时存进 pending share 目录的。
     *
     * 用户关掉「安装时留存原始 zip」时，正常的 module_zips 目录不留新包；但分享仍需要
     * 作者原始 zip，所以拷一份到独立临时目录，处理完提示后立刻回收，不污染/淘汰用户留存。
     */
    val temporaryArchive: Boolean = false,
)

/** 待分享记录的纯判断规则，方便在 JVM 单测里直接锁住。 */
object PendingModuleShareRules {
    /**
     * 这条安装记录是不是已经可以询问分享了。
     *
     * 普通模块要等到「当前这次开机」晚于安装时；无需重启就能生效的热安装模块装完即可询问。
     * 优先用系统开机次数：正常情况下每次重启都会 +1；读不到（部分定制系统 / 低版本）时
     * 退回开机时长（重启后会归零，肯定比安装时小）。
     */
    fun isAfterReboot(
        entry: PendingModuleShareEntry,
        currentBootCount: Int,
        currentElapsed: Long,
    ): Boolean {
        if (!entry.needsReboot) return true
        if (entry.installedBootCount >= 0 && currentBootCount >= 0) {
            // 同一次开机内开机次数不会变；只要不同（正常是 +1，个别系统计数器被重置时可能变小）
            // 就说明已经换了一次开机。用 != 而不是 >，避免计数器归零后永远不提示。
            return currentBootCount != entry.installedBootCount
        }
        return currentElapsed >= 0L && currentElapsed < entry.installedElapsed
    }

    /**
     * 只有确认「还没收录」才提示分享。
     *
     * 已收录的 [CheckStatus.RECORDED]、已收录但这一版还没上的 [CheckStatus.VERSION_UPDATE]，
     * 以及查不出结果的 [CheckStatus.UNKNOWN] 都不打扰：不能确认未收录时宁可沉默。
     */
    fun shouldPrompt(status: CheckStatus?): Boolean = status == CheckStatus.NEW
}

/**
 * 待分享模块的轻量落盘存储。
 *
 * 用 SharedPreferences 存一小段 JSON：记录量最多是「重启前装的几个模块」，远小于留存 zip 的
 * 16 条上限，没必要为它单独建数据库或文件锁。读写都 synchronized，避免安装线程与界面线程
 * 同时改同一份列表时互相覆盖。
 */
class PendingModuleShareStore internal constructor(
    private val prefs: SharedPreferences,
) {
    fun snapshot(): List<PendingModuleShareEntry> = synchronized(lock) { readLocked() }

    /**
     * 记下一次成功安装。同 id 覆盖：重启前连续装同一个模块的多个版本时，只应询问最新那版，
     * 且上传用的也是最后覆盖进留存目录的那份包。
     */
    fun record(
        prop: ModulePropInfo,
        needsReboot: Boolean = true,
        temporaryArchive: Boolean = false,
        now: Long = System.currentTimeMillis(),
        bootCount: Int = currentBootCount(),
        elapsed: Long = SystemClock.elapsedRealtime(),
    ) {
        val entry = PendingModuleShareEntry(
            id = prop.id,
            name = prop.name,
            version = prop.version,
            versionCode = prop.versionCode,
            author = prop.author,
            description = prop.description,
            updateJson = prop.updateJson,
            installedAt = now,
            installedBootCount = bootCount,
            installedElapsed = elapsed,
            needsReboot = needsReboot,
            temporaryArchive = temporaryArchive,
        )
        synchronized(lock) {
            val kept = readLocked().filterNot { it.id == entry.id }
            writeLocked(kept + entry)
        }
    }

    /** 消费掉指定 id 的记录（用户点了分享、暂不分享或下滑关闭都算处理过）。 */
    fun remove(ids: Set<String>) {
        if (ids.isEmpty()) return
        synchronized(lock) {
            val next = readLocked().filterNot { it.id in ids }
            writeLocked(next)
        }
    }

    /**
     * 只删掉与这些快照完全对得上的记录（id、版本号、安装时刻都一致）。
     *
     * 异步清理期间如果用户又重装了同一个模块，新记录不能被上一轮的清理顺手删掉。
     */
    fun removeMatching(entries: Collection<PendingModuleShareEntry>) {
        if (entries.isEmpty()) return
        val keys = entries.mapTo(mutableSetOf()) { Triple(it.id, it.versionCode, it.installedAt) }
        synchronized(lock) {
            val next = readLocked().filterNot {
                Triple(it.id, it.versionCode, it.installedAt) in keys
            }
            writeLocked(next)
        }
    }

    fun clear() {
        synchronized(lock) {
            // commit 而不是 apply：装完模块后用户可能很快就点重启，必须保证待办已经落盘。
            prefs.edit().remove(KEY_ENTRIES).commit()
        }
    }

    private fun readLocked(): List<PendingModuleShareEntry> {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    if (id.isBlank()) continue
                    add(
                        PendingModuleShareEntry(
                            id = id,
                            name = obj.optString("name"),
                            version = obj.optString("version"),
                            versionCode = obj.optLong("versionCode", 0L),
                            author = obj.optString("author"),
                            description = obj.optString("description"),
                            updateJson = obj.optString("updateJson"),
                            installedAt = obj.optLong("installedAt", 0L),
                            installedBootCount = obj.optInt("installedBootCount", -1),
                            installedElapsed = obj.optLong("installedElapsed", -1L),
                            needsReboot = obj.optBoolean("needsReboot", true),
                            temporaryArchive = obj.optBoolean("temporaryArchive", false),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeLocked(entries: List<PendingModuleShareEntry>) {
        if (entries.isEmpty()) {
            prefs.edit().remove(KEY_ENTRIES).commit()
            return
        }
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("name", entry.name)
                    .put("version", entry.version)
                    .put("versionCode", entry.versionCode)
                    .put("author", entry.author)
                    .put("description", entry.description)
                    .put("updateJson", entry.updateJson)
                    .put("installedAt", entry.installedAt)
                    .put("installedBootCount", entry.installedBootCount)
                    .put("installedElapsed", entry.installedElapsed)
                    .put("needsReboot", entry.needsReboot)
                    .put("temporaryArchive", entry.temporaryArchive)
            )
        }
        prefs.edit().putString(KEY_ENTRIES, array.toString()).commit()
    }

    companion object {
        private const val PREFS_NAME = "pending_module_share"
        private const val KEY_ENTRIES = "entries"
        private val lock = Any()

        @Volatile
        private var instance: PendingModuleShareStore? = null

        fun default(): PendingModuleShareStore =
            instance ?: synchronized(this) {
                instance ?: PendingModuleShareStore(
                    ksuApp.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                ).also { instance = it }
            }

        /** 当前系统开机次数；读不到返回 -1，让它退回开机时长判断。 */
        fun currentBootCount(): Int = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                Settings.Global.getInt(ksuApp.contentResolver, Settings.Global.BOOT_COUNT, -1)
            } else {
                -1
            }
        }.getOrDefault(-1)
    }
}
