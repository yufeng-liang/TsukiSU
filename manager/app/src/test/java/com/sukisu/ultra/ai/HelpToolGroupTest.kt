package com.sukisu.ultra.ai

import com.sukisu.ultra.ai.host.ManagerAiTarget
import com.sukisu.ultra.ui.component.bottombar.BottomBarDestination
import com.sukisu.ultra.ui.navigation3.Route
import com.sukisu.ultra.ui.screen.help.AppHelpEntry
import com.sukisu.ultra.ui.screen.help.AppHelpIndex
import com.sukisu.ultra.ui.screen.help.HelpCategories
import com.sukisu.ultra.ui.screen.help.resolveHelpRoute
import com.sukisu.ultra.ui.screen.settings.SettingsSection
import java.io.File
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `search_app_help` 工具契约：注册与 schema、入参校验、真实 72 条资产上的模糊/错词/问句检索、
 * settings/route/page 跳转动作、无结果引导、多结果排序与来源引用格式，外加系统提示词和指南的一致性。
 * 纯 JVM：直接读取 src/main/assets 下的真实资产，不依赖 Android Context。
 */
class HelpToolGroupTest {

    private val entries by lazy {
        AppHelpIndex.parse(assetFile("help/app-help.json").readText())
    }

    private val assetRoot by lazy {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        var depth = 0
        while (dir != null && depth <= 4) {
            val candidate = File(dir, "src/main/assets")
            if (candidate.isDirectory) return@lazy candidate
            dir = dir.parentFile
            depth++
        }
        error("Cannot find src/main/assets from user.dir=${System.getProperty("user.dir")}")
    }

    // 按文件名在 src/main 下递归定位，不依赖 com/sukisu/ultra 目录层级：
    // main 分支的 spoofed 变体会在测试前把源码包目录名随机化（Run randomizer 步骤）。
    private fun mainSourceFile(fileName: String): File {
        val mainDir = assetRoot.parentFile
        return mainDir.walkTopDown().firstOrNull { it.isFile && it.name == fileName }
            ?: error("Cannot find $fileName under ${mainDir.absolutePath}")
    }

    
    private val zhCategoryLabels = mapOf(
        "start" to "新手上路",
        "superuser" to "授权与 Profile",
        "module" to "模块与商店",
        "security" to "Root 与安全",
        "extensions" to "拓展功能",
        "appearance" to "外观与语言",
        "ai" to "AI 助手",
        "maintenance" to "诊断与维护",
        "glossary" to "术语表",
        "faq" to "常见问题",
    )

    private fun assetFile(relativePath: String): File = File(assetRoot, relativePath)

    private fun runQuery(
        query: String,
        limit: Int? = null,
        zh: Boolean = true,
    ): HelpSearchResult {
        val args = buildJsonObject {
            put("query", query)
            if (limit != null) put("limit", limit)
        }
        return HelpToolGroup.execute(args, entries, zh) { id ->
            if (zh) zhCategoryLabels[id] ?: id else id
        }
    }

    private fun args(block: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): JsonObject =
        buildJsonObject { block() }

    // 1. 注册：工具组唯一注册、specsFor 全量广告、schema 必填/范围/附加属性正确。
    @Test
    fun toolIsRegisteredWithCompleteSchema() {
        assertEquals(HelpToolGroup, AiToolGroups.groupOf(HelpToolGroup.SEARCH_APP_HELP))
        assertEquals(
            "search_app_help 必须只由 HelpToolGroup 注册一次",
            1,
            AiToolGroups.all.count { HelpToolGroup.SEARCH_APP_HELP in it.names },
        )

        val spec = AiTools.specsFor(AiConfig()).firstOrNull { it.name == HelpToolGroup.SEARCH_APP_HELP }
            ?: error("specsFor 缺少 search_app_help")
        assertTrue(spec.description.contains("Zygisk Next"))
        assertTrue(spec.description.contains("AI assistant"))
        assertTrue(spec.description.contains("1-2 most relevant"))
        assertTrue(spec.description.contains("Settings → Diagnostics & help → App help"))
        assertTrue(
            "工具描述里的条目数必须与真实帮助资产一致",
            spec.description.contains("${entries.size} entries in 10 categories"),
        )

        val properties = spec.parameters["properties"]?.jsonObject ?: error("missing properties")
        val query = properties["query"]?.jsonObject ?: error("missing query")
        assertEquals("string", query["type"]?.jsonPrimitive?.content)
        val limit = properties["limit"]?.jsonObject ?: error("missing limit")
        assertEquals("integer", limit["type"]?.jsonPrimitive?.content)
        assertEquals(1, limit["minimum"]?.jsonPrimitive?.int)
        assertEquals(6, limit["maximum"]?.jsonPrimitive?.int)
        assertEquals(4, limit["default"]?.jsonPrimitive?.int)
        val placement = properties["placement"]?.jsonObject ?: error("missing placement")
        assertEquals("string", placement["type"]?.jsonPrimitive?.content)
        assertEquals(
            listOf("before_text", "after_text"),
            placement["enum"]?.jsonArray?.map { it.jsonPrimitive.content },
        )
        assertEquals("after_text", placement["default"]?.jsonPrimitive?.content)
        assertEquals(listOf("query"), spec.parameters["required"]?.jsonArray?.map { it.jsonPrimitive.content })
        assertFalse(spec.parameters["additionalProperties"]?.jsonPrimitive?.boolean ?: true)

        // 所有内置卡片工具统一带可选 placement（不在 required 里），不传默认 after_text；
        // 纯文本/独立面板工具 mcp_servers、ask_user 不注入。
        val allSpecs = AiTools.specsFor(AiConfig())
        assertTrue(allSpecs.size > 20)
        allSpecs.filter { it.name != McpToolGroup.TOOL_NAME && it.name != AiTools.ASK_USER_TOOL }.forEach { toolSpec ->
            val toolProperties = toolSpec.parameters["properties"]?.jsonObject
                ?: error("${toolSpec.name} missing properties")
            assertNotNull("${toolSpec.name} 缺少 placement 参数", toolProperties["placement"])
            val required = toolSpec.parameters["required"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
            assertFalse("${toolSpec.name} 不应把 placement 设为必填", "placement" in required)
        }
    }

    // 2. 入参校验：空/缺失 query、非法 limit 返回明确错误且不挂动作；合法 limit 做 1–6 夹取。
    @Test
    fun invalidArgumentsReturnErrorsWithoutNavigation() {
        val missing = HelpToolGroup.execute(args { }, entries, zh = true) { it }
        assertTrue(missing.text.contains("query"))
        assertNull(missing.navigation)

        val blank = runQuery("   ")
        assertTrue(blank.text.contains("query"))
        assertNull(blank.navigation)

        val badStringLimit = buildJsonObject {
            put("query", "模块")
            put("limit", "abc")
        }.let { HelpToolGroup.execute(it, entries, zh = false) { id -> id } }
        assertTrue(badStringLimit.text.contains("limit"))
        assertNull(badStringLimit.navigation)

        val arrayLimit = buildJsonObject {
            put("query", "模块")
            put("limit", JsonArray(listOf(JsonPrimitive(3))))
        }.let { HelpToolGroup.execute(it, entries, zh = false) { id -> id } }
        assertTrue(arrayLimit.text.contains("limit"))
        assertNull(arrayLimit.navigation)

        val stringNumberLimit = buildJsonObject {
            put("query", "模块")
            put("limit", "3")
        }.let { HelpToolGroup.execute(it, entries, zh = true) { id -> zhCategoryLabels[id] ?: id } }
        assertEquals(3, stringNumberLimit.text.lines().count { it.startsWith("id: ") })
    }

    // 3. 真实资产：10 分类 / 72 条、分类全覆盖、旧条目与捐赠卡片已移除。
    @Test
    fun assetHasTenCategoriesAndAllEntriesResolve() {
        assertEquals(72, entries.size)
        assertTrue("捐赠帮助卡片已按要求移除", entries.none { it.id == "donate" })
        assertTrue(
            "帮助正文不应再出现捐赠相关说明",
            entries.none {
                it.bodyZh.contains("捐赠") || it.bodyEn.contains("捐赠") || it.bodyEn.contains("donation")
            },
        )
        assertEquals(10, entries.map { it.category }.toSet().size)
        assertEquals(
            HelpCategories.map { it.id }.toSet(),
            entries.map { it.category }.toSet(),
        )
        HelpCategories.forEach { category ->
            assertTrue("缺少分类 ${category.id}", entries.any { it.category == category.id })
        }
        assertTrue("旧内置 Zygisk 条目应从资产移除", entries.none { it.id == "builtin_zygisk" })
        assertTrue("旧仪表板条目应从资产移除", entries.none { it.id == "builtin_zygisk_dashboard" })
        assertTrue(
            "帮助入口路径应包含诊断与帮助子页",
            entries.first { it.id == "app_help" }.pathZh.contains("设置 → 诊断与帮助 → 应用使用帮助"),
        )
    }

    // 3b. 源码口径回归：内核模块页已改为安装/管理页、工具箱不再宣称 CPU 诊断、主题与 AI 设置新分组。
    @Test
    fun helpEntriesMatchCurrentScreens() {
        fun entry(id: String): AppHelpEntry = entries.first { it.id == id }

        val kernelModules = entry("kernel_modules")
        assertEquals("内核模块管理", kernelModules.titleZh)
        assertEquals("模块页 → 右上角内核模块图标", kernelModules.pathZh)
        assertTrue(kernelModules.bodyZh.contains("安装模块"))
        assertTrue(kernelModules.bodyZh.contains("内核已屏蔽"))
        assertFalse("内核模块页不再是旧黑名单说明", kernelModules.bodyZh.contains("只读分组"))

        val tools = entry("tools")
        assertTrue(tools.bodyZh.contains("SELinux"))
        assertTrue(tools.bodyZh.contains("授权允许列表"))
        assertTrue(tools.bodyZh.contains("页面不提供 CPU 信息"))

        assertTrue(entry("extensions_overview").bodyZh.contains("不支持的卡片不能进入"))
        assertTrue(entry("theme_overview").bodyZh.contains("九个分类"))
        assertTrue(entry("kpm").bodyZh.contains("KPM 安装"))
        assertTrue(entry("susfs").bodyZh.contains("SuS 路径 UID 过滤"))
        assertTrue(entry("background").bodyZh.contains("渐进式背景模糊"))
        assertTrue(entry("theme_store").bodyZh.contains("免责声明与数据传输协议"))

        val aiSettings = entry("ai_settings").bodyZh
        assertTrue("行为偏好应排在权限控制之前", aiSettings.indexOf("行为偏好") < aiSettings.indexOf("权限控制"))
        assertTrue(aiSettings.contains("一张卡"))
        assertTrue(aiSettings.contains("每次修改前确认"))

        val assistant = entry("ai_assistant").bodyZh
        assertTrue(assistant.contains("默认要先确认"))
        assertTrue(assistant.contains("参考引用"))

        val guide = kotlinx.serialization.json.Json.parseToJsonElement(
            assetFile("ai/assistant-guide.json").readText(),
        ).jsonObject["entries"]!!.jsonArray.map { it.jsonObject }
        val behavior = guide.first { it["id"]?.jsonPrimitive?.content == "settings-behavior" }
        val zh = behavior["body"]!!.jsonObject["zh"]!!.jsonPrimitive.content
        assertTrue(zh.contains("总开关"))
        assertTrue(zh.contains("独立卡片"))
        assertTrue(zh.contains("高级 API 模式"))
    }

    // 3c. 帮助条目数写进了工具描述、系统提示词和助手指南三处，增删条目后必须同步，不能各说各话。
    @Test
    fun helpCountInPromptsAndGuideMatchesAsset() {
        val count = entries.size
        val guide = kotlinx.serialization.json.Json.parseToJsonElement(
            assetFile("ai/assistant-guide.json").readText(),
        ).jsonObject["entries"]!!.jsonArray.map { it.jsonObject }
        val body = guide.first { it["id"]?.jsonPrimitive?.content == "tools-search-app-help" }["body"]!!.jsonObject
        assertTrue(
            "助手指南英文条目数应与资产一致（实际 $count 条）",
            body["en"]!!.jsonPrimitive.content.contains("$count entries in 10 categories"),
        )
        assertTrue(
            "助手指南中文条目数应与资产一致（实际 $count 条）",
            body["zh"]!!.jsonPrimitive.content.contains("$count 条、10 类"),
        )
        val promptSource = mainSourceFile("AiTools.kt").readText()
        assertTrue(
            "AiTools 系统提示词的条目数应与资产一致（实际 $count 条）",
            promptSource.contains("The corpus has $count entries in 10 categories"),
        )
    }

    // 4. 所有 target 都能被 AI 工具解析，并与帮助页使用同一套 settings/route/page 语义。
    @Test
    fun everyHelpTargetResolvesToSameNavigationAsHelpPage() {
        val resolved = mutableListOf<String>()
        val allIds = entries.map { it.id }.toSet()
        entries.forEach { entry ->
            assertTrue(
                "${entry.id} 的 related 引用不存在条目：${entry.related.filter { it !in allIds }}",
                entry.related.all { it in allIds },
            )
            val raw = entry.target
            val target = HelpToolGroup.targetFor(raw)
            when {
                raw.isNullOrBlank() -> assertNull("${entry.id} 无 target 应返回 null", target)
                raw.startsWith("settings:") -> {
                    val anchor = raw.removePrefix("settings:")
                    assertTrue("${entry.id}: 未知设置锚点 $anchor", anchor in SettingsSection.ALL)
                    assertEquals(ManagerAiTarget.Tab(BottomBarDestination.Setting, anchor), target)
                    resolved += "${entry.id}->$raw"
                }
                raw.startsWith("route:") -> {
                    val name = raw.removePrefix("route:")
                    val route = resolveHelpRoute(name)
                    assertNotNull("${entry.id}: 帮助页无法解析 $raw", route)
                    assertEquals(ManagerAiTarget.Push(route!!), target)
                    resolved += "${entry.id}->$raw"
                }
                raw.startsWith("page:") -> {
                    val expected = when (raw) {
                        "page:superuser" -> ManagerAiTarget.Tab(BottomBarDestination.SuperUser)
                        "page:module" -> ManagerAiTarget.Tab(BottomBarDestination.Module)
                        "page:main" -> ManagerAiTarget.Tab(BottomBarDestination.Home)
                        "page:ai" -> ManagerAiTarget.Push(Route.AiAssistant)
                        else -> error("${entry.id}: 未知 page target $raw")
                    }
                    assertEquals(expected, target)
                    resolved += "${entry.id}->$raw"
                }
                else -> error("${entry.id}: 非法 target $raw")
            }
        }
        // 当前 72 条中 63 条带可跳转目标，确保 settings 与 route 都被实际覆盖而不是只测其中一种。
        assertTrue(resolved.any { it.contains("->settings:") })
        assertTrue(resolved.any { it.contains("->route:") })
        assertTrue(resolved.any { it.contains("->page:") })
        assertNull(HelpToolGroup.targetFor("settings:not_a_real_anchor"))
        assertNull(HelpToolGroup.targetFor("route:NotARealRoute"))
        assertNull(HelpToolGroup.targetFor("page:unknown"))
        assertNull(HelpToolGroup.targetFor(""))
    }

    // 5. settings: 命中生成设置页锚点动作与按钮。
    @Test
    fun settingsTargetProducesClickableSettingNavigation() {
        val selinux = runQuery("隐藏 SELinux 有什么用", limit = 3)
        val selinuxNav = selinux.navigation ?: error("SELinux 问题应生成设置跳转动作")
        val selinuxTarget = selinuxNav.first as? ManagerAiTarget.Tab
        assertEquals(BottomBarDestination.Setting, selinuxTarget?.destination)
        assertEquals("selinux_hide", selinuxTarget?.section)
        assertTrue(selinuxNav.second.contains("SELinux 隐藏"))
        assertTrue(selinux.text.contains("target: settings:selinux_hide (去设置)"))
        assertTrue(selinux.text.contains("tool_card_action:"))
        assertTrue(selinux.text.contains("（去设置；"))
        assertTrue(selinux.text.contains("前往 应用使用帮助 ·"))

        val zygisk = runQuery("Zygisk Next 在哪里下载", limit = 3)
        val zygiskTarget = zygisk.navigation?.first as? ManagerAiTarget.Tab
        assertEquals(BottomBarDestination.Setting, zygiskTarget?.destination)
        assertEquals("zygisk_next", zygiskTarget?.section)
        assertTrue(zygisk.text.contains("id: zygisk_next"))
        assertTrue(zygisk.text.contains("path: 设置 → Root 与安全 → Zygisk Next"))
    }

    // 6. route: 命中生成白名单路由动作与按钮，不因只支持 settings 而漏掉 route。
    @Test
    fun routeTargetProducesClickableRouteNavigation() {
        val themeStore = runQuery("主题商店", limit = 2)
        assertEquals(
            ManagerAiTarget.Push(Route.ThemeStore()),
            themeStore.navigation?.first,
        )
        assertTrue(themeStore.text.contains("id: theme_store"))
        assertTrue(themeStore.text.contains("target: route:ThemeStore (打开页面)"))
        assertTrue(themeStore.text.contains("（打开页面；"))

        val backup = runQuery("备份与恢复", limit = 2)
        assertEquals(ManagerAiTarget.Push(Route.Backup), backup.navigation?.first)
        assertTrue(backup.text.contains("target: route:Backup"))

        val proxy = runQuery("GitHub 下载代理", limit = 2)
        assertEquals(ManagerAiTarget.Push(Route.ProxySettings), proxy.navigation?.first)
        assertTrue(proxy.text.contains("target: route:ProxySettings"))
    }

    // 7. page: 命中生成标签页/AI 页动作；自然问句与错词能命中正确语义。
    @Test
    fun pageTargetAndNaturalLanguageSearchWork() {
        val modules = runQuery("怎么卸载模块", limit = 3)
        assertEquals("modules", modules.text.substringAfter("id: ").substringBefore("\n"))
        assertTrue("应同时返回按应用卸载模块的解释", modules.text.contains("id: unmount_modules"))
        val moduleTab = modules.navigation?.first as? ManagerAiTarget.Tab
        assertEquals(BottomBarDestination.Module, moduleTab?.destination)
        assertNull(moduleTab?.section)

        val grant = runQuery("授权 Root 权限", limit = 2)
        val grantTab = grant.navigation?.first as? ManagerAiTarget.Tab
        assertEquals(BottomBarDestination.SuperUser, grantTab?.destination)

        val home = runQuery("首页与快捷入口", limit = 2)
        assertEquals(
            ManagerAiTarget.Tab(BottomBarDestination.Home),
            home.navigation?.first,
        )

        val ai = runQuery("AI 助手概览", limit = 2)
        assertEquals(ManagerAiTarget.Push(Route.AiAssistant), ai.navigation?.first)

        // 错词/少字/中英混排问句
        val typo = runQuery("卸载模组", limit = 3)
        assertTrue(typo.text.contains("id: modules") || typo.text.contains("id: unmount_modules"))
        val selinuxTypo = runQuery("隐藏selinux有什么用", limit = 3)
        assertTrue(selinuxTypo.text.contains("selinux_hide"))
        assertTrue(selinuxTypo.text.contains("glossary_selinux"))
    }

    // 8. 无结果：明确说明未命中、不编造，引导到中文帮助路径，并挂「打开应用使用帮助」按钮。
    @Test
    fun noMatchGuidesToHelpAndAttachesHelpPageButton() {
        val zh = runQuery("zzzzqqqq")
        assertTrue(zh.text.contains("没有与「zzzzqqqq」匹配的条目"))
        assertTrue(zh.text.contains("不要编造"))
        assertTrue(zh.text.contains("设置 → 诊断与帮助 → 应用使用帮助"))
        assertTrue(zh.text.contains("前往 应用使用帮助"))
        assertEquals(ManagerAiTarget.Push(Route.AppHelp()), zh.navigation?.first)
        assertEquals("应用使用帮助", zh.navigation?.second)

        val en = runQuery("zzzzqqqq", zh = false)
        assertTrue(en.text.contains("No matching App help entry"))
        assertTrue(en.text.contains("do not invent"))
        assertTrue(en.text.contains("Settings → Diagnostics & help → App help"))
        assertEquals(ManagerAiTarget.Push(Route.AppHelp()), en.navigation?.first)
        assertEquals("App help", en.navigation?.second)
    }

    // 9. 输出字段与来源引用规则：id/分类/标题/路径/正文/示例/相关/target/动作与结构提示齐全。
    @Test
    fun outputContainsStructuredFieldsAndSourceRules() {
        val zh = runQuery("已安装模块管理", limit = 2)
        assertTrue(zh.text.contains("只选最相关的 1–2 条"))
        assertTrue(zh.text.contains("id: modules"))
        assertTrue(zh.text.contains("category: 模块与商店 (module)"))
        assertTrue(zh.text.contains("title: 已安装模块管理"))
        assertTrue(zh.text.contains("path: 底部导航「模块」"))
        assertTrue(zh.text.contains("content: 模块是启动时注入系统的功能包"))
        assertFalse("普通功能卡片不再写例子", zh.text.contains("例子："))
        assertTrue(zh.text.contains("target: page:module (打开页面)"))
        assertTrue(zh.text.contains("（打开页面；"))
        assertTrue(zh.text.contains("related: module_repo（模块商店与源）"))
        assertTrue(zh.text.contains("是什么 → 有什么用 → 在哪（具体路径）→ 怎么操作 → 注意"))
        assertTrue(zh.text.contains("[help:条目 id]"))
        assertTrue(zh.text.contains("参考：应用使用帮助 · 条目标题"))
        assertTrue(zh.text.contains("前往 ..."))
        assertTrue(zh.text.contains("tool_card_action: 工具卡已挂载可点击按钮"))
        assertTrue(zh.text.contains("只有这一条有按钮"))
        assertTrue(zh.text.contains("信息依据优先级"))
        assertTrue(zh.text.contains("https://github.com/yufeng-liang/TsukiSU"))
        assertTrue(zh.text.contains("manager/ 目录"))
        val glossary = runQuery("selinux是什么")
        assertTrue("术语概念条目仍保留例子", glossary.text.contains("例子：脚本报 permission denied"))
        assertTrue(zh.text.contains("绝不能凭空编造"))
        assertTrue(zh.text.contains("诚实说明不确定"))
        assertTrue(zh.text.contains("卡片位置"))
        assertTrue(zh.text.contains("after_text"))
        assertTrue(zh.text.contains("已将入口卡片放在下面"))
        assertEquals("应用使用帮助 · 已安装模块管理", zh.navigation?.second)

        val en = runQuery("Manage installed modules", limit = 2, zh = false)
        assertTrue(en.text.contains("use just the 1-2 most relevant"))
        assertTrue(en.text.contains("category: module (module)"))
        assertFalse("普通功能卡片在英文输出里也不再写 example", en.text.contains("example: If a module does not take effect"))
        assertTrue(en.text.contains("related: module_repo (Module store and sources)"))
        assertTrue(en.text.contains("what it is → what it is for → where it is"))
        assertTrue(en.text.contains("Source: App help · <title>"))
        assertTrue(en.text.contains("The tool card has a clickable button"))
        assertTrue(en.text.contains("Information source priority"))
        assertTrue(en.text.contains("https://github.com/yufeng-liang/TsukiSU"))
        assertTrue(en.text.contains("Card placement"))
        assertTrue(en.text.contains("after_text"))
    }

    // 10. 多结果排序与 limit 边界：结果按相关度、只给第一个可跳转命中挂按钮。
    @Test
    fun multipleResultsRespectOrderingLimitAndSingleAction() {
        val hits = AppHelpIndex.search(entries, "模块", 6)
        assertTrue("查询「模块」应有多条结果", hits.size >= 4)
        val expectedAction = hits.firstOrNull { HelpToolGroup.targetFor(it.target) != null }
        assertNotNull(expectedAction)

        val result = runQuery("模块", limit = 6)
        val ids = result.text.lines().filter { it.startsWith("id: ") }.map { it.removePrefix("id: ") }
        assertEquals(hits.map { it.id }, ids)
        assertEquals(
            "应用使用帮助 · ${expectedAction!!.title(true)}",
            result.navigation?.second,
        )
        assertEquals(HelpToolGroup.targetFor(expectedAction.target), result.navigation?.first)
        assertTrue(result.text.contains("只有这一条有按钮"))

        val one = runQuery("模块", limit = 1)
        assertEquals(listOf(ids.first()), one.text.lines().filter { it.startsWith("id: ") }.map { it.removePrefix("id: ") })
        val capped = runQuery("模块", limit = 99)
        assertEquals(6, capped.text.lines().count { it.startsWith("id: ") })
        val floor = runQuery("模块", limit = 0)
        assertEquals(1, floor.text.lines().count { it.startsWith("id: ") })
    }

    // 11. 系统提示词强制先调用 search_app_help，并写清结构、引用、来源行、可点击动作、无命中与追问规则。
    @Test
    fun systemPromptMandatesHelpWorkflowAndAnswerContract() {
        val prompt = AiTools.buildSystemPrompt(AiConfig(), null)
        listOf(
            "call search_app_help first",
            "${entries.size} entries in 10 categories",
            "dynamic wallpaper/appearance",
            "module store/reviews/upload",
            "backup",
            "app profiles/templates/capabilities",
            "Zygisk Next recommendation bar",
            "no longer ships built-in Zygisk",
            "1-2 most relevant",
            "what it is → what it is for → where it is (exact path) → how to operate → cautions",
            "[help:<id>]",
            "参考：应用使用帮助 · <title>",
            "前往 ...",
            "\"去设置\" for setting anchors, \"打开页面\" for routes/pages",
            "设置 → 诊断与帮助 → 应用使用帮助",
            "suggest a shorter or rewritten query",
            "reuse the [help:<id>] entries",
            "call search_app_help again",
            "search_assistant_guide is about the assistant itself",
            "Information source priority",
            "https://github.com/yufeng-liang/TsukiSU",
            "`manager/` directory",
            "Never invent a feature, setting, path, label or behavior",
            "say honestly that you are not sure",
            "UI card placement",
            "after_text",
            "before_text",
            "已将入口卡片放在下面",
        ).forEach { needle ->
            assertTrue("系统提示词缺少：$needle", prompt.contains(needle))
        }
        assertFalse(
            "系统提示词不应再出现旧的内置 Zygisk 路径",
            prompt.contains("设置 → Root 与安全 → 内置 Zygisk") ||
                prompt.contains("Root & security → Built-in Zygisk"),
        )
    }

    // 12. 助手自身指南：search_app_help 条目的分类/条数/Zygisk Next/AI 帮助/动作/来源说明与工具一致。
    @Test
    fun assistantGuideDescribesSearchAppHelpConsistently() {
        val guide = kotlinx.serialization.json.Json.parseToJsonElement(
            assetFile("ai/assistant-guide.json").readText(),
        ).jsonObject
        val entriesArray = guide["entries"]?.jsonArray ?: error("missing guide entries")
        val matching = entriesArray.map { it.jsonObject }.filter { item ->
            item["covers"]?.jsonObject?.get("tools")?.jsonArray?.any { it.jsonPrimitive.content == "search_app_help" } == true
        }
        assertEquals(1, matching.size)
        val entry = matching.single()
        assertEquals("tools-search-app-help", entry["id"]?.jsonPrimitive?.content)
        val bodyZh = entry["body"]?.jsonObject?.get("zh")?.jsonPrimitive?.content.orEmpty()
        val bodyEn = entry["body"]?.jsonObject?.get("en")?.jsonPrimitive?.content.orEmpty()
        assertTrue(bodyZh.length in 200..700)
        listOf(
            entries.size.toString(), "10", "Zygisk Next", "AI 助手", "limit", "分类", "related", "[help:<id>]", "不要编造",
            "placement", "after_text", "before_text",
            "信息依据优先级", "https://github.com/yufeng-liang/TsukiSU", "manager/", "诚实说明不确定",
        ).forEach {
            assertTrue("指南中文正文缺少：$it", bodyZh.contains(it))
        }
        listOf(
            entries.size.toString(), "10", "Zygisk Next", "AI assistant", "limit (1-6", "category", "related", "[help:<id>]", "Go to button", "Source: App help",
            "placement", "after_text", "before_text",
            "Information source priority", "https://github.com/yufeng-liang/TsukiSU", "manager/", "say so honestly",
        ).forEach {
            assertTrue("指南英文正文缺少：$it", bodyEn.contains(it))
        }
        assertFalse(bodyZh.contains("内置 Zygisk 开关"))
        assertFalse(bodyZh.contains("Root 与安全 → 内置 Zygisk"))
        // 指南里提到的目标工具确实存在。
        assertTrue(AiTools.specsFor(AiConfig()).any { it.name == "search_app_help" })
    }
}