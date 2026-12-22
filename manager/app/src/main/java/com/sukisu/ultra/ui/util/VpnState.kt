package com.sukisu.ultra.ui.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.net.NetworkInterface

private val VPN_INTERFACE_PREFIXES = listOf("tun", "tap", "ppp", "utun")

/**
 * 当前网络是否走 VPN / 代理：
 * - 系统默认网络带 TRANSPORT_VPN；
 * - 默认网络配置了 HTTP 代理（部分 WiFi 代理 / 非标准 VPN 实现）；
 * - 存在 tun/tap/ppp/utun 等虚拟网卡兜底（和主题商店原来的判断口径保持一致）。
 */
fun isVpnActive(context: Context): Boolean {
    val detected = runCatching {
        val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return@runCatching false
        val network = cm.activeNetwork ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
            cm.getLinkProperties(network)?.httpProxy != null
    }.getOrDefault(false)
    return detected || hasVpnInterface()
}

private fun hasVpnInterface(): Boolean = runCatching {
    NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().any { iface ->
        iface.isUp && !iface.isLoopback &&
            VPN_INTERFACE_PREFIXES.any { prefix -> iface.name.startsWith(prefix) }
    }
}.getOrDefault(false)

/**
 * Compose 里实时观察 VPN 状态；默认网络切换或 VPN 能力变化时自动刷新，
 * 用于在酷安图床加载失败时给出「关闭 VPN 或把 App 加入 VPN 排除列表」的提示。
 */
@Composable
fun rememberVpnActive(): Boolean {
    val context = LocalContext.current.applicationContext
    var vpnActive by remember { mutableStateOf(isVpnActive(context)) }
    DisposableEffect(context) {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            private fun refresh(caps: NetworkCapabilities? = null) {
                vpnActive = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true || isVpnActive(context)
            }

            override fun onAvailable(network: Network) {
                refresh(cm?.getNetworkCapabilities(network))
            }

            override fun onLost(network: Network) {
                refresh()
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                refresh(networkCapabilities)
            }
        }
        val registered = runCatching { cm?.registerDefaultNetworkCallback(callback) }.isSuccess
        onDispose {
            if (registered) runCatching { cm?.unregisterNetworkCallback(callback) }
        }
    }
    return vpnActive
}