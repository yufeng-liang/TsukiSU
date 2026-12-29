@file:Suppress("RETURN_VALUE_NOT_USED")

package com.sukisu.ultra.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sukisu.ultra.data.column.ColumnCheckIds
import com.sukisu.ultra.data.column.ColumnKeyboxFetcher
import com.sukisu.ultra.data.column.ColumnModuleFetcher
import com.sukisu.ultra.data.column.ColumnRollbackReport
import com.sukisu.ultra.data.column.ColumnRollbackStore
import com.sukisu.ultra.data.column.ColumnHealthCache
import com.sukisu.ultra.data.column.ColumnKeyboxCache
import com.sukisu.ultra.data.column.ColumnHealthReport
import com.sukisu.ultra.data.column.ColumnPreflight
import com.sukisu.ultra.data.column.ColumnPreflightAction
import com.sukisu.ultra.data.column.ColumnPreflightItem
import com.sukisu.ultra.data.column.ColumnProgressEntry
import com.sukisu.ultra.data.column.ColumnProgressStore
import com.sukisu.ultra.data.column.ColumnRootIo
import com.sukisu.ultra.data.column.ColumnRunContext
import com.sukisu.ultra.data.column.ColumnSelfCheckRunner
import com.sukisu.ultra.data.column.ColumnSelfCheckRunnerImpl
import com.sukisu.ultra.data.column.ColumnStepConfirm
import com.sukisu.ultra.data.column.ColumnStepResult
import com.sukisu.ultra.data.column.ColumnStepRunner
import com.sukisu.ultra.data.column.ColumnStepRunnerImpl
import com.sukisu.ultra.data.column.ColumnStepStatus
import com.sukisu.ultra.data.column.ColumnStepUiState
import com.sukisu.ultra.data.column.ColumnWizardUiState
import com.sukisu.ultra.data.column.isValidColumnModuleId
import com.sukisu.ultra.data.model.RepoColumnStep
import com.sukisu.ultra.data.model.externalAppPackage
import com.sukisu.ultra.data.model.needsKeybox
import com.sukisu.ultra.data.model.RepoColumnTopic
import com.sukisu.ultra.R
import com.sukisu.ultra.ksuApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * 专栏执行向导的 ViewModel。
 *
 * 这里只做状态编排，设备操作全部交给 [ColumnStepRunner] / [ColumnSelfCheckRunner] /
 * [ColumnRollbackStore]。三条硬约束：
 * 1. 同一时刻只允许一步在跑（[runningStep] 守卫），避免两条 root 命令抢同一个文件；
 * 2. 任何一步失败就停在原地，不自动跑下一步，也不替用户「重试一下试试」；
 * 3. 回滚账本必须与执行器共用同一个 [ColumnRollbackStore] 实例，否则记录不上账。
 *
 * @param keyboxFetcher 密钥材料现拉器；专题不需要 keybox 时不会被调用
 * @param rollbackStore 回滚账本，同时注入给执行器，保证记账与回滚看到的是同一份记录
 */
class ColumnWizardViewModel(
    private val keyboxFetcher: ColumnKeyboxFetcher = ColumnKeyboxFetcher(),
    private val rollbackStore: ColumnRollbackStore = ColumnRollbackStore(),
    private val stepRunner: ColumnStepRunner = ColumnStepRunnerImpl(
        fetcher = ColumnModuleFetcher(),
        rollback = rollbackStore,
    ),
    private val selfCheck: ColumnSelfCheckRunner = ColumnSelfCheckRunnerImpl(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(ColumnWizardUiState())
    val uiState: StateFlow<ColumnWizardUiState> = _uiState.asStateFlow()

    /**
     * 设备状态被改了之后，统一在这里作废内存缓存：体检结论（探针读设备）与预取的密钥材料
     * 都不能再沿用旧值。执行完步骤、回滚、换/写密钥后都要走这一个入口，别在各处零散调。
     */
    private fun invalidateStepCaches() {
        ColumnHealthCache.invalidate()
        ColumnKeyboxCache.invalidate()
    }

    /** 体检是否在跑：重复进专题不该并发开两条 root shell。 */
    private var healthRunning = false

    /** 当前专题所属的专栏 id；进度 key 带上它，避免不同专栏里的同名专题互相串进度。 */
    private var columnId: String? = null

    /** 当前专题，[runStep] 需要把它一起交给执行器（步骤共享专题级的 keybox 信息）。 */
    private var topic: RepoColumnTopic? = null

    /** 校验通过的密钥材料正文；没拉取、没校验通过一律为 null。 */
    private var keyboxContent: String? = null

    /** 同一条向导只允许一个步骤在跑。 */
    private var runningStep = false

    /** 一键执行的后台任务；界面上的「停止执行」用它取消后续步骤。 */
    private var runAllJob: Job? = null

    /**
     * 重启倒计时期间用户的选择：true = 立刻重启，false = 稍后自己重启。
     *
     * 只有 [confirmRebootBeforeRunning] 在等的时候非空。
     */
    private var rebootDecision: CompletableDeferred<Boolean>? = null

    /** 等待用户确认某一步的决策；只有 [confirmStepBeforeRunning] 在等的时候非空。 */
    private var stepConfirmDecision: CompletableDeferred<Boolean>? = null

    /** 已经预取过密钥的专题 id，避免重复网络请求。 */
    private var prefetchedTopicId: String? = null

    /** 密钥预取任务；续跑 / 单步执行前先等它完成，避免「密钥还没拉到」导致步骤失败。 */
    private var keyboxJob: Job? = null

    /** keybox 写入互斥：自动更新与用户点「更新密钥」可能同时发生，不能并发改同一个文件。 */
    private var keyboxUpdateRunning = false

    /**
     * 进入向导时调用。同一专栏下的同一专题重复调用不会重置已有进度（导航返回再进来还能看到上次跑到哪）。
     *
     * 进度按「专栏 id + 专题 id」区分：不同专栏里可能有同名专题（如 self-check），
     * 只按 topicId 存会让两个专栏互相覆盖进度。
     */
    fun start(columnId: String, topic: RepoColumnTopic) {
        if (this.columnId == columnId && this.topic?.id == topic.id && _uiState.value.stepStates.isNotEmpty()) return
        this.columnId = columnId
        this.topic = topic
        // 回滚账本按「专栏 + 专题」分文件，避免 A 专题的回滚误伤 B 专题装过的模块。
        rollbackStore.selectScope(columnId, topic.id)
        // 旧版全局账本没有专题作用域：升级后第一次进专题时把它整体接过来，并明确告诉用户
        // 「旧账本没有专题归属」，回滚前自己确认一遍，避免误删别的专题装过的东西。
        viewModelScope.launch {
            runCatching { rollbackStore.adoptLegacyLedgerIfNeeded() }
                .onSuccess { notice -> notice?.let { appendLog(it) } }
                .onFailure { appendLog(ksuApp.getString(R.string.mo_col_legacy_migrate_failed, it.message ?: ksuApp.getString(R.string.common_unknown_error))) }
        }
        this.keyboxContent = null
        val restored = restoreProgress(topic.id)
        // 专栏页已经预热过体检结果时首帧就能画：卡片不再每次从骨架跳成数字。
        val cachedHealth = ColumnHealthCache.peek()
        // 密钥材料同理：专栏页预热过就直接标成就绪，首帧不会闪「需要密钥材料」那张卡。
        val cachedKeybox = if (topic.needsKeybox()) ColumnKeyboxCache.peek() else null
        if (cachedKeybox != null) this.keyboxContent = cachedKeybox
        _uiState.value = ColumnWizardUiState(
            topicId = topic.id,
            keyboxReady = cachedKeybox != null,
            stepStates = topic.steps.map { step ->
                val saved = restored?.get(step.id)
                // 外部 App 检测步骤（如「跑一遍春秋」）由用户自己打开 App 完成：
                // 旧版本把它当成 verify，存过 SUCCESS 和「自检通过…」；这里强制回到待执行，
                // 否则升级上来的用户会一直看到一条已经无法复现的通过记录。
                val externalApp = step.isExternalAppStep()
                ColumnStepUiState(
                    step = step,
                    status = if (externalApp) ColumnStepStatus.PENDING else saved?.first ?: ColumnStepStatus.PENDING,
                    message = if (externalApp) "" else modernizeInstalledMessage(saved?.second.orEmpty()),
                )
            },
            // 体检要跑 root 探针；有缓存就直接用，没有才让界面从第一帧显示骨架卡。
            health = cachedHealth,
            healthScanning = cachedHealth == null,
        )
        val savedOptedIn = runCatching {
            progressPrefs().getStringSet(optedKey(topic.id), null)
        }.getOrNull()
        if (!savedOptedIn.isNullOrEmpty()) {
            _uiState.update { it.copy(optedIn = savedOptedIn.toSet()) }
        }
        if (!restored.isNullOrEmpty()) {
            val settledCount = _uiState.value.stepStates.count { it.status.isSettled }
            appendLog(ksuApp.getString(R.string.mo_col_progress_restored, settledCount))
        }
        keyboxJob = prefetchKeybox(topic)
        // 恢复出来的进度可能已经全部落定（上次做完就退出了），这时要立刻进入完成态，
        // 否则自检与回滚这两个入口永远不会出现。这条路径不弹庆祝：用户只是重新进来看一眼。
        maybeFinish(allowCelebrate = false)
        // SUCCESS 只是上次的记录；设备可能已经刷机或卸载，根目录复核要异步做，不能阻塞主线程。
        verifyRestoredInstallSteps()
        // 恢复旧进度时顺手写回一次：分母规则可能已经变过（如未勾选的可选步骤不再计数），
        // 否则主页卡片会一直显示旧的 x/y。
        if (!restored.isNullOrEmpty()) saveProgress()
        // 存量用户检测：设备上可能早就配好了一套（甚至用别的工具配的），进专题先看一眼现状。
        runHealthCheck()
        // 检测器是否已经装过：装过就不用再下载一次、界面也该按「已安装」来说话。
        detectInstalledApps(topic)
        // 上次一键执行跑到一半被重启打断：设备回来了就接着跑，用户不用再点一次。
        resumePendingRunIfAny()
        // 设备上已有的 keybox.xml 超过 7 天（或还没生成）时，后台自动拉一份新的写进去。
        // 只在专题确实需要密钥材料时做，普通配置专题不该悄悄联网。
        refreshKeyboxAge(autoUpdate = true)
    }

    /**
     * 重启后自动续跑。
     *
     * 标记是全局的一份，只有「专栏 + 专题」都与当前进入的一致时才续跑：用户在别的专题里
     * 不该被上一处的重启拖走。已全部落定、或标记过期（见 [ColumnProgressStore.peekPendingResume]）
     * 时直接清掉标记，不再执行。
     */
    private fun resumePendingRunIfAny() {
        val pending = ColumnProgressStore.peekPendingResume(ksuApp) ?: return
        // 助手发起的重启只等用户说「继续」：向导看到这种标记要让路。既不能自己开跑
        //（否则 AI 的一次 reboot 会把向导的「一键执行」顺带触发），也不能清掉标记，
        // 清了助手回来就接不上了。
        if (pending.origin == ColumnProgressStore.ORIGIN_AI) return
        if (pending.columnId != columnId || pending.topicId != topic?.id) return
        if (_uiState.value.done) {
            // 只清当前专题自己的续跑标记，避免误删其他专题尚未消费的重启标记。
            ColumnProgressStore.clearPendingResume(ksuApp, pending.columnId, pending.topicId)
            return
        }
        // 重启前最后执行的那一步（通常就是 reboot 自己）已经随这次重启完成：补记为 SUCCESS。
        // 少了这一步，恢复出来的 PENDING 会让 runAll 再次排入重启 → 再次重启 → 再次恢复，死循环。
        if (pending.lastStepId.isNotEmpty()) {
            val item = _uiState.value.stepStates.firstOrNull { it.step.id == pending.lastStepId }
            if (item != null && !item.status.isSettled) {
                updateStep(pending.lastStepId) {
                    it.copy(status = ColumnStepStatus.SUCCESS, message = ksuApp.getString(R.string.column_wizard_resume_rebooted))
                }
                appendLog(ksuApp.getString(R.string.mo_col_resume_step_done, item.step.title))
            }
        }
        appendLog(ksuApp.getString(R.string.mo_col_resume_interrupted))
        viewModelScope.launch {
            // 等密钥预取完成再续跑：否则需要 keybox 的步骤可能因为「还没拉到密钥」直接失败。
            keyboxJob?.join()
            runAll()
        }
    }

    /**
     * 扫一遍专题里 `installApp` 步骤声明的包名，看设备上是不是已经装了。
     *
     * 索引里写包名的步骤才能被提前判断（见 [com.sukisu.ultra.data.model.RepoColumnStepSource.packageName]）；
     * 没写包名的仍然只有执行时才可能知道。结果只进 [ColumnWizardUiState.installedApps]，不改善步骤状态。
     */
    private fun detectInstalledApps(topic: RepoColumnTopic) {
        val declared = topic.steps
            .filter { it.kind.trim().equals("installApp", ignoreCase = true) }
            .map { it.source.packageName.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        if (declared.isEmpty()) return
        viewModelScope.launch {
            val installed = withContext(Dispatchers.IO) { declared.filter(::packageInstalled).toSet() }
            if (installed.isEmpty()) return@launch
            _uiState.update { it.copy(installedApps = it.installedApps + installed) }
            appendLog(ksuApp.getString(R.string.column_wizard_installed_skip, installed.joinToString("、")))
        }
    }

    /**
     * 进专题时跑一次设备体检。
     *
     * 九项探针全是只读的（存在性检查、字符设备读取），不写任何文件；结果只用来在顶部提示
     * 「你之前好像已经配过一部分」，绝不因此自动跳过任何步骤——探针看不到「配置对不对」。
     */
    fun runHealthCheck(showSkeleton: Boolean = true) {
        if (healthRunning) return
        healthRunning = true
        // 先用缓存把卡片画满：专栏页预热过的话，这里一帧骨架都不会出现。
        val cached = ColumnHealthCache.peek()
        if (cached != null) {
            _uiState.update { it.copy(health = cached, healthScanning = false) }
        } else if (showSkeleton) {
            _uiState.update { it.copy(healthScanning = true) }
        } else {
            // 就地刷新（例如刚更新完密钥）：保留当前卡片内容静默重扫，不闪回骨架。
            _uiState.update { it.copy(healthScanning = false) }
        }
        viewModelScope.launch {
            try {
                // 缓存新鲜就直接复用；过期才在后台静默重扫，界面不会翻回骨架。
                // 探针是全只读的，多跑一次也不会动设备。
                val report = ColumnHealthCache.load(selfCheck)
                if (report != null) {
                    _uiState.update { it.copy(health = report) }
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                appendLog(ksuApp.getString(R.string.mo_col_health_failed, error.message ?: ksuApp.getString(R.string.common_unknown_error)))
            } finally {
                healthRunning = false
                // 无论成功还是失败都要结束扫描态，否则骨架会一直转。
                _uiState.update { it.copy(healthScanning = false) }
            }
        }
    }

    /**
     * 设备上现有 keybox 的状态。
     *
     * [exists] 为 null 表示无法确认（root 不可用、命令失败）；true/false 是明确探到的结果。
     * [ageDays] 为 -1 表示未知（文件不存在或 stat 失败），不能当作「0 天」。
     */
    private data class KeyboxFileState(val exists: Boolean?, val ageDays: Int)

    /**
     * 读设备上现有 keybox.xml 的存在性与年龄（天）。
     *
     * teesim 和 tricky_store 读同一份密钥材料，但两个模块的落盘路径不同：谁先存在就看谁。
     * 这里只读时间戳，不解密、不校验内容；用显式的 MISSING 标记区分「确实没有文件」和
     * 「root 命令失败/stat 失败」，避免把未知状态当成过期而自动覆盖用户文件。
     */
    private suspend fun keyboxFileState(): KeyboxFileState = withContext(Dispatchers.IO) {
        // 注意：这条命令通过 ColumnRootIo 跑在进程级共享 root shell（KsuCli.SHELL）里，
        // 顶层不能出现 exit/exec，否则会把共享 shell 本身结束掉，之后整个 App 的 root 状态
        // 都会失效（首页报「获取 Root 失败」、底栏降级）。这里用标记位 + break 提前结束循环。
        val command = "found=0; for f in /data/adb/teesim/keybox.xml /data/adb/tricky_store/keybox.xml; do " +
            "if [ -f \"\$f\" ]; then stat -c %Y \"\$f\"; found=1; break; fi; done; " +
            "[ \"\$found\" = 1 ] || echo MISSING"
        val outcome = ColumnRootIo.exec(command)
        if (!outcome.isSuccess) return@withContext KeyboxFileState(null, -1)
        val lines = outcome.out.map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.any { it == "MISSING" }) return@withContext KeyboxFileState(false, -1)
        val timestamp = lines.firstNotNullOfOrNull { it.toLongOrNull() }
            ?: return@withContext KeyboxFileState(true, -1)
        val nowSeconds = System.currentTimeMillis() / 1000
        KeyboxFileState(true, ((nowSeconds - timestamp) / 86_400L).toInt().coerceAtLeast(0))
    }

    /**
     * 刷新「密钥材料多久没更新了」。
     *
     * [autoUpdate] 为 true 时顺带判断要不要自动更新：只对需要 keybox 的专题生效，
     * 且只在文件确实不存在或超过 7 天时动手；root 不可用/stat 失败这类「无法确认」
     * 不自动覆盖用户文件，避免每次进专题都联网写盘。
     */
    fun refreshKeyboxAge(autoUpdate: Boolean = false) {
        val currentTopic = topic ?: return
        val needsKeybox = currentTopic.needsKeybox()
        viewModelScope.launch {
            val fileState = keyboxFileState()
            _uiState.update { it.copy(keyboxAgeDays = fileState.ageDays) }
            val shouldAutoUpdate = fileState.exists == false ||
                (fileState.exists == true && fileState.ageDays > KEYBOX_AUTO_UPDATE_DAYS)
            // 一键执行期间不要自动改 keybox：写文件与步骤执行会抢同一个目标，等用户跑完再更新。
            if (autoUpdate && needsKeybox && shouldAutoUpdate && !_uiState.value.running) {
                updateKeybox(auto = true)
            }
        }
    }

    /**
     * 拉取并写入密钥材料；自动更新和用户点「更新密钥」共用这一条路径。
     *
     * 写入只针对设备上真实装着的模块目录：没有 teesim 就不该凭空创建 /data/adb/teesim，
     * 否则等于替用户造了一个半残目录。每写完一份都 chmod 644，保证模块进程读得到。
     */
    fun updateKeybox(auto: Boolean = false) {
        if (keyboxUpdateRunning || _uiState.value.keyboxUpdating) return
        if (!auto && _uiState.value.running) {
            appendLog(ksuApp.getString(R.string.column_wizard_keybox_updating_busy))
            return
        }
        keyboxUpdateRunning = true
        viewModelScope.launch {
            _uiState.update { it.copy(keyboxUpdating = true) }
            try {
                // 自动更新等预取任务结束，复用它已经拉到的内容，不再重复下载。
                if (auto) keyboxJob?.join()
                // 用户手动选过 keybox 时优先写入用户选的内容；没有才去拉自动源。
                // 这样「更新密钥」不会悄悄用镜像源覆盖用户自己的文件。
                val content = keyboxContent?.takeIf { it.isNotBlank() }
                val fetched = content ?: keyboxFetcher.fetchAuto().getOrElse { error ->
                    appendLog(ksuApp.getString(R.string.mo_col_keybox_update_failed, error.message ?: ksuApp.getString(R.string.common_unknown_error)))
                    return@launch
                }
                val written = withContext(Dispatchers.IO) { writeKeyboxToDevice(fetched) }
                if (written.isEmpty()) {
                    appendLog(
                        ksuApp.getString(R.string.mo_col_keybox_not_written, fetched.length),
                    )
                } else {
                    appendLog(ksuApp.getString(R.string.mo_col_keybox_updated, fetched.length, written.joinToString("、")))
                }
                refreshKeyboxAge()
                // 写到设备上的密钥材料变了：KEYBOX 体检结论与预取缓存都要重新取。
                invalidateStepCaches()
                // 左侧体检详情里的「N 天前更新」来自体检报告，必须静默重扫一次才会刷新。
                runHealthCheck(showSkeleton = false)
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                appendLog(ksuApp.getString(R.string.mo_col_keybox_update_failed, error.message ?: ksuApp.getString(R.string.common_unknown_error)))
            } finally {
                _uiState.update { it.copy(keyboxUpdating = false) }
                keyboxUpdateRunning = false
            }
        }
    }

    /** 按模块目录是否存在决定写哪份 keybox.xml；返回实际写入的模块名。 */
    private suspend fun writeKeyboxToDevice(content: String): List<String> {
        val targets = listOf(
            Triple("/data/adb/modules/teesim", "/data/adb/teesim/keybox.xml", "teesim"),
            Triple("/data/adb/modules/tricky_store", "/data/adb/tricky_store/keybox.xml", "tricky_store"),
        )
        return targets.mapNotNull { (moduleDir, path, label) ->
            if (!ColumnRootIo.isDirectory(moduleDir)) return@mapNotNull null
            // 写入前先记账：文件不存在也要记（回滚时才知道该删掉），空文件/读失败也不能漏记。
            try {
                rollbackStore.recordWrittenFile(path)
                appendLog(ksuApp.getString(R.string.column_wizard_keybox_rollback_recorded, path))
            } catch (error: Exception) {
                appendLog(ksuApp.getString(R.string.column_wizard_keybox_rollback_record_failed, error.message ?: ksuApp.getString(R.string.common_unknown_error)))
                return@mapNotNull null
            }
            // 覆盖前先备份：自动更新可能发生在用户不知情的时候，至少保留上一份可恢复的副本。
            val oldContent = runCatching { ColumnRootIo.readText(path) }.getOrNull()
            if (!oldContent.isNullOrBlank()) {
                val backup = java.io.File(
                    ksuApp.cacheDir,
                    "keybox-backup-${System.currentTimeMillis()}-$label.xml",
                )
                runCatching { backup.writeText(oldContent) }
                    .onSuccess { appendLog(ksuApp.getString(R.string.column_wizard_keybox_backed_up, path, backup.absolutePath)) }
                    .onFailure { appendLog(ksuApp.getString(R.string.column_wizard_keybox_backup_failed, it.message ?: ksuApp.getString(R.string.common_unknown_error))) }
            }
            ColumnRootIo.writeText(path, content, newFileMode = "644")
            // keybox 会被模块进程以非 root 身份读取，600 权限（writeText 的默认）不够。
            if (!ColumnRootIo.exec("chmod 644 ${ColumnRootIo.shellQuote(path)}").isSuccess) {
                appendLog(ksuApp.getString(R.string.column_wizard_keybox_chmod_failed, path))
            }
            label
        }
    }

    /**
     * 「一键执行」的入口：先预检，把「将跳过 / 将覆盖 / 将新增 / 需手动」列清楚。
     *
     * 有覆盖动作就停在确认框上，让用户看见要改什么；没有覆盖动作直接开跑。
     * 存量用户最容易被这一步伤到：他手上的 keybox、denylist 开关会被静默覆盖，而备份他并不知道在哪。
     */
    fun requestRunAll() {
        if (runningStep) return
        val steps = topic?.steps.orEmpty()
        if (steps.isEmpty()) return
        viewModelScope.launch {
            val plan = try {
                buildPreflight(steps)
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                appendLog(ksuApp.getString(R.string.mo_col_preflight_failed, error.message ?: ksuApp.getString(R.string.common_unknown_error)))
                return@launch
            }
            if (plan.needsConfirmation) {
                _uiState.update { it.copy(preflight = plan) }
            } else {
                runAll()
            }
        }
    }

    /** 用户在预检框上点了「继续」。 */
    fun confirmPreflight() {
        _uiState.update { it.copy(preflight = null) }
        runAll()
    }

    /** 用户在预检框上点了「取消」。 */
    fun dismissPreflight() {
        _uiState.update { it.copy(preflight = null) }
        appendLog(ksuApp.getString(R.string.mo_col_run_cancelled))
    }

    /**
     * 生成预检清单。只读操作，全部在 IO 线程上跑，避免每步开一次 su 卡住主线程。
     */
    private suspend fun buildPreflight(steps: List<RepoColumnStep>): ColumnPreflight =
        withContext(Dispatchers.IO) {
            val state = _uiState.value
            val items = ArrayList<ColumnPreflightItem>()
            for (step in steps) {
                val status = state.stepStates.firstOrNull { it.step.id == step.id }?.status
                if (status?.isSettled == true) continue
                if (step.optIn && step.id !in state.optedIn) continue
                if (!step.isAutoRunnable()) {
                    items += ColumnPreflightItem(
                        stepId = step.id,
                        title = step.title,
                        action = ColumnPreflightAction.MANUAL,
                        reason = if (step.optional) ksuApp.getString(R.string.column_wizard_preflight_reason_optional_self) else ksuApp.getString(R.string.column_wizard_preflight_reason_manual),
                    )
                    continue
                }
                val verdict = when (step.kind.trim().lowercase()) {
                    "installmodule" -> {
                        val id = step.source.moduleId.trim()
                        if (isValidColumnModuleId(id) && ColumnRootIo.isDirectory("/data/adb/modules/$id")) {
                            ColumnPreflightAction.SKIP to ksuApp.getString(R.string.column_wizard_preflight_module_installed, id)
                        } else {
                            ColumnPreflightAction.NEW to ksuApp.getString(R.string.column_wizard_preflight_download_install)
                        }
                    }
                    "installapp" -> {
                        // 真实执行（ColumnStepRunnerImpl / detectInstalledApps）读的是 packageName，
                        // 预检必须用同一字段；旧数据可能只填了 moduleId，所以留作兜底。
                        val pkg = step.source.packageName.trim().ifEmpty { step.source.moduleId.trim() }
                        if (pkg.isNotEmpty() && packageInstalled(pkg)) {
                            ColumnPreflightAction.SKIP to ksuApp.getString(R.string.column_wizard_preflight_app_installed)
                        } else {
                            ColumnPreflightAction.NEW to ksuApp.getString(R.string.column_wizard_preflight_download_app_installer)
                        }
                    }
                    "writefile", "writeconfig" -> {
                        val path = step.filePath.trim()
                        val current = runCatching { ColumnRootIo.readText(path) }.getOrNull()
                        when {
                            current == null -> ColumnPreflightAction.NEW to ksuApp.getString(R.string.column_wizard_preflight_create_file, path)
                            step.fileContent.contains("\${keybox}") ->
                                ColumnPreflightAction.OVERWRITE to ksuApp.getString(R.string.column_wizard_preflight_overwrite_backup, path)
                            current == step.fileContent -> ColumnPreflightAction.SKIP to ksuApp.getString(R.string.column_wizard_preflight_content_same)
                            else -> ColumnPreflightAction.OVERWRITE to ksuApp.getString(R.string.column_wizard_preflight_overwrite_backup, path)
                        }
                    }
                    "writehmaconfig" -> {
                        // 与 ColumnSelfCheckRunnerImpl.checkHmaConfig / ColumnStepRunnerImpl.writeHmaConfig
                        // 使用同一套两层 glob：HMA 真机配置可能在 /data/misc/<随机串>/hide_my_applist_* 下。
                        val hasConfig = runCatching {
                            ColumnRootIo.exec(
                                "find /data/misc -maxdepth 4 -type f -name config.json -path '*hide_my_applist*' 2>/dev/null",
                            ).out.any { it.trim().startsWith("/") }
                        }.getOrDefault(false)
                        if (hasConfig) {
                            ColumnPreflightAction.OVERWRITE to ksuApp.getString(R.string.column_wizard_preflight_merge_hma)
                        } else {
                            ColumnPreflightAction.NEW to ksuApp.getString(R.string.column_wizard_preflight_new_hma)
                        }
                    }
                    "runcommand" -> ColumnPreflightAction.NEW to ksuApp.getString(R.string.column_wizard_preflight_run_command)
                    else -> ColumnPreflightAction.MANUAL to ksuApp.getString(R.string.column_wizard_preflight_reason_manual)
                }
                items += ColumnPreflightItem(
                    stepId = step.id,
                    title = step.title,
                    action = verdict.first,
                    reason = verdict.second,
                )
            }
            ColumnPreflight(items = items)
        }

    private fun packageInstalled(packageName: String): Boolean = runCatching {
        @Suppress("DEPRECATION")
        ksuApp.packageManager.getPackageInfo(packageName, 0)
        true
    }.getOrDefault(false)


    /**
     * 复核恢复出来的 installModule 成功记录。
     *
     * 上次的 SUCCESS 只说明「当时装上了」：用户可能刷过机、手动卸载过，或者模块被别的工具清掉。
     * 这里用 root 看一眼 `/data/adb/modules/<id>`：目录不在就退回 PENDING 让用户重做；
     * root 不可用或模块 id 无法校验时没法下结论，只在文案上标注「上次记录」，不冒充当前事实。
     */
    private fun verifyRestoredInstallSteps() {
        val candidates = _uiState.value.stepStates.filter {
            it.status == ColumnStepStatus.SUCCESS &&
                (it.step.kind.trim().equals("installModule", ignoreCase = true) ||
                    it.step.kind.trim().equals("installApp", ignoreCase = true))
        }
        if (candidates.isEmpty()) return
        val wasDone = _uiState.value.done
        // 复核期间不动 done：保持恢复出来的完成态，主页卡片不闪烁。复核结论只有真的出现
        // 「模块已不在」时才把 done 放下——落降级状态时会顺带落盘。
        viewModelScope.launch {
            val verdicts = withContext(Dispatchers.IO) {
                // ColumnRootIo 会把异常收敛成 isSuccess=false，先单独探一次 root，
                // 否则「目录不存在」和「没有 root」会混成同一种结果。
                val rootAvailable = ColumnRootIo.exec("true").isSuccess
                candidates.map { item ->
                    val isApp = item.step.kind.trim().equals("installApp", ignoreCase = true)
                    val target = if (isApp) item.step.source.packageName.trim() else item.step.source.moduleId.trim()
                    val verdict = when {
                        isApp && target.isEmpty() -> RestoreVerdict.Unverifiable(target)
                        isApp -> if (packageInstalled(target)) RestoreVerdict.Installed else RestoreVerdict.Missing(target)
                        !rootAvailable || !isValidColumnModuleId(target) -> RestoreVerdict.Unverifiable(target)
                        ColumnRootIo.isDirectory("/data/adb/modules/$target") -> RestoreVerdict.Installed
                        else -> RestoreVerdict.Missing(target)
                    }
                    item.step.id to verdict
                }
            }
            // 复核跑在 IO 线程上时用户可能已经重做并成功，落回状态前再确认一次，
            // 别把刚拿到的 SUCCESS 又覆盖成 PENDING（或给新说明追加旧记录标注）。
            val currentStatuses = _uiState.value.stepStates.associate { it.step.id to it.status }
            var downgraded = false
            verdicts.forEach { (stepId, verdict) ->
                if (currentStatuses[stepId] != ColumnStepStatus.SUCCESS) return@forEach
                when (verdict) {
                    RestoreVerdict.Installed -> Unit
                    is RestoreVerdict.Missing -> {
                        val isApp = _uiState.value.stepStates
                            .firstOrNull { it.step.id == stepId }?.step?.kind
                            ?.trim()?.equals("installApp", ignoreCase = true) == true
                        val what = if (isApp) ksuApp.getString(R.string.column_wizard_app_word) else ksuApp.getString(R.string.column_wizard_module_word)
                        updateStep(stepId) {
                            it.copy(
                                status = ColumnStepStatus.PENDING,
                                message = ksuApp.getString(R.string.mo_col_missing_module_app, what, verdict.moduleId),
                            )
                        }
                        appendLog(ksuApp.getString(R.string.column_wizard_log_missing_module_app, what, verdict.moduleId))
                        downgraded = true
                    }
                    is RestoreVerdict.Unverifiable -> {
                        updateStep(stepId) { it.copy(message = markAsStale(it.message)) }
                        appendLog(
                            ksuApp.getString(
                                R.string.column_wizard_log_unverifiable,
                                verdict.moduleId.ifEmpty { ksuApp.getString(R.string.column_wizard_unknown_parenthetical) },
                            ),
                        )
                    }
                }
            }
            if (wasDone && downgraded) {
                // 复核证实有步骤其实没做成，之前的完成态不再成立，底部操作条要重新出现；
                // 没降级就什么都不改：完成态从恢复那一刻起一直保持，主页卡片不闪「消失又回来」。
                _uiState.update { it.copy(done = false) }
                saveProgress()
            }
        }
    }

    /** 无法复核时只能在文案上说明「这是旧记录」，避免用户把上次结论当成现在的设备状态。 */
    private fun markAsStale(message: String): String =
        if (message.contains(STALE_RECORD_NOTE)) message else message + STALE_RECORD_NOTE

    /**
     * 一键执行：按顺序把「不需要人看着」的步骤跑完，遇到需要人工的（重启、验收、确认）就停下，
     * 并在日志里说清还剩哪些要自己做。
     *
     * 用途是设备重启后回来接着跑：重启前的步骤已经是 SUCCESS/SKIPPED，会被直接跳过，
     * 真正执行的只有重启后才允许做的那几步（例如写 HMA 配置）。
     */
    fun runAll() {
        if (runningStep) return
        val steps = topic?.steps.orEmpty()
        if (steps.isEmpty()) return
        val state = _uiState.value
        val planned = ArrayList<RepoColumnStep>()
        var stopReason: String? = null
        for (step in steps) {
            // hidden 步骤只能由降级逻辑触发，不参与一键执行的正常排队。
            if (step.hidden) continue
            // 外部 App 检测步骤（如「跑一遍春秋」）必须由用户自己打开 App 操作：
            // 一键执行直接绕过它，既不代跑，也不把它当成阻断后续步骤的理由。
            if (step.isExternalAppStep()) continue
            val status = state.stepStates.firstOrNull { it.step.id == step.id }?.status
            // 已经处理过的直接跳过（SUCCESS / SKIPPED）
            if (status?.isSettled == true) continue
            // NEEDS_USER 是「等你动手」：前面的步骤没处理完，后面的步骤不能越过它继续跑，
            // 否则一键执行会假装成功、把没装好的东西留到最后自检才暴露。
            if (status == ColumnStepStatus.NEEDS_USER) {
                stopReason = ksuApp.getString(R.string.column_wizard_stop_needs_user, step.title)
                break
            }
            if (step.optIn && step.id !in state.optedIn) continue
            // 可选但用户已经勾了「纳入一键执行」的，就当作要执行；只有没勾的才停下来问。
            if (step.optional && step.id !in state.optedIn) {
                stopReason = ksuApp.getString(R.string.column_wizard_stop_optional, step.title)
                break
            }
            if (!step.isAutoRunnable()) {
                stopReason = ksuApp.getString(R.string.column_wizard_stop_manual, step.title)
                break
            }
            planned += step
        }
        if (planned.isEmpty()) {
            appendLog(stopReason ?: ksuApp.getString(R.string.column_wizard_no_auto_steps))
            maybeFinish()
            return
        }
        runningStep = true
        _uiState.update { it.copy(running = true, error = "") }
        appendLog(ksuApp.getString(R.string.column_wizard_run_all_planned, planned.size))
        runAllJob = viewModelScope.launch {
            try {
                // 等密钥预取完成再开始，避免需要 keybox 的步骤因为「还没拉到」直接失败。
                keyboxJob?.join()
                for ((index, step) in planned.withIndex()) {
                    if (!isActive) break
                    // 重启会杀掉进程：先把「这个专题还没跑完」落盘，设备回来后 start() 会自动续上。
                    // 放在执行之前写，是因为 reboot 一旦生效就没有机会再写任何东西了。
                    if (step.kind.trim().equals("reboot", ignoreCase = true)) {
                        val runningColumn = columnId
                        val runningTopic = topic
                        if (runningColumn != null && runningTopic != null) {
                            // lastStepId 记下 reboot 自己：回来后补记为成功，不会被再次排入。
                            ColumnProgressStore.markPendingResume(ksuApp, runningColumn, runningTopic.id, step.id)
                        }
                        // 手机突然黑屏重启会吓到人：先倒计时并在界面上说清楚「回来后会自动接着跑」。
                        if (!confirmRebootBeforeRunning()) {
                            appendLog(ksuApp.getString(R.string.column_wizard_paused_reboot_manual))
                            return@launch
                        }
                    }
                    // 带 confirm 的高危步骤（改 denylist、伪装 BL 锁、清痕迹）不再要求用户
                    // 预先单步点一次：跑到这里时弹一次确认框，确认后继续跑剩下的步骤。
                    if (!step.kind.trim().equals("reboot", ignoreCase = true) &&
                        step.confirm.isNotBlank() &&
                        !confirmStepBeforeRunning(step)
                    ) {
                        appendLog(ksuApp.getString(R.string.column_wizard_paused_confirm_missing, step.title))
                        break
                    }
                    val result = executeStep(step, force = false)
                    if (result.isFailure) {
                        // TEESimulator 装不上时自动降级到备选的 OhMyKeymint：它在界面上是 hidden 的，
                        // 平时不出现，免得用户在一堆密钥方案里做选择；只有主方案失败才由这里接上。
                        // 备选按「同为安装步骤且装同一个模块」精确配对，不按 hidden 顺手抓第一个：
                        // 索引将来若再加别的 hidden 步骤，firstOrNull 会抓错对象。
                        val fallback = if (step.id == COLUMN_STEP_TEE_SIMULATOR) {
                            val moduleId = step.source.moduleId.trim()
                            topic?.steps?.firstOrNull {
                                it.hidden && it.kind.trim().equals("installModule", ignoreCase = true) &&
                                    it.source.moduleId.trim() == moduleId && moduleId.isNotEmpty()
                            } ?: topic?.steps?.firstOrNull { it.hidden }
                        } else {
                            null
                        }
                        if (fallback != null) {
                            appendLog(ksuApp.getString(R.string.column_wizard_fallback_used, step.title, fallback.title))
                            val retry = executeStep(fallback, force = false)
                            if (retry.isFailure) {
                                _uiState.update { it.copy(error = retry.message) }
                                appendLog(ksuApp.getString(R.string.column_wizard_fallback_failed))
                                return@launch
                            }
                            appendLog(ksuApp.getString(R.string.column_wizard_fallback_installed, fallback.title))
                            // 主步骤已经由备选方案替代，不能让它继续以 FAILED 卡住「专题完成」判定。
                            updateStep(step.id) {
                                it.copy(
                                    status = ColumnStepStatus.SKIPPED,
                                    message = ksuApp.getString(R.string.column_wizard_replaced_by_fallback, fallback.title),
                                )
                            }
                            continue
                        }
                        _uiState.update { it.copy(error = result.message) }
                        appendLog(ksuApp.getString(R.string.column_wizard_step_failed_stopped_log, step.title))
                        return@launch
                    }
                    // NEEDS_USER 不是成功：必须停下来等用户处理，不能继续跑后面的步骤。
                    if (result.status == ColumnStepStatus.NEEDS_USER) {
                        appendLog(ksuApp.getString(R.string.column_wizard_stop_needs_user_runall, step.title))
                        return@launch
                    }
                    // 重启命令已经发出去：进程马上会被杀掉，后面的步骤要等设备回来后由续跑逻辑接着做。
                    if (step.kind.trim().equals("reboot", ignoreCase = true) &&
                        result.status == ColumnStepStatus.SUCCESS
                    ) {
                        appendLog(ksuApp.getString(R.string.column_wizard_rebooting_resume))
                        return@launch
                    }
                    appendLog(ksuApp.getString(R.string.column_wizard_progress_detail, index + 1, planned.size))
                }
                maybeFinish()
                appendLog(
                    if (stopReason != null) ksuApp.getString(R.string.column_wizard_done_remaining_stop, stopReason)
                    else ksuApp.getString(R.string.column_wizard_done_remaining_manual),
                )
            } finally {
                if (!isActive) appendLog(ksuApp.getString(R.string.column_wizard_run_stopped_kept))
                runAllJob = null
                runningStep = false
                _uiState.update { it.copy(running = false) }
                // 跑过步骤设备就变了：缓存里的体检结论与预取密钥作废，下次进专题重新扫。
                invalidateStepCaches()
            }
        }
    }

    /**
     * 停止正在跑的一键执行。
     *
     * 只取消后续步骤：当前 root 命令可能已经发出去，无法回滚，但跑完的步骤会保留，
     * 用户可以检查日志后重新点「一键执行剩余步骤」接着跑。
     */
    fun cancelRunAll() {
        val job = runAllJob ?: return
        if (!job.isActive) return
        appendLog(ksuApp.getString(R.string.column_wizard_stopping_run_all))
        job.cancel()
    }

    /**
     * 这些步骤不需要人看着：装模块、装 APK、写文件、跑命令、重启。
     *
     * 重启也算自动：一键执行的语义就是「点一下，剩下我自己走完」。执行重启前会写一条
     * [ColumnProgressStore.markPendingResume] 标记，设备回来后自动接着跑后面的步骤
     * （见 [start]）。验收 / 确认动作仍然一律不自动——那需要人看结果。
     */
    private fun RepoColumnStep.isAutoRunnable(): Boolean = when (kind.trim().lowercase()) {
        "installmodule", "installapp", "writefile", "writeconfig", "writehmaconfig", "runcommand", "reboot" -> true
        else -> false
    }

    /**
     * 预取密钥材料：先试自动源，失败再试专题里登记的地址，都失败才让用户自己选文件。
     *
     * 失败不阻塞向导——日志里说明一句，涉及密钥的步骤会自己要求用户提供文件。
     */
    private fun prefetchKeybox(topic: RepoColumnTopic): Job? {
        if (prefetchedTopicId == topic.id) return keyboxJob
        if (!topic.needsKeybox()) return null
        prefetchedTopicId = topic.id
        keyboxJob = viewModelScope.launch {
            // 先看专栏页是不是已经预热过：命中就一帧都不会出现「需要密钥材料」那张卡。
            val cached = ColumnKeyboxCache.load(keyboxFetcher)
            cached.onSuccess { content ->
                if (keyboxContent == null) {
                    keyboxContent = content
                    _uiState.update { it.copy(keyboxReady = true) }
                    appendLog(ksuApp.getString(R.string.column_wizard_keybox_prefetch_ready, content.length))
                }
                _uiState.update { it.copy(keyboxPrefetchDone = true) }
                return@launch
            }
            var reason = cached.exceptionOrNull()?.message
            val declared = topic.keybox
            if (declared != null) {
                keyboxFetcher.fetch(declared).onSuccess { content ->
                    if (keyboxContent != null) return@onSuccess
                    keyboxContent = content
                    _uiState.update { it.copy(keyboxReady = true) }
                    appendLog(ksuApp.getString(R.string.column_wizard_keybox_prefetch_fingerprint_ready, content.length))
                    return@launch
                }.onFailure { reason = it.message }
            }
            appendLog(ksuApp.getString(R.string.column_wizard_keybox_prefetch_failed, reason ?: ksuApp.getString(R.string.common_unknown_reason)))
            // 预取有了结论（失败）才让「选文件」卡片出现：成功或还在路上都不该闪一下。
            _uiState.update { it.copy(keyboxPrefetchDone = true) }
        }
        return keyboxJob
    }

    /**
     * 用户从本地选了一份 keybox.xml。
     *
     * 商店不保存、不转存：内容只在内存里留给这次向导用。返回 null 表示接受，否则是给用户看的拒绝原因。
     * 只做形状校验（是 PEM 证书链 + 带私钥），不判断密钥"能不能过检测"——那是 Google 服务器说了算的。
     */
    fun provideKeybox(content: String): String? {
        val text = content.trim()
        if (text.length < MIN_KEYBOX_LENGTH) {
            return ksuApp.getString(R.string.column_wizard_keybox_too_small, text.length)
        }
        if (!text.contains("BEGIN CERTIFICATE")) {
            return ksuApp.getString(R.string.column_wizard_keybox_no_cert)
        }
        if (!text.contains("PRIVATE KEY")) {
            return ksuApp.getString(R.string.column_wizard_keybox_no_private_key)
        }
        keyboxContent = text
        // 用户自己选的本地材料替换了预取内容：远程那份缓存不要再被下一次进入复用。
        ColumnKeyboxCache.invalidate()
        _uiState.update { it.copy(keyboxReady = true) }
        appendLog(ksuApp.getString(R.string.column_wizard_keybox_local_loaded, text.length))
        return null
    }

    /**
     * 执行一步。失败时把原因写到该步骤上并停止，用户修正后可以再点这一行重试。
     *
     * [force] 是用户明确点「升级 / 重做」时置位的：只有它会绕过「这座模块已经装过」的跳过，
     * 向导自己永远不会主动置位。
     */
    fun runStep(step: RepoColumnStep, force: Boolean = false) {
        if (runningStep) return
        // 已经做成的步骤再点一次就是重装模块、重写文件：向导里每一步都可能是一轮下载或一次
        // reboot，误触的代价太高。这里直接忽略（要重做请先回滚整次改动，再重新走一遍）。
        val done = _uiState.value.stepStates
            .firstOrNull { it.step.id == step.id }
            ?.status == ColumnStepStatus.SUCCESS
        if (done && !force) return
        // 用户主动点了某个「可选安装」步骤，就等同于勾选它，不再要求先去复选框打勾。
        if (step.optIn && step.id !in _uiState.value.optedIn) toggleOptIn(step.id)
        runningStep = true
        _uiState.update { it.copy(running = true, error = "") }
        viewModelScope.launch {
            try {
                // 密钥还在预取时先等一等：否则需要 keybox 的步骤会拿着 null 直接失败。
                keyboxJob?.join()
                // 重启步骤同样要先倒计时：单步执行也不能让手机毫无征兆地黑屏。
                if (step.kind.trim().equals("reboot", ignoreCase = true)) {
                    val runningColumn = columnId
                    val runningTopic = topic
                    if (runningColumn != null && runningTopic != null) {
                        ColumnProgressStore.markPendingResume(ksuApp, runningColumn, runningTopic.id, step.id)
                    }
                    if (!confirmRebootBeforeRunning()) {
                        appendLog(ksuApp.getString(R.string.column_wizard_paused_reboot_manual_step))
                        return@launch
                    }
                }
                val result = executeStep(step, force)
                _uiState.update { it.copy(error = if (result.isFailure) result.message else "") }
                if (result.isFailure) {
                    appendLog(ksuApp.getString(R.string.mo_col_step_failed_stopped, step.title))
                } else {
                    maybeFinish()
                }
            } finally {
                runningStep = false
                _uiState.update { it.copy(running = false) }
                // 单步也会改动设备（装模块、写文件）：体检结论与预取密钥一并作废。
                invalidateStepCaches()
            }
        }
    }

    /** 真正执行一步并把结果写回状态；[runStep] 与 [runAll] 共用。异常一律收敛成失败结果。 */
    private suspend fun CoroutineScope.executeStep(step: RepoColumnStep, force: Boolean): ColumnStepResult {
        val topic = this@ColumnWizardViewModel.topic
            ?: return ColumnStepResult(ColumnStepStatus.SKIPPED, ksuApp.getString(R.string.column_wizard_wizard_not_started))
        updateStep(step.id) { it.copy(status = ColumnStepStatus.RUNNING, message = "", upgrade = null) }
        val context = ColumnRunContext(
            keyboxContent = keyboxContent,
            log = { line -> appendLog("[${step.title}] $line") },
            isActive = { isActive },
            force = force,
        )
        val result = try {
            stepRunner.run(step, topic, context)
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            ColumnStepResult(
                status = ColumnStepStatus.FAILED,
                message = ksuApp.getString(R.string.column_wizard_step_exception, error.message ?: ksuApp.getString(R.string.common_unknown_error)),
            )
        }
        updateStep(step.id) {
            it.copy(status = result.status, message = result.message, upgrade = result.upgrade)
        }
        if (result.log.isNotBlank()) appendLog(result.log)
        return result
    }

    /**
     * 勾选 / 取消勾选一个「可选安装」步骤。
     *
     * 这类步骤（目前是自检检测器）默认一个都不装：商店不替用户决定装哪几个，勾了才会进一键执行。
     */
    fun toggleOptIn(stepId: String) {
        _uiState.update { state ->
            val next = if (stepId in state.optedIn) state.optedIn - stepId else state.optedIn + stepId
            // 完成之后又勾上新的可选步骤：完成状态不再成立，底部的「一键执行」要能重新出现
            state.copy(optedIn = next, done = if (stepId in next) false else state.done)
        }
        saveProgress()
    }

    /** 用户主动跳过一步。只对 optional 步骤有意义，非 optional 的跳过会在日志里留痕。 */
    fun skipStep(step: RepoColumnStep) {
        if (runningStep) return
        if (_uiState.value.done) return
        // 非可选项不许跳过：跳过等于「假装做了」，重启和验收会被糊弄过去，最后自检一片红。
        if (!step.optional) {
            appendLog(ksuApp.getString(R.string.column_wizard_skip_not_optional, step.title))
            return
        }
        // 状态标签已经显示「已跳过」，这里不再重复写一遍。
        updateStep(step.id) { it.copy(status = ColumnStepStatus.SKIPPED, message = "") }
        appendLog(ksuApp.getString(R.string.column_wizard_step_skipped, step.title))
        maybeFinish()
    }

    /** 用户按提示自己做完了（重启回来、装好了 APK、自己确认过），把这一步标成完成。 */
    fun markDone(step: RepoColumnStep) {
        if (runningStep) return
        // 状态标签同样已显示完成，不再重复。
        updateStep(step.id) { it.copy(status = ColumnStepStatus.SUCCESS, message = "") }
        appendLog(ksuApp.getString(R.string.column_wizard_step_marked_done, step.title))
        maybeFinish()
    }

    /** 逆序撤销本次向导装过的模块、写过的文件。 */
    fun rollback() {
        if (runningStep) return
        runningStep = true
        _uiState.update { it.copy(running = true) }
        viewModelScope.launch {
            try {
                val report = try {
                    rollbackStore.rollback()
                } catch (error: kotlinx.coroutines.CancellationException) {
                    throw error
                } catch (error: Exception) {
                    ColumnRollbackReport(
                        listOf(ksuApp.getString(R.string.mo_col_rollback_failed, error.message ?: ksuApp.getString(R.string.common_unknown_error))),
                        complete = false,
                    )
                }
                report.messages.forEach { appendLog(it) }
                if (report.complete) {
                    // 回滚是「回到开始前」，不是「结束」：进度要清掉、步骤要复位，用户才能重新走一遍。
                    val topicId = _uiState.value.topicId
                    runCatching { progressPrefs().edit().remove(progressKey(topicId)).commit() }
                    runCatching { ColumnProgressStore.clear(ksuApp, columnId.orEmpty(), topicId) }
                    // 庆祝标记也一并清掉：回滚=回到开始前，重跑完成时应再看到一次庆祝动画。
                    runCatching { ColumnProgressStore.clearCelebrated(ksuApp, columnId.orEmpty(), topicId) }
                    // 回滚之后不该再自动续跑，否则重启回来会把刚撤掉的步骤又跑一遍；
                    // 但只能清当前专题自己的标记，不能把其他专题的重启续跑标记一并删掉。
                    runCatching {
                        ColumnProgressStore.clearPendingResume(ksuApp, columnId.orEmpty(), topicId)
                    }
                    prefetchedTopicId = null
                    // 回滚把装过的模块、写过的文件都撤了：设备状态结论必须重新扫，不能沿用旧缓存。
                    invalidateStepCaches()
                    _uiState.update { state ->
                        state.copy(
                            done = false,
                            error = "",
                            checks = emptyList(),
                            stepStates = state.stepStates.map {
                                it.copy(status = ColumnStepStatus.PENDING, message = "", upgrade = null)
                            },
                        )
                    }
                    appendLog(ksuApp.getString(R.string.column_wizard_rollback_done))
                } else {
                    // 还有失败项留在账本里：进度不能清，否则用户看不到刚才撤了什么、也没法再点一次回滚。
                    val message = ksuApp.getString(R.string.column_wizard_rollback_incomplete)
                    _uiState.update { it.copy(error = message) }
                    appendLog(message)
                }
            } finally {
                runningStep = false
                _uiState.update { it.copy(running = false) }
            }
        }
    }

    /** 手动重跑自检。步骤全部处理完时会自动跑一次。 */
    fun runSelfCheck() {
        viewModelScope.launch {
            try {
                val checks = selfCheck.check(ColumnCheckIds.ALL)
                _uiState.update { it.copy(checks = checks) }
                checks.forEach { result ->
                    appendLog(
                        ksuApp.getString(
                            R.string.column_wizard_selfcheck_log,
                            result.id,
                            if (result.passed) ksuApp.getString(R.string.column_wizard_check_pass) else ksuApp.getString(R.string.column_wizard_check_fail),
                            result.detail,
                        ),
                    )
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                appendLog(ksuApp.getString(R.string.column_wizard_selfcheck_failed, error.message ?: ksuApp.getString(R.string.common_unknown_error)))
            }
        }
    }

    /**
     * 全部步骤都落定后收尾：跑一次自检并标记完成。
     *
     * [allowCelebrate] 为 true 时同时置位 [ColumnWizardUiState.celebrate]，界面弹一次庆祝 overlay。
     * 只有「刚刚真的跑完最后一步」的路径才传 true；重新进页面恢复出的完成态不弹。
     */
    private fun maybeFinish(allowCelebrate: Boolean = true) {
        val state = _uiState.value
        if (state.done) return
        // hidden 步骤是备选方案（如 OhMyKeymint），不该阻止专题完成。
        val allSettled = state.stepStates.filter { !it.step.hidden }.all { item ->
            item.status.isSettled || (item.step.optIn && item.step.id !in state.optedIn)
        }
        if (!allSettled) return
        if (state.checks.isEmpty()) runSelfCheck()
        // 走到这里说明这个专题已经没有待办：只清当前专题自己的重启续跑标记，
        // 不能顺手把其他专题还没消费的标记清掉。
        ColumnProgressStore.clearPendingResume(ksuApp, columnId.orEmpty(), topic?.id.orEmpty())
        // 两个条件才庆祝：①这个专题真的会改设备（索引里 celebrate 不是 false，环境自检是 false）；
        // ②这个专题还没庆祝过——重装、重跑一遍不该反复被同一个动画打断。
        val celebrate = allowCelebrate &&
            topic?.celebrate == true &&
            !ColumnProgressStore.wasCelebrated(ksuApp, columnId.orEmpty(), topic?.id.orEmpty())
        if (celebrate) {
            ColumnProgressStore.markCelebrated(ksuApp, columnId.orEmpty(), topic?.id.orEmpty())
        }
        // 不庆祝的专题（环境自检）也要让用户知道结束了：给一条两三秒就消失的轻提示。
        val showSelfCheckHint = allowCelebrate && !celebrate
        _uiState.update { it.copy(done = true, celebrate = celebrate, selfCheckHint = showSelfCheckHint) }
        // 完成态必须立即落盘：之前只改了内存里的 done=true，最后一条持久化记录仍是 done=false，
        // 导致主页的「刚完成」反馈（recentDone）永远查不到，卡片还会直接消失。
        saveProgress()
        if (showSelfCheckHint) {
            viewModelScope.launch {
                kotlinx.coroutines.delay(3_000)
                _uiState.update { it.copy(selfCheckHint = false) }
            }
        }
        appendLog(ksuApp.getString(R.string.column_wizard_all_steps_done))
    }

    /** 用户关掉庆祝 overlay。 */
    fun dismissCelebration() {
        _uiState.update { it.copy(celebrate = false) }
    }

    /**
     * 重启前先给用户一个倒计时，别让手机毫无征兆地黑屏。
     *
     * 返回 true = 时间到、按原计划重启；false = 用户选「稍后我自己重启」，调用方要停下本次
     * 一键执行。续跑标记在调用前已经写过（[ColumnProgressStore.markPendingResume]），
     * 用户手动重启后打开 App 会由 [resumePendingRunIfAny] 自动接着跑。
     */
    private suspend fun confirmRebootBeforeRunning(): Boolean {
        val decision = CompletableDeferred<Boolean>()
        rebootDecision = decision
        try {
            var left = REBOOT_COUNTDOWN_SECONDS
            _uiState.update { it.copy(rebootCountdown = left) }
            appendLog(ksuApp.getString(R.string.column_wizard_reboot_countdown, left))
            while (left > 0) {
                // 每秒看一次用户有没有点按钮；没点就继续倒数。
                val answered = withTimeoutOrNull(1_000L) { decision.await() }
                if (answered != null) return answered
                left -= 1
                _uiState.update { it.copy(rebootCountdown = left) }
            }
            return true
        } finally {
            // 协程被取消（用户退出页面/ViewModel 销毁）时也必须复位，否则倒计时卡片
            // 会永远停在界面上，rebootDecision 也会一直挂着一个再也等不到结果的 deferred。
            rebootDecision = null
            _uiState.update { it.copy(rebootCountdown = -1) }
        }
    }

    /**
     * 跑到带 confirm 的步骤时停下来，等用户点「确认执行」。
     *
     * 返回 true 才继续执行；false 表示用户拒绝，调用方要停止本次一键执行。
     * 协程被取消时 finally 会复位状态，界面不会留下一个永远关不掉的对话框。
     */
    private suspend fun confirmStepBeforeRunning(step: RepoColumnStep): Boolean {
        val decision = CompletableDeferred<Boolean>()
        stepConfirmDecision = decision
        _uiState.update {
            it.copy(stepConfirm = ColumnStepConfirm(stepId = step.id, title = step.title, message = step.confirm))
        }
        return try {
            decision.await()
        } finally {
            stepConfirmDecision = null
            _uiState.update { it.copy(stepConfirm = null) }
        }
    }

    /** 步骤确认框上点「确认执行」。 */
    fun confirmStep() {
        stepConfirmDecision?.complete(true)
    }

    /** 步骤确认框上点「不执行」。 */
    fun cancelStepConfirm() {
        stepConfirmDecision?.complete(false)
    }
    /** 倒计时卡片上的「立即重启」。 */
    fun rebootNow() {
        rebootDecision?.complete(true)
    }

    /** 倒计时卡片上的「稍后我自己重启」。 */
    fun rebootLater() {
        rebootDecision?.complete(false)
    }

    private fun updateStep(stepId: String, transform: (ColumnStepUiState) -> ColumnStepUiState) {
        _uiState.update { state ->
            state.copy(
                stepStates = state.stepStates.map { item ->
                    if (item.step.id == stepId) transform(item) else item
                },
            )
        }
        saveProgress()
    }

    /**
     * 把进度落到 SharedPreferences。
     *
     * 向导里最常见的动作就是「装完模块重启」，重启后 ViewModel 没了、内存状态全丢，
     * 用户得从头再点一遍。这里只存「步骤 id → 状态 + 一句话」，不存日志也不存下载好的文件。
     */
    private fun saveProgress() {
        val state = _uiState.value
        if (state.topicId.isEmpty() || state.stepStates.isEmpty()) return
        val array = JSONArray()
        state.stepStates.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.step.id)
                    .put("status", item.status.name)
                    .put("message", item.message.take(MAX_SAVED_MESSAGE_CHARS)),
            )
        }
        runCatching {
            progressPrefs().edit()
                .putString(progressKey(state.topicId), array.toString())
                .putStringSet(optedKey(state.topicId), state.optedIn.toSet())
                .commit()
        }
        // 汇总一条给主页卡片用：主页不该为了画一张卡去解析每个专题的步骤明细。
        val currentTopic = topic ?: return
        // hidden 步骤是备选方案，不占界面位置，也不进主页进度分母。
        val visibleStates = state.stepStates.filter { !it.step.hidden }
        // 未勾选的可选步骤不参与进度分母：否则用户明确不装，主页会永远差一格。
        val countable = visibleStates.filter { it.status.isSettled || !it.step.optIn || it.step.id in state.optedIn }
        val settled = countable.count { it.status.isSettled }
        val next = countable.firstOrNull { !it.status.isSettled }
        runCatching {
            ColumnProgressStore.record(
                ksuApp,
                ColumnProgressEntry(
                    columnId = columnId.orEmpty(),
                    topicId = currentTopic.id,
                    topicTitle = currentTopic.title,
                    lastActiveAt = System.currentTimeMillis(),
                    settledSteps = settled,
                    totalSteps = countable.size,
                    done = state.done,
                    nextStepTitle = next?.step?.title.orEmpty(),
                    nextStepId = next?.step?.id.orEmpty(),
                ),
            )
        }
    }

    /**
     * 读回上次的进度。
     *
     * 只认步骤 id 还能对上的记录：专栏内容会更新，对不上的旧状态直接丢掉，
     * 免得把「已完成」错认到别的步骤上。
     */
    private fun restoreProgress(topicId: String): Map<String, Pair<ColumnStepStatus, String>>? {
        val raw = runCatching { progressPrefs().getString(progressKey(topicId), null) }.getOrNull()
            ?: return null
        return runCatching {
            val array = JSONArray(raw)
            buildMap {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val id = item.optString("id")
                    if (id.isEmpty()) continue
                    put(
                        id,
                        item.optString("status").toColumnStepStatus() to item.optString("message"),
                    )
                }
            }
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    private fun progressPrefs() = ksuApp.getSharedPreferences(COLUMN_PREFS, android.content.Context.MODE_PRIVATE)

    /**
     * 进度 key 统一在这里拼：必须同时带专栏 id 和专题 id，同名专题（如 self-check）才不会串。
     */
    private fun wizardKey(prefix: String, topicId: String): String =
        "${prefix}_${columnId.orEmpty()}_$topicId"

    private fun progressKey(topicId: String): String = wizardKey("wizard_progress", topicId)

    /** 勾选状态单独存一份：进度是按步骤记的，勾选是「用户想装什么」的偏好，跨进度保留。 */
    private fun optedKey(topicId: String): String = wizardKey("wizard_opted", topicId)

    /** askUser + 索引里声明了包名：界面只提供「打开应用」，不代用户执行。 */
    private fun RepoColumnStep.isExternalAppStep(): Boolean = externalAppPackage().isNotEmpty()


    /** 旧版本把“已经装了，跳过”写进了进度记录；恢复时统一成新文案，避免老用户继续看到旧措辞。 */
    private fun modernizeInstalledMessage(message: String): String {
        val module = Regex("^模块 (.+?) 已经装了，跳过.*$").find(message)
        if (module != null) return "已安装模块 ${module.groupValues[1]}，将跳过"
        val app = Regex("^(.+?) 已经装了，跳过.*$").find(message)
        if (app != null) return "已安装 ${app.groupValues[1]}，将跳过"
        return message
    }

    /** 只认已知状态名；RUNNING 之类的中间态一律回落到 PENDING（重启后它确实没在跑了）。 */
    private fun String.toColumnStepStatus(): ColumnStepStatus = when (this) {
        ColumnStepStatus.SUCCESS.name -> ColumnStepStatus.SUCCESS
        ColumnStepStatus.SKIPPED.name -> ColumnStepStatus.SKIPPED
        ColumnStepStatus.NEEDS_USER.name -> ColumnStepStatus.NEEDS_USER
        ColumnStepStatus.FAILED.name -> ColumnStepStatus.FAILED
        else -> ColumnStepStatus.PENDING
    }

    private fun appendLog(line: String) {
        if (line.isBlank()) return
        _uiState.update { state ->
            state.copy(log = (state.log + line).takeLast(MAX_LOG_LINES))
        }
    }

    /**
     * 只把「真的做完了」算落定。NEEDS_USER 是「等你动手」——重启还没做、安装器还开着、
     * 还要你自己看结果，把它算成完成会让用户在一次都没重启的情况下看到「全部处理完毕」。
     */
    private val ColumnStepStatus.isSettled: Boolean
        get() = this == ColumnStepStatus.SUCCESS || this == ColumnStepStatus.SKIPPED

    /** 恢复进度复核结果：确实装着 / 已经不在了 / root 不可用或 id 非法，无法确认。 */
    private sealed interface RestoreVerdict {
        object Installed : RestoreVerdict
        data class Missing(val moduleId: String) : RestoreVerdict
        data class Unverifiable(val moduleId: String) : RestoreVerdict
    }

    private companion object {
        /** 重启前的倒计时秒数：够用户看清提示，又不至于等太久。 */
        const val REBOOT_COUNTDOWN_SECONDS = 10

        /** 密钥注入主方案的步骤 id：它失败时自动降级到 hidden 的备选步骤。 */
        const val COLUMN_STEP_TEE_SIMULATOR = "tee-simulator"

        /** 日志上限：长步骤（模块安装）输出很多，不截断会把内存和 UI 一起拖慢。 */
        const val MAX_LOG_LINES = 400

        /** 一份完整 keybox.xml（3 级证书链 + ECDSA 私钥）通常在 10 KiB 以上，低于这个数一定是选错了文件。 */
        const val MIN_KEYBOX_LENGTH = 1000

        /** keybox.xml 超过这么多天就认为过期，进专题时自动换一份新的。 */
        const val KEYBOX_AUTO_UPDATE_DAYS = 7

        /** 向导进度单独放一个文件，别和设置项混在一起。 */
        const val COLUMN_PREFS = "column_wizard"

        /** 每条步骤状态里存的说明文字上限，只为让人看懂上次停在哪，不承担完整日志职责。 */
        const val MAX_SAVED_MESSAGE_CHARS = 300

        /** 无法复核设备状态时追加在旧说明后的提示；重复恢复时不重复追加。 */
        const val STALE_RECORD_NOTE = "（上次记录，设备状态可能已变）"
    }
}
