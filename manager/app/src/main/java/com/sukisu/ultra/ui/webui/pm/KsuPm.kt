package com.sukisu.ultra.ui.webui.pm

import android.content.pm.ApplicationInfo
import android.net.Uri
import android.util.Log
import android.webkit.JavascriptInterface
import androidx.core.content.pm.PackageInfoCompat
import com.sukisu.ultra.data.model.InstalledPackage
import com.sukisu.ultra.ui.webui.isLocalWebUiUrl
import com.sukisu.ultra.ui.webui.webUIPackages
import org.json.JSONArray
import org.json.JSONObject

object KsuPm {
    private const val KSU_PM_VERSION = 1
    private const val TAG = "KsuPm"

    /** 由 [WebViewInterface] 注入：主线程缓存的当前页面 URL，供来源复核（桥线程不能读 WebView）。 */
    internal var urlProvider: (() -> String?)? = null

    /** 桥侧兜底：当前页面必须是本地资产域；URL 未定（首帧）时保守放行。 */
    private fun originAllowed(): Boolean {
        val url = urlProvider?.invoke() ?: return true
        return isLocalWebUiUrl(Uri.parse(url))
    }

    @JavascriptInterface
    fun version(): Int = KSU_PM_VERSION

    /** 包名列表，口径与 [webUIPackages] 一致：含纯资源包，跳过资源覆盖包。 */
    internal fun packageNames(type: String): List<String> {
        val filter = type.lowercase()
        return webUIPackages()
            .filter {
                val flags = it.applicationInfo.flags
                when (filter) {
                    "system" -> (flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    "user" -> (flags and ApplicationInfo.FLAG_SYSTEM) == 0
                    else -> true
                }
            }
            .map { it.packageName }
    }

    @JavascriptInterface
    fun listPackages(type: String): String {
        if (!originAllowed()) return JSONArray().toString()
        return JSONArray(packageNames(type).distinct().sorted()).toString()
    }

    @JavascriptInterface
    fun getPackagesInfo(packageNamesJson: String): String {
        if (!originAllowed()) return JSONArray().toString()
        val packageNames = runCatching { JSONArray(packageNamesJson) }.getOrElse {
            Log.w(TAG, "Rejected malformed package names JSON", it)
            return JSONArray().toString()
        }
        val appsByPackage = webUIPackages().groupBy { it.packageName }
        val jsonArray = JSONArray()
        for (i in 0 until packageNames.length()) {
            val pkgName = runCatching { packageNames.getString(i) }.getOrNull() ?: continue
            val matches = appsByPackage[pkgName]
            if (matches.isNullOrEmpty()) {
                val error = JSONObject()
                error.put("packageName", pkgName)
                error.put("error", "Package not found or inaccessible")
                jsonArray.put(error)
                continue
            }
            for (pkg in matches.sortedBy { it.uid }) {
                jsonArray.put(buildInfo(pkg).put("userId", pkg.uid / 100000))
            }
        }
        return jsonArray.toString()
    }

    internal fun buildInfo(app: InstalledPackage): JSONObject {
        val pkg = app.packageInfo
        return JSONObject().apply {
            put("packageName", pkg.packageName)
            put("versionName", pkg.versionName ?: "")
            put("versionCode", PackageInfoCompat.getLongVersionCode(pkg))
            put("appLabel", app.label)
            put("isSystem", (app.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0)
            put("uid", app.uid)
        }
    }
}