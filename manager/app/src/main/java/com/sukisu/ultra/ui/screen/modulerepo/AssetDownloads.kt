package com.sukisu.ultra.ui.screen.modulerepo

import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import com.sukisu.ultra.data.registry.ExpectedFile
import com.sukisu.ultra.data.registry.RegistryUrls
import com.sukisu.ultra.R
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.util.DownloadManager
import com.sukisu.ultra.ui.util.download
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** One asset's download, as the version list has to show it. */
@Immutable
data class AssetDownload(
    val isDownloading: Boolean = false,
    val progress: Int = 0,
    val uri: Uri? = null,
)

/**
 * The download state of every asset in the version list, keyed by download address and owned by the
 * detail page rather than by the row that started it.
 *
 * A row is a `LazyColumn` item: scroll it far enough and it is disposed, taking a `remember`ed
 * progress and "already downloaded" with it — while the download itself keeps running in
 * `DownloadService` and never stops. Coming back to a row that says "Download" again, with a
 * progress ring that starts over, is what that costs; the page this lives on survives scrolling.
 *
 * [onCompleted] is supplied by the page for the same reason: the completion callback belongs to no
 * composition — it arrives even after the row was recycled or the user left the page — so the page
 * has to be the one deciding what happens next, and losing it has to take that decision with it.
 */
@Stable
class AssetDownloads internal constructor(
    private val scope: CoroutineScope,
    private val onCompleted: (Uri) -> Unit,
) {
    private val states = mutableStateMapOf<String, AssetDownload>()

    /** 下载失败时的用户提示：用进程级 context 弹 Toast，不需要页面参与。 */
    private val onFailed: (DownloadManager.DownloadState) -> Unit = { state ->
        // 复用更新流程那套归因文案：地址被拒 / 大小不符 / SHA-256 不符 / 一般失败，
        // state.fileName 就是入队时记下的文件名，不必再从闭包外补传。空间不足单独给明确文案。
        val message = if (state.error?.startsWith("Not enough free space") == true) {
            ksuApp.getString(R.string.mo_dl_no_space)
        } else {
            downloadFailureMessage(ksuApp, state, state.fileName)
        }
        Toast.makeText(ksuApp, message, Toast.LENGTH_SHORT).show()
    }

    /** 整条候选链在等待窗口内全部超时（无终态回调）时的提示：与 onFailed 分开，便于区分原因。 */
    private val onTimeout: () -> Unit = {
        Toast.makeText(
            ksuApp,
            ksuApp.getString(R.string.mo_dl_download_timeout),
            Toast.LENGTH_SHORT,
        ).show()
    }

    fun of(url: String): AssetDownload = states[url] ?: AssetDownload()

    /**
     * 对账：把本地仍标着「下载中」、但下载管理器里已没有对应活跃任务的条目复位。
     *
     * DownloadManager 是进程级单例，服务被系统杀掉、协程全家被取消后它依然活着，每个
     * 挂起的候选都会被服务收尾成 FAILED（onDestroy 兜底）；而这里的 states 挂在页面组合上，
     * 收尾用的 mutate 要经页面 scope 跳主线程——scope 已被取消时它不再执行，isDownloading
     * 就卡在 true，按钮永远转圈。详情页每次进入跑一次（见 [rememberAssetDownloads]），
     * 拿进程级真值源把死标志拉回来。
     */
    fun reconcileWithActiveDownloads() {
        val stale = states.entries
            .filter { it.value.isDownloading }
            .filterNot { entry ->
                DownloadManager.downloads.value.values.any { state ->
                    (state.status == DownloadManager.Status.PENDING ||
                        state.status == DownloadManager.Status.DOWNLOADING) &&
                        // 候选链会把地址套上代理前缀（前缀/原始地址），内层路径原样保留：
                        // 代理包裹与直连候选都能按「以 /原始地址 结尾」对上同一条下载。
                        (state.url == entry.key || state.url.endsWith("/${entry.key}"))
                }
            }
            .map { it.key }
        stale.forEach(::forget)
    }

    /** Starts downloading [asset], unless it already is. */
    fun start(asset: ReleaseAssetArg) {
        val url = asset.downloadUrl
        if (of(url).isDownloading) return
        // 每次启动都整条重置成全新状态：progress 归零、uri 清空。重试同一条下载时，上一轮
        // 的进度数字不会残留在进度胶囊里；下载管理器那边候选链留下的旧记录只服务于代理
        // 测速与对账，这里的展示状态一律从零开始。
        states[url] = AssetDownload(isDownloading = true)
        // 索引给了整包哈希时才算「可校验」，下载器据此决定能不能走代理；给不出就只走直连。
        // 这里同时要求地址本身是 GitHub Release：带 expected 的下载会走「只认白名单 host」
        // 的校验链路，而 registry（modules.kernelsu.org 之类）的资产地址不在那份白名单里，
        // 传了 expected 反而会被当场拒掉。
        //
        // 信任模型：只有这条白名单链路上的字节才被校验（大小 + SHA-256，不符即删、永不落地）。
        // fallback 地址与非白名单 host 一律不带 expected——这些字节来自未经登记的来源，下载侧
        // 对它们没有任何完整性背书，装的就是源站当时给出的内容；哈希只能约束被登记的资产，
        // 约束不了别的主机，所以宁可明示「不校验」，也不能让代理伪装成校验通过。
        val expected = ExpectedFile.parse(asset.size, asset.sha256)
            ?.takeIf { RegistryUrls.isAllowedReleaseDownloadUrl(url) }
        // 索引给了体积就把它作为流式上限（留 20% 余量），超长流/截断流在落盘阶段就被拦住，
        // 不会一直写到磁盘满；索引没给体积（size <= 0）时不设上限，服务层另有 Content-Length 预检。
        val maxBytes = (asset.size * 6 / 5).takeIf { asset.size > 0 }
        scope.launch(Dispatchers.IO) {
            download(
                url = url,
                fileName = asset.name,
                altUrl = asset.downloadUrlFallback,
                expected = expected,
                maxBytes = maxBytes,
                onDownloaded = { uri ->
                    mutate(url) { it.copy(isDownloading = false, progress = 100, uri = uri) }
                    onCompleted(uri)
                },
                onProgress = { percent ->
                    // 候选切换时进度只进不退：前一个代理下到 60%，换下一候选从 0 上报也不能把
                    // 胶囊数字拉回去。
                    mutate(url) { it.copy(progress = maxOf(it.progress, percent)) }
                },
                onFailed = onFailed,
                onTimeout = onTimeout,
            )
            // A failed download returns without calling anything back, so the "downloading" flag has
            // to be cleared here or the button would sit on a progress ring forever. On success this
            // only settles what the callback above already wrote, in either order.
            mutate(url) { it.copy(isDownloading = false) }
        }
    }

    /** The downloaded file is gone; the row goes back to offering a download. */
    fun forget(url: String) {
        states.remove(url)
    }

    /**
     * Applies [transform] to one entry on the main thread. Progress arrives on the download's IO
     * coroutine and completion on a main-thread handler, so they meet here and the read-modify-write
     * stays whole.
     */
    private fun mutate(url: String, transform: (AssetDownload) -> AssetDownload) {
        scope.launch(Dispatchers.Main) {
            states[url] = transform(states[url] ?: AssetDownload())
        }
    }
}

/** An [AssetDownloads] bound to this composition's lifetime. */
@Composable
fun rememberAssetDownloads(onCompleted: (Uri) -> Unit): AssetDownloads {
    val scope = rememberCoroutineScope()
    val callback = rememberUpdatedState(onCompleted)
    val downloads = remember(scope) { AssetDownloads(scope) { uri -> callback.value(uri) } }
    // 进入详情页即对账：进程被杀后重建的页面 states 本来就是空的，没问题；要清的是 scope
    // 失联导致 isDownloading 卡 true 的旧标志——页面第一次组合就把死标志拉回下载态。
    LaunchedEffect(downloads) { downloads.reconcileWithActiveDownloads() }
    return downloads
}
