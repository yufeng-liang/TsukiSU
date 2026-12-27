package com.sukisu.ultra.ai.host

import com.sukisu.ultra.ai.AiCapabilityRegistry
import com.sukisu.ultra.ai.AiConfig
import com.sukisu.ultra.ui.navigation3.Route
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Routes.kt 与 AI 助手目录的完整性契约。
 *
 * 为什么要有这条测试：助手能指路的前提是目录里有这个页面。新增页面时忘记登记，
 * 表现是「用户问助手『怎么去 X』，助手答不上来」，这种缺口只靠人眼检查必然漏。
 * 这里把 Routes.kt 的每个路由要么要求出现在目录的 Push 目标里，要么在下面的豁免名单里写明原因。
 *
 * 纯 JVM：只读类元数据与目录数据，不探设备、不读 SharedPreferences。
 */
class AiFeatureCatalogRoutingCompletenessTest {

    /**
     * 目录不指向、也不需要助手直接指路的路由：名字 → 原因。
     * 每条原因必须能独立看懂，否则下一个人不敢删。
     */
    private val exemptRoutes: Map<String, String> = linkedMapOf(
        // —— 由底部 Tab 覆盖：目录里用 ManagerAiTarget.Tab 指路，不走 Route ——
        "Main" to "导航外壳，不是页面；各 Tab 由目录里的 Tab 条目覆盖",
        "Home" to "底部 Tab，home 条目用 Tab(Home) 覆盖",
        "SuperUser" to "底部 Tab，superuser 条目覆盖",
        "Module" to "底部 Tab，modules 条目覆盖",
        "Settings" to "底部 Tab，settings 及其分节条目覆盖",
        // —— 由设置页分节覆盖：页内入口，助手用 Settings 路由 + section 指路 ——
        "ProxySettings" to "代理设置挂在设置页，proxy_settings 条目用 GITHUB_PROXY 分节覆盖",
        "ModuleSettings" to "模块行为设置挂在设置页，module_settings 条目覆盖",
        "Maintenance" to "维护页入口在设置页，maintenance 条目用 MAINTENANCE_ENTRY 分节覆盖",
        "PackageRename" to "包名伪装入口在设置页，package_rename 条目覆盖",
        "RootSecurity" to "root 安全项是设置页 SECURITY 分节，不需要独立路由",
        "SettingsSearch" to "设置页内部搜索路由，用户从设置页顶栏进入，助手不直接指路",
        // —— 需要运行时参数或有副作用的瞬时流程：构造不出可指路的目标状态 ——
        "Flash" to "刷写进行中的瞬时页，需要 FlashIt 运行时对象",
        "KernelFlash" to "内核刷写瞬时页，需要内核 Uri 与槽位参数",
        "ScriptRun" to "脚本执行瞬时页，需要 ScriptRunArg",
        "ExecuteModuleAction" to "模块动作页，需要 moduleId，入口由 modules 条目说明",
        "ModuleUpload" to "模块投稿上传，需要先选 zip 并离开 App",
        // 表单路由由列表页选完 zip（或「从 GitHub 仓库获取」ready）后推入，与列表页共用
        // activity 作用域 ViewModel，表单项只在内存里；助手无法构造这份状态，目录的投稿条目已覆盖入口。
        "ModuleUploadForm" to "模块投稿表单页，需要先选 zip 或完成仓库导入并携带表单状态，助手无法直接构造目标",
        "ModuleUploadHistory" to "模块投稿记录，属于投稿流程的子页，入口在投稿列表顶栏头像且需要账号上下文",
        "BackgroundCrop" to "背景裁剪浮层，需要源图路径，入口在 appearance 分节内",
        "DynamicWallpaper" to "动态壁纸编辑浮层，入口在 appearance 分节内",
        "AppearanceOverlay" to "外观浮层，入口在 appearance 分节内",
        "AdaptiveThemeBuilder" to "自适应主题向导，需要图片或模板输入后才能生成",
        "TemplateEditor" to "模板编辑器，需要模板 id",
        "ThemeStoreAdaptiveUpload" to "主题自适应上传草稿，属于主题商店上传子流程",
        "ThemeStoreSources" to "主题商店来源管理，属于商店内部配置",
        "ThemeAccount" to "主题商店账号登录，会跳出本 App 到外部登录",
        "CommentVerify" to "评论验证流程，需要待验证评论上下文",
        "MyComments" to "我的评论列表，需要账号上下文",
        "McpServerDetail" to "MCP 服务器详情，需要 serverId，且由 ai_settings 覆盖",
        "KpmDetail" to "KPM 模块详情，需要 moduleId，入口由 KPM 列表覆盖",
    )

    /** 全部开关打开的配置：按登记表的写入函数逐项打开，避免手写字段清单。 */
    private fun allEnabled(): AiConfig =
        AiCapabilityRegistry.entries.fold(AiConfig()) { config, spec -> spec.write(config, true) }

    /** Routes.kt 里全部 Route 实现类名。用 Java 反射取嵌套类，避免 kotlin-reflect 依赖。 */
    private fun allRouteNames(): Set<String> =
        Route::class.java.declaredClasses
            .filter { Route::class.java.isAssignableFrom(it) }
            .mapNotNull { it.simpleName }
            .toSet()

    // 1. 每个路由要么被目录指向，要么在豁免名单里写明原因；新增页面漏登记会红在这里。
    @Test
    fun everyRouteIsEitherCataloguedOrExplicitlyExempt() {
        val referenced = AiFeatureCatalog.referencedRouteNames(AiFeatureCatalog.pageEntries(allEnabled()))
        val uncovered = allRouteNames() - referenced - exemptRoutes.keys
        assertEquals(
            "这些路由既没进 AI 助手目录，也没登记豁免原因：" + uncovered.sorted(),
            emptySet<String>(),
            uncovered,
        )
    }

    // 2. 豁免项一旦进了目录就必须从名单里删掉，否则名单会慢慢变成「不敢删的垃圾堆」。
    @Test
    fun exemptRoutesAreNotAlsoCatalogued() {
        val referenced = AiFeatureCatalog.referencedRouteNames(AiFeatureCatalog.pageEntries(allEnabled()))
        val nowCatalogued = exemptRoutes.keys intersect referenced
        assertEquals(
            "这些路由已经进目录，请从豁免名单删除：" + nowCatalogued.sorted(),
            emptySet<String>(),
            nowCatalogued,
        )
    }

    // 3. 豁免名单不许留下已删除的路由名。
    @Test
    fun exemptRoutesStillExist() {
        val stale = exemptRoutes.keys - allRouteNames()
        assertEquals("豁免名单里有 Routes.kt 已不存在的路由：" + stale.sorted(), emptySet<String>(), stale)
    }

    // 4. 每条豁免都必须写原因，防止有人为了过测试往名单里塞名字。
    @Test
    fun everyExemptionHasAReason() {
        val reasonless = exemptRoutes.filterValues { it.isBlank() }.keys
        assertEquals("豁免名单缺少原因：" + reasonless.sorted(), emptySet<String>(), reasonless)
    }
}
