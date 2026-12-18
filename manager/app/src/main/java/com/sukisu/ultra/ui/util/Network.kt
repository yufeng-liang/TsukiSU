package com.sukisu.ultra.ui.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.suspendCancellableCoroutine
import com.sukisu.ultra.ksuApp
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.ResponseBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

fun isNetworkAvailable(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false

    val hasTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)

    return hasTransport &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

/**
 * Soft connectivity check without NET_CAPABILITY_VALIDATED: some ROMs never
 * mark the network as validated, which would wrongly block online features.
 */
fun hasAnyNetwork(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false

    val hasTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)

    return hasTransport && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}

/**
 * 创建一个共享全局 OkHttp 连接池与调度线程池的 Builder。
 *
 * 只复用 TCP/TLS 长连接和线程资源，不继承全局客户端的拦截器、缓存和超时设置；
 * 这样各功能不用各自维护一套连接池，减少重复握手、空闲 socket 与后台线程。
 * 应用尚未初始化时（预览/单测）退回普通 Builder。
 */
fun sharedOkHttpBuilder(): OkHttpClient.Builder {
    val shared = runCatching { ksuApp.okhttpClient }.getOrNull()
        ?: return OkHttpClient.Builder()
    return OkHttpClient.Builder()
        .connectionPool(shared.connectionPool)
        .dispatcher(shared.dispatcher)
}

/**
 * 把 OkHttp 的异步 [Call] 包成挂起函数：原生 Markdown 图片加载要在后台线程里拿字节，
 * 不能在 Compose 主线程上阻塞。
 */
internal suspend fun <T> Call.readBody(
    timeoutMillis: Long? = null,
    consume: (ResponseBody) -> T,
): T = suspendCancellableCoroutine { continuation ->
    timeoutMillis?.let { timeout().timeout(it, TimeUnit.MILLISECONDS) }
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            continuation.resumeWith(runCatching {
                response.use {
                    if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                    consume(it.body)
                }
            })
        }
    })
}
