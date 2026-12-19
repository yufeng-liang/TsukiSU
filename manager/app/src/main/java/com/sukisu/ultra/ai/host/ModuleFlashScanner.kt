package com.sukisu.ultra.ai.host

import android.content.Context
import android.net.Uri
import java.io.BufferedInputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

/**
 * 模块包的静态预检。
 *
 * 刷入等于把 root 交给一个 zip 里的脚本，用户误选一张图片、或者装了一个带后门的包，
 * 后果都不是「重来一次」能解决的。这里在弹确认卡之前做两件事：
 *  1) 它到底是不是 zip（误选图片、apk、视频都会在这一步被挡下）；
 *  2) 包里的脚本有没有典型的危险动作（格式化、外联下载执行、改系统分区……）。
 *
 * 只做静态扫描，不执行任何东西，也不承诺能识别所有恶意代码：命中的把证据交给用户判断，
 * 没命中也不代表安全——所以确认卡上仍然保留风险说明，扫描结论只是补充信息。
 */
internal object ModuleFlashScanner {

    /** 单个条目最多读这么多字符：模块脚本正常只有几 KB，超大的多半是二进制伪装。 */
    private const val MAX_ENTRY_CHARS = 256 * 1024

    /** 整个 zip 最多扫这么多字符，防止一堆脚本把内存吃满。 */
    private const val MAX_TOTAL_CHARS = 1024 * 1024

    /** 只扫这些后缀：模块的行为都写在脚本与 prop 里，其余条目当二进制跳过。 */
    private val TEXT_SUFFIXES = listOf(".sh", ".prop", ".rc")

    /** 无后缀可执行文件所在的目录：customize.sh 一行 sh ./bin/daemon 就能把逻辑藏进扫描器看不到的地方，这些目录也一并扫。 */
    private val SCRIPT_DIRS = listOf("bin/", "system/bin/", "scripts/", "service.d/", "post-fs-data.d/")

    /** 一条规则：命中即累加 [weight]，最终置信度取和并截到 100。 */
    private class Rule(val label: String, val weight: Int, val regex: Regex)

    /** 不靠正则、由结构判断补上的告警及其权重。 */
    private val MANUAL_WEIGHTS = mapOf(
        "referenced-script" to 25,
        "unknown-extension-script" to 20,
    )

    /** 扫描预算耗尽时补的告警：结论必须从「干净」变成「可疑」。 */
    private val TRUNCATED_FINDING = Finding("", 0, "scan-truncated", "the rest of the package was not scanned")

    /** 从脚本行里抽相对路径记号：含目录分隔符，或带脚本/内核模块后缀。 */
    private val REFERENCE_TOKEN = Regex("""\.?/?[A-Za-z0-9_-]+(?:/[A-Za-z0-9_.-]+)*\.(?:sh|bash|ash|ko|prop|rc)""")

    private val RULES = listOf(
        Rule("wipe-filesystem", 60, Regex("""rm\s+-[a-zA-Z]*[rf][a-zA-Z]*\s+(/\s|/\*|\s/\s|\s/\*|/data/adb/modules?\s*$)""", RegexOption.MULTILINE)),
        Rule("pipe-download-to-shell", 60, Regex("""(curl|wget)\b[^\n|]*\|\s*(sh|bash|ash)\b""")),
        Rule("decode-then-run", 55, Regex("""(base64\s+(-d|--decode)|xxd\s+-r)\b[^\n]*\|\s*(sh|bash|ash)\b""")),
        Rule("eval-from-variable", 45, Regex("""eval\s+\$\(?""")),
        Rule("write-block-device", 60, Regex("""\bdd\s+[^\n]*of=/dev/block""")),
        Rule("remount-system-rw", 50, Regex("""mount\s+-o\s+[^\n]*rw[^\n]*(/system|/vendor|/product)""")),
        Rule("write-system-partition", 50, Regex(""">>?\s*/(system|vendor|product)/""")),
        Rule("disable-selinux", 45, Regex("""setenforce\s+0""")),
        Rule("chmod-world-writable", 35, Regex("""chmod\s+(-R\s+)?777""")),
        Rule("uninstall-or-disable-packages", 40, Regex("""pm\s+(uninstall|disable-user)\b""")),
        Rule("silent-network-fetch", 25, Regex("""https?://[^\s\"']+""")),
        Rule("kill-superuser", 35, Regex("""(rm|mv)\s+[^\n]*(magisk|ksud|kernelsu)""", RegexOption.IGNORE_CASE)),
        Rule("run-as-root-helper", 20, Regex("""\bsu\s+-c\b""")),
    )

    /** 命中一条规则。行号从 1 开始，方便用户在编辑器里定位。 */
    data class Finding(val file: String, val line: Int, val label: String, val snippet: String)

    /** 扫描结果。[scannedFiles] 是真正读过的文本条目数，0 表示包里没有脚本（纯资源包）。 */
    data class Report(
        val findings: List<Finding> = emptyList(),
        val confidence: Int = 0,
        val scannedFiles: Int = 0,
    ) {
        val suspicious: Boolean get() = findings.isNotEmpty()
    }

    fun scan(context: Context, uri: Uri): Report = runCatching {
        if (uri.scheme == "file") {
            val file = uri.path?.let(::File) ?: return@runCatching Report()
            if (!file.isFile) return@runCatching Report()
            ZipFile(file).use { archive -> scanEntries(archive.entries().asSequence().map { it.name }) { name -> archive.getInputStream(archive.getEntry(name)) } }
        } else {
            context.contentResolver.openInputStream(uri)?.use { input ->
                ZipInputStream(BufferedInputStream(input)).use { zip -> scanStream(zip) }
            } ?: Report()
        }
    }.getOrDefault(Report())

    /** ZipFile 版：条目名已知，按需取流。 */
    private fun scanEntries(names: Sequence<String>, open: (String) -> java.io.InputStream?): Report {
        val findings = mutableListOf<Finding>()
        var scanned = 0
        var budget = MAX_TOTAL_CHARS
        val nameList = names.toList()
        val nameSet = nameList.toHashSet()
        val scriptTexts = mutableMapOf<String, String>()
        for (name in nameList) {
            if (budget <= 0) break
            if (!wanted(name)) continue
            val text = runCatching { open(name)?.use { readCapped(it, budget) } }.getOrNull() ?: continue
            if (text.isEmpty()) continue
            scanned++
            budget -= text.length
            findings += matchIn(name, text)
            if (isScript(name)) scriptTexts[name] = text
        }
        findings += referencedFindings(scriptTexts, nameSet)
        // 超出扫描预算时不能静默：前 1MB 干净、后面塞危险动作是最省事的绕过方式。
        if (budget <= 0) findings += TRUNCATED_FINDING
        return Report(findings, confidenceOf(findings), scanned)
    }

    /** ZipInputStream 版：只能顺序读，读到需要的条目就停下来扫。 */
    private fun scanStream(zip: ZipInputStream): Report {
        val findings = mutableListOf<Finding>()
        var scanned = 0
        var budget = MAX_TOTAL_CHARS
        val nameSet = mutableSetOf<String>()
        val scriptTexts = mutableMapOf<String, String>()
        var entry: ZipEntry? = zip.nextEntry
        while (entry != null && budget > 0) {
            val name = entry.name
            nameSet += name
            if (wanted(name)) {
                val text = readCapped(zip, budget)
                if (text.isNotEmpty()) {
                    scanned++
                    budget -= text.length
                    findings += matchIn(name, text)
                    if (isScript(name)) scriptTexts[name] = text
                }
            }
            entry = zip.nextEntry
        }
        // 与 file:// 路径共用同一套跨文件引用检查：SAF 选择器不能漏掉藏在被引用条目里的行为。
        findings += referencedFindings(scriptTexts, nameSet)
        if (budget <= 0) findings += TRUNCATED_FINDING
        return Report(findings, confidenceOf(findings), scanned)
    }

    private fun wanted(name: String): Boolean {
        if (name.endsWith("/")) return false
        if (name.contains("..")) return false
        if (TEXT_SUFFIXES.any { name.endsWith(it, ignoreCase = true) }) return true
        // 无后缀的可执行文件同样是模块行为的落点：customize.sh 一行 sh ./bin/daemon 就能
        // 把逻辑藏进扫描器看不到的地方，所以常见脚本目录下的无后缀条目也要扫。
        val base = name.substringAfterLast('/')
        return !base.contains('.') && SCRIPT_DIRS.any { name.startsWith(it) }
    }

    /** 条目是否为脚本（带脚本后缀）；shebang 判断在 [matchIn] 里兜底未知后缀。 */
    private fun isScript(name: String): Boolean =
        TEXT_SUFFIXES.any { name.endsWith(it, ignoreCase = true) }

    /**
     * 跨文件引用告警的共用入口：两条扫描路径（file:// 与 content://）都走这里，避免一边
     * 查了被引用脚本、另一边漏掉。[scriptTexts] 是已读出的脚本条目名 → 文本，[names] 是包内全部条目名。
     */
    internal fun referencedFindings(
        scriptTexts: Map<String, String>,
        names: Set<String>,
    ): List<Finding> = scriptTexts.flatMap { (script, text) ->
        referencedEntries(script, text, names)
    }

    /**
     * 解析脚本里引用的相对可执行路径：目标存在于包内、却不在扫描集合里时补告警。
     * 包外调用（依赖系统已装的模块）无法核对，不在这里报错。
     */
    private fun referencedEntries(script: String, text: String, names: Set<String>): List<Finding> {
        val out = mutableListOf<Finding>()
        val seen = mutableSetOf<String>()
        text.lines().forEachIndexed { index, line ->
            REFERENCE_TOKEN.findAll(line).forEach { match ->
                val rel = match.value.removePrefix("./").trim()
                if (rel.isEmpty()) return@forEach
                val target = names.firstOrNull { it == rel || it.endsWith("/" + rel) } ?: return@forEach
                if (target in seen || wanted(target)) return@forEach
                seen += target
                out += Finding(
                    script,
                    index + 1,
                    "referenced-script",
                    "the script invokes ${target}, which is not in the scanned set",
                )
            }
        }
        return out
    }

    private fun readCapped(input: java.io.InputStream, budget: Int): String {
        val limit = minOf(MAX_ENTRY_CHARS, budget)
        val bytes = ByteArray(limit)
        var read = 0
        while (read < limit) {
            val chunk = input.read(bytes, read, limit - read)
            if (chunk <= 0) break
            read += chunk
        }
        // 二进制条目里会有大量 \u0000，直接当文本扫会得到一堆噪声，先剔除。
        return String(bytes, 0, read, Charsets.UTF_8).replace("\u0000", "")
    }

    private fun matchIn(name: String, text: String): List<Finding> {
        val out = mutableListOf<Finding>()
        val base = name.substringAfterLast('/')
        // 未知后缀但带 shebang 的条目仍是脚本：可能把行为藏在 .dat/.bin 之类的名字里，
        // 单独标一条，提示人工看一眼，不当成纯二进制跳过。
        if (!TEXT_SUFFIXES.any { base.endsWith(it, ignoreCase = true) } && text.startsWith("#!")) {
            out += Finding(name, 1, "unknown-extension-script", base)
        }
        val lines = text.lines()
        for (rule in RULES) {
            for ((index, line) in lines.withIndex()) {
                if (line.isBlank()) continue
                if (!rule.regex.containsMatchIn(line)) continue
                out += Finding(name, index + 1, rule.label, line.trim().take(160))
                break
            }
        }
        return out
    }

    private fun confidenceOf(findings: List<Finding>): Int =
        findings.sumOf { finding ->
            RULES.firstOrNull { it.label == finding.label }?.weight
                ?: MANUAL_WEIGHTS[finding.label]
                ?: 0
        }.coerceIn(0, 100)
}
