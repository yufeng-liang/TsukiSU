package com.sukisu.ultra.ui.util

import com.sukisu.ultra.ui.navigation3.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
            "NavDisplay 全局转场必须覆盖 ONE_SHOT 分支",
            Regex("""NavTransitionStyle\.ONE_SHOT ->[\s\S]*?oneShotTransition \?: MiuixDefaultKeepCovered""")
                .containsMatchIn(main),
        )
        assertTrue(
            "LocalOneShotTransitionEnabled 必须由 oneShotActive 注入",
            Regex("""CompositionLocalProvider\(LocalOneShotTransitionEnabled provides oneShotActive\)""")
                .containsMatchIn(main),
        )

        val staleSwitchReferences = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { file ->
                val text = file.readText()
                text.contains("enableOneShotTransition") ||
                    text.contains("settings_one_shot_transition") ||
                    text.contains("onSetOneShotTransition")
            }
            .map { it.relativeTo(root).path }
            .sorted()
            .toList()
        assertEquals(
            "旧独立开关的代码引用必须清干净（只保留迁移用的旧 prefs key 字符串）：" + staleSwitchReferences,
            emptyList<String>(),
            staleSwitchReferences,
        )

        val miuixUi = File(root, "ui/screen/colorpalette/ColorPaletteScreenMiuix.kt").readText()
        val materialUi = File(root, "ui/screen/colorpalette/ColorPaletteScreenMaterial.kt").readText()
        assertTrue(
            "MIUIX 设置页转场风格下拉必须包含第三项一镜到底",
            miuixUi.contains("settings_transition_style_one_shot"),
        )
        assertTrue(
            "Material 设置页转场风格下拉必须包含第三项一镜到底",
            materialUi.contains("settings_transition_style_one_shot"),
        )
        assertFalse("MIUIX 设置页不应再保留独立一镜到底开关", miuixUi.contains("settings_one_shot_transition"))
        assertFalse("Material 设置页不应再保留独立一镜到底开关", materialUi.contains("settings_one_shot_transition"))
        assertFalse("Material 设置页不应再保留 onSetOneShotTransition", materialUi.contains("onSetOneShotTransition"))

        val valuesStrings = File(root, "../../../../res/values/strings.xml").canonicalFile
        assertTrue("英文资源缺少第三项文案", valuesStrings.readText().contains("settings_transition_style_one_shot"))
        val zhStrings = File(root, "../../../../res/values-zh-rCN/strings.xml").canonicalFile
        assertTrue("中文资源缺少一镜到底选项文案", zhStrings.readText().contains("name=\"settings_transition_style_one_shot\">一镜到底<"))
        val staleStringResources = File(root, "../../../../res").canonicalFile
            .walkTopDown()
            .filter { it.isFile && it.extension == "xml" }
            .filter { it.readText().contains("settings_one_shot_transition") }
            .map { it.relativeTo(File(root, "../../../../res").canonicalFile).path }
            .sorted()
            .toList()
        assertEquals(
            "旧独立开关文案（含 _summary 变体）应从所有语言资源中移除：" + staleStringResources,
            emptyList<String>(),
            staleStringResources,
        )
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
        assertFalse(
            "旧的重复实现 DisableOneShotDialogDimBehind 应已合并到 DisableDialogDimBehind",
            transitionSource.contains("DisableOneShotDialogDimBehind"),
        )
    }
}