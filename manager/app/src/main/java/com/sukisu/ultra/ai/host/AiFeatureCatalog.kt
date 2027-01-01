package com.sukisu.ultra.ai.host

import com.sukisu.ultra.ai.AiCapability
import com.sukisu.ultra.ai.AiCapabilityRegistry
import com.sukisu.ultra.ai.AiConfig
import com.sukisu.ultra.ai.AiSettings
import com.sukisu.ultra.ai.api.*

import android.os.SystemClock
import com.sukisu.ultra.Natives
import com.sukisu.ultra.data.repository.ModuleRepoRepositoryImpl
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.ui.component.bottombar.BottomBarDestination
import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.screen.settings.SettingsSection
import com.sukisu.ultra.ui.util.getKpmVersion
import com.sukisu.ultra.ui.util.getSuSFSStatus
import com.sukisu.ultra.ui.util.isNetworkAvailable
import com.sukisu.ultra.ui.util.rootAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

import java.util.Locale

/**
 * Host-specific destinations understood by the manager navigator. The library
 * only sees the [AiNavigationTarget] marker and hands the object back untouched.
 */
sealed interface ManagerAiTarget : AiNavigationTarget {
    data class Tab(
        val destination: BottomBarDestination,
        val section: String? = null,
    ) : ManagerAiTarget {
        
        val pageIndex: Int get() = destination.ordinal
    }

    data class Push(
        val route: Route,
        override val settingsFocus: AiSettingsTarget? = null,
    ) : ManagerAiTarget
}

data class AiFeatureAvailability(
    val isManager: Boolean,
    val rootAvailable: Boolean,
    val isPreviewMode: Boolean,
    val lkmMode: Boolean?,
    val safeMode: Boolean,
    val lateLoadMode: Boolean,
    val networkAvailable: Boolean,
    val kpmAvailable: Boolean,
    val susfsAvailable: Boolean,
    val rootProbeAllowed: Boolean = true,
    val extensionReadAllowed: Boolean = true,
)

data class AiFeatureEntry(
    val id: String,
    val title: String,
    val summary: String,
    val supported: Boolean,
    val openable: Boolean,
    val reason: String = "",
    val solution: String = "",
    val target: AiNavigationTarget? = null,
    
    /**
     * 能力登记表里对应的能力。非空时 supported 由 AiCapabilityRegistry 派生（读权限），
     * 不再由调用方手写的布尔值单独决定；null 表示这一页不属于任何能力域。
     */
    val capability: AiCapability? = null,

    val requires: List<String> = emptyList(),
)

/**
 * The catalogue behind the assistant's app knowledge. It covers every manager
 * page and section so the model can answer feature questions and either offer a
 * precise navigation button or explain exactly what is missing and how to fix it.
 */
object AiFeatureCatalog : AiFeatureService {

    private var cachedAt = 0L
    private var cached: AiFeatureAvailability? = null
    private var cachedRootProbe = true
    private var cachedExtensionRead = true
    private const val CACHE_MS = 15_000L

    /** section 归一：trim → camelCase 拆词 → 小写 → 空格/连字符转下划线；让 readScope、write-scope、read scope 都归一成 read_scope。 */
    internal fun normalizeSection(raw: String): String =
        raw.trim()
            .replace(Regex("([a-z0-9])([A-Z])")) { it.groupValues[1] + "_" + it.groupValues[2] }
            .lowercase(Locale.ROOT)
            .replace(Regex("""[\s-]+"""), "_")

    suspend fun availability(
        allowRootProbe: Boolean = true,
        extensionReadAllowed: Boolean = true,
        force: Boolean = false,
    ): AiFeatureAvailability = withContext(Dispatchers.IO) {
        val now = SystemClock.elapsedRealtime()
        cached?.let {
            if (!force &&
                cachedRootProbe == allowRootProbe &&
                cachedExtensionRead == extensionReadAllowed &&
                now - cachedAt < CACHE_MS
            ) {
                return@withContext it
            }
        }

        val manager = runCatching { Natives.isManager }.getOrDefault(false)
        val root = allowRootProbe && runCatching { rootAvailable() }.getOrDefault(false)
        val lkm = runCatching { Natives.isLkmMode }.getOrNull()
        val safe = runCatching { Natives.isSafeMode }.getOrDefault(false)
        val late = runCatching { Natives.isLateLoadMode }.getOrDefault(false)
        val network = runCatching { isNetworkAvailable(ksuApp) }.getOrDefault(false)
        val extensionProbe = allowRootProbe && extensionReadAllowed && manager && root
        val kpm = extensionProbe && runCatching {
            val version = getKpmVersion()
            version.isNotBlank() &&
                !version.contains("unsupported", true) &&
                !version.contains("error", true)
        }.getOrDefault(false)
        val susfs = extensionProbe && runCatching {
            getSuSFSStatus().equals("true", ignoreCase = true)
        }.getOrDefault(false)

        AiFeatureAvailability(
            isManager = manager,
            rootAvailable = root,
            isPreviewMode = root && !manager,
            lkmMode = lkm,
            safeMode = safe,
            lateLoadMode = late,
            networkAvailable = network,
            kpmAvailable = kpm,
            susfsAvailable = susfs,
            rootProbeAllowed = allowRootProbe,
            extensionReadAllowed = extensionReadAllowed,
        ).also {
            cached = it
            cachedAt = now
            cachedRootProbe = allowRootProbe
            cachedExtensionRead = extensionReadAllowed
        }
    }

    override suspend fun entriesJson(
        rootProbeAllowed: Boolean,
        extensionReadAllowed: Boolean,
    ): String {
        val availability = availability(rootProbeAllowed, extensionReadAllowed)
        return buildJsonObject {
            put("runtime", buildJsonObject {
                put("manager", availability.isManager)
                put("root", availability.rootAvailable)
                put("preview_mode", availability.isPreviewMode)
                put("lkm_mode", availability.lkmMode?.toString() ?: "")
                put("safe_mode", availability.safeMode)
                put("late_load", availability.lateLoadMode)
                put("network", availability.networkAvailable)
                put("kpm", availability.kpmAvailable)
                put("susfs", availability.susfsAvailable)
                put("extension_read_allowed", availability.extensionReadAllowed)
            })
            put("pages", buildJsonArray {
                entries(availability).forEach { entry ->
                    add(buildJsonObject {
                        put("id", entry.id)
                        put("title", AiFeatureTitles.displayTitle(entry.title))
                        put("summary", entry.summary)
                        put("supported", entry.supported)
                        put("openable", entry.openable)
                        if (entry.reason.isNotEmpty()) put("reason", entry.reason)
                        if (entry.solution.isNotEmpty()) put("solution", entry.solution)
                        if (entry.requires.isNotEmpty()) {
                            put("requires", buildJsonArray { entry.requires.forEach { add(it) } })
                        }
                        (entry.target as? ManagerAiTarget)?.takeIf { entry.supported }?.let { put("destination", it.describe()) }
                    })
                }
            })
        }.toString()
    }

    override suspend fun openPage(
        id: String,
        rootProbeAllowed: Boolean,
        extensionReadAllowed: Boolean,
        allowSuperuserRead: Boolean,
        packageName: String?,
        uid: Int?,
        moduleId: String?,
        section: String?,
        tab: String?,
        columnId: String?,
        topicId: String?,
    ): AiOpenPageResult {
        val availability = availability(rootProbeAllowed, extensionReadAllowed)
        val normalized = id.trim().lowercase().replace('-', '_')

        if (normalized == "app_profile" || normalized == "superuser_app_detail") {
            if (!allowSuperuserRead) {
                return AiOpenPageResult(
                    "Permission required for superuser data. Enable 'Allow superuser data' in the " +
                        "assistant settings, then retry."
                )
            }
            if (!availability.isManager) {
                return AiOpenPageResult(
                    "NOT SUPPORTED: App root profiles need a SukiSU kernel. $KERNEL_SOLUTION"
                )
            }
            // 目录条目同一道门控：root 前置与 SUPERUSER_ROOT 能力位都以条目工厂算出的
            // entry.supported 为准，避免早分支绕过能力降级口径。
            val entry = gateEntry(availability, "app_profile")
            if (entry == null || !entry.supported) {
                return unsupportedResult(entry)
            }
            if (packageName == ksuApp.packageName) {
                return AiOpenPageResult(
                    "The manager's own root profile is excluded from the app list."
                )
            }
            val resolvedUid = uid ?: packageName?.let { name ->
                runCatching {
                    ksuApp.packageManager.getApplicationInfo(name, 0).uid
                }.getOrNull()
            } ?: return AiOpenPageResult(
                "MISSING ARGUMENT: pass package_name or uid to open an app root profile."
            )
            if (resolvedUid <= 0) {
                return AiOpenPageResult("Invalid UID $resolvedUid; pass an installed app's uid.")
            }
            if (ksuApp.packageManager.getNameForUid(resolvedUid) == ksuApp.packageName) {
                return AiOpenPageResult(
                    "The manager's own root profile is excluded from the app list."
                )
            }
            val label = runCatching {
                ksuApp.packageManager.getApplicationInfo(
                    packageName ?: ksuApp.packageManager.getNameForUid(resolvedUid).orEmpty(),
                    0,
                ).loadLabel(ksuApp.packageManager).toString()
            }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: packageName
                ?: "uid $resolvedUid"
            return AiOpenPageResult(
                text = "A navigation button for the app profile '$label' is shown below. " +
                    "The user can tap it to open its root/temporary-root controls.",
                target = ManagerAiTarget.Push(Route.AppProfile(resolvedUid)),
                title = label,
            )
        }

        if (normalized == "module_repo_detail") {
            if (!availability.networkAvailable) {
                return AiOpenPageResult("NOT SUPPORTED: $NETWORK_REASON $NETWORK_SOLUTION")
            }
            // 目录条目同一道门控：MODULE_DATA 能力位以条目工厂算出的 entry.supported 为准。
            val entry = gateEntry(availability, "module_repo_detail")
            if (entry == null || !entry.supported) {
                return unsupportedResult(entry)
            }
            val targetModuleId = moduleId?.trim()?.takeIf { it.isNotEmpty() }
                ?: return AiOpenPageResult(
                    "MISSING ARGUMENT: pass module_id from module_search to open a registry module detail."
                )
            val module = runCatching {
                ModuleRepoRepositoryImpl().fetchModules().getOrThrow().modules
                    .firstOrNull { it.moduleId.equals(targetModuleId, true) }
                    ?: throw IllegalArgumentException("not found in the module repository index")
            }.getOrElse { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                return AiOpenPageResult(
                    "Cannot open module '$targetModuleId': ${error.message ?: "not found in the registry"}."
                )
            }
            val arg = module.toRepoModuleArg()
            return AiOpenPageResult(
                text = "A navigation button for '${arg.moduleName}' is shown below. " +
                    "The user can tap it to open the registry module detail.",
                target = ManagerAiTarget.Push(Route.ModuleRepoDetail(arg)),
                title = arg.moduleName,
            )
        }

        if (normalized == "module_column" || normalized == "column_wizard") {
            if (!availability.networkAvailable) {
                return AiOpenPageResult("NOT SUPPORTED: " + NETWORK_REASON + " " + NETWORK_SOLUTION)
            }
            // 目录条目同一道门控：column_wizard 的 kernelReady 前置、MODULE_DATA 能力位都由
            // 条目工厂算出的 entry.supported 统一判定，早分支不再单独只看网络。
            val catalogId = if (normalized == "module_column") "module_column" else "column_wizard"
            val entry = gateEntry(availability, catalogId)
            if (entry == null || !entry.supported) {
                return unsupportedResult(entry)
            }
            val targetColumnId = columnId?.trim()?.takeIf { it.isNotEmpty() }
                ?: return AiOpenPageResult(
                    "MISSING ARGUMENT: pass column_id from column_wizard action=list to open the column page."
                )
            if (normalized == "module_column") {
                return AiOpenPageResult(
                    text = "A navigation button for the column " + targetColumnId + " is shown below. " +
                        "The user can tap it to browse its topics and guides.",
                    target = ManagerAiTarget.Push(Route.ModuleColumn(targetColumnId)),
                    title = AiFeatureTitles.displayTitle("Column · " + targetColumnId),
                )
            }
            val targetTopicId = topicId?.trim()?.takeIf { it.isNotEmpty() }
                ?: return AiOpenPageResult(
                    "MISSING ARGUMENT: pass topic_id from column_wizard action=list to open the topic wizard."
                )
            return AiOpenPageResult(
                text = "A navigation button for the topic wizard " + targetTopicId + " is shown below. " +
                    "The wizard runs the same steps as column_wizard_run and keeps the ledger in sync.",
                target = ManagerAiTarget.Push(Route.ColumnWizard(targetColumnId, targetTopicId)),
                title = AiFeatureTitles.displayTitle("Wizard · " + targetTopicId),
            )
        }

        val entry = entries(availability).firstOrNull { it.id.equals(normalized, true) }
            ?: return AiOpenPageResult(
                "Unknown page '$id'. Known ids: ${entries(availability).joinToString { it.id }}"
            )

        // Optional precise section/tab overrides for generic ids.
        if (normalized == "settings" && !section.isNullOrBlank()) {
            val anchor = normalizeSection(section)
            if (anchor !in SettingsSection.ALL) {
                return AiOpenPageResult(
                    "Unknown Settings section '$section'. Use one of: " +
                        SettingsSection.ALL.joinToString() + "."
                )
            }
            return AiOpenPageResult(
                text = "A navigation button for Settings > $anchor is shown below.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, anchor),
                title = AiFeatureTitles.displayTitle("Settings · $anchor"),
            )
        }
        // AI 助手设置页的分节落点：目标挂在导航按钮上，用户真点击时再写入一次性信使，避免提前消费。
        if (normalized == "ai_settings" && !section.isNullOrBlank()) {
            val anchor = normalizeSection(section)
            val focusTarget = aiSettingsTargetFor(anchor) ?: return AiOpenPageResult(
                "Unknown assistant settings section '$section'. Use one of: " +
                    AI_SETTINGS_ANCHORS.joinToString() + "."
            )
            return AiOpenPageResult(
                text = "A navigation button for Assistant settings > $anchor is shown below. " +
                    "The assistant settings page scrolls to that group and highlights it.",
                target = ManagerAiTarget.Push(Route.AiSettings, focusTarget),
                title = AiFeatureTitles.displayTitle("Assistant settings · $anchor"),
            )
        }
        if (normalized == "appearance" && !section.isNullOrBlank()) {
            val appearanceSection = section.trim().lowercase().replace('-', '_')
            if (appearanceSection !in APPEARANCE_SECTIONS) {
                return AiOpenPageResult(
                    "Unknown Appearance section '$section'. Use one of: " +
                        APPEARANCE_SECTIONS.joinToString() + "."
                )
            }
            return AiOpenPageResult(
                text = "A navigation button for Appearance > $appearanceSection is shown below.",
                target = ManagerAiTarget.Push(Route.ColorPalette(appearanceSection)),
                title = AiFeatureTitles.displayTitle("Appearance · $appearanceSection"),
            )
        }
        if (normalized == "susfs" && !tab.isNullOrBlank()) {
            val suSfsTab = tab.trim().lowercase().replace('-', '_')
            if (suSfsTab !in SU_SFS_TABS) {
                return AiOpenPageResult(
                    "Unknown SuSFS tab '$tab'. Use one of: ${SU_SFS_TABS.joinToString()}."
                )
            }
            return AiOpenPageResult(
                text = "A navigation button for SuSFS > $suSfsTab is shown below.",
                target = ManagerAiTarget.Push(Route.SuSFS(suSfsTab)),
                title = AiFeatureTitles.displayTitle("SuSFS · $suSfsTab"),
            )
        }

        if (!entry.supported) {
            return AiOpenPageResult(
                "NOT SUPPORTED: ${entry.title} is unavailable. ${entry.reason} " +
                    "SOLUTION: ${entry.solution}"
            )
        }
        if (entry.requires.isNotEmpty() && entry.target == null) {
            return AiOpenPageResult(
                "MISSING ARGUMENT: ${entry.title} needs ${entry.requires.joinToString("/")}. " +
                    entry.solution
            )
        }
        val target = entry.target
        if (!entry.openable || target == null) {
            return AiOpenPageResult(
                "CANNOT OPEN DIRECTLY: ${entry.title}. ${entry.solution}"
            )
        }
        return AiOpenPageResult(
            text = "A navigation button for '${entry.title}' is shown below. The user can tap it to go there.",
            target = target,
            title = AiFeatureTitles.displayTitle(entry.title),
        )
    }

    /** openPage 早分支复用的目录条目查找：按 catalog id 取条目，找不到返回 null。 */
    private fun gateEntry(availability: AiFeatureAvailability, catalogId: String): AiFeatureEntry? =
        entries(availability).firstOrNull { it.id == catalogId }

    /** 与 :373 同款的 NOT SUPPORTED 结果；条目缺失时给通用降级文案。 */
    private fun unsupportedResult(entry: AiFeatureEntry?): AiOpenPageResult {
        if (entry == null) {
            return AiOpenPageResult("NOT SUPPORTED: This page is unavailable on the current device.")
        }
        return AiOpenPageResult(
            "NOT SUPPORTED: ${entry.title} is unavailable. ${entry.reason} " +
                "SOLUTION: ${entry.solution}"
        )
    }

    private fun entries(a: AiFeatureAvailability): List<AiFeatureEntry> {
        // 每次重建目录都重新读一次配置，避免缓存里的开关值过期。
        cachedConfig = null
        val manager = a.isManager
        val root = a.rootAvailable
        val kernelReady = manager && root
        return listOf(
            entry(
                id = "home",
                title = "Home",
                summary = "Dashboard: KernelSU/SukiSU status, version warnings, stats, AI assistant card and support links.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Home),
            ),
            entry(
                id = "superuser",
                capability = AiCapability.SUPERUSER,
                title = "Superuser",
                summary = "Root permission manager: app list, grant/deny root, per-app profiles, temporary root and multi-user apps.",
                target = ManagerAiTarget.Tab(BottomBarDestination.SuperUser),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "app_profile",
                capability = AiCapability.SUPERUSER_ROOT,
                title = "App root profile",
                summary = "Per-app root profile, permanent/temporary root, mount/SELinux/capability settings.",
                supported = kernelReady,
                openable = false,
                requires = listOf("package_name or uid"),
                reason = rootReason(a, manager),
                solution = "Call open_app_page with package_name or uid to open the exact app profile.",
            ),
            entry(
                id = "modules",
                capability = AiCapability.MODULE_DATA,
                title = "Modules",
                summary = "Installed modules: enable/disable, uninstall or undo, action scripts, WebUI, update checks and zygisk/metamodule flags.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Module),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "module_detail",
                capability = AiCapability.MODULE_DATA,
                title = "Module actions",
                summary = "Run a module action script, open its WebUI or uninstall it.",
                supported = kernelReady,
                openable = false,
                reason = rootReason(a, manager),
                solution = "Open Modules, find the module and use its action/WebUI/uninstall controls.",
            ),
            entry(
                id = "module_repo",
                capability = AiCapability.MODULE_DATA,
                title = "Module repository",
                summary = "Browse the KernelSU module registry, search/sort modules, install verified releases and check updates.",
                target = ManagerAiTarget.Push(Route.ModuleRepo()),
                supported = a.networkAvailable,
                reason = NETWORK_REASON,
                solution = NETWORK_SOLUTION,
            ),
            entry(
                id = "module_repo_detail",
                capability = AiCapability.MODULE_DATA,
                title = "Repository module detail",
                summary = "Release notes, screenshots and version selection for a registry module.",
                supported = a.networkAvailable,
                openable = false,
                requires = listOf("module_id"),
                reason = NETWORK_REASON,
                solution = "Call open_app_page with module_id from module_search to open the exact module detail.",
            ),
            entry(
                id = "module_column",
                capability = AiCapability.MODULE_DATA,
                title = "Hide-environment column",
                summary = "Store column about hiding root: daily banking, Play Integrity triple green and an " +
                    "environment self-check, each topic with a step-by-step wizard.",
                supported = a.networkAvailable,
                openable = false,
                requires = listOf("column_id"),
                reason = NETWORK_REASON,
                solution = "Call open_app_page with page_id module_column and column_id from column_wizard action=list.",
            ),
            entry(
                id = "column_wizard",
                title = "Column topic wizard",
                summary = "Guided executor for one topic: prepare modules, write configs, verify, reboot and resume.",
                supported = a.networkAvailable && kernelReady,
                openable = false,
                requires = listOf("column_id", "topic_id"),
                // 两个前置都可能先失败：离线优先报网络（与 openPage 早分支同口径），
                // 网络正常才落到 root/内核提示，避免离线时误说「Root 不可用」。
                reason = if (!a.networkAvailable) NETWORK_REASON else rootReason(a, manager),
                solution = if (!a.networkAvailable) NETWORK_SOLUTION else rootSolution(a, manager),
            ),
            entry(
                id = "install",
                capability = AiCapability.MODULES,
                title = "Install / update",
                summary = "Install or update SukiSU, LKM, patch boot/init_boot images, and configure optional KPM or shell policy.",
                target = ManagerAiTarget.Push(Route.Install()),
            ),
            entry(
                id = "install_guide",
                title = "Install guide",
                summary = "Explains the install methods, when to use each one (including right after an OTA), and terms like GKI, KMI, LKM, KPM and AnyKernel3.",
                target = ManagerAiTarget.Push(Route.InstallGuide),
            ),
            entry(
                id = "flash",
                title = "Flash image",
                summary = "Flash a kernel or boot image, optionally applying KPM patches.",
                supported = root,
                openable = false,
                reason = ROOT_REASON,
                solution = "Open Install, choose a boot image, or share/open a ZIP/IMG file with the manager and follow the flash screen.",
            ),
            entry(
                id = "extensions",
                capability = AiCapability.EXTENSION_DATA,
                title = "Extensions",
                summary = "Extension overview: KPM, CPU spoof, umount paths, dynamic manager, SuSFS and version spoof.",
                target = ManagerAiTarget.Push(Route.Extensions),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "kpm",
                capability = AiCapability.EXTENSION_DATA,
                title = "KPM",
                summary = "Kernel module manager: list, inspect, load/unload, enable or disable modules, " +
                    "set boot stage/args/order, read/save/capture/clear configuration and reload.",
                target = ManagerAiTarget.Push(Route.Kpm),
                supported = kernelReady && a.kpmAvailable,
                reason = if (!kernelReady) rootReason(a, manager) else kpmReason(a),
                solution = if (!kernelReady) rootSolution(a, manager) else kpmSolution(a),
            ),
            entry(
                id = "cpu_spoof",
                capability = AiCapability.EXTENSION_DATA,
                title = "CPU spoof",
                summary = "Spoof per-core CPU identity: MIDR, bogomips, hwcap and hwcap2.",
                target = ManagerAiTarget.Push(Route.CpuSpoof),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "umount_manager",
                capability = AiCapability.EXTENSION_DATA,
                title = "Umount paths",
                summary = "Manage paths hidden from selected apps' mount namespace.",
                target = ManagerAiTarget.Push(Route.UmountManager),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "dynamic_managers",
                capability = AiCapability.EXTENSION_DATA,
                title = "Dynamic manager",
                summary = "Allow additional manager packages/signatures to use the kernel interface.",
                target = ManagerAiTarget.Push(Route.DynamicManagers),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "susfs",
                capability = AiCapability.EXTENSION_DATA,
                title = "SuSFS",
                summary = "Kernel-level hiding/spoofing: paths, maps, kstat, uname, logs and auto-start configuration.",
                target = ManagerAiTarget.Push(Route.SuSFS()),
                supported = kernelReady && a.susfsAvailable,
                reason = if (!kernelReady) rootReason(a, manager) else susfsReason(a),
                solution = if (!kernelReady) rootSolution(a, manager) else susfsSolution(a),
            ),
            entry(
                id = "susfs_basic",
                capability = AiCapability.EXTENSION_DATA,
                title = "SuSFS basic settings",
                summary = "Uname, build time, post-fs-data execution, cmdline/bootconfig and slot info.",
                target = ManagerAiTarget.Push(Route.SuSFS("basic")),
                supported = kernelReady && a.susfsAvailable,
                reason = if (!kernelReady) rootReason(a, manager) else susfsReason(a),
                solution = if (!kernelReady) rootSolution(a, manager) else susfsSolution(a),
            ),
            entry(
                id = "susfs_features",
                capability = AiCapability.EXTENSION_DATA,
                title = "SuSFS feature toggles",
                summary = "Enable log, AVC log spoofing, hide SUS mounts, hide bootloader status, cleanup residue and auto-start.",
                target = ManagerAiTarget.Push(Route.SuSFS("features")),
                supported = kernelReady && a.susfsAvailable,
                reason = if (!kernelReady) rootReason(a, manager) else susfsReason(a),
                solution = if (!kernelReady) rootSolution(a, manager) else susfsSolution(a),
            ),
            entry(
                id = "susfs_sus_paths",
                capability = AiCapability.EXTENSION_DATA,
                title = "SuSFS paths",
                summary = "Manage paths hidden by SuSFS, including paths for an installed app.",
                target = ManagerAiTarget.Push(Route.SuSFS("sus_paths")),
                supported = kernelReady && a.susfsAvailable,
                reason = if (!kernelReady) rootReason(a, manager) else susfsReason(a),
                solution = if (!kernelReady) rootSolution(a, manager) else susfsSolution(a),
            ),
            entry(
                id = "susfs_sus_loop_paths",
                capability = AiCapability.EXTENSION_DATA,
                title = "SuSFS loop paths",
                summary = "Manage loop-device paths hidden by SuSFS.",
                target = ManagerAiTarget.Push(Route.SuSFS("sus_loop_paths")),
                supported = kernelReady && a.susfsAvailable,
                reason = if (!kernelReady) rootReason(a, manager) else susfsReason(a),
                solution = if (!kernelReady) rootSolution(a, manager) else susfsSolution(a),
            ),
            entry(
                id = "susfs_sus_maps",
                capability = AiCapability.EXTENSION_DATA,
                title = "SuSFS maps",
                summary = "Manage memory maps hidden by SuSFS.",
                target = ManagerAiTarget.Push(Route.SuSFS("sus_maps")),
                supported = kernelReady && a.susfsAvailable,
                reason = if (!kernelReady) rootReason(a, manager) else susfsReason(a),
                solution = if (!kernelReady) rootSolution(a, manager) else susfsSolution(a),
            ),
            entry(
                id = "susfs_kstat",
                capability = AiCapability.EXTENSION_DATA,
                title = "SuSFS kstat",
                summary = "Static and dynamic kstat spoofing configurations.",
                target = ManagerAiTarget.Push(Route.SuSFS("kstat")),
                supported = kernelReady && a.susfsAvailable,
                reason = if (!kernelReady) rootReason(a, manager) else susfsReason(a),
                solution = if (!kernelReady) rootSolution(a, manager) else susfsSolution(a),
            ),
            entry(
                id = "susfs_priority_uid",
                capability = AiCapability.EXTENSION_DATA,
                title = "SuSFS priority UID filter",
                summary = "Select apps whose UIDs are filtered by SuSFS.",
                target = ManagerAiTarget.Push(Route.SuSFS("priority_uid")),
                supported = kernelReady && a.susfsAvailable,
                reason = if (!kernelReady) rootReason(a, manager) else susfsReason(a),
                solution = if (!kernelReady) rootSolution(a, manager) else susfsSolution(a),
            ),
            entry(
                id = "susfs_enabled_features",
                capability = AiCapability.EXTENSION_DATA,
                title = "SuSFS enabled features",
                summary = "Read-only list of SuSFS features enabled by the running kernel.",
                target = ManagerAiTarget.Push(Route.SuSFS("enabled_features")),
                supported = kernelReady && a.susfsAvailable,
                reason = if (!kernelReady) rootReason(a, manager) else susfsReason(a),
                solution = if (!kernelReady) rootSolution(a, manager) else susfsSolution(a),
            ),
            entry(
                id = "version_spoof",
                capability = AiCapability.EXTENSION_DATA,
                title = "Version spoof",
                summary = "Override the kernel-reported version, full version and UAPI.",
                target = ManagerAiTarget.Push(Route.VersionSpoof),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "kernel_modules",
                capability = AiCapability.EXTENSION_DATA,
                title = "Kernel module installer",
                summary = "Install .ko modules, choose how they load, and control boot-time loading.",
                target = ManagerAiTarget.Push(Route.KernelModules),
                supported = root,
                reason = ROOT_REASON,
                solution = ROOT_SOLUTION,
            ),
            entry(
                id = "tools",
                title = "Tools",
                summary = "Root utilities: switch SELinux between Enforcing and Permissive, and back up or restore the superuser allow-list.",
                target = ManagerAiTarget.Push(Route.Tool),
                supported = root,
                reason = ROOT_REASON,
                solution = ROOT_SOLUTION,
            ),
            entry(
                id = "sulog",
                title = "SU log",
                summary = "Review and filter superuser grant/deny events.",
                target = ManagerAiTarget.Push(Route.Sulog),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "backup",
                capability = AiCapability.BACKUP,
                title = "Backup",
                summary = "Backup and restore page covering six kinds of content: installed module backups, " +
                    "partition snapshots, repository source configurations, the manager's own settings, the AI " +
                    "assistant settings and the AI chat history (the last two only in builds that ship the " +
                    "assistant). On this device the local side runs through the root shell, so local backups and " +
                    "restores need root (module packing, partition dd, writing repository sources under /data/adb); " +
                    "the manager settings and AI data kinds are small JSON archives. A cloud WebDAV side has to be " +
                    "configured in settings first, and that side simply fails while it is unconfigured. Entries can " +
                    "be listed, inspected, restored and deleted.",
                target = ManagerAiTarget.Push(Route.Backup),
            ),
            entry(
                id = "app_profile_template",
                title = "Profile templates",
                summary = "Create, edit and reuse app profile templates.",
                target = ManagerAiTarget.Push(Route.AppProfileTemplate),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "template_editor",
                title = "Template editor",
                summary = "Edit a specific profile template.",
                supported = kernelReady,
                openable = false,
                reason = rootReason(a, manager),
                solution = "Open Profile templates and select or create a template.",
            ),
            entry(
                id = "script_run",
                title = "Script runner",
                summary = "Run a registry one-shot script with parameters.",
                supported = root,
                openable = false,
                reason = ROOT_REASON,
                solution = "Open Module Repository, search for the script and select Run.",
            ),
            entry(
                id = "donate",
                title = "Support development",
                summary = "Tip the developer: WeChat and Alipay QR codes with save to gallery, plus how to check the payee. " +
                    "Every feature stays free without donating.",
                target = ManagerAiTarget.Push(Route.Donate),
            ),
            entry(
                id = "about",
                title = "About",
                summary = "Version information, contributors and project links.",
                target = ManagerAiTarget.Push(Route.About),
            ),
            entry(
                id = "settings",
                title = "Settings",
                summary = "UI mode, language, theme, updates, security features, superuser/module sorting and tools.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting),
            ),
            entry(
                id = "settings_general",
                title = "Settings · General",
                summary = "UI mode, language and the appearance entry.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.GENERAL),
            ),
            entry(
                id = "settings_security",
                capability = AiCapability.SUPERUSER_SWITCH,
                title = "Settings · Security",
                summary = "SU compatibility, kernel umount, SELinux/AVC/mount hiding, SU log, ADB root and shell su policy.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.SECURITY),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "settings_su_compat",
                title = "Settings · SU compatibility",
                summary = "Enable su by default, disable until reboot, or disable always.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.SU_COMPAT),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "settings_kernel_umount",
                title = "Settings · Kernel umount",
                summary = "Enable or disable kernel umount.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.KERNEL_UMOUNT),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "settings_selinux_hide",
                title = "Settings · SELinux hide",
                summary = "Hide the manager's SELinux modifications.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.SELINUX_HIDE),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "settings_avc_spoof",
                title = "Settings · AVC log spoofing",
                summary = "Spoof AVC denial logs.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.AVC_SPOOF),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "settings_mount_hide",
                title = "Settings · Mount hide",
                summary = "Hide mount information from selected processes.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.MOUNT_HIDE),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "settings_sulog",
                title = "Settings · SU log",
                summary = "Enable superuser grant/deny logging.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.SULOG),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "settings_adb_root",
                title = "Settings · ADB root",
                summary = "Allow adb root.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.ADB_ROOT),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "settings_shell_su_adb_only",
                title = "Settings · Shell su ADB only",
                summary = "Restrict shell su to ADB.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.SHELL_SU_ADB_ONLY),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "settings_soft_reboot",
                title = "Settings · Soft reboot",
                summary = "Use a soft reboot for late-load changes.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.SOFT_REBOOT),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "settings_default_umount_modules",
                title = "Settings · Default umount modules",
                summary = "Apply umount modules to apps by default.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.DEFAULT_UMOUNT_MODULES),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "settings_auto_delete_module_zip",
                title = "Settings · Auto-delete module ZIP",
                summary = "Delete the module ZIP after installation.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.AUTO_DELETE_MODULE_ZIP),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "settings_auto_delete_update_apk",
                title = "Settings · Auto-delete update APK",
                summary = "Delete the downloaded manager APK once the update is installed (the row lives on the About page).",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.AUTO_DELETE_UPDATE_APK),
            ),
            entry(
                id = "settings_module_upload",
                title = "Settings · Module upload",
                summary = "Upload a module ZIP to the module index; it needs a picked ZIP, a verified Coolapk account " +
                    "and a signed-in uploader identity, so the assistant only points at the entry.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.MODULE_UPLOAD),
            ),
            entry(
                id = "settings_module_share",
                title = "Settings · Prompt upload after install",
                summary = "Ask whether to upload a local module after installing it.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.MODULE_SHARE),
            ),
            entry(
                id = "settings_zygisk_next",
                title = "Settings · Zygisk Next",
                summary = "Recommended Zygisk provider download bar: check the latest official release, download with " +
                    "the GitHub acceleration setting, flash through the module installer, then show restart, active " +
                    "or already-installed status. Built-in Zygisk has been removed from the manager.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.ZYGISK_NEXT),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "settings_web_debugging",
                title = "Settings · Web debugging",
                summary = "Enable WebView debugging.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.WEB_DEBUGGING),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "settings_auto_jailbreak",
                title = "Settings · Auto jailbreak",
                summary = "Automatically apply late-load jailbreak.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.AUTO_JAILBREAK),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "settings_temporary_root",
                capability = AiCapability.SUPERUSER_TEMP_ROOT,
                title = "Settings · Temporary root default",
                summary = "Default duration used when granting temporary root.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.TEMPORARY_ROOT),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "settings_module_behaviour",
                title = "Settings · Module behaviour",
                summary = "Default umount modules, auto-delete module ZIP, web debugging and auto-jailbreak.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.MODULE_SETTINGS_ENTRY),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "settings_uninstall",
                title = "Settings · Uninstall",
                summary = "Uninstall the LKM installation.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.UNINSTALL),
                supported = kernelReady && a.lkmMode == true,
                reason = if (!kernelReady) rootReason(a, manager) else "This is not an LKM installation.",
                solution = if (!kernelReady) rootSolution(a, manager) else "Uninstall is only shown for LKM installs.",
            ),
            entry(
                id = "settings_diagnostics",
                title = "Settings · Diagnostics",
                summary = "Send log and About entry.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.SEND_LOG),
            ),
            entry(
                id = "app_help",
                title = "App help",
                summary = "Built-in usage guide: getting started, setting lookups, glossary and FAQ, with search and jump-to-setting actions.",
                target = ManagerAiTarget.Push(Route.AppHelp()),
            ),
            entry(
                id = "fastboot_rescue",
                title = "fastbootd rescue mode",
                summary = "Explains how to trigger the boot-time fastbootd rescue: press Volume Up three times before boot completes. " +
                    "The page is explanatory only; the assistant cannot press hardware keys.",
                target = ManagerAiTarget.Push(Route.FastbootRescue),
            ),
            entry(
                id = "safe_mode_rescue",
                title = "Safe mode (unbrick)",
                summary = "Explains how to trigger volume-key safe mode: press Volume Down three times early in boot to skip module scripts and disable all modules. " +
                    "The page is explanatory only; the assistant cannot press hardware keys.",
                target = ManagerAiTarget.Push(Route.SafeModeRescue),
            ),
            entry(
                id = "settings_profile_templates",
                title = "Profile templates",
                summary = "Create, edit and reuse app profile templates.",
                target = ManagerAiTarget.Push(Route.AppProfileTemplate),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "settings_extensions",
                title = "Extensions",
                summary = "Extension overview and sub-pages.",
                target = ManagerAiTarget.Push(Route.Extensions),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "settings_tools",
                title = "Tools",
                summary = "CPU information, spoof presets and diagnostics.",
                target = ManagerAiTarget.Push(Route.Tool),
                supported = root,
                reason = ROOT_REASON,
                solution = ROOT_SOLUTION,
            ),
            entry(
                id = "appearance",
                capability = AiCapability.THEME_READ,
                title = "Appearance",
                summary = "Theme mode, key color, palette style/spec, background image, blur/scrim, card opacity, custom texts, app icon, and theme package import/export.",
                target = ManagerAiTarget.Push(Route.ColorPalette()),
            ),
            entry(
                id = "appearance_background",
                capability = AiCapability.THEME_READ,
                title = "Appearance · Background",
                summary = "System wallpaper, custom background image, crop, alpha, blur and scrim.",
                target = ManagerAiTarget.Push(Route.ColorPalette("background")),
            ),
            entry(
                id = "appearance_colors",
                capability = AiCapability.THEME_READ,
                title = "Appearance · Colors",
                summary = "Key color, theme mode, palette style and color spec.",
                target = ManagerAiTarget.Push(Route.ColorPalette("colors")),
            ),
            entry(
                id = "appearance_theme_package",
                capability = AiCapability.THEME_READ,
                title = "Appearance · Theme package",
                summary = "Export, import and reset theme packages.",
                target = ManagerAiTarget.Push(Route.ColorPalette("theme_package")),
            ),
            entry(
                id = "appearance_behavior",
                capability = AiCapability.THEME_READ,
                title = "Appearance · Interaction",
                summary = "Swipe dismiss, pager gesture mode, page scale and other interaction gestures.",
                target = ManagerAiTarget.Push(Route.ColorPalette("behavior")),
            ),
            entry(
                id = "color_palette",
                capability = AiCapability.THEME_READ,
                title = "Color palette",
                summary = "Pick the key color, Material palette style, color spec and preview the result.",
                target = ManagerAiTarget.Push(Route.ColorPalette()),
            ),
            entry(
                id = "custom_texts",
                capability = AiCapability.THEME_READ,
                title = "Custom texts",
                summary = "Override labels and messages across the home and feature pages.",
                target = ManagerAiTarget.Push(Route.CustomTexts),
            ),
            entry(
                id = "app_icon",
                capability = AiCapability.THEME_READ,
                title = "App icon",
                summary = "Choose a built-in launcher icon, dynamic color or icon pack. Arbitrary image replacement is not supported; custom pack icons can be pinned as shortcuts.",
                target = ManagerAiTarget.Push(Route.AppIcon),
            ),
            entry(
                id = "background",
                capability = AiCapability.THEME_READ,
                title = "Background",
                summary = "Custom background image, crop, blur, scrim, system wallpaper and color extraction. AI image import/generation and share/export use the same slot.",
                target = ManagerAiTarget.Push(Route.ColorPalette("background")),
            ),
            entry(
                id = "theme_store",
                title = "Theme store",
                summary = "Browse the theme store: search, sort, tag filters, theme details, comments and mirror sources.",
                target = ManagerAiTarget.Push(Route.ThemeStore()),
                capability = AiCapability.THEME_STORE_READ,
            ),
            entry(
                id = "theme_store_upload",
                title = "Theme store · Upload",
                summary = "Upload the current theme to the theme store, adaptive upload and source management.",
                target = ManagerAiTarget.Push(Route.ThemeStoreCurrentUpload),
                capability = AiCapability.THEME_STORE_WRITE,
            ),
            entry(
                id = "proxy_settings",
                title = "Settings · GitHub proxy",
                summary = "GitHub proxy mode, availability check, the official direct-connection speed test and " +
                    "proxy resolution used by downloads; automatic acceleration is on by default.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.GITHUB_PROXY),
                capability = AiCapability.PROXY,
            ),
            entry(
                id = "module_settings",
                title = "Settings · Module settings entry",
                summary = "Module actions: enable, disable, uninstall, run a module action and check for updates.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.MODULE_SETTINGS_ENTRY),
                capability = AiCapability.MODULE_OPS,
            ),
            entry(
                id = "maintenance",
                title = "Settings · Maintenance entry",
                summary = "Maintenance actions: clear caches, clean leftovers and repair local state.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.MAINTENANCE_ENTRY),
                capability = AiCapability.MAINTENANCE,
            ),
            entry(
                id = "package_rename",
                title = "Settings · Package rename",
                summary = "Rename the installed package name so detectors that only match the package name stop matching.",
                target = ManagerAiTarget.Tab(BottomBarDestination.Setting, SettingsSection.PACKAGE_RENAME),
                capability = AiCapability.PACKAGE_RENAME,
            ),
            entry(
                id = "ai_settings_write_scope",
                title = "Assistant settings · Write scope",
                summary = "Write scope switches of the assistant: theme, extensions, modules, superuser and the newer write scopes.",
                target = ManagerAiTarget.Push(Route.AiSettings, AiSettingsTarget.WriteScope),
                capability = AiCapability.SETTINGS,
            ),
            entry(
                id = "ai_assistant",
                title = "AI assistant",
                summary = "Chat, inspect the manager environment, and use scoped theme/extension/module/superuser tools.",
                target = ManagerAiTarget.Push(Route.AiAssistant),
            ),
            // 模块刷入没有独立页面：进度卡片与全屏浮层长在聊天页里，落点就是助手本身。
            // 挂上 MODULE_FLASH 让目录如实反映「这个能力有落点」，而不是在测试的豁免名单里留一条例外。
            entry(
                id = "ai_module_flash",
                capability = AiCapability.MODULE_FLASH,
                title = "Module flashing in chat",
                summary = "Flash a module zip from a local path, the file picker, a direct link or the module " +
                    "registry without leaving the chat: the card shows progress, installer output and a " +
                    "volume-key prompt, and the full-screen sheet shows the log with a restart button.",
                target = ManagerAiTarget.Push(Route.AiAssistant),
                supported = kernelReady,
                reason = rootReason(a, manager),
                solution = rootSolution(a, manager),
            ),
            entry(
                id = "ai_settings",
                title = "Assistant settings",
                summary = "Assistant switch, providers, web search, MCP servers, custom instructions, behaviour preferences and the merged Permission controls card (access scopes, superuser controls, write permissions).",
                target = ManagerAiTarget.Push(Route.AiSettings),
            ),
            entry(
                id = "ai_settings_mcp",
                title = "Assistant settings · MCP servers",
                summary = "MCP server list: enable or disable a server, paste a server JSON to add one, open a server " +
                    "detail to refresh its tools, and see the built-in local MCP server with the Coolapk toolset. " +
                    "The read-only mcp_servers tool reports the cached list (server id, name, on or off, tool counts, " +
                    "built-in toolset) without any network call, so it still answers with web access off. " +
                    "Changing servers is the user's job; the assistant only points here.",
                // 不挂能力：MCP 服务器是助手自己的接入配置，关掉联网也不该挡住「去哪改」的指路。
                target = ManagerAiTarget.Push(Route.AiSettings, AiSettingsTarget.Mcp),
            ),
        )
    }

    /**
     * 契约测试用：登记表里已登记、但页面目录里没有任何条目引用的能力。
     * entries() 是纯函数（不探测设备），所以这里用一份全部可用的合成环境求差集。
     */
    internal fun capabilitiesWithoutPage(): List<AiCapability> {
        val referenced = pageCapabilities().toSet()
        return AiCapabilityRegistry.entries.map { it.capability }.filter { it !in referenced }
    }

    /** 测试用：目录里出现过的全部能力，保持条目顺序、允许重复。 */
    internal fun pageCapabilities(): List<AiCapability> = pageEntries().mapNotNull { it.capability }

    /**
     * 测试用：目录里通过 [ManagerAiTarget.Push] 指向过的路由类名。
     *
     * 与 Routes.kt 的全部 Route 子类求差，即可发现「新增页面没进目录」。
     * 必须传入全开配置构建的条目：写权限条目在默认配置下拿不到 target。
     */
    internal fun referencedRouteNames(entries: List<AiFeatureEntry>): Set<String> {
        val names = entries.mapNotNullTo(linkedSetOf()) { entry ->
            (entry.target as? ManagerAiTarget.Push)?.route?.let { it::class.simpleName }
        }
        names += parameterizedRouteNames
        return names
    }

    /**
     * 只能带参数打开的路由：target 在 open_* 工具里按用户给的参数现构造（如 app_profile 的 uid），
     * [entries] 里查不到它们的 Push 目标。这里显式登记，供目录完整性测试比对。
     * 新增这类「必须带参数才有意义」的页面时，除了加条目还要在这里补一行。
     */
    /**
     * 测试用：目录里通过 [ManagerAiTarget.Tab] 指向的设置页锚点（已归一化）。
     *
     * 与 [SettingsSection.ALL] 求差，即可发现「新增设置项没给助手落点」：锚点齐全时
     * open_page(settings, section) 能滚到那一行，但 app_features 里查不到这一项，
     * 用户问「哪里改 X」助手就答不上来。
     */
    internal fun referencedSettingAnchors(entries: List<AiFeatureEntry>): Set<String> =
        entries.mapNotNullTo(linkedSetOf()) { entry ->
            (entry.target as? ManagerAiTarget.Tab)
                ?.takeIf { it.destination == BottomBarDestination.Setting }
                ?.section
                ?.let { normalizeSection(it) }
        }

    /** open_page 的 ai_settings 分节别名 → 落点；页面解析与枚举测试共用这一份映射。 */
    internal fun aiSettingsTargetFor(anchor: String): AiSettingsTarget? = when (anchor) {
        "model" -> AiSettingsTarget.Model
        "search" -> AiSettingsTarget.Search
        "mcp" -> AiSettingsTarget.Mcp
        "read_scope", "read" -> AiSettingsTarget.ReadScope
        // 访问范围开关、超级用户控制、写入权限现合并为「权限控制」一张卡，
        // permissions 类别名落到卡片顶部（访问范围开关区）并高亮整张权限卡。
        "permissions", "permission", "permission_controls" -> AiSettingsTarget.ReadScope
        "write_scope", "write" -> AiSettingsTarget.WriteScope
        "behavior", "behaviour" -> AiSettingsTarget.Behavior
        else -> null
    }

    internal val parameterizedRouteNames: Set<String> = setOf(
        "AppProfile",
        "ModuleRepoDetail",
        "ModuleColumn",
        "ColumnWizard",
    )

    /**
     * 测试用：用一份全部可用的合成环境构建整份目录，不探测设备。
     * [configOverride] 非空时用它代替真实配置，用来验证能力开关关闭后的降级文案。
     */
    internal fun pageEntries(configOverride: AiConfig? = null): List<AiFeatureEntry> =
        withConfigOverride(configOverride) {
            pageEntriesWithoutOverride()
        }

    /**
     * 测试用：按合成环境与注入配置求目录条目，供 openPage 早分支门控回归。
     * [configOverride] 非空时代替真实配置，其余走目录工厂原有兜底。
     */
    internal fun testEntry(
        availability: AiFeatureAvailability,
        catalogId: String,
        configOverride: AiConfig?,
    ): AiFeatureEntry? = withConfigOverride(configOverride) {
        entries(availability).firstOrNull { it.id == catalogId }
    }

    private fun pageEntriesWithoutOverride(): List<AiFeatureEntry> = entries(
        AiFeatureAvailability(
            isManager = true,
            rootAvailable = true,
            isPreviewMode = false,
            lkmMode = true,
            safeMode = false,
            lateLoadMode = false,
            networkAvailable = true,
            kpmAvailable = true,
            susfsAvailable = true,
        ),
    )

    /** 目录构建期间复用的配置快照；单测里没有 AiAssistant host，AiSettings.load() 会抛，兜底成默认配置。 */
    private var cachedConfig: AiConfig? = null

    /** 测试注入的配置；非空时优先于真实配置，用完即恢复。 */
    private var configOverride: AiConfig? = null

    private fun capabilityConfig(): AiConfig =
        configOverride
            ?: cachedConfig
            ?: runCatching { AiSettings.load() }.getOrDefault(AiConfig()).also { cachedConfig = it }

    /** 临时替换配置来源，退出时恢复，避免影响同一进程里后续的调用。 */
    private inline fun <T> withConfigOverride(config: AiConfig?, block: () -> T): T {
        if (config == null) return block()
        val previous = configOverride
        configOverride = config
        return try {
            block()
        } finally {
            configOverride = previous
        }
    }

    private fun capabilityReason(capability: AiCapability?): String {
        val key = capability?.let { AiCapabilityRegistry.of(it).configKey } ?: return GENERIC_REASON
        return "The assistant scope '$key' is disabled in the assistant settings."
    }

    private fun capabilitySolution(capability: AiCapability?): String {
        val key = capability?.let { AiCapabilityRegistry.of(it).configKey } ?: return GENERIC_REASON
        return "Enable '$key' in the assistant settings so the assistant can open this page."
    }

    private fun entry(
        id: String,
        title: String,
        summary: String,
        target: AiNavigationTarget? = null,
        supported: Boolean = true,
        openable: Boolean = target != null,
        reason: String = "",
        solution: String = "",
        requires: List<String> = emptyList(),
        capability: AiCapability? = null,
    ): AiFeatureEntry {
        // 有 capability 的条目：supported = 设备/内核前置条件 && 登记表里的读权限。
        val capabilityAllowed = capability?.let { AiCapabilityRegistry.of(it).read(capabilityConfig()) } ?: true
        val effectiveSupported = supported && capabilityAllowed
        val effectiveOpenable = effectiveSupported && openable && target != null
        return AiFeatureEntry(
            id = id,
            title = title,
            summary = summary,
            supported = effectiveSupported,
            openable = effectiveOpenable,
            reason = if (effectiveSupported) "" else reason.ifBlank { capabilityReason(capability) },
            solution = when {
                effectiveOpenable -> ""
                !capabilityAllowed -> capabilitySolution(capability)
                else -> solution
            },
            target = if (effectiveOpenable) target else null,
            requires = requires,
            capability = capability,
        )
    }

    private fun ManagerAiTarget.describe(): String = when (this) {
        is ManagerAiTarget.Tab -> buildString {
            append("tab:").append(destination.name.lowercase())
            section?.let { append('#').append(it) }
        }

        is ManagerAiTarget.Push -> when (val route = route) {
            is Route.ColorPalette -> "route:ColorPalette#${route.section.orEmpty()}"
            is Route.SuSFS -> "route:SuSFS#${route.tab.orEmpty()}"
            is Route.AppProfile -> "route:AppProfile#uid=${route.uid}"
            else -> "route:${route::class.simpleName}"
        }
    }

    private fun kpmReason(a: AiFeatureAvailability): String =
        if (!a.extensionReadAllowed) EXTENSION_READ_REASON else KPM_REASON

    private fun kpmSolution(a: AiFeatureAvailability): String =
        if (!a.extensionReadAllowed) EXTENSION_READ_SOLUTION else KPM_SOLUTION

    private fun susfsReason(a: AiFeatureAvailability): String =
        if (!a.extensionReadAllowed) EXTENSION_READ_REASON else SUSFS_REASON

    private fun susfsSolution(a: AiFeatureAvailability): String =
        if (!a.extensionReadAllowed) EXTENSION_READ_SOLUTION else SUSFS_SOLUTION

    private fun rootReason(a: AiFeatureAvailability, manager: Boolean): String = when {
        !manager -> KERNEL_REASON
        !a.rootProbeAllowed -> AI_ROOT_REASON
        else -> ROOT_REASON
    }

    private fun rootSolution(a: AiFeatureAvailability, manager: Boolean): String = when {
        !manager -> KERNEL_SOLUTION
        !a.rootProbeAllowed -> AI_ROOT_SOLUTION
        else -> ROOT_SOLUTION
    }

    private val APPEARANCE_SECTIONS = listOf(
        "preview", "background", "theme_package", "appearance", "colors", "color_mode",
        "palette", "chrome", "behavior", "gestures", "predictive_back", "scale",
        "module_description",
    )

    private val SU_SFS_TABS = listOf(
        "basic", "features", "sus_paths", "sus_loop_paths", "sus_maps", "kstat",
        "priority_uid", "enabled_features",
    )

    /** AiSettings 页可用的分节名（open_page 的 section 参数），别名与规范名都列在这里。 */
    internal val AI_SETTINGS_ANCHORS = listOf(
        "model", "search", "mcp", "read_scope", "read", "write_scope", "write",
        "permissions", "permission", "permission_controls",
        "behavior", "behaviour",
    )

    private const val KERNEL_REASON = "No SukiSU kernel is active (preview mode)."
    private const val KERNEL_SOLUTION =
        "Install the SukiSU kernel or LKM from the Install page, reboot, then reopen the manager."
    private const val ROOT_REASON = "Root access is not available to the manager."
    private const val ROOT_SOLUTION =
        "Grant root to the manager in Superuser. If root is still unavailable, install or repair SukiSU from the Install page and reboot."
    private const val AI_ROOT_REASON = "Root access for the AI assistant is disabled in assistant settings."
    private const val AI_ROOT_SOLUTION =
        "Enable 'Allow root access' in the AI assistant settings, or use 'Allow for this request' on the permission card in the chat."
    private const val NETWORK_REASON = "No validated network connection."
    private const val NETWORK_SOLUTION = "Connect to Wi-Fi or mobile data and retry."
    private const val KPM_REASON = "This kernel does not report KPM support."
    private const val KPM_SOLUTION =
        "Use a kernel built with KPM support (the built-in SukiSU kernel) or load a compatible LKM; check Extensions for support."
    private const val SUSFS_REASON = "This kernel does not report SuSFS support."
    private const val SUSFS_SOLUTION =
        "Flash a SuSFS-enabled kernel or a supported LKM, reboot, then check Extensions."
    private const val EXTENSION_READ_REASON =
        "Extension read access is disabled in the assistant settings."
    private const val EXTENSION_READ_SOLUTION =
        "Enable 'Allow extension data' in the assistant settings so the assistant can check whether this feature is supported."
    private const val GENERIC_REASON = "This feature is unavailable on the current device."
}
