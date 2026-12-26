package com.sukisu.ultra.ui.screen.upload

import androidx.compose.runtime.Immutable
import com.sukisu.ultra.ui.component.CoolapkUidState
import com.sukisu.ultra.ui.component.SearchStatus
import com.sukisu.ultra.ui.util.BatchItemResult
import com.sukisu.ultra.ui.util.BatchLimits
import com.sukisu.ultra.ui.util.ModuleContribution
import com.sukisu.ultra.ui.util.CheckStatus
import com.sukisu.ultra.ui.util.ContributionText
import com.sukisu.ultra.ui.util.ProgressItem
import com.sukisu.ultra.ui.util.UpdateEligibility
import com.sukisu.ultra.ui.util.UploadSession
import com.sukisu.ultra.ui.util.makeNonce

/**
 * 一个已经落进 staging 的待上传 zip。
 *
 * 只存路径不存 [java.io.File]：状态要能被 Compose 当作不可变值比较，也方便在
 * 进程重建后按路径重新打开。sha256 在 staging 时就算好（表单上的口令绑它），
 * 空串只可能出现在「还没算完」的中间态，此时口令行不显示。
 */
@Immutable
data class UploadZip(
    val path: String,
    val fileName: String,
    val id: String,
    val name: String,
    val version: String,
    val versionCode: Long,
    val author: String,
    val description: String,
    val sha256: String,
    val sizeBytes: Long,
    val source: String = "",
    /**
     * 作者本人主页（由上传者填写），可留空。
     *
     * 存原始输入，理由同 [repoUrl]：输入过程中归一化会把半截地址改坏。作者与上传者是
     * 两个人，这两个字段只描述作者，上传者链接由 UID 派生，不在这里。
     */
    val authorCoolapkUrl: String = "",
    val authorGithubUrl: String = "",
    /**
     * 作者公开的源码仓库（GitHub），可留空。
     *
     * 存的是用户原始输入，归一化只在判据与提交时做——输入过程中就改写会把用户
     * 正在敲的半截地址改坏（比如把 `https://github.com/o` 直接变成空）。
     */
    val repoUrl: String = "",
    /**
     * 索引里这个模块已经绑定的仓库地址；空表示索引没记录。
     *
     * 与 [repoUrl] 分开存，是为了回答两个不同的问题：用户留空时服务端会不会沿用
     * （看这里非空），以及「留空将沿用」这句提示要不要显示。索引里没有绑定关系时
     * 留空就必须拦下——否则提交上去只会换一个 400。
     */
    val indexRepoUrl: String = "",
    /**
     * 索引里这个模块已有的作者主页；非空表示用户留空时服务端会沿用。
     *
     * 与 [authorCoolapkUrl] 分开存，和 [indexRepoUrl] 是同一个道理：既决定提示要不要显示，
     * 也决定「留空」到底是沿用还是真的没有。
     */
    val indexAuthorCoolapkUrl: String = "",
    val indexAuthorGithubUrl: String = "",
    /** 手选包自己的收录状态；null = 还没查，checking = 正在查。 */
    val status: CheckStatus? = null,
    val checking: Boolean = false,
    /**
     * 「要更新的这一版归不归当前这个酷安 UID」——与 [status] 是两件事，别合并。
     *
     * [status] 只回答「索引里有没有这一版」（谁都能看），归属回答「这一版是谁的」（只有
     * 服务端知道，且要带着 UID 去问）。同一枚 `VERSION_UPDATE` 的包，原作者查到
     * [UpdateEligibility.MINE] 就能发更新，非原作者查到 [UpdateEligibility.NOT_MINE]
     * 必须被拦下——拦在本地而不是等服务端 403，
     * 是因为那一趟会把整包传完才被拒，白耗用户的流量与时间。
     *
     * 默认 [UpdateEligibility.UNKNOWN]（不知道）而不是 `NOT_MINE`（不是你的）：
     * 索引读不到、服务端没回这个字段的时段里，宁可放行后由服务端裁决，也不能让所有人都提交不了。
     */
    val eligibility: UpdateEligibility = UpdateEligibility.UNKNOWN,
    /**
     * 服务端对归属判断的原话（`reason` 字段），用来在界面上解释「为什么点不了」。
     *
     * 只做展示、不参与任何判据：判据只看 [eligibility]。留空是常态（`UNKNOWN` / `MINE`
     * 时服务端不必解释），界面此时用本地兜底句，不替服务端编原因。
     */
    val eligibilityReason: String = "",
    /**
     * 原包 `module.prop` 里的 `updateJson`（模块页的「更新地址」），没写就是空串。
     *
     * 用来在索引预填时重新推断源码仓库；用户改了仓库地址后这里保留原值，不参与提交。
     */
    val updateJson: String = "",
    /**
     * 当前 [repoUrl] 如果是按更新地址自动推断出来的，记下那个推断值；否则为空串。
     *
     * 与站点端 `card.repoFromUpdate` 同一用途：索引预填时据此判断这格是「自动占位值」
     * 可以按索引更新，还是用户手填的不能动；界面也据此显示「已自动填入，请核对」提示。
     * 用户一旦改动输入框，[com.sukisu.ultra.ui.screen.upload.ModuleUploadViewModel.updateRepoUrl]
     * 会清掉它，之后即使又敲回同一个地址也不再算自动填充。
     */
    val repoFromUpdate: String = "",
    /**
     * 非空表示这一枚来自「从 GitHub 仓库获取」（repo-import），本机没有 zip 文件。
     *
     * 此时 [path] 只是一个**合成的稳定身份键**（`remote:<ticket>`，供墙 / 选中态 /
     * 表单更新复用同一套按 path 索引的逻辑），不是文件系统路径：任何 `File(path)`
     * 读删都必须先判 [remote] 为空。草稿不持久化远程项。null = 普通本地 zip。
     */
    val remote: RemoteZip? = null,
) {
    /** 当前源码仓库是不是仍停在「按更新地址自动填入」的那个值上。 */
    val repoAutoFilled: Boolean
        get() = repoFromUpdate.isNotBlank() && repoUrl == repoFromUpdate
}

/** 列表里的一行。status 为 null 表示还没查（被上限截住或刚进页面）。 */
@Immutable
data class UploadRow(
    val id: String,
    val name: String,
    val author: String,
    val version: String,
    val versionCode: Long,
    val description: String,
    val enabled: Boolean,
    val remove: Boolean,
    val metamodule: Boolean,
    val status: CheckStatus? = null,
    val checking: Boolean = false,
    /**
     * 安装这个模块时有没有留下原始包（见 ModuleZipArchive）。
     *
     * 为 true 时这一行可以直接「用安装时的包」，不用再让用户去文件管理器里找路径；
     * 为 false 才退回手选。
     */
    val archived: Boolean = false,
    /**
     * 这一版的更新权归不归当前这个酷安 UID；语义与 [UploadZip.eligibility] 相同。
     *
     * 列表页也带着它，是为了让用户在挑包之前就看出「这枚是别人的」，而不是挑完、
     * 查完、点提交才在按钮上方吃到一句拒绝。默认 [UpdateEligibility.UNKNOWN]：
     * 列表里绝大多数行只是「看看」，不该因为没查过归属就渲染成别人的。
     */
    val eligibility: UpdateEligibility = UpdateEligibility.UNKNOWN,
    /** 服务端对归属的原话；只做展示，规则层判据只看 [eligibility]。 */
    val eligibilityReason: String = "",
)

/** 身份 / 列表 / 表单三屏在 `Route.ModuleUpload` 内共用一份状态与 ViewModel，靠这个状态切换；上传记录是独立路由（`Route.ModuleUploadHistory`）。 */
enum class UploadStep {
    /**
     * 身份页：填酷安 UID、看核验结果、勾统一承诺、抄口令并完成一次签名核验。
     *
     * 只在**手上没有有效令牌**时出现。核验通过就写下九十天的令牌并跳到 [LIST]，
     * 之后每次进来都直接是列表 —— 用户不必每次上传都重填身份，也不必每次都改一次酷安签名。
     * 主动「退出验证」后会回到这一屏。
     */
    IDENTITY,

    LIST,
    FORM,
}

/**
 * 需要用户看清并确认的一次性提示。
 *
 * 与 [ModuleUploadListState.message] 分工：那条通道走 Toast，只留给一句话就能说完的
 * 结果（复制失败、超过上限）—— 它 3.5 秒就消失，用户没法回看。这里给的是**必须先读明白
 * 才能纠正**的拒绝理由，典型是「挑错了包」：两个模块 id 同时出现，Toast 在窄屏上会被
 * 系统截掉后半句，而用户还没来得及看清是哪一边错了。
 */
@Immutable
data class UploadNotice(
    val title: String,
    val body: String,
)

@Immutable
data class ModuleUploadListState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val checking: Boolean = false,
    val rows: List<UploadRow> = emptyList(),
    /**
     * 上一次扫描已安装模块失败了。
     *
     * 与「一个模块都没装」必须分开：失败时 [rows] 会保留上一次的结果，
     * 列表空着也不能画「装个模块再来看看」，孤儿包清理更不能按空名单去删。
     */
    val scanFailed: Boolean = false,
    val filter: ModuleUploadRules.Filter = ModuleUploadRules.Filter.ALL,
    val query: String = "",
    /**
     * 顶栏搜索状态机（展开/收起/文本），与上游模块页、仓库页同一套 [SearchStatus]。
     * [query] 仍由 VM 在同步搜索状态时一并写入，规则层筛选只认它。
     */
    val searchStatus: SearchStatus = SearchStatus(""),
    val limits: BatchLimits? = null,
    /**
     * 这一屏的收录结论全部来自缓存（[ModuleUploadCheckCache]）——这一次一条请求都没发。
     *
     * 存在只为了一件事：进度那一行得说清楚这批读数是什么时候的。没有它的话，
     * 「已查 20/20」在一瞬间出现、中间又没有进度条走过，用户没法区分「刚查的」和
     * 「半小时前的」；而点顶栏刷新是绕过缓存重查的，他要能判断自己该不该点。
     */
    val fromCache: Boolean = false,
    /** 展开详情的那一行；null 表示都收起。 */
    val expandedId: String? = null,
    /** 正在为哪一行挑 zip（挑的过程中禁掉重复点击）。 */
    val pickingFor: String? = null,
    /**
     * 一句话就能说完的一次性提示（复制失败、超过上限），消费后清空。
     *
     * 需要对照两个 id / 两个版本号才看得懂的拒绝理由不走这里，走 [UploadNotice]：
     * Toast 在窄屏上会被截断，而且到点自己就消失了。
     */
    val message: String? = null,
    /** 「安装时留存原始 zip」开关的当前值（见 ModuleZipArchive）。 */
    val keepZip: Boolean = true,
    /**
     * 已留存的包数与总字节数，给「清理留存的包」入口显示占用。
     *
     * 拆成两个 Long/Int 而不是塞一个 ModuleZipArchive.Usage 进来：状态类只放
     * 不可变基元，Compose 的比较与 remember 都省事。
     */
    val archivedCount: Int = 0,
    val archivedBytes: Long = 0L,
    /**
     * 其中已经不属于任何已安装模块的那几份（卸载后遗留）。
     *
     * 这些包在列表里没有行可以点「用留存的包」，只会白占空间；给它们一个单独的清理入口，
     * 用户就不必为了回收它们而「清空全部」、连带删掉还想留的那些。
     */
    val orphanCount: Int = 0,
    /**
     * 收录进度，键是 `id@版本号`（见 [com.sukisu.ultra.ui.util.progressKey]）。
     *
     * 与 [rows] 分开存：进度说的是「我投过的那一版走到哪了」，行说的是「本机装了什么」，
     * 两者按 id 碰巧相交，但一个模块可以装了没投过、也可以投过但卸载了。
     * 键里带版本号是因为同一个 id 投过多版时，每一版的进度需要分别显示。
     */
    val progress: Map<String, ProgressItem> = emptyMap(),
    /** 正在问 `/progress`。 */
    val progressLoading: Boolean = false,
    /**
     * 这一趟没读到进度（网络/服务端/坏应答）。
     *
     * 存的是**已经本地化**的那一句「进度暂时查不到」：它只用于展示，不参与任何判据。
     * 为 null 表示这一趟读到了（哪怕列表是空的）。
     */
    val progressError: String? = null,
    /**
     * 最近一次**成功**读到进度的时间（[System.currentTimeMillis]）；0 = 从没读到过。
     *
     * 自动查（进记录页时）的节流依据：窗口内再进页面就不重发。失败不写它 ——
     * 失败的那一趟下次进页面要补一发。
     */
    val progressFetchedAt: Long = 0L,
    /**
     * 正打开着进度弹层的那几个模块 id；null = 弹层没开。
     *
     * 它同时是「要不要继续轮询」的开关：只有它非 null 时 ViewModel 才会每 30 秒再问一次，
     * 关掉即停。做成可空列表而不是 Boolean + 另一个列表，是因为弹层内容就是这个列表，
     * 两份状态一定会不同步。
     */
    val progressDialogIds: List<String>? = null,
) {
    /**
     * 顶栏是不是「正在刷新」——进度条要不要出现、刷新键要不要转，都只认这一个。
     *
     * 三段合成一个：本地扫描（[loading]）、手动刷新（[refreshing]）、网络查询
     * （[checking]）。只看 [refreshing] 的话，扫描结束那一刻它就先落了 false，
     * 而查询才刚开始 —— 用户看到的是「转了一下就不转了」，下一次刷新要等好几秒
     * 才有东西可看，很容易以为没点上。
     */
    val busy: Boolean
        get() = loading || refreshing || checking

    /** 界面直接渲染的那一份（筛选 + 搜索 + 排序）。 */
    val visibleRows: List<UploadRow>
        get() {
            if (rows.isEmpty()) return emptyList()
            // 规则层只认 id / name / status 三个字段；映射回来时按 id 取回整行。
            val byId = rows.associateBy { it.id }
            return ModuleUploadRules.visibleRows(
                rows.map { ModuleUploadRules.RowView(it.id, it.name, it.status) },
                filter,
                query,
            ).mapNotNull { byId[it.id] }
        }
}

/** 提交结果，成功/失败分开；失败带服务端给的原因。 */
@Immutable
sealed interface UploadOutcome {
    /**
     * [progress] 是提交成功之后顺手问到的那几条进度（拿不到就是空列表）。
     *
     * 它不参与「提交是否成功」的判据：进度是补充信息，服务端连不上时不该让一次
     * 已经成功了的提交看起来像失败。界面按「有没有这一条」决定画不画步骤条。
     *
     * [items] 是逐枚结果：每枚成功 / 失败与失败原因，按发出顺序排列。部分成功时
     * 界面在汇总句之下逐条列出失败明细；全成功时为空明细。
     */
    @Immutable
    data class Success(
        val message: ContributionText,
        val prUrl: String?,
        val progress: List<ProgressItem> = emptyList(),
        val items: List<BatchItemResult> = emptyList(),
    ) : UploadOutcome

    @Immutable
    data class Failure(
        val message: ContributionText,
        val proofUsed: Boolean = false,
        val items: List<BatchItemResult> = emptyList(),
    ) : UploadOutcome
}

@Immutable
data class ModuleUploadFormState(
    val items: List<UploadZip> = emptyList(),
    val uid: String = "",
    val uidState: CoolapkUidState = CoolapkUidState.Empty,
    /**
     * 反查拿不到昵称时，用户自己填的署名（与网页端同一个兜底）。
     *
     * 只在 [uidState] 不是 [CoolapkUidState.Verified] 时有意义：反查成功就以酷安那边为准，
     * 这一格留着也不参与判定。存在的理由：酷安反查抖动 / 接口临时不可用时，真人
     * 不该被挡在投稿之外 —— 能被任何人复核的锚点始终是 UID，不是这个随手能起的名字。
     */
    val manualNickname: String = "",
    val consent: Boolean = false,
    /**
     * 用户点「我已写进签名」时那一刻的集合指纹。
     * 与当前指纹不一致（或为 null）即视为没确认——集合变了，口令要重抄。
     */
    val confirmedSetKey: String? = null,
    val nonce: String = makeNonce(),
    /**
     * 图标墙上「正在编辑的那一枚」。
     *
     * 只在界面上用：墙把这一枚放大、描边，下面只画这一枚的详情卡。为 null 时
     * （比如刚删掉当前枚）由界面回落到第一枚。空值不影响任何提交判据。
     */
    val selectedPath: String? = null,
    /**
     * 本地存的那一张长期令牌（九十天免改签名）。
     *
     * 只放**已核实过且未到期**的那一份；到期、被吊销、形状坏掉的一律是 null，
     * 界面按「没有令牌」渲染（回到改签名那条路）。
     */
    val session: UploadSession? = null,
    /** 正在问服务端「这张令牌还在不在」（进页面时那一次）。 */
    val sessionChecking: Boolean = false,
    /**
     * 心跳时刻（毫秒），由 ViewModel 的 ticker 每 [TICK] 刷新一次；0 表示还没跳过。
     *
     * 它存在只为一件事：[sessionActive] 能「自己」变成 false。没有它的话，判据里读的是
     * `System.currentTimeMillis()`，而那个值变了**不会**触发重组：用户停在表单上跨过到期
     * 时刻，界面照样写着「已验证」、提交按钮照样亮着，点下去 `submit()` 才发现判据已假、
     * 静默 return —— 屏幕上什么都不会发生。反过来，时钟比服务端快的设备一进页面就判失效，
     * 而「退出验证」按钮只在 `sessionActive` 为真时才显示，令牌连清都清不掉。
     *
     * 为 0 时 [sessionActive] 回落到 `System.currentTimeMillis()`：状态刚建、ticker 还没跳
     * 第一下（或这个状态是测试里手搓的）时判据必须照常工作。
     */
    val nowTick: Long = 0L,
    /**
     * 已经按下提交、正在拿人机校验令牌（TurnstileTokenProvider）。
     *
     * 与 [submitting] 分开是为了不撒谎：这段时间请求还没发出去，而取令牌的超时是两分钟级的，
     * 界面上写「正在上传 x 个包」会让用户对着一个还没发生的事等满两分钟。两个状态都算
     * 「按钮不能点」，见 [canSubmit] / [blockers]。
     */
    val preparingSubmit: Boolean = false,
    val submitting: Boolean = false,
    /** 本次要上传的总字节数，提交中显示（计数请求体逐块回报，见 ViewModel 注释）。 */
    val totalBytes: Long = 0L,
    /** 已上传字节数：真实计数，配合 [totalBytes] 算百分比与「已传 / 总量」。 */
    val bytesSent: Long = 0L,
    /**
     * 远程仓库导入提交后，GitHub Actions 正在后台归档 / 开 PR（status=archiving）。
     *
     * 与本地 multipart 上传的字节进度互斥：为 true 时结果弹窗显示「后台归档中」加载态，
     * 不画百分比（远程项没有本地上传字节）。[remoteTicket] 是这一趟轮询 status.json 用的票据。
     */
    val remoteArchiving: Boolean = false,
    val remoteTicket: String? = null,
    val outcome: UploadOutcome? = null,
    /** 人机校验没完成 / 超时之类的一次性提示。 */
    val notice: String? = null,
    /** 正在拿签名换令牌（身份页那个按钮按下之后）。 */
    val verifying: Boolean = false,
    /**
     * 上一次核验失败的原因，直出界面。
     *
     * 与 [notice] 分开：那条是 Toast，3.5 秒就没；核验失败的文案（「口令没在签名里找到」
     * 「这个口令已经用过」）必须留在原地让用户对着改，所以单独一个字段。
     */
    val verifyError: ContributionText? = null,
    /**
     * 冷却到期时刻（毫秒），0 表示没有冷却。
     *
     * 存在的理由只有一个：同一组输入连着点「验证并继续」，每一下都是一次真实的接口请求。
     * 而最常见的失败（签名里还没贴那串）用户改的是**酷安那边**，我们页面上的输入一个
     * 字都没变 —— 所以只能靠时间放行，做成「输入变了才解锁」等于永久禁用。
     */
    val verifyCooldownUntil: Long = 0L,
    /** 连续失败次数，决定冷却时长（30/60/120/300 秒封顶）。成功即清零。 */
    val verifyFailures: Int = 0,
    /**
     * 上一次被判「酷安等级不足」的 UID（空串=没有）。
     *
     * 按 UID 记而不是记一个布尔：换个号就该重新给机会。等级不足是**用户事实**，
     * 服务端已经明确判过一次，再点只会再拿一次同样的 403。
     */
    val levelBlockedUid: String = "",
    /**
     * 本机的身份验证串（32 位小写十六进制）。**永不上传，也不显示**——界面显示的是它的
     * 承诺串 [identityCommit]，那串才是抄进酷安签名的东西。
     */
    val identitySecret: String = "",
) {
    /**
     * 手里这张令牌此刻能不能顶掉「改签名」那一步。
     *
     * 判据是**形状 + 到期**，不看服务端是否确认过：本地改 `expiresAt` 延长不了任何东西
     * （服务端那一份才是作数的），所以这里宽一点只影响「App 让不让你点提交」，
     * 不影响任何安全边界 —— 令牌真失效时服务端会拒，界面再回落签名路。
     */
    val sessionActive: Boolean
        get() = session?.validAt(if (nowTick > 0L) nowTick else System.currentTimeMillis()) == true

    /** 令牌绑的 UID 与当前输入框里的 UID 是同一个 —— 换了号就不认这张令牌。 */
    val sessionMatchesUid: Boolean
        get() = sessionActive && session?.uid == uid.trim()

    /**
     * 当前批次里远程仓库导入项的镜像（[UploadZip.remote] 的便捷只读视图）。
     *
     * 首版规则远程项必须单独提交（见 ViewModel.submitRemoteFlow），因此至多一枚；
     * 没有远程项（纯本地批次）时为 null。用计算属性而不是可空构造字段，避免与
     * [items] 里的 remote 标记在增删 / 替换 / 开新批时不同步。
     */
    val remote: RemoteZip?
        get() = items.firstOrNull { it.remote != null }?.remote

    /**
     * 身份页能不能点「验证身份」。
     *
     * 与 [canSubmit] 分开：那一套是「上传」的门，这里是「换令牌」的门，集齐三件事才放行
     * ——UID 形状像样、统一承诺勾了、本机有一串验证串。
     *
     * **不再要求「本地反查已经确认这个 UID 存在」**：反查只是省一次服务端往返，
     * 它挂了不等于这个人不存在。网页端同一道门只有「形状 + 承诺」，App 跟着对齐；
     * 真查不到时服务端会在 /session/issue 里回 owner_unknown，那句话比本地猜一句更准。
     */
    val canVerify: Boolean
        get() = identitySecret.isNotEmpty() && consent && !verifying && !sessionChecking &&
            uidReady

    /**
     * 抄进酷安签名的那一行：验证串的哈希承诺（24 位）。
     *
     * 与表单页的 [proof] 不是一回事：那个绑「这一次要传的包」，这个只绑本机的验证串，
     * 与包无关 —— 所以身份页不再需要挑锚点包。为 null 表示本机还没生成验证串。
     */
    val identityCommit: String?
        get() = identitySecret.takeIf { it.isNotEmpty() }
            ?.let { ModuleUploadPrefs.identityCommitment(it) }

    /** 当前集合 + nonce 算出来的口令；sha 没齐时 text 为空。 */
    val proof: ModuleUploadRules.ProofSnapshot?
        get() = if (ModuleUploadRules.proofReady(items)) {
            ModuleUploadRules.proofSnapshot(items, nonce)
        } else {
            null
        }

    /** 「我已写进签名」当前是否仍然有效。 */
    val signatureValid: Boolean
        get() = proof?.let { ModuleUploadRules.signatureStillValid(confirmedSetKey, it.setKey) } == true

    val uidVerified: Boolean
        get() = uidState is CoolapkUidState.Verified

    /** UID 形状对（4–12 位数字）：复用 [ModuleContribution.isValidUid] 同一条白名单，存不存在由服务端判。 */
    val uidReady: Boolean
        get() = ModuleContribution.isValidUid(uid)

    /**
     * 本次投稿要写进索引的上传者署名。
     *
     * 反查成功就用酷安那边的昵称（用户改不了，改了也不作数）；反查没成 / 还在查，
     * 就用用户手填的那一格 —— 与网页端同一条优先级。
     */
    val nickname: String
        get() = (uidState as? CoolapkUidState.Verified)?.nickname?.takeIf { it.isNotBlank() }
            ?: manualNickname.trim()

    /** 提交按钮的最终判据（限制由调用方另行传入，见 [canSubmit]）。 */
    fun canSubmit(limits: BatchLimits?): Boolean =
        ModuleUploadRules.canSubmit(
            items = items,
            uidReady = uidReady,
            nicknameReady = nickname.isNotEmpty(),
            consent = consent,
            signatureValid = signatureValid,
            // 取令牌的准备阶段与上传本身都算「已经在提交了」：两态都要让按钮变灰。
            submitting = submitting || preparingSubmit,
            limitProblem = ModuleUploadRules.limitProblem(items.size, items.map { it.sizeBytes }, limits),
            sessionActive = sessionMatchesUid,
            submitted = outcome is UploadOutcome.Success,
        )

    /** 按钮为灰的全部原因；文案由界面翻译（见 [ModuleUploadRules.submitBlockers]）。 */
    fun blockers(limits: BatchLimits?): List<ModuleUploadRules.SubmitBlocker> =
        ModuleUploadRules.submitBlockers(
            items = items,
            uidReady = uidReady,
            nicknameReady = nickname.isNotEmpty(),
            consent = consent,
            signatureValid = signatureValid,
            submitting = submitting || preparingSubmit,
            limitProblem = ModuleUploadRules.limitProblem(items.size, items.map { it.sizeBytes }, limits),
            sessionActive = sessionMatchesUid,
            submitted = outcome is UploadOutcome.Success,
        )
}
