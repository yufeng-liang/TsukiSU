package com.sukisu.ultra.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.sukisu.ultra.R
import com.sukisu.ultra.data.registry.DownloadVerificationException
import com.sukisu.ultra.data.script.ReleasedException
import com.sukisu.ultra.data.script.ScriptCommand
import com.sukisu.ultra.data.script.ScriptPackageException
import com.sukisu.ultra.data.script.ScriptRepository
import com.sukisu.ultra.data.script.UnverifiedScriptException
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.screen.scriptrun.ScriptRunArg
import com.sukisu.ultra.ui.screen.scriptrun.ScriptRunPhase
import com.sukisu.ultra.ui.screen.scriptrun.ScriptRunUiState
import com.sukisu.ultra.ui.util.removeAsRoot
import com.sukisu.ultra.ui.util.runOneshotScript
import java.util.UUID


class ScriptRunViewModel : ViewModel() {

    private val _state = MutableStateFlow(ScriptRunUiState())
    val state: StateFlow<ScriptRunUiState> = _state.asStateFlow()

    
    val logContent = StringBuilder()

    private var visit: String? = null
    private var prepareJob: Job? = null

    /** 正在执行的脚本协程：便于取消与超时收尾。 */
    private var runJob: Job? = null

    
    @Volatile
    private var owner: String? = null

    /**
     * Prepares [arg] once per page visit ([visit] survives configuration changes, so a
     * finished run stays on screen after a rotation but a new visit starts over).
     */
    fun load(arg: ScriptRunArg, visit: String) {
        if (this.visit == visit || _state.value.phase == ScriptRunPhase.RUNNING) return
        this.visit = visit
        synchronized(logContent) { logContent.setLength(0) }
        _state.value = ScriptRunUiState(displayName = arg.displayName, offerInstall = arg.offerInstall)
        releaseExtraction()
        val token = UUID.randomUUID().toString()
        owner = token
        prepareJob = viewModelScope.launch {
            runCatching { ScriptRepository.prepare(arg.uri, arg.registryId, token) }
                .onSuccess { prepared ->
                    // Superseded or left: releaseExtraction() already released this token.
                    if (owner != token) return@onSuccess
                    val values = prepared.params.defaults
                    val lastRun = withContext(Dispatchers.IO) { ScriptRepository.history.last(prepared.manifest.id) }
                    _state.update {
                        it.copy(
                            phase = ScriptRunPhase.READY,
                            prepared = prepared,
                            values = values,
                            errors = prepared.params.validate(values),
                            lastRun = lastRun,
                        )
                    }
                }
                .onFailure { e ->
                    if (e is CancellationException) throw e
                    if (e is ReleasedException || owner != token) return@onFailure
                    Log.w(TAG, "cannot prepare script ${arg.uri}", e)
                    _state.update { it.copy(phase = ScriptRunPhase.FAILED, error = errorMessage(e)) }
                }
        }
    }

    fun setValue(key: String, value: String) {
        _state.update { s ->
            val prepared = s.prepared ?: return@update s
            if (s.phase != ScriptRunPhase.READY) return@update s
            val values = s.values + (key to value)
            s.copy(values = values, errors = prepared.params.validate(values))
        }
    }

    fun run() {
        val current = _state.value
        val prepared = current.prepared ?: return
        if (!current.canRun) return
        val dir = prepared.dir.absolutePath
        val token = owner ?: return
        val command = try {
            ScriptCommand.build(
                dir,
                ScriptCommand.environment(ScriptRepository.hostInfo(), prepared.manifest.id, dir, prepared.params, current.values),
            )
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "invalid parameters", e)
            return
        }
        _state.update { it.copy(phase = ScriptRunPhase.RUNNING, output = "") }
        runJob = viewModelScope.launch {
            var text = ""
            var exitCode: Int? = null
            var timedOut = false
            var canceled = false
            try {
                // 封顶 90 秒：慢脚本/卡死的 shell 不能把页面一直锁在转圈态。
                val code = withTimeoutOrNull(RUN_TIMEOUT_MS) {
                    withContext(Dispatchers.IO) {
                        runOneshotScript(
                            command = command,
                            onStdout = { line ->
                                val tempText = "$line\n"
                                text = if (tempText.startsWith("\u001b[H\u001b[J")) { // clear command
                                    tempText.substring(6)
                                } else {
                                    text + tempText
                                }
                                _state.update { it.copy(output = text) }
                                synchronized(logContent) { logContent.append(line).append('\n') }
                            },
                            onStderr = { line ->
                                synchronized(logContent) { logContent.append(line).append('\n') }
                            },
                        )
                    }
                }
                if (code == null) {
                    // withTimeoutOrNull 到点返回 null：判定超时。
                    timedOut = true
                } else {
                    exitCode = code
                    ScriptRepository.recordRun(prepared, code)
                }
            } catch (e: CancellationException) {
                // 取消（用户点停止）不算超时；协程取消语义要保留，异常继续向上抛。
                if (e !is TimeoutCancellationException) canceled = true
                throw e
            } finally {
                // 无论成功/超时/取消都清理：脚本可能在目录里留下 root 属主文件，令牌也要释放。
                runCatching { removeAsRoot(dir) }
                    .onSuccess { removed -> if (!removed) Log.w(TAG, "cannot remove $dir") }
                    .onFailure { Log.w(TAG, "cannot remove $dir", it) }
                ScriptRepository.release(token)
                if (owner == token) owner = null
                // 终态在 finally 落：取消/超时打断后也要退出 RUNNING，不能一直转圈锁死返回。
                _state.update {
                    it.copy(
                        phase = ScriptRunPhase.FINISHED,
                        exitCode = exitCode,
                        timedOut = timedOut,
                        canceled = canceled,
                        lastRun = ScriptRepository.history.last(prepared.manifest.id),
                    )
                }
                runJob = null
            }
        }
    }

    /**
     * 取消正在执行的脚本。
     *
     * 只取消后续执行与收尾：阻塞中的 root shell 可能已经发出、无法回滚，但解压目录与令牌
     * 仍由 [run] 的 finally 释放；已经产生的输出保留在日志里。
     */
    fun cancelRun() {
        val job = runJob ?: return
        if (!job.isActive) return
        job.cancel()
    }

    /**
     * The page is gone (not just recreated): drop the extraction and start over on the next
     * visit. A running script cleans up when it ends, even after the page is gone.
     */
    fun leave() {
        runJob?.cancel()
        if (_state.value.phase == ScriptRunPhase.RUNNING) return
        releaseExtraction()
        visit = null
        _state.value = ScriptRunUiState()
    }

    private fun releaseExtraction() {
        prepareJob?.cancel()
        prepareJob = null
        owner?.let(ScriptRepository::release)
        owner = null
    }

    override fun onCleared() {
        runJob?.cancel()
        if (_state.value.phase != ScriptRunPhase.RUNNING) releaseExtraction()
    }

    private fun errorMessage(e: Throwable): String {
        val res = ksuApp.resources
        return when (e) {
            is UnverifiedScriptException -> res.getString(R.string.script_error_unverified)
            is DownloadVerificationException -> res.getString(R.string.script_error_verify_failed)
            is ScriptPackageException -> when (e.reason) {
                ScriptPackageException.Reason.CORRUPT -> res.getString(R.string.script_error_corrupt)
                ScriptPackageException.Reason.UNSAFE_ENTRY -> res.getString(R.string.script_error_unsafe)
                ScriptPackageException.Reason.TOO_LARGE -> res.getString(R.string.script_error_too_large)
                ScriptPackageException.Reason.MISSING_MODULE_PROP -> res.getString(R.string.script_error_missing_prop)
                ScriptPackageException.Reason.NOT_ONESHOT -> res.getString(R.string.script_error_not_oneshot)
                ScriptPackageException.Reason.INVALID_ID -> res.getString(R.string.script_error_invalid_id)
                ScriptPackageException.Reason.ID_MISMATCH -> res.getString(R.string.script_error_id_mismatch)
                ScriptPackageException.Reason.MISSING_ACTION -> res.getString(R.string.script_error_missing_action)
                ScriptPackageException.Reason.INVALID_PARAMS ->
                    res.getString(R.string.script_error_params, e.cause?.message ?: e.message.orEmpty())
            }

            else -> res.getString(R.string.script_error_generic, e.message ?: e.javaClass.simpleName)
        }
    }

    private companion object {
        const val TAG = "ScriptRunViewModel"

        /** 脚本执行超时上限（毫秒）：到点即收尾，不再无限等待。 */
        const val RUN_TIMEOUT_MS = 90_000L
    }
}
