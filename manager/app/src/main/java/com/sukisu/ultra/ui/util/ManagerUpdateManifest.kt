package com.sukisu.ultra.ui.util

import com.sukisu.ultra.data.registry.RegistryUrls
import org.json.JSONObject

/** 发布资产里增量更新清单的固定文件名（与 apk_delta.py 的 MANIFEST_NAME 一致）。 */
const val MANAGER_UPDATE_MANIFEST_ASSET = "manager-update-manifest.json"

/**
 * 清单里的一条增量补丁：旧版 APK 的 sha256 -> 目标 APK 的补丁。
 *
 * 补丁本身不携带目标 APK 的哈希；目标哈希始终来自 GitHub Release 的 APK 资产 digest
 * （[com.sukisu.ultra.ui.util.module.LatestVersionInfo.sha256]），打补丁后必须核对，
 * 所以清单被篡改最多让更新退回完整下载，不能借补丁安装任意内容。
 */
data class ManagerUpdatePatch(
    val baseSha256: String,
    val baseVersionCode: Long,
    val patchAsset: String,
    val patchSha256: String,
    val patchSize: Long,
)

/** `manager-update-manifest.json` 的解析结果。 */
data class ManagerUpdateManifest(
    val targetVersionCode: Long,
    val targetApkSha256: String,
    val patches: List<ManagerUpdatePatch>,
)

internal fun isSha256Hex(value: String): Boolean =
    value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' }

/** 补丁资产名只允许单层相对文件名；防止清单/URL 拼出路径跳转。 */
internal fun isSafePatchAssetName(name: String): Boolean {
    if (name.isEmpty() || !name.endsWith(".apkpatch")) return false
    if (name == "." || name == ".." || name.contains('/') || name.contains('\\')) return false
    return name.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '_' || it == '-' }
}

/** 解析更新清单；格式不合法或字段不完整时返回 null（调用方按没有增量包回退完整下载）。 */
internal fun parseManagerUpdateManifest(body: String): ManagerUpdateManifest? = runCatching<ManagerUpdateManifest?> {
    val json = JSONObject(body)
    if (json.optInt("schema", 0) != 1) return@runCatching null
    val targetSha = json.optString("targetApkSha256").trim().lowercase()
    if (!isSha256Hex(targetSha)) return@runCatching null
    val patchesArray = json.optJSONArray("patches") ?: return@runCatching null
    val patches = buildList {
        for (i in 0 until patchesArray.length()) {
            val obj = patchesArray.optJSONObject(i) ?: continue
            val baseSha = obj.optString("baseSha256").trim().lowercase()
            val patchSha = obj.optString("patchSha256").trim().lowercase()
            val asset = obj.optString("patchAsset").trim()
            val size = obj.optLong("patchSize", 0L)
            if (!isSha256Hex(baseSha) || !isSha256Hex(patchSha)) continue
            if (!isSafePatchAssetName(asset) || size <= 0L) continue
            add(
                ManagerUpdatePatch(
                    baseSha256 = baseSha,
                    baseVersionCode = obj.optLong("baseVersionCode", 0L),
                    patchAsset = asset,
                    patchSha256 = patchSha,
                    patchSize = size,
                )
            )
        }
    }
    ManagerUpdateManifest(
        targetVersionCode = json.optLong("targetVersionCode", 0L),
        targetApkSha256 = targetSha,
        patches = patches,
    )
}.getOrNull()

/**
 * 找出与本机已安装 APK 匹配的补丁。
 *
 * 清单声明的目标哈希必须和本次更新 APK 资产哈希一致，否则整份清单作废；
 * 基线哈希必须等于已安装 APK 的 sha256，跨版本/被改过的安装包都不会命中。
 */
internal fun matchPatchForBase(
    manifest: ManagerUpdateManifest,
    targetApkSha256: String,
    baseSha256: String,
): ManagerUpdatePatch? {
    val target = targetApkSha256.trim().lowercase()
    val base = baseSha256.trim().lowercase()
    if (!isSha256Hex(target) || !isSha256Hex(base)) return null
    if (manifest.targetApkSha256 != target) return null
    return manifest.patches.firstOrNull { it.baseSha256 == base }
}

/** 清单和补丁是同一个 Release 的资产：补丁地址 = 清单地址同目录 + 补丁文件名。 */
internal fun resolvePatchDownloadUrl(manifestUrl: String, patchAsset: String): String? {
    if (!isSafePatchAssetName(patchAsset)) return null
    val slash = manifestUrl.lastIndexOf('/')
    if (slash <= 0) return null
    val url = manifestUrl.substring(0, slash + 1) + patchAsset
    return url.takeIf { RegistryUrls.isAllowedReleaseDownloadUrl(it) }
}
