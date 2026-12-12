package com.sukisu.ultra.ai.local

import android.os.Build
import java.util.concurrent.TimeUnit

/**
 * root 子进程的等待与强杀兼容层。
 *
 * 带超时的 [Process.waitFor] 与 [Process.destroyForcibly] 都是 API 26 才有的方法，
 * 而本模块的 minSdk 是 25；直接调用会在 Android 7.1 上抛 NoSuchMethodError。
 * 低版本用轮询 exitValue 自己算 deadline，行为对调用方一致。
 */
internal fun Process.waitForCompat(timeoutMillis: Long): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        return waitFor(timeoutMillis, TimeUnit.MILLISECONDS)
    }
    val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
    while (System.nanoTime() < deadline) {
        try {
            exitValue()
            return true
        } catch (_: IllegalThreadStateException) {
            // 进程还活着，继续等下一轮。
        }
        Thread.sleep(20L)
    }
    return false
}

/** API 26 起才有 [Process.destroyForcibly]；更低版本退回 [Process.destroy]。 */
internal fun Process.destroyCompat() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) destroyForcibly() else destroy()
}
