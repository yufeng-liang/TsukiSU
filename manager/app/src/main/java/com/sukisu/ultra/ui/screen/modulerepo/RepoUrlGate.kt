package com.sukisu.ultra.ui.screen.modulerepo

import android.net.Uri
import androidx.compose.ui.platform.UriHandler
import com.sukisu.ultra.data.registry.RegistryUrls

/**
 * 商店外链统一门禁：只放行 http/https/mailto，其余 scheme（`intent:`、`market:`、自定义协议等）
 * 直接丢弃，不交给系统 `UriHandler`。
 *
 * 索引内容里的作者链接、出处链接、仓库地址都是第三方可写的字符串；Markdown 渲染器在自己的
 * 链接层做过同样的门禁，作者卡片/出处按钮这一侧收口到这里，与渲染器口径一致。
 */
internal fun isSafeRepoUri(uri: String): Boolean {
    if (uri.isBlank()) return false
    val scheme = runCatching { Uri.parse(uri).scheme?.lowercase() }.getOrNull() ?: return false
    return when (scheme) {
        "mailto" -> true
        "http", "https" -> RegistryUrls.isWebUrl(uri)
        else -> false
    }
}

/** 放行才打开；不安全的地址静默忽略（不抛异常、不弹窗）。 */
internal fun UriHandler.safeOpenUri(uri: String) {
    if (isSafeRepoUri(uri)) openUri(uri)
}
