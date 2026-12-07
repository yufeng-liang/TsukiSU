package com.sukisu.ultra.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sukisu.ultra.R
import com.sukisu.ultra.data.model.KpmConfig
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
    private var loadJob: Job? = null
    private var operationJob: Job? = null

    fun bind(moduleId: String) {
        if (boundModuleId == moduleId && _uiState.value.module != null && !_uiState.value.finished) return
        boundModuleId = moduleId
        load()
    }

    fun refresh() {
        load()
    }

    private fun load() {
        val moduleId = boundModuleId ?: return
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    moduleId = moduleId,
                    isLoading = true,
                    error = null,
                    errorRes = null,
                    configReadFailed = false,
                    messageRes = null,
                    finished = false,
                )
            }
            val overview = repo.getModuleOverview().getOrElse { error ->
                if (error is CancellationException) throw error
                _uiState.update { it.copy(isLoading = false, error = error.localizedMessage) }
                return@launch
            }
            val module = overview.modules.firstOrNull { it.id == moduleId }
            val configResult = if (module == null) null else repo.getConfig(moduleId)
            val configError = configResult?.exceptionOrNull()
            if (configError is CancellationException) throw configError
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
                )
            }
        }
    }

    fun updateConfig(text: String) {
        _uiState.update { it.copy(configText = text, messageRes = null) }
    }

    fun setEnabled(enabled: Boolean) = runOperation {
        val moduleId = boundModuleId ?: return@runOperation
        repo.setModule(moduleId, enabled = enabled).getOrThrow()
        load()
    }

    fun setStage(stage: String) = runOperation {
        val moduleId = boundModuleId ?: return@runOperation
        repo.setModule(moduleId, stage = stage).getOrThrow()
        load()
    }

    fun setArgs(args: String) = runOperation {
        val moduleId = boundModuleId ?: return@runOperation
        repo.setModule(moduleId, args = args).getOrThrow()
        load()
    }

    fun saveConfig(context: Context, apply: Boolean) = runOperation {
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
        if (apply) refresh()
    }

    fun capture() = runOperation {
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
        refresh()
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

    fun reload() = runOperation {
        val moduleId = boundModuleId ?: return@runOperation
        repo.reloadModule(moduleId).getOrThrow()
        _uiState.update { it.copy(messageRes = R.string.kpm_detail_reloaded) }
        refresh()
    }

    fun uninstall() = runOperation {
        val moduleId = boundModuleId ?: return@runOperation
        repo.uninstallModule(moduleId).getOrThrow()
        _uiState.update { it.copy(finished = true) }
    }

    fun unload() = runOperation {
        val moduleId = boundModuleId ?: return@runOperation
        repo.unloadModule(moduleId).getOrThrow()
        _uiState.update { it.copy(finished = true) }
    }

    private fun runOperation(block: suspend () -> Unit) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(isBusy = true, error = null, messageRes = null) }
        operationJob = viewModelScope.launch {
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update { it.copy(error = error.localizedMessage) }
            } finally {
                _uiState.update { it.copy(isBusy = false) }
            }
        }
    }

    override fun onCleared() {
        loadJob?.cancel()
        operationJob?.cancel()
    }
}