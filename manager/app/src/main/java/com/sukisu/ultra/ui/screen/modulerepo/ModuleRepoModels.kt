package com.sukisu.ultra.ui.screen.modulerepo

import android.os.Parcelable
import com.sukisu.ultra.data.model.RepoModule
import com.sukisu.ultra.data.model.readableReleaseAssetName
import com.sukisu.ultra.R
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.sukisu.ultra.data.repository.COOLAPK_COMMUNITY_SOURCE_ID
import kotlinx.parcelize.Parcelize

@Parcelize
data class ReleaseAssetArg(
    val name: String,
    val downloadUrl: String,
    val size: Long,
    val downloadCount: Int,
    /** Retried when [downloadUrl] fails; see sameOriginAssetFallback. */
    val downloadUrlFallback: String? = null,
    /**
     * 整包哈希，形如 `sha256:<64 hex>`；空表示索引没给。
     *
     * 不是装饰：下载器只在有哈希时才允许把请求交给第三方代理，没有就只走直连。
     */
    val sha256: String = "",
) : Parcelable

@Parcelize
data class ReleaseArg(
    val tagName: String,
    val name: String,
    val publishedAt: String,
    val assets: List<ReleaseAssetArg>,
    val descriptionHTML: String = "",
    val changelogUrl: String? = null,
    /** 索引登记的 versionCode；0 表示来源没给（例如只有 GitHub Release 元数据）。 */
    val versionCode: Long = 0L,
    /** 索引里与这一版对应的 Release tag，用来匹配仓库的 GitHub Release。 */
    val repoTag: String = "",
    /** 这一版来自仓库的 Pre-release（预发布），界面据此标注「预发布」。 */
    val prerelease: Boolean = false,
) : Parcelable

@Parcelize
data class AuthorArg(
    val name: String,
    val link: String,
) : Parcelable

@Parcelize
data class RepoEvidenceArg(
    val repoUrl: String = "",
    /** 来源 id；证据块据此判断是不是受信源，第三方源不自报「校验通过」绿标。 */
    val sourceId: String = "",
    val repoVerified: Boolean = false,
    val repoCheckedAt: Long = 0L,
    val repoLicense: String = "",
    val repoCoversLatest: Boolean = false,
    /** 索引认定为「就是这个 APK」的 Release tag，或 checksums.txt@分支。 */
    val matchedTag: String = "",
    /** 服务端算出的 sha256 摘要，形如 sha256:<64 hex>。 */
    val digest: String = "",
) : Parcelable

@Parcelize
data class RepoModuleArg(
    val moduleId: String,
    val moduleName: String,
    val authors: String,
    val authorsList: List<AuthorArg>,
    val latestRelease: String,
    val latestReleaseTime: String,
    /** 索引最新版 versionCode；与本机已装版本号比较，判可更新/已安装。 */
    val latestVersionCode: Long = 0L,
    /** 默认最新版是预发布（模块没有正式版时才为 true），界面据此标注。 */
    val latestPrerelease: Boolean = false,
    val releases: List<ReleaseArg>,
    val sourceId: String = "",
    val sourceName: String = "",
    /** 酷安社区索引记的出处：帖子地址、上传者昵称、UID、提交时间（0 = 索引没给）。 */
    val source: String = "",
    val uploader: String = "",
    val coolapkUid: String = "",
    /** 社区热度：索引给的点赞数；0 表示索引没带这个键，或还没人点过。 */
    val likes: Int = 0,
    val submittedAt: Long = 0L,
    /**
     * 作者本人主页（由上传者填写，未验证）；空表示没填或填得不合法。
     *
     * 与 [uploader] 分开：上传者是贴包的人，作者是写包的人，详情页要把这两者说清楚。
     */
    val authorCoolapkUrl: String = "",
    val authorGithubUrl: String = "",
    /** 源码仓库校验证据。只带页面用得到的几项，不把整个 versions 塞进导航参数。 */
    val repoEvidence: RepoEvidenceArg = RepoEvidenceArg(),
    /** 官方索引的自动检查摘要；null 表示没有或不是受信源。 */
    val autoCheck: AutoCheckArg? = null,
    /** Other repositories publishing the same module, merged away by deduplication. */
    val alternateSourceNames: List<String> = emptyList(),
    val readmeUrl: String? = null,
    val webUrl: String? = null,
    /** Site root of a KernelSU v1 registry, when the module came from one. */
    val registryBaseUrl: String? = null,
    /** That registry's document for this module, which carries its releases. */
    val registryDetailUrl: String? = null,
    /** 索引里的模块简介；空表示索引没给。README 不可用时，信息页用它兜底。 */
    val summary: String = "",
    /** 索引里公开的星标数；0 表示索引没带这个键，详情页据此决定显不显示。 */
    val stargazerCount: Int = 0,
    /** 索引认定这是一个元模块。旧索引没给这个键时默认 false。 */
    val metamodule: Boolean = false,
    /** 索引认定模块带 Zygisk 注入。旧索引没给这个键时默认 false。 */
    val zygisk: Boolean = false,
    /**
     * 本条目来自磁盘索引快照（旧缓存、未复核）：进详情安装前需要明示这一点，
     * 不能把快照条目静默当成在线已复核条目安装。
     */
    val cachedSnapshot: Boolean = false,
    /** 本机已装版本号；-1 表示本机未装。详情页据此回显已安装/可更新。 */
    val installedVersionCode: Long = -1L,
    /** 本机已装版本名（module.prop 的 version）；版本页用来标注对应的版本。 */
    val installedVersion: String = "",
) : Parcelable {
    /**
     * The index listed this module's releases itself, so its readme is markdown that still has to
     * be rendered. A registry module is not one of those: its index has no releases, and the page
     * it serves is already HTML.
     */
    val isMmrl: Boolean get() = sourceId.isNotEmpty() && registryDetailUrl == null

    val isRegistry: Boolean get() = registryDetailUrl != null
}

/**
 * 只有 `.zip` 包才是可安装资产：源码包、文档、图标、checksums 等只作为文件行展示，
 * 不挂下载/安装入口。后缀按文件名末尾判，大小写不敏感。
 */
internal val ReleaseAssetArg.isInstallableZip: Boolean
    get() = name.trim().lowercase().endsWith(".zip")

/**
 * The releases the detail page shows for [module].
 *
 * An MMRL index lists every published version, so all of them become releases. A KernelSU-array
 * index carries only the newest one, and it has to be turned into a single release: without it
 * such a module reaches its detail page with no assets at all, and so with no way to install it.
 * A registry index carries none of either — its releases are read from the module's own document
 * when the page opens — so it legitimately yields nothing here.
 */
internal fun repoModuleReleases(module: RepoModule): List<ReleaseArg> {
    module.mmrl?.let { mmrl ->
        return mmrl.versions.map { version ->
            ReleaseArg(
                tagName = version.version,
                name = version.version,
                publishedAt = version.time,
                assets = listOf(
                    ReleaseAssetArg(
                        name = readableReleaseAssetName(
                            version.zipUrl.substringAfterLast('/'),
                            module.moduleName,
                            version.version,
                        ),
                        downloadUrl = version.zipUrl,
                        size = version.size,
                        downloadCount = 0,
                        downloadUrlFallback = version.zipUrlFallback,
                        sha256 = version.sha256.ifBlank { version.repoDigest },
                    )
                ),
                changelogUrl = version.changelogUrl,
                versionCode = version.versionCode,
                repoTag = version.repoTag,
                prerelease = version.prerelease,
            )
        }
    }

    val asset = module.latestAsset ?: return emptyList()
    return listOf(
        ReleaseArg(
            tagName = module.latestRelease,
            name = module.latestRelease,
            publishedAt = module.latestReleaseTime,
            assets = listOf(
                ReleaseAssetArg(
                    name = asset.name,
                    downloadUrl = asset.downloadUrl,
                    size = asset.size,
                    downloadCount = 0,
                    sha256 = asset.sha256,
                )
            ),
            prerelease = module.latestPrerelease,
        )
    )
}

/**
 * 源名徽标的显示名：酷安社区的落盘名写死了中文（「酷安社区模块」，[COOLAPK_COMMUNITY_SOURCE_ID]），
 * 这是历史约定，落盘值改了会破坏已有 prefs；显示层对这一个源特判成本地化名，其他源原样透出。
 */
@Composable
internal fun sourceDisplayName(sourceId: String, sourceName: String): String =
    if (sourceId == COOLAPK_COMMUNITY_SOURCE_ID) {
        stringResource(R.string.module_repo_coolapk_source_name)
    } else {
        sourceName
    }

/** 商店卡片上本机模块的安装/更新状态。 */
internal enum class RepoInstallState {
    /** 本机没装。 */
    NotInstalled,
    /** 本机已装，索引版本不更新。 */
    Installed,
    /** 本机已装，索引版本号更高，可更新。 */
    UpdateAvailable,
}

/**
 * 判断版本条目是否对应本机已装版本。
 *
 * 优先用 versionCode 精确匹配；GitHub Releases 补出来的额外版本通常没有 versionCode，
 * 退回用标签/版本名与 module.prop 的 version 比较（去掉前导 v，并忽略 `(7982)` 这类括号后缀）。
 */
internal fun ReleaseArg.matchesInstalledVersion(
    installedVersionCode: Long,
    installedVersion: String,
): Boolean {
    if (versionCode > 0L && installedVersionCode > 0L && versionCode == installedVersionCode) return true
    if (installedVersion.isBlank()) return false
    val installedKeys = versionKeys(installedVersion)
    if (installedKeys.isEmpty()) return false
    val releaseKeys = (versionKeys(tagName) + versionKeys(name)).toSet()
    return installedKeys.any { it in releaseKeys }
}

private fun versionKeys(raw: String): List<String> =
    listOf(raw, raw.substringBefore('('))
        .map { it.trim().trimStart('v', 'V').lowercase() }
        .filter { it.isNotEmpty() }
        .distinct()

/**
 * 按本机已装集合（id → versionCode）判定商店条目的安装状态。
 *
 * 本地版本号缺省回落（缺省时记 0 还是按名字匹配）由本地模块列表那一侧负责；这里只做
 * 数值比较：索引 versionCode 大于本地即判可更新，相等或更小视为已装。
 */
internal fun repoInstallState(module: RepoModule, installed: Map<String, Long>): RepoInstallState {
    val local = installed[module.moduleId] ?: return RepoInstallState.NotInstalled
    return if (module.latestVersionCode > local) RepoInstallState.UpdateAvailable else RepoInstallState.Installed
}
