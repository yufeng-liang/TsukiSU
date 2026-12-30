package com.sukisu.ultra.data.repository

import com.sukisu.ultra.data.registry.RegistryUrls
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/**
 * 商店模块图标的地址门禁与解析（解析层与加载层共用）。
 *
 * 索引是第三方可写内容，图标地址不能想指哪就指哪，否则一个恶意索引就能让 App 去请求
 * 本机 / 局域网服务（SSRF）或者把用户的访问痕迹泄露给任意第三方：
 *
 * - 只接受 https 绝对地址：拒绝 http、其他 scheme（`javascript:`、`file:`…）、userinfo、
 *   非标准端口、回环 / 链路本地 / RFC1918 私网主机（复用 [RegistryUrls.isAllowedUnverifiedHop]）；
 * - 索引里的绝对地址要么与索引同源，要么落在仓库既有的 GitHub 下载白名单
 *   （[RegistryUrls.DOWNLOAD_HOSTS]）；
 * - 相对地址（`assets/x.svg`、`/assets/x.svg`）只能在索引同源内解析，拒绝 `..`、`.`、
 *   反斜杠、控制字符、协议相对地址（`//host/...`）与带冒号的伪相对地址，
 *   防止借相对路径跳到别的域名（`../..` 或 `//evil`）；
 * - 路径段先做 URL 解码再校验，`%2e%2e` / `%2f` 这类转义越级同样拒绝；
 * - 解析结果与请求前都必须通过 [isAllowedIconUrl]：解析层保证模型里只出现可加载的地址，
 *   加载层复核保证磁盘快照 / 旧数据里混进坏地址也不会真发出请求。
 *
 * 门禁只是粗判，不做 DNS 解析（与仓库内横幅图门禁 `isSafeBannerUrl` 同一口径）。
 */
internal object RepoIconUrls {

    /** 图标地址长度上限：正常几百字节以内，超长直接丢弃，避免拿超长字符串做缓存键。 */
    private const val MAX_URL_LENGTH = 2048

    /** 允许出现的字符集（URL 里用得到的 ASCII）；`[` `]`（IPv6 字面量）不收，按不支持处理。 */
    private val SAFE_CHARS = Regex("^[A-Za-z0-9._~%!&'()*+,;=:@/?#-]+$")

    /**
     * 解析索引条目里的 `icon` / `iconUrl` 字段：能解析成可加载的 https 绝对地址就返回它，
     * 否则返回 null（调用方按「没给图标」处理，不影响模块本身照常显示）。
     *
     * [indexUrl] 是这份索引文档的实际地址（决定了「同源」是谁）。
     */
    fun resolve(raw: String, indexUrl: String): String? {
        val value = clean(raw) ?: return null
        val origin = indexUrl.trim()
        if (!RegistryUrls.isHttpsUrl(origin)) return null
        val originUri = runCatching { URI(origin) }.getOrNull() ?: return null
        val absolute = runCatching { URI(value).isAbsolute }.getOrDefault(false)
        if (absolute) {
            if (!RegistryUrls.isHttpsUrl(value)) return null
            val sameOrigin = RegistryUrls.isSameOrigin(value, origin)
            if (!sameOrigin) {
                val host = runCatching { URI(value).host }.getOrNull()?.lowercase(Locale.ROOT) ?: return null
                if (host !in RegistryUrls.DOWNLOAD_HOSTS) return null
            }
            return value.takeIf(::isAllowedIconUrl)
        }
        // 协议相对（`//host/x`）与带冒号的伪相对地址（`javascript:...` 之外的 `a:b` 变体）都拒绝。
        if (value.startsWith("//") || value.contains(':')) return null
        if (!isSafeRelativePath(value)) return null
        val resolved = runCatching { originUri.resolve(value) }.getOrNull()?.toString() ?: return null
        if (!RegistryUrls.isSameOrigin(resolved, origin)) return null
        return resolved.takeIf(::isAllowedIconUrl)
    }

    /**
     * 解析注册表 v1 条目里的 `icon` 字段：注册表的路径一律相对站点根（`assets/<hash>.<ext>`），
     * 不是相对声明它的那份文档。
     *
     * [baseUrl] 是 [registryBaseUrl] 算出的站点根；只有 https 的注册表才会真的给出图标地址。
     */
    fun resolveRegistryPath(raw: String, baseUrl: String?): String? {
        val value = clean(raw) ?: return null
        if (baseUrl.isNullOrEmpty()) return null
        // 沿用注册表 API 路径口径：只允许站点根相对路径，拒不合法字符、前导 / 与 `..`。
        if (!RegistryUrls.isValidApiPath(value)) return null
        val resolved = registryDocumentUrl(baseUrl, value)
        if (!RegistryUrls.isAllowedRestrictedResource(resolved, baseUrl)) return null
        return resolved.takeIf(::isAllowedIconUrl)
    }

    /**
     * 请求图标前的最终复核：只放行 https、无 userinfo、标准 443 端口、非私网/回环主机、
     * 无 fragment、路径段合法（解码后不含 `.` / `..` / `/` / `\`）的绝对地址。
     */
    fun isAllowedIconUrl(url: String): Boolean {
        if (url.length > MAX_URL_LENGTH) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        // 先自己判 scheme 非空：RegistryUrls.isAllowedUnverifiedHop 内部对 null scheme 不设防。
        if (uri.scheme.isNullOrEmpty()) return false
        if (!RegistryUrls.isAllowedUnverifiedHop(url)) return false
        if (uri.rawFragment != null) return false
        return isSafeAbsolutePath(uri.rawPath)
    }

    /** 去掉首尾空白与索引里常见的反引号包裹，拒绝空串 / 控制字符 / 引号 / 反斜杠 / 非法字符。 */
    private fun clean(raw: String): String? {
        var value = raw.trim()
        if (value.startsWith("`") && value.endsWith("`") && value.length >= 2) {
            value = value.substring(1, value.length - 1).trim()
        }
        if (value.isEmpty() || value.length > MAX_URL_LENGTH) return null
        for (ch in value) {
            val code = ch.code
            if (code <= 0x20 || code == 0x7f) return null
            if (ch == '\\' || ch == '"' || ch == '<' || ch == '>' || ch == '`') return null
        }
        if (!SAFE_CHARS.matches(value)) return null
        return value
    }

    private fun isSafeRelativePath(value: String): Boolean {
        // 只允许一个前导斜杠（`//` 已在 resolve 入口拒绝）；路径段逐个解码后校验。
        val path = value.removePrefix("/")
        if (path.isEmpty()) return false
        for (raw in path.substringBefore('?').split('/')) {
            if (!isSafeSegment(raw)) return false
        }
        return true
    }

    private fun isSafeAbsolutePath(rawPath: String?): Boolean {
        if (rawPath.isNullOrEmpty() || !rawPath.startsWith("/") || rawPath == "/") return false
        for (raw in rawPath.substring(1).split('/')) {
            if (!isSafeSegment(raw)) return false
        }
        return true
    }

    /** 单段路径校验：解码后不能为空、不能是 `.` / `..`、不能含路径分隔符或反斜杠。 */
    private fun isSafeSegment(raw: String): Boolean {
        val decoded = decodeSegment(raw) ?: return false
        if (decoded.isEmpty() || decoded == "." || decoded == "..") return false
        if (decoded.contains('/') || decoded.contains('\\')) return false
        return true
    }

    private fun decodeSegment(s: String): String? =
        runCatching { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrNull()
}