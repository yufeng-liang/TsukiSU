package com.sukisu.ultra.ai.local.ui

import android.content.Context
import com.sukisu.ultra.ai.R

/**
 * 酷安链路失败原因的用户文案。
 *
 * 凭据层与签名层回传的是稳定的英文 kind（apk_missing、no_root……），这里统一翻成当前语言；
 * 已认识的 kind 一律用本地化文案，只有完全未知的异常才退到 message，再把原始值留给「技术详情」。
 */
internal fun coolapkReasonRes(kind: String?): Int = when (kind) {
    "not_installed" -> R.string.ai_coolapk_reason_not_installed
    "root_denied", "no_root" -> R.string.ai_coolapk_reason_root_denied
    "no_identity" -> R.string.ai_coolapk_reason_no_identity
    "prefs_missing" -> R.string.ai_coolapk_reason_prefs_missing
    "parse_error", "parse_ex" -> R.string.ai_coolapk_reason_parse_error
    "su_failed", "su_timeout", "su_exit", "su_ex" -> R.string.ai_coolapk_reason_su_failed
    "apk_missing" -> R.string.ai_coolapk_reason_apk_missing
    "blob_missing", "blob_short", "blob_index", "blob_cache" ->
        R.string.ai_coolapk_reason_blob_missing
    // 这两个是请求签名时算盐失败，不是安装包里缺材料：别把用户引去重装酷安
    "token", "salt_exhausted" -> R.string.ai_coolapk_reason_sign_failed
    "blob_empty" -> R.string.ai_coolapk_reason_blob_empty
    "device_missing" -> R.string.ai_coolapk_reason_device_missing
    else -> R.string.ai_coolapk_reason_unknown
}

/** 失败原因的一行中文（或当前语言）文案；[message] 只用于完全未知的异常兜底。 */
internal fun coolapkReasonText(context: Context, kind: String?, message: String?): String {
    val res = coolapkReasonRes(kind)
    if (res != R.string.ai_coolapk_reason_unknown) return context.getString(res)
    return message?.trim()?.takeIf { it.isNotEmpty() } ?: context.getString(res)
}
