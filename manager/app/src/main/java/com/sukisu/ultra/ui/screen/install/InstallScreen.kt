@file:Suppress("RETURN_VALUE_NOT_USED", "RETURN_VALUE_NOT_USED_COERCION")

package com.sukisu.ultra.ui.screen.install

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.dropUnlessResumed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.sukisu.ultra.R
import com.sukisu.ultra.getKernelVersion
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.choosekmidialog.ChooseKmiDialog
import com.sukisu.ultra.ui.kernelFlash.KpmPatchOption
import com.sukisu.ultra.ui.kernelFlash.component.SlotSelectionDialog
import com.sukisu.ultra.ui.component.dialog.rememberLoadingDialog
import com.sukisu.ultra.ui.kernelFlash.rememberAnyKernel3State
import com.sukisu.ultra.ui.navigation3.LocalNavigator
import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.navigation3.ZipType
import com.sukisu.ultra.ui.navigation3.detectZipType
import com.sukisu.ultra.ui.screen.flash.FlashIt
import com.sukisu.ultra.ui.screen.susfs.util.SuSFSManager
import com.sukisu.ultra.ui.util.LkmSelection
import com.sukisu.ultra.ui.util.getAvailablePartitions
import com.sukisu.ultra.ui.util.getCurrentKmi
import com.sukisu.ultra.ui.util.getDefaultPartition
import com.sukisu.ultra.ui.util.getLoadedBlockableModules
import com.sukisu.ultra.ui.util.isBlockModulesValid
import com.sukisu.ultra.ui.util.getSlotSuffix
import com.sukisu.ultra.ui.util.isAbDevice
import kotlinx.coroutines.withContext
import com.sukisu.ultra.ui.component.dialog.ConfirmResult
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog
import com.sukisu.ultra.ui.util.KNOWN_BLOCKABLE_MODULES
import com.sukisu.ultra.ui.util.parseBlockModules
import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalResources
import com.sukisu.ultra.ui.component.dialog.DownloadDialog
import com.sukisu.ultra.ui.util.*
import top.yukonga.miuix.kmp.basic.SnackbarHostState as MiuixSnackbarHostState

/** 伪装值输入停止后等待的落盘防抖时长（毫秒）。 */
private const val SPOOF_SAVE_DEBOUNCE_MS = 400L

/**
 * 离页 flush：只有仍处于开启/root 可用且输入尚脏（防抖还没成功落盘）时才需要补写。
 * 返回 null 表示无需写；空串按既有口径写 "default"。
 */
internal fun spoofFlushValues(
    spoofEnabled: Boolean,
    rootAvailable: Boolean,
    releaseDirty: Boolean,
    versionDirty: Boolean,
    release: String,
    version: String,
): Pair<String?, String?> {
    if (!spoofEnabled || !rootAvailable) return null to null
    val releaseValue = if (releaseDirty) release.trim().ifBlank { "default" } else null
    val versionValue = if (versionDirty) version.trim().ifBlank { "default" } else null
    return releaseValue to versionValue
}

/** 在互斥锁保护下把非空伪装值落盘；单值写失败不阻断另一个值。 */
internal fun launchSpoofSave(
    scope: CoroutineScope,
    mutex: Mutex,
    release: String?,
    version: String?,
    saveRelease: suspend (String) -> Unit,
    saveVersion: suspend (String) -> Unit,
): Job? {
    if (release == null && version == null) return null
    return scope.launch {
        mutex.withLock {
            if (release != null) runCatching { saveRelease(release) }
            if (version != null) runCatching { saveVersion(version) }
        }
    }
}

/**
 * 离开安装页时的实际 flush 接线：按脏标记决定要写的值，再走与防抖/关闭共用的
 * 互斥落盘入口。单独抽出来便于单测验证 onDispose 的落盘链路。
 */
internal fun flushSpoofOnDispose(
    spoofEnabled: Boolean,
    rootAvailable: Boolean,
    releaseDirty: Boolean,
    versionDirty: Boolean,
    release: String,
    version: String,
    scope: CoroutineScope,
    mutex: Mutex,
    saveRelease: suspend (String) -> Unit,
    saveVersion: suspend (String) -> Unit,
): Job? {

    val (releaseValue, versionValue) = spoofFlushValues(
        spoofEnabled = spoofEnabled,
        rootAvailable = rootAvailable,
        releaseDirty = releaseDirty,
        versionDirty = versionDirty,
        release = release,
        version = version,
    )
    return launchSpoofSave(scope, mutex, releaseValue, versionValue, saveRelease, saveVersion)
}

@Composable
fun InstallScreen(
    preselectedKernelUri: Uri? = null
) {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val snackbarHost = remember { SnackbarHostState() }
    val miuixSnackbarHost = remember { MiuixSnackbarHostState() }
    val uiMode = LocalUiMode.current
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    var probeJob by remember { mutableStateOf<Job?>(null) }
    val loadingDialog = rememberLoadingDialog()
    val confirmDialog = rememberConfirmDialog()

    val installMethodState = rememberSaveable { mutableStateOf<InstallMethod?>(null) }
    var installMethod by installMethodState
    var downloadDialogShown by rememberSaveable { mutableStateOf(false) }
    var remotePartitions by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var remotePartitionSelectionIndex by rememberSaveable { mutableIntStateOf(0) }
    var lkmSelection by rememberSaveable { mutableStateOf<LkmSelection>(LkmSelection.KmiNone) }
    var partitionSelectionIndex by rememberSaveable { mutableIntStateOf(0) }
    var hasCustomSelected by rememberSaveable { mutableStateOf(false) }
    val showChooseKmiDialog = rememberSaveable { mutableStateOf(false) }
    var advancedOptionsShown by rememberSaveable { mutableStateOf(false) }
    var allowShell by rememberSaveable { mutableStateOf(false) }
    var enableAdb by rememberSaveable { mutableStateOf(false) }
    var forceBackup by rememberSaveable { mutableStateOf(false) }
    var kpmPatchOption by rememberSaveable { mutableStateOf(KpmPatchOption.FOLLOW_KERNEL) }
    val kpmEnabled = kpmPatchOption.enabled
    val kpmUndo = kpmPatchOption.undo
    val canPatchKpm = android.os.Build.SUPPORTED_ABIS.contains("arm64-v8a")
    val rootAvailable by produceState(initialValue = false) { value = rootAvailable() }
    var kpmKernelModuleEnabled by rememberSaveable { mutableStateOf(false) }
    var kpmKernelModuleUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    val isStandaloneKpm = installMethod == null && canPatchKpm && kpmEnabled
    val isStandaloneKpmModule =
        installMethod == null && canPatchKpm && rootAvailable && kpmKernelModuleEnabled
    var kpmBootExpanded by rememberSaveable { mutableStateOf(false) }
    var kpmBootUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var blockModulesEnabled by rememberSaveable { mutableStateOf(false) }
    var blockModules by rememberSaveable { mutableStateOf("") }
    var blockModulesPrefilled by rememberSaveable { mutableStateOf(false) }
    // Blocking a module the device needs can bootloop it, so nothing is
    // blocked unless the user explicitly opts in.
    val effectiveBlockModules = if (blockModulesEnabled) blockModules else ""

    // Pre-fill the block list with the known anti-root modules actually loaded
    // on this device, once. It only takes effect once the user opts in.
    LaunchedEffect(Unit) {
        if (!blockModulesPrefilled) {
            blockModulesPrefilled = true
            val detected = getLoadedBlockableModules()
            if (detected.isNotEmpty() && blockModules.isBlank()) {
                blockModules = detected.joinToString(",")
            }
        }
    }

    val bootConfig by produceState(initialValue = BootConfig()) { value = getBootConfig() }
    var spoofEnabled by rememberSaveable { mutableStateOf(false) }
    var spoofRelease by rememberSaveable { mutableStateOf("") }
    var spoofVersion by rememberSaveable { mutableStateOf("") }
    var spoofPrefilled by rememberSaveable { mutableStateOf(false) }
    // 伪装值落盘：防抖期间取消上一个待写入任务；互斥锁保证两次写入串行，避免快速打字产生乱序陈旧写入。
    val spoofSaveMutex = remember { Mutex() }
    var spoofReleaseJob by remember { mutableStateOf<Job?>(null) }
    var spoofVersionJob by remember { mutableStateOf<Job?>(null) }
    var spoofReleaseDirty by remember { mutableStateOf(false) }
    var spoofVersionDirty by remember { mutableStateOf(false) }

    // 写入使用独立作用域：关闭开关/离开页面时即使 composition scope 已取消，
    // 已经决定要写的值也能在互斥锁保护下完成落盘。
    fun persistSpoofValues(release: String?, version: String?) {
        if (release == null && version == null) return
        launchSpoofSave(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            mutex = spoofSaveMutex,
            release = release,
            version = version,
            saveRelease = { SuSFSManager.saveUnameValue(it) },
            saveVersion = { SuSFSManager.saveBuildTimeValue(it) },
        )
    }

    LaunchedEffect(Unit) {
        if (!spoofPrefilled) {
            spoofPrefilled = true
            val (release, version) = withContext(Dispatchers.IO) {
                SuSFSManager.getKernelSpoofRelease() to SuSFSManager.getKernelSpoofVersion()
            }
            if (spoofRelease.isEmpty()) spoofRelease = release
            if (spoofVersion.isEmpty()) spoofVersion = version
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            spoofReleaseJob?.cancel()
            spoofVersionJob?.cancel()
            flushSpoofOnDispose(
                spoofEnabled = spoofEnabled,
                rootAvailable = rootAvailable,
                releaseDirty = spoofReleaseDirty,
                versionDirty = spoofVersionDirty,
                release = spoofRelease,
                version = spoofVersion,
                scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
                mutex = spoofSaveMutex,
                saveRelease = { SuSFSManager.saveUnameValue(it) },
                saveVersion = { SuSFSManager.saveBuildTimeValue(it) },
            )
        }
    }

    val effectiveSpoofRelease = if (spoofEnabled) spoofRelease else ""
    val effectiveSpoofVersion = if (spoofEnabled) spoofVersion else ""

    LaunchedEffect(bootConfig) {
        // boot 镜像里已有伪装配置/高级选项时，默认保留原值，避免静默覆盖
        if (bootConfig.spoofRelease.isNotEmpty() || bootConfig.spoofVersion.isNotEmpty()) {
            spoofEnabled = true
        }
        if (bootConfig.allowShell) {
            allowShell = true
        }
        spoofRelease = bootConfig.spoofRelease.ifEmpty { spoofRelease }
        spoofVersion = bootConfig.spoofVersion.ifEmpty { spoofVersion }
    }

    val currentKmi by produceState(initialValue = "") { value = getCurrentKmi() }
    val kpmBundledModuleAvailable by produceState(initialValue = false, currentKmi) {
        value = currentKmi.isNotBlank() && runCatching {
            ksuApp.assets.open("kpm/modules/kpm-$currentKmi.ko").close()
        }.isSuccess
    }
    // 引导镜像自带 kpimg 时，KPM 由内核本身提供，再额外加载 kpm.ko 既没必要也容易混淆；
    // 探测失败（Unknown）同样保守隐藏模块区域。
    val kpmHost by produceState(initialValue = KpmHost.Unknown, rootAvailable, canPatchKpm) {
        value = if (rootAvailable && canPatchKpm) getKpmHost() else KpmHost.Unknown
    }
    val kpmKernelModuleAvailable =
        kpmHost == KpmHost.Module || kpmHost == KpmHost.None
    LaunchedEffect(kpmHost) {
        // 当前内核自带 KPM 时，上一次开机留下的模块开关已无意义，重置它
        if (kpmHost == KpmHost.BootImage) kpmKernelModuleEnabled = false
    }
    val partitions by produceState(initialValue = emptyList()) { value = getAvailablePartitions() }
    val defaultPartition by produceState(initialValue = "") { value = getDefaultPartition() }
    val isAbDevice by produceState(initialValue = false) { value = isAbDevice() }
    val isGkiDevice by produceState(initialValue = false) { value = getKernelVersion().isGKI() }

    // 新手说明：每个安装方式下面都带一句「什么时候用它、它做什么」，避免只看到术语不敢选。
    val selectFileSummary = stringResource(id = R.string.install_method_select_file_summary, defaultPartition)
    val downloadFileSummary = stringResource(R.string.install_method_download_file_summary)
    val directInstallSummary = stringResource(R.string.install_method_direct_install_summary)
    val inactiveSlotSummary = stringResource(R.string.install_method_inactive_slot_summary)

    val horizonKernelSummary = stringResource(R.string.horizon_kernel_summary)
    val installMethodOptions = remember(
        rootAvailable,
        isAbDevice,
        isGkiDevice,
        selectFileSummary,
        downloadFileSummary,
        directInstallSummary,
        inactiveSlotSummary,
        horizonKernelSummary,
    ) {
        buildList {
            // LKM boot-image patching needs a GKI 5.10+ kernel. Pre-5.10
            // kernels cannot load the bundled module, so only AnyKernel3
            // (kernel image replacement) is offered there.
            if (isGkiDevice) {
                add(InstallMethod.SelectFile(summary = selectFileSummary))
                add(InstallMethod.DownloadFile(summary = downloadFileSummary))
                if (rootAvailable) {
                    add(InstallMethod.DirectInstall(summary = directInstallSummary))
                    if (isAbDevice) {
                        add(InstallMethod.DirectInstallToInactiveSlot(summary = inactiveSlotSummary))
                    }
                }
            }
            if (rootAvailable) {
                add(InstallMethod.HorizonKernel(summary = horizonKernelSummary))
            }
        }
    }

    // AnyKernel3 状态
    val anyKernel3State = rememberAnyKernel3State(
        installMethodState = installMethodState,
        preselectedKernelUri = preselectedKernelUri?.toString(),
        horizonKernelSummary = horizonKernelSummary,
        isAbDevice = isAbDevice
    )

    val showSlotSelectionDialog = anyKernel3State.showSlotSelectionDialog && isAbDevice

    // 槽位选择对话框
    run {
        SlotSelectionDialog(
            show = showSlotSelectionDialog,
            onDismiss = { anyKernel3State.onDismissSlotDialog() },
            onSlotSelected = { slot ->
                anyKernel3State.onSlotSelected(slot)
            }
        )
    }

    val isOta = installMethod is InstallMethod.DirectInstallToInactiveSlot
    val slotSuffix by produceState(initialValue = "", isOta) { value = getSlotSuffix(isOta) }
    val defaultIndex = remember(partitions, defaultPartition) {
        partitions.indexOf(defaultPartition).coerceAtLeast(0)
    }

    LaunchedEffect(partitions, defaultIndex, hasCustomSelected) {
        if (partitions.isEmpty()) return@LaunchedEffect
        if (!hasCustomSelected) {
            partitionSelectionIndex = defaultIndex.coerceIn(0, partitions.lastIndex)
        } else if (partitionSelectionIndex > partitions.lastIndex) {
            partitionSelectionIndex = partitions.lastIndex
        }
    }

    val displayPartitions = remember(partitions, defaultPartition) {
        partitions.map { name -> if (defaultPartition == name) "$name (default)" else name }
    }
    val remoteDisplayPartitions = remember(remotePartitions, defaultPartition) {
        remotePartitions.map { name -> if (defaultPartition == name) "$name (default)" else name }
    }

    fun showMessage(message: String) {
        scope.launch {
            if (uiMode == UiMode.Material) {
                snackbarHost.showSnackbar(message)
            } else {
                miuixSnackbarHost.showSnackbar(message)
            }
        }
    }

    val blockModulesInvalidMessage = stringResource(R.string.install_block_modules_invalid)
    val doInstall: () -> Unit = {
        if (isStandaloneKpmModule && kpmKernelModuleAvailable) {
            if (kpmKernelModuleUri == null && !kpmBundledModuleAvailable) {
                showMessage(resources.getString(R.string.install_kpm_module_unavailable))
            } else {
                navigator.push(Route.Flash(FlashIt.InstallKpmModule(kpmKernelModuleUri)))
            }
        } else if (isStandaloneKpm) {
            navigator.push(Route.Flash(FlashIt.PatchKpmBoot(boot = kpmBootUri, undo = kpmUndo)))
        } else if (!isBlockModulesValid(effectiveBlockModules)) {
            showMessage(blockModulesInvalidMessage)
        } else installMethod?.let { method ->
            if (kpmEnabled && method is InstallMethod.DirectInstallToInactiveSlot) {
                showMessage(resources.getString(R.string.install_kpm_inactive_unsupported))
                return@let
            }
            when (method) {
                is InstallMethod.HorizonKernel -> {
                    method.uri?.let { uri ->
                        navigator.push(
                            Route.KernelFlash(
                                kernelUri = uri,
                                selectedSlot = method.slot,
                                kpmPatchEnabled = kpmPatchOption == KpmPatchOption.PATCH_KPM,
                                kpmUndoPatch = kpmPatchOption == KpmPatchOption.UNDO_PATCH_KPM
                            )
                        )
                    }
                }
                else -> {
                    val isOta = method is InstallMethod.DirectInstallToInactiveSlot
                    navigator.push(
                        Route.Flash(
                            when (method) {
                                is InstallMethod.DownloadFile -> FlashIt.DownloadBoot(
                                    url = method.url ?: return@let,
                                    partition = method.partition ?: return@let,
                                    kpmEnabled = kpmEnabled,
                                    kpmUndo = kpmUndo,
                                    kpmBoot = kpmBootUri,
                                    lkm = lkmSelection,
                                    allowShell = allowShell,
                                    enableAdb = enableAdb,
                                    backup = forceBackup,
                                    blockModules = effectiveBlockModules,
                                    spoofRelease = effectiveSpoofRelease.trim(),
                                    spoofVersion = effectiveSpoofVersion.trim(),
                                )
                                else -> FlashIt.FlashBoot(
                                    boot = if (method is InstallMethod.SelectFile) method.uri else null,
                                    kpmEnabled = kpmEnabled,
                                    kpmUndo = kpmUndo,
                                    kpmBoot = kpmBootUri,
                                    lkm = lkmSelection,
                                    ota = isOta,
                                    partition = partitions.getOrNull(partitionSelectionIndex),
                                    allowShell = allowShell,
                                    enableAdb = enableAdb,
                                    backup = method is InstallMethod.SelectFile && forceBackup,
                                    blockModules = effectiveBlockModules,
                                    spoofRelease = effectiveSpoofRelease.trim(),
                                    spoofVersion = effectiveSpoofVersion.trim(),
                                )
                            }
                        )
                    )
                }
            }
        }
    }

    val onInstall: () -> Unit = {
        val unknownModules = if (isStandaloneKpm || isStandaloneKpmModule || !isBlockModulesValid(effectiveBlockModules)) {
            emptyList()
        } else {
            parseBlockModules(effectiveBlockModules).filter { it !in KNOWN_BLOCKABLE_MODULES }
        }
        if (unknownModules.isEmpty()) {
            doInstall()
        } else {
            scope.launch {
                val result = confirmDialog.awaitConfirm(
                    title = resources.getString(R.string.install_block_modules_unknown_title),
                    content = resources.getString(
                        R.string.install_block_modules_unknown_content,
                        unknownModules.joinToString(", ")
                    ),
                    confirm = resources.getString(R.string.confirm),
                    dismiss = resources.getString(R.string.cancel)
                )
                if (result == ConfirmResult.Confirmed) doInstall()
            }
        }
    }

    ChooseKmiDialog(
        show = showChooseKmiDialog.value,
        onDismissRequest = { showChooseKmiDialog.value = false },
        onSelected = { kmi ->
            kmi?.let {
                lkmSelection = LkmSelection.KmiString(it)
                onInstall()
            }
        }
    )

    DownloadDialog(
        show = downloadDialogShown,
        onConfirm = { url ->
            downloadDialogShown = false
            probeJob?.cancel()
            probeJob = scope.launch {
                try {
                    loadingDialog.showLoading()
                    val result = probeRemoteBootPartitions(url)
                    if (result.partitions.isEmpty()) {
                        showMessage(resources.getString(R.string.download_no_boot_partition))
                    } else {
                        val defaultIdx = result.partitions.indexOf(defaultPartition).coerceAtLeast(0)
                        remotePartitions = result.partitions
                        remotePartitionSelectionIndex = defaultIdx
                        installMethod = InstallMethod.DownloadFile(
                            url = url,
                            partition = result.partitions[defaultIdx],
                            summary = downloadFileSummary,
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    showMessage(
                        resources.getString(R.string.download_probe_failed, e.message ?: "")
                    )
                } finally {
                    loadingDialog.hide()
                }
            }
        },
        onDismiss = { downloadDialogShown = false }
    )

    val selectLkmLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        if (it.resultCode == Activity.RESULT_OK) {
            it.data?.data?.let { uri ->
                if (isKoFile(context, uri)) {
                    lkmSelection = LkmSelection.LkmUri(uri)
                } else {
                    lkmSelection = LkmSelection.KmiNone
                    showMessage(resources.getString(R.string.install_only_support_ko_file))
                }
            }
        }
    }
    val selectImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val uri = it.data?.data
        if (it.resultCode != Activity.RESULT_OK || uri == null) {
            installMethod = null
            return@rememberLauncherForActivityResult
        }
        val option = when (installMethod) {
            is InstallMethod.SelectFile -> InstallMethod.SelectFile(uri, summary = selectFileSummary)
            is InstallMethod.HorizonKernel -> InstallMethod.HorizonKernel(uri, summary = horizonKernelSummary)
            else -> null
        }
        option?.let { opt ->
            if (opt is InstallMethod.HorizonKernel) {
                // 内部入口与外部 intent 走同一套包结构判据：AK3 内核包 / 模块包 / 无法识别
                scope.launch {
                    val zipType = withContext(Dispatchers.IO) { detectZipType(context, uri) }
                    if (zipType != ZipType.ANYKERNEL3) {
                        // 误选模块包或无法识别：按无效包提示，不进入内核刷写流程
                        showMessage(
                            resources.getString(R.string.module_zip_invalid_title) + "\n" +
                                resources.getString(R.string.module_zip_invalid_message)
                        )
                        return@launch
                    }
                    installMethod = opt
                    // 对于 HorizonKernel，需要触发 AnyKernel3 流程（槽位选择和 KPM 修补）
                    anyKernel3State.onHorizonKernelSelected(opt)
                }
            } else {
                installMethod = opt
            }
        }
    }

    val selectKpmModuleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                if (isKoFile(context, uri)) {
                    kpmKernelModuleUri = uri
                } else {
                    showMessage(resources.getString(R.string.install_only_support_ko_file))
                }
            }
        }
    }

    val selectKpmBootLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                if (isBootImageCandidate(context, uri)) {
                    kpmBootUri = uri
                } else {
                    showMessage(context.resources.getString(R.string.install_kpm_boot_invalid))
                }
            }
        }
    }

    val state = InstallUiState(
        installMethod = installMethod,
        lkmSelection = lkmSelection,
        partitionSelectionIndex = partitionSelectionIndex,
        displayPartitions = displayPartitions,
        remoteDisplayPartitions = remoteDisplayPartitions,
        remotePartitionSelectionIndex = remotePartitionSelectionIndex,
        currentKmi = currentKmi,
        slotSuffix = slotSuffix,
        installMethodOptions = installMethodOptions,
        canSelectPartition = installMethod is InstallMethod.DirectInstall ||
            installMethod is InstallMethod.DirectInstallToInactiveSlot ||
            installMethod is InstallMethod.DownloadFile,
        advancedOptionsShown = advancedOptionsShown,
        allowShell = allowShell,
        enableAdb = enableAdb,
        forceBackup = forceBackup,
        canForceBackup = installMethod is InstallMethod.SelectFile,
        kpmPatchOption = kpmPatchOption,
        kpmBootExpanded = kpmBootExpanded,
        kpmBootUri = kpmBootUri,
        kpmKernelModuleEnabled = kpmKernelModuleEnabled,
        kpmKernelModuleUri = kpmKernelModuleUri,
        kpmKernelModuleAvailable = kpmKernelModuleAvailable,
        kpmBundledModuleAvailable = kpmBundledModuleAvailable,
        canPatchKpm = canPatchKpm,
        rootAvailable = rootAvailable,
        blockModulesEnabled = blockModulesEnabled,
        blockModules = blockModules,
        blockModulesValid = isBlockModulesValid(effectiveBlockModules),
        spoofEnabled = spoofEnabled,
        spoofRelease = spoofRelease,
        spoofVersion = spoofVersion,
    )
    val actions = InstallScreenActions(
        onBack = dropUnlessResumed { navigator.pop() },
        onSelectMethod = { method ->
            kpmKernelModuleEnabled = false
            if (method is InstallMethod.HorizonKernel && method.uri != null) {
                anyKernel3State.onHorizonKernelSelected(method)
            } else {
                installMethod = method
            }
        },
        onDownloadFile = {
            kpmKernelModuleEnabled = false
            downloadDialogShown = true
        },
        onSelectBootImage = { method ->
            kpmKernelModuleEnabled = false
            // 在打开文件选择器之前，先设置 installMethod
            installMethod = method
            selectImageLauncher.launch(Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "application/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/octet-stream", "application/zip"))
            })
        },
        onUploadLkm = {
            selectLkmLauncher.launch(Intent(Intent.ACTION_GET_CONTENT).apply { type = "application/octet-stream" })
        },
        onClearLkm = { lkmSelection = LkmSelection.KmiNone },
        onSelectPartition = { index ->
            hasCustomSelected = true
            val method = installMethod
            if (method is InstallMethod.DownloadFile) {
                remotePartitionSelectionIndex = index
                installMethod = method.copy(partition = remotePartitions.getOrNull(index))
            } else {
                partitionSelectionIndex = index
            }
        },
        onNext = {
            val isLkmSelected = lkmSelection != LkmSelection.KmiNone
            val isKmiUnknown = currentKmi.isBlank()
            val isKmiUnresolved = when (installMethod) {
                // The download flow extracts the KMI itself; no manual
                // selection needed.
                is InstallMethod.DownloadFile -> false
                is InstallMethod.SelectFile -> true
                else -> isKmiUnknown
            }
            if (!isStandaloneKpm && !isStandaloneKpmModule && isGkiDevice && !isLkmSelected && isKmiUnresolved && installMethod !is InstallMethod.HorizonKernel) {
                showChooseKmiDialog.value = true
            } else {
                onInstall()
            }
        },
        onAdvancedOptionsClicked = {
            advancedOptionsShown = !advancedOptionsShown
        },
        onPatchKpmFile = {
            kpmKernelModuleEnabled = false
            selectKpmBootLauncher.launch(Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/octet-stream", "application/x-boot-img"))
            })
        },
        onKpmOptionChange = { kpmPatchOption = it },
        onToggleKpmBoot = { kpmBootExpanded = !kpmBootExpanded },
        onClearKpmBoot = { kpmBootUri = null },
        onToggleKpmKernelModule = { enabled ->
            kpmKernelModuleEnabled = enabled
            if (enabled) {
                // 内核模块是加载进当前运行的内核的，与刷写引导镜像的流程混在一起会误导用户
                installMethod = null
                kpmBootExpanded = false
            }
        },
        onSelectKpmKernelModule = {
            selectKpmModuleLauncher.launch(Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "*/*"
            })
        },
        onClearKpmKernelModule = { kpmKernelModuleUri = null },
        onTestKpmKernelModule = {
            if (kpmKernelModuleUri == null && !kpmBundledModuleAvailable) {
                showMessage(resources.getString(R.string.install_kpm_module_unavailable))
            } else {
                navigator.push(Route.Flash(FlashIt.InstallKpmModule(kpmKernelModuleUri, persist = false)))
            }
        },
        onRemoveKpmKernelModule = {
            navigator.push(Route.Flash(FlashIt.RemoveKpmModule))
        },
        onSelectAllowShell = {
            allowShell = it
        },
        onSelectEnableAdb = {
            enableAdb = it
        },
        onSelectForceBackup = {
            forceBackup = it
        },
        onSpoofEnabledChange = {
            spoofEnabled = it
            if (!it) {
                spoofReleaseJob?.cancel()
                spoofVersionJob?.cancel()
                spoofReleaseJob = null
                spoofVersionJob = null
                spoofReleaseDirty = false
                spoofVersionDirty = false
                // 关闭开关时清空已填写的值
                spoofRelease = ""
                spoofVersion = ""
                if (rootAvailable) {
                    persistSpoofValues("default", "default")
                }
            }
        },
        onSpoofReleaseChange = {
            spoofRelease = it
            if (rootAvailable) {
                spoofReleaseDirty = true
                spoofReleaseJob?.cancel()
                spoofReleaseJob = scope.launch {
                    delay(SPOOF_SAVE_DEBOUNCE_MS)
                    spoofSaveMutex.withLock {
                        val saved = runCatching {
                            SuSFSManager.saveUnameValue(it.trim().ifBlank { "default" })
                        }.isSuccess
                        if (saved) spoofReleaseDirty = false
                    }
                }
            }
        },
        onSpoofVersionChange = {
            spoofVersion = it
            if (rootAvailable) {
                spoofVersionDirty = true
                spoofVersionJob?.cancel()
                spoofVersionJob = scope.launch {
                    delay(SPOOF_SAVE_DEBOUNCE_MS)
                    spoofSaveMutex.withLock {
                        val saved = runCatching {
                            SuSFSManager.saveBuildTimeValue(it.trim().ifBlank { "default" })
                        }.isSuccess
                        if (saved) spoofVersionDirty = false
                    }
                }
            }
        },
        onHorizonKernelSelected = { method ->
            anyKernel3State.onHorizonKernelSelected(method)
        },
        onReopenSlotDialog = { method ->
            anyKernel3State.onReopenSlotDialog(method)
        },
        onSelectBlockModules = {
            blockModulesEnabled = it
        },
        onBlockModulesChange = {
            blockModules = it
        }
    )

    when (LocalUiMode.current) {
        UiMode.Miuix -> InstallScreenMiuix(state, actions, miuixSnackbarHost)
        UiMode.Material -> InstallScreenMaterial(state, actions, snackbarHost)
    }
}
