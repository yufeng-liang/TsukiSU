package com.sukisu.ultra.data.security

import android.content.SharedPreferences
import android.util.Log
import androidx.annotation.StringRes
import com.sukisu.ultra.R
import com.sukisu.ultra.data.backup.CredentialCipher
import com.sukisu.ultra.data.backup.KeystoreKeyProvider
import javax.crypto.SecretKey

/**
 * 账号登录令牌的 Keystore 加密存储。
 *
 * - AES-256/GCM 信封（复用 [CredentialCipher]，格式 `v1:<iv base64>:<ciphertext base64+tag>`），
 *   独立密钥别名 [KEY_ALIAS]，与 WebDAV、上传会话那几把密钥互不连坐：一把被系统清掉不牵动别的凭据。
 * - **硬失败，不回退明文**：Keystore 不可用（取/生成密钥或加解密抛错）时不写明文到 prefs，
 *   抛 [AccountTokenStoreUnavailableException]，由调用方走界面已有的错误横幅提示。
 *   宁可这条登录态存不下来，也不把令牌以明文落盘。
 * - 老明文一次性迁移：读到升级前留下的明文时，这一次原样读出（不逼用户重登），同时尝试加密回写；
 *   迁移成功后明文被密文覆盖，失败则保留明文等下次 Keystore 恢复再迁。
 *
 * 令牌按 baseUrl 分键存在账号同一份 prefs 文件里（备份规则整份排除该文件，见 backup_rules /
 * data_extraction_rules），盘上不出现裸令牌。
 */
internal object AccountTokenStore {

    private const val TAG = "AccountTokenStore"
    private const val KEY_ALIAS = "tsukisu_account_token"
    private const val KEY_PREFIX = "token:"
    private const val ENVELOPE_PREFIX = "v1:"

    /** 取（或生成）本存储专属的 Keystore 密钥；失败抛出，由上层折成硬失败异常。 */
    private fun key(): SecretKey = KeystoreKeyProvider.key(KEY_ALIAS)

    /** 令牌在 prefs 里的键名。 */
    fun keyFor(baseUrl: String): String = KEY_PREFIX + baseUrl

    /** 读取某 baseUrl 的令牌；没存过、信封损坏或密钥被清都返回 null（按未登录处理）。 */
    fun read(prefs: SharedPreferences, baseUrl: String): String? {
        val envelope = prefs.getString(keyFor(baseUrl), null) ?: return null
        return runCatching { open(envelope) }.getOrNull()
    }

    /** 解密信封；不是信封（老明文）时原样返回，供一次性迁移识别。 */
    fun open(envelope: String): String? {
        if (!envelope.startsWith(ENVELOPE_PREFIX)) return envelope
        val key = runCatching { key() }.getOrNull() ?: return null
        return runCatching { CredentialCipher.decrypt(key, envelope) }.getOrNull()
    }

    /**
     * 加密成信封。Keystore 不可用时硬失败：抛 [AccountTokenStoreUnavailableException]，
     * 不返回明文、不落盘。原始 Keystore 异常只进日志，不带到界面。
     */
    fun seal(plain: String): String {
        val key = runCatching { key() }.getOrElse { error ->
            Log.w(TAG, "Keystore 不可用，拒绝明文保存账号令牌", error)
            throw AccountTokenStoreUnavailableException(R.string.account_secure_store_unavailable)
        }
        return runCatching { CredentialCipher.encrypt(key, plain) }.getOrElse { error ->
            Log.w(TAG, "账号令牌加密失败", error)
            throw AccountTokenStoreUnavailableException(R.string.account_secure_store_unavailable)
        }
    }
}

/**
 * Keystore 不可用时抛出的硬失败：拒绝把账号令牌写成明文。
 * [resId] 是界面错误横幅要展示的本地化文案资源；原始 Keystore 异常由 [AccountTokenStore] 记日志。
 */
internal class AccountTokenStoreUnavailableException(
    @StringRes val resId: Int,
) : Exception("account secure storage unavailable")
