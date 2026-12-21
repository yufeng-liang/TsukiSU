package com.sukisu.ultra.ai.local.tools

import com.sukisu.ultra.ai.local.CoolapkCaptchaHub
import com.sukisu.ultra.ai.local.CoolapkCaptchaStore
import com.sukisu.ultra.ai.local.CoolapkCredentialsStore
import com.sukisu.ultra.ai.local.CoolapkHttpClient
import com.sukisu.ultra.ai.local.CoolapkRuntime
import com.sukisu.ultra.ai.local.LocalMcpTool
import com.sukisu.ultra.ai.local.LocalMcpToolResult
import com.sukisu.ultra.ai.local.crypto.BlobSource
import com.sukisu.ultra.ai.local.crypto.BlobStatus
import com.sukisu.ultra.ai.local.crypto.CoolapkAuth
import com.sukisu.ultra.ai.local.crypto.DeviceCode
import com.sukisu.ultra.ai.local.crypto.LibauthBlob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import java.net.InetSocketAddress
import java.net.Socket

// 运维类 2 个工具：coolapk_captcha（查询/发起人机验证）与 coolapk_doctor（逐项自检）。
// 与业务工具分开一个文件：这两件事都不碰帖子数据，只解释「为什么现在用不了」。

/** 网络连通性探测的目标与超时：只做 TCP 连接，不发请求，避免自检本身触发风控 */
private const val PROBE_HOST = "api.coolapk.com"
private const val PROBE_PORT = 443
private const val PROBE_TIMEOUT_MILLIS = 5_000

/**
 * 人机验证的显式入口。
 *
 * 正常链路上网络层命中挑战会自己弹窗（见 CoolapkHttpClient.verifyCaptcha）；
 * 这个工具用于两种情况：验证窗口因为超时/切页被打断后的补验，以及模型想知道「现在到底卡在哪」。
 */
internal class CoolapkCaptchaTool(private val client: CoolapkHttpClient) : LocalMcpTool {

    override val name: String = "coolapk_captcha"

    override val description: String =
        "查询或发起酷安人机验证。action=status 只看当前状态（有没有待验证的挑战、凭证还在不在）；" +
            "action=start 会弹出验证窗口并等待结果，通过后原请求可以重试。"

    override val inputSchemaJson: String = """
        {"type":"object","properties":{"action":{"type":"string","enum":["status","start"],
        "description":"status 只查询；start 弹出验证窗口并等待用户完成"}},"required":[]}
    """.trimIndent()

    override suspend fun call(arguments: JsonObject): LocalMcpToolResult = guarded {
        val action = CoolapkArgs.str(arguments, "action", "").lowercase().ifEmpty { "status" }
        when (action) {
            "status" -> status()
            "start" -> start()
            else -> LocalMcpToolResult.fail("未知 action：" + action + "（只支持 status 与 start）")
        }
    }

    private suspend fun status(): LocalMcpToolResult = withContext(Dispatchers.IO) {
        val context = CoolapkRuntime.requireContext()
        val credentials = CoolapkCredentialsStore.resolve(context)
        // 身份键必须跟请求端同一套算法：设备码口径与请求端一致（手动码优先），取不到时返回空串；
        // 这里若拿空串去拼，只会去查一个永远不存在的文件，报出「无凭证」的假结论
        val device = client.deviceCodeFor(credentials, context)
        val key = if (device.isEmpty()) null else CoolapkCaptchaStore.identityKey(credentials, device)
        val credential = key?.let { CoolapkCaptchaStore.load(context, it) }
        val challenge = client.lastCaptchaChallenge
        val sb = StringBuilder()
        sb.append("酷安人机验证状态\n")
        sb.append("待验证挑战：")
        sb.append(
            if (challenge == null) {
                "无（还没遇到易盾要求，或进程重启后尚未触发）"
            } else {
                "有（captchaId 前缀 " + challenge.idPrefix + "）"
            },
        ).append('\n')
        sb.append("验证凭证：")
        sb.append(
            when {
                key == null -> "无法判断（设备码不可用，请求端同样发不出请求，先修设备码）"
                credential == null -> "无（命中验证码时会自动弹窗，或调用 action=start）"
                else -> "已保存（回传方式 " + if (credential.field.isEmpty()) "validate Cookie" else "查询参数 " + credential.field + "）"
            },
        ).append('\n')
        sb.append("验证窗口：")
        sb.append(if (CoolapkCaptchaHub.canPrompt()) "可用（聊天界面已挂载）" else "不可用（当前没有聊天界面，只能在聊天里验证）")
        LocalMcpToolResult(sb.toString())
    }

    private suspend fun start(): LocalMcpToolResult = withContext(Dispatchers.IO) {
        val challenge = client.lastCaptchaChallenge
            ?: return@withContext LocalMcpToolResult.fail(
                "当前没有待验证的挑战：先正常调用一次业务工具，命中验证码后再来验证。",
            )
        if (!CoolapkCaptchaHub.canPrompt()) {
            return@withContext LocalMcpToolResult.fail(
                "当前没有可用的验证界面：请让用户在聊天界面里触发（后台任务无法完成人机验证）。",
            )
        }
        val context = CoolapkRuntime.requireContext()
        val credentials = CoolapkCredentialsStore.resolve(context)
        val device = client.deviceCodeFor(credentials, context)
        if (device.isEmpty()) {
            // 空串会算出一个请求端永远读不到的身份键：凭证会被写进一个死文件，
            // 用户以为验过了，下一次请求还是从头挑战一遍
            return@withContext LocalMcpToolResult.fail(
                "设备码不可用，验证凭证无处可存：先到「设置 - AI 助手 - 酷安」点「一键就绪」或手动填写设备码。",
            )
        }
        val key = CoolapkCaptchaStore.identityKey(credentials, device)
        // 旧凭证先删：服务端这次仍要挑战，说明上一份已经被拒了
        CoolapkCaptchaStore.clear(context, key)
        val verified = CoolapkCaptchaHub.request(context, key, challenge)
        if (verified) {
            // 验过了：挑战作废，别让下一轮请求拿着过期 id 再弹一次窗；
            // 同时清掉所有端点的验证码冷却，避免验完仍被各自冷却拦住
            client.clearCaptchaChallenge()
            client.clearCaptchaCooldowns()
            LocalMcpToolResult.of("验证已通过，凭证已保存；现在可以重试刚才失败的请求（端点冷却会自动解除）。")
        } else {
            LocalMcpToolResult.fail(
                "验证未完成（用户取消或超时）。可以再调一次 coolapk_captcha 的 start；" +
                    "端点冷却结束后重试原请求也会重新弹窗。",
            )
        }
    }
}

/**
 * 逐项自检。
 *
 * 与描述型排错分开：这里每一条都能给出「通过 / 不可用 / 未触发」的确定结论，
 * 且只做本地读取与一次 TCP 连接，不发业务请求 —— 自检不该把用户又推进风控里。
 */
internal class CoolapkDoctorTool(private val client: CoolapkHttpClient) : LocalMcpTool {

    override val name: String = "coolapk_doctor"

    override val description: String =
        "酷安工具自检：签名材料来源、设备码、登录态、网络连通性、验证码状态逐项给出结论，" +
            "不发送任何业务请求（只在本地读配置并做一次 TCP 连接），适合报错后排查。"

    override val inputSchemaJson: String = """
        {"type":"object","properties":{},"required":[]}
    """.trimIndent()

    override suspend fun call(arguments: JsonObject): LocalMcpToolResult = guarded {
        val context = CoolapkRuntime.requireContext()
        val lines = ArrayList<String>()
        val problems = ArrayList<String>()
        lines.add("酷安工具自检")

        // 1) 签名材料 + 令牌试算：blob 能不能切出片段、bcrypt 能不能算完，是最容易坏的一环
        // 先真正走一次加载（内存 → 落盘缓存 → 本机酷安 APK → 内置兜底）。
        // 不预加载的话 status() 只会报「随包内置」，含义其实是「还没试过提取」，
        // 很容易被读成「提取坏了，只能用内置的」。
        val warmUp = runCatching {
            withContext(Dispatchers.IO) { LibauthBlob.load(context) }
        }
        val blob = runCatching { LibauthBlob.status(context) }
            .getOrNull() ?: BlobStatus(BlobSource.NONE, 0)
        when (blob.source) {
            BlobSource.EXTRACTED -> lines.add("1. 签名材料：已从本机酷安 APK 提取（" + blob.size + " 字节）")
            BlobSource.BUNDLED -> {
                lines.add("1. 签名材料：随包内置（" + blob.size + " 字节，无需 root，功能正常）")
                val why = LibauthBlob.lastExtractError
                if (!why.isNullOrBlank()) {
                    lines.add("   本机提取不可用，已改用内置副本：" + CoolapkFormat.truncate(why, 120).first)
                }
            }
            BlobSource.NONE -> {
                lines.add("1. 签名材料：不可用")
                problems.add("签名材料缺失：内置数据损坏或安装包不完整，重装一次完整包")
            }
        }

        val credentials = runCatching { CoolapkCredentialsStore.resolve(context) }.getOrNull()
        val device = runCatching { CoolapkRuntime.deviceCodeOrThrow(context) }.getOrNull().orEmpty()
        if (blob.ready && device.isNotEmpty()) {
            val trial = runCatching {
                withContext(Dispatchers.Default) {
                    // 用刚才预加载到内存的同一份数据，不重复解包
                    val blobBytes = warmUp.getOrElse { LibauthBlob.load(context) }
                    CoolapkAuth.generateTokenV3(device, blobProvider = { blobBytes }).first
                }
            }
            trial
                .onSuccess { token -> lines.add("   令牌试算：成功（v3，长度 " + token.length + "）") }
                .onFailure { error ->
                    lines.add("   令牌试算：失败（" + error.javaClass.simpleName + "）")
                    problems.add("令牌算不出来：设备码与签名材料对不上，先换设备码；仍不行就重装完整安装包")
                }
        } else {
            lines.add("   令牌试算：跳过（缺签名材料或设备码）")
        }

        // 2) 设备身份：手动配置还是从本机酷安读出来，只看来源不打印完整值
        if (device.isEmpty()) {
            lines.add("2. 设备身份：不可用")
            problems.add("设备码缺失：到「设置 - AI 助手 - 酷安」点「一键就绪」或手动填写")
        } else {
            val manual = credentials?.deviceCode?.trim().orEmpty().isNotEmpty()
            val decoded = runCatching { DeviceCode.decode(device) }.getOrNull().orEmpty()
            val shuzlm = decoded.substringBefore(';').trim()
            val source = if (manual) "手动配置" else "本机生成"
            val duo = if (shuzlm.startsWith("DU")) "，含数盟设备号 " + CoolapkFormat.maskSecret(shuzlm) else "，未解出数盟设备号"
            lines.add("2. 设备身份：" + source + "（长度 " + device.length + duo + "）")
            if (!shuzlm.startsWith("DU")) {
                problems.add("设备码不像真机身份：风控更容易找上门，建议改用本机酷安里的设备码")
            }
        }

        // 3) 登录态：本地看起来登录了，不代表服务端认；这里只报本地事实
        if (credentials == null) {
            lines.add("3. 登录态：读不到本地凭据（只影响写操作，搜索与看帖仍可用）")
            problems.add("本地凭据读不到：到设置页重新读取或粘贴 Cookie")
        } else if (CoolapkCredentialsStore.isLoggedIn(credentials)) {
            lines.add(
                "3. 登录态：已登录（uid " + CoolapkFormat.maskSecret(credentials.uid) + "，来源 " + sourceLabel(credentials.source) + "）",
            )
            // SESSID 只是网页端会话 Cookie：酷安 16.x 的偏好文件只写 uid + username + token，
            // 请求带三键 Cookie 就是 App 的完整登录态（checkLoginInfo 会直接返回账号资料，读写都能用）。
            // 所以缺 SESSID 是 16.x 的正常形态，不能列进 problems，否则会把「一切正常」误报成「有一项要修」。
            lines.add(
                "   SESSID：" + when (CoolapkCredentialsStore.sessidState(credentials.cookie)) {
                    CoolapkCredentialsStore.SessidState.VALID -> "有效"
                    CoolapkCredentialsStore.SessidState.ABSENT ->
                        "未携带（正常：酷安 16.x 偏好文件不写 SESSID，App 登录态以 uid + token 为准，不影响读写）"
                    CoolapkCredentialsStore.SessidState.INVALID ->
                        "已失效（不影响：登录态以 uid + token 为准，请求会自动改用三键 Cookie）"
                },
            )
        } else {
            lines.add("3. 登录态：未登录（匿名只读：搜索、看帖、看评论可用）")
            problems.add("还没登录：需要写操作时，先在酷安 App 里登录再回设置页读取")
        }

        // 4) 网络：一次 TCP 连接即可判断「是不是网络问题」，不碰业务接口
        val elapsed = probeTcp()
        if (elapsed >= 0) {
            lines.add("4. 网络：" + PROBE_HOST + ":" + PROBE_PORT + " 可连通（" + elapsed + " ms）")
        } else {
            lines.add("4. 网络：" + PROBE_HOST + ":" + PROBE_PORT + " 连不上")
            problems.add("连不上酷安接口域名：先检查网络、代理或分应用联网限制")
        }

        // 5) 验证码：最近的挑战还在不在、凭证有没有、界面能不能弹
        // 设备码取不到时请求端发不出请求，也就没有可读的凭证——照实说，别用空串键误报「无凭证」
        val key = if (credentials != null && device.isNotEmpty()) {
            CoolapkCaptchaStore.identityKey(credentials, device)
        } else {
            ""
        }
        val credential = if (key.isNotEmpty()) {
            runCatching { CoolapkCaptchaStore.load(context, key) }.getOrNull()
        } else {
            null
        }
        val challenge = client.lastCaptchaChallenge
        lines.add(
            "5. 验证码：挑战 " + (challenge?.let { "captchaId 前缀 " + it.idPrefix } ?: "无") +
                "；凭证 " + (credential?.let { "已保存" } ?: if (key.isEmpty()) "无法判断（设备码不可用）" else "无") +
                "；验证窗口 " + (if (CoolapkCaptchaHub.canPrompt()) "可用" else "不可用"),
        )
        if (challenge != null && credential == null && key.isNotEmpty()) {
            problems.add("有挑战但没凭证：让用户在聊天里点「完成验证」（或调用 coolapk_captcha 的 start）")
        }

        // 6) 结论：把最需要先动的那一条顶到前面，避免用户逐条猜
        lines.add("")
        if (problems.isEmpty()) {
            lines.add("结论：本机链路正常；如果业务工具仍然失败，按失败文案里的「下一步」处理。")
        } else {
            lines.add("结论：有 " + problems.size + " 项需要处理，建议按顺序来：")
            for (i in problems.indices) lines.add("  " + (i + 1) + ". " + problems[i])
        }
        LocalMcpToolResult(lines.joinToString("\n"))
    }

    /** 只连 443 判断网络面；成功返回耗时毫秒，失败返回 -1 */
    private suspend fun probeTcp(): Long = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(PROBE_HOST, PROBE_PORT), PROBE_TIMEOUT_MILLIS)
            }
            System.currentTimeMillis() - started
        } catch (e: Exception) {
            -1L
        }
    }
}

/** 统一错误出口：CancellationException 原样抛出，其余转成 failText */
private suspend fun guarded(block: suspend () -> LocalMcpToolResult): LocalMcpToolResult = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    LocalMcpToolResult.fail(CoolapkFormat.failText(e))
}

/** 凭据来源的中文标签，与设置页一致 */
private fun sourceLabel(source: String): String = when (source) {
    "manual" -> "手动填写"
    "app" -> "从酷安 App 读取"
    "none", "" -> "无"
    else -> source
}

/** 脱敏统一走 CoolapkFormat.maskSecret，避免两处口径漂移。 */
