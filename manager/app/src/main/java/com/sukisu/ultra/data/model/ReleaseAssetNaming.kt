package com.sukisu.ultra.data.model

import java.util.Locale

/**
 * 索引镜像会把上传包按内容寻址命名成 `<64 位 sha256>.zip`，展示前要用可读名称替换。
 * 同时兼容附带查询串、双后缀（`.tar.gz`）和裸哈希文件名。
 */
private val CONTENT_ADDRESSED_ASSET_NAME = Regex("""^([0-9a-fA-F]{64})((?:\.[A-Za-z0-9]+)*)$""")

/** 64 位十六进制摘要，可以带 `sha256:` 前缀；用于把索引资产与 GitHub Release 资产对上号。 */
private val SHA256_DIGEST = Regex("""^(?:sha256:)?([0-9a-fA-F]{64})$""", RegexOption.IGNORE_CASE)

private fun stripQueryAndFragment(name: String): String =
    name.trim().substringBefore('?').substringBefore('#')

internal fun isContentAddressedAssetName(name: String): Boolean =
    CONTENT_ADDRESSED_ASSET_NAME.matches(stripQueryAndFragment(name))

/** 归一化成小写 64 位摘要；不是合法 sha256 就返回空串，避免拿空值误匹配。 */
internal fun normalizeSha256Digest(raw: String): String =
    SHA256_DIGEST.matchEntire(raw.trim())?.groupValues?.get(1)?.lowercase(Locale.ROOT).orEmpty()

/**
 * 内容寻址文件名兜底：没有可对齐的 GitHub 原始资产名时，用模块名 + 版本号拼一个可读名称。
 * 只处理纯哈希文件名，正常文件名原样保留，不改变下载地址与校验信息。
 */
internal fun readableReleaseAssetName(assetName: String, moduleName: String, version: String): String {
    val baseName = stripQueryAndFragment(assetName)
    val match = CONTENT_ADDRESSED_ASSET_NAME.matchEntire(baseName) ?: return assetName
    val extension = match.groupValues[2]
    val readableBase = listOf(moduleName.trim(), version.trim())
        .filter { it.isNotEmpty() }
        .joinToString("-")
        .replace(Regex("""[\s/\\:]+"""), "-")
        .trim('-')
    if (readableBase.isEmpty()) return assetName
    return readableBase + extension
}