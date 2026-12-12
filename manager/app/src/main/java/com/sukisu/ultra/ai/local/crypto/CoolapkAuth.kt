package com.sukisu.ultra.ai.local.crypto

import java.security.MessageDigest

/**
 * 酷安 V3 token 的本地复刻（对应参考实现 token_v3.py）。
 *
 * 算法要点：
 *
 * 1. 用 libauth blob 里按时间戳算出的 128 字符（解码后 96 字节）片段做 base64 解码，得到 segment；
 * 2. plain = 包名 加 & 加 segment 加 & 加 设备码的 md5 加 & 加 时间戳 加 & 加 版本号；
 * 3. 口令 = plain 先标准 base64 再取 md5 十六进制；
 * 4. 盐 = 标准 base64(十六进制时间戳 加 斜杠 加 plain 的 md5)，取前 22 位，末位在标准 base64 表上偏移 -5；
 * 5. 用 bcrypt cost 10 算摘要，拼上 v3 前缀再整体标准 base64 去尾部等号。
 *
 * 本对象只依赖 JDK，方便单元测试；blob 由调用方通过 blobProvider 提供（通常是 LibauthBlob.load）。
 * 各步骤都留了 internal 方法，单元测试可以逐层对拍参考实现，不必只测最外层 token。
 */
internal object CoolapkAuth {
    /** 酷安 App 的 versionCode，与服务端签名强相关，改动会导致 token 校验失败 */
    const val VERSION_CODE = 2604201

    /** 酷安 App 的版本名，仅用于展示 */
    const val APP_VERSION = "16.2.0"

    /** 打包名 */
    const val PACKAGE_NAME = "com.coolapk.market"

    /** 时间戳往后最多试多少秒（盐不规范时逐秒重试） */
    const val MAX_AHEAD = 15

    /** 盐末位在标准 base64 表上的偏移 */
    const val SALT_LAST_CHAR_SHIFT = -5

    /** bcrypt 的 cost */
    const val BCRYPT_COST = 10

    /** blob 起始偏移 */
    private const val BLOB_HEAD_OFFSET = 0x80

    /** 每次切出的片段长度：128 个标准 base64 字符，解码后 96 字节 */
    private const val BLOB_SEGMENT_SIZE = 0x80

    /**
     * 可用的 blob 最小长度，652 字节。
     *
     * segmentOf 的下标 = 起始偏移 0x80 + ((ts + versionCode) % 100) * 4，最大 0x80 + 99 * 4 = 524，
     * 从那里还要再读 0x80 个字符，所以 0x80 + 99 * 4 + 0x80 = 652 才是最小可切长度。
     * 以前门槛写成 0x80 + 0x80 = 256，短 blob 照样过门槛，要等到 segmentOf 里才下标越界。
     */
    private const val BLOB_MIN_SIZE = BLOB_HEAD_OFFSET + 99 * 4 + BLOB_SEGMENT_SIZE

    /** 版本前缀里固定写 2y 的 bcrypt 版本号 */
    private const val BCRYPT_VERSION = "2y"

    private const val STD_B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    private const val HEX = "0123456789abcdef"

    private const val AMP = '&'

    /**
     * 生成 V3 token。
     *
     * ts 为 null 时从当前秒开始往后找第一个盐规范的秒（最多 MAX_AHEAD 秒），找到才算 bcrypt；
     * 整个窗口里都没有规范盐时，退回起始秒用非规范盐照算 —— 参考实现在这里直接报错，
     * 手机上那样会以 1/16 的命中率放大成秒级重试甚至失败，代价不划算（服务端只做一次 bcrypt 比对）。
     *
     * @param deviceCode 设备码（DeviceCode.encode 或 DeviceCode.fromDevice 的结果）
     * @param versionCode 酷安 versionCode，默认 VERSION_CODE
     * @param pkg 包名，默认 PACKAGE_NAME
     * @param ts 指定时间戳（秒）；为空则用当前时间往后挑
     * @param blobProvider 提供 libauth blob 的回调，只在开头调用一次
     * @return 第一个是 token 字符串，第二个是实际使用的时间戳（秒）
     */
    fun generateTokenV3(
        deviceCode: String,
        versionCode: Int = VERSION_CODE,
        pkg: String = PACKAGE_NAME,
        ts: Long? = null,
        blobProvider: () -> ByteArray,
    ): Pair<String, Long> {
        val blob = blobProvider()
        if (blob.size < BLOB_MIN_SIZE) {
            throw CoolapkAuthException(
                "libauth blob 太短，无法切出 128 字符 / 96 字节片段：长度=" + blob.size + "，至少需要 " + BLOB_MIN_SIZE,
                "blob_short",
            )
        }
        if (ts != null) {
            return finalize(prepare(deviceCode, ts, versionCode, pkg, blob))
        }
        return probeToken(deviceCode, System.currentTimeMillis() / 1000L, versionCode, pkg, blob)
    }

    /**
     * 从 start 秒开始往后找第一个盐规范的秒并签名。
     *
     * 整个窗口都没有规范盐时，退而用窗口内第一个「盐本身能算」的候选照算；一个能算的都没有才抛 salt_exhausted。
     * 单独抽出来是为了让单元测试能注入起始秒（不需要等真实时钟），生成逻辑与 generateTokenV3 完全同一条路径。
     */
    internal fun probeToken(
        deviceCode: String,
        start: Long,
        versionCode: Int,
        pkg: String,
        blob: ByteArray,
    ): Pair<String, Long> {
        var fallback: Prepared? = null
        var offset = 0
        while (offset <= MAX_AHEAD) {
            val prepared = prepare(deviceCode, start + offset, versionCode, pkg, blob)
            if (Bcrypt.isValidSalt(prepared.salt22)) {
                return finalize(prepared)
            }
            // 规范盐没命中时，记住窗口里第一个「盐本身能算」的候选（字符全在 bcrypt 字母表内）。
            // 以前固定回退 offset=0，而那一秒的盐里可能带标准 base64 的加号，hashpw 会直接抛异常
            if (fallback == null && Bcrypt.isDecodableSalt(prepared.salt22)) {
                fallback = prepared
            }
            offset++
        }
        // 整个窗口都没有规范盐：拿窗口内第一个能算的候选照算；一个能算的都没有才是真的失败
        // （以前 fallback 在 offset=0 就无条件赋值，这条分支永远走不到）
        val used = fallback
            ?: throw CoolapkAuthException(
                "窗口内没有可算的盐候选：" + (MAX_AHEAD + 1) + " 秒全都不合法",
                "salt_exhausted",
            )
        return finalize(used)
    }

    /** 一次候选时间戳算出的中间量：盐、bcrypt 的 setting 串、口令（md5 十六进制文本） */
    private class Prepared(
        val ts: Long,
        val salt22: String,
        val setting: String,
        val password: String,
    )

    /** 把一个候选时间戳的中间量算全，不做 bcrypt（bcrypt 只在整个流程最后算一次） */
    private fun prepare(
        deviceCode: String,
        ts: Long,
        versionCode: Int,
        pkg: String,
        blob: ByteArray,
    ): Prepared {
        val segment = segmentOf(blob, ts, versionCode)
        val plain = plainOf(pkg, segment, deviceCode, ts, versionCode)
        val salt22 = salt22Of(ts, plain)
        val setting = buildString {
            append('$')
            append(BCRYPT_VERSION)
            append('$')
            append(BCRYPT_COST.toString().padStart(2, '0'))
            append('$')
            append(salt22)
        }
        return Prepared(ts, salt22, setting, passwordOf(plain))
    }

    /** 用准备好的中间量算 bcrypt 摘要并拼出 token */
    private fun finalize(prepared: Prepared): Pair<String, Long> {
        val hashed = try {
            Bcrypt.hashpw(prepared.password.toByteArray(Charsets.US_ASCII), prepared.setting)
        } catch (e: IllegalArgumentException) {
            // 盐里出现 bcrypt 字母表外的字符（典型是标准 base64 的加号）时，132 bit 里凑不出 128 bit 的盐，
            // 只能像参考实现一样报错；前探分支会先跳过这种秒，这里只兜住固定时间戳的调用。
            // 原始异常用 initCause 挂上：CoolapkAuthException 的构造签名不在本文件里改，但 stack trace 要能一路看到 Bcrypt 抛在哪
            val error = CoolapkAuthException(
                "盐不是合法的 bcrypt 盐：" + prepared.salt22 + "（" + e.message + "）",
                "bcrypt_salt",
            )
            error.initCause(e)
            throw error
        }
        val token = "v3" + base64Encode(hashed.toByteArray(Charsets.US_ASCII)).trimEnd('=')
        return token to prepared.ts
    }

    /**
     * 按时间戳从 blob 里切 128 个字符（解码后 96 字节）并 base64 解码成 segment。
     *
     * 参考实现是 blob[((ts + versionCode) % 100) * 4 + 0x80 起 128 字符]，下标越界要报错。
     */
    internal fun segmentOf(blob: ByteArray, ts: Long, versionCode: Int): ByteArray {
        val index = Math.floorMod(ts + versionCode, 100L).toInt() * 4 + BLOB_HEAD_OFFSET
        if (index < 0 || index + BLOB_SEGMENT_SIZE > blob.size) {
            throw CoolapkAuthException("blob 索引越界：idx=" + index + "，blob 长度=" + blob.size, "blob_index")
        }
        return base64Decode(blob, index, BLOB_SEGMENT_SIZE)
            ?: throw CoolapkAuthException("blob 片段不是合法 base64：idx=" + index, "blob_index")
    }

    /** 拼出 plain：包名 & segment & 设备码 md5 & 时间戳 & 版本号 */
    internal fun plainOf(
        pkg: String,
        segment: ByteArray,
        deviceCode: String,
        ts: Long,
        versionCode: Int,
    ): ByteArray {
        val deviceMd5 = md5Hex(deviceCode.toByteArray(Charsets.UTF_8))
        return concat(
            pkg.toByteArray(Charsets.UTF_8),
            byteArrayOf(AMP.code.toByte()),
            segment,
            byteArrayOf(AMP.code.toByte()),
            deviceMd5.toByteArray(Charsets.US_ASCII),
            byteArrayOf(AMP.code.toByte()),
            ts.toString().toByteArray(Charsets.US_ASCII),
            byteArrayOf(AMP.code.toByte()),
            versionCode.toString().toByteArray(Charsets.US_ASCII),
        )
    }

    /** 口令 = plain 标准 base64 之后再取 md5 十六进制（bcrypt 吃的是这串 ASCII） */
    internal fun passwordOf(plain: ByteArray): String = md5Hex(base64Encode(plain).toByteArray(Charsets.US_ASCII))

    /** 盐 = base64(十六进制时间戳 / plain 的 md5)，取前 22 位，末位在标准表上偏移 -5 */
    internal fun salt22Of(ts: Long, plain: ByteArray): String {
        val source = base64Encode((ts.toString(16) + "/" + md5Hex(plain)).toByteArray(Charsets.US_ASCII)).trimEnd('=')
        if (source.length < 22) {
            throw CoolapkAuthException("盐源串太短：" + source, "token")
        }
        return shiftLastChar(source.take(22), SALT_LAST_CHAR_SHIFT)
    }

    /** 盐末位在标准 base64 表上偏移 shift 位 */
    private fun shiftLastChar(text: String, shift: Int): String {
        if (text.isEmpty()) return text
        val index = STD_B64.indexOf(text[text.length - 1])
        if (index < 0) return text
        val shifted = Math.floorMod(index + shift, 64)
        return text.substring(0, text.length - 1) + STD_B64[shifted]
    }

    /** 计算 md5 并转小写十六进制，供本包其他位置复用 */
    fun md5Hex(data: ByteArray): String {
        val digest = MessageDigest.getInstance("MD5").digest(data)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val value = b.toInt() and 0xFF
            sb.append(HEX[value ushr 4])
            sb.append(HEX[value and 0x0F])
        }
        return sb.toString()
    }

    private fun concat(vararg parts: ByteArray): ByteArray {
        var total = 0
        for (part in parts) total += part.size
        val out = ByteArray(total)
        var pos = 0
        for (part in parts) {
            System.arraycopy(part, 0, out, pos, part.size)
            pos += part.size
        }
        return out
    }

    /** 取某个时间戳对应的 22 字符盐，供前探逻辑与测试断言复用 */
    internal fun saltAt(deviceCode: String, ts: Long, versionCode: Int, pkg: String, blob: ByteArray): String {
        val segment = segmentOf(blob, ts, versionCode)
        val plain = plainOf(pkg, segment, deviceCode, ts, versionCode)
        return salt22Of(ts, plain)
    }

    /** 标准 base64 编码，带等号补齐；minSdk 24 不能用 java.util.Base64，这里自己实现 */
    internal fun base64Encode(data: ByteArray): String {
        val sb = StringBuilder((data.size + 2) / 3 * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val b1 = if (i + 1 < data.size) data[i + 1].toInt() and 0xFF else -1
            val b2 = if (i + 2 < data.size) data[i + 2].toInt() and 0xFF else -1
            sb.append(STD_B64[b0 shr 2])
            if (b1 < 0) {
                sb.append(STD_B64[(b0 and 0x03) shl 4])
                sb.append("==")
            } else {
                sb.append(STD_B64[((b0 and 0x03) shl 4) or (b1 shr 4)])
                if (b2 < 0) {
                    sb.append(STD_B64[(b1 and 0x0F) shl 2])
                    sb.append('=')
                } else {
                    sb.append(STD_B64[((b1 and 0x0F) shl 2) or (b2 shr 6)])
                    sb.append(STD_B64[b2 and 0x3F])
                }
            }
            i += 3
        }
        return sb.toString()
    }

    /** 严格解码一段标准 base64（长度必须能被 4 整除，且只含字母表内字符），失败返回 null */
    internal fun base64Decode(data: ByteArray, offset: Int, length: Int): ByteArray? {
        if (length <= 0 || length % 4 != 0) return null
        if (offset < 0 || offset + length > data.size) return null
        val out = ByteArray(length / 4 * 3)
        var pos = 0
        var i = offset
        val end = offset + length
        while (i < end) {
            var triple = 0
            var k = 0
            while (k < 4) {
                val index = STD_B64.indexOf((data[i].toInt() and 0xFF).toChar())
                if (index < 0) return null
                triple = (triple shl 6) or index
                i++
                k++
            }
            out[pos] = (triple ushr 16).toByte()
            out[pos + 1] = (triple ushr 8).toByte()
            out[pos + 2] = triple.toByte()
            pos += 3
        }
        return out
    }
}
