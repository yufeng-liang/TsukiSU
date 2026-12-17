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

/**
 * 远程横幅图 URL 门禁：复用商店外链的 scheme + host 口径（http/https、绝对地址、非空 host、
 * 无 userinfo），额外拒绝回环 / 链路本地 / RFC1918 私网主机，避免横幅请求指向本机或局域网服务。
 *
 * 与 [isSafeRepoUri] 的差别只在私网主机这一道：外链可以是任意公网域名，横幅这种图片加载更
 * 收口一些。判定不做 DNS 解析，只按主机名 / 字面地址粗判。
 */
internal fun isSafeBannerUrl(url: String): Boolean {
    if (!isSafeRepoUri(url)) return false
    val host = RegistryUrls.hostOf(url) ?: return false
    return !isPrivateOrLoopbackHost(host)
}

/**
 * 回环、链路本地、RFC1918 私网主机名 / 地址粗判（不做 DNS 解析）。
 * 口径与 [RegistryUrls] 内部的私网判定保持一致；该辅助方法在 RegistryUrls 中为 private，
 * 这里在同一门禁层复制一份，避免反向修改 data/registry。
 */
internal fun isPrivateOrLoopbackHost(host: String): Boolean {
    val normalized = host.removePrefix("[").removeSuffix("]")
    if (normalized == "localhost" || normalized == "::1" || normalized == "0.0.0.0") return true
    if (normalized.startsWith("127.")) return true
    if (normalized.startsWith("169.254.")) return true
    if (normalized.startsWith("10.")) return true
    if (normalized.startsWith("192.168.")) return true
    if (normalized.startsWith("172.")) {
        val second = normalized.removePrefix("172.").substringBefore('.')
        val n = second.toIntOrNull()
        if (n != null && n in 16..31) return true
    }
    if (!normalized.contains(':')) return false
    val literal = normalized.substringBefore('%')
    val firstHextet = literal.substringBefore(':').toIntOrNull(16) ?: return false
    return firstHextet in 0xfc00..0xfdff || firstHextet in 0xfe80..0xfebf
}
