package com.sukisu.ultra.ui.component.splash

/**
 * 启动页的「每个进程只播一次」闸门。
 *
 * 桌面图标每次点击都会给 MainActivity 发一个 `FLAG_ACTIVITY_NEW_TASK` 的启动 Intent。默认的
 * standard 启动模式会在**已有的任务里再新建一个实例**，而新实例的 `savedInstanceState` 是 null，
 * 组合里的 `rememberSaveable` 带不回「已经播过」，于是启动页被重播（任务里还会越堆越多实例）。
 *
 * 所以「播过没有」不能只放在 Activity 的保存状态里，要放在进程级：
 * - [shouldShow] 只在「本进程没播过」且「不是从保存状态恢复」时才放行；
 * - [markShown] 在决定播的那一刻就记下，播到一半被重建也不会重播；
 * - [reset] 只在任务真的结束（返回键退出 / 从最近任务划掉）时调用，下次启动仍按冷启动播。
 *
 * 进程被杀（系统回收后台）后标志自然归零，但那种情况 Activity 会带着保存状态重建，
 * [shouldShow] 的第二个参数已经把它挡掉了，所以切回前台不会重播。
 */
object SplashGate {

    @Volatile
    private var shownInThisProcess = false

    /** [restoredFromSavedState]：Activity 是否是带着保存状态重建的（配置变更 / 进程被杀后恢复）。 */
    fun shouldShow(restoredFromSavedState: Boolean): Boolean =
        !shownInThisProcess && !restoredFromSavedState

    fun markShown() {
        shownInThisProcess = true
    }

    fun reset() {
        shownInThisProcess = false
    }
}
