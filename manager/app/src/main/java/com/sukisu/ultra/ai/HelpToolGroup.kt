package com.sukisu.ultra.ai

import com.sukisu.ultra.ai.api.AiNavigationTarget
import com.sukisu.ultra.ai.host.ManagerAiTarget
import com.sukisu.ultra.ui.component.bottombar.BottomBarDestination
import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.screen.help.AppHelpEntry
import com.sukisu.ultra.ui.screen.help.AppHelpIndex
import com.sukisu.ultra.ui.screen.help.helpCategoryTitleRes
import com.sukisu.ultra.ui.screen.help.resolveHelpRoute
import com.sukisu.ultra.ui.screen.settings.SettingsSection
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 应用使用帮助检索工具：只读内置资产 app-help.json，不访问设备、不需要权限开关。
 *
 * 命中条目时会把最相关可跳转条目的按钮挂到工具卡上（只生成按钮，用户点击后才跳转）；
 * 没有命中时也会挂一个打开「应用使用帮助」页的按钮，避免把用户丢在死路上。
 */
internal object HelpToolGroup : AiToolGroup {

    const val SEARCH_APP_HELP = "search_app_help"
    const val DEFAULT_LIMIT = 4
    const val MAX_LIMIT = 6

    override val tools: List<AiToolSpec> = listOf(
        AiToolSpec(
            name = SEARCH_APP_HELP,
            description = "Read-only search over the built-in App help (71 entries in 10 categories: getting started, Root & app profiles, " +
                "modules & store, Root & security incl. the Zygisk Next bar, extensions like KPM/SuSFS, kernel modules & tools, appearance & theme store, " +
                "AI assistant/MCP, diagnostics & maintenance, glossary, FAQ). It needs no capability scope and changes nothing. " +
                "ALWAYS call this first when the user asks how to use this manager app, where a setting or feature lives, " +
                "what a setting or technical term means, how to solve a common usage problem, or about built-in features " +
                "(AI assistant, dynamic wallpaper/appearance, module store/reviews/upload, backup, app profiles/templates/capabilities, kernel modules, Zygisk Next). " +
                "Answer only from the returned entries, prefer the 1-2 most relevant hits, give the exact path and cite [help:<id>]. " +
                "When a matching entry has a target, the tool card carries a clickable button to the most relevant linkable hit's setting or page; mention that action when relevant. " +
                "If nothing matches, say so plainly, suggest a shorter query and point to App help " +
                "(Settings → Diagnostics & help → App help); never invent settings, paths or features. " +
                "Placement: prefer inserting the exact marker from the tool result [[ui_card:<cardId>]] on its own line " +
                "before or after ANY paragraph to render the card at that position (the marker is hidden from the user); " +
                "omit it to default to the bottom. Legacy placement='after_text' (default) or 'before_text' also works. " +
                "Make your prose match where the card appears; if you say the card is below, put the marker there. " +
                "Information priority: App help + assistant guide first, then the manager source code at " +
                "https://github.com/yufeng-liang/TsukiSU (manager/ directory) if still unclear, then admit uncertainty.",
            parameters = AiTools.objectSchema(
                "query" to AiTools.stringSchema(
                    "User question or keywords in the user's language, e.g. '怎么卸载模块', 'Zygisk Next 在哪里下载', " +
                        "'隐藏 SELinux 有什么用', 'github proxy'. Natural-language questions, cross-language keywords and small typos are supported.",
                ),
                "limit" to buildJsonObject {
                    put("type", "integer")
                    put("description", "Maximum entries to return, 1-6 (default 4). Use 1-2 for a focused question; 4 when comparing or unsure.")
                    put("minimum", 1)
                    put("maximum", MAX_LIMIT)
                    put("default", DEFAULT_LIMIT)
                },
                required = listOf("query"),
            ),
        ),
    )

    override suspend fun run(context: AiToolContext): String {
        val appContext = context.host.context
        val result = execute(
            args = context.args,
            entries = AppHelpIndex.entries(appContext),
            zh = AppHelpIndex.isChinese(),
            categoryLabel = { appContext.getString(helpCategoryTitleRes(it)) },
        )
        result.navigation?.let { (target, label) -> context.onNavigation(target, label) }
        return result.text
    }

    /** 剥离 Android Context 后的纯逻辑入口，供 JVM 单测直接驱动参数校验、检索、输出和按钮动作。 */
    internal fun execute(
        args: JsonObject,
        entries: List<AppHelpEntry>,
        zh: Boolean,
        categoryLabel: (String) -> String,
    ): HelpSearchResult {
        val query = args.string("query")?.trim()
        if (query.isNullOrEmpty()) {
            return HelpSearchResult(
                if (zh) {
                    "参数错误：query 必填，请填入用户的问题或关键词。"
                } else {
                    "Error: query is required and must be a non-empty string."
                },
            )
        }
        val limit = if (args["limit"] == null) {
            DEFAULT_LIMIT
        } else {
            args.int("limit")?.coerceIn(1, MAX_LIMIT)
                ?: return HelpSearchResult(
                    if (zh) {
                        "参数错误：limit 必须是 1–$MAX_LIMIT 的整数（默认 $DEFAULT_LIMIT）。"
                    } else {
                        "Error: limit must be an integer between 1 and $MAX_LIMIT (default $DEFAULT_LIMIT)."
                    },
                )
        }

        val hits = AppHelpIndex.search(entries, query, limit)
        if (hits.isEmpty()) return noMatch(query, entries.size, zh)

        val byId = entries.associateBy { it.id }
        // 只给第一条可跳转命中挂按钮：工具消息的导航按钮槽只有一个，把最相关的一条做成可点击动作。
        val targetHit = hits.firstOrNull { targetFor(it.target) != null }
        val navigation: Pair<AiNavigationTarget, String>? = targetHit?.let { entry ->
            targetFor(entry.target)?.let { target ->
                val label = if (zh) {
                    "应用使用帮助 · ${entry.title(true)}"
                } else {
                    "App help · ${entry.title(false)}"
                }
                target to label
            }
        }

        val text = buildString {
            if (zh) {
                appendLine("应用使用帮助检索「$query」命中 ${hits.size} 条（共 ${entries.size} 条，按相关度从高到低）：")
                appendLine("- 只能依据下面的条目回答；多条命中时只选最相关的 1–2 条，不要复述全部结果；若结果含义不同，先说明你采用哪一种。")
            } else {
                appendLine("App help matches for \"$query\": ${hits.size} of ${entries.size} entries (ranked by relevance):")
                appendLine("- Answer only from the entries below; when several match, use just the 1-2 most relevant ones and do not dump all results. If they cover different meanings, say which one applies.")
            }
            hits.forEach { entry ->
                appendLine("---")
                appendLine("id: ${entry.id}")
                appendLine("category: ${categoryLabel(entry.category)} (${entry.category})")
                appendLine("title: ${entry.title(zh)}")
                if (entry.path(zh).isNotBlank()) appendLine("path: ${entry.path(zh)}")
                appendLine("content: ${entry.body(zh)}")
                if (entry.example(zh).isNotBlank()) {
                    appendLine(if (zh) "例子：${entry.example(true)}" else "example: ${entry.example(false)}")
                }
                if (!entry.target.isNullOrBlank()) {
                    val targetAction = actionType(entry.target, zh)?.let { " ($it)" }.orEmpty()
                    appendLine("target: ${entry.target}$targetAction")
                }
                val related = entry.related.mapNotNull { id ->
                    byId[id]?.let { linked ->
                        if (zh) "$id（${linked.title(true)}）" else "$id (${linked.title(false)})"
                    } ?: id
                }
                if (related.isNotEmpty()) appendLine("related: ${related.joinToString(", ")}")
            }
            appendLine("---")
            if (navigation != null) {
                val target = targetHit.target.orEmpty()
                val label = navigation.second
                val actionKind = actionType(target, zh).orEmpty()
                if (zh) {
                    appendLine(
                        "tool_card_action: 工具卡已挂载可点击按钮「前往 $label」→ $target（$actionKind；只生成按钮，用户点击后才跳转到对应设置页或页面）。" +
                            "只有这一条有按钮；其他条目请给出路径，不要声称也有按钮。",
                    )
                } else {
                    appendLine(
                        "tool_card_action: The tool card has a clickable button \"Go to $label\" → $target " +
                            "($actionKind; button only; it navigates when the user taps it). Only this entry has the button; give the path for the others and do not claim they have one.",
                    )
                }
            } else if (zh) {
                appendLine("tool_card_action: 无（这些条目没有可跳转页面；只解释含义并给出设置路径，不要声称有按钮）。")
            } else {
                appendLine("tool_card_action: none (these entries have no navigable page; explain them and give the path without claiming a button).")
            }
            if (zh) {
                appendLine("规则：")
                appendLine("- 只依据上面的帮助条目回答，不得编造未出现的设置、路径、功能或版本。")
                appendLine("- 回答按「是什么 → 有什么用 → 在哪（具体路径）→ 怎么操作 → 注意」组织；简单术语可精简，但仍要解释含义和适用场景。")
                appendLine("- 提到条目时写成 [help:条目 id]，结尾另起一行写「参考：应用使用帮助 · 条目标题」（多个用顿号分隔）。")
                appendLine("- 用户问在哪里修改时，给出路径，并提示可点击工具卡上的「前往 ...」按钮直接「去设置」或「打开页面」；说明需要用户自己点击。")
                appendLine("- 追问同一主题时可沿用已引用的 [help:<id>]；换了问题或缺少细节时再次调用 search_app_help，不要凭记忆补全。")
                appendLine("- 信息依据优先级：① 优先以内置「应用使用帮助」条目与 AI 助手使用指南为准；② 管理器 App 源代码是一切根源和依据（仓库 https://github.com/yufeng-liang/TsukiSU ，管理器源码在 manager/ 目录），帮助条目和指南仍无法确认时，必须借助可用检索/抓取工具参考 GitHub 源码或给出明确源码位置，绝不能凭空编造功能、路径或行为；③ 仍无法确认时诚实说明不确定，并给出帮助页入口（设置 → 诊断与帮助 → 应用使用帮助）和仓库链接，不要猜。")
                appendLine("- 卡片位置：结果会带唯一 cardId 和标记示例。最推荐在回复任意自然段的上面或下面单独一行写 [[ui_card:<cardId>]]，渲染器会在该位置插入工具卡，标记对用户隐藏；每张卡最多写一次，文字要与卡片位置对应。不写标记时默认 after_text，卡片放在整轮正文底部；未知/重复标记只丢弃标记本身，未定位的卡片仍在底部渲染一次，不会丢卡。旧的 placement=before_text 仅在需要把卡片留在思维块/正文前时使用。若你回复「已将入口卡片放在下面」，必须把标记写在那段文字下方（或省略标记放最底部），让卡片确实渲染在这段文字下方。")
            } else {
                appendLine("Rules:")
                appendLine("- Answer only from the entries above; never invent settings, paths, features or versions not present here.")
                appendLine("- Structure the answer as: what it is → what it is for → where it is (exact path) → how to operate → cautions. Simple term questions can be shorter.")
                appendLine("- Cite entries as [help:<id>] and end with a separate line \"Source: App help · <title>\" (separate several titles with \"; \").")
                appendLine("- If the user asks where to change it, give the path and mention the clickable \"Go to ...\" button on this tool card (\"go to setting\" for a setting, \"open page\" for a route/page); the user must tap it.")
                appendLine("- In a follow-up on the same topic you may reuse cited [help:<id>] entries; if the question changes or details are missing, call search_app_help again instead of guessing.")
                appendLine("- Information source priority: (1) built-in App help entries and the AI assistant guide first; (2) the manager app source code is the ground truth and final authority (repository https://github.com/yufeng-liang/TsukiSU , manager source under `manager/`) — if help and guide still do not confirm a detail, check the GitHub source with available search/fetch tools or state the exact source location, and never invent a feature, path or behavior; (3) if still unconfirmed, say honestly that you are uncertain and give the App help entry (Settings → Diagnostics & help → App help) and the repository link instead of guessing.")
                appendLine("- Card placement: the result carries a unique cardId and a marker example. Prefer writing [[ui_card:<cardId>]] on its own line before or after ANY paragraph to render the card at that exact boundary (the marker is hidden from the user); use it at most once and keep your prose aligned with where it appears. If omitted, the card defaults to after_text at the bottom of the reply; unknown/duplicate markers are dropped and any unplaced card still renders once at the bottom. Legacy placement='before_text' keeps it in the thinking block before the text. If you tell the user the entry card is placed below, actually place the marker under that text (or omit it for the bottom) so the card renders there.")
            }
        }.trimEnd()
        return HelpSearchResult(text = text, navigation = navigation)
    }

    private fun noMatch(query: String, total: Int, zh: Boolean): HelpSearchResult {
        val helpTarget = ManagerAiTarget.Push(Route.AppHelp())
        val text = if (zh) {
            buildString {
                appendLine("应用使用帮助没有与「$query」匹配的条目（共 $total 条）。")
                appendLine("请明确告诉用户：内置帮助里没有对应条目，不要编造设置、路径或功能。")
                appendLine(
                    "可以建议用户换一个更短、更贴近功能名的关键词重试（例如「$query」→「模块」「SELinux」「隐藏环境」「Zygisk Next」「备份」「主题」），" +
                        "或打开「设置 → 诊断与帮助 → 应用使用帮助」自行搜索；工具卡上的「前往 应用使用帮助」按钮可直接打开帮助页。",
                )
            }.trimEnd()
        } else {
            buildString {
                appendLine("No matching App help entry for \"$query\" ($total entries).")
                appendLine("Tell the user plainly that the built-in help has no entry; do not invent a setting, path or feature.")
                appendLine(
                    "Suggest retrying with a shorter keyword closer to the feature name (for example \"$query\" → module, SELinux, hiding, Zygisk Next, backup, theme), " +
                        "or open App help (Settings → Diagnostics & help → App help) and search there; the tool card's \"Go to App help\" button opens that page.",
                )
            }.trimEnd()
        }
        return HelpSearchResult(text = text, navigation = helpTarget to (if (zh) "应用使用帮助" else "App help"))
    }

    /** 工具卡按钮的语义动作：命中设置锚点是「去设置」，其余页面/路由是「打开页面」。 */
    private fun actionType(target: String?, zh: Boolean): String? = when {
        target.isNullOrBlank() -> null
        target.startsWith("settings:") -> if (zh) "去设置" else "go to setting"
        else -> if (zh) "打开页面" else "open page"
    }

    /**
     * 把帮助资产的 target 文本解析成宿主导航目标，口径与帮助页 HelpRouteTargets.kt / AppHelpScreen 一致：
     * `settings:<anchor>` → 设置标签页并定位锚点；`route:<name>` → 白名单路由；`page:*` → 底部标签页或 AI 页。
     */
    internal fun targetFor(target: String?): ManagerAiTarget? {
        val raw = target?.trim().orEmpty()
        if (raw.isEmpty()) return null
        return when {
            raw.startsWith("settings:") -> {
                val anchor = raw.removePrefix("settings:").trim()
                if (anchor !in SettingsSection.ALL) {
                    null
                } else {
                    ManagerAiTarget.Tab(BottomBarDestination.Setting, anchor)
                }
            }
            raw == "page:superuser" -> ManagerAiTarget.Tab(BottomBarDestination.SuperUser)
            raw == "page:module" -> ManagerAiTarget.Tab(BottomBarDestination.Module)
            raw == "page:main" -> ManagerAiTarget.Tab(BottomBarDestination.Home)
            raw == "page:ai" -> ManagerAiTarget.Push(Route.AiAssistant)
            raw.startsWith("route:") -> resolveHelpRoute(raw.removePrefix("route:").trim())
                ?.let { ManagerAiTarget.Push(it) }
            else -> null
        }
    }
}

internal data class HelpSearchResult(
    val text: String,
    /** 首个可点击导航动作（目标 + 按钮标题），没有则不挂按钮。 */
    val navigation: Pair<AiNavigationTarget, String>? = null,
)