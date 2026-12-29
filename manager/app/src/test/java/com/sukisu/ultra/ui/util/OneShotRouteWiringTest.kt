package com.sukisu.ultra.ui.util

import com.sukisu.ultra.ui.navigation3.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 页面级一镜到底的静态护栏（纯 JVM）：
 * 1. Routes.kt 的每个 Route 子类都必须在 MainActivity 里登记 entry；
 * 2. 所有写死目标路由的 oneShotSource / listItemOneShotSource 调用，目标 entry 必须挂
 *    `transition = oneShotTransition`，否则点击后仍走普通转场；
 * 3. 反过来，凡是挂了 oneShotTransition 的 entry，要么能从字面量源绑定找到，
 *    要么在下面的动态路由白名单里写明原因，避免留下没有入口的死转场；
 * 4. oneShotSource / oneShotDialogSource 都必须受 LocalOneShotTransitionEnabled 短路；
 * 5. 一镜到底只能是转场风格下拉的第三项（ONE_SHOT），不能回退成独立开关或与 MIUIX/AOSP 叠加。
 */
class OneShotRouteWiringTest {

    /**
     * 入口通过变量 route 调 `listItemOneShotSource` / `oneShotSource` 的路由（设置页等统一辅助函数），
     * 字面量扫描看不到 Route.X，这里显式列出：名字 → 原因。
     */
    private val dynamicSourceRoutes: Map<String, String> = linkedMapOf(
        "CpuSpoof" to "设置页通用入口辅助函数用变量 route 绑定",
        "DynamicManagers" to "设置页通用入口辅助函数用变量 route 绑定",
        "Kpm" to "KPM 页入口由 outer 导航卡片/设置入口变量绑定",
        "Maintenance" to "设置页通用入口辅助函数用变量 route 绑定",
        "ModuleRepoDetail" to "模块仓库列表在循环里按变量 route 绑定",
        "ModuleSettings" to "设置页通用入口辅助函数用变量 route 绑定",
        "RootSecurity" to "设置页通用入口辅助函数用变量 route 绑定",
        "SuSFS" to "设置页通用入口辅助函数用变量 route 绑定",
        "UmountManager" to "设置页通用入口辅助函数用变量 route 绑定",
        "VersionSpoof" to "设置页通用入口辅助函数用变量 route 绑定",
    )

    private fun sourceRoot(): File {
        var dir: File? = File("").absoluteFile
        repeat(8) {
            val current = dir ?: return@repeat
            val candidates = listOf(
                File(current, "src/main/java/com/sukisu/ultra"),
                File(current, "app/src/main/java/com/sukisu/ultra"),
                File(current, "manager/app/src/main/java/com/sukisu/ultra"),
            )
            candidates.firstOrNull { it.isDirectory }?.let { return it }
            dir = current.parentFile
        }
        error("Cannot locate app main source root from ${File("").absolutePath}")
    }

    private fun allRouteNames(): Set<String> =
        Route::class.java.declaredClasses
            .filter { Route::class.java.isAssignableFrom(it) }
            .mapNotNull { it.simpleName }
            .toSet()

    /** `.../manager/app/src/main`：包含 java/ 与 res/，旧引用扫描覆盖这两棵树。 */
    private fun appMainRoot(root: File): File = File(root, "../../../..").canonicalFile

    private fun resRoot(root: File): File = File(appMainRoot(root), "res")

    /**
     * CI 的打包脚本会把 `KernelSUApplication.kt` 改名为随机前缀的 `*Application.kt`，
     * 所以不能按文件名找；用只属于它的 `applyPredictiveBackFlag` 入口定位。
     */
    private fun applicationSourceFile(root: File): File =
        root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .firstOrNull { it.readText().contains("fun applyPredictiveBackFlag(") }
            ?: error("Cannot locate Application source under $root")

    /** 找到 openParenIndex 之后配对右括号，返回括号内的参数文本。 */
    private fun balancedArgs(text: String, openParenIndex: Int): String {
        var depth = 0
        var inString = false
        var escaped = false
        var i = openParenIndex
        val start = openParenIndex + 1
        while (i < text.length) {
            val c = text[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (c == '\\') {
                    escaped = true
                } else if (c == '"') {
                    inString = false
                }
            } else {
                when (c) {
                    '"' -> inString = true
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) return text.substring(start, i)
                    }
                }
            }
            i++
        }
        return text.substring(start)
    }

    private fun literalSourceRoutes(root: File): Set<String> {
        val callRegex = Regex("""\b(?:oneShotSource|listItemOneShotSource)\s*\(""")
        val routeRegex = Regex("""\broute\s*=\s*Route\.(\w+)""")
        val result = linkedSetOf<String>()
        root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "OneShotTransition.kt" }
            .forEach { file ->
                val text = file.readText()
                callRegex.findAll(text).forEach { match ->
                    val args = balancedArgs(text, match.range.last)
                    routeRegex.find(args)?.let { result += it.groupValues[1] }
                }
            }
        return result
    }

    private data class EntryInfo(
        val hasTransition: Boolean,
        val headerUsesOneShotTransition: Boolean,
    )

    private fun parseEntries(mainActivity: String): Map<String, EntryInfo> {
        val entryRegex = Regex("""entry<Route\.(\w+)>""")
        val result = linkedMapOf<String, EntryInfo>()
        entryRegex.findAll(mainActivity).forEach { match ->
            val name = match.groupValues[1]
            val brace = mainActivity.indexOf('{', match.range.last + 1)
            val header = if (brace > 0) mainActivity.substring(match.range.last + 1, brace) else ""
            val uses = Regex("""transition\s*=\s*oneShotTransition\b""").containsMatchIn(header)
            val hasTransitionArg = Regex("""\btransition\s*=""").containsMatchIn(header)
            result[name] = EntryInfo(
                hasTransition = hasTransitionArg,
                headerUsesOneShotTransition = uses,
            )
        }
        return result
    }

    @Test
    fun everyRouteHasAnEntryInMainActivity() {
        val root = sourceRoot()
        val main = File(root, "ui/MainActivity.kt")
        assertTrue("MainActivity.kt not found at $main", main.isFile)
        val entries = parseEntries(main.readText())
        val missing = allRouteNames() - entries.keys
        assertEquals("这些 Route 子类没有在 MainActivity 登记 entry：" + missing.sorted(), emptySet<String>(), missing)
    }

    @Test
    fun everyLiteralOneShotSourceTargetsAnEntryWithOneShotTransition() {
        val root = sourceRoot()
        val main = File(root, "ui/MainActivity.kt").readText()
        val entries = parseEntries(main)
        val routes = literalSourceRoutes(root)
        assertTrue("expected at least 20 literal oneShotSource routes, got $routes", routes.size >= 20)

        val missingTransition = routes.filter { name ->
            val entry = entries[name] ?: return@filter true
            !entry.headerUsesOneShotTransition
        }
        assertEquals(
            "这些 oneShotSource 目标路由的 entry 没有挂 transition = oneShotTransition：" + missingTransition.sorted(),
            emptySet<String>(),
            missingTransition.toSet(),
        )
    }

    @Test
    fun everyOneShotTransitionEntryHasASourceOrExplicitDynamicReason() {
        val root = sourceRoot()
        val main = File(root, "ui/MainActivity.kt").readText()
        val entries = parseEntries(main)
        val transitioned = entries.filterValues { it.headerUsesOneShotTransition }.keys
        val literal = literalSourceRoutes(root)
        val unexplained = transitioned - literal - dynamicSourceRoutes.keys
        assertEquals(
            "这些 entry 挂了 oneShotTransition 却找不到源绑定，也没登记动态路由原因：" + unexplained.sorted(),
            emptySet<String>(),
            unexplained,
        )

        val staleExemptions = dynamicSourceRoutes.keys - transitioned
        assertEquals(
            "动态路由白名单里有 entry 已经不再使用 oneShotTransition：" + staleExemptions.sorted(),
            emptySet<String>(),
            staleExemptions,
        )
        val reasonless = dynamicSourceRoutes.filterValues { it.isBlank() }.keys
        assertEquals("动态路由白名单缺少原因：" + reasonless.sorted(), emptySet<String>(), reasonless)
    }

    /**
     * `oneShotDialogSource` 的锚点必须显式写出 key、形状与底色，稳态展开轮廓/底色才和卡片一致。
     * 调用要求使用命名参数（originKey / containerColor / shape 或 cornerRadius），
     * 这样纯文本扫描就能可靠校验每个锚点；位置参数调用会被本护栏判为缺参。
     */
    @Test
    fun everyOneShotDialogSourceCallProvidesKeyShapeAndColor() {
        val root = sourceRoot()
        val callRegex = Regex("""\boneShotDialogSource\s*\(""")
        val keyRegex = Regex("""\boriginKey\s*=\s*\S""")
        val colorRegex = Regex("""\bcontainerColor\s*=\s*\S""")
        val shapeRegex = Regex("""\b(?:shape|cornerRadius)\s*=\s*\S""")
        val problems = mutableListOf<String>()
        var count = 0
        root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "OneShotCardDialog.kt" }
            .forEach { file ->
                val text = file.readText()
                callRegex.findAll(text).forEach { match ->
                    count++
                    val args = balancedArgs(text, match.range.last)
                    val line = text.substring(0, match.range.first).count { it == '\n' } + 1
                    val where = "${file.relativeTo(root).path}:$line"
                    if (!keyRegex.containsMatchIn(args)) problems += "$where 缺少 originKey"
                    if (!colorRegex.containsMatchIn(args)) problems += "$where 缺少 containerColor"
                    if (!shapeRegex.containsMatchIn(args)) problems += "$where 缺少 shape/cornerRadius"
                }
            }
        assertTrue("expected at least 4 oneShotDialogSource calls, got $count", count >= 4)
        assertEquals(
            "oneShotDialogSource 调用参数不完整（key、形状或底色缺失会让锚点与稳态不一致）：" +
                problems.sorted(),
            emptyList<String>(),
            problems.sorted(),
        )
    }

    @Test
    fun everyEntryTransitionIsEitherOneShotOrExplicitBase() {
        val root = sourceRoot()
        val main = File(root, "ui/MainActivity.kt").readText()
        val entries = parseEntries(main)
        val entriesWithTransition = entries.filterValues { it.hasTransition }
        assertTrue("expected some entries to opt into transitions", entriesWithTransition.isNotEmpty())
        val allUseShared = entriesWithTransition.values.all { it.headerUsesOneShotTransition }
        assertTrue("entry 的 transition 参数应统一走 oneShotTransition（或其 null 回落）", allUseShared)
    }

    @Test
    fun oneShotIsSelectedOnlyByTheThirdTransitionStyle() {
        val root = sourceRoot()
        val styleSource = File(root, "ui/util/NavTransitionStyle.kt").readText()
        assertTrue("MIUIX 的值必须保持为稳定的 0", styleSource.contains("MIUIX(0)"))
        assertTrue("AOSP 的值必须保持为稳定的 1", styleSource.contains("AOSP(1)"))
        assertTrue("一镜到底必须是第三项 ONE_SHOT(2)", styleSource.contains("ONE_SHOT(2)"))
        assertTrue(
            "NavTransitionStyle 必须提供三项合法值",
            Regex("""entries\.firstOrNull \{ it\.value == value \} \?: MIUIX""")
                .containsMatchIn(styleSource),
        )

        val main = File(root, "ui/MainActivity.kt").readText()
        assertTrue(
            "一镜到底必须由转场风格 ONE_SHOT 单独决定",
            Regex("""val isOneShot = transitionStyle == NavTransitionStyle\.ONE_SHOT""").containsMatchIn(main),
        )
        assertTrue(
            "一镜到底只在不透明页面上启用，自定义背景退回 MIUIX",
            Regex("""val oneShotActive = isOneShot && !backgroundActive""").containsMatchIn(main),
        )
        assertTrue(
            "LocalOneShotTransitionEnabled 必须由 oneShotActive 注入",
            Regex("""CompositionLocalProvider\(LocalOneShotTransitionEnabled provides oneShotActive\)""")
                .containsMatchIn(main),
        )

        val miuixUi = File(root, "ui/screen/colorpalette/ColorPaletteScreenMiuix.kt").readText()
        val materialUi = File(root, "ui/screen/colorpalette/ColorPaletteScreenMaterial.kt").readText()
        for ((label, ui) in listOf("MIUIX 设置页" to miuixUi, "Material 设置页" to materialUi)) {
            assertTrue(
                "$label 转场风格下拉必须包含三项",
                ui.contains("settings_transition_style_miuix") &&
                    ui.contains("settings_transition_style_aosp") &&
                    ui.contains("settings_transition_style_one_shot"),
            )
            val miuixIndex = ui.indexOf("settings_transition_style_miuix")
            val aospIndex = ui.indexOf("settings_transition_style_aosp")
            val oneShotIndex = ui.indexOf("settings_transition_style_one_shot")
            assertTrue(
                "$label 下拉顺序必须与枚举一致：MIUIX -> AOSP -> ONE_SHOT",
                miuixIndex >= 0 && miuixIndex < aospIndex && aospIndex < oneShotIndex,
            )
            assertFalse("$label 不应再保留独立一镜到底开关", ui.contains("settings_one_shot_transition"))
            assertFalse("$label 不应再保留 onSetOneShotTransition", ui.contains("onSetOneShotTransition"))
        }

        val valuesStrings = File(resRoot(root), "values/strings.xml").canonicalFile
        assertTrue("英文资源缺少第三项文案", valuesStrings.readText().contains("settings_transition_style_one_shot"))
        val zhStrings = File(resRoot(root), "values-zh-rCN/strings.xml").canonicalFile
        assertTrue("中文资源缺少一镜到底选项文案", zhStrings.readText().contains("name=\"settings_transition_style_one_shot\">一镜到底<"))
    }

    @Test
    fun navTransitionStyleFromValueLocksRuntimeEnumMappingAndInvalidFallback() {
        assertEquals(NavTransitionStyle.MIUIX, NavTransitionStyle.fromValue(0))
        assertEquals(NavTransitionStyle.AOSP, NavTransitionStyle.fromValue(1))
        assertEquals(NavTransitionStyle.ONE_SHOT, NavTransitionStyle.fromValue(2))
        assertEquals(NavTransitionStyle.MIUIX, NavTransitionStyle.fromValue(99))
        assertEquals(NavTransitionStyle.MIUIX, NavTransitionStyle.fromValue(-1))
    }

    @Test
    fun transitionStyleBranchesAreMutuallyExclusiveAndBackgroundFallsBack() {
        val main = File(sourceRoot(), "ui/MainActivity.kt").readText()
        val miuixBranch = Regex("""NavTransitionStyle\.MIUIX\s*->([\s\S]*?)NavTransitionStyle\.AOSP\s*->""")
            .find(main)?.groupValues?.get(1)
        val aospBranch = Regex("""NavTransitionStyle\.AOSP\s*->([\s\S]*?)NavTransitionStyle\.ONE_SHOT\s*->""")
            .find(main)?.groupValues?.get(1)
        val oneShotBranch = Regex("""NavTransitionStyle\.ONE_SHOT\s*->([\s\S]*?)val navBackdropColor""")
            .find(main)?.groupValues?.get(1)

        assertNotNull("MainActivity 必须保留三个互斥的 NavTransitionStyle 分支", miuixBranch)
        assertNotNull("MainActivity 必须保留三个互斥的 NavTransitionStyle 分支", aospBranch)
        assertNotNull("MainActivity 必须保留三个互斥的 NavTransitionStyle 分支", oneShotBranch)
        val miuix = miuixBranch ?: error("missing MIUIX branch")
        val aosp = aospBranch ?: error("missing AOSP branch")
        val oneShot = oneShotBranch ?: error("missing ONE_SHOT branch")

        assertTrue("MIUIX 分支必须保留基础转场", miuix.contains("MiuixDefaultKeepCovered"))
        assertFalse("MIUIX 分支不能混入 oneShotTransition", miuix.contains("oneShotTransition"))
        assertTrue("AOSP 分支必须保留基础转场", aosp.contains("AospTransition"))
        assertFalse("AOSP 分支不能混入 oneShotTransition", aosp.contains("oneShotTransition"))

        assertTrue(
            "ONE_SHOT 分支必须先处理自定义背景：退回 BackgroundNavTransition",
            Regex("""if \(backgroundActive\)\s*\{\s*BackgroundNavTransition\s*\}""")
                .containsMatchIn(oneShot),
        )
        assertTrue(
            "ONE_SHOT 非自定义背景必须走 Expansion，并保留首帧兜底",
            oneShot.contains("oneShotTransition ?: MiuixDefaultKeepCovered"),
        )
    }

    @Test
    fun staleSwitchReferencesAreGoneFromMainSourcesAndResources() {
        val mainRoot = appMainRoot(sourceRoot())
        assertTrue("app main root not found at $mainRoot", mainRoot.isDirectory)
        val staleTokens = listOf(
            "enableOneShotTransition",
            "settings_one_shot_transition",
            "onSetOneShotTransition",
            "enable_one_shot_transition",
        )
        val legacyKeyOwner = "java/com/sukisu/ultra/data/repository/NavTransitionPrefs.kt"
        val findings = mainRoot.walkTopDown()
            .filter { it.isFile && it.extension in setOf("kt", "java", "xml") }
            .filter { file ->
                val text = file.readText()
                val relative = file.relativeTo(mainRoot).invariantSeparatorsPath
                staleTokens.any { token ->
                    if (token == "enable_one_shot_transition" && relative == legacyKeyOwner) {
                        false
                    } else {
                        text.contains(token)
                    }
                }
            }
            .map { it.relativeTo(mainRoot).invariantSeparatorsPath }
            .sorted()
            .toList()
        assertEquals(
            "旧独立开关的代码/资源引用必须在 src/main 全目录清干净（旧 prefs key 仅允许留在 NavTransitionPrefs.kt）：" +
                findings,
            emptyList<String>(),
            findings,
        )
    }

    @Test
    fun predictiveBackChangesGoThroughUnifiedEntryPoint() {
        val root = sourceRoot()
        val applicationFile = applicationSourceFile(root)
        val directAssignments = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { it.name != "PredictiveBackSettings.kt" && it.name != "SettingsRepositoryImpl.kt" }
            .filter { file ->
                Regex("""\.enablePredictiveBack\s*=(?!=)""")
                    .containsMatchIn(file.readText())
            }
            .map { it.relativeTo(root).invariantSeparatorsPath }
            .sorted()
            .toList()
        assertEquals(
            "enablePredictiveBack 必须在 PredictiveBackSettings 里统一写 repo，不允许散落直接赋值：" + directAssignments,
            emptyList<String>(),
            directAssignments,
        )
        val directBackFlagCalls = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it != applicationFile }
            .filter { Regex("""setEnableOnBackInvokedCallback\s*\(""").containsMatchIn(it.readText()) }
            .map { it.relativeTo(root).invariantSeparatorsPath }
            .sorted()
            .toList()
        assertEquals(
            "底层 setEnableOnBackInvokedCallback 只能由 Application 封装，其它入口必须走 PredictiveBackSettings：" +
                directBackFlagCalls,
            emptyList<String>(),
            directBackFlagCalls,
        )
        val directRecreateCalls = root.walkTopDown()
            .filter {
                it.isFile && it.extension == "kt" &&
                    it != applicationFile && it.name != "PredictiveBackSettings.kt"
            }
            .filter { Regex("""recreateCurrentActivity\s*\(""").containsMatchIn(it.readText()) }
            .map { it.relativeTo(root).invariantSeparatorsPath }
            .sorted()
            .toList()
        assertEquals(
            "recreateCurrentActivity 只能由统一入口 PredictiveBackSettings 调用：" + directRecreateCalls,
            emptyList<String>(),
            directRecreateCalls,
        )
        val requiredCallers = listOf(
            "ai/host/AiSettingsController.kt" to "PredictiveBackSettings.apply(repo, value)",
            "ai/host/AiThemeController.kt" to "PredictiveBackSettings.apply(repo, enabled)",
            "ui/util/AdaptiveTheme.kt" to "PredictiveBackSettings.apply(repo, it)",
            "ui/viewmodel/SettingsViewModel.kt" to "PredictiveBackSettings.apply(repo, enabled)",
        )
        for ((path, needle) in requiredCallers) {
            assertTrue(
                "$path 必须通过 PredictiveBackSettings 统一入口修改预测性返回",
                File(root, path).readText().contains(needle),
            )
        }
        val colorPaletteScreen = File(root, "ui/screen/colorpalette/ColorPaletteScreen.kt").readText()
        assertFalse(
            "ColorPaletteScreen 不应再直接调用底层 setEnableOnBackInvokedCallback/recreate",
            colorPaletteScreen.contains("setEnableOnBackInvokedCallback") ||
                colorPaletteScreen.contains(".recreate()"),
        )
        val predictiveBackSettings = File(root, "ui/util/PredictiveBackSettings.kt").readText()
        assertTrue(
            "Android 14 以下不应因预测性返回开关重建 Activity",
            predictiveBackSettings.contains("Build.VERSION_CODES.UPSIDE_DOWN_CAKE"),
        )
        val application = applicationFile.readText()
        assertTrue(
            "后台改预测性返回开关后应等回到前台补一次 recreate",
            application.contains("pendingRecreateOnResume") &&
                application.contains("onActivityPaused"),
        )
    }

    @Test
    fun oneShotEnterEffectsAreNotRestartedByLayoutGeometryChanges() {
        val root = sourceRoot()
        val cardDialog = File(root, "ui/util/OneShotCardDialog.kt").readText()
        assertTrue(
            "卡片弹窗的进入动画只能依赖是否有目标 bounds，不能依赖 Rect 本身（布局更新会取消动画）",
            cardDialog.contains("LaunchedEffect(controller, targetBounds != null)"),
        )
        assertFalse(
            "卡片弹窗不能再以 targetBounds Rect 作为 LaunchedEffect key",
            Regex("""LaunchedEffect\(controller,\s*targetBounds\)""").containsMatchIn(cardDialog),
        )
        assertTrue(
            "卡片弹窗 playEnter 必须走可恢复守卫，取消后仍能重新接上动画",
            cardDialog.contains("oneShotShouldRunEnter(dismissing, closed, origin != null, started, progress.value)"),
        )

        val imageOneShot = File(root, "ai/AiImageOneShot.kt").readText()
        assertTrue(
            "看图进入动画只能依赖 readyToEnter，不能随 containerSize 变化反复重启",
            imageOneShot.contains("LaunchedEffect(controller, readyToEnter)"),
        )
        assertFalse(
            "看图进入动画不能再以 containerSize 作为 LaunchedEffect key",
            Regex("""LaunchedEffect\(controller,\s*containerSize\)""").containsMatchIn(imageOneShot),
        )
        assertTrue(
            "看图 playEnter 必须走可恢复守卫，取消后仍能重新接上动画",
            imageOneShot.contains("aiImageShouldRunEnter(dismissing, closed, origin != null, started, progress.value)"),
        )
    }

    @Test
    fun helpAskAiCardsBindUniqueOneShotSourcesInBothThemes() {
        val root = sourceRoot()
        val source = File(root, "ui/screen/help/AppHelpScreen.kt").readText()
        val callRegex = Regex("""\boneShotSource\s*\(""")
        val calls = callRegex.findAll(source).map { match -> balancedArgs(source, match.range.last) }.toList()
        for (key in listOf("help-ask-ai-card-miuix", "help-ask-ai-card-material")) {
            val args = calls.singleOrNull { it.contains("\"$key\"") }
            assertNotNull("帮助页问 AI 卡片缺少稳定的 oneShotSource sourceKey：$key", args)
            val text = args ?: continue
            assertTrue("$key 必须绑定到 Route.AiAssistant", Regex("""\broute\s*=\s*Route\.AiAssistant\b""").containsMatchIn(text))
            assertTrue("$key 必须使用卡片真实形状 shape", Regex("""\bshape\s*=\s*shape\b""").containsMatchIn(text))
            assertTrue("$key 必须显式提供卡片底色", Regex("""\bcontainerColor\s*=\s*ambientAiCardOneShotContainerColor\(\)""").containsMatchIn(text))
        }
    }

    @Test
    fun oneShotModifiersShortCircuitWhenStyleIsNotOneShot() {
        val root = sourceRoot()
        val transitionSource = File(root, "ui/util/OneShotTransition.kt").readText()
        assertTrue(
            "oneShotSource 必须读取 LocalOneShotTransitionEnabled 短路",
            Regex("""fun Modifier\.oneShotSource[\s\S]*?LocalOneShotTransitionEnabled\.current""")
                .containsMatchIn(transitionSource),
        )
        assertTrue(
            "listItemOneShotSource 必须读取 LocalOneShotTransitionEnabled 短路",
            Regex("""fun Modifier\.listItemOneShotSource[\s\S]*?LocalOneShotTransitionEnabled\.current""")
                .containsMatchIn(transitionSource),
        )
        val dialogSource = File(root, "ui/util/OneShotCardDialog.kt").readText()
        assertTrue(
            "oneShotDialogSource 必须读取 LocalOneShotTransitionEnabled 短路",
            Regex("""fun Modifier\.oneShotDialogSource\([\s\S]*?if \(!LocalOneShotTransitionEnabled\.current\) return this""")
                .containsMatchIn(dialogSource),
        )
        val imageSource = File(root, "ai/AiImageOneShot.kt").readText()
        assertTrue(
            "RegisterAiImageOneShot 必须在禁用一镜到底时短路并清理锚点",
            Regex("""fun RegisterAiImageOneShot\([\s\S]*?LocalOneShotTransitionEnabled\.current""")
                .containsMatchIn(imageSource),
        )
        assertTrue(
            "onAiImageBoundsChanged 必须在禁用一镜到底时不挂位置监听",
            Regex("""fun Modifier\.onAiImageBoundsChanged\([\s\S]*?LocalOneShotTransitionEnabled\.current""")
                .containsMatchIn(imageSource),
        )
        assertTrue(
            "RegisterOneShotCardOrigin 也应自带禁用守卫并清理残留锚点",
            Regex("""fun RegisterOneShotCardOrigin\([\s\S]*?LocalOneShotTransitionEnabled\.current""")
                .containsMatchIn(dialogSource),
        )
        assertFalse(
            "旧的重复实现 DisableOneShotDialogDimBehind 应已合并到 DisableDialogDimBehind",
            transitionSource.contains("DisableOneShotDialogDimBehind"),
        )
    }
}