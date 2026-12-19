package com.sukisu.ultra.ai

import java.net.InetAddress
import java.net.URI
import java.net.UnknownHostException
import okhttp3.Dns
import okhttp3.Interceptor

/**
 * 图片下载 URL 守卫（SSRF 收口）。
 *
 * 两套策略：
 * - [Policy.PUBLIC_MARKDOWN]：Markdown 预览 / 分享长图里的网络图，http/https 都放行，
 *   但目标主机必须是公网；环回 / 私网 / 链路本地 / 组播 / 云元数据主机一律拦截，重定向每一跳重新复核。
 * - [Policy.GENERATION]：生图接口返回的图片地址，scheme 与内网口径跟随 provider 端点——
 *   provider 是 https 时只允许 https 图片；provider 本身是明文 http 时允许其返回 http 图片。
 *   provider 端点落在内网时允许图片 URL 指向内网（自建 LAN 服务场景不能被拦死）；
 *   provider 是公网时禁止跳到内网 / 环回 / 元数据主机。
 *
 * 内网 / 主机名判定复用 [AiWebUrlGuard]，本文件不重复实现网段表。
 */
internal object AiImageUrlGuard {

    enum class Policy(val allowHttp: Boolean, val allowPrivate: Boolean) {
        /** Markdown 预览 / 分享图：http/https 都放行，内网主机禁止。 */
        PUBLIC_MARKDOWN(allowHttp = true, allowPrivate = false),

        /** 生图接口：scheme 与内网口径跟随 provider 端点（具体取值在校验时再算）。 */
        GENERATION(allowHttp = false, allowPrivate = false),
    }

    /** 校验是否允许该 provider 端点走内网（端点主机名或解析出的 IP 命中内网即允许）。 */
    fun providerAllowsPrivate(endpoint: String?): Boolean {
        val cleaned = endpoint?.trim().orEmpty()
        val host = runCatching { URI(cleaned).host }.getOrNull() ?: return false
        if (AiWebUrlGuard.isForbiddenHostname(host)) return true
        return runCatching {
            InetAddress.getAllByName(host).any { AiWebUrlGuard.isForbiddenAddress(it) }
        }.getOrDefault(false)
    }

    /**
     * 解析 URL 并做 scheme + 主机名校验；通过返回规范化后的 URL，不通过返回 null。
     * [providerEndpoint] 仅 [Policy.GENERATION] 使用，用来决定是否允许 http / 内网。
     */
    fun validate(rawUrl: String, policy: Policy, providerEndpoint: String? = null): String? {
        val cleaned = rawUrl.trim()
        val uri = runCatching { URI(cleaned) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        val allowHttp = policy.allowHttp ||
            (policy == Policy.GENERATION && providerEndpoint?.startsWith("http://", true) == true)
        if (scheme != "https" && !(allowHttp && scheme == "http")) return null
        val host = uri.host?.trim()?.trim('[', ']')?.trimEnd('.')?.lowercase() ?: return null
        if (host.isBlank()) return null
        val allowPrivate = policy.allowPrivate ||
            (policy == Policy.GENERATION && providerAllowsPrivate(providerEndpoint))
        if (!allowPrivate && AiWebUrlGuard.isForbiddenHostname(host)) return null
        return cleaned
    }

    /** 逐跳网络拦截器：每一次跳转后的请求 URL 都重新过一遍 scheme + 主机名校验。 */
    fun redirectGuardInterceptor(policy: Policy, providerEndpoint: String?): Interceptor = Interceptor { chain ->
        val target = chain.request().url.toString()
        validate(target, policy, providerEndpoint)
            ?: throw IllegalStateException("图片地址不被允许：$target")
        chain.proceed(chain.request())
    }

    /**
     * 建连侧 DNS 复验：禁止内网时，解析到内网 / 环回 / 元数据地址直接拒绝，
     * 堵上「入口校验与建连之间」的 DNS 重绑定窗口。
     */
    fun verifyingDns(allowPrivate: Boolean): Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            if (!allowPrivate && AiWebUrlGuard.isForbiddenHostname(hostname)) {
                throw UnknownHostException("该主机属于本机/内网/元数据地址，禁止访问：$hostname")
            }
            val resolved = Dns.SYSTEM.lookup(hostname)
            if (allowPrivate) return resolved
            val allowed = resolved.filterNot { AiWebUrlGuard.isForbiddenAddress(it) }
            if (allowed.isEmpty()) {
                throw UnknownHostException("主机解析到了受限内网地址：$hostname")
            }
            return allowed
        }
    }
}
