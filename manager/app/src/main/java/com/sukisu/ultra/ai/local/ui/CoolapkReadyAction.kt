package com.sukisu.ultra.ai.local.ui

import android.content.Context
import com.sukisu.ultra.ai.local.CoolapkCredentials
import com.sukisu.ultra.ai.local.CoolapkCredentialsStore
import com.sukisu.ultra.ai.local.CoolapkAppReadFailure
import com.sukisu.ultra.ai.local.crypto.BlobSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

/**
 * 酷安工具要能跑起来需要三样东西：本机酷安的登录态（uid + username + token 三键，或带有效 SESSID 的整串 Cookie）、设备标识、V3 签名用的
 * libauth blob。这三样以前要用户自己在设置页分别点三下，绝大多数人看不懂那些词，所以这里合成一件事。
 *
 * 三条路径刻意分开，按「花不花 root 授权、慢不慢」分层：
 * - [probe] 只读本地缓存与 prefs，不跑 su、不弹授权，几毫秒返回，进页面就可以调；
 * - [probeDeep] 在快照之上再读一次本机酷安登录态（走 su，最坏几十秒），只能放在后台协程里异步补；
 * - [ensure] 才会真的去读本机酷安登录态、生成设备码、从安装包抽签名材料，可能弹一次 root 授权，
 *   因此只能由用户点击触发。
 */

/** 就绪所需的三个前提，同时也是修复顺序：先登录，再设备标识，最后签名材料。 */
internal enum class CoolapkReadyStep { COOKIE, DEVICE, BLOB }

/** 静默检测结果。loaded 为 false 表示还没读完本地存储。 */
internal data class CoolapkReadyState(
    val loaded: Boolean = false,
    val loggedIn: Boolean = false,
    val hasDeviceCode: Boolean = false,
    val blobCached: Boolean = false,
    val diagnostic: String? = null,
    /**
     * 登录身份（昵称优先，没有昵称就退到 uid），只用于界面展示，不参与就绪判定。
     * 只读快照看不到本机酷安的昵称，所以这个值通常由深读或一键就绪补上。
     */
    val identity: String? = null,
    /** 当前生效凭据来源（manual/app/none）：只用来判断深读失败能否推翻已有登录态 */
    val credentialSource: String = "",
    /** 本机是否装了酷安；没装时不要再说成「没给 root 授权」 */
    val appInstalled: Boolean = true,
) {
    val ready: Boolean get() = loggedIn && hasDeviceCode && blobCached

    /** 第一个还没准备好的前提；全部就绪时为 null。 */
    val missing: CoolapkReadyStep?
        get() = when {
            !loggedIn -> CoolapkReadyStep.COOKIE
            !hasDeviceCode -> CoolapkReadyStep.DEVICE
            !blobCached -> CoolapkReadyStep.BLOB
            else -> null
        }
}

/**
 * 一键就绪的结果。failedStep 为 null 表示三样都齐了；否则它指出卡在哪一步，
 * reasonKind 是给「技术原因」折叠项看的一行字（沿用凭据层的 kind 命名）。
 */
internal data class CoolapkReadyResult(
    val state: CoolapkReadyState,
    val failedStep: CoolapkReadyStep? = null,
    val reasonKind: String? = null,
    /** 异常自带的中文说明；有值时界面优先显示它，核心技术原因仍走 reasonKind */
    val message: String? = null,
) {
    val ok: Boolean get() = failedStep == null && state.ready
}

/**
 * 最近一次检测结果的进程级缓存。
 *
 * 详情页与设置页各自都会 probe 一次，哪怕只有几毫秒，也足够让「正在检测」先闪一帧。
 * 列表页渲染时已经填过这份缓存，所以点开详情页的首帧可以直接画成最终状态，
 * 不再从加载态跳到就绪态。
 */
internal object CoolapkReadyCache {

    /** 深读复核 TTL：已登录也要定期重读，否则用户在酷安里退出后界面永远停在已就绪 */
    private const val DEEP_CHECK_TTL_MILLIS = 60_000L

    @Volatile
    private var cached: CoolapkReadyState? = null

    @Volatile
    private var deepCheckedAtMillis = 0L

    fun peek(): CoolapkReadyState? = cached

    /** 上次真正读过本机酷安是否已过期 */
    fun deepStale(): Boolean =
        System.currentTimeMillis() - deepCheckedAtMillis >= DEEP_CHECK_TTL_MILLIS

    /** 深读完成（无论成功失败）后调用，让同一分钟内切回页面不再重复走 su */
    fun markDeepChecked() {
        deepCheckedAtMillis = System.currentTimeMillis()
    }

    fun put(state: CoolapkReadyState) {
        cached = state
    }

    /**
     * 手动快照刷新：登录态只升不降。
     *
     * [CoolapkReady.probe] 只读手动配置与本地缓存，看不到「本机酷安 App 已经登录」这件事；
     * 而 [CoolapkReady.probeDeep] / [CoolapkReady.ensure] 走过 su，那是确认过的事实。两份 UI 共
     * 用这份缓存，详情页一进来会再 probe 一次；若让这次只读快照把 loggedIn 冲回 false，就会出现
     * 「设置页显示已就绪、点进详情页却变成未读取到登录信息」。所以这里只在快照自己判定已登录时
     * 覆盖，从「已登录」翻回「未登录」要等真正读过本机酷安，或手动凭据被改写后由 [clear] 重判。
     */
    fun reconcile(fresh: CoolapkReadyState): CoolapkReadyState {
        val known = cached
        // 昵称只活在深读结果里：只读快照每次进页面都会重算一遍，不能把已经拿到的身份冲掉
        val merged = if (known != null && known.loggedIn && !fresh.loggedIn) {
            fresh.copy(
                loggedIn = true,
                identity = fresh.identity ?: known.identity,
                diagnostic = fresh.diagnostic ?: known.diagnostic,
            )
        } else {
            fresh.copy(identity = fresh.identity ?: known?.identity)
        }
        cached = merged
        return merged
    }

    /** 手动凭据被改写或清空后调用：丢掉「已确认登录」的旧结论，下一次 probe 重新判定。 */
    fun clear() {
        cached = null
        deepCheckedAtMillis = 0L
    }
}

internal object CoolapkReady {

    /**
     * 静默检测（纯快照）：只读手动配置与本地缓存，不跑 su、不弹授权。
     *
     * 快照是几次 prefs 读取，几毫秒就返回，所以「进页面自动跑」的地方可以放心直接调它。
     * 要读本机酷安的登录态请用 [probeDeep]：那一步走 su，最坏几十秒，不能挡住首帧。
     * 读盘本身失败时当作「已读完、三样都未就绪」，界面照常显示，不会一直停在加载态。
     */
    suspend fun probe(context: Context): CoolapkReadyState = withContext(Dispatchers.IO) {
        val snapshot = coolapkQuiet { CoolapkAuthActions.loadSnapshot(context) }.getOrNull()
        // 安装判断只走 PackageManager、不跑 su；查询异常时保守当作已安装，
        // 避免一次 PM 故障就把用户引到「未安装」的错误结论上
        val installed = coolapkQuiet {
            CoolapkCredentialsStore.isCoolapkInstalled(context)
        }.getOrDefault(true)
        // 只读快照看不到本机酷安的登录态：并入缓存时保留已经确认过的结论，
        // 否则详情页每次进页面 probe 一次，都会把设置页深读补出来的「已就绪」冲回去
        CoolapkReadyCache.reconcile(
            (snapshot?.toState() ?: CoolapkReadyState(loaded = true)).copy(appInstalled = installed),
        )
    }

    /**
     * 静默深读：先拿 [probe] 的快照，深读 TTL 过期时再读一次本机酷安（走 su，最坏几十秒）。
     *
     * 手动凭据优先：resolve 命中手动登录态时不会走到 App 读取；已登录但 TTL 过期仍会重新确认，
     * 这样用户在酷安里退出后能回落。未装酷安时传 forProbe=true，不允许 spawn su。
     * 调用方必须放进后台协程，不要 await 在首帧路径上。
     */
    suspend fun probeDeep(context: Context): CoolapkReadyState {
        val base = probe(context)
        // 已登录时一分钟内不重复走 su；未登录时保留原来的「每次回页面都试一次」，
        // 否则用户切到酷安登录完马上回来，会被误判成还没登录、要等一分钟才恢复。
        if (base.loggedIn && !CoolapkReadyCache.deepStale()) return base
        // 静默路径：未装酷安时不探测 root，也不强制跳过缓存
        val read = coolapkQuiet { CoolapkAuthActions.readFromApp(context, forProbe = true) }
        val fromApp = read.getOrNull()
        val stillLoggedIn = fromApp != null && CoolapkCredentialsStore.isLoggedIn(fromApp)
        // 手动填的 Cookie 与酷安 App 装没装无关：App 卸载或退出登录不能把它一起判死
        val manualLogin = base.credentialSource == CoolapkCredentialsStore.SOURCE_MANUAL
        // 只有「没装酷安」与「酷安里确实没有登录信息」能证明登录态已失效；
        // 没 root、su 失败、解析失败都只说明这次读不到，不能把已确认的登录态冲掉。
        // 读取抛异常时 failure 为 null，同样不降级。
        val failure = if (read.isFailure) null else CoolapkCredentialsStore.readFailure()
        val canDowngrade = !manualLogin && (
            failure == CoolapkAppReadFailure.NOT_INSTALLED ||
                failure == CoolapkAppReadFailure.NO_IDENTITY
            )
        val deep = when {
            stillLoggedIn -> base.copy(
                loggedIn = true,
                identity = fromApp.identityTextOrNull() ?: base.identity,
                diagnostic = CoolapkCredentialsStore.readDiag(),
                credentialSource = if (manualLogin) base.credentialSource else fromApp.source,
            )
            base.loggedIn && !canDowngrade -> base
            else -> base.copy(
                loggedIn = false,
                identity = null,
                diagnostic = CoolapkCredentialsStore.readDiag() ?: base.diagnostic,
            )
        }
        CoolapkReadyCache.put(deep)
        CoolapkReadyCache.markDeepChecked()
        return deep
    }

    /** 一键就绪：按 登录 → 设备标识 → 签名材料 的顺序补齐，任一步失败就停在那里并带回原因。 */
    suspend fun ensure(context: Context): CoolapkReadyResult = withContext(Dispatchers.IO) {
        var snapshot = coolapkQuiet { CoolapkAuthActions.loadSnapshot(context) }.getOrNull()
        val installed = coolapkQuiet {
            CoolapkCredentialsStore.isCoolapkInstalled(context)
        }.getOrDefault(true)
        var state = (snapshot?.toState() ?: CoolapkReadyState(loaded = true))
            .copy(appInstalled = installed)

        // 1) 登录态：只有明显没登录时才去读本机酷安，避免明明能用还白弹一次 root 授权
        if (!state.loggedIn) {
            try {
                val resolved = CoolapkAuthActions.readFromApp(context)
                snapshot = snapshot?.copy(credentials = resolved)
                    ?: CoolapkAuthSnapshot(resolved, null, state.blobCached, BlobSource.NONE)
                state = state.copy(
                    loggedIn = CoolapkCredentialsStore.isLoggedIn(resolved),
                    identity = resolved.identityTextOrNull() ?: state.identity,
                    credentialSource = resolved.source,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@withContext CoolapkReadyResult(
                    state,
                    CoolapkReadyStep.COOKIE,
                    e.coolapkKind(),
                    e.message,
                )
            }
            // 读到内容但既没有 uid + token 也没有有效 SESSID：用户需要先去酷安 App 登录一次。
            // 失败原因按凭据层的结构化枚举分流：「没装酷安」「酷安里没登录」「没 root」文案不同
            if (!state.loggedIn) {
                // 读取失败的具体原因留在凭据层，这里带出去给「技术详情」看
                state = state.copy(diagnostic = CoolapkCredentialsStore.readDiag())
                val reason = when (CoolapkCredentialsStore.readFailure()) {
                    CoolapkAppReadFailure.NOT_INSTALLED -> "not_installed"
                    CoolapkAppReadFailure.NO_ROOT -> "root_denied"
                    CoolapkAppReadFailure.PREFS_MISSING -> "prefs_missing"
                    CoolapkAppReadFailure.PARSE_ERROR -> "parse_error"
                    CoolapkAppReadFailure.SU_FAILED -> "su_failed"
                    CoolapkAppReadFailure.NO_IDENTITY, null -> {
                        if (CoolapkCredentialsStore.rootAvailable()) "no_identity" else "root_denied"
                    }
                }
                return@withContext CoolapkReadyResult(state, CoolapkReadyStep.COOKIE, reason)
            }
        }

        // 2) 设备标识：按本机信息生成并立即落盘
        if (!state.hasDeviceCode) {
            try {
                val code = CoolapkAuthActions.generateDeviceCode(context)
                state = state.copy(hasDeviceCode = code.isNotBlank())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@withContext CoolapkReadyResult(
                    state,
                    CoolapkReadyStep.DEVICE,
                    e.coolapkKind(),
                    e.message,
                )
            }
        }

        // 3) 签名材料：内置数据直接算就绪（不需要 root），只有两边都没有时才走到提取与报错
        if (!state.blobCached) {
            try {
                val status = CoolapkAuthActions.extractBlob(context, invalidateFirst = false)
                state = state.copy(blobCached = status.ready)
                if (!status.ready) {
                    return@withContext CoolapkReadyResult(state, CoolapkReadyStep.BLOB, "blob_empty")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@withContext CoolapkReadyResult(
                    state,
                    CoolapkReadyStep.BLOB,
                    e.coolapkKind(),
                    e.message,
                )
            }
        }

        CoolapkReadyResult(state)
    }.also {
        CoolapkReadyCache.put(it.state)
        // 一键就绪刚做过深读（成功或卡在后面的步骤都算），记下时间避免回页面立刻再读一次
        CoolapkReadyCache.markDeepChecked()
    }
}

/**
 * 把异常收成 Result：取消必须原样抛出。
 *
 * runCatching 会连 CancellationException 一起吞掉，页面退出、协程取消时就被当成
 * 「普通失败」继续往下写状态；这里单独拦一次，取消只做取消。
 */
private suspend fun <T> coolapkQuiet(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Throwable) {
    Result.failure(error)
}

/** 快照转检测结果：uid + token 齐全（或 Cookie 带有效 SESSID）即视为已登录。 */
private fun CoolapkAuthSnapshot.toState(): CoolapkReadyState = CoolapkReadyState(
    loaded = true,
    loggedIn = CoolapkCredentialsStore.isLoggedIn(credentials),
    hasDeviceCode = !deviceCode.isNullOrBlank(),
    blobCached = blobCached,
    diagnostic = CoolapkCredentialsStore.readDiag(),
    identity = credentials.identityTextOrNull(),
    credentialSource = credentials.source,
)

/** 界面展示用的登录身份：昵称优先，没有昵称退到 uid；两者都没有就是 null。 */
internal fun CoolapkCredentials.identityTextOrNull(): String? =
    username.textOrNull() ?: uid.textOrNull()
