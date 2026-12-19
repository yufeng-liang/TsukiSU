package com.sukisu.ultra.ai

import com.sukisu.ultra.R
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.security.MessageDigest

/**
 * 「添加服务器」向导的三个界面：先选入口，再进粘贴导入或手动表单。
 */
internal enum class McpAddServerMode { Choose, Import, Form }

/**
 * 一次 JSON 导入的结果。
 *
 * [servers] 是能直接落库的服务器；[skipped] 是没导入的条目，每条都是「名字：原因」——
 * 可能是命令行（stdio）传输暂不支持、地址校验不通过、请求头非法，或同一地址重复出现。
 * 给用户一句提示，而不是悄悄丢掉。
 */
internal data class McpImportResult(
    val servers: List<AiMcpServer>,
    val skipped: List<String>,
)

/**
 * 解析粘贴进来的 MCP 配置 JSON。兼容三种常见写法：
 *
 * 1. Claude Desktop / Cursor 的包裹格式：`{"mcpServers": {"名字": {...}}}`；
 * 2. 单个服务器对象：顶层直接带 `url`（或 `serverUrl` / `endpoint`）；
 * 3. 裸映射：`{"名字": {...}, "另一个": {...}}`。
 *
 * 只收 HTTP 传输：带 url 的条目才建服务器，command 型（stdio）记进 skipped 并带原因。
 * 地址还要过一遍 AiMcpClient.validUrl（https / 本机回环 http），同一地址只收一次；
 * 请求头在导入前先校验名 / 值合法性，非法头拒绝整条条目。
 * JSON 解析失败、或一个可用条目都没有时返回 null，让界面提示「没认出可用的服务器」。
 */
internal fun importMcpServers(raw: String, idPrefix: String = "mcp_import_"): McpImportResult? {
    if (raw.isBlank()) return null
    val root = runCatching { Json.parseToJsonElement(raw.trim()) }.getOrNull() as? JsonObject ?: return null
    val candidates = linkedMapOf<String, JsonObject>()
    val wrapped = root["mcpServers"] ?: root["servers"]
    when {
        wrapped is JsonObject -> wrapped.forEach { (name, value) ->
            (value as? JsonObject)?.let { candidates[name] = it }
        }
        root.httpUrl() != null -> {
            candidates[root.stringOrNull("name").orEmpty().ifBlank { "MCP" }] = root
        }
        else -> root.forEach { (name, value) ->
            (value as? JsonObject)?.let { candidates[name] = it }
        }
    }

    val servers = mutableListOf<AiMcpServer>()
    val skipped = mutableListOf<String>()
    // 同一次导入里重复出现的地址只收一次：规范化后的 URL 就是去重键。
    val seen = HashSet<String>()
    candidates.forEach { (name, obj) ->
        val rawUrl = obj.httpUrl()
        if (rawUrl == null) {
            // 没有 url：带 command / args 的是 stdio 命令行传输，明确告知暂不支持；
            // 其余缺地址的条目按地址非法处理。
            val reason = if (obj["command"] != null || obj["args"] != null) {
                reasonStdio()
            } else {
                reasonInvalidUrl()
            }
            skipped += skipEntry(name, reason)
            return@forEach
        }
        // 复用客户端的地址校验：导入时就拦住，总比用户加完服务器、点调用才报错好。
        // 校验不过的条目进 skipped，和 stdio 条目一样给一句提示。
        val normalized = runCatching { AiMcpClient.validUrl(rawUrl).toString() }.getOrNull()
        if (normalized == null) {
            skipped += skipEntry(name, reasonInvalidUrl())
            return@forEach
        }
        val headers = obj.headers()
        val badHeader = headers.entries.firstOrNull { (key, value) ->
            !isValidHeaderName(key) || !isValidHeaderValue(value)
        }
        if (badHeader != null) {
            skipped += skipEntry(name, reasonInvalidHeader(badHeader.key))
            return@forEach
        }
        if (!seen.add(normalized)) {
            // 同一地址在配置里出现两次（合并粘贴两份配置时很常见）直接跳过。
            skipped += skipEntry(name, reasonDuplicate())
            return@forEach
        }
        val label = name.trim().ifBlank { "MCP " + (servers.size + 1) }
        servers += AiMcpServer(
            // id 用规范化 URL 的 SHA-256 前 16 位十六进制：同一地址永远得到同一个 id，
            // 重复导入可以直接覆盖，而不是堆出时间戳不同的一串副本。
            // 注意这是新导入条目的生成口径；已落库的旧 id 保持不变，不去改写。
            id = idPrefix + stableId(normalized),
            name = label,
            url = normalized,
            headers = headers,
        )
    }
    if (servers.isEmpty()) return null
    return McpImportResult(servers = servers, skipped = skipped)
}

/** 取服务器地址：三种键名都见过，取到第一个非空的。 */
private fun JsonObject.httpUrl(): String? {
    val raw = stringOrNull("url") ?: stringOrNull("serverUrl") ?: stringOrNull("endpoint") ?: return null
    return raw.trim().ifBlank { null }
}

private fun JsonObject.stringOrNull(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull

/** headers 里只收字符串值，数字/布尔值当字符串用。 */
private fun JsonObject.headers(): Map<String, String> {
    val obj = this["headers"] as? JsonObject ?: return emptyMap()
    val result = LinkedHashMap<String, String>()
    obj.forEach { (key, value) ->
        val text = (value as? JsonPrimitive)?.content?.trim().orEmpty()
        if (key.isNotBlank() && text.isNotEmpty()) result[key.trim()] = text
    }
    return result
}

/**
 * 校验请求头名：RFC 7230 token 字符集（字母数字与少数允许符号），长度上限 64。
 * 口径与 AiAdvancedOptions.isValidHeader 对齐；internal 供表单路径的 parseHeaders 复用。
 */
internal fun isValidHeaderName(name: String): Boolean {
    if (name.isEmpty() || name.length > 64) return false
    return name.all { char ->
        char.isLetterOrDigit() || char in "!#$%&'*+-.^_`|~"
    }
}

/** 校验请求头值：禁止 CR / LF（防头注入），长度上限 4096。internal 供 parseHeaders 复用。 */
internal fun isValidHeaderValue(value: String): Boolean {
    if (value.length > 4_096) return false
    return '\r' !in value && '\n' !in value
}

/** 导入持久化 id：规范化 URL 的 SHA-256 摘要前 8 字节（16 位十六进制），与会话键同口径。 */
private fun stableId(canonical: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
    return digest.take(8).joinToString("") { "%02x".format(it.toInt() and 0xff) }
}

private fun skipEntry(name: String, reason: String): String {
    val label = name.trim().ifBlank { "MCP" }
    return "$label：$reason"
}

private fun localizedReason(resId: Int, fallback: String, vararg args: Any): String =
    runCatching { aiContext.getString(resId, *args) }.getOrElse {
        if (args.isEmpty()) fallback else runCatching { String.format(fallback, *args) }.getOrDefault(fallback)
    }

private fun reasonStdio(): String =
    localizedReason(
        R.string.ai_fix_mcp_import_stdio,
        "Command-line (stdio) transport is not supported yet.",
    )

private fun reasonInvalidUrl(): String =
    localizedReason(
        R.string.ai_fix_mcp_import_bad_url,
        "The server address is missing, invalid, or not allowed.",
    )

private fun reasonInvalidHeader(name: String): String =
    localizedReason(
        R.string.ai_fix_mcp_import_bad_header,
        "Header \"%s\" is invalid.",
        name,
    )

private fun reasonDuplicate(): String =
    localizedReason(
        R.string.ai_fix_mcp_import_duplicate,
        "A server with the same address has already been imported.",
    )
