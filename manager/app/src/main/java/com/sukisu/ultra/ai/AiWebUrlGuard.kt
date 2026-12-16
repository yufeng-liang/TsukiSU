package com.sukisu.ultra.ai

import com.sukisu.ultra.ai.host.ModuleFlashGuards
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.UnknownHostException
import java.nio.charset.Charset
import java.nio.charset.IllegalCharsetNameException
import java.nio.charset.UnsupportedCharsetException
import java.util.Locale
import okhttp3.Dns
import okhttp3.Response

/**
 * 网页 URL 安全校验（SSRF 防护）。
 *
 * 只允许 http/https，并且目标主机解析出的所有 IP 都不能是环回、私有、链路本地、
 * 组播等内网地址；重定向的每一跳都要重新走这里的校验。
 */
object AiWebUrlGuard {

    private val ALLOWED_SCHEMES = setOf("http", "https")

    /**
     * 云元数据入口主机名：这些主机名即使 DNS 暂时解析到公网 IP，也属于不该被助手访问的
     * 元数据服务（典型如 GCP 的 metadata.google.internal → 169.254.169.254）。
     * 直接按主机名拦截，不依赖 DNS 结果。
     */
    private val CLOUD_METADATA_HOSTS = setOf(
        "metadata.google.internal",
        "metadata.goog",
    )

    /**
     * 校验并返回规范化后的 URL；不通过时抛出 [IllegalArgumentException]，
     * 错误信息可以直接展示给模型/用户。
     */
    fun requireSafeUrl(raw: String): String {
        val cleaned = raw.trim()
        require(cleaned.isNotEmpty()) { "url is required" }
        val uri = runCatching { URI(cleaned) }.getOrNull()
            ?: throw IllegalArgumentException("url is invalid")
        val scheme = uri.scheme?.lowercase()
        require(scheme in ALLOWED_SCHEMES) { "url must start with http:// or https://" }
        val host = uri.host?.trim()?.trim('[', ']')?.trimEnd('.')?.lowercase()
        require(!host.isNullOrBlank()) { "url must include a host" }
        require(!isForbiddenHostname(host)) { "拒绝访问内网地址：$host" }

        // 先做 DNS 解析，域名指向内网时直接拒绝。
        // 注意：这里与真正建连之间仍有 DNS 重绑定（TOCTOU）窗口，因此用于抓取的
        // OkHttp 客户端必须配上 [AiWebVerifyingDns]，在建连侧对解析结果再复验一次。
        val addresses = try {
            InetAddress.getAllByName(host).toList()
        } catch (error: UnknownHostException) {
            throw IllegalArgumentException("无法解析目标主机：$host")
        }
        require(addresses.isNotEmpty()) { "无法解析目标主机：$host" }
        require(addresses.none { isForbiddenAddress(it) }) { "拒绝访问内网地址：$host" }
        return cleaned
    }

    /** 相对 Location 解析成绝对地址；解析失败按非法 URL 处理。 */
    fun resolveRedirect(currentUrl: String, location: String): String {
        val resolved = runCatching { URI(currentUrl).resolve(location.trim()).toString() }.getOrNull()
            ?: throw IllegalArgumentException("重定向地址无效")
        return requireSafeUrl(resolved)
    }

    /** 主机名是否命中内网/本机/元数据；公开给连接侧的 Dns 与酷安工具复用。 */
    fun isForbiddenHostname(host: String): Boolean {
        val h = host.trim().trim('[', ']').trimEnd('.').lowercase(Locale.ROOT)
        if (h.isEmpty()) return false
        if (h in CLOUD_METADATA_HOSTS) return true
        // 复用刷入链路同一套判定：含十进制/八进制/十六进制多写法 IPv4 与 IPv6 字面量解析。
        return ModuleFlashGuards.privateHost(h) ||
            h.endsWith(".internal") ||
            h.endsWith(".lan") ||
            h.endsWith(".home")
    }

    /** 判断单个已解析地址是否属于内网/本机范围。 */
    fun isForbiddenAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isLoopbackAddress ||
            address.isLinkLocalAddress || address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) {
            return true
        }
        val bytes = address.address.map { it.toInt() and 0xFF }
        return when (address) {
            is Inet4Address -> isForbiddenIpv4(bytes)
            is Inet6Address -> isForbiddenIpv6(bytes)
            else -> false
        }
    }

    private fun isForbiddenIpv4(bytes: List<Int>): Boolean {
        if (bytes.size != 4) return false
        val first = bytes[0]
        val second = bytes[1]
        return first == 0 ||                       // 0.0.0.0/8
            first == 10 ||                          // 10.0.0.0/8
            first == 127 ||                         // 127.0.0.0/8
            (first == 169 && second == 254) ||      // 169.254.0.0/16 链路本地
            (first == 172 && second in 16..31) ||   // 172.16.0.0/12
            (first == 192 && second == 168) ||      // 192.168.0.0/16
            (first == 100 && second in 64..127) ||  // 100.64.0.0/10 运营商级 NAT
            (first == 198 && second in 18..19) ||   // 198.18.0.0/15 基准测试网段
            first >= 224                            // 组播/保留
    }

    private fun isForbiddenIpv6(bytes: List<Int>): Boolean {
        if (bytes.size != 16) return false
        // IPv4-mapped：::ffff:a.b.c.d，按内嵌的 IPv4 判断。
        if (bytes.slice(0 until 10).all { it == 0 } && bytes[10] == 0xFF && bytes[11] == 0xFF) {
            return isForbiddenIpv4(bytes.slice(12 until 16))
        }
        // :: 与 ::1
        if (bytes.slice(0 until 15).all { it == 0 }) {
            return bytes[15] == 0 || bytes[15] == 1
        }
        val first = bytes[0]
        val second = bytes[1]
        if ((first and 0xFE) == 0xFC) return true          // fc00::/7 唯一本地地址
        if (first == 0xFE && (second and 0xC0) == 0x80) return true // fe80::/10 链路本地
        if (first == 0xFF) return true                     // ff00::/8 组播
        return false
    }
}

/**
 * 建连侧复验 DNS 的 OkHttp [Dns]：在连接真正发起时再解析一次主机，
 * 并对每个解析出的地址跑 [AiWebUrlGuard.isForbiddenAddress] 复验，
 * 命中内网/回环/链路本地/元数据地址直接抛异常，堵上校验与建连之间的 DNS 重绑定窗口。
 *
 * 与入口 [AiWebUrlGuard.requireSafeUrl] 配合：入口先拦一次，建连侧再拦一次；
 * 重定向仍由调用方逐跳过 [AiWebUrlGuard.resolveRedirect]。
 */
internal object AiWebVerifyingDns : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        if (AiWebUrlGuard.isForbiddenHostname(hostname)) {
            throw UnknownHostException("该主机属于本机/内网/元数据地址，禁止访问：$hostname")
        }
        val resolved = Dns.SYSTEM.lookup(hostname)
        val allowed = resolved.filterNot { AiWebUrlGuard.isForbiddenAddress(it) }
        if (allowed.isEmpty()) {
            throw UnknownHostException("主机解析到了受限内网地址：$hostname")
        }
        return allowed
    }
}

/**
 * 流式读取响应体并限制原始字节数，避免大页面/大响应把内存打满。
 * 超过 [maxBytes] 时截断，并在末尾追加一段说明。
 *
 * 编码口径（P2-15）：先解析 Content-Type 的 charset；缺失时读 HTML `<meta charset>`；
 * 仍未知回退 UTF-8。截断发生在字节边界时，去掉末尾可能被切一半的多字节字符，
 * 避免出现半个中文/代理对。
 */
internal fun Response.readBodyLimited(maxBytes: Int): String {
    val contentType = header("Content-Type")
    val raw = readRawBounded(maxBytes)
    val charset = charsetFromContentType(contentType) ?: charsetFromHtmlMeta(raw.first) ?: Charsets.UTF_8
    var text = String(raw.first, charset)
    if (raw.second) text = trimTrailingIncompleteChar(text)
    return if (raw.second) {
        "$text\n\n[响应超过 ${maxBytes / 1024} KB，已截断]"
    } else {
        text
    }
}

/** 按原始字节上限流式读取，返回 (字节数组, 是否被截断)。 */
private fun Response.readRawBounded(maxBytes: Int): Pair<ByteArray, Boolean> {
    val input = body.byteStream()
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var remaining = maxBytes
    var truncated = false
    while (remaining > 0) {
        val read = input.read(buffer, 0, minOf(buffer.size, remaining))
        if (read < 0) break
        output.write(buffer, 0, read)
        remaining -= read
    }
    if (remaining == 0 && input.read() != -1) {
        truncated = true
    }
    return output.toByteArray() to truncated
}

/** 从 Content-Type 头解析 charset；缺失或不认识时返回 null（交给上层回退）。 */
internal fun charsetFromContentType(contentType: String?): Charset? {
    if (contentType.isNullOrEmpty()) return null
    val match = CHARSET_LABEL_RE.find(contentType) ?: return null
    return matchCharset(match.groupValues[1])
}

/** 从 HTML 头部 `<meta charset>` / `<meta http-equiv="Content-Type" ...>` 解析编码。 */
internal fun charsetFromHtmlMeta(raw: ByteArray): Charset? {
    // 用 ISO-8859-1 做 1:1 字节映射，只扫前 4KB；meta 声明一般在文档开头。
    val scanLen = minOf(raw.size, 4096)
    val head = String(raw, 0, scanLen, Charsets.ISO_8859_1)
    val match = META_CHARSET_RE.find(head) ?: return null
    return matchCharset(match.groupValues[1])
}

private fun matchCharset(label: String): Charset? {
    val canonical = label.trim().lowercase(Locale.ROOT)
    if (canonical.isEmpty()) return null
    return try {
        Charset.forName(canonical)
    } catch (_: IllegalCharsetNameException) {
        null
    } catch (_: UnsupportedCharsetException) {
        null }
}

/** 去掉被截断在末尾的残缺字符：孤立高代理对，以及解码失败留下的尾随替换符。 */
internal fun trimTrailingIncompleteChar(text: String): String {
    var result = text
    while (result.isNotEmpty()) {
        val last = result[result.length - 1]
        val trailingReplacement = last == '\uFFFD'
        val trailingHighSurrogate = last.isHighSurrogate()
        if (trailingReplacement || trailingHighSurrogate) {
            result = result.substring(0, result.length - 1)
        } else {
            break
        }
    }
    return result
}

private val CHARSET_LABEL_RE = Regex("""charset\s*=\s*"?([A-Za-z0-9_.:-]+)""", RegexOption.IGNORE_CASE)
private val META_CHARSET_RE = Regex(
    """<meta[^>]+charset\s*=\s*"?([A-Za-z0-9_.:-]+)""",
    RegexOption.IGNORE_CASE,
)
