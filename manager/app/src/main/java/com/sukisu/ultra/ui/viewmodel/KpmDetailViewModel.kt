package com.sukisu.ultra.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sukisu.ultra.R
import com.sukisu.ultra.data.repository.KpmRepository
import com.sukisu.ultra.data.repository.KpmRepositoryImpl
import com.sukisu.ultra.ui.screen.kpm.KPM_CONFIG_LIMIT
import com.sukisu.ultra.ui.screen.kpm.KpmDetailUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class KpmDetailViewModel(
    private val repo: KpmRepository = KpmRepositoryImpl(),
) : ViewModel() {
    private val _uiState = MutableStateFlow(KpmDetailUiState())
    val uiState: StateFlow<KpmDetailUiState> = _uiState.asStateFlow()

    private var boundModuleId: String? = null

    // 加载与操作共用同一个任务槽：新任务启动前先取消旧任务，避免并发加载/保存互相覆盖。
    private var activeJob: Job? = null

    // 任务代号：旧任务返回时用它判断自己是否已被新任务取代，过期结果一律丢弃，不回写界面状态。
    private var generation = 0

    fun bind(moduleId: String) {
        if (boundModuleId == moduleId && _uiState.value.module != null && !_uiState.value.finished) return
        boundModuleId = moduleId
        // 详情页不是独立导航目的地，离开时不会清理 ViewModel；先同步复位，
        // 避免旧的 finished=true 在重组首帧触发 LaunchedEffect 直接返回列表。
        if (_uiState.value.finished) _uiState.update { it.copy(finished = false) }
        load()
    }

    fun refresh() {
        load()
    }

    /** 开启新一代任务：取消上一个任务并递增代号，返回本任务代号。 */
    private fun nextGeneration(): Int {
        activeJob?.cancel()
        activeJob = null
        generation += 1
        return generation
    }

    private fun isCurrent(gen: Int): Boolean = gen == generation

    private fun load() {
        val moduleId = boundModuleId ?: return
        // 有操作在跑时不抢占任务槽，避免打断正在进行的保存/卸载
        if (_uiState.value.isBusy) return
        val gen = nextGeneration()
        activeJob = viewModelScope.launch {
            try {
                loadData(moduleId, gen, clearMessage = true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (isCurrent(gen)) _uiState.update { it.copy(error = error.localizedMessage) }
            } finally {
                if (isCurrent(gen)) _uiState.update { it.copy(isLoading = false) }
            }
        }
    }

    /** 拉取模块概览与配置；作为挂起函数供加载任务与操作任务共用，自身不占用任务槽。 */
    private suspend fun loadData(moduleId: String, gen: Int, clearMessage: Boolean) {
        _uiState.update {
            it.copy(
                moduleId = moduleId,
                isLoading = true,
                error = null,
                errorRes = null,
                configReadFailed = false,
                messageRes = if (clearMessage) null else it.messageRes,
                finished = false,
            )
        }
        val overview = repo.getModuleOverview().getOrElse { error ->
            if (error is CancellationException) throw error
            if (isCurrent(gen)) {
                _uiState.update { it.copy(isLoading = false, error = error.localizedMessage) }
            }
            return
        }
        if (!isCurrent(gen)) return
        val module = overview.modules.firstOrNull { it.id == moduleId }
        val configResult = if (module == null) null else repo.getConfig(moduleId)
        val configError = configResult?.exceptionOrNull()
        if (configError is CancellationException) throw configError
        if (!isCurrent(gen)) return
        val config = configResult?.getOrNull()
        _uiState.update {
            it.copy(
                moduleId = moduleId,
                module = module,
                configText = config?.content.orEmpty(),
                originalConfig = config?.content.orEmpty(),
                configExists = config?.exists == true,
                configSupported = overview.configSupported,
                configReadFailed = configError != null,
                isLoading = false,
                error = configError?.localizedMessage,
                errorRes = if (module == null) R.string.kpm_detail_not_installed else null,
                degraded = overview.degraded,
            )
        }
    }

    fun updateConfig(text: String) {
        _uiState.update { it.copy(configText = text, messageRes = null) }
    }

    fun setEnabled(enabled: Boolean) = runOperation { gen ->
        val moduleId = boundModuleId ?: return@runOperation
        repo.setModule(moduleId, enabled = enabled).getOrThrow()
        loadData(moduleId, gen, clearMessage = false)
    }

    fun setStage(stage: String) = runOperation { gen ->
        val moduleId = boundModuleId ?: return@runOperation
        repo.setModule(moduleId, stage = stage).getOrThrow()
        loadData(moduleId, gen, clearMessage = false)
    }

    fun setArgs(args: String) = runOperation { gen ->
        val moduleId = boundModuleId ?: return@runOperation
        repo.setModule(moduleId, args = args).getOrThrow()
        loadData(moduleId, gen, clearMessage = false)
    }

    fun saveConfig(context: Context, apply: Boolean) = runOperation { gen ->
        val moduleId = boundModuleId ?: return@runOperation
        val state = _uiState.value
        require(state.configSupported) { "KPM configuration is not supported" }
        require(!state.configReadFailed) { "KPM configuration could not be read" }
        val text = state.configText
        require(text.toByteArray().size <= KPM_CONFIG_LIMIT) {
            "KPM configuration exceeds the 64 KiB limit"
        }
        repo.setConfig(context, moduleId, text, apply).getOrThrow()
        val config = repo.getConfig(moduleId).getOrThrow()
        _uiState.update {
            it.copy(
                configText = config.content,
                originalConfig = config.content,
                configExists = config.exists,
                configReadFailed = false,
                messageRes = if (apply) R.string.kpm_detail_saved_applied else R.string.kpm_detail_saved,
            )
        }
        if (apply) loadData(moduleId, gen, clearMessage = false)
    }

    fun capture() = runOperation { gen ->
        val moduleId = boundModuleId ?: return@runOperation
        // 抓取只是把当前运行配置快照到 /data/adb/kpm/config，不能重载模块。
        repo.captureConfig(moduleId, apply = false).getOrThrow()
        val config = repo.getConfig(moduleId).getOrThrow()
        _uiState.update {
            it.copy(
                configText = config.content,
                originalConfig = config.content,
                configExists = config.exists,
                configReadFailed = false,
                messageRes = R.string.kpm_detail_captured,
            )
        }
        loadData(moduleId, gen, clearMessage = false)
    }

    fun clearConfig() = runOperation {
        val moduleId = boundModuleId ?: return@runOperation
        repo.clearConfig(moduleId).getOrThrow()
        _uiState.update {
            it.copy(
                configText = "",
                originalConfig = "",
                configExists = false,
                configReadFailed = false,
                messageRes = R.string.kpm_detail_cleared,
            )
        }
    }

    fun reload() = runOperation { gen ->
        val moduleId = boundModuleId ?: return@runOperation
        repo.reloadModule(moduleId).getOrThrow()
        _uiState.update { it.copy(messageRes = R.string.kpm_detail_reloaded) }
        loadData(moduleId, gen, clearMessage = false)
    }

    fun uninstall() = runOperation {
        val moduleId = boundModuleId ?: return@runOperation
        repo.uninstallModule(moduleId).getOrThrow()
        _uiState.update { it.copy(finished = true) }
    }

    fun unload() = runOperation { gen ->
        val moduleId = boundModuleId ?: return@runOperation
        repo.unloadModule(moduleId).getOrThrow()
        _uiState.update { it.copy(messageRes = R.string.kpm_unloaded) }
        // Unload 只卸载运行时，模块仍然安装；留在详情页并刷新状态，不要触发返回。
        loadData(moduleId, gen, clearMessage = false)
    }

    /** 操作任务与加载任务共用任务槽：isBusy 与 isLoading 都从同一个 activeJob 派生，不会各管一段。 */
    private fun runOperation(block: suspend (gen: Int) -> Unit) {
        if (_uiState.value.isBusy) return
        val gen = nextGeneration()
        _uiState.update { it.copy(isBusy = true, error = null, messageRes = null) }
        activeJob = viewModelScope.launch {
            try {
                block(gen)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (isCurrent(gen)) _uiState.update { it.copy(error = error.localizedMessage) }
            } finally {
                if (isCurrent(gen)) _uiState.update { it.copy(isBusy = false, isLoading = false) }
            }
        }
    }

    override fun onCleared() {
        activeJob?.cancel()
        activeJob = null
    }
}
