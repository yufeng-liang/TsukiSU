package com.sukisu.ultra.ai.local

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.security.MessageDigest

/**
 * 酷安的易盾挑战。
 *
 * 命中风控时服务端会在错误响应里塞一份 `captchaId`，要求客户端让真人过一遍易盾（滑条/点选），
 * 拿到的 validate 串再随原请求重发。有了它，被拦住的请求就有恢复路径；
 * 没有它时我们只剩「等 300 秒冷却」，而冷却过后同一个挑战仍然在那儿。
 */
internal data class CoolapkCaptchaChallenge(
    /** 易盾的 captchaId，同时决定凭证前缀：`NEC:<前 8 位>:<validate>` */
    val captchaId: String,
    /** 服务端要求挂在哪个查询参数上；为空表示按 `validate` Cookie 回传 */
    val captchaField: String = "",
) {
    /** token 前缀用的 id 前 8 位；不足 8 位时原样截取，只用于本地自检 */
    val idPrefix: String get() = captchaId.take(8)

    companion object {
        /**
         * 易盾 id：与参考实现 captcha.py 的约束保持一致（字母数字与 -_，1~128 位）。
         *
         * 不在这里收紧成「纯 16 进制 32 位」：易盾换版本换个 id 形态时，
         * 收紧的后果不是拒绝一个脏值，而是整条恢复路径失效、只剩等冷却。
         */
        private val ID_PATTERN = Regex("[0-9A-Za-z_-]{1,128}")

        /** 服务端自定义字段名，形如 `_abc123`；不合规就退回 Cookie 方式 */
        private val FIELD_PATTERN = Regex("_[0-9A-Za-z_]{0,63}")

        /**
         * 从任意 JSON 元素里读挑战：既接受对象，也接受「被序列化成字符串的对象」。
         *
         * 酷安两种形态都出现过，直接当对象用会在字符串形态上静默失效。
         */
        fun parse(element: JsonElement?): CoolapkCaptchaChallenge? {
            val obj = when (element) {
                is JsonObject -> element
                is JsonPrimitive -> runCatching {
                    Json.parseToJsonElement(element.content) as? JsonObject
                }.getOrNull()
                else -> null
            } ?: return null
            val id = CoolapkJson.str(obj, "captchaId")?.trim().orEmpty()
            if (!ID_PATTERN.matches(id)) return null
            val field = CoolapkJson.str(obj, "captchaField")?.trim().orEmpty()
            val safeField = if (field.isNotEmpty() && FIELD_PATTERN.matches(field)) field else ""
            return CoolapkCaptchaChallenge(id, safeField)
        }

        /**
         * 业务错误里的挑战字段：`messageExtra` 优先，其次 `extra`；
         * 两者都没有时再看响应本身 —— 部分接口把 captchaId 直接放在顶层。
         */
        fun fromErrorRoot(root: JsonObject): CoolapkCaptchaChallenge? =
            parse(root["messageExtra"]) ?: parse(root["extra"]) ?: parse(root)
    }
}

/**
 * 一次通过验证后攒下的凭证。
 *
 * token 形态与 Python 参考实现一致：`NEC:<captchaId 前 8 位>:<validate>`；
 * field 非空时挂在同名查询参数上，为空时并进 Cookie 的 `validate=`。
 */
internal data class CoolapkCaptchaCredential(val token: String, val field: String) {

    companion object {
        /** validate 至少 16 位；上限 4096 只是防止把整页 HTML 塞进请求头 */
        private const val MIN_VALIDATE = 16
        private const val MAX_VALIDATE = 4096

        /** 必须是可见 ASCII：它要进 HTTP 头或查询串，换行和中文都会让 OkHttp 直接抛非法头值 */
        private fun isPrintable(value: String): Boolean {
            for (c in value) {
                if (c < ' ' || c > '~') return false
            }
            return true
        }

        /** 页面若直接回传整串 token（旧模板这么写过），先剥掉前缀，免得拼成 NEC:xx:NEC:xx:... */
        private val NEC_PREFIX = Regex("^NEC:[0-9A-Za-z_-]{1,8}:")

        /** 把页面交回来的 validate 拼成凭证；不合规返回 null（宁可当作没验过） */
        fun build(challenge: CoolapkCaptchaChallenge, validate: String): CoolapkCaptchaCredential? {
            val value = validate.trim().replaceFirst(NEC_PREFIX, "")
            if (value.length !in MIN_VALIDATE..MAX_VALIDATE) return null
            if (!isPrintable(value)) return null
            return CoolapkCaptchaCredential("NEC:" + challenge.idPrefix + ":" + value, challenge.captchaField)
        }
    }
}

/**
 * 验证凭证的落盘。
 *
 * 按「账号 + 登录态 + 设备码」哈希隔离：换账号、重新登录、换设备码都会自然落到另一份文件，
 * 旧凭证不清理也读不到。文件放在应用私有目录，写前 chmod 收紧权限，与 libauth blob 同一套做法。
 */
internal object CoolapkCaptchaStore {

    /** 凭证目录：放在 filesDir 之下，随应用卸载一起消失 */
    private const val DIR_NAME = "coolapk_captcha"

    /** 超过 30 天的凭证删除：易盾 token 本身有过期时间，留着只是垃圾 */
    private const val MAX_AGE_MILLIS = 30L * 24L * 60L * 60L * 1000L

    private const val KEY_TOKEN = "token"
    private const val KEY_FIELD = "field"
    private const val KEY_TIME = "ts"

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * 身份键：uid、token、整段 Cookie、设备码四样一起哈希。
     *
     * 不把 uid 单独当键，是因为「同一账号换了设备码」在酷安看来就是另一台设备，
     * 上一台攒下的验证凭证不该继续用。
     */
    fun identityKey(credentials: CoolapkCredentials, deviceCode: String): String = sha256Hex(
        listOf(credentials.uid, credentials.token, credentials.cookie, deviceCode)
            .joinToString("\u0000"),
    )

    fun load(context: Context, identityKey: String): CoolapkCaptchaCredential? = try {
        val file = fileOf(context, identityKey)
        val obj = if (file.isFile) readObject(file) else null
        val token = obj?.let { CoolapkJson.str(it, KEY_TOKEN) }?.takeIf { it.isNotBlank() }
        val savedAt = obj?.let { CoolapkJson.long(it, KEY_TIME) } ?: 0L
        if (token == null || System.currentTimeMillis() - savedAt > MAX_AGE_MILLIS) {
            runCatching { file.delete() }
            null
        } else {
            CoolapkCaptchaCredential(token, CoolapkJson.str(obj, KEY_FIELD).orEmpty())
        }
    } catch (e: Exception) {
        // 凭证坏了只是「这一趟重新验一次」，不该把整条请求链打断
        null
    }

    /**
     * 凭证的写入时间（毫秒）；没有凭证或读不出来时返回 0。
     *
     * 网络层用它判断「刚刚验过没有」：端点冷却期内如果凭证是新的，
     * 说明用户已经完成验证，那这次冷却就该作废，否则验完还要白等五分钟。
     */
    fun savedAt(context: Context, identityKey: String): Long = try {
        val file = fileOf(context, identityKey)
        if (!file.isFile) 0L else readObject(file)?.let { CoolapkJson.long(it, KEY_TIME) } ?: 0L
    } catch (e: Exception) {
        0L
    }

    private fun readObject(file: File): JsonObject? =
        json.parseToJsonElement(file.readText()) as? JsonObject

    fun save(context: Context, identityKey: String, credential: CoolapkCaptchaCredential) {
        val blob = buildJsonObject {
            put(KEY_TOKEN, credential.token)
            put(KEY_FIELD, credential.field)
            put(KEY_TIME, System.currentTimeMillis())
        }
        val dir = dirOf(context)
        runCatching {
            if (!dir.isDirectory) dir.mkdirs()
            val target = fileOf(context, identityKey)
            val temp = File(dir, identityKey + ".tmp")
            temp.writeText(blob.toString())
            restrictToSelf(temp)
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            restrictToSelf(target)
        }
    }

    fun clear(context: Context, identityKey: String) {
        runCatching { fileOf(context, identityKey).delete() }
    }

    /** 活跃 pending 标记文件名：进程重建后用它识别上一轮没走完的验证（P2-26） */
    private const val PENDING_MARKER = "pending"

    /** 记录当前有一条待验证请求在等；内容写身份键与时间戳，纯标记用 */
    fun markPendingActive(context: Context, identityKey: String) {
        runCatching {
            val dir = dirOf(context)
            if (!dir.isDirectory) dir.mkdirs()
            File(dir, PENDING_MARKER).writeText(identityKey + "\u0000" + System.currentTimeMillis())
        }
    }

    /** 清掉活跃 pending 标记：验证完成、取消或孤儿清理后调用 */
    fun clearPendingMarker(context: Context) {
        runCatching { File(dirOf(context), PENDING_MARKER).delete() }
    }

    /** 磁盘上是否还留着活跃 pending 标记 */
    fun hasPendingMarker(context: Context): Boolean =
        runCatching { File(dirOf(context), PENDING_MARKER).isFile }.getOrDefault(false)

    /** 顺手清掉过期凭证；只在验证成功或 doctor 自检时调用，不做定时任务 */
    fun cleanup(context: Context) {
        val dir = dirOf(context)
        if (!dir.isDirectory) return
        val now = System.currentTimeMillis()
        runCatching {
            dir.listFiles()?.forEach { file ->
                if (now - file.lastModified() > MAX_AGE_MILLIS) file.delete()
            }
        }
    }

    private fun dirOf(context: Context): File = File(context.applicationContext.filesDir, DIR_NAME)

    private fun fileOf(context: Context, identityKey: String): File = File(dirOf(context), identityKey + ".json")

    /**
     * 把文件权限收紧到「仅本应用可读写」。
     *
     * 凭证等价于一次人机验证的通行证，虽然 filesDir 按 uid 隔离，部分机型的共享目录仍可能被同组读到。
     */
    private fun restrictToSelf(file: File) {
        runCatching {
            file.setReadable(false, false)
            file.setReadable(true, true)
            file.setWritable(false, false)
            file.setWritable(true, true)
            file.setExecutable(false, false)
        }
    }

    private fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) sb.append(String.format(java.util.Locale.US, "%02x", b))
        return sb.toString()
    }
}
