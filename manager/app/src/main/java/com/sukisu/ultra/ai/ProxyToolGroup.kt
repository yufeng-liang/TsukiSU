package com.sukisu.ultra.ai
import com.sukisu.ultra.R

import com.sukisu.ultra.ai.api.AiProxyService

/**
 * GitHub 代理域的四个工具。
 *
 * 代理不碰 root：全部是普通 SharedPreferences 读写，所以这里一个 requireRoot() 都不调。
 * 读写共用 [AiCapability.PROXY] 一个开关——节点列表本身就是配置，能读就等于能看全量
 * 节点与延迟，再单独放行写入没有意义。
 *
 * - proxy_status / proxy_resolve 只读，不弹确认卡；
 * - proxy_set_mode / proxy_refresh 是写操作，一律 force 弹确认卡。
 */
internal object ProxyToolGroup : AiToolGroup {

    private val modes = AiProxyService.MODES

    private const val NO_SERVICE =
        "This manager build does not expose the GitHub proxy. Tell the user to update the manager app."

    override val tools: List<AiToolSpec> = listOf(
        AiToolSpec(
            name = "proxy_status",
            description = "Read the GitHub download proxy state: the current mode (official, auto, pinned), " +
                "the pinned node and whether it still exists, the last node that worked, how many nodes " +
                "exist, and the top ranked nodes with latency and notes. Read-only and shows no " +
                "confirmation card. Call it before changing anything so you know which node ids exist.",
            parameters = AiTools.objectSchema(),
        ),
        AiToolSpec(
            name = "proxy_resolve",
            description = "Resolve one original GitHub URL into the address this app would actually " +
                "request under the current proxy mode, plus the fallback addresses in the order they " +
                "would be tried and why the router picked that order. Read-only and shows no " +
                "confirmation card. Useful to explain why a download is slow or to check that a node " +
                "really is used.",
            parameters = AiTools.objectSchema(
                "url" to AiTools.stringSchema(
                    "The original https GitHub URL, for example a release asset or archive link.",
                ),
                required = listOf("url"),
            ),
        ),
        AiToolSpec(
            name = "proxy_set_mode",
            description = "Switch the GitHub download proxy mode. official always uses the direct " +
                "connection, auto speed-tests the direct connection and every node and uses the " +
                "fastest, pinned always goes through one chosen node. pinned_id is only used and only " +
                "stored when mode is pinned; pass a node id reported by proxy_status. Always shows a " +
                "confirmation card.",
            parameters = AiTools.objectSchema(
                "mode" to AiTools.enumSchema(
                    "Proxy mode to apply. official: direct only. auto: fastest measured channel. " +
                        "pinned: one fixed node.",
                    modes,
                ),
                "pinned_id" to AiTools.stringSchema(
                    "Node id to pin, as reported by proxy_status. Required when mode is pinned; " +
                        "ignored for the other modes.",
                ),
                required = listOf("mode"),
            ),
        ),
        AiToolSpec(
            name = "proxy_refresh",
            description = "Re-download the proxy node list and speed-test every channel again. This " +
                "takes tens of seconds and uses some traffic. Always shows a confirmation card.",
            parameters = AiTools.objectSchema(),
        ),
    )

    override suspend fun run(context: AiToolContext): String = when (context.name) {
        "proxy_status" -> runStatus(context)
        "proxy_resolve" -> runResolve(context)
        "proxy_set_mode" -> runSetMode(context)
        "proxy_refresh" -> runRefresh(context)
        else -> error("ProxyToolGroup does not handle the tool " + context.name)
    }

    // 权限顺序与其它工具组一致：先能力、后服务。反过来会让「宿主没挂载」把权限卡吞掉，
    // 用户看到的是「去更新管理器」而不是「你没开这个开关」。
    private suspend fun runStatus(context: AiToolContext): String {
        context.requireCapability(AiCapability.PROXY)
        val service = context.host.proxy ?: return NO_SERVICE
        return service.status()
    }

    private suspend fun runResolve(context: AiToolContext): String {
        context.requireCapability(AiCapability.PROXY)
        val service = context.host.proxy ?: return NO_SERVICE
        // requiredString 已经保证非空，这里不再重复判空。
        val url = context.args.requiredString("url").trim()
        if (!url.startsWith("https://", ignoreCase = true)) {
            return "Error: url must be an https address."
        }
        return service.resolve(url)
    }

    private suspend fun runSetMode(context: AiToolContext): String {
        context.requireCapability(AiCapability.PROXY)
        val service = context.host.proxy ?: return NO_SERVICE
        val mode = context.args.requiredString("mode").trim().lowercase()
        if (mode !in modes) {
            return "Error: mode must be one of " + modes.joinToString(", ") + "."
        }
        val pinnedId = context.args.string("pinned_id")?.trim()?.takeIf { it.isNotEmpty() }
        if (mode == "pinned" && pinnedId == null) {
            // 固定节点模式没有 id 等于把设置写成一个空指向，下一次下载会静默退化成直连。
            return "Error: mode pinned needs pinned_id. Call proxy_status first to read the node ids."
        }
        val detail = buildList {
            add("mode=" + mode)
            if (pinnedId != null) add("pinned_id=" + pinnedId)
            if (mode != "pinned" && pinnedId != null) {
                add("pinned_id is ignored outside pinned mode and will not be stored")
            }
            add("affects GitHub downloads inside this app only")
        }.joinToString(", ")
        // force = true：工具 spec 承诺「总是弹确认卡」，用户关掉逐次确认也照弹。
        // allowRemember = false：force 只保证进 approve()，真正的短路发生在
        // AiChatViewModel 的 autoApprovedGrants 判断里，不留「记住」才真的每次都问。
        // scope 仍锁到 mode + 固定节点，语义上就是「换一个组合是另一次动作」。
        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_proxy_mode),
            detail = detail,
            force = true,
            allowRemember = false,
            scope = "proxy_set_mode:" + mode + ":" + (pinnedId ?: ""),
        )
        if (!approved) return context.denied()
        return service.setMode(mode, pinnedId)
    }

    private suspend fun runRefresh(context: AiToolContext): String {
        context.requireCapability(AiCapability.PROXY)
        val service = context.host.proxy ?: return NO_SERVICE
        val detail = buildList {
            add("re-downloads the proxy node list from the module repository")
            add("re-runs the first-byte race for the direct connection and every node")
            add("may take tens of seconds and uses some traffic")
            add("the current mode and pinned node are kept")
        }.joinToString(", ")
        // force = true：spec 承诺「总是弹确认卡」。刷新虽然幂等，但它会跑几十秒、
        // 消耗流量，也不留「记住」——理由同上：force 挡不住 autoApprovedGrants 的短路。
        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_proxy_refresh),
            detail = detail,
            force = true,
            allowRemember = false,
            scope = "proxy_refresh:all",
        )
        if (!approved) return context.denied()
        // 这一轮要几十秒，没有进度用户会以为卡死。进度文字贴在执行卡片上给用户看，走字符串资源。
        context.onProgress(aiContext.getString(R.string.ai_proxy_refreshing))
        return service.refresh()
    }
}
