package com.sukisu.ultra.ui.screen.susfs.util

import android.content.pm.PackageInfo
import com.sukisu.ultra.ui.viewmodel.SuperUserViewModel

object AppInfoCache {
    /** 缓存条目上限：超过后按 LRU 淘汰最久未访问的条目。 */
    private const val MAX_ENTRIES = 200

    /** 单条缓存有效期：超过后视为过期，下次读取时剔除。 */
    private const val TTL_MS = 30 * 60 * 1000L

    // accessOrder = true：按访问顺序维护，配合 removeEldestEntry 实现 LRU。
    private val appInfoMap = object : LinkedHashMap<String, CachedAppInfo>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedAppInfo>?): Boolean =
            size > MAX_ENTRIES
    }

    data class CachedAppInfo(
        val appName: String,
        val packageInfo: PackageInfo?,
        val drawable: android.graphics.drawable.Drawable?,
        val timestamp: Long = System.currentTimeMillis()
    )

    fun getAppInfo(packageName: String): CachedAppInfo? {
        val cached = appInfoMap[packageName] ?: return null
        if (System.currentTimeMillis() - cached.timestamp > TTL_MS) {
            appInfoMap.remove(packageName)
            return null
        }
        return cached
    }

    fun putAppInfo(packageName: String, appInfo: CachedAppInfo) {
        appInfoMap[packageName] = appInfo
    }

    fun clearCache() {
        appInfoMap.clear()
    }

    fun getAppInfoFromSuperUser(packageName: String): CachedAppInfo? {
        return SuperUserViewModel.getAppsSafely().find { it.packageName == packageName }?.let { app ->
            CachedAppInfo(appName = app.label, packageInfo = app.packageInfo, drawable = null)
        }
    }
}
