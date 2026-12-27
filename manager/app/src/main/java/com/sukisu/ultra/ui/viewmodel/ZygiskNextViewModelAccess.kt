package com.sukisu.ultra.ui.viewmodel

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * 挂在 Activity 作用域上的 Zygisk Next 推荐栏 ViewModel。
 *
 * 下载/刷入/重启状态都靠设备事实恢复，但下载协程与进度回调要跟着当前会话走：
 * 挂到 Activity 后，离开 Root 与安全页、进入刷入页再返回都不会把正在下载的任务取消掉，
 * 回到页面时直接看到最新进度或「已下载」状态。
 */
@Composable
fun sharedZygiskNextViewModel(): ZygiskNextViewModel {
    val activityOwner = LocalActivity.current as? ViewModelStoreOwner
    return if (activityOwner != null) {
        viewModel(viewModelStoreOwner = activityOwner)
    } else {
        viewModel()
    }
}