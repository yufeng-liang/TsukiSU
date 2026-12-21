package com.sukisu.ultra.ai.local

import android.content.Context
import android.content.SharedPreferences
import com.sukisu.ultra.ai.aiContext
import com.sukisu.ultra.ai.local.crypto.DeviceCode

/**
 * 本机酷安工具的运行期上下文。
 *
 * MCP 工具在协议层是进程内单例，拿不到 Activity；进程级 Context 由宿主的 Application 注入，
 * 没注入时回落到 AI 模块自己的 aiContext，两处都没有才抛 config 类错误，而不是空指针。
 */
internal object CoolapkRuntime {

    /** 本机酷安自己的偏好文件，与 MCP 服务自身的 ai_mcp_local 分开 */
    const val PREFS_NAME = "coolapk_mcp"

    /** 手动填写设备码的偏好键 */
    const val KEY_MANUAL_DEVICE_CODE = "manual_device_code"

    @Volatile
    var appContext: Context? = null

    /**
     * 注入进程级应用上下文；已注入过时不覆盖（避免后续传入的临时上下文顶替最早的 Application 上下文）。
     * 调用方优先用这个入口，而不是直接给 [appContext] 赋值。
     */
    @Synchronized
    fun ensureContext(context: Context) {
        if (appContext == null) appContext = context.applicationContext
    }

    /** 取应用上下文；两处都没有时抛 config 类异常 */
    fun requireContext(): Context {
        appContext?.let { return it }
        val fallback = runCatching { aiContext }.getOrNull()
        if (fallback != null) {
            appContext = fallback
            return fallback
        }
        throw CoolapkException(
            "本机酷安工具缺少应用上下文：请在 Application.onCreate 里设置 CoolapkRuntime.appContext",
            CoolapkException.KIND_CONFIG,
        )
    }

    /** 本机酷安偏好文件 */
    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * 自动生成的设备码缓存。
     *
     * 生成过程要读一堆系统字段再拼装，而 buildHeaders() 与 appToken() 每条请求各要一次，
     * 结果在进程内是稳定的，所以缓存起来；手动填写的值不走这份缓存，改完立刻生效。
     */
    @Volatile
    private var generatedDeviceCode: String? = null

    /**
     * 取设备码：手动填写的优先，其次按本机信息生成。
     * 两者都拿不到时抛 config 类异常，由上层提示用户去设置里填写。
     */
    fun deviceCodeOrThrow(context: Context): String {
        // 统一走凭据层的读取入口：内部走安全存储解密，并兼容老版本留在偏好里的明文
        val manual = CoolapkCredentialsStore.manualDeviceCode(context)
        if (manual.isNotEmpty()) return manual
        generatedDeviceCode?.let { return it }
        val generated = runCatching { DeviceCode.fromDevice() }.getOrNull()?.trim().orEmpty()
        if (generated.isNotEmpty()) {
            generatedDeviceCode = generated
            return generated
        }
        throw CoolapkException(
            "无法获取酷安设备码：请手动填写设备码（X-App-Device）",
            CoolapkException.KIND_CONFIG,
        )
    }

    /** 手动设备码被改过或清空后调用：丢掉自动设备码缓存，下次取用重新生成 */
    fun invalidateDeviceCodeCache() {
        generatedDeviceCode = null
    }
}
