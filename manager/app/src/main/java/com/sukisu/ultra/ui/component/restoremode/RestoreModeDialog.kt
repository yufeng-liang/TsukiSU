package com.sukisu.ultra.ui.component.restoremode

import androidx.compose.runtime.Composable
import com.sukisu.ultra.data.backup.RestoreMode
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import kotlinx.coroutines.CompletableDeferred

/**
 * 一次「问恢复方式」的等待单。
 *
 * 弹窗是声明式的（[RestoreModeDialog] 由状态驱动显示），而调用点在协程里等结果，
 * 两边靠这个对象接上：界面确认时 [finish]，协程在 [await] 上拿到模式或 null（取消）。
 */
class RestoreModeRequest(val hasPartition: Boolean) {
    private val result = CompletableDeferred<RestoreMode?>()

    fun finish(mode: RestoreMode?) {
        result.complete(mode)
    }

    suspend fun await(): RestoreMode? = result.await()
}

/**
 * 「这次恢复怎么对待本机已有的东西」——兼容 / 覆盖二选一。
 *
 * 每次点恢复都要问一次（不是一次设置长期生效）：同一份归档，有时只想把缺的补上，
 * 有时就是要把机器拉回快照那一刻，选错了后果差很远，不该被一个持久开关记住。
 *
 * 两种模式对**所有可恢复项**统一生效，唯一的例外是分区快照（见 [hasPartition] 提示）。
 */
@Composable
fun RestoreModeDialog(
    show: Boolean,
    hasPartition: Boolean,
    onDismissRequest: () -> Unit,
    onConfirm: (RestoreMode) -> Unit,
) {
    when (LocalUiMode.current) {
        UiMode.Miuix -> RestoreModeDialogMiuix(show, hasPartition, onDismissRequest, onConfirm)
        UiMode.Material -> RestoreModeDialogMaterial(show, hasPartition, onDismissRequest, onConfirm)
    }
}
