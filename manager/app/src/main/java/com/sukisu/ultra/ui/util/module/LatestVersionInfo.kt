package com.sukisu.ultra.ui.util.module

/**
 * 在更新检查阶段已经核对命中、可供“发现新版”卡片展示的增量补丁信息。
 *
 * [baseApkPath] 记录解析时命中的已安装 APK 路径；真正下载前会再次核对它仍是当前安装包，
 * 防止应用覆盖安装后拿旧基线补丁继续下载。
 */
data class IncrementalPatchInfo(
    val baseApkPath: String,
    val baseVersionCode: Long,
    val patchUrl: String,
    val patchSha256: String,
    val patchSizeBytes: Long,
)

data class LatestVersionInfo(
    val versionCode: Long = 0L,
    val downloadUrl: String = "",
    val changelog: String = "",
    /**
     * 资产内容的 sha256，裸 64 位小写十六进制（不带 `sha256:` 前缀）。
     *
     * 来源于 GitHub API release asset 的 `digest` 字段；老 release 上该字段可能缺失，此时留空。
     * 空值在下载侧是一条安全边界（见 `CiManagerUpdater.download`）：没有校验值就不允许走代理，
     * 因为代理是 TLS 终点，改包没人看得出来。
     */
    val sha256: String = "",
    /** 发布资产大小（字节）；GitHub release API 的 asset.size，缺失时为 0。 */
    val assetSizeBytes: Long = 0L,
    /** 发布资产的发布时间，GitHub release API 的 published_at（ISO 8601 字符串）。 */
    val publishedAt: String = "",
    /** 是否来自 manager-ci 滚动预发布；首页更新卡据此显示「预发布」标记。 */
    val isPrerelease: Boolean = false,
    /**
     * 同一 Release 里增量更新清单（`manager-update-manifest.json`）的下载地址；老 Release 没有该资产时留空。
     *
     * 发现新版且带清单时，检查阶段会顺便解析清单并核对已安装 APK 哈希，命中后写入
     * [incrementalPatch] 供卡片展示增量包大小；真正下载时优先复用该结果，失效才重新拉清单。
     */
    val patchManifestUrl: String = "",
    /** 当前安装包可用的增量补丁；没有清单、清单未命中或清单暂不可用时为 null（回退完整包）。 */
    val incrementalPatch: IncrementalPatchInfo? = null,
)
