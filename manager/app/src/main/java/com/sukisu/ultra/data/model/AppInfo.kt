package com.sukisu.ultra.data.model

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import com.sukisu.ultra.Natives

const val WEBVIEW_ZYGOTE_UID = 1053
const val WEBVIEW_ZYGOTE_PROFILE_KEY = "webview_zygote"

/**
 * 一个已安装包的「WebUI 视图」：只有包信息与 label，不带超级用户 profile。
 *
 * 模块 WebUI 的包查询接口要能列出任意已安装包（包括没有 dex 的纯资源包），
 * 而 [AppInfo] 是超级用户列表的模型，必须带 profile、只收有代码的包，
 * 两者口径不同，所以单独拆一个轻量类型。
 */
class InstalledPackage(
    val packageInfo: PackageInfo,
    val applicationInfo: ApplicationInfo,
    pm: PackageManager,
) {
    val packageName: String get() = packageInfo.packageName
    val uid: Int get() = applicationInfo.uid
    val label: String by lazy { applicationInfo.loadLabel(pm).toString() }
}

@Parcelize
data class AppInfo(
    val label: String,
    val packageInfo: PackageInfo,
    val profile: Natives.Profile?,
    val profileKey: String = packageInfo.packageName,
    val special: Boolean = false,
) : Parcelable {
    val packageName: String
        get() = packageInfo.packageName

    val displayIdentifier: String
        get() = if (special) profileKey else packageName
    val uid: Int
        // 上层（superuser 列表）构造 AppInfo 前已经过滤掉 applicationInfo 为 null 的包，
        // 这里再兜一层 -1：宁可让条目进不了任何 UID 分组，也不在 getter 里抛异常把整页打崩。
        get() = packageInfo.applicationInfo?.uid ?: -1

    val isWebViewZygote: Boolean
        get() = special && uid == WEBVIEW_ZYGOTE_UID

    val allowSu: Boolean
        get() = !isWebViewZygote && profile != null && profile.allowSu
    val hasCustomProfile: Boolean
        get() {
            if (profile == null) {
                return false
            }

            return if (isWebViewZygote) {
                !profile.nonRootUseDefault
            } else if (profile.allowSu) {
                !profile.rootUseDefault
            } else {
                !profile.nonRootUseDefault
            }
        }
}
