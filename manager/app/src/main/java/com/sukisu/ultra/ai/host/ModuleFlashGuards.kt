package com.sukisu.ultra.ai.host

import com.sukisu.ultra.data.model.RepoModule
import com.sukisu.ultra.ui.util.module.ReleaseInfo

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

    /**
     * 可以接受的 Content-Type。
     *
     * octet-stream 看着等于「任意二进制」，但类型只是第一道粗筛：真正决定能不能装的是
     * [looksLikeZip] 的魔数校验与落盘后的复检，静态文件服务器（GitHub Release、对象存储）
     * 对 .zip 普遍就返回这个类型，去掉它会把大量正常直链挡掉。
     */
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
        // 必须按 inet_aton 的写法解析，不能只认「点分十进制四段」：2130706433、0x7f000001、
        // 0177.0.0.1 都是 127.0.0.1 的合法写法，只切四段会把它们全放行。
        parseIpv4(value)?.let { return privateIpv4(it) }
        parseIpv6(value)?.let { return privateIpv6(it) }
        // 主机名解析到哪个地址要等 DNS，这里判不了：发请求前还会用 [privateAddress] 再查一次。
        return false
    }

    /** 已经解析出来的地址是不是内网/回环/链路本地——DNS 那一层查完用它复判。 */
    fun privateAddress(address: java.net.InetAddress): Boolean =
        address.isLoopbackAddress ||
            address.isLinkLocalAddress ||
            address.isSiteLocalAddress ||
            address.isAnyLocalAddress ||
            address.isMulticastAddress

    /**
     * 解析 inet_aton 允许的 IPv4 写法：1-4 段，每段可以是十进制、0 开头的八进制或 0x 十六进制。
     * internal 供 Web/酷安 URL 守卫复用同一套多写法解析，避免两处口径不一致。
     */
    internal fun parseIpv4(value: String): Long? {
        val parts = value.split('.')
        if (parts.size !in 1..4) return null
        val numbers = LongArray(parts.size)
        for ((index, part) in parts.withIndex()) {
            numbers[index] = parseIpv4Part(part) ?: return null
        }
        return when (numbers.size) {
            1 -> numbers[0].takeIf { it <= 0xFFFFFFFFL }
            2 -> if (numbers[0] <= 0xFF && numbers[1] <= 0xFFFFFF) {
                (numbers[0] shl 24) or numbers[1]
            } else null
            3 -> if (numbers[0] <= 0xFF && numbers[1] <= 0xFF && numbers[2] <= 0xFFFF) {
                (numbers[0] shl 24) or (numbers[1] shl 16) or numbers[2]
            } else null
            else -> if (numbers.all { it <= 0xFF }) {
                (numbers[0] shl 24) or (numbers[1] shl 16) or (numbers[2] shl 8) or numbers[3]
            } else null
        }
    }

    private fun parseIpv4Part(part: String): Long? {
        if (part.isEmpty()) return null
        return when {
            part.startsWith("0x") -> part.drop(2).ifEmpty { "0" }.toLongOrNull(16)
            part.length > 1 && part.startsWith("0") -> part.drop(1).toLongOrNull(8)
            else -> part.toLongOrNull()
        }
    }

    internal fun privateIpv4(address: Long): Boolean {
        val first = ((address shr 24) and 0xFF).toInt()
        val second = ((address shr 16) and 0xFF).toInt()
        return when {
            first == 0 || first == 10 || first == 127 -> true
            first == 169 && second == 254 -> true
            first == 172 && second in 16..31 -> true
            first == 192 && second == 168 -> true
            first == 100 && second in 64..127 -> true
            // 组播与保留段也不该被助手访问
            first >= 224 -> true
            else -> false
        }
    }

    /** IPv6 解析成 8 组 16 位整数：支持 `::` 展开与末尾内嵌 IPv4。 */
    internal fun parseIpv6(value: String): IntArray? {
        val text = value.substringBefore('%')
        if (!text.contains(':')) return null
        val halves = text.split("::")
        if (halves.size > 2) return null
        val head = if (halves[0].isEmpty()) emptyList() else halves[0].split(':')
        val tail = if (halves.size == 2 && halves[1].isNotEmpty()) halves[1].split(':') else emptyList()
        val groups = ArrayList<Int>(8)
        fun addAll(tokens: List<String>, atEnd: Boolean): Boolean {
            for ((index, token) in tokens.withIndex()) {
                val isLast = atEnd && index == tokens.size - 1
                if (isLast && token.contains('.')) {
                    val v4 = parseIpv4(token) ?: return false
                    groups.add(((v4 shr 16) and 0xFFFF).toInt())
                    groups.add((v4 and 0xFFFF).toInt())
                } else {
                    val group = token.toIntOrNull(16) ?: return false
                    if (group !in 0..0xFFFF) return false
                    groups.add(group)
                }
            }
            return true
        }
        if (!addAll(head, atEnd = halves.size == 1)) return null
        if (halves.size == 2) {
            val fill = 8 - groups.size - tail.size
            if (fill < 0) return null
            repeat(fill) { groups.add(0) }
            if (!addAll(tail, atEnd = true)) return null
        }
        if (groups.size != 8) return null
        return groups.toIntArray()
    }

    internal fun privateIpv6(groups: IntArray): Boolean {
        val loopback = groups.take(7).all { it == 0 } && groups[7] == 1
        if (loopback || groups.all { it == 0 }) return true
        // IPv4-mapped（::ffff:a.b.c.d）要按内嵌的 IPv4 判，否则 ::ffff:127.0.0.1 会漏过。
        if (groups.take(5).all { it == 0 } && groups[5] == 0xFFFF) {
            val mapped = (groups[6].toLong() shl 16) or groups[7].toLong()
            return privateIpv4(mapped)
        }
        if ((groups[0] and 0xFE00) == 0xFC00) return true // fc00::/7 唯一本地
        if ((groups[0] and 0xFFC0) == 0xFE80) return true // fe80::/10 链路本地
        return false
    }

    /** Content-Type 缺失也算不通过：没有类型就没法证明它是 zip。 */
    fun contentTypeAllowed(contentType: String?): Boolean {
        val value = contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return value in ALLOWED_CONTENT_TYPES
    }

    /**
     * 体积是否在可接受区间。
     *
     * 未知体积一律判不通过：以前 null 放行，等于「服务端不报 Content-Length 就绕过体积上限」，
     * 一个无限流就能把手机写满。确实拿不到长度的调用点（HEAD 探测）自己判空跳过这一步。
     */
    fun sizeAllowed(size: Long?): Boolean = size != null && size in 1..MAX_MODULE_BYTES

    /**
     * zip 头：本地文件头 PK\x03\x04，或空归档结束记录 PK\x05\x06。
     *
     * 空包也放行，是为了让「这是个 zip 但没有模块内容」走到后面的结构检查去报
     * 「不是有效模块包」，而不是在这里被误报成「根本不是 zip」。
     */
    fun looksLikeZip(header: ByteArray): Boolean {
        if (header.size < 4) return false
        if (header[0] != 0x50.toByte() || header[1] != 0x4B.toByte()) return false
        val third = header[2].toInt()
        val fourth = header[3].toInt()
        return (third == 0x03 && fourth == 0x04) || (third == 0x05 && fourth == 0x06)
    }

    fun moduleIdSafe(id: String): Boolean = MODULE_ID_PATTERN.matches(id)

    // ------------------------------------------------------------ 模块源匹配

    /** 索引匹配的三种结局：命中、没找到、多个候选。 */
    internal sealed interface RepoMatch {
        /** [loose] 为真表示是靠「名字或 id 包含关键词」撞上的，不是 id 或名字全等。 */
        data class Hit(val module: RepoModule, val loose: Boolean) : RepoMatch
        data object Miss : RepoMatch
        data class Ambiguous(val candidates: List<RepoModule>) : RepoMatch
    }

    /**
     * 三级匹配：id 全等 → 名字全等 → 名字或 id 包含关键词。
     *
     * 抽成纯函数是因为这是「刷错模块」的唯一入口：改一行匹配顺序或 ignoreCase 就会让
     * 用户说「A」却装上含 A 的另一个模块，而这种错在界面上完全看不出来。
     */
    fun matchRepo(modules: List<RepoModule>, query: String): RepoMatch {
        val wanted = query.trim()
        if (wanted.isEmpty()) return RepoMatch.Miss
        modules.firstOrNull { it.moduleId.equals(wanted, ignoreCase = true) }
            ?.let { return RepoMatch.Hit(it, loose = false) }
        modules.firstOrNull { it.moduleName.equals(wanted, ignoreCase = true) }
            ?.let { return RepoMatch.Hit(it, loose = false) }
        val loose = modules.filter {
            it.moduleName.contains(wanted, ignoreCase = true) ||
                it.moduleId.contains(wanted, ignoreCase = true)
        }
        return when {
            loose.isEmpty() -> RepoMatch.Miss
            loose.size == 1 -> RepoMatch.Hit(loose.first(), loose = true)
            else -> RepoMatch.Ambiguous(loose)
        }
    }

    /** 把候选列成「模块名 (id)」，最多 [limit] 条，供模型转述给用户挑。 */
    fun describeCandidates(candidates: List<RepoModule>, limit: Int = 8): String =
        candidates.take(limit).joinToString(", ") { "${it.moduleName} (${it.moduleId})" }

    /**
     * 按用户给的版本挑 release：空表示不筛，取源给的顺序（源自己按新到旧排）。
     *
     * tag 与 name 都认：不同源把版本号放在不同字段里，只认一个会漏掉一半的源。
     */
    fun filterReleases(releases: List<ReleaseInfo>, wanted: String): List<ReleaseInfo> {
        val version = wanted.trim()
        if (version.isEmpty()) return releases
        return releases.filter {
            it.tagName.equals(version, ignoreCase = true) || it.name.equals(version, ignoreCase = true)
        }
    }

    /** 可用版本清单，最多 [limit] 个，用于「源里没有这个版本」的报错。 */
    fun describeVersions(releases: List<ReleaseInfo>, limit: Int = 8): String =
        releases.map { it.tagName.ifBlank { it.name } }
            .filter { it.isNotBlank() }
            .take(limit)
            .joinToString(", ")

    // ------------------------------------------------------------ 失败与重启

    /**
     * 把 ksud 的退出码翻成一句人话。
     *
     * 卡片以前直接把 stderr 原文（英文技术输出）铺给用户看，既看不懂也不知道下一步做什么；
     * 原始输出仍留在日志盒里，这里只补一句「发生了什么」。
     */
    fun describeExit(exitCode: Int): String = when (exitCode) {
        0 -> "The installer finished successfully."
        // ksud 对「包结构不对 / 缺安装脚本」统一用 1，无法再细分，只能给出方向。
        1 -> "The installer rejected the package. It may be corrupt, not a module, or missing its installer script."
        2 -> "The installer could not write to the module directories. Check free space on /data."
        else -> "The installer exited with code $exitCode."
    }

    /**
     * 重启是否让「需要重启」这个结论过期。
     *
     * 开机时刻用 `当前时间 - 开机以来毫秒` 估算；与记录值差超过一分钟就认为是另一次开机。
     * 不这么判，卡片会永远显示「重启后生效」，而用户其实已经重启过了。
     */
    fun bootEpochChanged(recordedBootEpoch: Long, currentBootEpoch: Long, toleranceMs: Long = 60_000L): Boolean {
        if (recordedBootEpoch <= 0L || currentBootEpoch <= 0L) return false
        return kotlin.math.abs(currentBootEpoch - recordedBootEpoch) > toleranceMs
    }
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
        // 截断处补一个省略号：不留痕迹的话，读者会以为那一行本来就这么开头，
        // 而危险信息往往就藏在被切掉的前半段里。
        val trimmed = if (line.length > limit) "…" + line.takeLast(limit - 1) else line
        lines.addLast(trimmed)
        chars += trimmed.length + 1
        while (chars > limit && lines.size > 1) {
            chars -= lines.removeFirst().length + 1
        }
    }

    fun tail(max: Int = limit): String = lines.joinToString("\n").takeLast(max)
}
