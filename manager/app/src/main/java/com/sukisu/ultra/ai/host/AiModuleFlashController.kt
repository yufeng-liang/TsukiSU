package com.sukisu.ultra.ai.host

import android.net.Uri
import com.sukisu.ultra.ai.api.AiModuleCleanupResult
import com.sukisu.ultra.ai.api.AiModuleFlashService
import com.sukisu.ultra.ai.api.AiModuleFlashPreview
import com.sukisu.ultra.ai.api.AiModuleFlashState
import com.sukisu.ultra.ai.api.AiModuleScanResult
import com.sukisu.ultra.data.repository.isSoftRebootPreferred
import com.sukisu.ultra.ui.util.reboot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * [AiModuleFlashService] 的宿主实现。
 *
 * 这一层只做三件事：把契约调用转给 [ModuleFlashManager]、把状态流转成界面能订阅的回调、
 * 以及重启/软重启这类需要读设置的动作。真正的刷入逻辑都在 Manager 里。
 */
object AiModuleFlashController : AiModuleFlashService {

    override fun current(): AiModuleFlashState? = ModuleFlashManager.state.value

    override fun observe(listener: (AiModuleFlashState?) -> Unit): AutoCloseable {
        // Compose 侧要求回调在主线程，这里固定用 Main.immediate。
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val job: Job = scope.launch {
            ModuleFlashManager.state.collect { listener(it) }
        }
        return AutoCloseable {
            job.cancel()
            scope.cancel()
        }
    }

    override suspend fun startLocal(uri: Uri?, rawPath: String?, displayName: String): String =
        ModuleFlashManager.startLocal(uri, rawPath, displayName)

    override suspend fun scanLocal(uri: Uri?, rawPath: String?): AiModuleScanResult =
        ModuleFlashManager.scanLocal(uri, rawPath)

    override suspend fun startUrl(url: String, displayName: String): String =
        ModuleFlashManager.startUrl(url, displayName)

    override suspend fun startRepo(module: String, version: String?, displayName: String): String =
        ModuleFlashManager.startRepo(module, version, displayName)

    override suspend fun previewRepo(module: String, version: String?): AiModuleFlashPreview =
        ModuleFlashManager.previewRepo(module, version)

    override suspend fun await(id: String): String = ModuleFlashManager.await(id)

    override fun cancel(id: String): Boolean = ModuleFlashManager.cancel(id)

    override suspend fun uninstallResidue(moduleId: String): AiModuleCleanupResult =
        ModuleFlashManager.uninstallResidue(moduleId)

    override fun softRebootPreferred(): Boolean = isSoftRebootPreferred()

    override suspend fun reboot(): String {
        val soft = isSoftRebootPreferred()
        reboot(if (soft) "soft_reboot" else "")
        return if (soft) "Requested a soft restart." else "Requested a reboot."
    }
}
