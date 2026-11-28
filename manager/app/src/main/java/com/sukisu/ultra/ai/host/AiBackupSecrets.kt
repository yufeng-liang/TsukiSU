package com.sukisu.ultra.ai.host

import android.content.Context
import com.sukisu.ultra.ksuApp

/**
 * 「AI 备份是否包含密钥」这一个开关。
 *
 * 默认不包含：AI 的 API Key、MCP 请求头里的 token、联网搜索的 key 都是消耗型凭据，
 * 而备份会落到本地共享存储、WebDAV 甚至别人的网盘上。开关放在管理器设置里（`settings`
 * prefs），用户明确勾选才写进归档。
 *
 * 开关是**本机偏好，故意不进归档**：键名里带 `secret`，导出与恢复都会被设置源当成凭据
 * 拦掉（见 AppSettingsBackupSource.isSensitive/skipOnRestore）。这是想要的方向——密钥是否
 * 外泄只能由本机用户自己决定，恢复别处的一份归档不能替他把开关打开。
 */
object AiBackupSecrets {

    private const val PREFS = "settings"
    private const val KEY_INCLUDE_SECRETS = "ai_backup_include_secrets"

    fun includeSecrets(context: Context = ksuApp): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_INCLUDE_SECRETS, false)

    fun setIncludeSecrets(value: Boolean, context: Context = ksuApp) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_INCLUDE_SECRETS, value)
            .apply()
    }
}
