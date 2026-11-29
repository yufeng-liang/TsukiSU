package com.sukisu.ultra.ai

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * AI 设置里的敏感字段（搜索 Key、MCP 请求头）落盘加密。
 *
 * 使用 Android Keystore 里的 AES/GCM 密钥，密文带 `enc1:` 前缀；读取到旧版明文时
 * 会原样返回并顺手加密回写，不需要用户重新填一遍 Key。Keystore 不可用时退化为明文，
 * 保证设置页仍能保存，而不是直接崩溃。
 */
internal object AiSecureStore {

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
            // 旧版明文：读出来时顺手加密回写，失败也不影响本次读取。
            runCatching { prefs.edit().putString(key, encrypt(stored)).apply() }
            return stored
        }
        synchronized(cache) { cache[stored] }?.let { return it }
        val plain = runCatching { decrypt(stored.removePrefix(PREFIX)) }.getOrNull() ?: return null
        synchronized(cache) { cache[stored] = plain }
        return plain
    }

    fun putString(prefs: SharedPreferences, key: String, value: String) {
        val stored = runCatching { encrypt(value) }.getOrDefault(value)
        synchronized(cache) { cache[stored] = value }
        prefs.edit().putString(key, stored).apply()
    }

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
