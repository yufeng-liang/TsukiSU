package com.sukisu.ultra.ui.screen.modulerepo

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.sukisu.ultra.R
import com.sukisu.ultra.data.model.RepoModule
import com.sukisu.ultra.data.registry.DownloadVerificationException
import com.sukisu.ultra.data.repository.releasePageUrl
import com.sukisu.ultra.data.repository.repositoryUrl
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.navigation3.LocalNavigator
import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.screen.flash.FlashIt
import com.sukisu.ultra.ui.util.DownloadManager
import com.sukisu.ultra.ui.util.formatRepoTime
import com.sukisu.ultra.ui.util.module.ModuleDetail
import com.sukisu.ultra.ui.util.module.fetchModuleDetail
import com.sukisu.ultra.ui.screen.module.ModuleUiState
import com.sukisu.ultra.ui.viewmodel.ModuleRepoViewModel
import com.sukisu.ultra.ui.viewmodel.ModuleViewModel

@Composable
fun ModuleRepoScreen(selectedSourceId: String? = null) {
    val navigator = LocalNavigator.current
    val viewModel = viewModel<ModuleRepoViewModel>()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val installedVm = viewModel<ModuleViewModel>()
    val installedUiState by installedVm.uiState.collectAsStateWithLifecycle()
    val isTop by remember { derivedStateOf { navigator.current() is Route.ModuleRepo } }

    LaunchedEffect(isTop) {
        if (!isTop) return@LaunchedEffect
        if (uiState.modules.isEmpty()) {
            viewModel.refresh()
        }
        // 专栏和模块列表分两条路：refresh() 只在列表为空时才走，第二次进商店就轮不到它了。
        // refreshColumns 自己带「拉过就不再拉」的守卫，重复调用是安全的。
        viewModel.refreshColumns()
        // 从详情/安装页返回时本机模块状态可能已变：重新读本机模块，刷新「已安装」角标与详情参数。
        installedVm.fetchModuleList(resort = false, silent = true)
        viewModel.reloadInstalledModules()
    }

    // 从上传页的商店入口进来时带着要选中的来源。只在「源存在且已开启」时落筛选：
    // 源被停用或删掉时强行选中只会得到一张空列表，胶囊里也没有可回退的项；
    // 那种情况交给页首的入口卡去提示开启。键里放 sources，是为了等首次读盘完成后再判定。
    LaunchedEffect(selectedSourceId, uiState.sources) {
        val requested = selectedSourceId ?: return@LaunchedEffect
        if (uiState.sources.any { it.id == requested && it.enabled }) {
            viewModel.selectSource(requested)
        }
    }

    // 点击跳转与源卡片绑定共用同一个构建函数：两次调用产出的 Route.ModuleRepoDetail 逐字段相等，
    // 一镜到底返回时才能通过 route 相等找回源卡片锚点。
    val detailOneShotRoute: (RepoModule) -> Route.ModuleRepoDetail = { module ->
        Route.ModuleRepoDetail(buildModuleRepoDetailArg(module, uiState, installedUiState))
    }
    val actions = ModuleRepoActions(
        onBack = { navigator.pop() },
        onRefresh = { viewModel.refresh(force = true) },
        onSearchTextChange = viewModel::updateSearchText,
        onClearSearch = { viewModel.updateSearchText("") },
        onSearchStatusChange = viewModel::updateSearchStatus,
        onSetSortOrder = viewModel::setSortOrder,
        onSelectSource = viewModel::selectSource,
        onOpenRepoDetail = { module -> navigator.push(detailOneShotRoute(module)) },
        detailOneShotRoute = detailOneShotRoute,
        onToggleLike = viewModel::toggleLike,
        onAddSource = viewModel::addSource,
        onRefreshCandidateCounts = viewModel::refreshCandidateCounts,
        onRemoveSource = viewModel::removeSource,
        onSetSourceEnabled = viewModel::setSourceEnabled,
        onRestoreCoolapkSource = viewModel::restoreCoolapkSource,
        onRenameSource = viewModel::renameSource,
        onDismissSourceError = viewModel::dismissSourceError,
        onOpenColumn = { column -> navigator.push(Route.ModuleColumn(column)) },
        onDisclaimerAccepted = viewModel::acceptDisclaimer,
    )

    when (LocalUiMode.current) {
        UiMode.Miuix -> ModuleRepoScreenMiuix(uiState, actions)
        UiMode.Material -> ModuleRepoScreenMaterial(uiState, actions)
    }
}

/** 模块商店卡片 → 详情页的 route 参数快照；跳转和源卡片绑定都走这里保证值相等。 */
private fun buildModuleRepoDetailArg(
    module: RepoModule,
    uiState: ModuleRepoUiState,
    installedUiState: ModuleUiState,
): RepoModuleArg {
    val installedModule = installedUiState.moduleList.firstOrNull { it.id == module.moduleId }
    return RepoModuleArg(
        moduleId = module.moduleId,
        moduleName = module.moduleName,
        summary = module.summary,
        authors = module.authors,
        authorsList = module.authorList.map { AuthorArg(it.name, it.link) },
        latestRelease = module.latestRelease,
        latestReleaseTime = module.latestReleaseTime,
        latestVersionCode = module.latestVersionCode,
        latestPrerelease = module.latestPrerelease,
        releases = repoModuleReleases(module),
        sourceId = module.sourceId,
        sourceName = module.sourceName,
        source = module.source,
        uploader = module.uploader,
        coolapkUid = module.coolapkUid,
        likes = module.likes,
        stargazerCount = module.stargazerCount,
        metamodule = module.metamodule,
        zygisk = module.zygisk,
        submittedAt = module.submittedAt,
        authorCoolapkUrl = module.authorCoolapkUrl,
        authorGithubUrl = module.authorGithubUrl,
        repoEvidence = module.repoEvidenceArg(),
        autoCheck = module.autoCheckArg(),
        alternateSourceNames = module.alternateSourceNames,
        readmeUrl = module.mmrl?.readmeUrl,
        webUrl = module.mmrl?.supportUrl,
        registryBaseUrl = module.registry?.baseUrl,
        registryDetailUrl = module.registry?.detailUrl,
        cachedSnapshot = uiState.indexCached,
        installedVersionCode = installedModule?.versionCode
            ?: uiState.installedModules[module.moduleId]
            ?: -1L,
        installedVersion = installedModule?.version ?: "",
    )
}

@Composable
fun ModuleRepoDetailScreen(module: RepoModuleArg) {
    val navigator = LocalNavigator.current
    val uriHandler = LocalUriHandler.current
    // 详情页参数是进页时的静态快照：本机已装版本要实时取，否则刚装完新版本返回仍标旧版。
    val installedVm = viewModel<ModuleViewModel>()
    val installedUiState by installedVm.uiState.collectAsStateWithLifecycle()
    val isTop by remember {
        derivedStateOf {
            (navigator.current() as? Route.ModuleRepoDetail)?.module?.moduleId == module.moduleId
        }
    }
    LaunchedEffect(isTop) {
        if (isTop) {
            installedVm.fetchModuleList(resort = false, silent = true)
        }
    }
    val liveInstalled = installedUiState.moduleList.firstOrNull { it.id == module.moduleId }
    val displayModule = if (liveInstalled != null || installedUiState.hasLoaded) {
        module.copy(
            installedVersionCode = liveInstalled?.versionCode ?: -1L,
            installedVersion = liveInstalled?.version ?: "",
        )
    } else {
        module
    }
    var readmeHtml by remember(module.moduleId) { mutableStateOf<String?>(null) }
    var readmeLoaded by remember(module.moduleId) { mutableStateOf(false) }
    var readmeBaseUrl by remember(module.moduleId) { mutableStateOf(module.readmeBaseUrl()) }
    var detailReleases by remember(module.moduleId) { mutableStateOf<List<ReleaseArg>>(emptyList()) }
    // 详情请求是否失败：失败与「内容为空」分开画（错误卡 + 重试 vs 空态提示）。
    var detailFailed by remember(module.moduleId) { mutableStateOf(false) }
    // 重试计数：点击失败卡上的重试按钮就自增一次，作为 LaunchedEffect 的 key 重新拉取。
    var reloadTick by remember(module.moduleId) { mutableStateOf(0) }
    // Indexes without a page of their own still get a usable link: it is derived from the module's
    // own download address, so it cannot point at a host that has since disappeared.
    var webUrl by remember(module.moduleId) {
        mutableStateOf(module.webUrl ?: module.latestDownloadUrl()?.let(::releasePageUrl).orEmpty())
    }
    var sourceUrl by remember(module.moduleId) {
        mutableStateOf(module.webUrl ?: module.latestDownloadUrl()?.let(::repositoryUrl).orEmpty())
    }

    LaunchedEffect(module.moduleId, reloadTick) {
        if (module.moduleId.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                var fetched: ModuleDetail? = null
                runCatching {
                    val detail = fetchModuleDetail(module)
                    fetched = detail
                    if (detail != null) {
                        readmeHtml = detail.readmeHtml
                        detail.readmeBaseUrl?.takeIf { it.isNotBlank() }?.let { readmeBaseUrl = it }
                        if (detail.url.isNotEmpty() && detail.url != "null") {
                            webUrl = detail.url
                        }
                        if (detail.sourceUrl.isNotEmpty() && detail.sourceUrl != "null") {
                            sourceUrl = detail.sourceUrl
                        }
                        detailReleases = detail.releases.map { r ->
                            ReleaseArg(
                                tagName = r.tagName,
                                name = r.name,
                                publishedAt = formatRepoTime(r.publishedAt),
                                assets = r.assets.map { a ->
                                    ReleaseAssetArg(
                                        a.name,
                                        a.downloadUrl,
                                        a.size,
                                        a.downloadCount,
                                        a.downloadUrlFallback,
                                        a.sha256,
                                    )
                                },
                                descriptionHTML = r.descriptionHTML,
                                changelogUrl = r.changelogUrl,
                                versionCode = r.versionCode,
                                prerelease = r.prerelease,
                            )
                        }
                    } else {
                        detailReleases = emptyList()
                    }
                }.onSuccess {
                    // detail == null 也算失败：网络不可达或注册表文档抓不下来/解析不了。
                    detailFailed = fetched == null
                    readmeLoaded = true
                }.onFailure { e ->
                    if (e is CancellationException) throw e
                    detailFailed = true
                    readmeLoaded = true
                    detailReleases = emptyList()
                }
            }
        } else {
            readmeLoaded = true
        }
    }

    val state = ModuleRepoDetailUiState(
        module = displayModule,
        readmeHtml = readmeHtml,
        readmeLoaded = readmeLoaded,
        detailReleases = detailReleases,
        webUrl = webUrl,
        sourceUrl = sourceUrl,
        failed = detailFailed,
        readmeBaseUrl = readmeBaseUrl,
    )
    val actions = ModuleRepoDetailActions(
        onBack = { navigator.pop() },
        onOpenWebUrl = { if (webUrl.isNotEmpty()) uriHandler.safeOpenUri(webUrl) },
        onOpenUrl = { uri -> uriHandler.safeOpenUri(uri) },
        onInstallModule = { uri ->
                // 带上索引里的模块 id：安装前 flashModule 会核对 zip 内 module.prop 的 id，
                // 对不上直接拒绝，挡掉下载链/索引被换包后装错模块的情况。
                navigator.push(
                    Route.Flash(
                        FlashIt.FlashModules(
                            uris = listOf(uri),
                            expectedModuleId = module.moduleId,
                        )
                    )
                )
            },
        onRetry = { reloadTick++ },
    )

    when (LocalUiMode.current) {
        UiMode.Miuix -> ModuleRepoDetailScreenMiuix(state, actions)
        UiMode.Material -> ModuleRepoDetailScreenMaterial(state, actions)
    }
}

/** The newest asset's address, or null when the module's index offered none. */
private fun RepoModuleArg.latestDownloadUrl(): String? =
    releases.firstOrNull()?.assets?.firstOrNull()?.downloadUrl

/**
 * Markdown 相对图片/链接解析用的基地址。
 *
 * 注册表模块用站点根（路径本来就相对站点写）；MMRL 模块优先用源码仓库地址，拿不到时
 * 再从 raw.githubusercontent.com 的 README 地址里反推出 `owner/repo` 仓库根。
 * 基地址必须带结尾 `/`：否则 URI.resolve 会把仓库名那段路径当成当前文件名丢掉。
 */
private fun RepoModuleArg.readmeBaseUrl(): String? {
    if (isRegistry) {
        return registryBaseUrl?.takeIf { it.isNotBlank() }?.ensureTrailingSlash()
    }
    repoEvidence.repoUrl.takeIf { it.isNotBlank() }?.let {
        return it.ensureTrailingSlash()
    }
    return repoRootFromRawUrl(readmeUrl)?.ensureTrailingSlash()
}

private fun String.ensureTrailingSlash(): String =
    if (endsWith("/")) this else "$this/"

/** 从 `https://raw.githubusercontent.com/<owner>/<repo>/<branch>/<path>` 反推仓库根。 */
private fun repoRootFromRawUrl(url: String?): String? {
    val candidate = url ?: return null
    val prefix = "https://raw.githubusercontent.com/"
    if (!candidate.startsWith(prefix)) return null
    val parts = candidate.removePrefix(prefix).split("/")
    if (parts.size < 2 || parts[0].isEmpty() || parts[1].isEmpty()) return null
    return "https://github.com/${parts[0]}/${parts[1]}"
}

/**
 * Why a download ended as failed, in one sentence. Registry downloads can additionally be
 * rejected before they start (host not on the allowlist) or deleted after they arrive
 * (size / SHA-256 mismatch), which is worth saying out loud instead of a bare "failed".
 */
fun downloadFailureMessage(
    context: Context,
    state: DownloadManager.DownloadState,
    fileName: String,
): String = when (state.verificationFailure) {
    DownloadVerificationException.Reason.URL_NOT_ALLOWED ->
        context.getString(R.string.module_repo_download_url_blocked)

    DownloadVerificationException.Reason.SIZE_MISMATCH,
    DownloadVerificationException.Reason.SHA256_MISMATCH ->
        context.getString(R.string.module_repo_download_verify_failed, fileName)

    null -> context.getString(R.string.download_failed_content, fileName)
}
