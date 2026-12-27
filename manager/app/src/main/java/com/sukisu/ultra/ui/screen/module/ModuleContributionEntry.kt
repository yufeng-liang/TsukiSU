package com.sukisu.ultra.ui.screen.module

import com.sukisu.ultra.data.backup.StagingArea
import com.sukisu.ultra.data.model.Module
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.screen.upload.ModuleUploadCheckCache
import com.sukisu.ultra.ui.screen.upload.ModuleUploadPrefs
import com.sukisu.ultra.ui.util.CheckStatus
import com.sukisu.ultra.ui.util.CoolapkUidLookup
import com.sukisu.ultra.ui.util.ModuleContribution
import com.sukisu.ultra.ui.util.UpdateEligibility
import com.sukisu.ultra.ui.util.ModuleProp
import com.sukisu.ultra.ui.util.ModulePropInfo
import com.sukisu.ultra.ui.util.SessionGrant
import com.sukisu.ultra.ui.util.SubmitResult
import com.sukisu.ultra.ui.util.UploadSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 投稿入口的三件杂事：把已安装模块打包成 zip、查收录状态、以及真正的提交。
 *
 * 之所以要打包：投稿要传的是**模块文件本身**，而列表里的 [Module] 只是
 * `ksud module list` 报上来的一条元数据，/data/adb/modules 下没有现成的 zip。
 * 仓库里已经有一份"把已安装模块打成可被 ksud 直接安装的 zip"的实现
 * （[com.sukisu.ultra.data.backup.ZipModuleArchiver]，备份功能天天在用），这里复用它，
 * 不写第二套：两套实现迟早会在"取 modules 还是 modules_update"这种地方分叉，
 * 而分叉的结果是用户投稿上去一个只有 module.prop 的空壳。
 */
object ModuleContributionEntry {

    /** 投稿用的临时 zip 落在这里，与备份的 staging 分开，互不清理。 */
    private fun staging(): StagingArea = StagingArea(File(ksuApp.cacheDir, "contribution-staging"))

    /**
     * 版本号是否在「能查收录」的范围内，是就原样返回（Long），不是就返回 null。
     *
     * `ksud module list` 与 worker 的 versionCode 都是 0 ~ 999999999999 的整数
     * （见 worker 的 VERSION_CODE_RE / parseVersionCode）。过去这里把它窄化成 Int，
     * 导致超过 2^31-1 的合法版本号查不了收录、/progress 解析时还会截断成另一个数；
     * 现在一路用 Long，只挡契约范围之外（负数、超过 12 位）的非法值。
     */
    fun checkableVersionCode(versionCode: Long): Long? =
        versionCode.takeIf { it in 0L..MAX_VERSION_CODE }

    /** 与 worker 的 VERSION_CODE_RE 同一个上界：0 ~ 999999999999。 */
    internal const val MAX_VERSION_CODE = 999_999_999_999L

    /** zip 文件名。id 里出现 `/` 会让 `renameTo` 静默失败，所以先压平。 */
    fun zipNameFor(id: String, versionCode: Long): String =
        "${id.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "module" }}-$versionCode.zip"

    /**
     * 为 [module] 备好一份待投稿的 zip。
     *
     * 返回 null 表示"这一刻打不出包"（模块目录没了、root 不可用等），
     * 调用方按"静默失败"处理。
     */
    suspend fun stageZip(module: Module): File? = withContext(Dispatchers.IO) {
        try {
            val staging = staging()
            staging.cleanupStale()
            val archived = com.sukisu.ultra.data.backup.ZipModuleArchiver(staging)
                .archive(module)
                .getOrNull() ?: return@withContext null
            val target = File(archived.file.parentFile, zipNameFor(module.id, module.versionCode))
            if (target.exists()) target.delete()
            if (archived.file.renameTo(target)) target else archived.file
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /** 从待投稿的 zip 里读出 module.prop（用于预填表单）。 */
    suspend fun readProp(zip: File): ModulePropInfo? = withContext(Dispatchers.IO) {
        runCatching { ModuleProp.parseModuleProp(zip) }.getOrNull()
    }

    private fun statusKey(module: Module): String = "${module.id}:${module.versionCode}"

    /**
     * 查这一版有没有被索引收录。
     *
     * 任何失败（含 [checkableVersionCode] 返回 null、网络异常）都返回 null，
     * 与 [CheckStatus.UNKNOWN] 在调用方是同一件事：静默。
     *
     * 这里只取收录状态、**丢掉归属**（`CheckAnswer.eligibility`）：这条路径是「模块列表里
     * 顺手查一下收录没有」，没有表单也就没有已核实的酷安 UID 可传，服务端回的是
     * `update_eligible: null`（不知道），拿它去决定「能不能提交」只会得到一个恒为 UNKNOWN
     * 的假闸门。真正的归属判定在上传页（那里才有 UID），见 [ModuleUploadViewModel]。
     */
    suspend fun check(module: Module): CheckStatus? = checkBatch(listOf(module))[statusKey(module)]

    /**
     * 批量查多个已安装模块的收录状态。
     *
     * Task H 起 [ModuleContribution.checkBatch] 优先用 data/pub 静态索引在本地判定（本路径
     * 不带 uid，只问收录状态，索引可用时**零网络请求**）；静态索引不可用时才整批回落
     * `POST /check`（每批最多 8 枚，Worker 一个请求答整批），静态答不了的归属枚不在本路径
     * 出现（没有 uid，归属闸本来就是空的）。
     *
     * 为什么保留批量入口：模块页每渲染一行就查一次，攒批后同一屏只做一次快照加载；回落
     * Worker 时同样一批模块只需要 ⌈N/8⌉ 个请求，避免二三十个模块一进页面就是二三十个请求。
     *
     * 缓存仍复用 `ModuleUploadCheckCache` 的 `installed:` 前缀（只存收录状态、不存归属），
     * 30 分钟内同一模块同一版本直接命中；版本号超出契约范围、网络失败或 UNKNOWN 都不落缓存。
     *
     * 返回值 key 与 [statusKey] 同形（`id:versionCode`）；值是 null 表示「没问出来/不合法」。
     */
    suspend fun checkBatch(modules: List<Module>): Map<String, CheckStatus?> = withContext(Dispatchers.IO) {
        if (modules.isEmpty()) return@withContext emptyMap()
        val now = System.currentTimeMillis()
        val cachedAll = try {
            ModuleUploadCheckCache.read(now)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyMap()
        }
        val out = LinkedHashMap<String, CheckStatus?>()
        val missing = ArrayList<Pair<Module, Long>>()
        for (module in modules) {
            val key = statusKey(module)
            val versionCode = checkableVersionCode(module.versionCode)
            // 与旧的单枚 checkRecorded 同一条闸：id 形状不合法（含拼接注入字符）不发请求、
            // 直接按「没问出来」处理，避免一个坏 id 让整批 /check 被服务端 400 拒掉。
            if (versionCode == null || !ModuleContribution.isValidId(module.id)) {
                out[key] = null
                continue
            }
            // 复用同一份 30 分钟磁盘缓存文件，但用独立前缀 `installed:` 存：
            // 上传页按模块 id 原样查缓存并靠 uid 算归属；这里没有 UID，若直接写进模块 id 那格，
            // 上传页会把 status 当成「已有结论」而不再发带 UID 的 /check，归属就永远停在 UNKNOWN。
            // 加前缀互不干扰：安装列表查过的结论，进上传页时最多再多问一次带归属的版本（可接受），
            // 但同一个列表下次冷启动不会重复问。
            val cached = cachedAll["installed:${module.id}"]
            if (cached != null && cached.versionCode == versionCode && cached.status != CheckStatus.UNKNOWN) {
                out[key] = cached.status
            } else {
                missing.add(module to versionCode)
            }
        }
        if (missing.isEmpty()) return@withContext out

        val answers = try {
            ModuleContribution.checkBatch(missing.map { (module, versionCode) -> module.id to versionCode })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyMap()
        }
        val writes = LinkedHashMap<String, ModuleUploadCheckCache.Entry>()
        for ((module, versionCode) in missing) {
            val answer = answers[module.id]
            val status = answer?.status ?: CheckStatus.UNKNOWN
            out[statusKey(module)] = if (status == CheckStatus.UNKNOWN) null else status
            if (status != CheckStatus.UNKNOWN) {
                writes["installed:${module.id}"] = ModuleUploadCheckCache.Entry(
                    versionCode = versionCode,
                    status = status,
                    uid = "",
                    eligibility = UpdateEligibility.UNKNOWN,
                    reason = answer?.reason.orEmpty(),
                    at = now,
                )
            }
        }
        if (writes.isNotEmpty()) {
            try {
                ModuleUploadCheckCache.write(writes, now)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 缓存写失败只影响下次多问一次，不影响本次结果。
            }
        }
        out
    }

    /**
     * 提交投稿。
     *
     * 非空/形状校验不在这里做（[ModuleContribution.submitModule] 会挡住并给出中文原因），
     * 但表单在 UI 层已经先挡了一道。
     *
     * [uid] 是投稿人填的酷安 UID，[nickname] 是核实出来的昵称 —— 两者一起发给服务端：
     * 昵称公开展示，UID 用于审核与追责（服务端把 UID 定为必收字段）。
     * [nonce] 是所有权口令的随机部分。服务端算口令前缀用的是「模块 id + 整包 sha256」
     * （`sha256("<id>:<整包 sha256>")` 的前 8 位，见 [com.sukisu.ultra.ui.util.proofPrefixFor]），
     * 拼上这一串去酷安签名里比对——只改 id 或只换包都会让口令作废。
     * [displayedZipSha256] 是对话框屏幕上那串口令绑定的整包哈希，原样交给网络层与实算值对比
     * （文件在打开对话框之后被改过就本地拒绝，见 [ModuleContribution.submitModule]）。
     */
    suspend fun submit(
        zip: File,
        meta: ModulePropInfo?,
        source: String,
        uid: String,
        nickname: String,
        nonce: String,
        displayedZipSha256: String = "",
        repoUrl: String = "",
        authorCoolapkUrl: String = "",
        authorGithubUrl: String = "",
        turnstileToken: String = "",
    ): SubmitResult {
        // 本地那张长期令牌只在「它绑的 uid 就是这次要提交的 uid」时才带上：
        // 令牌是服务端按某个 uid 签的，换了号还带旧令牌只会换来一次「不是本人」，
        // 与上传页 snapshot.sessionMatchesUid 同一条判据。
        val submittedUid = uid.trim()
        val token = ModuleUploadPrefs.readSession()
            ?.takeIf { it.uid == submittedUid }
            ?.token
            .orEmpty()
        val result = ModuleContribution.submitModule(
            zip = zip,
            meta = meta,
            source = source,
            uid = uid,
            nickname = nickname,
            nonce = nonce,
            displayedZipSha256 = displayedZipSha256,
            sessionToken = token,
            repoUrl = repoUrl,
            authorCoolapkUrl = authorCoolapkUrl,
            authorGithubUrl = authorGithubUrl,
            turnstileToken = turnstileToken,
        )
        adoptGrant(result.session, submittedUid, nickname)
        return result
    }

    /**
     * 把服务端这一趟签发的令牌收进磁盘。
     *
     * 与上传页的 `adoptGrant`（ModuleUploadViewModel）同一条规则：没签就什么都不动；
     * 签了就在「本地那份属于同一个 uid」的基础上续（身份沿用本地），否则新起一份。
     * 差别只在这里没有内存态要同步 —— 旧入口每次进来都重新读盘。
     *
     * 昵称用这次提交用的那一个：服务端签发时记的是它反查到的活值，本地这份只用于
     * 展示，下一次打上传页会用 `/session` 校验收敛回服务端那一份。
     */
    private fun adoptGrant(grant: SessionGrant?, submittedUid: String, nickname: String) {
        if (grant == null) return
        val uid = submittedUid.trim()
        if (uid.isEmpty()) return
        val base = ModuleUploadPrefs.readSession()?.takeIf { it.uid == uid }
            ?: UploadSession(
                token = grant.token,
                uid = uid,
                nickname = nickname.trim(),
                avatar = "",
                expiresAt = grant.expiresAt,
            )
        val next = base.renewed(grant)
        if (next.wellFormed) ModuleUploadPrefs.writeSession(next)
    }

    /**
     * 核实一个酷安 UID 是谁。
     *
     * 任何失败都收敛成 [CoolapkUidLookup] 的一个取值，不抛异常 —— 调用点在输入框的
     * 防抖回调里，抛出去就是一次崩溃或一次没人处理的静默失败。
     */
    suspend fun lookupUid(uid: String): CoolapkUidLookup =
        ModuleContribution.lookupCoolapkUser(uid)
}
