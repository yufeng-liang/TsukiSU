@file:Suppress("RETURN_VALUE_NOT_USED", "RETURN_VALUE_NOT_USED_COERCION")

package com.sukisu.ultra.ui.util

import com.sukisu.ultra.R
import com.sukisu.ultra.data.backup.sha256Hex
import com.sukisu.ultra.data.model.AuthorLinks
import com.sukisu.ultra.data.model.GitHubRepoAddress
import com.sukisu.ultra.data.proxy.GithubProxyRouter
import com.sukisu.ultra.data.proxy.ProxyRuntime
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.screen.upload.ModuleUploadPrefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.net.SocketTimeoutException
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import okio.BufferedSink

/** nonce 的字符集：6 位小写字母数字，与 Worker 的 `PROOF_NONCE_RE`（`/^[a-z0-9]{6}$/`）同一形状。 */
private val NONCE_ALPHABET = ('a'..'z') + ('0'..'9')

/** 共用一个实例：`SecureRandom` 自带种子与锁，每次取字符都新建一个纯属浪费（且没有更安全）。 */
private val NONCE_RANDOM = SecureRandom()

/**
 * 承诺口令的前缀：`sha256("<模块 id>:<整包 sha256>")` 的前 8 位小写十六进制。
 *
 * 与 worker/src/proof.ts、public/scripts/proof.js 是同一套公式的第三份实现——
 * 三处必须逐字符同值，服务端拿它比对用户写进酷安签名的口令。
 *
 * 为什么绑**整包**而不只绑模块 id（设计文档 §14.1）：这串口令是先公开（填进酷安签名，
 * 游客态可读）、后被消费的，所以只绑 id 的口令能被抢投——任何人读到受害者正在用的口令，
 * 就能用自己的恶意 zip 在同一个模块 id 下提交，五道闸全过，归档的却是受害者的身份。
 * 前缀里乘进包体哈希后，复用这串口令就必须提交**受害者那一模一样的包**，那已经不是攻击。
 *
 * [zipSha] 必须是提交时作为 multipart `sha256` 发出去的那一个值（[ModuleProp.zipSha256] 算的
 * 整包摘要）：界面上显示的哈希与实际提交的不同，等于又造出一个新的 bug。
 *
 * `Charsets.UTF_8` 是显式写死的，不能省：省略就是隐式平台默认字符集，中文模块 id 在
 * 设备上（Android 恒为 UTF-8）没事、换一台默认字符集不是 UTF-8 的 JVM 上就悄悄算出另一串，
 * 而这条链上三处实现只有这一处可能这样漂。
 */
fun proofPrefixFor(id: String, zipSha: String): String =
    "$id:$zipSha".toByteArray(Charsets.UTF_8).sha256Hex().take(8)

/** 一次性随机段：6 位小写字母数字。只存这一段，口令前缀现算，杜绝与模块 id 脱钩。 */
fun makeNonce(): String =
    (1..6).map { NONCE_ALPHABET[NONCE_RANDOM.nextInt(NONCE_ALPHABET.size)] }.joinToString("")

/**
 * 承诺文本版本。必须与 Worker 的 `PLEDGE_VERSIONS` 完全一致。
 *
 * 从 private 改成 internal 只为了 [com.sukisu.ultra.ui.component.ModuleContributionRulesTest]
 * 能钉住这个字面量（它与 proofText 的形状此前没有任何测试）；internal 不出模块，
 * 不构成对外的公开 API。
 *
 * v2 的改动：身份页的承诺从一句混装的话拆成账号级三条 + 一行勾选，覆盖范围也从
 * 「这一次上传」明确成「此后以该账号提交的每一份」。归档里写着的版本号就是用户当时
 * 点过的那版文本，所以文本一改，版本号必须跟着改 —— 否则那句「他接受过 pledge-v1」
 * 对新人来说就是假话，而且没有任何一处会报错。
 *
 * v3 的改动：身份页三条承诺与网页端逐字统一（「已公开分享」→「本身为公开分享」，
 * 「提交」→「上传」）。语义没变，但文本变了 —— 归档里那句「他接受过 pledge-v3」指的
 * 就是用户点过的那段新话，版本号照旧才是假话。
 *
 * `pledge-v1` / `pledge-v2` 仍在 Worker 的白名单里：旧版本 App 与历史 pending 都写着它。
 */
internal const val PLEDGE_VERSION = "pledge-v3"

/**
 * 模块索引是否已收录这一版。
 *
 * [UNKNOWN] 是"没问出来"，不是"没收录"：调用方必须按"无法确认"处理，
 * 绝不能因为它不是 [RECORDED] 就当成新模块去提示分享——服务器一时不可达时
 * 那会让每个用户每次安装都看到一次分享提示。
 */
enum class CheckStatus {
    RECORDED,
    NEW,
    VERSION_UPDATE,
    UNKNOWN,
}

/**
 * 「这一版更新权归不归当前这个酷安 UID」——服务端 `update_eligible` 的**三态**。
 *
 * 为什么不是 `Boolean`：服务端把「没答案」与「不是你的」刻意分开。
 * - 没带 uid、索引里没有这一枚、请求超时、应答缺这一格 —— 都只能是 [UNKNOWN]；
 * - 只有服务端**明确**回了 `false` 才是 [NOT_MINE]。
 *
 * 把 null 当成 false 的后果是实打实的：用户填完一整页、改完签名、上传几百 MB，
 * 最后吃一个服务端 403；而把 false 当成 null 的后果相反 —— 一条本该拦住的
 * 「替别人发更新」被放过去，只能等服务端 403 兜底。两个方向都得靠这一格分辨。
 *
 * [reason] 是服务端原话，只在 [NOT_MINE] 时有意义，直接给界面显示（不替服务端编原因）。
 */
enum class UpdateEligibility {
    /** 没问出来：没带 uid / 索引里没有这一枚 / 请求失败 / 应答里没这一格。 */
    UNKNOWN,

    /** 服务端明确说：这一枚已收录的模块归当前这个 UID，可以发更新。 */
    MINE,

    /** 服务端明确说：已被别人收录，只有原作者能发更新版本。 */
    NOT_MINE,
    ;

    /** 只有这一种才该拦下提交。UNKNOWN 不许拦 —— 那是「不知道」，不是「不是你的」。 */
    val blocksSubmit: Boolean get() = this == NOT_MINE
}

/**
 * 「我的模块」里的一枚（`GET /mine` 返回的一行）。
 *
 * 每一格都来自索引（公开事实）+ `mine:` 台账。索引里没有 `source`，服务端就回空串而
 * 不是编一个 `"coolapk"` 出来 —— 所以 [version]/[name] 这类字段可能是空串，
 * 界面要按「不知道」渲染，不能当成真的空。
 */
data class MineModule(
    val id: String,
    val name: String,
    val author: String,
    val version: String,
    val versionCode: Long,
    val sha256: String,
    /** 索引里那份 `time`（ms）；0 = 索引没给，不是「1970 年」。 */
    val time: Long,
)

/**
 * `GET /mine` 的四种落点。
 *
 * 分成四态而不是「列表 or 空」是因为它们的**下一步动作完全不同**：
 * - [Ok] 但 [Ok.degraded] 为真 → 说「暂时读不到」，可重试；
 * - [Ok] 且不 degraded 且列表空 → 说「你还没有投过模块」，引导去投第一个；
 * - [NeedVerify] → 引导重新验证身份（令牌失效）；
 * - [Failed] → 说网络/服务问题，可重试。
 *
 * 把后两者混成一句「加载失败」，用户就分不清「该重新验证」还是「等会儿再试」。
 */
sealed interface MineResult {
    data class Ok(val modules: List<MineModule>, val degraded: Boolean) : MineResult

    /** 令牌没给、或服务端说失效：要重新验证身份。 */
    data object NeedVerify : MineResult

    /** 网络/服务异常：可重试。 */
    data object Failed : MineResult
}

/**
 * 一次收录查询的完整答案：状态 + 归属 + 服务端原话。
 *
 * 三个字段来自**同一个应答**，所以打包成一个返回值而不是三次回调：
 * 拆开传会让调用方有机会只更新其中一格，留下「status 是新的、eligibility 是旧的」这种
 * 半新半旧的行 —— 那种行在界面上看起来完全正常，只是归属闸会按过期信息放行或误拦。
 */
data class CheckAnswer(
    val status: CheckStatus,
    val eligibility: UpdateEligibility = UpdateEligibility.UNKNOWN,
    val reason: String = "",
) {
    companion object {
        /** 什么都没问出来时的答案：[CheckStatus.UNKNOWN] 且不拦提交。 */
        val UNKNOWN = CheckAnswer(CheckStatus.UNKNOWN)

        /**
         * 解析服务端 `update_eligible` 的那一格。
         *
         * `JSONObject.optBoolean` 对 JSON `null` 与键缺失都返回 false —— 那正好把
         * 「没答案」误判成「不是你的」，所以这里必须先 `isNull` 再看类型。
         * 服务端契约是 `boolean | null`；收到字符串 `"true"` 之类的花活也算没答案，
         * 不猜。
         */
        fun parseEligibility(json: JSONObject?, key: String = "update_eligible"): UpdateEligibility {
            if (json == null) return UpdateEligibility.UNKNOWN
            if (json.isNull(key)) return UpdateEligibility.UNKNOWN
            val raw = json.opt(key) ?: return UpdateEligibility.UNKNOWN
            return when (raw) {
                is Boolean -> if (raw) UpdateEligibility.MINE else UpdateEligibility.NOT_MINE
                else -> UpdateEligibility.UNKNOWN
            }
        }
    }
}

/**
 * 投稿结果。
 *
 * [ok] 为 false 时 [message] 一定非空；它是资源键 + 参数，由界面按当前语言渲染；
 * [prUrl] 只在 [ok] 为 true 时有值（服务端成功但没回 PR 链接时也可能为 null）。
 */
data class SubmitResult(
    val ok: Boolean,
    val prUrl: String?,
    val message: ContributionText = ContributionText.empty,
    /**
     * 服务端非 2xx 应答体里的机器可读失败码（`code` 字段），没有则为 null。
     *
     * 目前唯一的取值是 Worker 的 `"proof_used"`（contrib/worker/src/index.ts，used-nonce
     * 命中那条 403）：客户端靠它决定「换一枚 nonce 再发」，而不是靠 grep 中文文案 ——
     * 文案改一个字就会悄悄把旋转逻辑关掉（网页端 app.js 已改为码优先 + 文案兜底，
     * 这里是 App 侧的同一条规则，见 [com.sukisu.ultra.ui.component.ModuleContributionRules.proofWasAlreadyUsed]）。
     */
    val code: String? = null,
    /**
     * 服务端这一趟签发的长期令牌（`{token, expiresAt}`），没签就是 null。
     *
     * 与批量那条读的是同一个键、同一个解析（[readSessionGrant]）。单枚入口以前
     * **完全没有读这个键**：服务端在签名路成功后会 `issueSession` 签发一张九十天的
     * 令牌，而客户端把它丢了 —— 于是旧入口永远停在「每次投稿都要改一次酷安签名」，
     * 明明服务端已经愿意免了它。
     */
    val session: SessionGrant? = null,
)

/**
 * 服务端在 `/session/issue` 应答里回抄的一份身份快照。
 *
 * [nickname] 必须是酷安反查得到的那个（不是用户自己填的署名）；[level] 为 null 表示这一版
 * 服务端没给，界面不该把它当 0 显示。[avatar] 为空串是正常情况（对方没设头像）。
 */
data class IdentityInfo(
    val uid: String,
    val nickname: String,
    val avatar: String = "",
    val level: Int? = null,
)

/**
 * 「用一次签名核验换一张长期令牌」的结果。
 *
 * [ok] 为 false 时 [message] 一定非空、可直接渲染；[code] 是服务端给的机器可读码
 * （`proof_used` / `not_owner` / `owner_unknown` / `index_unavailable` / `identity_required`），
 * 没有就是空串 —— 与 [SubmitResult.code] 同一条约定：认码，不认文案。
 */
data class IssueOutcome(
    val ok: Boolean = false,
    val session: SessionGrant? = null,
    val identity: IdentityInfo? = null,
    val message: ContributionText = ContributionText.empty,
    val code: String = "",
)

/**
 * 酷安 UID 的核实结果（`GET /user?uid=` 的四态 + 本地判定的形状不对）。
 *
 * 投稿人身份从"自己填一个署名"改成"填酷安 UID 并核实出昵称"之后，这里就是那道门的全部取值：
 * 只有 [Verified] 允许提交 —— 昵称由酷安反查得到，不是用户自己声明的字符串。
 *
 * [NotFound] 是"酷安明确说没有这个人"，属于**拦人**的结论；[Unavailable] 只是"这次没查成"，
 * 两者的界面文案必须分开：前者要用户去核对 UID，后者只需要稍后重试。
 * [SelfReported] 是后端把核实开关关掉了（`COOLAPK_VERIFY=off`），此时拿不到昵称，
 * 也就没有可提交的署名 —— 与"没查成"一样不放行，但原因不同。
 */
sealed interface CoolapkUidLookup {
    /**
     * 酷安返回了这个 UID 的昵称。唯一允许提交的状态。
     *
     * [avatar] 是酷安头像的 http(s) 地址，可能为空（酷安没给、或不是 http(s)）。
     * 它只是界面装饰：为空时界面不画头像，任何判据都不看它。
     */
    data class Verified(val nickname: String, val avatar: String = "") : CoolapkUidLookup

    /** 酷安明确说没有这个用户。 */
    object NotFound : CoolapkUidLookup

    /** 后端没有核实能力（核实开关被关掉）。 */
    object SelfReported : CoolapkUidLookup

    /** 这次没核实成（酷安不可达 / 风控 / 超时）。 */
    object Unavailable : CoolapkUidLookup
}

/**
 * 「这张长期令牌还在不在」的三态。
 *
 * 三态必须分开，不能压成 `UploadSession?`：
 * - [Valid]：服务端确认这张还能用，并回了一份身份 —— 换上它、写回磁盘；
 * - [Invalid]：服务端**明确**说这张失效了（`{ok:false}`），或者本地这串形状就不对
 *   （形状不对的令牌永远不可能有效，问服务端只会变成一次「猜中即证实」的探测）——
 *   本地必须抹掉。压成 null 的话 `sessionActive` 仍为真、签名区整段收起，
 *   提交必被服务端 403 拒，而错误文案要求用户去改的那个口令界面根本没显示；
 * - [Unavailable]：网络失败、超时、非 2xx、脏应答 —— **什么都不该改**：
 *   网络抖一次不该把用户九十天的便利抹掉，宁可下次再问。
 *
 * 这三个取值的差别就是旧实现（`ok:false` 与网络失败同一个 null 出口）的 P0。
 */
sealed interface SessionCheck {
    /** 服务端确认有效，并回了一份可以直接写进本地与界面的身份。 */
    data class Valid(val session: UploadSession) : SessionCheck

    /** 服务端明确否认（或本地形状已坏）：本地那一份必须抹掉。 */
    data object Invalid : SessionCheck

    /** 这一趟没问出来：网络/超时/脏应答。什么都不改。 */
    data object Unavailable : SessionCheck
}

/**
 * 模块投稿的网络层。
 *
 * 这个文件里的每个公开方法都**不抛异常**：网络不可达、超时、HTTP 非 2xx、
 * 服务端返回不是 JSON、JSON 里没有约定字段，一律降级成 [CheckStatus.UNKNOWN]
 * 或 [SubmitResult] 的 `ok=false`。理由是调用点全在 UI 层——本地 zip 刚装完的
 * 那个回调里抛一个 IOException，用户看到的就是崩溃或装完没反应。
 *
 * 上传怎么走：仓库里已有的 [ksuApp.okhttpClient] 是 GET/下载向的
 * （ui/util/Downloader.kt 只支持 GET），multipart 上传在这里补上，
 * 请求体的写法与 data/backup/WebDavBackupStorage.kt 的 put 一致（OkHttp 的
 * [File.asRequestBody]，流式读盘，不把整个 zip 读进内存）。
 */
object ModuleContribution {

    /**
     * 投稿服务的地址：Cloudflare Pages 网关，把请求原样转给 Worker。
     *
     * 为什么不直接用 Worker 的 `*.workers.dev`：那个后缀在国内被 DNS 投毒 + TLS SNI
     * 双重阻断（实测四路解析器给出的都是 Facebook/Twitter/Dropbox 的 IP，手工喂真实
     * CF 边缘 IP 后握手仍被 RST）。用户侧的必然表现是 `/check` 恒为 [CheckStatus.UNKNOWN]
     * ——每行模块都挂「无法确认是否已收录」——且永远提交不了，而文案指不到网络层。
     * `*.pages.dev` 可直连，网关只做转发，凭据与业务判断仍在 Worker 上。
     */
    const val BASE_URL: String = "https://sukisu-module-api.pages.dev"

    /**
     * 上限静态文件：与网页端读的是同一份 `data/limits.json`（随站点部署在 Pages 静态资源里）。
     * 为什么不请求 `GET /`：那个请求会消耗一次 Worker 额度，而上限几乎不变；
     * 改上限时改站点仓库的 `public/data/limits.json`（并同步 Worker 常量）再部署，客户端读到的就是新值。
     */
    const val LIMITS_URL: String = "https://cool-module.pages.dev/data/limits.json"

    /**
     * 查询类请求（`/check`、`/user`）的超时。8 秒：安装成功之后的额外一步，等太久会让用户以为卡住了。
     * 这两个端点 Worker 侧自身很快返回（最坏是酷安一次往返），不需要投稿那种大预算。
     */
    private const val QUERY_TIMEOUT_MS = 8_000L

    /**
     * 投稿（`/submit`）的超时：**20 秒**。
     *
     * 算术（对齐 Worker 的真实常量，contrib/worker/src/coolapk.ts，2026-10-12 核实）：
     * 所有权闸最坏 = 2 个源 × `COOLAPK_SPACE_TIMEOUT_MS`（4000ms，逐源独立、第一个挂满才换第二个）
     * = **8 秒**，这还没算上传；再加上传与后端写入预算 **12 秒**
     * （8MB zip —— Worker `MAX_TOTAL_BYTES` 的上限 —— 在慢速上行下按 ~5 Mbps 量 ≈ 13 秒的一半多，
     * 按正常移动网络量 ≤8 秒，另加 Worker 解析与 GitHub 侧开 PR 的几秒）= **20 秒**。
     *
     * 为什么必须大于后端最坏值：客户端先超时而 Worker 继续跑完，会照常开 PR 并**烧掉口令**，
     * 而超时不触发 nonce 轮换（[com.sukisu.ultra.ui.component.ModuleContributionRules.proofWasAlreadyUsed]
     * 认的是服务端明说「用过」）—— 用户接下来必然吃一次「这个口令已经用过」，
     * 为一次他没造成的失败白跑一个来回。
     *
     * 为什么不更大：客户端等更久没有额外收益。上面这条最坏路径（单个 8 MiB 包在正常移动
     * 网络下上传 + 所有权闸最坏 8 秒 + 解析与开 PR 数秒）就是这 20 秒覆盖的全部；再往上加，
     * 只会在服务端已经不再回话时更久地盯着一个不会再有结果的进度条。整批 8 枚的预算另见
     * [BATCH_SUBMIT_TIMEOUT_MS]——那一档的长度由上传时间决定，不是因为 Worker 有挂钟上限。
     */
    private const val SUBMIT_TIMEOUT_MS = 20_000L

    /** 只认这几种取值，其余（含大小写以外的花活）一律 [CheckStatus.UNKNOWN]。 */
    private val STATUS_BY_NAME = mapOf(
        "recorded" to CheckStatus.RECORDED,
        "new" to CheckStatus.NEW,
        "version_update" to CheckStatus.VERSION_UPDATE,
        "unknown" to CheckStatus.UNKNOWN,
    )

    private val ZIP_MEDIA_TYPE = "application/zip".toMediaType()
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    /**
     * 批量上传的整次预算：180 秒。
     *
     * 20 秒那档是单枚 8 MiB 的预算；8 枚 64 MiB 在 5 Mbps 上就要 ~107 秒，
     * 再用 20 秒必然在客户端先断，而 Worker 会照常跑完、烧掉口令。
     * Cloudflare Workers Free **没有请求挂钟上限**（限制是 10ms CPU），
     * 所以客户端这一侧给足时间；真正的天花板在服务端 CPU，不在这个数。
     */
    private const val BATCH_SUBMIT_TIMEOUT_MS = 180_000L

    /** `/check` 的批大小上界（worker 当前也是 8，proof.ts:182）；实际分批大小取服务端自报的 `maxModules`，它拿不到时的兜底见 [com.sukisu.ultra.ui.screen.upload.ModuleUploadRules.FALLBACK_CHUNK_SIZE]。 */
    private const val CHECK_BATCH_MAX = 8

    private const val TURNSTILE_HEADER = "cf-turnstile-response"

    /** 客户端本地超时的机器可读码（服务端不会返回这个码）。文案由界面按 locale 取。 */
    const val CLIENT_TIMEOUT_CODE = "client_timeout"

    /**
     * 服务端拒收「包里没有安装脚本」的机器可读码。
     *
     * 本地已经拦了一道（见 [com.sukisu.ultra.ui.screen.upload.ModuleUploadStaging] 的
     * `NoInstaller`），但本地拦不住所有来源：网页端、旧版 App、直接打接口的脚本都能绕过来。
     * 所以服务端必须自己再判一次——**这一侧只负责把这句码说成人话**，判定在 Worker 上
     * （`contrib/worker/src/index.ts`，不在本仓库）。
     *
     * 约定：服务端回 4xx + `{"code": "install_script_missing"}`，客户端用
     * [com.sukisu.ultra.R.string.module_upload_no_installer_body] 解释原因与下一步。
     */
    const val INSTALL_SCRIPT_MISSING_CODE = "install_script_missing"

    private val PROOF_NONCE_RE = Regex("^[a-z0-9]{6}$")

    /**
     * 长期令牌的形状：64 位小写十六进制，与 Worker `newSessionToken()` 生成的同一形状。
     *
     * 形状不对的一串**不发出去**（服务端会当没带、回落签名路），也不往本地存。
     */
    internal val SESSION_TOKEN_RE = Regex("^[0-9a-f]{64}$")

    /** 整包 sha256 的形状（与服务端 `proof.ts` 的 `SHA256_RE` 同一条）：64 位小写十六进制。 */
    private val SHA256_HEX_RE = Regex("^[0-9a-f]{64}$")

    /**
     * 身份验证串的形状：32 位小写十六进制，与服务端 `proof.ts` 的 `IDENTITY_SECRET_RE` 同一条。
     *
     * 这一串是**哈希承诺的原像**，只在本机存在、只发给服务端换令牌；酷安签名里放的是它
     * 的 sha256 前 24 位（见 `ModuleUploadPrefs.identityCommitment`），所以公开的是后者。
     */
    internal val IDENTITY_SECRET_RE = Regex("^[0-9a-f]{32}$")

    /**
     * 合法模块 id 的形状：字母开头，之后只允许字母、数字、点、下划线、连字符。
     *
     * 与 contrib/audit/risk-rules.mjs 的 `ID_PATTERN`（`/^[a-zA-Z][a-zA-Z0-9._-]*$/`）是同一条约定：
     * 服务端侧拿它判"命名规范"，这一侧拿它挡查询串注入——两边必须一致，
     * 否则会出现"App 认为合法、审核端判定不规范"的条目。
     */
    private val ID_PATTERN = Regex("[a-zA-Z][a-zA-Z0-9._-]*")

    /** id 的长度上限。索引里 id 是归并键，超长的只可能是恶意构造。 */
    private const val MAX_ID_LENGTH = 64

    /**
     * 非 2xx 时从 body 里带出的 `error` 最多留多少个字。
     *
     * 这一句是要被对话框原样渲染成一行错误提示的，而服务端那一侧不是"给人看的一句话"的
     * 保证方：中间夹了 Cloudflare，出错时回的可能是整页 HTML、上游栈回显，几 KB 起步。
     * 不设上限，一次失败就会把口令行下面撑出一屏网页，用户既读不出原因，也复制不了口令。
     * 上限之上的部分对判据没有价值：[com.sukisu.ultra.ui.component.ModuleContributionRules.proofWasAlreadyUsed]
     * 的首选判据是机器可读的 `code`（独立于文案、不受截断影响），这句话的文案只是旧客户端
     * 兜底——截断必须保住句首的「这个口令已经用过」，兜底才仍然认得出。
     */
    private const val MAX_ERROR_REASON_CHARS = 200

    /** 酷安 UID：4~12 位纯数字（与 Worker / 网页端同一约定）。 */
    private val UID_RE = Regex("\\d{4,12}")

    /**
     * 问服务端"这个 id 的这一版收录了吗"。
     *
     * 任何失败都返回 [CheckStatus.UNKNOWN]，不抛异常。
     *
     * id 先过白名单 [isValidId] 再转义进查询串：形状不合规的 id 直接算"查不出来"，
     * 不会被拿去和索引比对，也不会让调用方把它当成新模块去提示分享。
     *
     * Task H：优先用静态快照（[ModulePubData.evaluateChecks]，索引 + ownership 同 Worker
     * 口径本地判定）；索引不可用、或这一枚需要 Worker 归属对账（owner 缺失/台账陈旧自愈）
     * 时，才回落旧的 GET /check。
     */
    suspend fun checkRecorded(id: String, versionCode: Long, uid: String = ""): CheckAnswer {
        if (!isValidId(id)) return CheckAnswer.UNKNOWN
        val local = runCatching { ModulePubData.evaluateChecks(listOf(id to versionCode), uid) }.getOrNull()
        if (local != null) {
            val answer = local.answers[id]
            val needsRemote = local.needsWorker.any { it.first == id }
            if (answer != null && !needsRemote) return answer
            // 静态索引可用但归属这一格答不了：status 已在 answer 里，Remote 结果权威覆盖。
        }
        return checkRecordedRemote(id, versionCode, uid)
    }

    private suspend fun checkRecordedRemote(id: String, versionCode: Long, uid: String = ""): CheckAnswer {
        val url = checkUrl(id, versionCode, uid)
        return withContext(Dispatchers.IO) {
            val call = runCatching { client().newCall(Request.Builder().url(url).get().build()) }
                .getOrNull() ?: return@withContext CheckAnswer.UNKNOWN
            // 只吞自己那次超时；调用方发起的取消（界面关了、协程取消了）必须照常往外传，
            // 否则已经没人等结果了，这里还会继续跑完整个请求。
            try {
                withTimeout(QUERY_TIMEOUT_MS) { execute(call, QUERY_TIMEOUT_MS) }.use { response -> readAnswer(response) }
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) CheckAnswer.UNKNOWN else throw e
            } catch (e: Throwable) {
                CheckAnswer.UNKNOWN
            }
        }
    }

    /**
     * 「我的模块」（`GET /mine?token=`，契约 §3.2）。
     *
     * 服务端回三态而不是「列表」：
     * - `ok:true, degraded:false` → [MineResult.Ok]，列表可能是空的（真的一个都没投过）；
     * - `ok:true, degraded:true` → [MineResult.Ok] 但 `degraded=true`：**读不到索引**，
     *   这时候的空列表不是「你没有模块」，而是「暂时看不到」。两种都得让界面分得出来 ——
     *   把后者显示成前者，用户会以为投稿丢了，然后再投一遍；
     * - `ok:false` → [MineResult.NeedVerify]：令牌失效是常态，界面该引导重新验证，
     *   而不是报一句「网络错误」。
     *
     * 令牌只进 query（服务端就是这么定的），不进 header —— 与网页端 `api.js` 的
     * `fetchMine` 同一个形状。
     */
    suspend fun fetchMine(token: String): MineResult = withContext(Dispatchers.IO) {
        val tok = token.trim()
        if (tok.isEmpty()) return@withContext MineResult.NeedVerify
        val url = okhttp3.HttpUrl.Builder()
            .scheme("https")
            .host(HOST)
            .addPathSegment("mine")
            .addQueryParameter("token", tok)
            .build()
            .toString()
            .replaceFirst("https://$HOST", BASE_URL.trimEnd('/'))
        val call = runCatching { client().newCall(Request.Builder().url(url).get().build()) }
            .getOrNull() ?: return@withContext MineResult.Failed
        try {
            withTimeout(QUERY_TIMEOUT_MS) { execute(call, QUERY_TIMEOUT_MS) }.use { response ->
                if (!response.isSuccessful) return@withContext MineResult.Failed
                val body = runCatching { response.body.string() }.getOrNull()
                    ?: return@withContext MineResult.Failed
                val json = runCatching { JSONObject(body) }.getOrNull()
                    ?: return@withContext MineResult.Failed
                if (!json.optBoolean("ok", false)) return@withContext MineResult.NeedVerify
                val arr = json.optJSONArray("modules")
                val list = ArrayList<MineModule>(arr?.length() ?: 0)
                for (i in 0 until (arr?.length() ?: 0)) {
                    val row = arr?.optJSONObject(i) ?: continue
                    val id = row.optString("id").trim()
                    if (id.isEmpty()) continue
                    list.add(
                        MineModule(
                            id = id,
                            name = row.optString("name").trim(),
                            author = row.optString("author").trim(),
                            version = row.optString("version").trim(),
                            versionCode = row.optLong("versionCode", 0L),
                            sha256 = row.optString("sha256").trim(),
                            time = row.optLong("time", 0L),
                        )
                    )
                }
                MineResult.Ok(list, degraded = json.optBoolean("degraded", false))
            }
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) MineResult.Failed else throw e
        } catch (e: Throwable) {
            MineResult.Failed
        }
    }

    /**
     * 「我的模块」静态优先版（Task H，计划 §14.2/§14.6）。
     *
     * 用 `data/pub/index.json` + `ownership.json`（mine 台账，分片时按 uid 首字符拉，
     * 再不行用 `mine.json` 便利投影）在本地按 Worker `handleMine` 同口径拼装；
     * 任一份快照不可用、uid 为空或拼装失败时，整体回落旧的 [fetchMine]（带令牌打 Worker）。
     *
     * 静态快照是公开投影，令牌只用于向 Worker 证明身份；静态路径不需要令牌，uid 由调用方
     * 从已核验会话里取。返回类型与 [fetchMine] 完全一致，调用方的缓存/合并逻辑不用改。
     */
    suspend fun fetchMineStaticFirst(token: String, uid: String): MineResult = withContext(Dispatchers.IO) {
        val who = uid.trim()
        if (who.isEmpty()) return@withContext fetchMine(token)
        val static = runCatching { ModulePubData.assembleMineForUid(who) }.getOrNull()
        if (static != null) {
            MineResult.Ok(static, degraded = false)
        } else {
            fetchMine(token)
        }
    }

    /**
     * 读上限（本站静态 `data/limits.json`，与网页端同一份，不再请求 Worker `GET /`）。
     *
     * 这是上限的**唯一来源**：App 里不许再抄一本 8 / 8 MiB / 64 MiB 的账。
     * 任何失败都返回 null，调用方必须按「拿不到上限」处理，不能退回猜的值。
     */
    suspend fun fetchLimits(): BatchLimits? = withContext(Dispatchers.IO) {
        val url = LIMITS_URL
        val call = runCatching { client().newCall(Request.Builder().url(url).get().build()) }.getOrNull()
            ?: return@withContext null
        try {
            withTimeout(QUERY_TIMEOUT_MS) { execute(call, QUERY_TIMEOUT_MS) }.use { response ->
                if (!response.isSuccessful) return@withContext null
                val body = runCatching { response.body.string() }.getOrNull() ?: return@withContext null
                val json = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext null
                val maxModules = json.optInt("maxModules", 0)
                val maxBytes = json.optLong("maxBytes", 0L)
                val maxTotalBytes = json.optLong("maxTotalBytes", 0L)
                if (maxModules <= 0 || maxBytes <= 0L || maxTotalBytes <= 0L) {
                    null
                } else {
                    BatchLimits(maxModules, maxBytes, maxTotalBytes)
                }
            }
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) null else throw e
        } catch (e: Throwable) {
            null
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 仓库导入（repo-import，计划 §4 / §8.3）
    //
    // 与本地 multipart 投稿不同：zip 由 modules-repo 的 GitHub Actions 下载、校验、归档，
    // App 只做四件事：prepare 建票 →（多资产时）choose 选资产 → submit 建 PR，
    // 中间状态从 raw.githubusercontent.com 上 `import-<ticket>` 分支的 status.json 轮询。
    // 写请求与 /submit 同一条错误映射（ContributionBatch.errorCopy），不另造一套。
    // ─────────────────────────────────────────────────────────────────────────

    /** status.json 所在的模块仓库（与 ModuleRepoApi 的仓库坐标一致，不复制第二份坐标定义）。 */
    private const val REPO_IMPORT_STATUS_HOST = "raw.githubusercontent.com"
    internal const val REPO_IMPORT_STATUS_OWNER = "SukiSU-Community"
    internal const val REPO_IMPORT_STATUS_REPO = "modules-repo"

    /**
     * modules-repo 的 PR 页面地址（与 Worker `prUrlOf`、wrangler.toml 的 GITHUB_OWNER/REPO 同源）。
     * 静态 progress.json 只给 PR 号，由这里统一拼链接；pr 非正数返回 null（不造链接）。
     */
    internal fun repoPullRequestUrl(pr: Int?): String? =
        pr?.takeIf { it > 0 }?.let {
            "https://github.com/$REPO_IMPORT_STATUS_OWNER/$REPO_IMPORT_STATUS_REPO/pull/$it"
        }

    /** 票据形状：Worker 签发的 32 位小写 hex；形状不对直接不发请求，杜绝路径注入。 */
    private val REPO_IMPORT_TICKET_RE = Regex("^[0-9a-f]{32}$")

    /** status.json 单次读取预算：轮询很频繁，8 秒够了，失败就下一轮再试。 */
    private const val REPO_IMPORT_STATUS_TIMEOUT_MS = 8_000L

    /**
     * raw.githubusercontent.com 的 Fastly 缓存按原始路径做 key，且忽略 `?t=` 查询串。
     * 对 `status.json` 文件名（11 个字符）做 percent-encoding 掩码 + `import-` 首字符编码：
     * 1..2046 掩码 × 2 种分支编码 = 4092 个互不相同的路径变体；每次轮询换一个，
     * 300s 内轮询次数远小于这个空间，既能拿到新鲜 status.json，又不新增任何 Worker 请求。
     */
    private const val REPO_IMPORT_STATUS_FILE = "status.json"
    private const val REPO_IMPORT_STATUS_FILE_MASKS = 2046L
    private const val REPO_IMPORT_STATUS_VARIANT_COUNT = REPO_IMPORT_STATUS_FILE_MASKS * 2L
    private val repoImportStatusVariantCounter = AtomicLong(System.nanoTime())

    internal fun nextRepoImportStatusVariant(): Long =
        Math.floorMod(repoImportStatusVariantCounter.incrementAndGet(), REPO_IMPORT_STATUS_VARIANT_COUNT) + 1L

    /**
     * 生成带路径编码变体的 raw status URL；[variant] 任意 Long 都会被归一化到 4092 个变体之一。
     * 保留纯函数便于单测：不同变体互不相同、编码后的路径仍指向同一分支/文件。
     */
    internal fun repoImportStatusRawUrl(ticket: String, variant: Long): String {
        val normalized = Math.floorMod(variant - 1L, REPO_IMPORT_STATUS_VARIANT_COUNT)
        val fileMask = (normalized % REPO_IMPORT_STATUS_FILE_MASKS).toInt() + 1
        val encodeImportFirst = normalized >= REPO_IMPORT_STATUS_FILE_MASKS
        val branch = buildString {
            if (encodeImportFirst) append("%69") else append('i')
            append("mport-").append(ticket)
        }
        val file = buildString {
            REPO_IMPORT_STATUS_FILE.forEachIndexed { index, ch ->
                if ((fileMask shr index) and 1 == 1) {
                    append('%').append(ch.code.toString(16).padStart(2, '0'))
                } else {
                    append(ch)
                }
            }
        }
        return "https://$REPO_IMPORT_STATUS_HOST/$REPO_IMPORT_STATUS_OWNER/$REPO_IMPORT_STATUS_REPO/$branch/$file"
    }

    /** prepare / choose / submit 写请求预算：Worker 要派发 Actions 并做门禁，沿用投稿档 20 秒。 */
    private const val REPO_IMPORT_WRITE_TIMEOUT_MS = SUBMIT_TIMEOUT_MS

    /** 候选 Release 资产（status.json 的 candidates[]，契约 §4.1）。 */
    data class RepoImportCandidate(
        val releaseId: Long,
        val assetId: Long,
        val tag: String,
        val assetName: String,
        val size: Long,
        val prerelease: Boolean,
        val publishedAt: String,
        val digest: String,
    )

    /** ready 时 Actions 从所选资产里解析出的 module.prop 字段（契约 §4.2）。 */
    data class RepoImportModule(
        val id: String,
        val name: String,
        val version: String,
        val versionCode: Long,
        val author: String,
        val description: String,
        val updateJson: String,
    )

    /**
     * status.json 的只读投影。[state] 取值见契约 §4.1 状态机：
     * queued → resolving → choose（多资产）→ ready → archiving（submit 后）→ done/failed，
     * 以及任意阶段的 error。
     */
    data class RepoImportStatus(
        val state: String,
        val ticket: String = "",
        val repo: String = "",
        val candidates: List<RepoImportCandidate> = emptyList(),
        val module: RepoImportModule? = null,
        val sha256: String = "",
        val size: Long = 0L,
        val message: String = "",
        val code: String = "",
        val pr: String? = null,
    ) {
        val isChoose: Boolean get() = state == "choose"
        val isReady: Boolean get() = state == "ready"
        val isError: Boolean get() = state == "error" || state == "failed"
        val isDone: Boolean get() = state == "done"
        val isArchiving: Boolean get() = state == "archiving"
        /** 还在排队 / 取包解析 / 归档：界面继续转圈轮询。 */
        val isBusy: Boolean
            get() = state == "queued" || state == "resolving" || state == "archiving"
    }

    /** prepare / choose / submit 三个写请求的统一结果；失败时 [message] 是可直接渲染的文案。 */
    data class RepoImportActionResult(
        val ok: Boolean,
        val ticket: String? = null,
        val state: String? = null,
        val pr: String? = null,
        val message: ContributionText = ContributionText.empty,
        val code: String? = null,
    )

    /** submit 请求体里的模块字段（由表单当前值构造，与 multipart 的 module 字段同源）。 */
    data class RepoImportSubmitModule(
        val id: String,
        val versionCode: Long,
        val name: String,
        val version: String,
        val author: String,
        val description: String,
        val source: String,
        val repoUrl: String,
        val authorCoolapkUrl: String,
        val authorGithubUrl: String,
    )

    /**
     * 第一步：提交公开 GitHub 仓库地址，Worker 建票并异步派发 Actions 取包。
     * 成功后调用方拿 [RepoImportActionResult.ticket] 开始轮询 [repoImportStatus]。
     */
    suspend fun repoImportPrepare(
        repoUrl: String,
        session: String,
        coolapkUid: String,
    ): RepoImportActionResult = repoImportPost(
        path = "/repo-import/prepare",
        payload = JSONObject()
            .put("repoUrl", repoUrl.trim())
            .put("session", session)
            .put("coolapkUid", coolapkUid),
    )

    /**
     * 第二步（仅多资产时）：用户在候选列表里选定一个 Release 资产。
     * 服务端记录选择后继续 resolve，调用方重新轮询状态。
     */
    suspend fun repoImportChoose(
        ticket: String,
        session: String,
        coolapkUid: String,
        candidate: RepoImportCandidate,
    ): RepoImportActionResult = repoImportPost(
        path = "/repo-import/choose",
        payload = JSONObject()
            .put("ticket", ticket)
            .put("session", session)
            .put("coolapkUid", coolapkUid)
            .put("releaseId", candidate.releaseId)
            .put("assetId", candidate.assetId)
            .put("tag", candidate.tag)
            .put("assetName", candidate.assetName),
    )

    /**
     * 第三步：ready 后提交，Worker 复核 status.json 并以当前用户身份开 PR；
     * 应答 `state=archiving`，最终结果继续轮询 [repoImportStatus]（done/failed）。
     *
     * [turnstileToken] 与 /submit 一样同时放 header 与 body：Worker 优先读 header。
     */
    suspend fun repoImportSubmit(
        ticket: String,
        session: String,
        coolapkUid: String,
        uploader: String,
        pledge: String,
        turnstileToken: String,
        module: RepoImportSubmitModule,
    ): RepoImportActionResult = repoImportPost(
        path = "/repo-import/submit",
        payload = JSONObject()
            .put("ticket", ticket)
            .put("session", session)
            .put("coolapkUid", coolapkUid)
            .put("uploader", uploader)
            .put("pledge", pledge)
            .put("turnstile", turnstileToken)
            .put(
                "module",
                JSONObject()
                    .put("id", module.id)
                    .put("versionCode", module.versionCode)
                    .put("name", module.name)
                    .put("version", module.version)
                    .put("author", module.author)
                    .put("description", module.description)
                    .put("source", module.source)
                    .put("repoUrl", module.repoUrl)
                    .put("authorCoolapkUrl", module.authorCoolapkUrl)
                    .put("authorGithubUrl", module.authorGithubUrl),
            ),
        turnstileToken = turnstileToken,
    )

    /**
     * 轮询 status.json（契约 §4.1 / §8.3）。
     *
     * 地址是 raw.githubusercontent.com 上 `import-<ticket>` 分支的固定文件；国内直连不稳，
     * 候选 URL **复用 App 现有的 GitHub 下载加速/镜像前缀列表与用户代理设置**
     * （[com.sukisu.ultra.data.proxy.ProxyRuntime] + GithubProxyRouter），不复制第二份列表。
     *
     * raw.githubusercontent.com 经 Fastly 缓存 300s 且忽略查询串：固定路径会读到旧状态。
     * 这里给静态路径做 percent-encoding 变体（Fastly 按原始路径做 cache key），每次轮询
     * 取不同变体（见 [repoImportStatusRawUrl]），不增加 Worker 请求，也不消耗未认证 GitHub API。
     *
     * 返回 null 表示「这一轮没读到状态」：404（分支/文件还没推出来，即 queued）、
     * 镜像 404、网络失败、脏 JSON 都归这一类，调用方按间隔继续轮询即可；
     * 只有读到合法 JSON 才返回 [RepoImportStatus]（含 error/failed 终态）。
     */
    suspend fun repoImportStatus(ticket: String): RepoImportStatus? {
        val safeTicket = ticket.trim()
        if (!REPO_IMPORT_TICKET_RE.matches(safeTicket)) return null
        val rawUrl = repoImportStatusRawUrl(safeTicket, nextRepoImportStatusVariant())
        // 每次轮询现取候选：代理设置 / 竞速排序可能在轮询期间被用户改动，且 list.load()
        // 命中内存缓存时不会发网络请求（见 ProxyListRepositoryImpl）。
        val candidates = runCatching {
            val entries = ProxyRuntime.list.load()
            val prefs = ProxyRuntime.prefs
            GithubProxyRouter.candidates(
                originalUrl = rawUrl,
                mode = prefs.mode(),
                entries = entries,
                pinnedId = prefs.pinnedId(),
                lastGoodId = prefs.lastGoodId(),
                ranking = prefs.ranking(),
            )
        }.getOrNull()?.takeIf { it.isNotEmpty() } ?: listOf(rawUrl)

        return withContext(Dispatchers.IO) {
            for (url in candidates) {
                val parsed = runCatching { fetchRepoImportStatusOnce(url) }.getOrNull()
                if (parsed != null) return@withContext parsed
                // 404 / IO / 脏 JSON 都继续试下一个候选（镜像可能尚未缓存该分支文件）。
            }
            null
        }
    }

    /**
     * 到达轮询预算仍无终态时的单次权威兜底：走 GitHub API contents 读同一文件。
     *
     * 只允许在**超时边界**调用一次，绝不参与高频轮询：GitHub API 未认证限流 60 次/小时/IP，
     * 且实测带 If-None-Match 的 304 仍扣额度；高频轮询会很快耗尽额度。403/限流/网络失败
     * 由调用方按「仍未取到终态」处理，不改变既有成功/超时语义。
     */
    suspend fun repoImportStatusViaApi(ticket: String): RepoImportStatus? {
        val safeTicket = ticket.trim()
        if (!REPO_IMPORT_TICKET_RE.matches(safeTicket)) return null
        val url = buildString {
            append("https://api.github.com/repos/")
            append(REPO_IMPORT_STATUS_OWNER).append('/').append(REPO_IMPORT_STATUS_REPO)
            append("/contents/status.json?ref=import-").append(safeTicket)
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(url)
                    .get()
                    .header("Accept", "application/vnd.github.raw+json")
                    .header("User-Agent", "TsukiSU-Manager")
                    .build()
                val call = client().newCall(request)
                val response = execute(call, REPO_IMPORT_STATUS_TIMEOUT_MS)
                response.use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    parseRepoImportStatusBody(resp.body.string())
                }
            }.getOrNull()
        }
    }

    /** 单次 GET 一个候选地址；200 且 JSON 合法时返回状态，其余情况返回 null（含 404）。 */
    private fun fetchRepoImportStatusOnce(url: String): RepoImportStatus? {
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json")
            .build()
        val call = client().newCall(request)
        val response = try {
            execute(call, REPO_IMPORT_STATUS_TIMEOUT_MS)
        } catch (e: Throwable) {
            runCatching { call.cancel() }
            return null
        }
        response.use { resp ->
            if (!resp.isSuccessful) return null
            return parseRepoImportStatusBody(resp.body.string())
        }
    }

    /** 纯 JSON → [RepoImportStatus]：单独暴露给单测，避免状态字段口径只在真机网络路径里验证。 */
    internal fun parseRepoImportStatusBody(body: String): RepoImportStatus? {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val state = json.optString("state").trim()
        // 没有 state 的 JSON 不是契约里的 status.json（可能是镜像错误页），按没读到处理。
        if (state.isEmpty()) return null
        // done 状态的 PR 地址在 result.pr（Action 写出的嵌套对象）；兼容顶层 pr。
        val pr = json.optString("pr").takeIf { it.isNotBlank() }
            ?: json.optJSONObject("result")?.optString("pr")?.takeIf { it.isNotBlank() }
        return RepoImportStatus(
            state = state,
            ticket = json.optString("ticket"),
            repo = json.optString("repo"),
            candidates = parseRepoImportCandidates(json.optJSONArray("candidates")),
            module = json.optJSONObject("module")?.let { m ->
                RepoImportModule(
                    id = m.optString("id"),
                    name = m.optString("name"),
                    version = m.optString("version"),
                    versionCode = m.optLong("versionCode"),
                    author = m.optString("author"),
                    description = m.optString("description"),
                    updateJson = m.optString("updateJson"),
                )
            },
            sha256 = json.optString("sha256").trim().lowercase(Locale.ROOT),
            size = json.optLong("size", 0L),
            message = json.optString("message"),
            code = json.optString("code").trim(),
            pr = pr,
        )
    }

    private fun parseRepoImportCandidates(arr: JSONArray?): List<RepoImportCandidate> {
        if (arr == null || arr.length() == 0) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val row = arr.optJSONObject(i) ?: continue
                add(
                    RepoImportCandidate(
                        releaseId = row.optLong("releaseId"),
                        assetId = row.optLong("assetId"),
                        tag = row.optString("tag"),
                        assetName = row.optString("assetName"),
                        size = row.optLong("size", 0L),
                        prerelease = row.optBoolean("prerelease", false),
                        publishedAt = row.optString("publishedAt"),
                        digest = row.optString("digest"),
                    ),
                )
            }
        }
    }

    /** prepare/choose/submit 共用的 JSON POST：统一超时、取消与错误映射。 */
    private suspend fun repoImportPost(
        path: String,
        payload: JSONObject,
        turnstileToken: String = "",
    ): RepoImportActionResult = withContext(Dispatchers.IO) {
        val url = BASE_URL.trimEnd('/') + path
        val builder = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        val token = turnstileToken.trim()
        if (token.isNotEmpty()) builder.header(TURNSTILE_HEADER, token)
        val call = runCatching {
            nonRetryClient(REPO_IMPORT_WRITE_TIMEOUT_MS).newCall(builder.build())
        }.getOrNull() ?: return@withContext RepoImportActionResult(
            ok = false,
            message = text(R.string.module_upload_repo_import_network),
        )
        try {
            withTimeout(REPO_IMPORT_WRITE_TIMEOUT_MS) {
                awaitResponse(call, REPO_IMPORT_WRITE_TIMEOUT_MS)
            }.use { response -> readRepoImportActionResult(response) }
        } catch (e: TimeoutCancellationException) {
            RepoImportActionResult(
                ok = false,
                message = text(R.string.module_upload_repo_import_timeout),
                code = CLIENT_TIMEOUT_CODE,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (e is InterruptedIOException || e is SocketTimeoutException) {
                RepoImportActionResult(
                    ok = false,
                    message = text(R.string.module_upload_repo_import_timeout),
                    code = CLIENT_TIMEOUT_CODE,
                )
            } else {
                RepoImportActionResult(
                    ok = false,
                    message = text(R.string.module_upload_repo_import_network),
                )
            }
        }
    }

    private fun readRepoImportActionResult(response: Response): RepoImportActionResult {
        val body = runCatching { response.body.string() }.getOrNull().orEmpty()
        val json = runCatching { JSONObject(body) }.getOrNull()
        if (!response.isSuccessful || json == null || !json.optBoolean("ok", false)) {
            val serverError = json?.optString("error")?.takeIf { it.isNotBlank() }
                ?.take(MAX_ERROR_REASON_CHARS)
            val code = json?.optString("code")?.trim()?.takeIf { it.isNotEmpty() }
            return RepoImportActionResult(
                ok = false,
                code = code,
                message = repoImportErrorCopy(response.code, code, serverError),
            )
        }
        return RepoImportActionResult(
            ok = true,
            ticket = json.optString("ticket").takeIf { it.isNotBlank() },
            state = json.optString("state").takeIf { it.isNotBlank() },
            pr = json.optString("pr").takeIf { it.isNotBlank() },
        )
    }

    /**
     * 仓库导入失败码 → 本地化文案。先认本功能专属码（语义与本地投稿不同，例如会话失效
     * 要引导「核实身份（90 天）」而不是「重改酷安签名」），其余全部复用
     * [ContributionBatch.errorCopy] 的投稿错误映射（429 / 5xx / 403 / 413 / 400 / 网络）。
     *
     * internal：提交写请求的响应与提交后轮询到的 failed/error 终态共用同一套映射，
     * 避免 ViewModel 再抄一份码表。
     */
    internal fun repoImportErrorCopy(status: Int, code: String?, serverError: String?): ContributionText {
        val server = serverError?.takeIf { it.isNotBlank() }?.let { rawText(it) }
        val specific = when (code) {
            "session_required", "session_expired", "invalid_session", "session_invalid" ->
                text(R.string.module_upload_repo_import_need_session)
            "bad_repo_url", "invalid_repo_url" ->
                text(R.string.module_upload_repo_import_bad_url)
            "too_many_tickets", "ticket_rate_limited" ->
                text(R.string.module_upload_repo_import_too_many)
            "ticket_not_found", "ticket_expired" ->
                text(R.string.module_upload_repo_import_ticket_missing)
            "ticket_mismatch" ->
                text(R.string.module_upload_repo_import_ticket_mismatch)
            "ticket_submitted", "already_submitted", "ticket_consumed" ->
                text(R.string.module_upload_repo_import_ticket_submitted)
            "repo_import_disabled", "feature_disabled" ->
                text(R.string.module_upload_repo_import_disabled)
            "turnstile_required", "turnstile_failed" ->
                text(R.string.module_upload_turnstile_failed)
            "asset_required", "candidate_required", "choose_required" ->
                text(R.string.module_upload_repo_import_choose_required)
            "module_not_ready", "not_ready", "status_not_ready" ->
                text(R.string.module_upload_repo_import_not_ready)
            "rate_limited" -> text(R.string.module_upload_rate_limited)
            else -> null
        }
        if (specific != null) return specific
        // 与 /submit 同一套 HTTP/通用码映射；它在拿不到任何结论时会给兜底句。
        return ContributionBatch.errorCopy(status, code, serverError, null)
            ?: server
            ?: text(R.string.module_upload_repo_import_failed_generic)
    }

    /**
     * 批量查收录状态（`POST /check`）。
     *
     * 服务端一次最多 8 条（与 `maxModules` 同值），这里按 [CHECK_BATCH_MAX] 再切一道，
     * 防止调用方漏切时把整张表一把塞过去。任何一批失败都只是**这一批**没有结果，
     * 调用方按 [CheckAnswer.UNKNOWN] 处理——绝不猜成 [CheckStatus.NEW]。
     *
     * [uid] 是**投稿人自己的**酷安 UID（不是模块作者的）：服务端拿它算 `update_eligible`，
     * 回答「这一版更新权归不归这个人」。不带 uid 时服务端照常回 status，但
     * `update_eligible` 恒为 null（[UpdateEligibility.UNKNOWN]）——归属闸在这条路上就是空的。
     * 所以只要调用方知道 uid，就必须传：批量这条路正是「一键更新」走的那条
     * （网页端 `api.js` 的 `checkModulesBatch` 有同一条注释与同一个坑）。
     */
    suspend fun checkBatch(
        modules: List<Pair<String, Long>>,
        uid: String = "",
        /** 单批上限；调用方拿到服务端自报的 `maxModules` 时应当传进来。 */
        maxPerChunk: Int = CHECK_BATCH_MAX,
    ): Map<String, CheckAnswer> =
        withContext(Dispatchers.IO) {
            if (modules.isEmpty()) return@withContext emptyMap()

            // Task H：优先用 data/pub 静态快照在本地判定（索引 + ownership，与 Worker
            // classifyStatus/归属闸同口径）。静态索引不可用（evaluateChecks 返回 null）时
            // 整批回落旧的 POST /check；索引可用时，只有静态答不了归属的枚（owner 缺失、
            // 他人模块自带 updateJson 可能触发 git 自愈、ownership 快照不可用）才补 Worker，
            // 且远端答案权威覆盖本地暂定态。不带 uid 时零 ownership 请求、零 Worker。
            val local = runCatching { ModulePubData.evaluateChecks(modules, uid) }.getOrNull()
            if (local == null) {
                return@withContext checkBatchRemote(modules, uid, maxPerChunk)
            }
            val merged = LinkedHashMap<String, CheckAnswer>(local.answers)
            if (local.needsWorker.isNotEmpty()) {
                merged.putAll(checkBatchRemote(local.needsWorker, uid, maxPerChunk))
            }
            merged
        }

    private suspend fun checkBatchRemote(
        modules: List<Pair<String, Long>>,
        uid: String,
        maxPerChunk: Int = CHECK_BATCH_MAX,
    ): Map<String, CheckAnswer> {
        if (modules.isEmpty()) return emptyMap()
        val batch = maxPerChunk.coerceIn(1, CHECK_BATCH_MAX)
        val out = LinkedHashMap<String, CheckAnswer>()
        for (chunk in modules.chunked(batch)) {
            out.putAll(checkBatchChunk(chunk, uid))
        }
        return out
    }

    private suspend fun checkBatchChunk(
        modules: List<Pair<String, Long>>,
        uid: String,
    ): Map<String, CheckAnswer> {
        val who = uid.trim()
        val arr = JSONArray()
        for ((id, versionCode) in modules) {
            val row = JSONObject().put("id", id).put("versionCode", versionCode)
            // 空 uid 不下发这个键，而不是下发一个空串：服务端把空串当「没给」，
            // 但让请求体里明明白白写着 `uid:""` 会诱使下一个人以为「已经带上了」。
            if (who.isNotEmpty()) row.put("uid", who)
            arr.put(row)
        }
        val payload = JSONObject().put("modules", arr).toString()
        val url = BASE_URL.trimEnd('/') + "/check"
        val call = runCatching {
            client().newCall(
                Request.Builder().url(url).post(payload.toRequestBody(JSON_MEDIA_TYPE)).build()
            )
        }.getOrNull() ?: return emptyMap()
        return try {
            withTimeout(QUERY_TIMEOUT_MS) { execute(call, QUERY_TIMEOUT_MS) }.use { response ->
                if (!response.isSuccessful) return emptyMap()
                val text = runCatching { response.body.string() }.getOrNull() ?: return emptyMap()
                val json = runCatching { JSONObject(text) }.getOrNull() ?: return emptyMap()
                // 防御：应答按 id 建 Map，同一 id 出现多条时「后写」会静默覆盖「前写」。
                // 同一 chunk 内 id 当前保证唯一；仍按「与本次请求该 id 的 versionCode 匹配者
                // 优先」收口，见 parseCheckResults。
                val requested = LinkedHashMap<String, Long>()
                for ((id, versionCode) in modules) requested.putIfAbsent(id, versionCode)
                parseCheckResults(json, requested)
            }
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) emptyMap() else throw e
        } catch (e: Throwable) {
            emptyMap()
        }
    }

    /**
     * 解析 `POST /check` 应答里的 `results[]`（纯函数，便于 JVM 单测）。
     *
     * 应答按 id 建 Map；同一 id 出现多条时「后写」会静默覆盖「前写」。当前调用方保证同一
     * chunk 内 id 唯一，这里仍按「应答行 versionCode 与请求该 id 的 versionCode 匹配者优先」
     * 收口：匹配上的那条最后落位；一条都匹配不上才维持旧行为（保留最后一条）。
     *
     * 注意 Worker POST /check 回的是 snake_case `version_code`（见 worker index.ts 的 results
     * 组装）；旧实现只读驼峰 `versionCode`，这个防御性匹配曾恒不命中，所以先读权威字段再回退
     * 驼峰；数字与数字字符串都接受。
     */
    internal fun parseCheckResults(
        json: JSONObject,
        requested: Map<String, Long>,
    ): Map<String, CheckAnswer> {
        val results = json.optJSONArray("results") ?: return emptyMap()
        val out = LinkedHashMap<String, CheckAnswer>()
        val matched = LinkedHashMap<String, CheckAnswer>()
        for (i in 0 until results.length()) {
            val row = results.optJSONObject(i) ?: continue
            val id = row.optString("id").trim()
            if (id.isEmpty()) continue
            val name = row.optString("status").trim().lowercase(Locale.ROOT)
            val answer = CheckAnswer(
                status = STATUS_BY_NAME[name] ?: CheckStatus.UNKNOWN,
                eligibility = CheckAnswer.parseEligibility(row),
                reason = row.optString("reason").trim(),
            )
            out[id] = answer
            val rowVc = row.opt("version_code") ?: row.opt("versionCode")
            val rowVersionCode = when (rowVc) {
                is Number -> rowVc.toLong()
                is String -> rowVc.trim().toLongOrNull()
                else -> null
            }
            if (requested[id] != null && rowVersionCode == requested[id]) {
                matched[id] = answer
            }
        }
        matched.forEach { (id, answer) -> out[id] = answer }
        return out
    }

    /**
     * 一次批量提交。
     *
     * 形状：`manifest` 是**第一个** part，随后是共享字段（uploader / coolapkUid /
     * pledge / nonce），最后按 manifest 顺序追加 N 个 `name="zip"`。
     * 令牌走 header `cf-turnstile-response`（Worker 优先读 header，能在解析 body 前挡掉）。
     *
     * 任何失败都返回 `ok=false` 且带一句可显示的原因，不抛异常；超时交给调用方
     * 的 `withTimeout` 捕获（与旧 [submitModule] 同一条约定）。
     */
    suspend fun submitBatch(
        modules: List<BatchZip>,
        uid: String,
        nickname: String,
        nonce: String,
        turnstileToken: String?,
        limits: BatchLimits?,
        sessionToken: String? = null,
        /**
         * 字节进度回调：累计已传字节 / 整批总字节。多路复用一次 multipart，回调在写盘线程上
         * 触发；不传则不计数（旧调用路径）。
         */
        onProgress: ((bytesSent: Long, totalBytes: Long) -> Unit)? = null,
    ): BatchSubmitResult {
        val safeUid = uid.trim()
        val safeNickname = nickname.trim()
        val safeNonce = nonce.trim()
        // 令牌只在形状对时才发出去：形状不对的一串服务端会当没带（回落签名路），
        // 白白让用户以为「我已经验证过了」，而界面那一侧已经按令牌把签名格收起来了。
        val safeSession = sessionToken?.trim()?.takeIf { SESSION_TOKEN_RE.matches(it) }.orEmpty()
        if (!isValidUid(safeUid)) {
            return BatchSubmitResult(false, null, emptyList(), text(R.string.module_upload_uid_invalid))
        }
        if (safeNickname.isEmpty()) {
            return BatchSubmitResult(false, null, emptyList(), text(R.string.module_upload_uid_unverified_no_name))
        }
        // 带令牌时 nonce 可以不在形状内：服务端同一处判据是
        // `if (!PROOF_NONCE_RE.test(nonce) && sessionToken === '')` —— 令牌这条路不比对签名，
        // 也就没有 nonce 可比。空串仍然要过形状（那是签名路的判据）。
        if (safeSession.isEmpty() && !PROOF_NONCE_RE.matches(safeNonce)) {
            return BatchSubmitResult(false, null, emptyList(), text(R.string.module_upload_nonce_invalid))
        }
        // 本地四闸与形状检查只留一份实现：界面上的 canSubmit 只是提前拦，
        // 真正发请求前再用同一条规则核对一次（文件可能在这期间被删/被改）。
        // 拼 multipart 本身不读文件字节（`asRequestBody` 是惰性的，真正读盘发生在
        // call.execute()）；唯一的 stat 在 buildBatchBody 里的 localRejection，
        // 而整个发送过程本来就在下面那个 withContext(Dispatchers.IO) 内。
        val totalBytes = modules.sumOf { it.file.length() }
        var sentBytes = 0L
        // 每写完一枚 zip 累计进 sentBytes；回调把整批进度报给界面。
        val body = buildBatchBody(modules, safeNickname, safeUid, safeNonce, safeSession) { read ->
            sentBytes += read
            onProgress?.invoke(sentBytes, totalBytes)
        }
        val url = BASE_URL.trimEnd('/') + "/submit"
        val builder = Request.Builder().url(url).post(body)
        val token = turnstileToken?.trim().orEmpty()
        if (token.isNotEmpty()) builder.header(TURNSTILE_HEADER, token)
        // 必须在 IO 上跑：调用方是 viewModelScope（主线程），
        // `call.execute()` 在主线程会直接 NetworkOnMainThreadException。
        return withContext(Dispatchers.IO) {
            ContributionBatch.localRejection(modules, limits)?.let { reason ->
                return@withContext BatchSubmitResult(false, null, emptyList(), reason)
            }
            val call = runCatching {
                // 专门给上传造一个客户端：共享客户端没设 read/write 超时，OkHttp 的默认值是
                // 10 秒——而服务端要先核 Turnstile、再建 PR，慢一点就超过 10 秒。调用级
                // `call.timeout` 只兜总时长，管不住单次读等待，于是客户端先报超时、服务端
                // 却已经把 PR 建好、把这串口令用掉了，用户重发必吃 proof_used。
                //
                // 同时关掉 retryOnConnectionFailure：请求体是文件（不是 one-shot），
                // 连接层失败时 OkHttp 默认会把整包重发一遍，而 /submit 不是幂等的。
                client().newBuilder()
                    .readTimeout(BATCH_SUBMIT_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
                    .writeTimeout(BATCH_SUBMIT_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
                    .retryOnConnectionFailure(false)
                    .build()
                    .newCall(builder.build())
            }.getOrNull()
                ?: return@withContext BatchSubmitResult(false, null, emptyList(), text(R.string.module_upload_request_failed))
            try {
                withTimeout(BATCH_SUBMIT_TIMEOUT_MS) {
                    // 不再用阻塞的 execute()：协程取消（离开路由、取消提交）要能真的
                    // 掐断 socket，否则 onCleared 一边删上传文件、请求一边还在读它。
                    awaitResponse(call, BATCH_SUBMIT_TIMEOUT_MS)
                }.use { response -> readBatchSubmitResult(response, limits) }
            } catch (e: TimeoutCancellationException) {
                // 内层超时不是「调用方取消」：这里把它收成一句可显示的失败，
                // 让界面能复位 submitting，而不是把整次提交挂住。
                // 文案由界面按 locale 取（[CLIENT_TIMEOUT_CODE]），这里不写死中文。
                BatchSubmitResult(
                    false,
                    null,
                    emptyList(),
                    message = ContributionText.empty,
                    code = CLIENT_TIMEOUT_CODE,
                )
            } catch (e: CancellationException) {
                // 调用方取消（界面关了）照常往外传。
                throw e
            } catch (e: Throwable) {
                // OkHttp 的 call timeout 通常先于协程超时触发，抛的是
                // InterruptedIOException("timeout")——别把它报成「网络不可用」。
                if (e is InterruptedIOException) {
                    BatchSubmitResult(
                        false,
                        null,
                        emptyList(),
                        message = ContributionText.empty,
                        code = CLIENT_TIMEOUT_CODE,
                    )
                } else {
                    BatchSubmitResult(false, null, emptyList(), describeUpload(e))
                }
            }
        }
    }

    /**
     * 批量 multipart。公开成 internal 只为让单测能直接盯住「manifest 是第一个 part」
     * 与 zip 的顺序——这两件事写错，服务端会回 `manifest_late` / `batch_incomplete`，
     * 而界面上只会看到一次没有原因的长上传失败。
     */
    internal fun buildBatchBody(
        modules: List<BatchZip>,
        uploader: String,
        uid: String,
        nonce: String,
        sessionToken: String = "",
        /** 每写完一枚的一块就上报字节数；默认不计数。 */
        onBytes: (Long) -> Unit = {},
    ): MultipartBody = MultipartBody.Builder()
        .setType(MultipartBody.FORM)
        .addFormDataPart("manifest", ContributionBatch.buildManifestJson(modules))
        .addFormDataPart("uploader", uploader)
        .addFormDataPart("coolapkUid", uid)
        .addFormDataPart("pledge", PLEDGE_VERSION)
        .addFormDataPart("nonce", nonce)
        // 令牌恒发一个 part（空串也要发）：服务端读的是 `fields.session`，
        // 「字段不在」与「字段是空串」在它那里是同一件事，但少发一个 part 会让
        // multipart 的形状随登录状态变化 —— 契约上共享字段恒在顶层更省事。
        .addFormDataPart("session", sessionToken)
        .apply {
            for (module in modules) {
                addFormDataPart(
                    "zip",
                    // 三级 fallback，顺序不能换：
                    // 1. 调用方算好的 `{id}-{versionCode}.zip` —— staging 里那份文件叫
                    //    upload-xxxxxxxx.zip（随机临时名），拿它当资产名会让索引里全是随机串；
                    // 2. 真实文件名 —— 不传 fileName 的旧调用点仍按老规矩走；
                    // 3. 再兜一层 `{id}-{versionCode}.zip` —— 连文件名都没有时的最后一档。
                    module.fileName.ifBlank {
                        module.file.name.ifBlank {
                            "${module.meta.id}-${module.meta.versionCode}.zip"
                        }
                    },
                    CountingFileRequestBody(module.file, ZIP_MEDIA_TYPE, onBytes),
                )
            }
        }
        .build()

    private fun readBatchSubmitResult(response: Response, limits: BatchLimits?): BatchSubmitResult {
        val text = runCatching { response.body.string() }.getOrNull().orEmpty()
        val json = runCatching { JSONObject(text) }.getOrNull()
        if (!response.isSuccessful) {
            val serverError = json?.optString("error")?.takeIf { it.isNotBlank() }
                ?.take(MAX_ERROR_REASON_CHARS)
            val code = json?.optString("code")?.trim()?.takeIf { it.isNotEmpty() }
            return BatchSubmitResult(
                false,
                null,
                emptyList(),
                ContributionBatch.errorCopy(response.code, code, serverError, limits)
                    ?: ContributionText.empty,
                code,
            )
        }
        if (json == null) {
            return BatchSubmitResult(false, null, emptyList(), text(R.string.module_upload_bad_json))
        }
        if (!json.optBoolean("ok", false)) {
            val serverError = json.optString("error").takeIf { it.isNotBlank() }
                ?.take(MAX_ERROR_REASON_CHARS)
            val code = json.optString("code").trim().takeIf { it.isNotEmpty() }
            return BatchSubmitResult(
                false,
                null,
                emptyList(),
                ContributionBatch.errorCopy(response.code, code, serverError, limits)
                    ?: ContributionText.empty,
                code,
            )
        }
        val submitted = mutableListOf<SubmittedModule>()
        val items = mutableListOf<BatchItemResult>()
        val arr = json.optJSONArray("modules")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val row = arr.optJSONObject(i) ?: continue
                val id = row.optString("id").trim()
                val name = row.optString("name").trim().ifBlank { id }
                val versionCode = row.optLong("versionCode")
                submitted += SubmittedModule(
                    id = id,
                    versionCode = versionCode,
                    sha256 = row.optString("sha256"),
                    assetName = row.optString("assetName"),
                )
                // 逐枚成败：服务端行里带 `ok` 就以它为准；没带时退到 `status` 文案判断。
                // 失败原因走既有错误分类映射（[ContributionBatch.errorCopy]），不直出英文原文。
                val status = row.optString("status").trim().lowercase(Locale.ROOT)
                val itemFailed = when {
                    row.has("ok") -> !row.optBoolean("ok")
                    status == "failed" || status == "error" || status == "rejected" -> true
                    else -> false
                }
                val reason = if (!itemFailed) {
                    ContributionText.empty
                } else {
                    val itemCode = row.optString("code").trim().takeIf { it.isNotEmpty() }
                    val serverReason = row.optString("reason").takeIf { it.isNotBlank() }
                        ?: row.optString("error").takeIf { it.isNotBlank() }
                    ContributionBatch.errorCopy(200, itemCode, serverReason, limits) ?: ContributionText.empty
                }
                items += BatchItemResult(id, name, versionCode, success = !itemFailed, reason)
            }
        }
        return BatchSubmitResult(
            ok = true,
            prUrl = json.optString("pr").takeIf { it.isNotBlank() },
            modules = submitted,
            items = items,
            message = ContributionText.empty,
            session = readSessionGrant(json.optJSONObject("session")),
        )
    }

    /**
     * 应答里的 `session` 三态：没有键 / 是 null ⇒ `null`（没签）；
     * 有键且形状合法 ⇒ [SessionGrant]；有键但形状不对 ⇒ 也回 `null`。
     *
     * 「形状不对就当没签」是故意的：脏数据不能顶掉本地那张好令牌。
     * 服务端那一侧 `expiresAt` 是毫秒时间戳；不是正数就当没签。
     */
    private fun readSessionGrant(json: JSONObject?): SessionGrant? {
        if (json == null) return null
        val token = json.optString("token").trim()
        val expiresAt = json.optLong("expiresAt", 0L)
        if (!SESSION_TOKEN_RE.matches(token) || expiresAt <= 0L) return null
        val level = if (json.has("level") && !json.isNull("level")) json.optInt("level", -1) else -1
        return SessionGrant(token = token, expiresAt = expiresAt, level = level)
    }

    private fun describeUpload(error: Throwable): ContributionText = when (error) {
        // OkHttp 的 `call.timeout` 到点抛的是 InterruptedIOException("timeout")，
        // 不是 SocketTimeoutException；先认父类，别把超时误报成「网络不可用」。
        is InterruptedIOException -> text(R.string.module_upload_submit_timeout)
        is IOException -> text(R.string.module_upload_network_failed)
        else -> error.message?.takeIf { it.isNotBlank() }?.let { rawText(it) }
            ?: text(R.string.module_upload_failed)
    }

    /**
     * 问服务端"这个酷安 UID 是谁"。
     *
     * 任何失败都返回一个**不放行**的结果（[CoolapkUidLookup.Unavailable] 等），不抛异常：
     * 调用点在输入框的防抖回调里，抛出去就是一次崩溃或一次没人处理的静默失败。
     *
     * 形状不合法的 UID 不打网络请求（[isValidUid] 先挡），直接 [CoolapkUidLookup.NotFound] 之外
     * 的结果由调用方按"没输入"处理——这里返回 [CoolapkUidLookup.Unavailable] 只为给一个确定取值，
     * 界面上不会走到（未通过形状校验时界面显示的是"还没填"）。
     */
    suspend fun lookupCoolapkUser(uid: String): CoolapkUidLookup {
        val safeUid = uid.trim()
        if (!isValidUid(safeUid)) return CoolapkUidLookup.Unavailable
        val url = userUrl(safeUid)
        return withContext(Dispatchers.IO) {
            // 昵称/头像 24 小时内没变过：核实成功后落盘，之后同一 UID 直接复用，
            // 不再为了「确认还是同一个人」每次都打一次 /user。只缓存 Verified：
            // NotFound / Unavailable / SelfReported 都不落盘，避免把一次风控或查无此人固化一天。
            ModuleUploadPrefs.readUidLookup(safeUid)?.let { (nickname, avatar) ->
                return@withContext CoolapkUidLookup.Verified(nickname, avatar)
            }
            val call = runCatching { client().newCall(Request.Builder().url(url).get().build()) }
                .getOrNull() ?: return@withContext CoolapkUidLookup.Unavailable
            try {
                val lookup = withTimeout(QUERY_TIMEOUT_MS) { execute(call, QUERY_TIMEOUT_MS) }.use { response -> readUidLookup(response) }
                if (lookup is CoolapkUidLookup.Verified) {
                    ModuleUploadPrefs.writeUidLookup(safeUid, lookup.nickname, lookup.avatar)
                }
                lookup
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) CoolapkUidLookup.Unavailable else throw e
            } catch (e: Throwable) {
                CoolapkUidLookup.Unavailable
            }
        }
    }

    /**
     * 提交一个模块 zip。
     *
     * 任何失败都返回 `ok=false` 且带人类可读的 [SubmitResult.message]，不抛异常。
     *
     * [zip] 会被流式上传（不整体读进内存）；[meta] 为 null 时退化为"读不出模块信息"，
     * 直接失败，不让一条残缺条目进仓库。
     *
     * 身份两个字段一起发：`uploader` 是酷安反查出来的昵称（索引里公开展示），
     * `coolapkUid` 是投稿人自己填的 UID（审核与追责用）。**服务端把 `coolapkUid`
     * 定为必收字段**，缺失或不是 4~12 位数字一律 400 —— 这一侧先挡一道，
     * 免得用户白等一次上传。
     * [nonce] 是所有权口令的随机部分。[displayedZipSha256] 是对话框展示（并绑进口令）的那份
     * 整包哈希：这里对磁盘上的文件**重新实算**一遍并与它对比——只为本地把话说清楚，
     * **这不是新增的校验闸**，服务端拿到字节后自己会算（⑤-c 拒声明值与实算值不一致的条目，
     * 所有权前缀也用实算值），对不上一律拒绝；本地对比只是让用户少上传一个注定 403 的包、
     * 并看到一句和「你复制的口令」对得上的原因。
     */
    suspend fun submitModule(
        zip: File,
        meta: ModulePropInfo?,
        source: String,
        uid: String,
        nickname: String,
        nonce: String,
        displayedZipSha256: String? = null,
        sessionToken: String = "",
        repoUrl: String = "",
        authorCoolapkUrl: String = "",
        authorGithubUrl: String = "",
        turnstileToken: String = "",
    ): SubmitResult {
        val resolved = meta ?: return failure(text(R.string.module_upload_prop_unreadable))
        val safeSource = source.trim()
        val safeUid = uid.trim()
        val safeNickname = nickname.trim()
        if (safeSource.isEmpty()) return failure(text(R.string.module_upload_origin_missing))
        if (!isValidUid(safeUid)) return failure(text(R.string.module_upload_uid_invalid))
        if (safeNickname.isEmpty()) return failure(text(R.string.module_upload_uid_unverified_no_name))

        // isFile 必须在哈希之前查：对不存在/是目录的路径做哈希只会得到一句
        // 「读取模块文件失败」，把「文件没了」误报成「读不动」，用户不知道去哪找原因。
        if (!zip.isFile) return failure(text(R.string.module_upload_zip_missing))

        val sha256 = ModuleProp.zipSha256(zip)
            ?: return failure(text(R.string.module_upload_zip_read_failed))

        if (!displayedZipSha256.isNullOrEmpty() && displayedZipSha256 != sha256) {
            return failure(text(R.string.module_upload_zip_changed))
        }

        // 令牌只在形状对时才发出去：形状不对的一串服务端会当没带（回落签名路）。
        // 与 submitBatch 的 safeSession 同一条判据；空串也要照发（见下面的 session part）。
        val safeSession = sessionToken.trim().takeIf { SESSION_TOKEN_RE.matches(it) }.orEmpty()
        // 可选出处字段：形状不合法/空串一律不发（Worker 把缺省与空串同视为「未提供」），
        // 归一化口径与索引解析侧一致。
        val safeRepoUrl = GitHubRepoAddress.normalize(repoUrl) ?: ""
        val safeAuthorCoolapk = AuthorLinks.normalizeCoolapk(authorCoolapkUrl) ?: ""
        val safeAuthorGithub = AuthorLinks.normalizeGithub(authorGithubUrl) ?: ""
        val safeTurnstile = turnstileToken.trim()
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("id", resolved.id)
            .addFormDataPart("name", resolved.name)
            .addFormDataPart("version", resolved.version)
            .addFormDataPart("versionCode", resolved.versionCode.toString())
            .addFormDataPart("author", resolved.author)
            .addFormDataPart("description", resolved.description)
            .addFormDataPart("source", safeSource)
            .addFormDataPart("uploader", safeNickname)
            .addFormDataPart("coolapkUid", safeUid)
            .addFormDataPart("sha256", sha256)
            .addFormDataPart("pledge", PLEDGE_VERSION)
            .addFormDataPart("nonce", nonce)
            .apply {
                if (safeRepoUrl.isNotEmpty()) addFormDataPart("repoUrl", safeRepoUrl)
                if (safeAuthorCoolapk.isNotEmpty()) addFormDataPart("authorCoolapkUrl", safeAuthorCoolapk)
                if (safeAuthorGithub.isNotEmpty()) addFormDataPart("authorGithubUrl", safeAuthorGithub)
                if (safeTurnstile.isNotEmpty()) addFormDataPart("turnstile", safeTurnstile)
            }
            // 令牌恒发一个 part（空串也要发）：与 buildBatchBody 同一条契约——服务端读
            // `fields.session`，「字段不在」与「字段是空串」在它那里是同一件事；
            // 会话路（verifyOwnership）认这个字段，不在这里发就永远走签名路。
            .addFormDataPart("session", safeSession)
            .addFormDataPart(
                "zip",
                zip.name.ifBlank { "${resolved.id}-${resolved.versionCode}.zip" },
                zip.asRequestBody(ZIP_MEDIA_TYPE),
            )
            .build()

        val url = BASE_URL.trimEnd('/') + "/submit"
        return withContext(Dispatchers.IO) {
            val call = runCatching {
                // 与批量路径同一条闸：multipart 非幂等，连接层失败不许框架自动重发。
                nonRetryClient(SUBMIT_TIMEOUT_MS).newCall(
                    Request.Builder().url(url).post(body).build()
                )
            }.getOrNull() ?: return@withContext failure(text(R.string.module_upload_request_failed))
            try {
                withTimeout(SUBMIT_TIMEOUT_MS) { execute(call, SUBMIT_TIMEOUT_MS) }.use { response -> readSubmitResult(response) }
            } catch (e: CancellationException) {
                // 调用方取消（界面关了）不是失败，照常往外传。
                throw e
            } catch (e: Throwable) {
                failure(describe(e))
            }
        }
    }

    /** 客户端可以被换掉（单测里就是），生产路径用应用里那一份。 */
    private fun client(): OkHttpClient =
        runCatching { ksuApp.okhttpClient }.getOrElse { OkHttpClient() }

    /**
     * 给「非幂等」的写请求造专用客户端：关掉连接失败自动重试。
     *
     * 共享客户端沿用 OkHttp 默认的 `retryOnConnectionFailure(true)`：连接层失败时框架会把
     * 请求体重发一遍。`/submit` 的 multipart 不是 one-shot，重发可能在服务端生成重复条目
     * （与批量路径同一道闸，见 [submitBatch]）；`/session/issue` 同样是落库动作，重试会多签
     * 一张会话。读类请求（`/session/check`）保持默认；`/session/revoke` 服务端承诺幂等，
     * 连接抖动时重试反而能把吊销办掉，也不动这道开关。
     */
    private fun nonRetryClient(timeoutMs: Long): OkHttpClient =
        client().newBuilder()
            .readTimeout(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
            .writeTimeout(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .build()

    /**
     * 问服务端「这张长期令牌还在不在」，并拿回它绑的那份身份。
     *
     * 服务端承诺**恒 HTTP 200**（`{ok:true, uid, nickname, avatar, level, expiresAt}` 或
     * `{ok:false, error}`）：一个「查自己的令牌还在不在」的请求回 401 只会让界面弹
     * 「登录已过期」，而真正的语义是「这张失效了，去重新验证一次」。
     *
     * 返回值是 [SessionCheck] 三态，**不抛异常**：调用点在界面初始化里，抛出去就是一次崩溃。
     * 「服务端说失效」（[SessionCheck.Invalid]）与「这一趟没问出来」
     * （[SessionCheck.Unavailable]）必须分开 —— 前者要抹掉本地那份、请用户重新验证，
     * 后者什么都不许改。旧实现把两者压成同一个 null，就是这一处 P0。
     */
    suspend fun checkSession(token: String): SessionCheck {
        val safeToken = token.trim()
        // 形状不对的一串不发出去：它永远不可能有效，问一次只会把服务端变成一个
        // 「猜中即证实」的探测器。本地这串已经坏了，按「明确失效」处理。
        if (!SESSION_TOKEN_RE.matches(safeToken)) return SessionCheck.Invalid
        val body = JSONObject().put("token", safeToken).toString().toRequestBody(JSON_MEDIA_TYPE)
        val url = BASE_URL.trimEnd('/') + "/session/check"
        return withContext(Dispatchers.IO) {
            val call = runCatching {
                client().newCall(Request.Builder().url(url).post(body).build())
            }.getOrNull() ?: return@withContext SessionCheck.Unavailable
            try {
                withTimeout(QUERY_TIMEOUT_MS) { execute(call, QUERY_TIMEOUT_MS) }.use { response ->
                    readSessionCheck(response, safeToken)
                }
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) SessionCheck.Unavailable else throw e
            } catch (e: Throwable) {
                SessionCheck.Unavailable
            }
        }
    }

    /**
     * 吊销服务端那一张令牌（「退出验证」用）。返回**是否已确认吊销**。
     *
     * 服务端是幂等的：形状不对、压根没有这张、已经吊销过 —— 全都回 ok，所以这个端点
     * 不会变成一个「猜中即证实」的探测器。也正因为「一律 200」，这里的返回值不能只看
     * 状态码：限流命中时服务端同样回 ok（它不想让网页端把 429 读成「令牌坏了」并清掉
     * 本地那份凭据），但那一趟**没有真的删**，它会多带一个 skipped 标记。把这种情形认成
     * 成功，就等于把一条还活着的令牌从待吊销队列里划掉 —— 这正是调用点需要区分的东西。
     *
     * 形状不对的令牌直接算「已办完」：服务端本来就不会有它，记进待吊销队列反而会留下
     * 一条永远吊销不掉的条目。
     */
    suspend fun revokeSession(token: String): Boolean {
        val safeToken = token.trim()
        if (!SESSION_TOKEN_RE.matches(safeToken)) return true
        val body = JSONObject().put("token", safeToken).toString().toRequestBody(JSON_MEDIA_TYPE)
        val url = BASE_URL.trimEnd('/') + "/session/revoke"
        return withContext(Dispatchers.IO) {
            val call = runCatching {
                client().newCall(Request.Builder().url(url).post(body).build())
            }.getOrNull() ?: return@withContext false
            runCatching {
                withTimeout(QUERY_TIMEOUT_MS) { execute(call, QUERY_TIMEOUT_MS) }.use { response ->
                    val text = response.body.string()
                    if (!response.isSuccessful) return@withContext false
                    val skipped = runCatching { JSONObject(text).optString("skipped") }.getOrDefault("")
                    skipped.isEmpty()
                }
            }.getOrDefault(false)
        }
    }

    /**
     * 用一次酷安签名核验，换一张九十天的长期令牌（「先把身份验证好，之后上传不再改签名」）。
     *
     * 签名里放的是**哈希承诺**而不是口令：客户端本地随机一串 [secret]（只存这台设备、
     * 永不上传），把它算成 `sha256("sukisu-identity-v2:" + secret)` 的前 24 位交给用户抄进
     * 酷安签名。核验时这里只发 [secret]，服务端自己重算承诺串、再比对 bio —— 所以：
     *
     * - 看见签名的人只拿到承诺串，反推 secret 要做 sha256 的原像攻击，抄不走；
     * - 不再需要挑一枚包当锚点（旧口令必须绑死一套具体的包，是因为它直接公开在签名里）；
     * - 同一串可以反复换令牌（= 续期），服务端不必为此记 nonce。
     *
     * 成功之后服务端写下九十天的 `session:<sha256(token)>`；应答里连同 `identity` 一起
     * 回抄一份身份，界面拿它显示昵称头像，不必再为了一行字多查一次 `/user`。
     *
     * 失败不抛异常（调用点在界面里，抛出去就是一次崩溃），一律走 [IssueOutcome]。
     */
    suspend fun issueIdentitySession(
        coolapkUid: String,
        secret: String,
        pledge: String = PLEDGE_VERSION,
        /**
         * 签发模式；null 走投稿链路（服务端按承诺串核对签名），"comment" 走评论区
         * 低门槛链路（不核对签名、等级门槛放宽，签出只够点赞评论的令牌）。
         */
        mode: String? = null,
    ): IssueOutcome {
        val uid = coolapkUid.trim()
        val safeSecret = secret.trim()
        // 形状不对的请求不发出去：服务端同样会 400，先在本地说清楚是哪一项不对。
        if (!isValidUid(uid)) {
            return IssueOutcome(message = text(R.string.module_upload_uid_invalid), code = "identity_required")
        }
        if (!IDENTITY_SECRET_RE.matches(safeSecret)) {
            return IssueOutcome(message = text(R.string.module_upload_proof_not_ready), code = "identity_required")
        }
        val payload = JSONObject()
            .put("coolapkUid", uid)
            .put("secret", safeSecret)
            .put("pledge", pledge)
            // 模式是可选项：投稿链路不发送（服务端按默认处理），评论链路才带上。
            .apply { if (mode != null) put("mode", mode) }
            .toString()
            .toRequestBody(JSON_MEDIA_TYPE)
        val url = BASE_URL.trimEnd('/') + "/session/issue"
        return withContext(Dispatchers.IO) {
            val call = runCatching {
                // 签发是落库动作：连接层失败不自动重发，避免同一承诺串被签出多张会话。
                nonRetryClient(SUBMIT_TIMEOUT_MS).newCall(
                    Request.Builder().url(url).post(payload).build()
                )
            }.getOrNull() ?: return@withContext IssueOutcome(
                message = text(R.string.module_upload_verify_network_failed),
            )
            try {
                withTimeout(SUBMIT_TIMEOUT_MS) { execute(call, SUBMIT_TIMEOUT_MS) }.use { response ->
                    readIssueOutcome(response)
                }
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    IssueOutcome(message = text(R.string.module_upload_verify_timeout))
                } else {
                    throw e
                }
            } catch (e: SocketTimeoutException) {
                IssueOutcome(message = text(R.string.module_upload_verify_timeout))
            } catch (e: InterruptedIOException) {
                // 连接被重置、写一半断流：它也是 IOException 的子类，不单独分支就会落到
                // 下面那句「网络不可用」，用户明明连着网却被告知没网。
                IssueOutcome(message = text(R.string.module_upload_verify_interrupted))
            } catch (e: IOException) {
                IssueOutcome(message = text(R.string.module_upload_verify_network_failed))
            } catch (e: Throwable) {
                IssueOutcome(
                    message = e.message?.takeIf { it.isNotBlank() }?.let { rawText(it) }
                        ?: text(R.string.module_upload_verify_failed),
                )
            }
        }
    }

    /**
     * `/session/issue` 的应答解析。
     *
     * 成功时 `session` 与 `identity` 两个对象**都得在**：任何一个缺失或形状不对，都按「这一趟
     * 没换成」处理 —— 宁可让用户再点一次，也不要往本地写一份缺字段的令牌。
     */
    private fun readIssueOutcome(response: Response): IssueOutcome {
        val text = runCatching { response.body.string() }.getOrNull().orEmpty()
        val json = runCatching { JSONObject(text) }.getOrNull()
            ?: return IssueOutcome(message = text(R.string.module_upload_verify_bad_response))
        if (!json.optBoolean("ok", false)) {
            val serverError = json.optString("error").trim().takeIf { it.isNotEmpty() }
            return IssueOutcome(
                message = serverError?.let { rawText(it) }
                    ?: text(R.string.module_upload_verify_failed),
                code = json.optString("code").trim(),
            )
        }
        val grant = readSessionGrant(json.optJSONObject("session"))
            ?: return IssueOutcome(message = text(R.string.module_upload_verify_no_token))
        val info = readIdentityInfo(json.optJSONObject("identity"))
            ?: return IssueOutcome(message = text(R.string.module_upload_verify_no_identity))
        return IssueOutcome(ok = true, session = grant, identity = info)
    }

    /**
     * `identity` 的必填只有 uid 与昵称：没有昵称就没有可署名的东西；头像与等级可以缺席
     * （对方没设头像、或旧版服务端还没回抄等级）。
     */
    private fun readIdentityInfo(json: JSONObject?): IdentityInfo? {
        if (json == null) return null
        val uid = json.optString("uid").trim()
        val nickname = json.optString("nickname").trim()
        if (uid.isEmpty() || nickname.isEmpty()) return null
        val level = if (json.has("level") && !json.isNull("level")) json.optInt("level", -1) else -1
        return IdentityInfo(
            uid = uid,
            nickname = nickname,
            avatar = json.optString("avatar").trim(),
            level = level.takeIf { it >= 0 },
        )
    }

    /**
     * `/session/check` 的应答解析：三种出口，一种都不许省。
     *
     * - `{ok:false}` ⇒ [SessionCheck.Invalid]：服务端**明确**说这张失效了，界面该抹掉本地
     *   那份、请用户重新验证。这是唯一允许抹本地令牌的应答。
     * - 非 2xx / 不是 JSON / `ok:true` 但字段缺失 ⇒ [SessionCheck.Unavailable]：服务端承诺
     *   恒 200，走到这里说明部署版本不对或中间有劫持；字段缺失则是脏应答。两者都只能算
     *   「这一趟没问出来」，绝不能借它抹掉用户九十天的便利。
     * - 昵称为空 ⇒ 也按 [SessionCheck.Unavailable]：没有昵称就没有可署名的东西，
     *   这种令牌顶掉「改签名」那一步之后，提交只会回一句「拿不到署名」，
     *   用户完全看不出为什么（`canSubmit` 那条路只看 `uidVerified`）。
     */
    private fun readSessionCheck(response: Response, token: String): SessionCheck {
        if (!response.isSuccessful) return SessionCheck.Unavailable
        val text = runCatching { response.body.string() }.getOrNull()
            ?: return SessionCheck.Unavailable
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return SessionCheck.Unavailable
        if (!json.optBoolean("ok", false)) return SessionCheck.Invalid
        val uid = json.optString("uid").trim()
        val expiresAt = json.optLong("expiresAt", 0L)
        if (uid.isEmpty() || expiresAt <= 0L) return SessionCheck.Unavailable
        val nickname = json.optString("nickname").trim()
        if (nickname.isEmpty()) return SessionCheck.Unavailable
        val session = UploadSession(
            token = token,
            uid = uid,
            nickname = nickname,
            avatar = json.optString("avatar").trim(),
            expiresAt = expiresAt,
            level = if (json.has("level") && !json.isNull("level")) json.optInt("level", -1) else -1,
        )
        return if (session.wellFormed) SessionCheck.Valid(session) else SessionCheck.Unavailable
    }

    /**
     * 阻塞式执行；不能是 `suspend`，否则 [withTimeout] 打断不掉已经开始读响应的请求。
     *
     * 两层超时：OkHttp 的 [okhttp3.Call.timeout] 负责掐断 socket（连接上了但服务端不回话，
     * 只有协程超时的话，那个协程会被挂住直到 socket 自己超时，可能远超预算的那 20 秒）；
     * [withTimeout] 负责把 OkHttp 之外的等待（DNS、排队）也算进来。
     * 超时数值由调用方传入：查询与投稿的最坏后端耗时不是一个量级（见两个 *_TIMEOUT_MS 常量）。
     */
    private fun execute(call: okhttp3.Call, timeoutMs: Long): Response {
        runCatching { call.timeout().timeout(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS) }
        return call.execute()
    }

    /**
     * 异步执行一个请求，并且**可被协程取消**。
     *
     * 只有上传用这条路：`call.execute()` 是阻塞的，协程取消打断不了它，于是
     * 「离开路由」与「请求还在读上传文件」会同时发生（见 ViewModel.onCleared）。
     * 走 `enqueue` 之后，取消能真的 `call.cancel()` 掐断 socket。
     *
     * 取消之后回调可能仍会到（OkHttp 会把断开的请求报成 IOException）：靠
     * `isCancelled` 拦下，不往已经取消的 continuation 里 resume。
     */
    private suspend fun awaitResponse(call: Call, timeoutMs: Long): Response {
        runCatching { call.timeout().timeout(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS) }
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { runCatching { call.cancel() } }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isCancelled) return
                    continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    if (continuation.isCancelled) {
                        // 已经没人接了：把连接让回去，别让响应体挂在那里。
                        runCatching { response.close() }
                        return
                    }
                    continuation.resume(response)
                }
            })
        }
    }

    /**
     * `/check` 应答的完整解析：status + `update_eligible` + `reason`。
     *
     * 取代了原先「只读 status」的那一支：只读 status 会让归属闸永远是空的（三态恒 UNKNOWN），
     * 而 `/check` 一次就回了三格，分两趟读等于让调用方有机会只更新其中一格。
     */
    private fun readAnswer(response: Response): CheckAnswer {
        if (!response.isSuccessful) return CheckAnswer.UNKNOWN
        val body = runCatching { response.body.string() }.getOrNull() ?: return CheckAnswer.UNKNOWN
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return CheckAnswer.UNKNOWN
        val name = json.optString("status").trim().lowercase(Locale.ROOT)
        return CheckAnswer(
            status = STATUS_BY_NAME[name] ?: CheckStatus.UNKNOWN,
            eligibility = CheckAnswer.parseEligibility(json),
            reason = json.optString("reason").trim(),
        )
    }

    /**
     * `/user` 的应答解析。
     *
     * 四态与前端 `api.js` 的 `lookupCoolapkUser` 一一对应，但多一条**服务端契约**上的收口：
     * 非 2xx 一律按"没核实成"（[CoolapkUidLookup.Unavailable]）处理，而不是"没有核实能力"。
     * 服务端承诺任何情况都回 200，所以走到这里说明部署版本不对或中间有劫持 —— 那种时候
     * 只能当"这次没查成"，绝不能升格成 verified（那是"昵称与 UID 对应"的唯一凭据）。
     *
     * `verified` 还要求昵称非空：没有昵称就没有可署名的东西，退回 [CoolapkUidLookup.Unavailable]。
     */
    private fun readUidLookup(response: Response): CoolapkUidLookup {
        if (!response.isSuccessful) return CoolapkUidLookup.Unavailable
        val body = runCatching { response.body.string() }.getOrNull()
            ?: return CoolapkUidLookup.Unavailable
        val json = runCatching { JSONObject(body) }.getOrNull()
            ?: return CoolapkUidLookup.Unavailable
        return when (json.optString("status").trim().lowercase(Locale.ROOT)) {
            "verified" -> json.optString("nickname").trim()
                .takeIf { it.isNotEmpty() }
                ?.let { nickname ->
                    // 头像只在 http(s) 时才收（与 Worker 侧 `classifyCoolapkUser` 同一条）：
                    // 把 `javascript:` 之类塞进图片加载器没有任何好处。
                    val avatar = json.optString("avatar").trim()
                    CoolapkUidLookup.Verified(
                        nickname = nickname,
                        avatar = avatar.takeIf {
                            it.startsWith("http://", true) || it.startsWith("https://", true)
                        }.orEmpty(),
                    )
                }
                ?: CoolapkUidLookup.Unavailable

            "not_found" -> CoolapkUidLookup.NotFound
            "self_reported" -> CoolapkUidLookup.SelfReported
            else -> CoolapkUidLookup.Unavailable
        }
    }

    /**
     * 投稿结果的解析。
     *
     * 非 2xx 也**必须**把 body 里的 `error` 带出来：服务端所有拒绝都写在那儿，而且是 4xx 回的
     * （`rejectOwnership` → `{ok:false, error}` + 403、缺 pledge/nonce 形状不对 → 400）。
     * 只回一句"服务端返回 HTTP 403"的话，用户看到的是没有原因的失败，而
     * [com.sukisu.ultra.ui.component.ModuleContributionRules.proofWasAlreadyUsed]
     * 那条"只有口令已用过才重掷 nonce"的判定也永远拿不到依据——它会退化成"从不重掷"。
     * HTTP 码一起留在消息里：body 不是 JSON、或压根没有 error 时，那句话就是用户仅有的信息。
     * error 取前 [MAX_ERROR_REASON_CHARS] 个字：这一句会被原样渲染成一行错误提示，
     * 而中间的 Cloudflare 出错时回的是整页 HTML / 上游栈回显，不设上限就会撑出一屏网页。
     *
     * `code` 与 `error` 一起读：非 2xx（和 200+ok:false）的拒绝体里可能带机器可读失败码
     * （Worker 的 used-nonce 分支回 `code: 'proof_used'`）。它是 nonce 轮换判据的**首选**，
     * 中文文案只是兜底 —— 网页端 app.js 已改成码优先，App 不能再只靠 grep 文案。
     */
    private fun readSubmitResult(response: Response): SubmitResult {
        if (!response.isSuccessful) {
            val json = runCatching { response.body.string() }.getOrNull()
                ?.let { body -> runCatching { JSONObject(body) }.getOrNull() }
            val reason = json?.optString("error")
                ?.takeIf { it.isNotBlank() }
                ?.take(MAX_ERROR_REASON_CHARS)
            val machineCode = json?.optString("code")?.trim()?.takeIf { it.isNotEmpty() }
            val message = reason?.let { text(R.string.module_upload_submit_failed_reason, it, response.code) }
                ?: text(R.string.module_upload_submit_failed_http, response.code)
            return SubmitResult(false, null, message, machineCode)
        }
        val body = runCatching { response.body.string() }.getOrNull()
            ?: return SubmitResult(false, null, text(R.string.module_upload_no_response))
        val json = runCatching { JSONObject(body) }.getOrNull()
            ?: return SubmitResult(false, null, text(R.string.module_upload_bad_json))
        if (!json.optBoolean("ok", false)) {
            val reason = json.optString("error").takeIf { it.isNotBlank() }
            val machineCode = json.optString("code").trim().takeIf { it.isNotEmpty() }
            val message = reason?.let { rawText(it) } ?: text(R.string.module_upload_server_rejected)
            return SubmitResult(false, null, message, machineCode)
        }
        return SubmitResult(
            ok = true,
            prUrl = json.optString("pr").takeIf { it.isNotBlank() },
            message = text(R.string.module_upload_submit_success),
            session = readSessionGrant(json.optJSONObject("session")),
        )
    }

    /** 把失败原因说成人话，而不是把一个 IOException 的类名甩给用户。 */
    private fun describe(error: Throwable): ContributionText = when (error) {
        is kotlinx.coroutines.TimeoutCancellationException -> timeoutCopy()
        is SocketTimeoutException -> timeoutCopy()
        // 连接被重置、写一半断流这类都是 InterruptedIOException，而它是 IOException 的
        // 子类：不单独分支就会落到下面那句「网络不可用」，用户明明连着网却被告知没网。
        is java.io.InterruptedIOException -> text(R.string.module_upload_connection_lost)
        is IOException -> text(R.string.module_upload_network_failed)
        else -> error.message?.takeIf { it.isNotBlank() }?.let { rawText(it) }
            ?: text(R.string.module_upload_failed)
    }

    private fun timeoutCopy(): ContributionText =
        text(R.string.module_upload_submit_timeout_seconds, SUBMIT_TIMEOUT_MS / 1000)

    private fun failure(message: ContributionText): SubmitResult =
        SubmitResult(false, null, message)

    /**
     * 构造 URL 时的占位主机名。
     *
     * [okhttp3.HttpUrl.Builder] 只对 query 参数做转义，而 [BASE_URL] 是占位常量、
     * 连域名都可能是假的，所以借一个固定占位域名把查询串拼好，再换回真实 base。
     * 这样 `&`、`=`、`%` 这些查询串里的结构字符在 id 里一律被转义掉——
     * 否则 `id=x&versionCode=999` 这种 id 会多注入一个 versionCode 参数，
     * 把一个未收录（NEW）的模块查成已收录（RECORDED）。
     */
    private const val HOST = "placeholder.invalid"

    /**
     * `/check` 的完整 URL。
     *
     * 参数走 [okhttp3.HttpUrl.Builder.addQueryParameter]，由它负责转义：
     * `&`、`=`、`%`、`#` 在 id 里一律变成 `%26` 这类转义序列，拼不出第二个参数。
     * 公开出来是为了让单测能直接盯住拼出来的串——转义写错是静默的，
     * 看代码很难发现，但一个 `id=x&versionCode=999999` 就能把 NEW 查成 RECORDED。
     */
    fun checkUrl(id: String, versionCode: Long, uid: String = ""): String {
        val builder = okhttp3.HttpUrl.Builder()
            .scheme("https")
            .host(HOST)
            .addPathSegment("check")
            .addQueryParameter("id", id)
            .addQueryParameter("versionCode", versionCode.toString())
        // uid 与 id 走**同一个**转义器：它是用户手输/从签名里读来的自由文本，
        // 直接拼进查询串就能再注入一个参数，把「不是你的」查成「是你的」。
        // 空 uid 不下发这个键（服务端把空串当没给，但别让请求看起来像"带了"）。
        val who = uid.trim()
        if (who.isNotEmpty()) builder.addQueryParameter("uid", who)
        return builder.build()
            .toString()
            .replaceFirst("https://$HOST", BASE_URL.trimEnd('/'))
    }

    /**
     * id 白名单校验：**在**转义之前先挡一道。
     *
     * 光转义不够：转义只保证"参数不会被拆开"，但把 `a&versionCode=1` 这种 id 原样发给服务端，
     * 服务端拿它去比对索引、去建 `pending/<id>/` 路径，仍然是拿一个不该存在的 id 在做事。
     * 形状不合规的 id 一律按"查不出来"（[CheckStatus.UNKNOWN]）处理——
     * UNKNOWN 的语义就是"没问出来"，静默，绝不会被当成 NEW 去弹分享提示。
     */
    fun isValidId(id: String): Boolean =
        id.length in 1..MAX_ID_LENGTH && ID_PATTERN.matches(id)

    /**
     * 合法酷安 UID 的形状：4~12 位纯数字。
     *
     * 与 Worker 的 `COOLAPK_UID_RE`、网页端 `api.js` 的 `UID_RE` 是同一条约定 ——
     * 三处必须一致，否则会出现"App 认为合法、服务端 400 拒掉"的死角。
     * 形状不对时**不打网络请求**：那只会白耗一次配额，还必然得到一个查不到的结果。
     */
    fun isValidUid(uid: String): Boolean = UID_RE.matches(uid.trim())

    /**
     * `/user` 的完整 URL。
     *
     * 与 [checkUrl] 同一套写法（[okhttp3.HttpUrl.Builder] 负责转义）。UID 已经过
     * [isValidUid] 的纯数字白名单，这里再转一次只是为了让"拼 URL"这件事只有一个出口。
     */
    fun userUrl(uid: String): String =
        okhttp3.HttpUrl.Builder()
            .scheme("https")
            .host(HOST)
            .addPathSegment("user")
            .addQueryParameter("uid", uid)
            .build()
            .toString()
            .replaceFirst("https://$HOST", BASE_URL.trimEnd('/'))

    /**
     * 保留给调用方自检：地址配好没有。
     *
     * 判据只能是"还带着没替换的标记"，不能是"域名长什么样"——地址先是部署在
     * `*.workers.dev`、后来换成 `*.pages.dev`，两次都是真实地址；把域名形状当占位标志的话，
     * 真实地址会被判成占位，而 REPLACE-ME 这种假地址倒会被判成配好了。
     */
    fun isPlaceholder(): Boolean =
        BASE_URL.isBlank() ||
            BASE_URL.contains("REPLACE-ME") ||
            BASE_URL.toHttpUrlOrNull()?.host.isNullOrBlank()
}

/**
 * 包一层 [File] 的计数请求体：流式写盘，每块字节数上报给回调，供界面算真实上传进度。
 *
 * 与 OkHttp 自带的 `File.asRequestBody` 同一条流式路径：不把整包读进内存；区别只是
 * 经过 sink 的每一块都累计一次字节数。取消（协程被取消）时线程中断，下一块读入即抛
 * [IOException]，把 socket 收尾交给上层。
 */
private class CountingFileRequestBody(
    private val file: File,
    private val mediaType: MediaType?,
    private val onBytes: (Long) -> Unit,
) : RequestBody() {
    override fun contentType(): MediaType? = mediaType

    override fun contentLength(): Long = file.length()

    override fun writeTo(sink: BufferedSink) {
        val buffer = ByteArray(128 * 1024)
        RandomAccessFile(file, "r").use { source ->
            val total = file.length()
            var sent = 0L
            while (sent < total) {
                if (Thread.currentThread().isInterrupted) throw IOException("Upload interrupted")
                val read = source.read(buffer, 0, minOf(buffer.size.toLong(), total - sent).toInt())
                if (read <= 0) throw IOException("Unexpected end of upload file")
                sink.write(buffer, 0, read)
                sent += read
                onBytes(read.toLong())
            }
            sink.flush()
        }
    }
}
