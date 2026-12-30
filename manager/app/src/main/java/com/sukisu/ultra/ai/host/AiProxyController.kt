package com.sukisu.ultra.ai.host

import com.sukisu.ultra.R
import com.sukisu.ultra.ai.api.AiProxyService
import com.sukisu.ultra.data.proxy.DIRECT_ID
import com.sukisu.ultra.data.proxy.GithubProxyRouter
import com.sukisu.ultra.data.proxy.ProxyEntry
import com.sukisu.ultra.data.proxy.ProxyHealth
import com.sukisu.ultra.data.proxy.ProxyMode
import com.sukisu.ultra.data.proxy.ProxyRuntime
import com.sukisu.ultra.data.proxy.compareProxyHealthBySpeed
import com.sukisu.ultra.data.proxy.formatProxySpeed
import com.sukisu.ultra.data.proxy.rankProxyIdsBySpeed
import com.sukisu.ultra.data.registry.RegistryUrls
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.util.PROXY_TEST_SAMPLE_URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * GitHub 代理的 AI 侧入口：把 [ProxyRuntime] 的状态翻译成模型能读的英文事实。
 *
 * 这一层只做四件事——读配置、调数据层、回读真实生效值、拼文本；授权（确认卡、能力开关）
 * 在助手侧的 [com.sukisu.ultra.ai.ProxyToolGroup] 里做，这里不做拦截。代理不碰 root，
 * 全部是普通 SharedPreferences 读写，所以这里没有任何 su 调用。
 *
 * 两个数据层的坑在这一层被显式处理：
 * 1. [ProxyRuntime.prefs] 的写入都是 `apply()`，没有回执。所以 setMode 改完一律回读，
 *    报出去的是「真实生效值」而不是「我以为写进去的值」。
 * 2. `pinned_id` 指向已下架的节点时，路由器会**静默**退化成自动顺序（甚至看起来像直连），
 *    用户在下载变慢之前完全看不出来。所以 status 每次都把这种情况单独指出来。
 */
object AiProxyController : AiProxyService {

    /** 健康探测用的样本地址：与设置页共用同一个真实 Release 二进制资产，保证测的是真实下载路径。 */
    private const val SAMPLE_URL = PROXY_TEST_SAMPLE_URL

    /** 单次探测超时。设置页是 8 秒，助手对话里等太久不合适，压到 4 秒。 */
    private const val HEALTH_TIMEOUT_MS = 4_000L

    /** 测速结果的复用窗口：与设置页的测速缓存同一量级，避免每次 status 都打一轮网络。 */
    private const val HEALTH_TTL_MS = 3 * 60 * 1000L

    /** 排序榜单在 status 里最多展示几条。 */
    private const val TOP_COUNT = 5

    /** 同一时刻只允许一轮探测在跑，后到的复用结果。 */
    private val healthLock = Mutex()

    @Volatile
    private var healthCache: List<ProxyHealth> = emptyList()

    @Volatile
    private var healthCacheAt: Long = 0L

    @Volatile
    private var healthCacheIds: List<String> = emptyList()

    // ---------- 接口实现：每个方法都包在 IO 调度器里，异常折成一句话 ----------

    override suspend fun status(): String = withContext(Dispatchers.IO) {
        try {
            renderStatus()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Error: could not read the proxy status: " + (error.message ?: "unknown reason")
        }
    }

    override suspend fun setMode(mode: String, pinnedId: String?): String = withContext(Dispatchers.IO) {
        try {
            renderSetMode(mode, pinnedId)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Error: could not change the proxy mode: " + (error.message ?: "unknown reason")
        }
    }

    override suspend fun refresh(): String = withContext(Dispatchers.IO) {
        try {
            renderRefresh()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Error: could not refresh the proxy nodes: " + (error.message ?: "unknown reason")
        }
    }

    override suspend fun resolve(url: String): String = withContext(Dispatchers.IO) {
        try {
            renderResolve(url)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "Error: could not resolve the proxy address: " + (error.message ?: "unknown reason")
        }
    }

    // ---------- status ----------

    private suspend fun renderStatus(): String {
        val entries = ProxyRuntime.list.load()
        val mode = ProxyRuntime.prefs.mode()
        val pinnedId = ProxyRuntime.prefs.pinnedId()
        val lastGoodId = ProxyRuntime.prefs.lastGoodId()
        val ranking = ProxyRuntime.prefs.ranking()
        val fresh = ProxyRuntime.prefs.isRankingFresh()
        val network = ProxyRuntime.prefs.networkKey()
        val pinnedEntry = pinnedId?.let { id -> entries.firstOrNull { it.id == id } }
        // 只有「真的配了 id 但列表里找不到」才算缺失；没配过是另一回事（提示去选一个）。
        val pinnedMissing = pinnedId != null && pinnedEntry == null
        val measured = if (entries.isEmpty()) emptyList() else health(entries, force = false)
        val byHealth = measured.associateBy { it.id }
        val ordered = rankedOrder(entries, ranking, byHealth)

        return buildString {
            appendLine("GitHub proxy status:")
            appendLine("- Mode: " + modeLabel(mode))
            appendLine("- Network: " + network + "; racing order: " + when {
                ranking.isEmpty() -> "not measured yet"
                fresh -> "fresh (within the last hour, same network)"
                else -> "stale; the next download measures it again"
            })
            // 固定节点：缺失时把「静默退化」这件事说破，这是用户最容易踩的坑。
            when {
                pinnedId == null -> appendLine(
                    "- Pinned node: not selected (" + ksuApp.getString(R.string.settings_proxy_pinned_hint) + ")",
                )
                pinnedMissing -> {
                    // 固定节点缺失：必须点名，否则用户只会看到「下载突然变慢」。
                    // 非固定节点模式还要补一句，说明切过去会退化成自动顺序而不是报错。
                    val extra = if (mode == ProxyMode.PINNED) {
                        ""
                    } else {
                        " (the current mode is not pinned, so switching to it degrades to automatic order)"
                    }
                    appendLine(
                        "- Pinned node: " + pinnedId + " - warning: " +
                            ksuApp.getString(R.string.settings_proxy_pinned_missing) + extra,
                    )
                }
                else -> appendLine("- Pinned node: " + pinnedId + " (" + pinnedEntry?.name.orEmpty() + ")")
            }
            val lastGoodEntry = lastGoodId?.let { id -> entries.firstOrNull { it.id == id } }
            appendLine(
                "- Last known good node: " + when {
                    lastGoodId == null -> "not recorded yet"
                    lastGoodEntry != null -> lastGoodEntry.id + " (" + lastGoodEntry.name + ")" +
                        latencySuffix(byHealth[lastGoodEntry.id])
                    else -> lastGoodId + " (no longer in the node list)"
                },
            )
            val builtinCount = entries.count { it.builtin }
            appendLine(
                "- Nodes: " + entries.size + " (builtin " + builtinCount + ", remote " +
                    (entries.size - builtinCount) + ")",
            )
            if (entries.isEmpty()) {
                appendLine("  " + ksuApp.getString(R.string.settings_proxy_empty))
            }
            // 直连单独一行：它不在 entries 里，但竞速排名里有它，漏掉会让用户以为「没测直连」。
            appendLine("- Official direct connection: " + healthText(byHealth[DIRECT_ID]))
            if (ordered.isNotEmpty()) {
                val shown = ordered.take(TOP_COUNT)
                appendLine("- Top " + shown.size + " by racing order (id | name | speed / latency | source | note):")
                shown.forEachIndexed { index, entry ->
                    append("  ").append(index + 1).append(". ").append(entry.id)
                    append(" | ").append(entry.name)
                    append(" | ").append(healthText(byHealth[entry.id]))
                    append(" | ").append(if (entry.builtin) "builtin" else "remote")
                    if (entry.note.isNotBlank()) append(" | ").append(entry.note)
                    appendLine()
                }
                if (ordered.size > shown.size) {
                    appendLine("  (" + (ordered.size - shown.size) + " more nodes not listed)")
                }
            }
            // 边界说明直接复用设置页那句，避免第二套说法和第一套打架。
            appendLine("- Note: " + ksuApp.getString(R.string.settings_proxy_intro))
        }.trimEnd()
    }

    // ---------- setMode ----------

    private suspend fun renderSetMode(mode: String, pinnedId: String?): String {
        val normalized = mode.trim().lowercase()
        if (normalized !in AiProxyService.MODES) {
            return "Error: could not change the proxy mode: mode must be one of " +
                AiProxyService.MODES.joinToString(", ") + "."
        }
        val target = ProxyMode.from(normalized)
        val entries = ProxyRuntime.list.load()
        val previousMode = ProxyRuntime.prefs.mode()
        val previousPinned = ProxyRuntime.prefs.pinnedId()
        val requestedPinned = pinnedId?.trim()?.takeIf { it.isNotEmpty() }
        var pinnedNote = ""

        if (target == ProxyMode.PINNED) {
            val chosen = requestedPinned ?: previousPinned
            if (chosen == null) {
                return "Error: could not change the proxy mode: pinned mode needs a pinned_id; available ids: " +
                    idsText(entries) + "."
            }
            // 不在列表里的 id 不写：写进去只会静默退化成直连，用户下次下载变慢才发现。
            if (entries.none { it.id == chosen }) {
                return "Error: could not change the proxy mode: node " + chosen +
                    " is not in the current list; available ids: " + idsText(entries) +
                    ". Call proxy_refresh first to fetch the latest list."
            }
            ProxyRuntime.prefs.setPinnedId(chosen)
        } else if (requestedPinned != null && requestedPinned != previousPinned) {
            pinnedNote = "pinned_id only applies in pinned mode, so the pinned node was not changed this time"
        }
        ProxyRuntime.prefs.setMode(target)

        // prefs 是 apply() 无回执：一律回读，报真实生效值。
        val actualMode = ProxyRuntime.prefs.mode()
        val actualPinned = ProxyRuntime.prefs.pinnedId()
        val actualPinnedEntry = actualPinned?.let { id -> entries.firstOrNull { it.id == id } }

        return buildString {
            appendLine("Proxy settings updated:")
            appendLine("- Mode: " + modeLabel(previousMode) + " -> " + modeLabel(actualMode))
            if (actualMode != target) {
                appendLine(
                    "  warning: the mode read back differs from the requested one; the settings screen or the " +
                        "download path may have changed it back. Confirm it on the settings screen.",
                )
            }
            when {
                actualPinned == null -> appendLine(
                    "- Pinned node: not selected (" + ksuApp.getString(R.string.settings_proxy_pinned_hint) + ")",
                )
                actualPinnedEntry == null -> appendLine(
                    "- Pinned node: " + actualPinned + " - warning: " +
                        ksuApp.getString(R.string.settings_proxy_pinned_missing),
                )
                else -> appendLine(
                    "- Pinned node: " + actualPinned + " (" + actualPinnedEntry.name + ")",
                )
            }
            appendLine("- Nodes: " + entries.size)
            if (pinnedNote.isNotEmpty()) appendLine("- Note: " + pinnedNote)
            appendLine("- Note: " + ksuApp.getString(R.string.settings_proxy_intro))
        }.trimEnd()
    }

    // ---------- refresh ----------

    private suspend fun renderRefresh(): String {
        val before = ProxyRuntime.list.load()
        val result = ProxyRuntime.list.refresh()
        val failure = result.exceptionOrNull()
        // refresh 失败时 load() 仍返回旧列表（磁盘缓存或内置兜底），所以照常往下渲染。
        val entries = ProxyRuntime.list.load()
        val mode = ProxyRuntime.prefs.mode()
        val pinnedId = ProxyRuntime.prefs.pinnedId()
        val pinnedEntry = pinnedId?.let { id -> entries.firstOrNull { it.id == id } }
        val ranking = if (entries.isEmpty()) {
            emptyList()
        } else {
            // 强制重测：refresh 的语义就是「现在这一轮的结果」，命中缓存等于没刷。
            ProxyRuntime.prober.ranking(SAMPLE_URL, force = true)
        }
        val readBackRanking = ProxyRuntime.prefs.ranking()
        val fresh = ProxyRuntime.prefs.isRankingFresh()
        val measured = if (entries.isEmpty()) emptyList() else health(entries, force = true)
        val byHealth = measured.associateBy { it.id }
        val ordered = rankedOrder(entries, readBackRanking, byHealth)

        return buildString {
            appendLine("Proxy nodes refreshed:")
            if (failure == null) {
                val builtinCount = entries.count { it.builtin }
                appendLine(
                    "- List fetch: succeeded, " + entries.size + " nodes (builtin " + builtinCount +
                        ", remote " + (entries.size - builtinCount) + ")",
                )
            } else {
                appendLine(
                    "- List fetch: failed (" + (failure.message ?: "unknown reason") +
                        "), keeping the previous list of " + entries.size + " nodes (old list: " +
                        before.size + ")",
                )
            }
            appendLine(
                "- Racing order: " + when {
                    ranking.isEmpty() ->
                        "no channel passed the probe (offline, or the sample URL is unreachable); " +
                            "the previous order is kept"
                    fresh -> "updated and written back to the cache (" + ranking.size + " channels)"
                    else -> "measured " + ranking.size + " channels, but the cache was not written; " +
                        "the next download measures them again"
                },
            )
            appendLine("- Mode: " + modeLabel(mode))
            when {
                pinnedId == null -> appendLine(
                    "- Pinned node: not selected (" + ksuApp.getString(R.string.settings_proxy_pinned_hint) + ")",
                )
                pinnedEntry == null -> appendLine(
                    "- Pinned node: " + pinnedId + " - warning: " +
                        ksuApp.getString(R.string.settings_proxy_pinned_missing),
                )
                else -> appendLine("- Pinned node: " + pinnedId + " (" + pinnedEntry.name + ")")
            }
            appendLine("- Official direct connection: " + healthText(byHealth[DIRECT_ID]))
            if (ordered.isNotEmpty()) {
                val shown = ordered.take(TOP_COUNT)
                appendLine("- New top " + shown.size + " by racing order (id | name | speed / latency | source | note):")
                shown.forEachIndexed { index, entry ->
                    append("  ").append(index + 1).append(". ").append(entry.id)
                    append(" | ").append(entry.name)
                    append(" | ").append(healthText(byHealth[entry.id]))
                    append(" | ").append(if (entry.builtin) "builtin" else "remote")
                    if (entry.note.isNotBlank()) append(" | ").append(entry.note)
                    appendLine()
                }
            }
            appendLine("- Note: " + ksuApp.getString(R.string.settings_proxy_intro))
        }.trimEnd()
    }

    // ---------- resolve ----------

    private suspend fun renderResolve(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return "Error: could not resolve the proxy address: the url is empty."
        if (!trimmed.startsWith("https://", ignoreCase = true)) {
            return "Error: could not resolve the proxy address: only https urls are accepted."
        }
        val entries = ProxyRuntime.list.load()
        val mode = ProxyRuntime.prefs.mode()
        val pinnedId = ProxyRuntime.prefs.pinnedId()
        val lastGoodId = ProxyRuntime.prefs.lastGoodId()
        val ranking = ProxyRuntime.prefs.ranking()
        val fresh = ProxyRuntime.prefs.isRankingFresh()
        val network = ProxyRuntime.prefs.networkKey()
        val accelerable = RegistryUrls.isAccelerableGithubUrl(trimmed)
        val pinnedEntry = pinnedId?.let { id -> entries.firstOrNull { it.id == id } }
        // 路由是纯函数，这里不自己判断顺序，只解释它为什么这么排。
        val candidates = GithubProxyRouter.candidates(
            originalUrl = trimmed,
            mode = mode,
            entries = entries,
            pinnedId = pinnedId,
            lastGoodId = lastGoodId,
            ranking = ranking,
        )
        val primary = candidates.firstOrNull() ?: trimmed
        val alternatives = candidates.drop(1)
        val reason = when {
            !accelerable ->
                "this address is not on the accelerable GitHub allowlist, so every mode uses the original url."
            entries.isEmpty() -> "no node is available, so it falls back to the official direct connection."
            mode == ProxyMode.OFFICIAL -> "the mode is official direct, which always uses the original url."
            mode == ProxyMode.PINNED && pinnedEntry == null ->
                "the pinned node " + (pinnedId ?: "(not selected)") +
                    " is no longer in the node list, so the router falls back to automatic order " +
                    "(racing rank, then last known good, then list order, with direct as the last resort)."
            mode == ProxyMode.PINNED ->
                "the mode is pinned to " + (pinnedEntry?.id ?: pinnedId ?: "(not selected)") +
                    ", which is tried first, with direct as the fallback."
            ranking.isEmpty() ->
                "automatic mode has no racing result yet: it tries the last known good node, then list order, " +
                    "with direct as the fallback."
            !fresh ->
                "automatic mode reuses the racing order measured under the same network fingerprint (" + network +
                    ") within the last hour; the next download measures it again."
            else -> "automatic mode follows the racing order measured on this network (" + network + ")."
        }

        return buildString {
            appendLine("Proxy resolution:")
            appendLine("- Original url: " + trimmed)
            appendLine("- Mode: " + modeLabel(mode))
            appendLine("- Primary url: " + primary)
            if (alternatives.isEmpty()) {
                appendLine("- Alternatives: none")
            } else {
                appendLine("- Alternatives in attempt order (" + alternatives.size + "):")
                alternatives.forEachIndexed { index, candidate ->
                    appendLine("  " + (index + 2) + ". " + candidate)
                }
            }
            appendLine("- Why this order: " + reason)
        }.trimEnd()
    }

    // ---------- 内部工具 ----------

    /**
     * 取每个通道的健康状态（含直连）。
     *
     * 有 3 分钟缓存：proxy_status 是只读工具，模型可能连问几次，不该每次都打一轮网络。
     * [force] 用于 refresh —— 那一轮的语义就是「现在重新测」。
     * 探测整体失败（断网、样本地址失效）时保留上一轮结果，不让状态查询变成异常。
     */
    private suspend fun health(entries: List<ProxyEntry>, force: Boolean): List<ProxyHealth> {
        val ids = entries.map { it.id }
        if (!force) {
            val cached = healthCache
            if (cached.isNotEmpty() && healthCacheIds == ids &&
                System.currentTimeMillis() - healthCacheAt < HEALTH_TTL_MS
            ) {
                return cached
            }
        }
        return healthLock.withLock {
            val again = healthCache
            if (!force && again.isNotEmpty() && healthCacheIds == ids &&
                System.currentTimeMillis() - healthCacheAt < HEALTH_TTL_MS
            ) {
                return@withLock again
            }
            val measured = try {
                ProxyRuntime.prober.probeAll(
                    entries = entries,
                    sampleUrl = SAMPLE_URL,
                    timeoutMs = HEALTH_TIMEOUT_MS,
                    includeDirect = true,
                )
            } catch (error: CancellationException) {
                // 取消必须原样抛，否则 withContext 收尾时会把取消吞成一次正常返回。
                throw error
            } catch (error: Exception) {
                // 探测整体失败（断网、样本地址不可达）不算异常：保留上一轮结果。
                emptyList()
            }
            if (measured.isEmpty()) {
                again
            } else {
                healthCache = measured
                healthCacheIds = ids
                healthCacheAt = System.currentTimeMillis()
                // 与设置页「测试全部」保持一致：同一套测速结果按速度顺序写回线路排序缓存，
                // 让 AI 侧的状态查询也能让 AUTO 模式下次下载直接用上更快的线路。
                val rankedIds = rankProxyIdsBySpeed(measured)
                if (rankedIds.isNotEmpty()) {
                    ProxyRuntime.prefs.setRanking(rankedIds)
                }
                measured
            }
        }
    }

    /**
     * 展示顺序：先照线路排序缓存（下载链路真正用的顺序），没排进来的按「下载速度优先、延迟其次」补在后面。
     * 这样即使缓存里的 id 指向已下架的节点，榜单也不会凭空少人。
     */
    private fun rankedOrder(
        entries: List<ProxyEntry>,
        ranking: List<String>,
        byHealth: Map<String, ProxyHealth>,
    ): List<ProxyEntry> {
        val byId = entries.associateBy { it.id }
        val rankedIds = ranking.toSet()
        val head = ranking.mapNotNull { byId[it] }
        val tail = entries
            .filter { it.id !in rankedIds }
            .sortedWith { a, b ->
                compareProxyHealthBySpeed(byHealth[a.id], byHealth[b.id])
            }
        return (head + tail).distinctBy { it.id }
    }

    private fun modeLabel(mode: ProxyMode): String = when (mode) {
        ProxyMode.OFFICIAL -> ksuApp.getString(R.string.settings_proxy_mode_official)
        ProxyMode.AUTO -> ksuApp.getString(R.string.settings_proxy_mode_auto)
        ProxyMode.PINNED -> ksuApp.getString(R.string.settings_proxy_mode_pinned)
    }

    private fun healthText(health: ProxyHealth?): String = when {
        health == null -> ksuApp.getString(R.string.settings_proxy_untested)
        health.reachable -> {
            val latency = ksuApp.getString(R.string.settings_proxy_latency, health.latencyMs)
            if (health.downloadBytesPerSec > 0L) {
                ksuApp.getString(
                    R.string.settings_proxy_speed_latency,
                    formatProxySpeed(health.downloadBytesPerSec),
                    latency,
                )
            } else {
                latency
            }
        }
        else -> ksuApp.getString(R.string.settings_proxy_unavailable)
    }

    private fun latencySuffix(health: ProxyHealth?): String =
        if (health == null) "" else " - " + healthText(health)

    private fun idsText(entries: List<ProxyEntry>): String =
        if (entries.isEmpty()) {
            "(no node is currently available)"
        } else {
            entries.joinToString(", ") { it.id + "(" + it.name + ")" }
        }
}
