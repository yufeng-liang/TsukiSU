@file:Suppress("RETURN_VALUE_NOT_USED")

package com.sukisu.ultra.data.repository

import android.content.Context
import android.os.Looper
import android.util.Log
import androidx.core.content.edit
import com.sukisu.ultra.R
import com.sukisu.ultra.data.model.AccountCommentChangeResponse
import com.sukisu.ultra.data.model.AccountConfigResponse
import com.sukisu.ultra.data.model.AccountDevicePollResponse
import com.sukisu.ultra.data.model.AccountDeviceStartResponse
import com.sukisu.ultra.data.model.AccountFollowChangeResponse
import com.sukisu.ultra.data.model.AccountFollowRequest
import com.sukisu.ultra.data.model.AccountFollowsResponse
import com.sukisu.ultra.data.model.AccountForgotPasswordRequest
import com.sukisu.ultra.data.model.AccountHistoryItem
import com.sukisu.ultra.data.model.AccountHistoryRequest
import com.sukisu.ultra.data.model.AccountHistoryResponse
import com.sukisu.ultra.data.model.AccountLoginRequest
import com.sukisu.ultra.data.model.AccountLoginResponse
import com.sukisu.ultra.data.model.AccountMessagesResponse
import com.sukisu.ultra.data.model.AccountPreferencesRequest
import com.sukisu.ultra.data.model.AccountPreferencesResponse
import com.sukisu.ultra.data.model.AccountProfileResponse
import com.sukisu.ultra.data.model.AccountRegisterRequest
import com.sukisu.ultra.data.model.AccountSession
import com.sukisu.ultra.data.model.AccountSimpleResponse
import com.sukisu.ultra.data.model.AccountSubmission
import com.sukisu.ultra.data.model.AccountSubmissionsResponse
import com.sukisu.ultra.data.model.AccountThemeIdResponse
import com.sukisu.ultra.data.model.AccountThemeSummary
import com.sukisu.ultra.data.model.AccountThemesResponse
import com.sukisu.ultra.data.model.AccountUserSearchResponse
import com.sukisu.ultra.data.model.AccountUserSummary
import com.sukisu.ultra.data.model.ThemeComment
import com.sukisu.ultra.data.model.ThemeCommentCreateRequest
import com.sukisu.ultra.data.model.ThemeCommentCreatedResponse
import com.sukisu.ultra.data.model.ThemeCommentsResponse
import com.sukisu.ultra.data.security.AccountTokenStore
import com.sukisu.ultra.data.backup.runCatchingCancellable
import com.sukisu.ultra.data.network.DownloadLimitExceededException
import com.sukisu.ultra.data.network.ResumableDownload
import com.sukisu.ultra.ksuApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException

class AccountRepository(
    context: Context,
    private val client: OkHttpClient = ksuApp.okhttpClient,
) {
    private companion object {
        const val TAG = "AccountRepository"
        const val PREFS = "theme_account"
        const val KEY_SESSIONS = "sessions"
        const val KEY_SESSION_LEGACY = "session"
        const val CSRF_HEADER = "X-Requested-With"
        const val CSRF_VALUE = "SukiSUThemeAdmin"
        const val CLIENT_HEADER = "X-Client"
        const val HISTORY_KIND_VIEW = "view"
        const val HISTORY_KIND_DOWNLOAD = "download"
        val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        val json = Json { ignoreUnknownKeys = true; isLenient = true }
        val SESSIONS_SERIALIZER = MapSerializer(String.serializer(), AccountSession.serializer())

        val SESSION_WRITE_LOCK = Any()

        /**
         * 服务端没下发 `expiresIn` 时的保守本地 TTL：7 天。到期后本地不再拿旧令牌发请求，
         * 引导重新登录。服务端没有 refresh token 接口，这里只做「识别过期 + 优雅重登」，不续期。
         */
        const val DEFAULT_TTL_MILLIS = 7L * 24 * 60 * 60 * 1000

        /**
         * 账号侧下载（主题包 / 预览图 / 头像）响应体上限。主题包一般几 MB、预览图几百 KB，
         * 64 MiB 留了几十倍余量；响应被塞成超大文件时当场拒绝，不先整份读进内存 OOM。
         */
        const val MAX_ACCOUNT_DOWNLOAD_BYTES = 64L * 1024 * 1024
    }

    private val appContext = context.applicationContext
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * 内存里的会话表。构造时**不读盘**：SharedPreferences 读取与 Keystore 解密都挪到 IO 上做，
     * 避免冷启动 / 低端机在主线程卡一下。磁盘加载见 [reload] 与 [ensureLoadedOffMain]。
     */
    private val _sessions = MutableStateFlow<Map<String, AccountSession>>(emptyMap())
    val sessions: StateFlow<Map<String, AccountSession>> = _sessions.asStateFlow()

    private val loadLock = Any()

    /**
     * 从磁盘读取全部会话。只允许在 IO 线程调用（[reload] / [ensureLoadedOffMain] 已把关）：
     * 里面有 prefs 读与 Keystore 解密，不能落在主线程。
     */
    private fun loadSessions(): Map<String, AccountSession> {
        val decoded = prefs.getString(KEY_SESSIONS, null)?.let { raw ->
            runCatching { json.decodeFromString(SESSIONS_SERIALIZER, raw) }.getOrNull()
        }
        if (decoded != null) return normalizeSessions(decoded)

        // 旧版单会话键：一次性提升到新布局（令牌加密进信封，元数据不再内联令牌）。
        val legacyRaw = prefs.getString(KEY_SESSION_LEGACY, null) ?: return emptyMap()
        val legacy = runCatching {
            json.decodeFromString(AccountSession.serializer(), legacyRaw)
        }.getOrNull() ?: return emptyMap()
        if (legacy.token.isBlank()) return emptyMap()
        val base = resolvedBase(legacy.baseUrl) ?: return emptyMap()
        val migrated = mapOf(base to legacy.copy(baseUrl = base))
        persistSessions(migrated)
        return migrated
    }

    private fun normalizeSessions(raw: Map<String, AccountSession>): Map<String, AccountSession> =
        buildMap {
            raw.forEach { (key, session) ->
                val base = resolvedBase(session.baseUrl.ifBlank { key })
                    ?: resolvedBase(key)
                    ?: return@forEach
                // 过期会话保留在内存表里供界面呈现「已过期」提示；发请求前 [sessionFor] 会再过滤，
                // 不会拿过期令牌打接口。
                // 新布局：令牌在加密信封里，元数据内联 token 为空。
                val storedToken = AccountTokenStore.read(prefs, base)
                val token = when {
                    storedToken != null -> storedToken
                    session.token.isNotBlank() -> {
                        // 旧版明文内联：一次性迁移成信封。迁移成功才在落盘时抹掉明文；
                        // Keystore 不可用时本次保留明文，等下次恢复再迁（见 AccountTokenStore）。
                        migratePlaintextToken(base, session.token)
                        session.token
                    }
                    else -> return@forEach
                }
                put(base, session.copy(baseUrl = base, token = token))
            }
        }

    /** 老明文令牌迁移成加密信封；失败只记日志，保留明文下次再试。 */
    private fun migratePlaintextToken(base: String, plain: String) {
        runCatching { AccountTokenStore.seal(plain) }
            .onSuccess { envelope ->
                prefs.edit { putString(AccountTokenStore.keyFor(base), envelope) }
            }
            .onFailure { Log.w(TAG, "账号令牌明文迁移加密失败 base=$base", it) }
    }

    private fun persistSessions(sessions: Map<String, AccountSession>) {
        // 先把每张令牌加密成信封：任一步硬失败就整体抛，不落「元数据已抹令牌、信封没写成」的半成品。
        val envelopes = sessions.mapValues { (_, session) ->
            if (session.token.isBlank()) "" else AccountTokenStore.seal(session.token)
        }
        val metadata = sessions.mapValues { (_, session) -> session.copy(token = "") }
        val editor = prefs.edit()
        val keptKeys = sessions.keys.map { AccountTokenStore.keyFor(it) }.toSet()
        prefs.all.keys.filter { it.startsWith(AccountTokenStore.keyFor("")) }.forEach { stale ->
            if (stale !in keptKeys) editor.remove(stale)
        }
        envelopes.forEach { (base, envelope) ->
            if (envelope.isNotBlank()) editor.putString(AccountTokenStore.keyFor(base), envelope)
        }
        editor.putString(KEY_SESSIONS, json.encodeToString(SESSIONS_SERIALIZER, metadata))
        editor.remove(KEY_SESSION_LEGACY)
        editor.apply()
        _sessions.value = sessions
    }

    private fun saveSession(session: AccountSession): AccountSession {
        val base = resolvedBase(session.baseUrl) ?: session.baseUrl
        val normalized = session.copy(baseUrl = base)
        // Re-read before writing: the account and theme-store screens own separate repository
        // instances, and each write must not drop sessions created by the other one.
        synchronized(SESSION_WRITE_LOCK) {
            persistSessions(loadSessions() + (base to normalized))
        }
        return normalized
    }

    private fun removeSession(baseUrl: String) {
        val base = resolvedBase(baseUrl) ?: return
        synchronized(SESSION_WRITE_LOCK) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                // 主线程只更新内存：磁盘清理交给下一次 IO 上的 reload / 网络调用，不在主线程碰 prefs。
                _sessions.value = _sessions.value - base
                return
            }
            val current = loadSessions()
            val targets = if (ThemeStoreDefaults.isBuiltInBaseUrl(base)) {
                // The built-in mirrors are automatically interchangeable; sign out
                // from all of them so a fallback session cannot reappear.
                ThemeStoreDefaults.BASE_URLS
                    .mapNotNull { ThemeStoreRepository.normalizeBaseUrl(it) }
                    .toSet() + base
            } else {
                setOf(base)
            }
            val remaining = current - targets
            if (remaining.size != current.size) {
                persistSessions(remaining)
            }
        }
    }

    /**
     * 重读磁盘刷新内存会话表。
     *
     * VM 在协程 / IO 上调用；保留同步重载是给那些本就跑在 IO 线程上的旧调用点（AI 控制器、
     * 设备凭据解析，各自注释都标明 block 只在 IO 上发生）。**主线程调用不碰磁盘**：主线程路径
     * 一律走协程里的本方法，避免 prefs 读 + Keystore 解密卡 UI。
     */
    fun reload() {
        if (Looper.myLooper() == Looper.getMainLooper()) return
        synchronized(loadLock) {
            _sessions.value = loadSessions()
        }
    }

    /** 非主线程上的临时实例首次取会话时按需读盘；主线程不触发磁盘 IO。 */
    private fun ensureLoadedOffMain() {
        if (_sessions.value.isNotEmpty()) return
        if (Looper.myLooper() == Looper.getMainLooper()) return
        synchronized(loadLock) {
            if (_sessions.value.isEmpty()) _sessions.value = loadSessions()
        }
    }

    fun sessionFor(baseUrl: String): AccountSession? {
        val normalized = resolvedBase(baseUrl) ?: return null
        ensureLoadedOffMain()
        val current = _sessions.value[normalized]
            ?: if (ThemeStoreDefaults.isBuiltInBaseUrl(normalized)) {
                // Auto-selection may point at another mirror than the one used to
                // sign in. Reuse that session and route requests to the current
                // (fastest) mirror.
                ThemeStoreDefaults.BASE_URLS
                    .asSequence()
                    .mapNotNull { ThemeStoreRepository.normalizeBaseUrl(it) }
                    .filter { it != normalized }
                    .mapNotNull { _sessions.value[it] }
                    .firstOrNull()
                    ?.copy(baseUrl = normalized)
            } else {
                null
            }
        val session = current?.takeIf { it.token.isNotBlank() } ?: return null
        // 本地已过期：不再拿旧令牌发请求，抹掉本地会话，回到登录页优雅重登。
        if (session.isExpired()) {
            removeSession(normalized)
            return null
        }
        return session
    }

    private fun requireSession(baseUrl: String): AccountSession =
        sessionFor(baseUrl) ?: throw IOException(appContext.getString(R.string.account_login_required))

    fun accountUrl(baseUrl: String): String? =
        resolvedBase(baseUrl)?.let { it + "account/" }

    private fun resolvedBase(baseUrl: String): String? {
        val value = baseUrl.trim().ifBlank { ThemeStoreDefaults.preferredBaseUrl() }
        return ThemeStoreRepository.normalizeBaseUrl(value)
    }

    /**
     * 由服务端 `expiresIn`（秒）算本地到期时刻；没下发或非正数时落保守默认 [DEFAULT_TTL_MILLIS]。
     * 这只是本地判断，不与服务端令牌真实有效期挂钩。
     */
    private fun expiresAt(expiresInSeconds: Long): Long =
        if (expiresInSeconds > 0) System.currentTimeMillis() + expiresInSeconds * 1000L
        else System.currentTimeMillis() + DEFAULT_TTL_MILLIS

    private fun apiBase(baseUrl: String): String? =
        resolvedBase(baseUrl)?.let { it + "account/api/" }

    private fun parseError(raw: String, code: Int): String {
        val specific = runCatching {
            json.parseToJsonElement(raw).jsonObject["error"]?.toString()?.trim('"')
        }.getOrNull()
        return specific?.takeIf { it.isNotBlank() }
            ?: appContext.getString(R.string.account_http_error, code)
    }

    /** 查询参数 / 路径段编码：拼进 URL 前必须过一遍，不能把原文直接接上。 */
    private fun encodeUrlPart(value: String): String = java.net.URLEncoder.encode(value, "UTF-8")

    suspend fun login(baseUrl: String, login: String, password: String): Result<AccountSession> =
        withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val api = apiBase(baseUrl) ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
                val body = json.encodeToString(AccountLoginRequest.serializer(), AccountLoginRequest(login, password))
                    .toRequestBody(JSON_MEDIA)
                val request = Request.Builder()
                    .url(api + "auth/login")
                    .header(CSRF_HEADER, CSRF_VALUE)
                    .header(CLIENT_HEADER, "android")
                    .post(body)
                    .build()
                client.newCall(request).execute().use { response ->
                    val raw = response.body.string()
                    if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                    val parsed = json.decodeFromString(AccountLoginResponse.serializer(), raw)
                    if (!parsed.ok || parsed.user == null) throw IOException(parsed.error ?: appContext.getString(R.string.account_login_failed))
                    val token = parsed.token?.takeIf { it.isNotBlank() }
                        ?: throw IOException(appContext.getString(R.string.account_token_missing))
                    val session = AccountSession(
                        baseUrl = resolvedBase(baseUrl) ?: "",
                        token = token,
                        user = parsed.user,
                        expiresAt = expiresAt(parsed.expiresIn),
                    )
                    saveSession(session)
                }
            }
        }

    suspend fun register(
        baseUrl: String,
        username: String,
        displayName: String,
        email: String,
        password: String,
    ): Result<AccountSimpleResponse> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val api = apiBase(baseUrl) ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
            val body = json.encodeToString(
                AccountRegisterRequest.serializer(),
                AccountRegisterRequest(username, displayName, email, password),
            ).toRequestBody(JSON_MEDIA)
            val request = Request.Builder()
                .url(api + "register")
                .header(CSRF_HEADER, CSRF_VALUE)
                .header(CLIENT_HEADER, "android")
                .post(body)
                .build()
            client.newCall(request).execute().use { response ->
                val raw = response.body.string()
                if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                json.decodeFromString(AccountSimpleResponse.serializer(), raw)
            }
        }
    }

    suspend fun refreshProfile(baseUrl: String): Result<AccountSession?> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val current = sessionFor(baseUrl) ?: return@runCatchingCancellable null
            val api = apiBase(current.baseUrl) ?: return@runCatchingCancellable null
            val request = Request.Builder()
                .url(api + "profile")
                .header("Authorization", "Bearer ${current.token}")
                .header(CSRF_HEADER, CSRF_VALUE)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val raw = response.body.string()
                if (response.code == 401) {
                    removeSession(current.baseUrl)
                    throw IOException(appContext.getString(R.string.account_session_expired))
                }
                if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                val parsed = json.decodeFromString(AccountProfileResponse.serializer(), raw)
                val user = parsed.user ?: throw IOException(parsed.error ?: appContext.getString(R.string.account_profile_unavailable))
                val updated = current.copy(
                    user = user,
                    authors = parsed.authors,
                    activeAuthor = parsed.activeAuthor ?: current.activeAuthor,
                    followers = parsed.followers,
                    following = parsed.following,
                )
                saveSession(updated)
            }
        }
    }

    suspend fun config(baseUrl: String): Result<AccountConfigResponse> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val api = apiBase(baseUrl) ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
            val request = Request.Builder()
                .url(api + "config")
                .header(CSRF_HEADER, CSRF_VALUE)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val raw = response.body.string()
                if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                json.decodeFromString(AccountConfigResponse.serializer(), raw)
            }
        }
    }

    suspend fun forgotPassword(baseUrl: String, login: String): Result<AccountSimpleResponse> =
        withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val api = apiBase(baseUrl) ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
                val body = json.encodeToString(
                    AccountForgotPasswordRequest.serializer(),
                    AccountForgotPasswordRequest(login = login.trim()),
                ).toRequestBody(JSON_MEDIA)
                val request = Request.Builder()
                    .url(api + "auth/forgot-password")
                    .header(CSRF_HEADER, CSRF_VALUE)
                    .header(CLIENT_HEADER, "android")
                    .post(body)
                    .build()
                client.newCall(request).execute().use { response ->
                    val raw = response.body.string()
                    if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                    json.decodeFromString(AccountSimpleResponse.serializer(), raw)
                }
            }
        }

    suspend fun startDeviceLogin(
        baseUrl: String,
        deviceName: String? = null,
    ): Result<AccountDeviceStartResponse> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val api = apiBase(baseUrl) ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
            val resolvedName = deviceName ?: appContext.getString(R.string.account_device_name)
            val body = """{"deviceName":${json.encodeToString(String.serializer(), resolvedName)}}"""
                .toRequestBody(JSON_MEDIA)
            val request = Request.Builder()
                .url(api + "auth/device/start")
                .header(CSRF_HEADER, CSRF_VALUE)
                .header(CLIENT_HEADER, "android")
                .post(body)
                .build()
            client.newCall(request).execute().use { response ->
                val raw = response.body.string()
                if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                val parsed = json.decodeFromString(AccountDeviceStartResponse.serializer(), raw)
                if (!parsed.ok || parsed.deviceCode.isBlank() || parsed.userCode.isBlank()) {
                    throw IOException(parsed.error ?: appContext.getString(R.string.account_device_unavailable))
                }
                parsed
            }
        }
    }

    suspend fun pollDeviceLogin(baseUrl: String, deviceCode: String): Result<AccountDevicePollResponse> =
        withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val api = apiBase(baseUrl) ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
                val request = Request.Builder()
                    .url(api + "auth/device/poll?deviceCode=" + encodeUrlPart(deviceCode))
                    .header(CSRF_HEADER, CSRF_VALUE)
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    val raw = response.body.string()
                    if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                    val parsed = json.decodeFromString(AccountDevicePollResponse.serializer(), raw)
                    if (parsed.status == "approved") {
                        val token = parsed.token?.takeIf { it.isNotBlank() }
                            ?: throw IOException(parsed.error ?: appContext.getString(R.string.account_token_missing))
                        val user = parsed.user ?: throw IOException(parsed.error ?: appContext.getString(R.string.account_login_failed))
                        saveSession(
                            AccountSession(
                                baseUrl = resolvedBase(baseUrl) ?: "",
                                token = token,
                                user = user,
                                expiresAt = expiresAt(parsed.expiresIn),
                            ),
                        )
                    }
                    parsed
                }
            }
        }

    suspend fun follows(baseUrl: String): Result<AccountFollowsResponse> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val current = sessionFor(baseUrl) ?: throw IOException(appContext.getString(R.string.account_login_required))
            val api = apiBase(current.baseUrl) ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
            val request = Request.Builder()
                .url(api + "follows")
                .header("Authorization", "Bearer ${current.token}")
                .header(CSRF_HEADER, CSRF_VALUE)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val raw = response.body.string()
                if (response.code == 401) {
                    removeSession(current.baseUrl)
                    throw IOException(appContext.getString(R.string.account_session_expired))
                }
                if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                json.decodeFromString(AccountFollowsResponse.serializer(), raw)
            }
        }
    }

    suspend fun setFollow(
        baseUrl: String,
        authorHash: String,
        follow: Boolean,
    ): Result<AccountFollowChangeResponse> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val current = sessionFor(baseUrl) ?: throw IOException(appContext.getString(R.string.account_login_required))
            val api = apiBase(current.baseUrl) ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
            val body = json.encodeToString(
                AccountFollowRequest.serializer(),
                AccountFollowRequest(authorHash),
            ).toRequestBody(JSON_MEDIA)
            val request = Request.Builder()
                .url(api + if (follow) "follows/follow" else "follows/unfollow")
                .header("Authorization", "Bearer ${current.token}")
                .header(CSRF_HEADER, CSRF_VALUE)
                .post(body)
                .build()
            client.newCall(request).execute().use { response ->
                val raw = response.body.string()
                if (response.code == 401) {
                    removeSession(current.baseUrl)
                    throw IOException(appContext.getString(R.string.account_session_expired))
                }
                if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                json.decodeFromString(AccountFollowChangeResponse.serializer(), raw)
            }
        }
    }

    suspend fun getPreferences(baseUrl: String): Result<AccountPreferencesResponse> =
        withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val current = sessionFor(baseUrl)
                    ?: throw IOException(appContext.getString(R.string.account_login_required))
                val api = apiBase(current.baseUrl)
                    ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
                val request = Request.Builder()
                    .url(api + "preferences")
                    .header("Authorization", "Bearer ${current.token}")
                    .header(CSRF_HEADER, CSRF_VALUE)
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    val raw = response.body.string()
                    if (response.code == 401) {
                        removeSession(current.baseUrl)
                        throw IOException(appContext.getString(R.string.account_session_expired))
                    }
                    if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                    json.decodeFromString(AccountPreferencesResponse.serializer(), raw)
                }
            }
        }

    suspend fun savePreferences(
        baseUrl: String,
        showR18: Boolean?,
        consentVersion: Long?,
    ): Result<AccountPreferencesResponse> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val current = sessionFor(baseUrl) ?: throw IOException(appContext.getString(R.string.account_login_required))
            val api = apiBase(current.baseUrl) ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
            val body = json.encodeToString(
                AccountPreferencesRequest.serializer(),
                AccountPreferencesRequest(showR18, consentVersion),
            ).toRequestBody(JSON_MEDIA)
            val request = Request.Builder()
                .url(api + "preferences")
                .header("Authorization", "Bearer ${current.token}")
                .header(CSRF_HEADER, CSRF_VALUE)
                .post(body)
                .build()
            client.newCall(request).execute().use { response ->
                val raw = response.body.string()
                if (response.code == 401) {
                    removeSession(current.baseUrl)
                    throw IOException(appContext.getString(R.string.account_session_expired))
                }
                if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                json.decodeFromString(AccountPreferencesResponse.serializer(), raw)
            }
        }
    }

    suspend fun nextThemeId(baseUrl: String): Result<AccountThemeIdResponse> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val current = requireSession(baseUrl)
            val api = apiBase(current.baseUrl) ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
            val request = Request.Builder()
                .url(api + "theme-id/next")
                .header("Authorization", "Bearer ${current.token}")
                .header(CSRF_HEADER, CSRF_VALUE)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val raw = response.body.string()
                if (response.code == 401) {
                    removeSession(current.baseUrl)
                    throw IOException(appContext.getString(R.string.account_session_expired))
                }
                if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                json.decodeFromString(AccountThemeIdResponse.serializer(), raw)
            }
        }
    }

    suspend fun myThemes(baseUrl: String): Result<List<AccountThemeSummary>> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val current = requireSession(baseUrl)
            val api = apiBase(current.baseUrl) ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
            val request = Request.Builder()
                .url(api + "my-themes")
                .header("Authorization", "Bearer ${current.token}")
                .header(CSRF_HEADER, CSRF_VALUE)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val raw = response.body.string()
                if (response.code == 401) {
                    removeSession(current.baseUrl)
                    throw IOException(appContext.getString(R.string.account_session_expired))
                }
                if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                json.decodeFromString(AccountThemesResponse.serializer(), raw).themes
            }
        }
    }

    suspend fun mySubmissions(baseUrl: String): Result<List<AccountSubmission>> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val current = requireSession(baseUrl)
            val api = apiBase(current.baseUrl) ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
            val request = Request.Builder()
                .url(api + "submissions")
                .header("Authorization", "Bearer ${current.token}")
                .header(CSRF_HEADER, CSRF_VALUE)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val raw = response.body.string()
                if (response.code == 401) {
                    removeSession(current.baseUrl)
                    throw IOException(appContext.getString(R.string.account_session_expired))
                }
                if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                json.decodeFromString(AccountSubmissionsResponse.serializer(), raw).submissions
            }
        }
    }

    suspend fun withdrawTheme(id: String, baseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val current = requireSession(baseUrl)
            val api = apiBase(current.baseUrl) ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
            val body = json.encodeToString(
                kotlinx.serialization.json.buildJsonObject { put("id", kotlinx.serialization.json.JsonPrimitive(id)) },
            ).toRequestBody(JSON_MEDIA)
            val request = Request.Builder()
                .url(api + "my-themes/withdraw")
                .header("Authorization", "Bearer ${current.token}")
                .header(CSRF_HEADER, CSRF_VALUE)
                .post(body)
                .build()
            client.newCall(request).execute().use { response ->
                val raw = response.body.string()
                if (response.code == 401) {
                    removeSession(current.baseUrl)
                    throw IOException(appContext.getString(R.string.account_session_expired))
                }
                if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                json.decodeFromString(AccountSimpleResponse.serializer(), raw).message.orEmpty()
            }
        }
    }

    suspend fun restoreTheme(id: String, baseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val current = requireSession(baseUrl)
            val api = apiBase(current.baseUrl) ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
            val body = json.encodeToString(
                kotlinx.serialization.json.buildJsonObject { put("id", kotlinx.serialization.json.JsonPrimitive(id)) },
            ).toRequestBody(JSON_MEDIA)
            val request = Request.Builder()
                .url(api + "my-themes/restore")
                .header("Authorization", "Bearer ${current.token}")
                .header(CSRF_HEADER, CSRF_VALUE)
                .post(body)
                .build()
            client.newCall(request).execute().use { response ->
                val raw = response.body.string()
                if (response.code == 401) {
                    removeSession(current.baseUrl)
                    throw IOException(appContext.getString(R.string.account_session_expired))
                }
                if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                json.decodeFromString(AccountSimpleResponse.serializer(), raw).message.orEmpty()
            }
        }
    }

    suspend fun comments(baseUrl: String, themeId: String): Result<ThemeCommentsResponse> =
        withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val api = apiBase(baseUrl)
                    ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
                val current = sessionFor(baseUrl)
                val builder = Request.Builder()
                    .url(api + "themes/" + java.net.URLEncoder.encode(themeId, "UTF-8") + "/comments")
                    .header(CSRF_HEADER, CSRF_VALUE)
                    .get()
                if (current != null) {
                    builder.header("Authorization", "Bearer ${current.token}")
                }
                client.newCall(builder.build()).execute().use { response ->
                    val raw = response.body.string()
                    if (response.code == 401) {
                        if (current != null) removeSession(current.baseUrl)
                        throw IOException(appContext.getString(R.string.account_session_expired))
                    }
                    if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                    json.decodeFromString(ThemeCommentsResponse.serializer(), raw)
                }
            }
        }

    suspend fun postComment(
        baseUrl: String,
        themeId: String,
        content: String,
        visibility: String,
        parentId: String?,
    ): Result<ThemeComment> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val current = requireSession(baseUrl)
            val api = apiBase(current.baseUrl)
                ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
            val body = json.encodeToString(
                ThemeCommentCreateRequest.serializer(),
                ThemeCommentCreateRequest(content = content, visibility = visibility, parentId = parentId),
            ).toRequestBody(JSON_MEDIA)
            val request = Request.Builder()
                .url(api + "themes/" + java.net.URLEncoder.encode(themeId, "UTF-8") + "/comments")
                .header("Authorization", "Bearer ${current.token}")
                .header(CSRF_HEADER, CSRF_VALUE)
                .post(body)
                .build()
            client.newCall(request).execute().use { response ->
                val raw = response.body.string()
                if (response.code == 401) {
                    removeSession(current.baseUrl)
                    throw IOException(appContext.getString(R.string.account_session_expired))
                }
                if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                val parsed = json.decodeFromString(ThemeCommentCreatedResponse.serializer(), raw)
                parsed.comment ?: throw IOException(parsed.error ?: "Comment failed")
            }
        }
    }

    suspend fun deleteComment(baseUrl: String, id: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val current = requireSession(baseUrl)
                val api = apiBase(current.baseUrl)
                    ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
                val body = kotlinx.serialization.json.buildJsonObject {
                    put("id", kotlinx.serialization.json.JsonPrimitive(id))
                }.toString().toRequestBody(JSON_MEDIA)
                val request = Request.Builder()
                    .url(api + "comments/delete")
                    .header("Authorization", "Bearer ${current.token}")
                    .header(CSRF_HEADER, CSRF_VALUE)
                    .post(body)
                    .build()
                client.newCall(request).execute().use { response ->
                    val raw = response.body.string()
                    if (response.code == 401) {
                        removeSession(current.baseUrl)
                        throw IOException(appContext.getString(R.string.account_session_expired))
                    }
                    if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                    val parsed = json.decodeFromString(AccountCommentChangeResponse.serializer(), raw)
                    if (!parsed.ok) throw IOException(parsed.error ?: "Delete failed")
                }
            }
        }

    suspend fun messages(baseUrl: String): Result<AccountMessagesResponse> =
        withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val current = requireSession(baseUrl)
                val api = apiBase(current.baseUrl)
                    ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
                val request = Request.Builder()
                    .url(api + "messages")
                    .header("Authorization", "Bearer ${current.token}")
                    .header(CSRF_HEADER, CSRF_VALUE)
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    val raw = response.body.string()
                    if (response.code == 401) {
                        removeSession(current.baseUrl)
                        throw IOException(appContext.getString(R.string.account_session_expired))
                    }
                    if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                    json.decodeFromString(AccountMessagesResponse.serializer(), raw)
                }
            }
        }

    suspend fun searchUsers(baseUrl: String, query: String): Result<List<AccountUserSummary>> =
        withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val current = requireSession(baseUrl)
                val api = apiBase(current.baseUrl)
                    ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
                val request = Request.Builder()
                    .url(api + "users/search?q=" + java.net.URLEncoder.encode(query, "UTF-8"))
                    .header("Authorization", "Bearer ${current.token}")
                    .header(CSRF_HEADER, CSRF_VALUE)
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    val raw = response.body.string()
                    if (response.code == 401) {
                        removeSession(current.baseUrl)
                        throw IOException(appContext.getString(R.string.account_session_expired))
                    }
                    if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                    val base = resolvedBase(current.baseUrl) ?: current.baseUrl
                    json.decodeFromString(AccountUserSearchResponse.serializer(), raw)
                        .users
                        .map { user ->
                            user.copy(
                                avatarUrl = user.avatarUrl
                                    .takeIf { it.isNotBlank() }
                                    ?.let { path -> base + path.removePrefix("/") }
                                    .orEmpty(),
                            )
                        }
                }
            }
        }

    suspend fun themeHistory(
        baseUrl: String,
        kind: String,
        limit: Int = 100,
    ): Result<List<AccountHistoryItem>> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val current = requireSession(baseUrl)
            val api = apiBase(current.baseUrl)
                ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
            val request = Request.Builder()
                .url(api + "history?kind=" + encodeUrlPart(kind) + "&limit=" + limit)
                .header("Authorization", "Bearer ${current.token}")
                .header(CSRF_HEADER, CSRF_VALUE)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val raw = response.body.string()
                if (response.code == 401) {
                    removeSession(current.baseUrl)
                    throw IOException(appContext.getString(R.string.account_session_expired))
                }
                if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                json.decodeFromString(AccountHistoryResponse.serializer(), raw).items
            }
        }
    }

    suspend fun recordThemeHistory(
        baseUrl: String,
        kind: String,
        themeId: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val current = requireSession(baseUrl)
            val api = apiBase(current.baseUrl)
                ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
            val body = json.encodeToString(
                AccountHistoryRequest.serializer(),
                AccountHistoryRequest(themeId = themeId, kind = kind),
            ).toRequestBody(JSON_MEDIA)
            val path = if (kind == HISTORY_KIND_VIEW) "history/view" else "history/download"
            val request = Request.Builder()
                .url(api + path)
                .header("Authorization", "Bearer ${current.token}")
                .header(CSRF_HEADER, CSRF_VALUE)
                .post(body)
                .build()
            client.newCall(request).execute().use { response ->
                val raw = response.body.string()
                if (response.code == 401) {
                    removeSession(current.baseUrl)
                    throw IOException(appContext.getString(R.string.account_session_expired))
                }
                if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                Unit
            }
        }
    }

    suspend fun deleteThemeHistory(
        baseUrl: String,
        kind: String,
        ids: List<Long> = emptyList(),
        all: Boolean = false,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val current = requireSession(baseUrl)
            val api = apiBase(current.baseUrl)
                ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
            val payload = kotlinx.serialization.json.buildJsonObject {
                put("kind", kotlinx.serialization.json.JsonPrimitive(kind))
                put("all", kotlinx.serialization.json.JsonPrimitive(all))
                put(
                    "ids",
                    kotlinx.serialization.json.JsonArray(
                        ids.map { kotlinx.serialization.json.JsonPrimitive(it) },
                    ),
                )
            }
            val request = Request.Builder()
                .url(api + "history/delete")
                .header("Authorization", "Bearer ${current.token}")
                .header(CSRF_HEADER, CSRF_VALUE)
                .post(payload.toString().toRequestBody(JSON_MEDIA))
                .build()
            client.newCall(request).execute().use { response ->
                val raw = response.body.string()
                if (response.code == 401) {
                    removeSession(current.baseUrl)
                    throw IOException(appContext.getString(R.string.account_session_expired))
                }
                if (!response.isSuccessful) throw IOException(parseError(raw, response.code))
                Unit
            }
        }
    }

    /** Fetches the current package of an owned theme for the edit form. */
    suspend fun downloadMyThemePackage(baseUrl: String, id: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatchingCancellable {
                val current = requireSession(baseUrl)
                val api = apiBase(current.baseUrl)
                    ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
                val url = api + "my-themes/" + encodeUrlPart(id) + "/download?history=0"
                downloadToFile(current, url, editDir(id), "package.sukisu")
            }
        }

    /** Fetches a store image (preview, avatar, screenshot) with the account session. */
    suspend fun downloadAccountAsset(
        baseUrl: String,
        path: String,
        filename: String,
        cacheKey: String,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val current = requireSession(baseUrl)
            val api = apiBase(current.baseUrl)
                ?: throw IOException(appContext.getString(R.string.theme_store_invalid_url))
            val url = api + "preview?path=" + java.net.URLEncoder.encode(path, "UTF-8")
            downloadToFile(current, url, editDir(cacheKey), filename)
        }
    }

    private fun editDir(key: String): File {
        val safe = key.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "theme" }
        return File(appContext.cacheDir, "theme_store/edit/$safe").apply { mkdirs() }
    }

    private suspend fun downloadToFile(
        session: AccountSession,
        url: String,
        directory: File,
        filename: String,
    ): File {
        directory.mkdirs()
        ResumableDownload.cleanupStale(directory, 7L * 24 * 60 * 60 * 1000)
        val file = File(directory, filename)
        val part = File(directory, "$filename.part")
        val result = try {
            ResumableDownload.downloadToPart(
                client = client,
                partFile = part,
                maxBytes = MAX_ACCOUNT_DOWNLOAD_BYTES,
                requestBuilder = {
                    Request.Builder()
                        .url(url)
                        .header("Authorization", "Bearer ${session.token}")
                        .header(CSRF_HEADER, CSRF_VALUE)
                        .get()
                        .build()
                },
                checkActive = { coroutineContext.ensureActive() },
                onNonSuccess = { code, body ->
                    if (code == 401) {
                        removeSession(session.baseUrl)
                        IOException(appContext.getString(R.string.account_session_expired))
                    } else {
                        IOException(parseError(body, code))
                    }
                },
            )
        } catch (e: DownloadLimitExceededException) {
            throw IOException("download exceeds ${MAX_ACCOUNT_DOWNLOAD_BYTES / (1024 * 1024)} MiB")
        }
        val downloaded = result.file
        if (file.exists() && !file.delete()) {
            throw IOException("unable to replace cached file: $filename")
        }
        if (!downloaded.renameTo(file)) {
            try {
                downloaded.inputStream().use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                }
                downloaded.delete()
            } catch (e: IOException) {
                file.delete()
                throw e
            }
        }
        return file
    }

    suspend fun logout(baseUrl: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val current = sessionFor(baseUrl)
            if (current != null) {
                val api = apiBase(current.baseUrl)
                if (api != null) {
                    val request = Request.Builder()
                        .url(api + "auth/logout")
                        .header("Authorization", "Bearer ${current.token}")
                        .header(CSRF_HEADER, CSRF_VALUE)
                        .post("{}".toRequestBody(JSON_MEDIA))
                        .build()
                    runCatching { client.newCall(request).execute().close() }
                }
                removeSession(current.baseUrl)
            }
        }
    }
}
