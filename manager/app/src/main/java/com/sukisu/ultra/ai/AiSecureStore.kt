package com.sukisu.ultra.ai

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import androidx.annotation.StringRes
import com.sukisu.ultra.R
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * AI 设置里的敏感字段（搜索 Key、MCP 请求头）落盘加密。
 *
 * 使用 Android Keystore 里的 AES/GCM 密钥，密文带 `enc1:` 前缀。
 *
 * 降级策略（显式、可感知，不再静默退化为明文）：
 * - **保存硬失败**：Keystore 不可用（取/生成密钥抛错）时不写明文，直接抛 [SecureStoreUnavailableException]，
 *   由界面提示「设备不支持安全存储」。宁可这条 Key 存不下来，也不把凭据以明文落到磁盘上。
 * - **老明文一次性读取 + 迁移**：读到升级前留下的老版本明文时，允许这一次原样读出（不把用户已存的
 *   Key 清空、不强制重新登录），同时后台尝试加密回写；迁移成功后明文被密文覆盖（即删除明文）。
 *   迁移失败（Keystore 仍不可用）则本次保留明文，并可用 [hasPlaintext] 查到明文状态，等 Keystore
 *   恢复后下次读取再迁。原始 Keystore 异常只进日志。
 */
internal object AiSecureStore {

    private const val TAG = "AiSecureStore"

    private const val PREFIX = "enc1:"
    private const val KEY_ALIAS = "sukisu_ai_settings_v1"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val CACHE_LIMIT = 32

    /**
     * 密文 → 明文的进程内缓存。
     *
     * AES/GCM 的 IV 每次随机，密文一变缓存自然失效，不用额外做失效逻辑；
     * 有了它，设置页在同一进程里来回进好几次也不会反复走 Keystore 握手
     * （那一步动辄几十到几百毫秒，是转场首帧卡顿的元凶之一）。
     */
    private val cache = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > CACHE_LIMIT
    }

    fun getString(prefs: SharedPreferences, key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        if (!stored.startsWith(PREFIX)) {
            // 老版本明文：这一次先原样读出（不丢 Key、不强制重登），同时尝试一次性加密迁移。
            migratePlaintext(prefs, key, stored)
            return stored
        }
        synchronized(cache) { cache[stored] }?.let { return it }
        val plain = runCatching { decrypt(stored.removePrefix(PREFIX)) }.getOrNull() ?: return null
        synchronized(cache) { cache[stored] = plain }
        return plain
    }

    /**
     * 保存敏感字段。Keystore 不可用时**硬失败**：不退回明文落盘，抛 [SecureStoreUnavailableException]
     * 交调用方提示。原始 Keystore 异常只进日志，不塞进对外消息。
     */
    fun putString(prefs: SharedPreferences, key: String, value: String) {
        val stored = runCatching { encrypt(value) }.getOrElse { error ->
            Log.w(TAG, "Keystore 不可用，拒绝明文保存 key=$key", error)
            throw SecureStoreUnavailableException(
                SecureError.UNAVAILABLE,
                R.string.ai_secure_store_unavailable,
            )
        }
        synchronized(cache) { cache[stored] = value }
        prefs.edit().putString(key, stored).apply()
    }

    /**
     * 把老版本明文迁移成 Keystore 密文：成功则写回 `enc1:` 密文，明文随之被覆盖删除；
     * 失败（Keystore 仍不可用）则保留明文本次可用，等下次 Keystore 恢复再迁。
     */
    private fun migratePlaintext(prefs: SharedPreferences, key: String, plain: String) {
        runCatching { encrypt(plain) }
            .onSuccess { encrypted -> prefs.edit().putString(key, encrypted).apply() }
            .onFailure { error -> Log.w(TAG, "明文迁移加密失败 key=$key", error) }
    }

    /** 该 key 当前是否仍是老版本明文（未加密）；调用方可据此提示「当前为明文存储」。 */
    fun hasPlaintext(prefs: SharedPreferences, key: String): Boolean {
        val stored = prefs.getString(key, null) ?: return false
        return !stored.startsWith(PREFIX)
    }

    /**
     * 该 key 是否存了一段加密密文（`enc1:` 前缀）。
     *
     * 配合 [getString] 区分「键不存在」与「密文解不开」：后者读到的是带前缀的密文，
     * 只是解密失败返回 null，调用方可据此标记「不可解密」，避免被默认配置静默覆盖。
     */
    fun hasEncrypted(prefs: SharedPreferences, key: String): Boolean =
        prefs.getString(key, null)?.startsWith(PREFIX) == true

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val ciphertext = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val payload = cipher.iv + ciphertext
        return PREFIX + Base64.encodeToString(payload, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val payload = Base64.decode(encoded, Base64.NO_WRAP)
        require(payload.size > IV_BYTES) { "encrypted payload is too short" }
        val iv = payload.copyOfRange(0, IV_BYTES)
        val ciphertext = payload.copyOfRange(IV_BYTES, payload.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), javax.crypto.spec.GCMParameterSpec(TAG_BITS, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }
}

/** 安全存储对外错误码。 */
internal object SecureError {
    const val UNAVAILABLE = "SECURE_UNAVAILABLE"
}

/**
 * Keystore 不可用时抛出的硬失败：拒绝明文落盘。消息 =「错误码 + 本地化文案」，
 * 原始 Keystore 异常由 [AiSecureStore] 记入日志，不带到界面。
 */
internal class SecureStoreUnavailableException(
    val code: String,
    @StringRes val resId: Int,
) : Exception("[$code] " + aiContext.getString(resId))
