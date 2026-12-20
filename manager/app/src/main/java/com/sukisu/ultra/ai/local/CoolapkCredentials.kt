package com.sukisu.ultra.ai.local

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.util.Xml
import com.sukisu.ultra.ai.AiSecureStore
import com.sukisu.ultra.ai.local.crypto.DeviceCode
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.StringReader
import java.net.URLDecoder

/**
 * 一套酷安登录态。
 *
 * source 取值：manual 用户手动粘贴的 Cookie；app 从已装酷安 App 的偏好文件读出；
 * none 什么都没拿到（此时只能跑匿名可读接口）。
 */
internal data class CoolapkCredentials(
    val uid: String = "",
    val username: String = "",
    val token: String = "",
    val cookie: String = "",
    val deviceCode: String = "",
    val source: String = "",
) {
    /** 三键齐全才算登录态；只有完整 Cookie 串时由 SESSID 兜底 */
    val isLoggedIn: Boolean
        get() = uid.isNotEmpty() && token.isNotEmpty()
}

/**
 * 本机酷安读取失败的结构化原因。
 *
 * 诊断文本是给「技术详情」看的原始串；这个枚举给界面判断「没装酷安」「没 root」「酷安里没登录」用，
 * 避免把「手机没装酷安」误报成「没给 root 授权」，也避免为了一个不存在的 App 去弹 su 授权框。
 */
internal enum class CoolapkAppReadFailure {
    NOT_INSTALLED,
    NO_ROOT,
    PREFS_MISSING,
    NO_IDENTITY,
    PARSE_ERROR,
    SU_FAILED,
}

/**
 * 登录态解析：手动 Cookie 优先，其次读已装酷安 App 的偏好文件，最后回落空凭据。
 *
 * 读 App 偏好需要 root（/data/data 下的文件普通应用读不到），读不到就当作没有，
 * 不抛异常，让用户还能手动填 Cookie。
 */
internal object CoolapkCredentialsStore {

    /** 酷安正式包名：PackageManager 查询和默认偏好目录都用它 */
    private const val COOLAPK_PACKAGE = "com.coolapk.market"

    /** 安装状态缓存 TTL：只压掉同一次检测里的重复查询，用户装完酷安切回来几秒内就能重新识别 */
    private const val INSTALL_CACHE_TTL_MILLIS = 5_000L

    @Volatile
    private var installCached: Boolean? = null

    @Volatile
    private var installCachedAtMillis = 0L

    /**
     * 本机是否装了酷安（走 PackageManager，不跑 su）。
     *
     * Android 11+ 的包可见性依赖清单里的 <queries> 声明；查询结果按 5 秒缓存。
     * 只有 [PackageManager.NameNotFoundException] 才代表「确实没装」；其他查询异常
     * （PM 临时故障、权限问题）原样抛给调用方，让上层按「未知」保守处理，避免误报成未安装。
     * 用户没装酷安时连 root 都不该探测：有些机型一 spawn su 就弹授权框。
     */
    fun isCoolapkInstalled(context: Context): Boolean {
        val cached = installCached
        if (cached != null && System.currentTimeMillis() - installCachedAtMillis < INSTALL_CACHE_TTL_MILLIS) {
            return cached
        }
        val installed = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    COOLAPK_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0L),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(COOLAPK_PACKAGE, 0)
            }
            true
        } catch (missing: PackageManager.NameNotFoundException) {
            false
        }
        installCached = installed
        installCachedAtMillis = System.currentTimeMillis()
        return installed
    }

    const val SOURCE_MANUAL = "manual"
    const val SOURCE_APP = "app"
    const val SOURCE_NONE = "none"

    private const val KEY_MANUAL_COOKIE = "manual_cookie"

    /** 安全存储密文的前缀，与 AiSecureStore.PREFIX 保持一致；只用于区分明文与解不开的密文 */
    private const val SECURE_PREFIX = "enc1:"

    /** 已装酷安 App 的偏好文件（xml 布局与酷安 16.x 一致） */
    private const val COOLAPK_PREFS_PATH =
        "/data/data/com.coolapk.market/shared_prefs/coolapk_preferences_v7.xml"

    /** 自动发现酷安包时按顺序尝试的偏好文件名（官方包与各版本命名差异） */
    private val COOLAPK_PREF_NAMES = listOf(
        "coolapk_preferences_v7.xml",
        "coolapk_preferences.xml",
    )

    /** SESSID 的无效值，与酷安桌面端 has_valid_session_cookie 的判定保持一致 */
    private val INVALID_SESSID = setOf("deleted", "expired")

    /** 只读手动配置：prefs 里的 Cookie 与设备码，两者都空时返回 source=none */
    fun load(context: Context): CoolapkCredentials {
        val prefs = CoolapkRuntime.prefs(context)
        // 安全存储解密失败（换机或 Keystore 被重置）当作没有手动配置，不抛给 UI
        val cookie = runCatching {
            AiSecureStore.getString(prefs, KEY_MANUAL_COOKIE).orEmpty()
        }.getOrDefault("")
        val deviceCode = manualDeviceCode(prefs)
        if (cookie.isEmpty() && deviceCode.isEmpty()) {
            return CoolapkCredentials(source = SOURCE_NONE)
        }
        val parsed = parseCookie(cookie)
        return CoolapkCredentials(
            uid = parsed["uid"].orEmpty(),
            username = decode(parsed["username"].orEmpty()),
            token = parsed["token"].orEmpty(),
            cookie = cookie,
            deviceCode = deviceCode,
            source = if (cookie.isNotEmpty()) SOURCE_MANUAL else SOURCE_NONE,
        )
    }

    /**
     * 最近一次从本机酷安读取的结论，只给排障用。
     *
     * 结构化两段：status 是短状态码（app_ok / su_ok / su_timeout 等），summary 是脱敏摘要。
     * 每次读取覆盖上一次，不再像以前那样用字符串无限追加，诊断不会越滚越长。
     */
    private class ReadDiag(val status: String, val summary: String)

    @Volatile
    private var lastReadDiag: ReadDiag? = null

    /** 读上一次的读取结论：UI 的「技术详情」会带上它（状态码 + 脱敏摘要） */
    fun readDiag(): String? = lastReadDiag?.let { diag ->
        if (diag.summary.isEmpty()) diag.status else diag.status + " | " + diag.summary
    }

    @Volatile
    private var lastAppFailure: CoolapkAppReadFailure? = null

    /** 最近一次读本机酷安失败的结构化原因；读取成功或还没读过时为 null */
    fun readFailure(): CoolapkAppReadFailure? = lastAppFailure

    /** 诊断摘要的长度上限，超出直接截断 */
    private const val DIAG_SUMMARY_MAX_CHARS = 120

    /** 摘要里必须打码的键名：只保留键名与长度，绝不带出值 */
    private val DIAG_SECRET_KEYS = listOf(
        "SESSID", "sessid", "uid", "UID", "token", "username",
        "cookie", "login_cookie", "SHUZILM_DID",
    )

    /** 覆盖式写诊断：状态码 + 脱敏后截断到 120 字的摘要 */
    private fun setDiag(status: String, summary: String = "") {
        val safe = redactSecrets(summary).replace("\n", " ").replace("\r", " ").trim()
            .take(DIAG_SUMMARY_MAX_CHARS)
        lastReadDiag = ReadDiag(status, safe)
    }

    /** 把诊断文本里 Cookie、token、SESSID、uid 的值替换成「遮罩 + 长度」 */
    private fun redactSecrets(text: String): String {
        if (text.isEmpty()) return text
        var out = text
        for (key in DIAG_SECRET_KEYS) {
            val regex = Regex("(" + Regex.escape(key) + "\\s*=\\s*)([^;&\\s\"'<>]+)")
            out = regex.replace(out) { match ->
                match.groupValues[1] + "***" + match.groupValues[2].length
            }
        }
        return out
    }

    /**
     * 实际生效的登录态：手动 > 已装 App > 空。
     *
     * [allowRootWhenNotInstalled] 只影响「当前用户 PM 查不到酷安」的场景：默认仍不去 spawn su；
     * 设置页的显式读取/一键就绪传 true，才允许探测一次 root 去覆盖工作资料或应用分身。
     * [force] 为 true 时跳过 App 读取缓存，用于用户主动点「读取登录态」后必须拿到最新结果。
     */
    fun resolve(
        context: Context,
        allowRootWhenNotInstalled: Boolean = false,
        force: Boolean = false,
    ): CoolapkCredentials {
        val manual = load(context)
        if (hasIdentity(manual)) return manual
        val app = readFromCoolapkApp(context, allowRootWhenNotInstalled, force)
        if (app == null) {
            // App 偏好读不到：手动保存的设备码要带回去，别在回落空凭据时丢掉
            return manual.takeIf { it.deviceCode.isNotEmpty() }
                ?: CoolapkCredentials(source = SOURCE_NONE)
        }
        // 手动设备码优先于自动派生：手动填写的值压过 App 的 SHUZILM_DID 编码结果，
        // 避免 root 机上手动覆盖设备码后，签名仍在用 App 派生的设备码（P2-24）。
        return if (manual.deviceCode.isNotEmpty()) app.copy(deviceCode = manual.deviceCode) else app
    }

    /** 当前生效凭据 + 是否存在手动 Cookie 覆盖；UI 用它区分来源与提示 */
    fun snapshot(context: Context): Pair<CoolapkCredentials, Boolean> {
        val manual = load(context).cookie.isNotEmpty()
        return resolve(context) to manual
    }

    /**
     * 保存手动 Cookie；空串等价于清掉该键。
     *
     * 落库前先按请求头值的规则规范化并校验：粘贴来的 Cookie 常带换行缩进，原样存进去之后
     * 只会在 OkHttp 的 Headers.Builder 里炸成 IllegalArgumentException，工具层根本分不清是配置错还是网络错。
     */
    fun saveManualCookie(context: Context, cookie: String) {
        val prefs = CoolapkRuntime.prefs(context)
        val trimmed = cookie.trim()
        if (trimmed.isEmpty()) {
            prefs.edit().remove(KEY_MANUAL_COOKIE).apply()
        } else {
            AiSecureStore.putString(prefs, KEY_MANUAL_COOKIE, normalizeCookieHeader(trimmed))
        }
        invalidateClientCaches()
    }

    /**
     * 保存手动设备码；空串等价于清掉该键。
     *
     * 保存前按请求头值的规则校验：设备码会原样进 X-App-Device，含换行同样是没法发送的值。
     * 落盘一律走 [AiSecureStore]（AndroidKeyStore 里的 AES-GCM 密钥）：设备码与登录态等价，
     * 明文放在 SharedPreferences 里，能读到这个偏好文件的进程就等于拿到了账号。
     * 读取统一走 [manualDeviceCode]，老版本留下的明文由它兜底迁移，这里不再写明文。
     */
    fun saveManualDeviceCode(context: Context, code: String) {
        val prefs = CoolapkRuntime.prefs(context)
        val trimmed = code.trim()
        if (trimmed.isEmpty()) {
            prefs.edit().remove(CoolapkRuntime.KEY_MANUAL_DEVICE_CODE).apply()
        } else {
            val safe = normalizeHeaderValue("X-App-Device", trimmed)
            AiSecureStore.putString(prefs, CoolapkRuntime.KEY_MANUAL_DEVICE_CODE, safe)
        }
        // 手动设备码变了，自动设备码缓存立刻作废
        CoolapkRuntime.invalidateDeviceCodeCache()
        invalidateClientCaches()
    }

    /**
     * 读手动设备码的唯一入口：其它地方不要再直接 prefs.getString 这个键。
     *
     * 正常路径是 [AiSecureStore] 解密。解不出来时分两种：值还是明文（老版本写的）就按明文用，
     * 并顺手加密回写一次，用户不用重新填；值已经是密文却解密失败，说明 Keystore 被重置，
     * 返回空串让上层回落到自动生成的设备码，绝不能把密文当明文交出去。
     */
    fun manualDeviceCode(context: Context): String =
        manualDeviceCode(CoolapkRuntime.prefs(context))

    /** [manualDeviceCode] 的实现：复用调用方已经取到的 prefs，省一次实例查找 */
    private fun manualDeviceCode(prefs: SharedPreferences): String {
        val decrypted = runCatching {
            AiSecureStore.getString(prefs, CoolapkRuntime.KEY_MANUAL_DEVICE_CODE)
        }.getOrNull()
        if (!decrypted.isNullOrEmpty()) return decrypted.trim()
        // 安全存储这次没给出值：兼容老版本直接存的明文，读到明文就补一次加密回写
        val raw = runCatching {
            prefs.getString(CoolapkRuntime.KEY_MANUAL_DEVICE_CODE, null)
        }.getOrNull().orEmpty()
        if (raw.isEmpty() || raw.startsWith(SECURE_PREFIX)) return ""
        val plain = raw.trim()
        if (plain.isEmpty()) return ""
        runCatching {
            AiSecureStore.putString(prefs, CoolapkRuntime.KEY_MANUAL_DEVICE_CODE, plain)
        }
        return plain
    }

    /** 清空手动登录态（不动已装 App 里的数据；只清本文件自己的两个键，保留其它键） */
    fun clear(context: Context) {
        CoolapkRuntime.prefs(context).edit()
            .remove(KEY_MANUAL_COOKIE)
            .remove(CoolapkRuntime.KEY_MANUAL_DEVICE_CODE)
            .apply()
        CoolapkRuntime.invalidateDeviceCodeCache()
        invalidateClientCaches()
    }

    /** 登录态变化后丢弃 HTTP 层的令牌缓存与 GET 响应缓存，避免切账号后读到上一个账号的数据 */
    private fun invalidateClientCaches() {
        runCatching {
            val client = CoolapkToolFactory.client()
            client.invalidate()
            client.clearGetCache()
        }
    }
    
    /** Cookie 里 SESSID 的三种状态：没带 / 有效 / 带了但已失效（空值、deleted、expired） */
    internal enum class SessidState { ABSENT, VALID, INVALID }

    /**
     * 解析 Cookie 串里 SESSID 的状态：按分号切键值 strip 后精确比对键名，不用子串匹配。
     *
     * 注意：SESSID 只是网页端会话 Cookie，酷安 16.x 的偏好文件只写 uid / username / token，
     * 本机读取的 Cookie 天然是 ABSENT —— 这是正常形态，不代表登录态有问题（三键 Cookie 就是 App 的完整登录态）。
     */
    fun sessidState(cookie: String): SessidState {
        if (cookie.isEmpty()) return SessidState.ABSENT
        for (part in cookie.split(";")) {
            val index = part.indexOf("=")
            if (index < 0) continue
            val key = part.substring(0, index).trim()
            if (key != "SESSID") continue
            val value = part.substring(index + 1).trim()
            return if (value.isEmpty() || INVALID_SESSID.contains(value.lowercase())) {
                SessidState.INVALID
            } else {
                SessidState.VALID
            }
        }
        return SessidState.ABSENT
    }

    /** Cookie 串里是否有有效 SESSID：等价于 [sessidState] 为 VALID，两者共用同一套解析 */
    fun hasValidSessid(cookie: String): Boolean = sessidState(cookie) == SessidState.VALID

    /**
     * 能否当作可用登录态。酷安 16.x 的偏好文件只写 uid 与 token（SESSID 不再落盘），
     * 所以判定以 uid + token 为准；手填的完整浏览器 Cookie 里通常带有效 SESSID，两种都认。
     */
    fun isLoggedIn(credentials: CoolapkCredentials): Boolean =
        credentials.isLoggedIn || hasValidSessid(credentials.cookie)

    /** 请求头值允许的字符与 OkHttp 的校验一致：可见 ASCII 与制表符 */
    private fun isHeaderSafeChar(c: Char): Boolean = c == '\t' || (c >= ' ' && c <= '~')

    /**
     * 规范化并校验一个请求头值。
     *
     * 换行、NUL 或非 ASCII 会让 OkHttp 的 Headers.Builder 抛 IllegalArgumentException，
     * 绕过 CoolapkException 的分类（工具层只能看到 Unexpected char 10 at 0 in Cookie 这种原始报错），
     * 所以保存入口与发送入口都先拦下来，统一归到 config 类错误。
     */
    fun normalizeHeaderValue(name: String, raw: String): String {
        val trimmed = raw.trim()
        for (index in trimmed.indices) {
            if (isHeaderSafeChar(trimmed[index])) continue
            throw CoolapkException(
                "本机酷安凭据里的 " + name + " 含非法字符（第 " + (index + 1) +
                    " 个），已拒绝使用；请到设置页重新填写单行内容",
                CoolapkException.KIND_CONFIG,
            )
        }
        return trimmed
    }

    /** Cookie 头值：先按分号切段、各自 trim 并丢掉空段，再逐字符校验 */
    fun normalizeCookieHeader(cookie: String): String {
        val parts = cookie.split(";").map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return ""
        return normalizeHeaderValue("Cookie", parts.joinToString("; "))
    }

    // ------------------------------------------------------------ 内部实现

    private fun hasIdentity(credentials: CoolapkCredentials): Boolean = isLoggedIn(credentials)

    private fun parseCookie(cookie: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        for (part in cookie.split(";")) {
            val trimmed = part.trim()
            if (trimmed.isEmpty()) continue
            val index = trimmed.indexOf("=")
            if (index <= 0) continue
            val key = trimmed.substring(0, index).trim()
            val value = trimmed.substring(index + 1).trim()
            if (key.isNotEmpty()) result[key] = value
        }
        return result
    }

    private fun decode(value: String): String {
        if (value.isEmpty()) return ""
        return runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
    }

    /** 已装酷安偏好读取结果的缓存 TTL：成功 60 秒，失败 10 秒（失败更短，装好之后能较快重试） */
    private const val APP_READ_TTL_MILLIS = 60_000L
    private const val APP_READ_FAIL_TTL_MILLIS = 10_000L

    /** 缓存写入时刻，0 表示还没读过 */
    @Volatile
    private var appReadAtMillis = 0L

    /** 缓存值（可能为 null，表示上一次读取失败） */
    @Volatile
    private var appReadCached: CoolapkCredentials? = null

    /** 与 [appReadCached] 配套的失败原因：缓存命中时仍要能回答「为什么没读到」 */
    @Volatile
    private var appFailureCached: CoolapkAppReadFailure? = null

    /**
     * 读已装酷安 App 的偏好文件，拿不到（未安装、无 root、偏好文件缺失、解析失败等）返回 null，
     * 具体原因见 [readFailure]。
     *
     * 每次 resolve() 都会走到这里，而直读加 su 回退的代价很高（要 spawn su 进程），
     * 所以结果按 TTL 缓存：成功 60 秒、失败 10 秒，两份都会过期，不存在永不过期的缓存。
     * 未安装的失败缓存会挡住「分身装在别的用户下」的补救：显式允许 root 时跳过这条缓存重新探测。
     */
    private fun readFromCoolapkApp(
        context: Context,
        allowRootWhenNotInstalled: Boolean,
        force: Boolean,
    ): CoolapkCredentials? {
        val stamped = appReadAtMillis
        if (!force && stamped != 0L) {
            val ttl = if (appReadCached != null) APP_READ_TTL_MILLIS else APP_READ_FAIL_TTL_MILLIS
            val cachedNotInstalled = appReadCached == null &&
                appFailureCached == CoolapkAppReadFailure.NOT_INSTALLED
            if (System.currentTimeMillis() - stamped < ttl && !(allowRootWhenNotInstalled && cachedNotInstalled)) {
                lastAppFailure = appFailureCached
                return appReadCached
            }
        }
        val fresh = readFromCoolapkAppUncached(context, allowRootWhenNotInstalled)
        appReadCached = fresh
        appFailureCached = lastAppFailure
        appReadAtMillis = System.currentTimeMillis()
        return fresh
    }

    /** 真正的读取实现，不带缓存 */
    private fun readFromCoolapkAppUncached(
        context: Context,
        allowRootWhenNotInstalled: Boolean,
    ): CoolapkCredentials? {
        lastAppFailure = null
        val entries = readCoolapkPrefs(context, allowRootWhenNotInstalled) ?: return null
        if (entries.isEmpty()) {
            lastAppFailure = CoolapkAppReadFailure.PARSE_ERROR
            return null
        }
        val fullCookie = entries["cookie"] ?: entries["login_cookie"]
        val sessid = entries["SESSID"] ?: entries["sessid"]
        val uid = entries["uid"] ?: entries["UID"]
        val token = entries["token"]
        val username = decode(entries["username"].orEmpty())
        val cookie = if (!fullCookie.isNullOrBlank() && hasValidSessid(fullCookie)) {
            fullCookie
        } else {
            buildCookie(sessid, uid, username, token)
        }
        if (cookie.isEmpty() && (uid.isNullOrBlank() || token.isNullOrBlank())) {
            lastAppFailure = CoolapkAppReadFailure.NO_IDENTITY
            setDiag("no_uid_token", "cookie_len=" + cookie.length)
            return null
        }
        val deviceCode = entries["SHUZILM_DID"]
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { did ->
                runCatching {
                    DeviceCode.encode(did, Build.MANUFACTURER, Build.BRAND, Build.MODEL, Build.DISPLAY)
                }.getOrDefault("")
            }
            .orEmpty()
        val readPath = lastReadDiag?.status ?: "unknown"
        setDiag(
            "app_ok",
            "read=" + readPath + " cookie_len=" + cookie.length +
                " sessid=" + hasValidSessid(cookie) + " device_len=" + deviceCode.length,
        )
        lastAppFailure = null
        return CoolapkCredentials(
            uid = uid.orEmpty(),
            username = username,
            token = token.orEmpty(),
            cookie = cookie,
            deviceCode = deviceCode,
            source = SOURCE_APP,
        )
    }

    private fun buildCookie(
        sessid: String?,
        uid: String?,
        username: String,
        token: String?,
    ): String {
        val parts = ArrayList<String>(4)
        if (!sessid.isNullOrBlank()) parts.add("SESSID=" + sessid.trim())
        if (!uid.isNullOrBlank()) parts.add("uid=" + uid.trim())
        if (username.isNotEmpty()) parts.add("username=" + username)
        if (!token.isNullOrBlank()) parts.add("token=" + token.trim())
        return parts.joinToString("; ")
    }

    /** 解析 SharedPreferences 的 xml：只关心顶层带 name 属性的标量节点 */
    private fun readCoolapkPrefs(
        context: Context,
        allowRootWhenNotInstalled: Boolean,
    ): Map<String, String>? {
        val raw = readPrefsText(context, allowRootWhenNotInstalled) ?: return null
        // su 的输出可能混进提示行或 stderr，截到第一个 map 标签再解析，避免整份 XML 因为前缀解析失败
        val start = raw.indexOf("<map")
        val text = if (start > 0) raw.substring(start) else raw
        val result = LinkedHashMap<String, String>()
        try {
            val parser = Xml.newPullParser()
            parser.setInput(StringReader(text))
            var event = parser.eventType
            var currentKey: String? = null
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val name = parser.getAttributeValue(null, "name")
                        currentKey = if (name.isNullOrEmpty()) null else name
                    }
                    XmlPullParser.TEXT -> {
                        val key = currentKey
                        if (key != null) result[key] = parser.text.orEmpty()
                    }
                    XmlPullParser.END_TAG -> currentKey = null
                }
                event = parser.next()
            }
        } catch (e: Exception) {
            setDiag("parse_ex=" + e.javaClass.simpleName, "keys=" + result.size)
            if (result.isEmpty()) {
                lastAppFailure = CoolapkAppReadFailure.PARSE_ERROR
                return null
            }
            return result
        }
        if (result.isEmpty()) {
            setDiag("parsed=0")
            lastAppFailure = CoolapkAppReadFailure.PARSE_ERROR
            return null
        }
        return result
    }

    /**
     * 取偏好文件正文。酷安的 /data/data 目录对其他应用不可读，普通应用直读必然失败，
     * 所以先直读；直读失败且确实拿到 root 时才用 su 读，没 root 直接放弃、不 spawn su 进程。
     *
     * [allowRootWhenNotInstalled] 控制「当前用户 PM 查不到酷安」时的策略：默认只复用已缓存的
     * root 授权结果（不弹框）；显式读取/一键就绪允许探测一次 root，扫 /data/user/<id> 下的分身。
     */
    private fun readPrefsText(
        context: Context,
        allowRootWhenNotInstalled: Boolean = false,
    ): String? {
        val file = File(COOLAPK_PREFS_PATH)
        if (file.canRead()) {
            val direct = runCatching { file.readText() }.getOrNull()
            if (!direct.isNullOrEmpty()) {
                setDiag("direct_ok", "len=" + direct.length)
                return direct
            }
        }
        // 先确认装没装：没装酷安时默认连 root 都不探测，避免为一个不存在的目标弹 su 授权框。
        // 放在直读之后：万一 App 已卸载但数据残留，直读成功仍然能用。
        // 例外：显式读取允许探测一次 root；静默路径只在已有 root 授权缓存时继续，
        // 这样「分身装在 user 999、当前用户 PM 查不到」仍能靠 discoverCoolapkPrefs 救回来。
        val installed = try {
            isCoolapkInstalled(context)
        } catch (error: Exception) {
            // PM 查询异常时无法下「没装」的结论：保守按已安装继续，让 root 读取决定结果。
            true
        }
        if (!installed && !allowRootWhenNotInstalled && cachedRoot() != true) {
            lastAppFailure = CoolapkAppReadFailure.NOT_INSTALLED
            setDiag("not_installed", "pkg=" + COOLAPK_PACKAGE)
            return null
        }
        // 没有 root 就不去 spawn su：不少机型会弹授权框甚至一直挂着，直读失败已经足够说明问题。
        // 未安装 + 显式探测仍没 root 时，根因还是「没装」，不要误报成「没给 root 授权」。
        if (!rootAvailable()) {
            lastAppFailure = if (!installed) {
                CoolapkAppReadFailure.NOT_INSTALLED
            } else {
                CoolapkAppReadFailure.NO_ROOT
            }
            setDiag(
                if (!installed) "not_installed" else "no_root",
                "direct_denied file=" + file.name + " installed=" + installed,
            )
            return null
        }
        val rooted = runRoot("cat " + COOLAPK_PREFS_PATH)
        if (rooted == null) {
            // 具体原因（su_timeout / su_exit=N / su_ex=...）已由 execSu 写进诊断，这里不再覆盖
            lastAppFailure = CoolapkAppReadFailure.SU_FAILED
            return null
        }
        if (!rooted.contains("<map")) {
            val discovered = discoverCoolapkPrefs()
            if (discovered != null) return discovered
            lastAppFailure = CoolapkAppReadFailure.PREFS_MISSING
            setDiag("su_no_map", "out_len=" + rooted.length + " head=" + rooted.take(60))
            return null
        }
        lastAppFailure = null
        setDiag("su_ok", "len=" + rooted.length)
        return rooted
    }

    /**
     * 固定路径读不到时，用 su 列出已装的酷安包再逐个尝试偏好文件。
     * 酷安 16.x 的包名与偏好文件名不一定与默认假设一致，这一步同时把探测结果写进诊断。
     */
    /** 拼进 root shell 命令的片段白名单：包名与文件名只允许字母、数字、点、下划线 */
    private val SAFE_SHELL_SEGMENT = Regex("^[A-Za-z0-9._]+$")

    private fun discoverCoolapkPrefs(): String? {
        // 先扫主用户；主用户没有时再扫 /data/user/<id>，覆盖工作资料与「应用分身」
        // （分身装在独立用户下，例如小米的 999），避免这类机器被误判成没装酷安。
        val bases = mutableListOf("/data/data")
        runRoot("ls -1 /data/user")?.lineSequence()
            ?.map { it.trim() }
            ?.filter { it.matches(Regex("^[1-9][0-9]{0,9}$")) }
            ?.take(4)
            ?.forEach { bases.add("/data/user/" + it) }
        for (base in bases) {
            val packages = runRoot("ls -1 $base | grep -i coolapk") ?: continue
            // ls 的输出会拼进 su 命令，必须过白名单，命中不上的直接跳过，防命令注入
            val candidates = packages.lineSequence().map { it.trim() }
                .filter { it.isNotEmpty() && it.contains("coolapk") && SAFE_SHELL_SEGMENT.matches(it) }
                .take(4).toList()
            if (candidates.isEmpty()) continue
            for (pkg in candidates) {
                for (name in COOLAPK_PREF_NAMES) {
                    if (!SAFE_SHELL_SEGMENT.matches(name)) continue
                    val text = runRoot("cat $base/$pkg/shared_prefs/$name") ?: continue
                    if (text.contains("<map")) {
                        setDiag("discover_ok", "base=" + base + " pkg=" + pkg + " file=" + name)
                        return text
                    }
                }
            }
        }
        setDiag("discover_nofile", "bases=" + bases.joinToString(","))
        return null
    }

    /** root 探测结果的缓存 TTL：正负结果都会过期，刚授权根权限时不必重启进程 */
    private const val ROOT_CACHE_TTL_MILLIS = 60_000L

    /** 串行化 root 探测，避免多线程同时 spawn 一批 su 进程 */
    private val rootLock = Any()

    @Volatile
    private var rootCache: Boolean? = null

    @Volatile
    private var rootCacheAtMillis = 0L

    /**
     * 探测本进程是否真拿到了 root：执行 id，输出里出现 uid=0 才算数。
     *
     * 结果按 TTL 缓存（正负都 60 秒），双重检查加锁保证并发调用只 spawn 一次 su 进程。
     */
    fun rootAvailable(): Boolean {
        cachedRoot()?.let { return it }
        synchronized(rootLock) {
            cachedRoot()?.let { return it }
            val granted = (runRoot("id") ?: "").contains("uid=0")
            rootCache = granted
            rootCacheAtMillis = System.currentTimeMillis()
            return granted
        }
    }

    /** 设置页的「重新探测 root」用：丢掉探测缓存，下次 rootAvailable() 会重新执行 id */
    fun invalidateRootCache() {
        synchronized(rootLock) {
            rootCache = null
            rootCacheAtMillis = 0L
        }
    }

    /** 取未过期的 root 探测结果，未探测或已过期返回 null */
    private fun cachedRoot(): Boolean? {
        val cached = rootCache ?: return null
        if (System.currentTimeMillis() - rootCacheAtMillis >= ROOT_CACHE_TTL_MILLIS) return null
        return cached
    }

    /**
     * 走 su 执行命令。先带 -M 试一次：有些机型里应用自己的 mount namespace
     * 看不到 /data/data 下其它应用的目录，切到全局 namespace 才读得到。
     */
    private fun runRoot(command: String): String? {
        val master = execSu(arrayOf("su", "-M", "-c", command))
        if (master != null && !looksUnreadable(master)) return master
        val plain = execSu(arrayOf("su", "-c", command))
        return plain ?: master
    }

    /** 输出像「根本没读到」时判为失败，好让 -M 与普通 su 各试一遍 */
    private fun looksUnreadable(text: String): Boolean {
        val lowered = text.lowercase()
        return lowered.contains("no such file") || lowered.contains("permission denied") ||
            lowered.contains("unknown option") || lowered.contains("invalid option")
    }

    /**
     * 走 su 执行命令：输出放守护线程读，超时就强杀进程，避免未授权时永久挂住。
     *
     * 超时或退出码非 0 一律返回 null，不把半截输出当结果交出去（否则会被当成「读到了」）。
     */
    private fun execSu(args: Array<String>): String? = try {
        val process = ProcessBuilder(*args).redirectErrorStream(true).start()
        val buffer = StringBuilder()
        val reader = Thread {
            runCatching {
                process.inputStream.bufferedReader(Charsets.UTF_8).use { input ->
                    val chars = CharArray(4096)
                    while (true) {
                        val count = input.read(chars)
                        if (count <= 0) break
                        synchronized(buffer) { buffer.append(chars, 0, count) }
                    }
                }
            }
        }
        reader.isDaemon = true
        reader.start()
        val finished = process.waitForCompat(ROOT_TIMEOUT_SECONDS * 1000L)
        if (!finished) {
            process.destroyCompat()
            setDiag("su_timeout", "args=" + args.size)
            null
        } else {
            val code = runCatching { process.exitValue() }.getOrDefault(-1)
            if (code != 0) {
                setDiag("su_exit=" + code, "bytes=" + synchronized(buffer) { buffer.length })
                null
            } else {
                // 进程已退出：读线程会读到 EOF 自然收尾。循环等到读线程结束或兜底上限，
                // 不再用单次 1s join 把半截输出当结果；上限防止读线程异常未退出时永久挂住（P3-30）。
                val joinDeadline = System.currentTimeMillis() + ROOT_JOIN_CAP_MILLIS
                while (reader.isAlive && System.currentTimeMillis() < joinDeadline) {
                    reader.join(200)
                }
                synchronized(buffer) { buffer.toString() }
            }
        }
    } catch (e: Exception) {
        setDiag("su_ex=" + e.javaClass.simpleName)
        null
    }

    /** su 调用等待上限与读线程收尾兜底上限 */
    private const val ROOT_TIMEOUT_SECONDS = 25L
    private const val ROOT_JOIN_CAP_MILLIS = 10_000L
}
