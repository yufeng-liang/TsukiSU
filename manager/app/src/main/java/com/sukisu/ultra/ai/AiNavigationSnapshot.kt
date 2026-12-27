package com.sukisu.ultra.ai

import com.sukisu.ultra.ai.api.AiNavigationTarget
import com.sukisu.ultra.ai.api.AiSettingsTarget
import com.sukisu.ultra.ai.host.ManagerAiTarget
import com.sukisu.ultra.ui.component.bottombar.BottomBarDestination
import com.sukisu.ultra.ui.navigation3.Route
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 导航卡目标的落盘快照。
 *
 * 工具返回的导航按钮（search_app_help / open_app_page 等）原本只存在内存消息里，
 * 重启后从历史恢复时 navigation 丢失，UI 卡片就整张消失。这里把 ManagerAiTarget 的
 * Tab（底部标签 + 锚点）和 Push（可序列化 Route）写成 JSON 兼容字段，旧会话缺省 null。
 */
@Serializable
data class AiNavigationSnapshot(
    val kind: String,
    val destination: String? = null,
    val section: String? = null,
    val routeJson: String? = null,
    val settingsFocus: String? = null,
)

private val AiNavigationJson = Json { ignoreUnknownKeys = true }

internal fun snapshotAiNavigation(target: AiNavigationTarget?): AiNavigationSnapshot? = when (target) {
    is ManagerAiTarget.Tab -> AiNavigationSnapshot(
        kind = "tab",
        destination = target.destination.name,
        section = target.section,
        settingsFocus = target.settingsFocus?.name,
    )

    is ManagerAiTarget.Push -> AiNavigationSnapshot(
        kind = "push",
        routeJson = runCatching { AiNavigationJson.encodeToString(Route.serializer(), target.route) }.getOrNull(),
        settingsFocus = target.settingsFocus?.name,
    )

    else -> null
}

internal fun restoreAiNavigation(snapshot: AiNavigationSnapshot?): AiNavigationTarget? {
    snapshot ?: return null
    val focus = snapshot.settingsFocus?.let { name ->
        AiSettingsTarget.entries.firstOrNull { it.name == name }
    }
    return runCatching {
        when (snapshot.kind) {
            "tab" -> {
                val destination = BottomBarDestination.entries.firstOrNull { it.name == snapshot.destination }
                    ?: return@runCatching null
                ManagerAiTarget.Tab(destination = destination, section = snapshot.section)
            }

            "push" -> {
                val json = snapshot.routeJson ?: return@runCatching null
                val route = AiNavigationJson.decodeFromString(Route.serializer(), json)
                ManagerAiTarget.Push(route = route, settingsFocus = focus)
            }

            else -> null
        }
    }.getOrNull()
}

/**
 * 兼容旧版落盘的工具消息：他们没存 navigation 字段，但 search_app_help 的结果文本里
 * 留有 `工具卡已挂载可点击按钮「前往 ...」→ page:module` 这一行，据它恢复可点击导航卡。
 */
internal fun recoverLegacyHelpNavigation(
    toolName: String?,
    content: String,
    navigationTitle: String?,
): Pair<AiNavigationTarget, String?>? {
    if (toolName != HelpToolGroup.SEARCH_APP_HELP) return null
    // 中文旧格式一定带 tool_card_action:；英文旧版可能只保留了
    // `clickable button "Go to ..."` 片段，这里两种都接受。
    if (!content.contains("tool_card_action:") &&
        !content.contains("clickable button \"Go to")
    ) return null
    val target = Regex("""(?:→|->)\s*([A-Za-z][A-Za-z0-9_:.-]*)""")
        .find(content)?.groupValues?.getOrNull(1) ?: return null
    val resolved = HelpToolGroup.targetFor(target) ?: return null
    val title = navigationTitle?.takeIf { it.isNotBlank() }
        ?: Regex("""「前往\s*([^」]+)」""").find(content)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
        ?: Regex("""button\s*"Go to\s*([^"]+)"""").find(content)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
    return resolved to title
}