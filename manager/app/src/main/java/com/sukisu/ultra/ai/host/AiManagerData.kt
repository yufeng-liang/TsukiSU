package com.sukisu.ultra.ai.host

import com.sukisu.ultra.Natives
import com.sukisu.ultra.data.repository.ModuleRepositoryImpl
import com.sukisu.ultra.data.repository.SuperUserRepositoryImpl
import com.sukisu.ultra.ui.util.rootAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject


object AiManagerData {

    // 这份清单是回给模型的工具名，必须是 AiTools 里真实注册的名字，否则模型会去调不存在的工具。
    // AiManagerDataActionTest 会逐个核对它们在 AiTools.specsFor 里存在。
    private val aiModuleActions = listOf(
        "module_search", "web_search", "github_search",
        "installed_modules", "module_install", "module_install_github",
        "module_ops_detail", "module_ops_set_enabled", "module_ops_uninstall",
        "module_ops_run_action", "module_ops_check_updates",
    )
    // 只剩真正只能在界面上做的事：撤销卸载、打开 WebUI、上传模块、管理仓库源。
    private val manualModuleActions = listOf(
        "undo_uninstall", "open_webui", "upload_module", "manage_repo_sources",
    )

    fun moduleCapabilities(): String = buildJsonObject {
        put("ai_actions", buildJsonArray { aiModuleActions.forEach { add(it) } })
        put("manual_ui_actions", buildJsonArray { manualModuleActions.forEach { add(it) } })
        put(
            "note",
            "The ai_actions above are the real tool names: call them exactly as written. Search, " +
                "listing, installing, module detail and update checks work with the module data " +
                "permission alone. Enable/disable, uninstall and running a module action script " +
                "need the module actions permission toggle as well: those three run ksud as root " +
                "and ask the user for confirmation first. Undo uninstall, opening a WebUI, " +
                "uploading a module and managing repository sources still have to be done by the " +
                "user on the Modules page; never claim to have performed them.",
        )
    }.toString()

    suspend fun superuserApps(limit: Int = 80): String = withContext(Dispatchers.IO) {
        check(runCatching { Natives.isManager }.getOrDefault(false)) {
            "Superuser data is unavailable: no SukiSU kernel is active. Install SukiSU from the Install page and reboot."
        }
        check(runCatching { rootAvailable() }.getOrDefault(false)) {
            "Superuser data is unavailable: the manager does not have root. Grant root in Superuser, or repair SukiSU."
        }
        val apps = SuperUserRepositoryImpl().getAppList().getOrThrow().first
        val granted = apps.filter { it.allowSu }
        buildJsonObject {
            put("total_granted", granted.size)
            put("apps", buildJsonArray {
                granted.take(limit.coerceIn(1, 200)).forEach { app ->
                    add(buildJsonObject {
                        put("package", app.packageName)
                        put("label", app.label)
                        put("uid", app.uid)
                        put("allow_su", app.allowSu)
                        put("custom_profile", app.hasCustomProfile)
                    })
                }
            })
        }.toString()
    }

    suspend fun installedModules(limit: Int = 80): String = withContext(Dispatchers.IO) {
        check(runCatching { Natives.isManager }.getOrDefault(false)) {
            "Installed modules are unavailable: no SukiSU kernel is active. Install SukiSU from the Install page and reboot."
        }
        check(runCatching { rootAvailable() }.getOrDefault(false)) {
            "Installed modules are unavailable: the manager does not have root. Grant root or repair SukiSU first."
        }
        val modules = ModuleRepositoryImpl().getModules().getOrThrow()
        buildJsonObject {
            put("count", modules.size)
            // 明确告诉模型：pending_update 不是「有新版本可用」，本工具不联网，判断可用更新要另调 module_ops_check_updates。
            put(
                "update_check_note",
                "pending_update only marks an update already staged for the next boot; it does NOT mean a " +
                    "newer version is available. This tool does not check the network. To find modules with " +
                    "available updates, call module_ops_check_updates.",
            )
            put("ai_actions", buildJsonArray { aiModuleActions.forEach { add(it) } })
            put("manual_ui_actions", buildJsonArray { manualModuleActions.forEach { add(it) } })
            put("modules", buildJsonArray {
                modules.take(limit.coerceIn(1, 200)).forEach { module ->
                    add(buildJsonObject {
                        put("id", module.id)
                        put("name", module.name)
                        put("version", module.version)
                        put("version_code", module.versionCode)
                        put("enabled", module.enabled)
                        // pending_update 只是 ksud 的「已暂存待更新」标志（等重启安装），不是「有新版本可用」。
                        put("pending_update", module.update)
                        put("remove", module.remove)
                        put("zygisk", module.zygisk)
                        put("metamodule", module.metamodule)
                        put("webui", module.hasWebUi)
                        put("action", module.hasActionScript)
                        put("description", module.description.take(280))
                        // 这三条与 AiModuleOpsController 的前置门槛保持一致：
                        // action 要求已启用、没有待更新、没有待移除；更新检查要求有 updateJson 且不在待移除。
                        putJsonObject("capabilities") {
                            put("enable", true)
                            put("disable", true)
                            put("uninstall", true)
                            put(
                                "run_action",
                                module.hasActionScript && module.enabled && !module.update && !module.remove,
                            )
                            put("open_webui", module.hasWebUi)
                            put("update_check", !module.remove && module.updateJson.isNotEmpty())
                        }
                    })
                }
            })
        }.toString()
    }
}
