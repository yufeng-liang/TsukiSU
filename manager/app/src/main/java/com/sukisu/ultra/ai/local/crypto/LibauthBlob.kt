package com.sukisu.ultra.ai.local.crypto

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipFile

/** 签名材料的来源：随包内置 / 从酷安 APK 提取后落盘 / 都没有 */
internal enum class BlobSource { NONE, BUNDLED, EXTRACTED }

/** 签名材料的当前状态：来源加字节数，设置页与 doctor 都按它说话 */
internal data class BlobStatus(val source: BlobSource, val size: Int) {
    val ready: Boolean get() = source != BlobSource.NONE
}

/**
 * 酷安 V3 签名用的 libauth blob。
 *
 * 取数顺序：内存缓存 → filesDir 下的落盘缓存 → 现场从已安装的酷安 APK 里抽 libauth.so 再解析 →
 * 随包分发的内置数据（assets/ai/coolapk_auth_blob.b64）。
 *
 * 前三步跟着用户装的那版酷安走，是最准确的来源；最后一步是兜底：没装酷安、没给 root、
 * APK 里解析不出材料时，签名链路不该整条作废。内置数据对应酷安 16.2.0（与
 * [CoolapkAuth.VERSION_CODE] 同一版本），载入时按 sha256 自校验，防止打包出错带进坏数据。
 *
 * 解析规则与参考实现 libauth.py 一致：在 so 里找出长度不小于 1000 的 base64 连续串，逐个 base64 解码后
 * 逐字节异或 0x5A，取可打印字符（0x20 到 0x7E）比例最高、且比例不低于 0.9 的那个作为 blob。
 *
 * 安全提示：这里的 blob 是**签名密钥级材料**，等价于酷安的签名私钥片段，拿到它就能伪造 V3 token。
 * 它明文落在 filesDir/coolapk_auth_blob.bin（外加同目录的 .meta 版本信息），虽然 filesDir 本身只有本应用
 * 可访问，但云备份 / adb backup / 部分厂商的整机迁移会把它一起带走：**不要把它纳入任何备份规则**，
 * 也不要上报、导出或写进日志。落盘时已通过 File.setReadable 收紧到仅本应用可读写。
 */
internal object LibauthBlob {
    /** 落盘缓存文件名，放在应用私有目录 */
    private const val CACHE_NAME = "coolapk_auth_blob.bin"

    /** 随包分发的内置签名数据（base64 文本），对应酷安 16.2.0 的 libauth */
    private const val BUNDLED_ASSET = "ai/coolapk_auth_blob.b64"

    /** 内置数据的 sha256：打包脚本或手工替换出错时，宁可明确报错也不要拿坏数据去签名 */
    private const val BUNDLED_SHA256 = "da4ceb07c66fc54f85cb82b57adf0b900c635ae6f0636ca66778efe040e17de2"

    /** 缓存元信息后缀：记下写入时酷安 APK 的版本与时间，APK 一变就整份作废 */
    private const val META_SUFFIX = ".meta"

    /**
     * blob 的最小长度，652 字节。
     *
     * 口径与 [CoolapkAuth] 一致：起始偏移 0x80 加上时间戳下标最大 99 乘 4，再加 0x80 的片段长度，
     * 即 0x80 + 99 * 4 + 0x80 = 652。比这短的 blob 一定切不出片段，属于坏缓存，直接丢弃重取。
     */
    private const val MIN_BLOB_SIZE = 652

    /** 候选串可打印字符比例的下限，低于它说明异或解出来的不是 blob */
    private const val MIN_PRINTABLE_RATIO = 0.9

    /** 解析时用的异或密钥 */
    private const val XOR_KEY = 0x5A

    /** base64 候选串的最小长度 */
    private const val MIN_CANDIDATE = 1000

    /** so 文件名 */
    private const val LIB_NAME = "libauth.so"

    /** 优先读取的 so 条目，顺序即架构优先级 */
    private val PREFERRED_ENTRIES = listOf(
        "lib/arm64-v8a/libauth.so",
        "lib/armeabi-v7a/libauth.so",
        "lib/x86_64/libauth.so",
        "lib/x86/libauth.so",
    )

    private const val COOLAPK_PACKAGE = "com.coolapk.market"

    @Volatile
    private var memory: ByteArray? = null

    /** 内存缓存双检的锁：并发首次加载只允许一个线程解包 APK，其余线程等结果。 */
    private val memoryLock = Any()

    /** 用户显式指定的酷安 APK 路径，非空时优先使用 */
    @Volatile
    var explicitApkPath: String? = null

    /**
     * 取 blob：内存 → 落盘缓存 → APK 现场提取（并落盘）→ 内置数据兜底。
     *
     * 提取失败一律降级到内置数据，不再把「没装酷安 / 没 root」变成「酷安工具全不可用」；
     * 两边都不可用时才抛错，并把提取那一步的原始原因带进提示里，方便 doctor 与设置页解释。
     */
    fun load(context: Context): ByteArray {
        memory?.let { return it }
        synchronized(memoryLock) {
            // 拿到锁后再查一次：等待期间可能已有别的线程解包完写回缓存。
            memory?.let { return it }
            val cached = readCache(context)
            if (cached != null) {
                memory = cached
                memorySource = BlobSource.EXTRACTED
                return cached
            }
            val extracted = try {
                extractFresh(context)
            } catch (e: CoolapkAuthException) {
                lastExtractError = e.message
                null
            } catch (e: Exception) {
                lastExtractError = e.message ?: e.javaClass.simpleName
                null
            }
            if (extracted != null) {
                writeCache(context, extracted)
                memory = extracted
                memorySource = BlobSource.EXTRACTED
                lastExtractError = null
                return extracted
            }
            val bundled = try {
                loadBundled(context)
            } catch (e: CoolapkAuthException) {
                throw CoolapkAuthException(
                    e.message.orEmpty() + "；从酷安 APK 提取也不可用：" +
                        (lastExtractError ?: "原因未知"),
                    e.kind,
                )
            }
            lastExtractError = lastExtractError ?: "APK 提取不可用"
            memory = bundled
            memorySource = BlobSource.BUNDLED
            return bundled
        }
    }

    /** 当前签名数据从哪来；[BlobSource.NONE] 表示两边都拿不到。 */
    fun status(context: Context): BlobStatus {
        memory?.let { return BlobStatus(memorySource, it.size) }
        // 走一次 readCache：缓存对不上当前酷安 APK 时它自己会作废，这里报的「已提取」才不会说谎
        val cached = readCache(context)
        if (cached != null) {
            return BlobStatus(BlobSource.EXTRACTED, cached.size)
        }
        val bundled = try {
            loadBundled(context)
        } catch (e: Exception) {
            return BlobStatus(BlobSource.NONE, 0)
        }
        return BlobStatus(BlobSource.BUNDLED, bundled.size)
    }

    /** 最近一次从酷安 APK 提取失败的原因；成功或还没试过时为 null（doctor 与设置页展示用） */
    @Volatile
    var lastExtractError: String? = null
        private set

    /** 最近一次载入的 blob 来源，供 [status] 在内存命中的时候回答 */
    @Volatile
    private var memorySource: BlobSource = BlobSource.NONE

    /** 内置数据的解析缓存：同一个进程里反复调 status 时不必每次解码 */
    @Volatile
    private var bundledCache: ByteArray? = null

    /** 从 APK 现场提取一遍（不落盘），长度不够视为坏结果 */
    private fun extractFresh(context: Context): ByteArray {
        val apkPath = findApkPath(context)
        val extracted = extractFromApk(apkPath)
        if (extracted.size < MIN_BLOB_SIZE) {
            // 不该发生：findBlob 已经筛过可打印比例，这里只是兜住「切不出片段」的坏结果
            throw CoolapkAuthException(
                "blob 提取失败：长度 " + extracted.size + " 小于最小长度 " + MIN_BLOB_SIZE,
                "blob_short",
            )
        }
        return extracted
    }

    /**
     * 读随包分发的内置签名数据，并按 sha256 自校验。
     *
     * 这份数据是 930 字节、对应酷安 16.2.0 的 libauth；它不是「随便能用的常量」，
     * 校验失败说明打包时写坏了，必须报错而不是硬用 —— 拿错数据算出来的 token 会被服务端一律拒绝。
     */
    private fun loadBundled(context: Context): ByteArray {
        bundledCache?.let { return it }
        val text = try {
            context.assets.open(BUNDLED_ASSET).use { it.readBytes() }.toString(Charsets.UTF_8).trim()
        } catch (e: Exception) {
            throw CoolapkAuthException(
                "内置签名数据缺失（assets/" + BUNDLED_ASSET + "）：请重新安装完整安装包",
                "blob_missing",
            )
        }
        val bytes = try {
            Base64.decode(text, Base64.DEFAULT)
        } catch (e: Exception) {
            throw CoolapkAuthException("内置签名数据不是合法的 base64", "blob_short")
        }
        if (bytes.size < MIN_BLOB_SIZE) {
            throw CoolapkAuthException(
                "内置签名数据长度 " + bytes.size + " 小于最小长度 " + MIN_BLOB_SIZE,
                "blob_short",
            )
        }
        if (sha256Hex(bytes) != BUNDLED_SHA256) {
            throw CoolapkAuthException("内置签名数据校验失败（sha256 不匹配）", "blob_cache")
        }
        bundledCache = bytes
        return bytes
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) sb.append(String.format(Locale.US, "%02x", b))
        return sb.toString()
    }

    /** 丢掉内存与落盘缓存（含元信息与临时文件），下次 load 重新从 APK 提取；内置数据仍可用 */
    fun invalidate(context: Context) {
        memory = null
        memorySource = BlobSource.NONE
        deleteCache(context)
    }

    /** 删掉缓存相关的所有文件；单独失败不影响其它文件 */
    private fun deleteCache(context: Context) {
        runCatching { cacheFile(context).delete() }
        runCatching { metaFile(context).delete() }
        runCatching { File(context.filesDir, CACHE_NAME + ".tmp").delete() }
        runCatching { File(context.filesDir, CACHE_NAME + META_SUFFIX + ".tmp").delete() }
    }

    private fun cacheFile(context: Context): File = File(context.filesDir, CACHE_NAME)

    private fun metaFile(context: Context): File = File(context.filesDir, CACHE_NAME + META_SUFFIX)

    /**
     * 读回落盘缓存。
     *
     * 三道校验：文件存在 → 长度不小于 652 → 元信息里的 APK 身份与当前一致；任一不过就删档重取。
     * 以前只看 length > 0，半截文件、或旧版本 APK 里那把已经作废的 blob 都会被当成好缓存用下去。
     */
    private fun readCache(context: Context): ByteArray? {
        val file = cacheFile(context)
        if (!file.isFile) return null
        if (file.length() < MIN_BLOB_SIZE) {
            deleteCache(context)
            return null
        }
        if (!cacheMatchesApk(context)) {
            deleteCache(context)
            return null
        }
        val bytes = try {
            file.readBytes()
        } catch (e: Exception) {
            return null
        }
        if (bytes.size < MIN_BLOB_SIZE) {
            // 读之前长度够、读出来却不够（正在被写）：再兜一次
            deleteCache(context)
            return null
        }
        return bytes
    }

    /**
     * 落盘缓存是否还对得上当前酷安 APK。
     *
     * blob 是随 APK 走的签名材料，酷安升级后经常整段换掉，所以拿 versionCode 与 APK 的
     * 长度/修改时间比一下，对不上就作废重取。
     */
    private fun cacheMatchesApk(context: Context): Boolean {
        val current = apkIdentity(context)
        // 连 APK 都定位不到：此时离线缓存是唯一能用的数据，留着
        if (current == null) return true
        val recorded = readMeta(context)
        // 有 APK 却没有元信息（老版本写下的缓存）：无从比较，按不匹配处理
        if (recorded == null) return false
        return recorded == current
    }

    /**
     * 当前酷安 APK 的身份串，形如 versionCode:长度:修改时间；定位不到返回 null。
     *
     * 显式路径优先，其次包管理器给的 sourceDir —— 只用来判断「APK 换没换」，不用于访问 so。
     */
    @Suppress("DEPRECATION")
    private fun apkIdentity(context: Context): String? {
        val explicit = explicitApkPath?.let { File(it) }?.takeIf { it.isFile }
        if (explicit != null) {
            return "file:" + explicit.length() + ":" + explicit.lastModified()
        }
        // versionCode 在 PackageInfo 上（ApplicationInfo 没有这两个字段）：
        // API 28+ 用 longVersionCode，更早的版本只有 int 版 versionCode。
        val info = try {
            context.packageManager.getPackageInfo(COOLAPK_PACKAGE, 0)
        } catch (e: Exception) {
            null
        } ?: return null
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            info.versionCode.toLong()
        }
        val apk = File(info.applicationInfo?.sourceDir ?: return null)
        return versionCode.toString() + ":" + apk.length() + ":" + apk.lastModified()
    }

    private fun readMeta(context: Context): String? = try {
        val file = metaFile(context)
        if (file.isFile) file.readText().trim().ifBlank { null } else null
    } catch (e: Exception) {
        null
    }

    /** 记下写入缓存时的 APK 身份；identity 为 null 时清掉元信息，下次按「无从比较」处理 */
    private fun writeMeta(context: Context, identity: String?) {
        val file = metaFile(context)
        if (identity == null) {
            runCatching { file.delete() }
            return
        }
        runCatching {
            val temp = File(context.filesDir, CACHE_NAME + META_SUFFIX + ".tmp")
            temp.writeText(identity)
            if (file.exists()) file.delete()
            if (!temp.renameTo(file)) {
                temp.copyTo(file, overwrite = true)
                temp.delete()
            }
        }
    }

    /**
     * 原子写缓存：先写同名 .tmp 再 rename 成正式文件。
     *
     * 这样中途被 kill 只会留下一个临时文件，不会出现「半截 blob 被下一次启动当成好缓存读走」；
     * 落盘成功后顺手记下 APK 身份，供下次启动判断缓存是否过期。
     */
    private fun writeCache(context: Context, blob: ByteArray) {
        val target = cacheFile(context)
        val temp = File(context.filesDir, CACHE_NAME + ".tmp")
        try {
            temp.writeBytes(blob)
            restrictToSelf(temp)
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                // 少数文件系统不支持 rename 覆盖，退化成复制再删临时文件
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            restrictToSelf(target)
            writeMeta(context, apkIdentity(context))
        } catch (e: Exception) {
            // 落盘失败不影响本次使用，只是下次要重新提取
            runCatching { temp.delete() }
        }
    }

    /**
     * 把文件权限收紧到「仅本应用可读写」。
     *
     * blob 是密钥级材料，虽然 filesDir 本身按 uid 隔离，部分机型的共享目录/多用户仍可能被同组读到，
     * 所以显式 chmod。File.setReadable/setWritable 在 API 9 就有，minSdk 24 上不存在兼容问题；
     * 失败只可能是文件系统不支持，忽略即可。
     */
    private fun restrictToSelf(file: File) {
        runCatching {
            file.setReadable(false, false)
            file.setReadable(true, true)
            file.setWritable(false, false)
            file.setWritable(true, true)
            file.setExecutable(false, false)
        }
    }

    /** 找酷安 APK：显式路径 → 包管理器 → root 扫描 /data/app */
    private fun findApkPath(context: Context): String {
        explicitApkPath?.let { path ->
            if (File(path).isFile) return path
        }
        val fromPackage = try {
            context.packageManager.getApplicationInfo(COOLAPK_PACKAGE, 0).sourceDir
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
        if (!fromPackage.isNullOrBlank() && File(fromPackage).isFile) return fromPackage
        for (pattern in listOf("/data/app/~~*/com.coolapk.market*/base.apk", "/data/app/com.coolapk.market*/base.apk")) {
            for (candidate in runRootLines("ls -d " + pattern)) {
                if (File(candidate).isFile) return candidate
            }
        }
        throw CoolapkAuthException(
            "找不到已安装的酷安 APK：请确认手机装着酷安，或在设置里手动指定 APK 路径。",
            "apk_missing",
        )
    }

    /**
     * 打开 APK，按优先级读 libauth.so，回退任意以 libauth.so 结尾的条目。
     *
     * 每个候选条目单独 runCatching：某个架构的 so 解压失败、或里面解析不出 blob，就落到下一个候选，
     * 再不行才走通用扫描。以前第一个条目一抛异常整次提取就失败，一台机器上可能因为一个坏条目卡死。
     */
    private fun extractFromApk(apkPath: String): ByteArray {
        val archive = try {
            ZipFile(apkPath)
        } catch (e: Exception) {
            throw CoolapkAuthException(
                "读取酷安 APK 失败：" + apkPath + "，" + (e.message ?: e.toString()),
                "apk_missing",
            )
        }
        try {
            for (name in PREFERRED_ENTRIES) {
                val blob = runCatching { readEntryBlob(archive, name) }.getOrNull()
                if (blob != null) return blob
            }
            val entries = archive.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory) continue
                if (!entry.name.endsWith(LIB_NAME)) continue
                val blob = runCatching {
                    findBlob(archive.getInputStream(entry).use { it.readBytes() })
                }.getOrNull()
                if (blob != null) return blob
            }
        } catch (e: Exception) {
            // 遍历 entries 本身出错（zip 结构坏）：仍然按「APK 读不了」上报
            throw CoolapkAuthException(
                "读取酷安 APK 失败：" + apkPath + "，" + (e.message ?: e.toString()),
                "apk_missing",
            )
        } finally {
            runCatching { archive.close() }
        }
        throw CoolapkAuthException("酷安 APK 里没有 libauth.so：" + apkPath, "blob_missing")
    }

    /** 读一个 so 条目并解析成 blob；条目不存在返回 null，解析异常由调用方 runCatching 兜住 */
    private fun readEntryBlob(archive: ZipFile, entryName: String): ByteArray? {
        val entry = archive.getEntry(entryName) ?: return null
        return findBlob(archive.getInputStream(entry).use { it.readBytes() })
    }

    /** 在 so 数据里找 blob：base64 候选串 → base64 解码 → 异或 0x5A → 取可打印比例最高的 */
    private fun findBlob(data: ByteArray): ByteArray {
        var best: ByteArray? = null
        var bestScore = -1.0
        var start = -1
        var i = 0
        var foundAny = false
        while (i <= data.size) {
            val byte = if (i < data.size) data[i].toInt() and 0xFF else -1
            val allowed = byte in 0x30..0x39 || byte in 0x41..0x5A || byte in 0x61..0x7A || byte == 0x2B || byte == 0x2F
            if (allowed) {
                if (start < 0) start = i
            } else {
                if (start >= 0 && i - start >= MIN_CANDIDATE) {
                    foundAny = true
                    val decoded = decodeBase64(data, start, i - start)
                    if (decoded != null && decoded.isNotEmpty()) {
                        val xored = ByteArray(decoded.size)
                        var printable = 0
                        var k = 0
                        while (k < decoded.size) {
                            val value = (decoded[k].toInt() xor XOR_KEY) and 0xFF
                            xored[k] = value.toByte()
                            if (value in 0x20..0x7E) printable++
                            k++
                        }
                        val score = printable.toDouble() / xored.size
                        if (score > bestScore) {
                            bestScore = score
                            best = xored
                        }
                    }
                }
                start = -1
            }
            i++
        }
        if (!foundAny) {
            throw CoolapkAuthException("libauth.so 里没有长度超过 " + MIN_CANDIDATE + " 的 base64 候选串", "blob_missing")
        }
        val result = best
            ?: throw CoolapkAuthException("libauth.so 里的候选串全部解码失败", "blob_missing")
        // 只挑「比例最高」不够：so 里可能压根没有 blob，此时最高比例也只是乱码的水平。
        // 加一个下限兜住，坏样本不会带着一身垃圾数据进签名流程。
        if (bestScore < MIN_PRINTABLE_RATIO) {
            throw CoolapkAuthException(
                "blob 提取失败：候选串最高可打印比例 " + bestScore + "，低于下限 " + MIN_PRINTABLE_RATIO,
                "blob_missing",
            )
        }
        return result
    }

    /**
     * 严格解码一段标准 base64，遇到字母表外字符返回 null。
     *
     * 候选串长度不一定正好是 4 的倍数（连续串扫描按字母表截断，不认等号），
     * 这里先向下取整到 4 的倍数、丢弃尾部残渣再解码；以前直接判不整除返回 null，会白扔掉整个候选串。
     */
    private fun decodeBase64(data: ByteArray, offset: Int, length: Int): ByteArray? {
        val usable = length / 4 * 4
        if (usable <= 0 || offset < 0 || offset + usable > data.size) return null
        val out = ByteArray(usable / 4 * 3)
        var pos = 0
        var i = offset
        val end = offset + usable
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

    private const val STD_B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    /** su 执行细节统一走 [RootShell]（含 -M 全局 namespace 回退） */

    /** 走 su 执行命令并按行返回结果，具体执行细节见 [RootShell] */
    private fun runRootLines(command: String): List<String> =
        (RootShell.run(command)?.output ?: "").lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.contains("No such file") && !it.contains("Permission denied") }
            .toList()
}