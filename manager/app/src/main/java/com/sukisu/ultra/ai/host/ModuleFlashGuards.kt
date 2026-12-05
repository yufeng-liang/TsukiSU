package com.sukisu.ultra.ai.host

/**
 * 刷入链路上所有「不依赖 Android 环境就能判断」的纯逻辑。
 *
 * 单独抽出来是为了可测：ModuleFlashManager 依赖 ksuApp、root shell 与 ksud，单测里起不来；
 * 而「这个链接能不能下」「这个文件是不是 zip」恰恰是最该被测试盯住的判定。
 */
internal object ModuleFlashGuards {

    /** 直链下载体积上限，与模块仓库安装保持一致。 */
    const val MAX_MODULE_BYTES = 256L * 1024 * 1024

    /** 模块 id 只允许安全字符，防止把 ../ 之类拼进 rm -rf。 */
    private val MODULE_ID_PATTERN = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$")

    private val ALLOWED_CONTENT_TYPES = setOf(
        "application/zip",
        "application/octet-stream",
        "application/x-zip-compressed",
        "application/zip-compressed",
    )

    /** 只允许 http/https：file://、content://、ftp:// 之类的地址助手不去碰。 */
    fun schemeAllowed(scheme: String?): Boolean {
        val value = scheme?.lowercase().orEmpty()
        return value == "http" || value == "https"
    }

    /**
     * 回环、私网、链路本地地址一律拒绝。
     *
     * 直链地址来自模型（可能被帖子内容诱导），放行就等于给助手一个打内网的探测口：
     * 127.0.0.1、10.x、192.168.x、169.254.169.254（云元数据）都必须挡在门外。
     * 主机名解析到私网 IP 的情况这一层看不到，所以下载落盘后还有一次大小与魔数校验兜底。
     */
    fun privateHost(host: String?): Boolean {
        val value = host?.trim()?.lowercase()?.trim('[', ']').orEmpty()
        if (value.isEmpty()) return true
        if (value == "localhost" || value.endsWith(".localhost") || value.endsWith(".local")) return true
        if (value.contains(':')) {
            // IPv6：::1 回环、fc00::/7 唯一本地、fe80::/10 链路本地
            if (value == "::1" || value == "::") return true
            return value.startsWith("fc") || value.startsWith("fd") || value.startsWith("fe8") ||
                value.startsWith("fe9") || value.startsWith("fea") || value.startsWith("feb")
        }
        val parts = value.split('.')
        if (parts.size != 4) return false
        val octets = IntArray(4)
        for (index in 0 until 4) {
            val octet = parts[index].toIntOrNull() ?: return false
            if (octet !in 0..255) return false
            octets[index] = octet
        }
        val first = octets[0]
        val second = octets[1]
        return when {
            first == 0 || first == 10 || first == 127 -> true
            first == 169 && second == 254 -> true
            first == 172 && second in 16..31 -> true
            first == 192 && second == 168 -> true
            first == 100 && second in 64..127 -> true
            else -> false
        }
    }

    /** Content-Type 缺失也算不通过：没有类型就没法证明它是 zip。 */
    fun contentTypeAllowed(contentType: String?): Boolean {
        val value = contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return value in ALLOWED_CONTENT_TYPES
    }

    /** 体积未知时先放行：真正的上限靠下载落盘后的复查兜住。 */
    fun sizeAllowed(size: Long?): Boolean = size == null || size in 1..MAX_MODULE_BYTES

    /** zip 头：PK\x03\x04。空包（PK\x05\x06）不是模块，同样判否。 */
    fun looksLikeZip(header: ByteArray): Boolean =
        header.size >= 4 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
            header[2] == 0x03.toByte() && header[3] == 0x04.toByte()

    fun moduleIdSafe(id: String): Boolean = MODULE_ID_PATTERN.matches(id)
}

/**
 * 有上限的日志尾巴。
 *
 * 旧实现触顶后丢弃后续所有行，用户看到的永远是第 8000-12000 个字符，最新进度反而看不到。
 * 这里按行丢最旧的，保证 [tail] 永远是最后一段输出。
 */
internal class CappedLog(private val limit: Int) {

    private val lines = ArrayDeque<String>()
    private var chars = 0

    fun append(line: String) {
        // 单行就超长时只留它的尾部，否则一条巨型行会把整个窗口占满。
        val trimmed = if (line.length > limit) line.takeLast(limit) else line
        lines.addLast(trimmed)
        chars += trimmed.length + 1
        while (chars > limit && lines.size > 1) {
            chars -= lines.removeFirst().length + 1
        }
    }

    fun tail(max: Int = limit): String = lines.joinToString("\n").takeLast(max)
}
