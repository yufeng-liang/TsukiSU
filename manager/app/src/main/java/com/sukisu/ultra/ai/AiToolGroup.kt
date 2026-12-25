package com.sukisu.ultra.ai

import android.net.Uri
import com.sukisu.ultra.ai.api.AiNavigationTarget
import kotlinx.serialization.json.JsonObject

/**
 * 一次工具调用的运行时上下文。
 *
 * 以前这些参数是 [AiTools.execute] 的 10 个位置参数，每加一个能力就要在
 * 签名、转发、单测三处跟着改；现在统一装进这个对象，工具组按需读取。
 */
internal class AiToolContext(
    val call: AiToolCall,
    val args: JsonObject,
    val config: AiConfig,
    val host: com.sukisu.ultra.ai.api.AiHost,
    /** 用户是否已在本次请求里单独授予 root。 */
    val rootGranted: Boolean,
    /** 把「正在做什么」贴到执行卡片上。 */
    val onProgress: (String) -> Unit,
    /** 生成一个跳转按钮（只创建按钮，必须用户点）。 */
    val onNavigation: (AiNavigationTarget, String) -> Unit,
    /** 把图片放进对话。 */
    val onImage: (String) -> Unit,
    /** 让宿主弹文件选择器。 */
    val onPickFile: suspend (AiFilePickerMode, String, String) -> Uri?,
    /** 向用户提一个结构化问题。 */
    val ask: suspend (AiUserQuestion) -> String?,
    /** 配置被工具改了之后通知宿主刷新。 */
    val onConfigChanged: () -> Unit,
    /** 弹确认卡；返回用户是否批准。 */
    val approve: suspend (AiApprovalRequest) -> Boolean,
    /** 当前会话选择的 MCP 服务；null 表示默认全选全局启用的服务。 */
    val sessionMcpServerIds: Set<String>? = null,
    /** 记下刷入任务 id，让工具卡能订阅宿主侧的刷入进度。 */
    val onFlash: (String) -> Unit = {},
) {
    /** 工具名。 */
    val name: String get() = call.name

    // ------------------------------------------------------------ 权限

    /** 能力开关没开就抛 [AiPermissionRequiredException]，宿主会就地渲染成权限卡片。 */
    fun requireCapability(capability: AiCapability) {
        val spec = AiCapabilityRegistry.of(capability)
        if (!spec.read(config)) throw AiPermissionRequiredException(capability)
    }

    /** 需要 root 的工具统一走这里：本次请求单独授权也算数。 */
    fun requireRoot() {
        // 走登记表而不是直接读字段：ROOT 的读口径将来若加条件，这里自动跟上。
        if (!rootGranted) requireCapability(AiCapability.ROOT)
    }

    // ------------------------------------------------------------ 确认卡

    /**
     * 弹确认卡。
     *
     * [force] = true 表示「这条工具承诺每次都问」，即使用户关掉了逐次确认也照弹；
     * 写操作一律 force，避免用户关掉全局确认后 AI 静默改设备。
     */
    suspend fun confirm(
        title: String,
        detail: String,
        // force 必须显式传入：与 AiTools 私有确认帮助函数同一口径，避免写操作漏传后被免确认短路。
        force: Boolean,
        allowRemember: Boolean = true,
        scope: String = "",
    ): Boolean = (!config.requireConfirmation && !force) ||
        approve(AiApprovalRequest(name, title, detail, allowRemember, scope))

    /** 用户拒绝时回给模型的标准话术。 */
    fun denied(): String = AI_DENIED_MESSAGE
}

/**
 * 一组同域工具。
 *
 * 拆成工具组的目的不是「文件小一点」，而是让「新增一个域」变成一次自包含的改动：
 * 写一个 object 实现本接口、在 [AiToolGroups.all] 里登记一行，specs 与 execute 就自动生效，
 * 不用再往 2700 行的 when 里塞分支。
 *
 * 约定：
 * - [tools] 只是声明，不做权限过滤（[AiTools.specsFor] 的历史语义是「全部广告给模型」，
 *   AiPermissionsTest.newToolsAreAdvertisedRegardlessOfWriteScopes 钉住了这一点）；
 * - 权限与 root 由 [run] 自己按需调用 [AiToolContext.requireCapability] / [AiToolContext.requireRoot]，
 *   顺序保持「先能力、后 root」，与历史行为一致；
 * - 返回的字符串直接回给模型，中文/英文口径沿用各域现有文案。
 */
internal interface AiToolGroup {
    /** 本组提供的工具声明。 */
    val tools: List<AiToolSpec>

    /** 本组负责的工具名。 */
    val names: Set<String> get() = tools.map { it.name }.toSet()

    /** 执行一条本组工具。 */
    suspend fun run(context: AiToolContext): String
}

/**
 * 工具组清单。[AiTools.specsFor] 与 [AiTools.execute] 都从这里派生。
 *
 * 顺序即 specs 顺序：保持稳定，避免模型看到的工具顺序每次构建都变。
 */
internal object AiToolGroups {

    private val groups: List<AiToolGroup> = listOf(
        BackupToolGroup,
        PackageRenameToolGroup,
        ModuleOpsToolGroup,
        KmodToolGroup,
        ProxyToolGroup,
        MaintenanceToolGroup,
        SettingsToolGroup,
        ThemeStoreToolGroup,
        // 模块刷入是异步长任务：工具只阻塞到任务收尾，进度由卡片订阅宿主侧状态。
        ModuleFlashToolGroup,
        // 助手自身接入配置的只读元数据：不联网、不写、不弹确认卡。
        McpToolGroup,
        // 应用使用帮助只读资产：全局可查，不需要能力开关。
        HelpToolGroup,
    )

    val all: List<AiToolGroup> = groups

    private val byName: Map<String, AiToolGroup> = buildMap {
        groups.forEach { group ->
            group.names.forEach { name ->
                val previous = put(name, group)
                // 同名工具被两组登记时，后登记的会静默盖掉前一个，前者变成死代码且没人发现。
                require(previous == null || previous === group) {
                    "the tool name " + name + " is registered by two tool groups; rename or drop one of them"
                }
            }
        }
    }

    /** 按工具名找到所属工具组；没登记的返回 null，由 [AiTools.execute] 回落旧分支。 */
    fun groupOf(name: String): AiToolGroup? = byName[name]
}
