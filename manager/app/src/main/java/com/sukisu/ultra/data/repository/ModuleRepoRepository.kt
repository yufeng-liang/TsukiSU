package com.sukisu.ultra.data.repository

import com.sukisu.ultra.data.model.RepoModule

data class ModuleRepoFetchResult(
    val modules: List<RepoModule>,
    /** Per-source fetch failures of the last run, keyed by source name. */
    val sourceErrors: Map<String, String> = emptyMap(),
)

interface ModuleRepoRepository {
    suspend fun fetchModules(): Result<ModuleRepoFetchResult>

    /**
     * 拉取内置候选源当前的真实模块数，key 为候选源的 url。
     *
     * 抓取失败（断网、超时、格式不认）的源不会出现在结果里，调用方保留 [RepoCandidate.moduleCount]
     * 里的快照数兜底。
     */
    suspend fun fetchCandidateCounts(): Map<String, Int>
}
