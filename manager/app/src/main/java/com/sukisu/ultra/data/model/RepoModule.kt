package com.sukisu.ultra.data.model

import androidx.compose.runtime.Immutable

@Immutable
data class Author(
    val name: String,
    val link: String,
)

@Immutable
data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val size: Long,
    /**
     * 整包哈希，形如 `sha256:` + 64 位小写十六进制；空表示索引没给。
     *
     * 有它才敢让下载走第三方代理：代理是 TLS 终点，能读也能改，只有哈希能兜底。
     */
    val sha256: String = "",
)

@Immutable
data class MmrlVersion(
    val version: String,
    val versionCode: Long,
    val timestamp: Long,
    /** ISO-8601 UTC rendering of [timestamp], empty when unknown. */
    val time: String,
    val zipUrl: String,
    /** Same path on the repository's own host, for indexes whose asset host has moved. */
    val zipUrlFallback: String?,
    val changelogUrl: String?,
    val size: Long,
    /**
     * 服务端在源码仓库里给这一版找到证据时记下的 Release tag，形如 `v1.2.3`；
     * 从 `checksums.txt` 命中时是 `checksums.txt@<branch>`。空表示这一版没有证据。
     */
    val repoTag: String = "",
    /** 整包哈希，`sha256:` + 64 位小写十六进制；空表示索引没给。 */
    val repoDigest: String = "",
    /**
     * 整包 SHA-256，裸 64 位小写十六进制；空表示索引没给。
     *
     * 与 [repoDigest] 的区别：[repoDigest] 是「仓库证据」形状（带 `sha256:` 前缀），
     * 本字段是手投版本在索引里直接登记的包摘要。下载侧 `ExpectedFile.parse` 两种形状都认。
     */
    val sha256: String = "",
    /** 这一版是机器人从仓库自动发布的。 */
    val auto: Boolean = false,
    /** 自动发布走的通道，`repo` 或 `update-json`；只在 [auto] 为 true 时出现。 */
    val autoVia: String = "",
    /** 这一版来自仓库的 Pre-release（预发布），正式版为 false。 */
    val prerelease: Boolean = false,
)

/** Extra data carried by modules from MMRL-format repositories. */
@Immutable
data class MmrlModuleInfo(
    val readmeUrl: String?,
    val supportUrl: String?,
    val versions: List<MmrlVersion>,
)

/**
 * 自动检查摘要：由官方索引从审核报告算出的能力标签与参考风险等级。
 *
 * 只代表「机器扫出的代码特征」，不代表模块有恶意；第三方源不自报这一块。
 */
@Immutable
data class AutoCheckInfo(
    /** low / medium / high */
    val risk: String,
    /** network / exec / binary / system / delete / privacy / partial */
    val features: List<String> = emptyList(),
    /** 检查时间，epoch 毫秒；0 表示索引没给。 */
    val checkedAt: Long = 0L,
) {
    companion object {
        val RISKS = setOf("low", "medium", "high")
        /** 固定顺序，解析与界面都按它筛/排，避免同一组标签因输入顺序不同而漂。 */
        val FEATURE_KEYS = listOf("network", "exec", "binary", "system", "delete", "privacy", "partial")
    }
}

/**
 * Extra data carried by modules from a KernelSU v1 registry (`modules.kernelsu.org`).
 *
 * Such an index lists only the newest version and no download address at all: the releases live in
 * a document per module, which is read when the module is opened rather than for every module on
 * every refresh.
 */
@Immutable
data class RegistryModuleInfo(
    /** Site root the module's paths are relative to, ending with a slash. */
    val baseUrl: String,
    /** Absolute address of the module's detail document, which carries its releases. */
    val detailUrl: String,
)

@Immutable
data class RepoModule(
    val moduleId: String,
    val moduleName: String,
    val authors: String,
    val authorList: List<Author>,
    val summary: String,
    val metamodule: Boolean,
    val zygisk: Boolean = false,
    val stargazerCount: Int,
    /** 社区热度：索引给的点赞数；0 表示索引没带这个键，或还没人点过。 */
    val likes: Int = 0,
    val updatedAt: String,
    val createdAt: String,
    val latestRelease: String,
    val latestReleaseTime: String,
    val latestVersionCode: Long,
    /** 默认「最新版」取自预发布（仅当模块没有任何正式版时才为 true）。 */
    val latestPrerelease: Boolean = false,
    val latestAsset: ReleaseAsset?,
    val sourceId: String = "",
    val sourceName: String = "",
    /**
     * 酷安社区索引里记的出处：上传者当时贴的帖子地址、昵称、UID 与提交时间。
     *
     * 其它来源的索引没有这四个键，一律留空——详情页据此判断要不要画「出处」那一套。
     */
    val source: String = "",
    val uploader: String = "",
    val coolapkUid: String = "",
    /** 提交时间，epoch 毫秒或秒都由索引给；0 表示索引没带这个字段。 */
    val submittedAt: Long = 0L,
    /**
     * 作者本人主页，由上传者填写、归一化后的地址；空表示没填或填得不合法。
     *
     * 与 [uploader] 是两个人：作者是写在 module.prop 里的那一位，上传者是把包贴到索引里的人。
     * 这两个链接只代表「上传者声称这是作者」，没有做过任何验证，所以界面必须一并标注，
     * 否则读者会把「有人填了」当成「已经核实」。
     */
    val authorCoolapkUrl: String = "",
    val authorGithubUrl: String = "",
    /**
     * 作者公开的源码仓库，归一化后的 `https://github.com/<owner>/<repo>`。
     *
     * 空表示索引里没有这个字段（旧索引、或作者没填）。App 只按「有没有」判断，
     * 不把空串当成「校验失败」——没填和校验不过要分开说。
     */
    val repoUrl: String = "",
    /** 仓库校验是否通过；false 表示没验过或最近一次没验过。 */
    val repoVerified: Boolean = false,
    /** 最近一次校验的时刻，epoch 毫秒；0 表示没校验过。 */
    val repoCheckedAt: Long = 0L,
    /** SPDX 许可证标识；空表示没有 LICENSE 或识别不出（不是「无许可证」的断言）。 */
    val repoLicense: String = "",
    /**
     * 版本号最大的那一版是否已被仓库证据覆盖。
     *
     * 索引显式给了布尔就按它；没给时按「最新版有没有 repoTag」派生——旧索引只有
     * repoUrl 而没有逐版证据时，不该让列表谎称「最新版未覆盖」。
     */
    val repoCoversLatest: Boolean = false,
    /**
     * 投稿者**自报**的布尔，不是复核标记：本站没有「人工复核通过后置 true」这一档。
     *
     * 界面不得把它渲染成「已校验/已认证」类绿标；它只代表投稿人自己勾选了这一项。
     * 空索引缺省 false。
     */
    val verified: Boolean = false,
    /** 官方审核索引给出的自动检查摘要；旧索引 / 第三方源为 null。 */
    val autoCheck: AutoCheckInfo? = null,
    /**
     * Names of the other repositories that publish this same module and lost the merge, so a
     * deduplicated list can still say where else the module is available.
     */
    val alternateSourceNames: List<String> = emptyList(),
    val mmrl: MmrlModuleInfo? = null,
    val registry: RegistryModuleInfo? = null,
    /** 索引里记录的模块更新地址（module.prop 的 `updateJson`）；投稿预填源码仓库时作兜底。 */
    val updateJson: String = "",
    /**
     * 模块图标地址；null 表示索引没给图标，或给的地址没过门禁被丢弃。
     *
     * 解析层（[com.sukisu.ultra.data.repository.RepoIconUrls]）已经把它归一成
     * 通过 `isAllowedIconUrl` 的 https 绝对地址（同源或白名单主机），列表加载前还会再复核一遍。
     */
    val iconUrl: String? = null,
)
