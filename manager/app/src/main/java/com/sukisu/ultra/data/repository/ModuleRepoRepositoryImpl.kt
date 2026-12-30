package com.sukisu.ultra.data.repository

import com.sukisu.ultra.data.model.RepoModule
import com.sukisu.ultra.ksuApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

class ModuleRepoRepositoryImpl(
    private val sourceRepo: RepoSourceRepository = RepoSourceRepositoryImpl(),
) : ModuleRepoRepository {

    /**
     * 刷新用的是全局客户端，它只设了连接和读的超时：一个每十几秒吐一个字节的源可以让一次
     * 刷新拖到永远。这里给整次调用封顶（newBuilder 复制的是共享的连接池与线程池，不会额外
     * 建连接资源）。懒初始化是为了不在构造时碰 ksuApp。
     */
    private val indexClient: OkHttpClient by lazy {
        ksuApp.okhttpClient.newBuilder()
            .callTimeout(java.time.Duration.ofSeconds(INDEX_CALL_TIMEOUT_SECONDS))
            .build()
    }

    override suspend fun fetchModules(): Result<ModuleRepoFetchResult> = withContext(Dispatchers.IO) {
        try {
            val sources = sourceRepo.loadSources().filter { it.enabled }
            if (sources.isEmpty()) {
                return@withContext Result.success(ModuleRepoFetchResult(emptyList(), emptyMap()))
            }

            coroutineScope {
                val outcomes = sources.map { source ->
                    async { fetchSource(source) }
                }.awaitAll()
                Result.success(aggregateModuleSources(sources, outcomes))
            }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 拉取内置候选源的实时模块数：每个索引抓一次、解析后取条目数，15 个源并发跑。
     *
     * 单个源失败只丢掉它自己的数字（界面继续显示快照数），不影响其他源，也不向调用方抛错。
     */
    override suspend fun fetchCandidateCounts(): Map<String, Int> = withContext(Dispatchers.IO) {
        coroutineScope {
            defaultRepoCandidates.map { candidate ->
                async {
                    val count = try {
                        val modules = fetchIndexModules(
                            client = indexClient,
                            indexUrl = candidate.url,
                        )
                        // 和商店列表走同一套聚合去重，弹窗里的数字与单独选中该源后「全部 · N」
                        // 的条数保持同一口径（索引里 id/名称重复的条目只算一个）。
                        aggregateModuleSources(
                            sources = listOf(RepoSource(id = candidate.url, name = candidate.name, url = candidate.url)),
                            outcomes = listOf(Result.success(modules)),
                        ).modules.size
                    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                    candidate.url to count
                }
            }.awaitAll().mapNotNull { (url, count) -> count?.let { url to it } }.toMap()
        }
    }

    private suspend fun fetchSource(source: RepoSource): Result<List<RepoModule>> = withContext(Dispatchers.IO) {
        try {
            // 注册表索引只指向模块清单，fetchIndexModules 会替它走完那一跳；超时与响应体上限
            // 都在里面。
            Result.success(
                fetchIndexModules(
                    client = indexClient,
                    indexUrl = source.url,
                    sourceId = source.id,
                    sourceName = source.name,
                )
            )
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

/**
 * Merges per-source fetch outcomes into the page result.
 *
 * Community repositories mirror each other heavily, and they do not agree on how a module is
 * identified: the same module is published as `copg` and `COPG`, or as `trickystore` and
 * `tricky_store`. Entries are therefore deduplicated on both the module id and the module name,
 * compared after dropping case and punctuation, and the surviving entry is the installable one:
 * a module with a download address wins over one whose index carries none, and a newer version
 * wins over an older one. Repositories that lost the merge are recorded in
 * [RepoModule.alternateSourceNames] instead of being dropped, so the page can still show that the
 * module is published elsewhere. Failures are keyed by source name.
 */
fun aggregateModuleSources(
    sources: List<RepoSource>,
    outcomes: List<Result<List<RepoModule>>>,
): ModuleRepoFetchResult {
    val modules = LinkedHashMap<String, RepoModule>()
    val canonicalById = HashMap<String, String>()
    val canonicalByName = HashMap<String, String>()
    val errors = LinkedHashMap<String, String>()

    fun absorb(module: RepoModule) {
        val idKey = normalizeDedupKey(module.moduleId)
        val nameKey = normalizeDedupKey(module.moduleName)
        if (idKey.isEmpty() && nameKey.isEmpty()) {
            modules["${module.sourceId}\u0000${module.moduleId}"] = module
            return
        }
        // id 与名称分两个键空间：id 归一匹配优先，名称只在 id 没命中时兜底，
        // 避免「某模块 id 恰等于另一模块归一化名称」这类跨键碰撞把无关条目折到一起。
        val existing = listOfNotNull(canonicalById[idKey], canonicalByName[nameKey]).distinct()
        // id 与名称各自命中不同条目时要折成一条：留下在列表里位置更早的那条，保持去重后的
        // 先后顺序稳定；原来的「名称键先于 id 键」在拆成两个键空间后不再成立。
        val target = existing.minByOrNull { key ->
            val pos = modules.keys.indexOf(key)
            if (pos < 0) Int.MAX_VALUE else pos
        } ?: listOfNotNull(idKey, nameKey).first()
        var entry = modules[target] ?: module
        existing.filter { it != target }.forEach { other ->
            modules.remove(other)?.let { entry = entry.mergedWith(it) }
            // 被折进来的那条已经从 modules 里消失，但它名下的别名键还指着它。下一次碰到只用
            // 该别名的模块时，这条陈旧映射会让人以为条目还在——合并过的模块会被当成新条目
            // 重新追到列表尾部，既重复又错位。所以删除的同时把指向它的键改指到留下的那条。
            canonicalById.entries.filter { it.value == other }.forEach { it.setValue(target) }
            canonicalByName.entries.filter { it.value == other }.forEach { it.setValue(target) }
        }
        entry = entry.mergedWith(module)
        modules[target] = entry
        if (idKey.isNotEmpty()) canonicalById[idKey] = target
        if (nameKey.isNotEmpty()) canonicalByName[nameKey] = target
    }

    sources.forEachIndexed { index, source ->
        outcomes.getOrNull(index)?.fold(
            onSuccess = { list -> list.forEach(::absorb) },
            onFailure = { e -> errors[source.name] = e.message ?: e.javaClass.simpleName },
        )
    }
    return ModuleRepoFetchResult(modules.values.toList(), errors)
}

/**
 * 归一化单个去重键：小写、只留字母数字。id 与名称分别归一，各进各的键空间，不互相串。
 */
internal fun normalizeDedupKey(raw: String): String =
    raw.lowercase().filter { it.isLetterOrDigit() }

/**
 * Folds [other] into this entry, keeping whichever of the two is installable and remembering the
 * repository it came from.
 */
private fun RepoModule.mergedWith(other: RepoModule): RepoModule {
    if (other === this) return this
    val (winner, loser) = if (isBetterThan(other, this)) other to this else this to other
    val alternates = (winner.alternateSourceNames + loser.sourceName + loser.alternateSourceNames)
        .filter { it.isNotEmpty() && it != winner.sourceName }
        .distinct()
    // 图标不是「胜出条目」的排他属性：胜出源没给图标、落败源有时，沿用落败源那张，
    // 别因为去重合并把同一模块的图标弄丢。
    return winner.copy(
        alternateSourceNames = alternates,
        iconUrl = winner.iconUrl ?: loser.iconUrl,
    )
}

/**
 * Whether [candidate] should represent the merged module instead of [current]: an entry the user
 * can actually install beats one whose index carries no download address, and otherwise the newer
 * version beats the older one.
 */
private fun isBetterThan(candidate: RepoModule, current: RepoModule): Boolean {
    val candidateDownloadable = !candidate.latestAsset?.downloadUrl.isNullOrBlank()
    val currentDownloadable = !current.latestAsset?.downloadUrl.isNullOrBlank()
    if (candidateDownloadable != currentDownloadable) return candidateDownloadable
    return candidate.latestVersionCode > current.latestVersionCode
}
