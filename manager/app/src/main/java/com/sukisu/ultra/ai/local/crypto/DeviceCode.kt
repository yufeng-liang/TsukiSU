package com.sukisu.ultra.ai.local.crypto

import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * 酷安设备码（ShuzlmId 编码）。
 *
 * 明文固定为 SHUZILM 值后面依次接 分号 空格 分号 空格 分号 空格 分号 空格 厂商 分号 品牌 分号 机型 分号 显示版本 分号 null，
 * 先做标准 base64，再把整串反转、去掉所有等号补齐，就是接口里 deviceCode 的最终形态（对应参考实现 device.py）。
 */
internal object DeviceCode {
    /** 酷安偏好文件名，SHUZILM_DID 存在这里，需要 root 才能读 */
    private const val PREF_FILE = "/data/data/com.coolapk.market/shared_prefs/coolapk_preferences_v7.xml"

    /** 设备码在偏好文件里的键名 */
    private const val KEY_SHUZLM = "SHUZILM_DID"

    /** 没有可用的 Build 字段时兜底读取的机型属性文件 */
    private val BUILD_PROP_FILES = listOf(
        "/system/build.prop",
        "/vendor/build.prop",
        "/product/build.prop",
        "/odm/build.prop",
    )

    private const val B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    /** su 执行细节统一走 [RootShell]（含 -M 全局 namespace 回退） */

    /**
     * 组装设备码：明文拼装后标准 base64、整串反转、去掉等号。
     *
     * 明文布局（分号是分隔符，空格紧跟在分号之后，没有行尾空格）：
     *   SHUZILM_DID; ; ; ; 厂商; 品牌; 机型; 显示版本; null
     * 也就是 SHUZILM 值后面接 4 个空字段，每个空字段都写成「一个分号 + 一个空格」，
     * 四段连起来正好是 "; ; ; ; "（分号空格 重复 4 次），再往后才是厂商、品牌、机型、显示版本，
     * 末尾固定字面量 null。
     */
    fun encode(shuzlmId: String, manufacturer: String, brand: String, model: String, display: String): String {
        val plain = shuzlmId + "; ; ; ; " + manufacturer + "; " + brand + "; " + model + "; " + display + "; null"
        return base64Encode(plain.toByteArray(Charsets.UTF_8)).reversed().replace("=", "")
    }

    /**
     * 设备码还原成明文，解码失败返回空串。
     *
     * 与 encode 严格对称，顺序是「整串反转 → 补回 padding → 标准 base64 解码」：
     * encode 最后一步把所有等号都删掉了，所以先把反转后的长度补到 4 的倍数（补 0-3 个等号），
     * padding 必须补在反转后的串上，补错了长度对不上。
     */
    fun decode(code: String): String {
        val reversed = code.reversed()
        val padded = reversed + "=".repeat((4 - reversed.length % 4) % 4)
        val bytes = base64Decode(padded) ?: return ""
        return String(bytes, Charsets.UTF_8)
    }

    /**
     * 从本机现场取设备码：SHUZILM_DID 来自酷安偏好文件，机型字段优先用 Build，再兜底 build.prop 与 getprop。
     *
     * 读不到 SHUZILM_DID 时抛 CoolapkAuthException，kind=device_missing，提示用户手动填设备码。
     */
    fun fromDevice(): String {
        val shuzlm = readShuzlmId()
        if (shuzlm.isNullOrBlank()) {
            throw CoolapkAuthException(
                "读不到酷安的设备标识 " + KEY_SHUZLM + "：需要 root 权限且手机上已登录酷安，也可以手动粘贴一份设备码。",
                "device_missing",
            )
        }
        val manufacturer = buildOrProp(Build.MANUFACTURER, "ro.product.manufacturer")
        val brand = buildOrProp(Build.BRAND, "ro.product.brand")
        val model = buildOrProp(Build.MODEL, "ro.product.model")
        val display = buildOrProp(Build.DISPLAY, "ro.build.display.id")
        return encode(shuzlm, manufacturer, brand, model, display)
    }

    /** 先直接读偏好文件，读不到再用 su 读一次 */
    private fun readShuzlmId(): String? {
        val text = readFileQuietly(File(PREF_FILE)) ?: runRoot("cat " + PREF_FILE)
        if (text.isNullOrBlank()) return null
        // 偏好文件里每个键是一行：<string name="SHUZILM_DID">值</string>
        // 以前把整个文件当一个 String 做 indexOf，再找它后面第一个右尖括号，键名之外的任何 '>' 都能把值切歪；
        // 这里先按行切，再在单行里找 name="键名"，值的边界就锁死在这一行内
        for (line in text.lineSequence()) {
            val keyIndex = line.indexOf("name=\"" + KEY_SHUZLM + "\"")
            if (keyIndex < 0) continue
            val valueStart = line.indexOf('>', keyIndex)
            if (valueStart < 0) continue
            val valueEnd = line.indexOf("</string>", valueStart)
            if (valueEnd < 0) continue
            // 值是 XML 文本，设备码里的 & < > " ' 落地时都被转义过，读回来要还原一次，否则会带 &amp; 这类字面量
            val value = unescapeXml(line.substring(valueStart + 1, valueEnd).trim())
            if (value.isNotBlank()) return value
        }
        return null
    }

    /** 还原 XML 文本里的五种实体；&amp; 放最后，避免二次反转义 */
    private fun unescapeXml(text: String): String {
        if (text.indexOf('&') < 0) return text
        return text
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
    }

    /** Build 字段优先，为空时依次尝试 build.prop 与 getprop */
    private fun buildOrProp(buildValue: String, propKey: String): String {
        if (buildValue.isNotBlank()) return buildValue
        for (path in BUILD_PROP_FILES) {
            val text = readFileQuietly(File(path)) ?: runRoot("cat " + path)
            val value = readProp(text, propKey)
            if (!value.isNullOrBlank()) return value
        }
        val fromGetprop = runRoot("getprop " + propKey)?.trim()
        return if (fromGetprop.isNullOrBlank()) "unknown" else fromGetprop
    }

    private fun readProp(text: String?, key: String): String? {
        if (text == null) return null
        for (line in text.lineSequence()) {
            val trimmed = line.trim()
            if (!trimmed.startsWith(key)) continue
            if (trimmed.length <= key.length || trimmed[key.length] != '=') continue
            return trimmed.substring(key.length + 1).trim()
        }
        return null
    }

    private fun readFileQuietly(file: File): String? = try {
        if (file.isFile && file.canRead()) file.readText() else null
    } catch (e: Exception) {
        null
    }

    /** 「su 不可用」结论的进程内缓存时长：一次取设备码要读偏好文件加最多四个属性，每条都等 25s 会叠成两分钟 */
    private const val ROOT_FAIL_TTL_MILLIS = 60_000L

    /** 只有「su 本身不可用」的输出特征才做负缓存：没装 su（not found）或被策略挡掉（inaccessible） */
    private val ROOT_UNAVAILABLE_MARKERS = listOf("not found", "inaccessible")

    /**
     * 单条命令读不到东西的特征（文件不存在、Permission denied 等）。
     *
     * 这类失败只代表「这个文件读不到」，不能拿来判定 su 不可用：
     * 之前只要有一条命令输出 Permission denied，就会把全局 root 判定按 60 秒负缓存，
     * 结果是所有 runRoot 立即返回 null，fromDevice() 抛 device_missing，
     * 再被 CoolapkRuntime 吞成 null，最后所有酷安工具都报 config 错误。
     */
    private val COMMAND_FAIL_MARKERS = listOf(
        "permission denied", "no such file", "not a directory", "is a directory",
    )

    /** 上次判定 su 不可用的时刻，0 表示还没失败过 */
    @Volatile
    private var rootUnavailableAt = 0L

    private fun rootUnavailable(): Boolean {
        val at = rootUnavailableAt
        return at != 0L && System.currentTimeMillis() - at < ROOT_FAIL_TTL_MILLIS
    }

    /**
     * 走 su 执行一条命令：读输出放在守护线程里，等不到结果就杀进程返回 null（避免无授权时永久挂住）。
     *
     * 调用方（CoolapkHttpClient.deviceCode）已经在 Dispatchers.IO 上调它；这里只负责区分
     * 「su 不可用」与「这条命令读不到」，前者才写 60 秒负缓存。
     */
    private fun runRoot(command: String): String? {
        // 60s 内刚判定过不可用就直接失败，不再为每条命令各等一次超时
        if (rootUnavailable()) return null
        val result = RootShell.run(command)
        if (result == null) {
            // null 只表示进程起不来或超时，这才是 su 不可用
            rootUnavailableAt = System.currentTimeMillis()
            return null
        }
        if (result.timedOut) {
            rootUnavailableAt = System.currentTimeMillis()
            return null
        }
        val stderrLower = result.stderr.lowercase()
        val mergedLower = result.output.lowercase()
        if (ROOT_UNAVAILABLE_MARKERS.any { stderrLower.contains(it) || mergedLower.contains(it) }) {
            rootUnavailableAt = System.currentTimeMillis()
            return null
        }
        // 失败判定以退出码为主、stderr 子串为辅：退出码非 0 即这条命令没读到；
        // 子串只作佐证（退出码 0 的正常输出里恰好出现 permission denied 这类词不误判）（P3-37）。
        // 单条命令读不到（Permission denied / 文件不存在）只让本次失败，继续让调用方尝试其它来源。
        if (result.exitCode != 0) {
            return null
        }
        if (COMMAND_FAIL_MARKERS.any { stderrLower.contains(it) }) return null
        return result.output
    }

    private fun base64Encode(data: ByteArray): String {
        val sb = StringBuilder((data.size + 2) / 3 * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val b1 = if (i + 1 < data.size) data[i + 1].toInt() and 0xFF else -1
            val b2 = if (i + 2 < data.size) data[i + 2].toInt() and 0xFF else -1
            sb.append(B64[b0 shr 2])
            if (b1 < 0) {
                sb.append(B64[(b0 and 0x03) shl 4])
                sb.append("==")
            } else {
                sb.append(B64[((b0 and 0x03) shl 4) or (b1 shr 4)])
                if (b2 < 0) {
                    sb.append(B64[(b1 and 0x0F) shl 2])
                    sb.append('=')
                } else {
                    sb.append(B64[((b1 and 0x0F) shl 2) or (b2 shr 6)])
                    sb.append(B64[b2 and 0x3F])
                }
            }
            i += 3
        }
        return sb.toString()
    }

    private fun base64Decode(text: String): ByteArray? {
        if (text.isEmpty()) return ByteArray(0)
        var end = text.length
        while (end > 0 && text[end - 1] == '=') end--
        val out = ByteArrayOutputStream(end * 3 / 4 + 3)
        var bits = 0
        var bitCount = 0
        var i = 0
        while (i < end) {
            val index = B64.indexOf(text[i])
            if (index < 0) return null
            bits = (bits shl 6) or index
            bitCount += 6
            if (bitCount >= 8) {
                bitCount -= 8
                out.write((bits ushr bitCount) and 0xFF)
            }
            i++
        }
        return out.toByteArray()
    }
}