package com.sukisu.ultra.ui.screen.module

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sukisu.ultra.data.model.Module
import com.sukisu.ultra.data.modulezip.ModuleZipArchive
import com.sukisu.ultra.data.modulezip.PendingModuleShareEntry
import com.sukisu.ultra.data.modulezip.PendingModuleShareRules
import com.sukisu.ultra.data.modulezip.PendingModuleShareStore
import com.sukisu.ultra.data.repository.isPostInstallModuleShareEnabled
import com.sukisu.ultra.ui.util.ModuleContribution
import com.sukisu.ultra.ui.util.listModules
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** 底部分享卡片里的一枚刚安装模块。 */
data class PostInstallShareCandidate(
    val id: String,
    val name: String,
    val version: String,
    val versionCode: Long,
    val author: String,
    val installedAt: Long,
)

data class ModulePostInstallShareUiState(
    val visible: Boolean = false,
    val candidates: List<PostInstallShareCandidate> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
)

/**
 * 安装后分享的总控：在 App 回到前台时检查「上次开机装过、本次开机还没问过」的模块，
 * 过滤掉已卸载、留存包丢失、已经收录的，再弹底部卡片。
 *
 * 判断都在 [Dispatchers.IO] 上做（读磁盘、解析 zip、查收录）；UI 只消费一个简单的
 * [ModulePostInstallShareUiState]。
 */
class ModulePostInstallShareViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(ModulePostInstallShareUiState())
    val uiState: StateFlow<ModulePostInstallShareUiState> = _uiState.asStateFlow()

    private var checking = false

    /** 当前卡片实际展示出来的完整待办快照，用户处理（分享/暂不分享）时按它精确消费。 */
    private var presentedEntries: List<PendingModuleShareEntry> = emptyList()

    /** 用户点「去分享」后选中的条目，等上传页把原始包搬进表单后再真正消费待办。 */
    private var sharingEntries: List<PendingModuleShareEntry> = emptyList()

    /**
     * 已开始异步清理的条目快照，用来挡住清理落盘前万一再次触发 ON_RESUME 时旧记录又弹一遍。
     * 用 (版本号, 安装时刻) 精确比对，之后用户重装同一个模块的新记录不受影响。
     */
    private val consumedUntil = ConcurrentHashMap<String, Pair<Long, Long>>()

    /** 每次回到前台调用；没有待办或已在展示时什么都不做。 */
    fun checkAfterResume() {
        if (checking || _uiState.value.visible) return
        checking = true
        viewModelScope.launch {
            try {
                val ready = withContext(Dispatchers.IO) { resolveCandidates() }
                if (ready.isNotEmpty()) {
                    presentedEntries = ready
                    _uiState.value = ModulePostInstallShareUiState(
                        visible = true,
                        candidates = ready.map {
                            PostInstallShareCandidate(
                                id = it.id,
                                name = it.name,
                                version = it.version,
                                versionCode = it.versionCode,
                                author = it.author,
                                installedAt = it.installedAt,
                            )
                        },
                        selectedIds = ready.mapTo(mutableSetOf()) { it.id },
                    )
                } else {
                    presentedEntries = emptyList()
                }
            } finally {
                checking = false
            }
        }
    }

    fun toggle(id: String) {
        val state = _uiState.value
        if (!state.visible) return
        val next = if (id in state.selectedIds) state.selectedIds - id else state.selectedIds + id
        _uiState.value = state.copy(selectedIds = next)
    }

    /**
     * 用户点「去分享」：先关掉卡片并把选中的 id 交给上传页预填。
     *
     * 这里**不立刻删待办**：上传页还要按待办去对应目录找原始包；等它把包复制进表单后
     * 由 [completeShare] 再消费。这样中途离开上传流程时，下次回前台仍能重新提醒。
     */
    fun takeSelectedForShare(): List<String> {
        val selected = _uiState.value.candidates
            .filter { it.id in _uiState.value.selectedIds }
            .map { it.id }
        if (selected.isEmpty()) return emptyList()
        val selectedSet = selected.toSet()
        sharingEntries = presentedEntries.filter { it.id in selectedSet }
        _uiState.value = ModulePostInstallShareUiState()
        return selected
    }

    /** 上传页已经处理完选中的原始包，真正消费这次卡片展示过的全部待办（含没勾选的）。 */
    fun completeShare() {
        val entries = presentedEntries
        sharingEntries = emptyList()
        presentedEntries = emptyList()
        consume(entries)
    }

    /** 复制原始包中途被取消（例如退出上传页）：释放防重入标记，但保留待办下次再提醒。 */
    fun releaseShareSelection() {
        sharingEntries = emptyList()
        presentedEntries = emptyList()
    }

    /** 用户点「暂不分享」、下滑或返回关闭卡片。 */
    fun dismiss() {
        // 只消费卡片上真正展示过的那些模块：没出结论（离线/服务不稳定）的条目要留到下次回前台
        // 再查，同一次开机里刚装、还没重启的条目也不能被一起清掉。
        val entries = presentedEntries.ifEmpty { entriesForCurrentCards() }
        presentedEntries = emptyList()
        sharingEntries = emptyList()
        _uiState.value = ModulePostInstallShareUiState()
        consume(entries)
    }

    private fun entriesForCurrentCards(): List<PendingModuleShareEntry> {
        val cards = _uiState.value.candidates
        if (cards.isEmpty()) return emptyList()
        val byId = PendingModuleShareStore.default().snapshot().associateBy { it.id }
        return cards.mapNotNull { card ->
            byId[card.id]?.takeIf {
                it.versionCode == card.versionCode && it.installedAt == card.installedAt
            }
        }
    }

    private fun consume(entries: List<PendingModuleShareEntry>) {
        if (entries.isEmpty()) return
        entries.forEach { entry ->
            consumedUntil[entry.id] = entry.versionCode to entry.installedAt
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val store = PendingModuleShareStore.default()
                store.removeMatching(entries)
                cleanupTemporaryArchives(entries)
            }
        }
    }

    private fun cleanupTemporaryArchives(entries: Collection<PendingModuleShareEntry>) {
        val shareArchive = ModuleZipArchive.pendingShare()
        entries.filter { it.temporaryArchive }.forEach { entry ->
            // 只在临时目录里还是同一版本时才删，避免误删刚被新一次安装覆盖进去的新包。
            val current = runCatching { shareArchive.entry(entry.id) }.getOrNull()
            if (current == null || current.meta.versionCode == entry.versionCode) {
                runCatching { shareArchive.remove(entry.id) }
            }
        }
    }

    private suspend fun resolveCandidates(): List<PendingModuleShareEntry> {
        val store = PendingModuleShareStore.default()
        val shareArchive = ModuleZipArchive.pendingShare()
        if (!isPostInstallModuleShareEnabled()) {
            // 开关被关掉后旧待办不该留到下次开启时突然冒出来；临时包一并回收。
            store.clear()
            runCatching { shareArchive.clear() }
            return emptyList()
        }
        val snapshot = store.snapshot()
        val liveEntries = snapshot.filterNot { entry ->
            val consumed = consumedUntil[entry.id] ?: return@filterNot false
            consumed.first == entry.versionCode && consumed.second == entry.installedAt
        }
        // 临时分享目录只服务当前待办：把没有对应待办的孤儿包清掉（异常退出、旧版本残留等）。
        // 正在交给上传页的条目也算「有待办」：此时原始包还没搬完，不能误删。
        runCatching {
            val keep = liveEntries.filter { it.temporaryArchive }
                .mapTo(mutableSetOf()) { ModuleZipArchive.safeId(it.id) }
            shareArchive.clearExcept(keep)
        }
        val entries = liveEntries.filterNot { entry ->
            sharingEntries.any {
                it.id == entry.id &&
                    it.versionCode == entry.versionCode &&
                    it.installedAt == entry.installedAt
            }
        }
        if (entries.isEmpty()) return emptyList()
        val currentBoot = PendingModuleShareStore.currentBootCount()
        val currentElapsed = SystemClock.elapsedRealtime()
        val afterReboot = entries.filter {
            PendingModuleShareRules.isAfterReboot(it, currentBoot, currentElapsed)
        }
        if (afterReboot.isEmpty()) return emptyList()

        // 刚开机时 root / ksud 可能还没就绪：读不到安装列表时这次先不删记录，等下次回前台再试。
        val installed = installedModuleVersionCodes() ?: return emptyList()
        val archive = ModuleZipArchive.default()
        val resolvable = mutableListOf<PendingModuleShareEntry>()
        val removeEntries = mutableListOf<PendingModuleShareEntry>()
        for (entry in afterReboot) {
            if (installed[entry.id] != entry.versionCode) {
                // 重启后已经被卸载，或安装目录里是另一个版本：这条安装已经过时，不再问。
                removeEntries += entry
                continue
            }
            val sourceArchive = if (entry.temporaryArchive) shareArchive else archive
            val archived = runCatching { sourceArchive.entry(entry.id) }.getOrNull()
            if (archived == null || archived.meta.versionCode != entry.versionCode) {
                // 没有可上传的原始包（留存失败/被清理/被新版本顶掉）：问了也传不了，静默清掉。
                removeEntries += entry
                continue
            }
            // 无法正常参与收录检查的条目（异常 id / 越界版本号）永远查不出结论，直接放弃，
            // 否则每次回前台都会重试它、白耗一次批量查询。
            if (!ModuleContribution.isValidId(entry.id) ||
                ModuleContributionEntry.checkableVersionCode(entry.versionCode) == null
            ) {
                removeEntries += entry
                continue
            }
            resolvable += entry.copy(
                name = archived.meta.name.ifBlank { entry.name },
                version = archived.meta.version.ifBlank { entry.version },
                author = archived.meta.author.ifBlank { entry.author },
                description = archived.meta.description.ifBlank { entry.description },
                updateJson = archived.meta.updateJson.ifBlank { entry.updateJson },
            )
        }
        if (resolvable.isEmpty()) {
            store.removeMatching(removeEntries)
            cleanupTemporaryArchives(removeEntries)
            return emptyList()
        }

        val modules = resolvable.map { it.toModule() }
        val statuses = ModuleContributionEntry.checkBatch(modules)
        val ready = mutableListOf<PendingModuleShareEntry>()
        for (entry in resolvable) {
            val key = "${entry.id}:${entry.versionCode}"
            val status = statuses[key]
            when {
                status == null -> {
                    // 查不出结论（离线/服务暂时不可用）：保留记录，下次回前台再试，不在本次弹。
                }

                PendingModuleShareRules.shouldPrompt(status) -> ready += entry
                else -> removeEntries += entry
            }
        }
        store.removeMatching(removeEntries)
        cleanupTemporaryArchives(removeEntries)
        return ready
    }

    private fun installedModuleVersionCodes(): Map<String, Long>? = runCatching {
        val array = JSONArray(listModules(requireSuccess = true))
        buildMap {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                if (id.isNotBlank()) put(id, obj.optLong("versionCode", 0L))
            }
        }
    }.getOrNull()

    private fun PendingModuleShareEntry.toModule(): Module = Module(
        id = id,
        name = name,
        author = author,
        version = version,
        versionCode = versionCode,
        description = description,
        enabled = true,
        update = false,
        remove = false,
        updateJson = updateJson,
        hasWebUi = false,
        hasActionScript = false,
        metamodule = false,
        actionIconPath = null,
        webUiIconPath = null,
    )
}
