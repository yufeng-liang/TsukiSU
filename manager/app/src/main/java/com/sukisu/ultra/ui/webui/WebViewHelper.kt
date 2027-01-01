package com.sukisu.ultra.ui.webui

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.util.Log
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.sukisu.ultra.R
import com.sukisu.ultra.data.model.InstalledPackage
import com.sukisu.ultra.data.repository.ModuleRepositoryImpl
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.util.AppIconCache
import com.sukisu.ultra.ui.util.createRootShell
import com.sukisu.ultra.ui.util.withMainUserUid
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

private const val WEB_DOMAIN = "mui.kernelsu.org"
private const val KSU_SCHEME = "ksu"
private const val ICON_HOST = "icon"
private const val INTERNAL_BLOB_DOWNLOAD_HOST = "blob-download.kernelsu.internal"
private const val TAG = "WebViewHelper"

// Workaround: https://chromium-review.googlesource.com/c/chromium/src/+/9053421
private const val RETAIN_BRIDGE_WRAPPERS = """
    (() => {
        const ksu = window.ksu;
        if (!ksu) return;
        const io = ksu.io();
        Object.defineProperty(window, Symbol(), {
            value: [io, ksu.pm(), io?.FileInputStream(), io?.FileOutputStream(), io?.RandomAccessFile()]
        });
    })();
"""

/**
 * 判断一个 URL 是否属于模块 WebUI 的本地域：只有本地资产域、`ksu://` 内部协议与
 * 分片下载的内部主机允许留在 WebView 内；其余 http/https 一律转交外部浏览器。
 *
 * 桥侧（[WebViewInterface] / [KsuPm]）也用同一条口径复核当前页面来源，避免导航拦截
 * 将来被绕过时 root 能力接口对不受信页面裸奔。
 */
internal fun isLocalWebUiUrl(uri: Uri?): Boolean {
    if (uri == null) return false
    val scheme = uri.scheme?.lowercase() ?: return false
    if (scheme == KSU_SCHEME) return true
    if (scheme == "https" && (
        uri.host.equals(WEB_DOMAIN, ignoreCase = true) ||
            uri.host.equals(INTERNAL_BLOB_DOWNLOAD_HOST, ignoreCase = true)
        )
    ) return true
    return false
}

/**
 * 非本地导航：留在 WebView 内返回 false；交给外部浏览器返回 true。
 * 本地 `ksu://icon/...` 走 [shouldInterceptRequest] 拦截，不在此处理。
 */
private fun overrideNavigation(view: WebView, uri: Uri?): Boolean {
    if (isLocalWebUiUrl(uri)) return false
    if (uri == null) return false
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        view.context.startActivity(intent)
    }.onFailure { throwable ->
        Log.w(TAG, "Failed to open external link: $uri", throwable)
    }
    return true
}

private fun loadDownloadJs(context: Context): String {
    return context.assets.open("webview/download.js").bufferedReader(Charsets.UTF_8).use { it.readText() }
}

/**
 * 全部已安装包（含 `FLAG_HAS_CODE == 0` 的纯资源包），供模块 WebUI 的包查询接口使用。
 *
 * 以前这两个接口读的是「超级用户」列表，而那份列表按 `FLAG_HAS_CODE` 过滤、
 * 还剔掉了 WebView Zygote，于是模块 WebUI 问一个资源包的包信息只会拿到
 * `Package not found or inaccessible`。图标那半之前已经改成直接问 PackageManager，
 * 这里把包查询补齐，两边口径一致（对应上游「Include apps with hasCode=false in
 * WebUI package queries」）。
 *
 * 只跳过资源覆盖包（RRO）：它们本来就不该出现在包列表里。
 * 清单里声明了 `QUERY_ALL_PACKAGES`，所以这里能看到全部已安装包（仅当前用户）。
 */
@Volatile
private var webUIPackagesCache: List<InstalledPackage> = emptyList()
@Volatile
private var webUIPackagesCacheAt = 0L

internal fun webUIPackages(): List<InstalledPackage> {
    val now = android.os.SystemClock.elapsedRealtime()
    val cached = webUIPackagesCache
    if (cached.isNotEmpty() && now - webUIPackagesCacheAt < 3_000L) return cached
    val pm = ksuApp.packageManager
    @Suppress("DEPRECATION")
    val loaded = runCatching {
        pm.getInstalledPackages(0).mapNotNull { pkg ->
            val app = pkg.applicationInfo ?: return@mapNotNull null
            val hasCode = (app.flags and ApplicationInfo.FLAG_HAS_CODE) != 0
            if (!hasCode && app.isResourceOverlay) return@mapNotNull null
            InstalledPackage(pkg, app, pm)
        }
    }.getOrDefault(emptyList())
    webUIPackagesCache = loaded
    webUIPackagesCacheAt = now
    return loaded
}

/**
 * 给模块 WebUI 的 `ksu://icon/<包名>` 找图标。
 *
 * 不能走「超级用户」列表：那份列表只收有代码的包（过滤掉 FLAG_HAS_CODE == 0 与
 * WebView Zygote）。模块 WebUI 会对任意已安装包要图标，资源包、纯资源 APK 这类
 * 没有 dex 的包走列表查询会一律 404（对应上游「Include apps with hasCode=false
 * in WebUI package queries」的意图）。直接问 PackageManager，一次查询、
 * 覆盖面就是全部已安装包。
 *
 * 注意：Android 11+ 的包可见性过滤对 `getApplicationInfo` 同样生效，targetSdk 30+
 * 时不声明 `QUERY_ALL_PACKAGES` 就只能查到 `<queries>` 里列出的那几个包。本管理器
 * 不走商店审核，清单里直接声明了该权限（见 AndroidManifest），所以这里能查到任意
 * 已安装包；将来若删掉那条权限，这个接口会安静地退回 404。
 */
private fun resolveWebUIIconTarget(activity: Activity, packageName: String) =
    runCatching { activity.packageManager.getApplicationInfo(packageName, 0) }.getOrNull()

fun Activity.setTaskDescription(label: String) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        @Suppress("DEPRECATION")
        setTaskDescription(ActivityManager.TaskDescription(label))
    } else {
        val taskDescription = ActivityManager.TaskDescription.Builder()
            .setLabel(label)
            .build()
        setTaskDescription(taskDescription)
    }
}

@SuppressLint("SetJavaScriptEnabled")
internal suspend fun prepareWebView(
    activity: Activity,
    moduleId: String,
    webUIState: WebUIState,
) {
    withContext(Dispatchers.IO) {
        val repo = ModuleRepositoryImpl()
        val modules = repo.getModules().getOrDefault(emptyList())
        val moduleInfo = modules.find { info -> info.id == moduleId }

        if (moduleInfo == null) {
            withContext(Dispatchers.Main) {
                webUIState.uiEvent = WebUIEvent.Error(activity.getString(R.string.no_such_module, moduleId))
            }
            return@withContext
        }

        if (!moduleInfo.hasWebUi || !moduleInfo.enabled || moduleInfo.update || moduleInfo.remove) {
            withContext(Dispatchers.Main) {
                webUIState.uiEvent = WebUIEvent.Error(activity.getString(R.string.module_unavailable, moduleInfo.name))
            }
            return@withContext
        }

        webUIState.moduleName = moduleInfo.name
        webUIState.modDir = "/data/adb/modules/${moduleId}"

        val shell = createRootShell(true)
        webUIState.rootShell = shell

        withContext(Dispatchers.Main) {
            activity.setTaskDescription(activity.getString(R.string.app_name) + " - ${moduleInfo.name}")

            val webView = WebView(activity)
            webView.setBackgroundColor(Color.TRANSPARENT)

            val prefs = activity.getSharedPreferences("settings", Context.MODE_PRIVATE)
            WebView.setWebContentsDebuggingEnabled(prefs.getBoolean("enable_web_debugging", false))

            webView.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
            }

            val webRoot = File("${webUIState.modDir}/webroot")
            val webViewAssetLoader = WebViewAssetLoader.Builder()
                .setDomain(WEB_DOMAIN)
                .addPathHandler(
                    "/",
                    SuFilePathHandler(
                        activity,
                        webRoot,
                        shell,
                        { webUIState.currentInsets },
                        { enable -> webUIState.isInsetsEnabled = enable })
                )
                .build()

            // WebViewClient
            webView.webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                    webUIState.onPageStarted(view, url)
                    super.onPageStarted(view, url, favicon)
                }

                // 只放行本地资产域 / ksu:// 内部协议 / 分片下载内部主机；外链导航一律交外部浏览器。
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    return overrideNavigation(view, request.url)
                }

                @Deprecated("Deprecated in API 24, kept for older WebView implementations")
                override fun shouldOverrideUrlLoading(view: WebView, url: String?): Boolean {
                    return overrideNavigation(view, Uri.parse(url))
                }

                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    val url = request.url

                    BlobDownloadHandler.shouldInterceptRequest(request)?.let { return it }

                    if (url.scheme.equals(KSU_SCHEME, ignoreCase = true) && url.host.equals(ICON_HOST, ignoreCase = true)) {
                        val packageName = url.path?.substring(1)
                        if (!packageName.isNullOrEmpty()) {
                            val appInfo = resolveWebUIIconTarget(activity, packageName)
                            if (appInfo != null) {
                                val icon = AppIconCache.loadIconSync(activity, appInfo.withMainUserUid(activity), 512)
                                val stream = ByteArrayOutputStream()
                                icon.compress(Bitmap.CompressFormat.PNG, 100, stream)
                                return WebResourceResponse(
                                    "image/png", null, 200, "OK",
                                    mapOf("Access-Control-Allow-Origin" to "*"),
                                    ByteArrayInputStream(stream.toByteArray())
                                )
                            } else {
                                // 查不到只是一句 404，页面拿不到任何线索：留一条日志，
                                // 真机上「图标不显示」时能一眼分清是包不可见还是包名写错
                                Log.w(TAG, "ksu://icon: 取不到 $packageName 的 ApplicationInfo（可能已卸载或被包可见性挡住）")
                                val errorMsg = "No such package"
                                val errorStream = ByteArrayInputStream(errorMsg.toByteArray(Charsets.UTF_8))
                                return WebResourceResponse(
                                    "text/plain",
                                    "utf-8",
                                    404,
                                    "Not Found",
                                    mapOf("Access-Control-Allow-Origin" to "*"),
                                    errorStream
                                )
                            }
                        }
                    }
                    return webViewAssetLoader.shouldInterceptRequest(url)
                }

                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                    // 单页路由（pushState / hash）不会重新触发 onPageStarted，这里补一次 URL 快照。
                    webUIState.updateCurrentUrl(url)
                    webUIState.webCanGoBack = view?.canGoBack() ?: false
                    if (webUIState.isInsetsEnabled) webUIState.webView?.evaluateJavascript(webUIState.currentInsets.js, null)
                    view?.evaluateJavascript(loadDownloadJs(activity), null)
                    super.doUpdateVisitedHistory(view, url, isReload)
                }

                override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                    // 渲染进程被系统回收或崩溃时返回 true 接管善后，否则整个 App 会跟着闪退。
                    // WebUI 已无法继续渲染：复用既有错误事件提示并关闭页面，由页面销毁流程清理旧 WebView。
                    webUIState.uiEvent = WebUIEvent.Error(
                        activity.getString(R.string.module_webui_renderer_gone)
                    )
                    return true
                }
            }

            // WebChromeClient
            webView.webChromeClient = object : WebChromeClient() {
                override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                    if (message == null || result == null) return false
                    webUIState.uiEvent = WebUIEvent.ShowAlert(message, result)
                    return true
                }

                override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                    if (message == null || result == null) return false
                    webUIState.uiEvent = WebUIEvent.ShowConfirm(message, result)
                    return true
                }

                override fun onJsPrompt(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    defaultValue: String?,
                    result: JsPromptResult?
                ): Boolean {
                    if (message == null || result == null || defaultValue == null) return false
                    webUIState.uiEvent = WebUIEvent.ShowPrompt(message, defaultValue, result)
                    return true
                }

                override fun onShowFileChooser(
                    webView: WebView?, filePathCallback: ValueCallback<Array<Uri>>?, fileChooserParams: FileChooserParams?
                ): Boolean {
                    webUIState.filePathCallback?.onReceiveValue(null)
                    webUIState.filePathCallback = filePathCallback

                    val intent = fileChooserParams?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply { type = "*/*" }
                    if (fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
                        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }
                    webUIState.uiEvent = WebUIEvent.ShowFileChooser(intent)
                    return true
                }
            }

            // JS Interface
            val webviewInterface = WebViewInterface(webUIState)
            val downloadInterface = WebUIDownloadInterface(webUIState)
            webUIState.webViewInterface = webviewInterface
            webUIState.downloadInterface = downloadInterface
            webUIState.webView = webView
            webView.addJavascriptInterface(webviewInterface, "ksu")
            webView.addJavascriptInterface(downloadInterface, "ksu_download")
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(
                    webView,
                    RETAIN_BRIDGE_WRAPPERS,
                    setOf("https://$WEB_DOMAIN"),
                )
            }
            webView.setDownloadListener { url, _, _, _, _ ->
                if (Uri.parse(url).host != INTERNAL_BLOB_DOWNLOAD_HOST) {
                    downloadInterface.openExternal(url)
                }
            }
            webView.evaluateJavascript(loadDownloadJs(activity), null)
            webUIState.uiEvent = WebUIEvent.WebViewReady
        }
    }
}
