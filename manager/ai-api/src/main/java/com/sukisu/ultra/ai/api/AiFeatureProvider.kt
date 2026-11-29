package com.sukisu.ultra.ai.api

import androidx.compose.runtime.Composable

/**
 * Entry points implemented by the optional AI library.
 *
 * Methods return composable lambdas instead of declaring abstract composable
 * functions so this module stays a plain, stable API surface.
 */
interface AiFeatureProvider {
    fun install(host: AiHost)

    fun chatScreen(
        onClose: () -> Unit,
        onOpenSettings: () -> Unit,
        onNavigate: (AiNavigationTarget) -> Unit,
        miuix: Boolean = false,
    ): @Composable () -> Unit

    /**
     * 助手设置页。[onOpenMcpServerDetail] 是宿主注入的导航动作：MCP 详情页已经是
     * 宿主导航里的一层路由，设置页只负责把「要打开哪个服务器」抛回去，自己不导航。
     */
    fun settingsScreen(
        onBack: () -> Unit,
        onOpenMcpServerDetail: (String) -> Unit = {},
        miuix: Boolean = false,
    ): @Composable () -> Unit

    /** MCP 服务器详情页：由宿主路由承载，转场与助手设置页完全一致。 */
    fun mcpServerDetailScreen(
        serverId: String,
        onBack: () -> Unit,
        miuix: Boolean = false,
    ): @Composable () -> Unit

    fun homeCard(onOpenChat: () -> Unit): @Composable () -> Unit

    /** Miuix 主题下的首页入口卡片；宿主页面本身就在 MiuixTheme 里。 */
    fun homeCardMiuix(onOpenChat: () -> Unit): @Composable () -> Unit
}

/**
 * Runtime lookup for the optional AI library.
 *
 * The implementation class is loaded by name, so the host never has a compile
 * dependency on the AAR. When the AAR is not bundled, [isAvailable] is false and
 * every entry point is a no-op.
 */
object AiFeatureBridge {

    private const val PROVIDER_CLASS = "com.sukisu.ultra.ai.AiFeatureProviderImpl"

    private val provider: AiFeatureProvider? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        runCatching {
            val type = Class.forName(PROVIDER_CLASS)
            type.getDeclaredConstructor().newInstance() as AiFeatureProvider
        }.getOrNull()
    }

    val isAvailable: Boolean get() = provider != null

    fun install(host: AiHost) {
        provider?.install(host)
    }

    @Composable
    fun ChatScreen(
        onClose: () -> Unit,
        onOpenSettings: () -> Unit,
        onNavigate: (AiNavigationTarget) -> Unit,
        miuix: Boolean = false,
    ) {
        provider?.chatScreen(onClose, onOpenSettings, onNavigate, miuix)?.invoke()
    }

    @Composable
    fun SettingsScreen(
        onBack: () -> Unit,
        onOpenMcpServerDetail: (String) -> Unit = {},
        miuix: Boolean = false,
    ) {
        provider?.settingsScreen(onBack, onOpenMcpServerDetail, miuix)?.invoke()
    }

    @Composable
    fun McpServerDetailScreen(
        serverId: String,
        onBack: () -> Unit,
        miuix: Boolean = false,
    ) {
        provider?.mcpServerDetailScreen(serverId, onBack, miuix)?.invoke()
    }

    @Composable
    fun HomeCard(onOpenChat: () -> Unit) {
        provider?.homeCard(onOpenChat)?.invoke()
    }

    @Composable
    fun HomeCardMiuix(onOpenChat: () -> Unit) {
        provider?.homeCardMiuix(onOpenChat)?.invoke()
    }
}
