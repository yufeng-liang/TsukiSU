package com.sukisu.ultra.ui.util.module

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
)
