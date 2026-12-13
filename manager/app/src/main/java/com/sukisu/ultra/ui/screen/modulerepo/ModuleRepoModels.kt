package com.sukisu.ultra.ui.screen.modulerepo

import android.os.Parcelable
import com.sukisu.ultra.data.model.RepoModule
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
    val changelogUrl: String? = null
) : Parcelable

@Parcelize
data class AuthorArg(
    val name: String,
    val link: String,
) : Parcelable

@Parcelize
data class RepoEvidenceArg(
    val repoUrl: String = "",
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
                        name = version.zipUrl.substringAfterLast('/'),
                        downloadUrl = version.zipUrl,
                        size = version.size,
                        downloadCount = 0,
                        downloadUrlFallback = version.zipUrlFallback,
                        sha256 = version.repoDigest,
                    )
                ),
                changelogUrl = version.changelogUrl,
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
