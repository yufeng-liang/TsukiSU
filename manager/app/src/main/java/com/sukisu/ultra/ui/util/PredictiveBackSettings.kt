package com.sukisu.ultra.ui.util

import android.app.Activity
import android.os.Build
import com.sukisu.ultra.KernelSUApplication
import com.sukisu.ultra.data.repository.SettingsRepository

/**
 * 预测性返回开关的唯一修改入口：写偏好、同步当前进程的 ApplicationInfo 标记，
 * 并在值真正变化时重建当前 Activity，让新的 Window/OnBackInvokedDispatcher 读取到新标记。
 *
 * 手动设置页、AI 设置/主题指令、主题包导入与自适应主题恢复都必须走这里，避免只有部分路径
 * 需要冷启动才生效。没有 Context 的调用方传 `activity = null`，由 Application 跟踪的前台
 * Activity 兜底。
 */
object PredictiveBackSettings {

    fun apply(repo: SettingsRepository, enabled: Boolean, activity: Activity? = null) {
        val changed = repo.enablePredictiveBack != enabled
        repo.enablePredictiveBack = enabled
        KernelSUApplication.applyPredictiveBackFlag(enabled)
        // 低于 Android 14 时 ApplicationInfo 标记同步本身是空操作，重建 Activity 没有意义。
        if (changed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            KernelSUApplication.recreateCurrentActivity(activity)
        }
    }
}