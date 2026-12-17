package com.sukisu.ultra.ai

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.content.res.Resources
import android.net.Uri
import android.util.DisplayMetrics
import com.sukisu.ultra.ai.api.AiAvatarDrawables
import com.sukisu.ultra.ai.api.AiBackupService
import com.sukisu.ultra.ai.api.AiColumnService
import com.sukisu.ultra.ai.api.AiEnvironmentService
import com.sukisu.ultra.ai.api.AiExtensionsService
import com.sukisu.ultra.ai.api.AiFeatureService
import com.sukisu.ultra.ai.api.AiHost
import com.sukisu.ultra.ai.api.AiModuleFlashService
import com.sukisu.ultra.ai.api.AiModuleService
import com.sukisu.ultra.ai.api.AiShellOutput
import com.sukisu.ultra.ai.api.AiSuperuserService
import com.sukisu.ultra.ai.api.AiThemeImageService
import com.sukisu.ultra.ai.api.AiThemeService
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

/**
 * AI 单测的纯 JVM 替身：内存 SharedPreferences、临时目录 Context、最小 AiHost。
 *
 * 这些测试不碰 Android Keystore（JVM 里本来就没有 AndroidKeyStore，正好天然模拟
 * “Keystore 不可用”）、不碰网络、不碰真机文件。
 */
internal class FakeSharedPreferences : SharedPreferences {

    private val values = linkedMapOf<String, Any?>()
    private val commitCount = AtomicInteger(0)

    /** 非 null 时 commit() 会先卡在这把门闩上，用来模拟队列被堵住触发超时。 */
    @Volatile
    var commitGate: CountDownLatch? = null

    @Synchronized
    fun rawString(key: String): String? = values[key] as? String

    @Synchronized
    fun rawValue(key: String): Any? = values[key]

    @Synchronized
    fun rawContains(key: String): Boolean = values.containsKey(key)

    @Synchronized
    fun snapshot(): Map<String, Any?> = values.toMap()

    fun commits(): Int = commitCount.get()

    @Synchronized
    internal fun applyPending(pending: Map<String, Any?>, removed: Set<String>, clear: Boolean) {
        if (clear) values.clear()
        removed.forEach { values.remove(it) }
        pending.forEach { (key, value) -> values[key] = value }
    }

    override fun getAll(): MutableMap<String, *> = synchronized(this) { values.toMutableMap() }

    override fun getString(key: String?, defValue: String?): String? =
        synchronized(this) { values[key] as? String ?: defValue }

    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
        @Suppress("UNCHECKED_CAST")
        synchronized(this) { (values[key] as? MutableSet<String>) ?: defValues }

    override fun getInt(key: String?, defValue: Int): Int =
        synchronized(this) { values[key] as? Int ?: defValue }

    override fun getLong(key: String?, defValue: Long): Long =
        synchronized(this) { values[key] as? Long ?: defValue }

    override fun getFloat(key: String?, defValue: Float): Float =
        synchronized(this) { values[key] as? Float ?: defValue }

    override fun getBoolean(key: String?, defValue: Boolean): Boolean =
        synchronized(this) { values[key] as? Boolean ?: defValue }

    override fun contains(key: String?): Boolean = synchronized(this) { values.containsKey(key) }

    override fun edit(): SharedPreferences.Editor = Editor()

    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?,
    ) = Unit

    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?,
    ) = Unit

    private inner class Editor : SharedPreferences.Editor {
        private val pending = linkedMapOf<String, Any?>()
        private val removed = mutableSetOf<String>()
        private var clear = false

        override fun putString(key: String?, value: String?) = apply { pending[key!!] = value }

        override fun putStringSet(key: String?, set: MutableSet<String>?) = apply {
            pending[key!!] = set?.toMutableSet()
        }

        override fun putInt(key: String?, value: Int) = apply { pending[key!!] = value }

        override fun putLong(key: String?, value: Long) = apply { pending[key!!] = value }

        override fun putFloat(key: String?, value: Float) = apply { pending[key!!] = value }

        override fun putBoolean(key: String?, value: Boolean) = apply { pending[key!!] = value }

        override fun remove(key: String?) = apply { removed += key!! }

        override fun clear() = apply { clear = true }

        override fun commit(): Boolean {
            commitCount.incrementAndGet()
            commitGate?.await()
            applyPending(pending, removed, clear)
            return true
        }

        override fun apply() {
            applyPending(pending, removed, clear)
        }
    }
}

/** Context.getString 是 final 的，只能通过覆盖 getResources() 提供测试字符串。 */
internal class FakeResources(private val owner: FakeContext) :
    Resources(null, DisplayMetrics(), Configuration()) {
    override fun getString(id: Int): String = owner.strings[id] ?: "res#$id"

    override fun getString(id: Int, vararg formatArgs: Any?): String =
        runCatching { getString(id).format(*formatArgs) }.getOrDefault("res#$id")
}

/** 只覆盖 AI 模块实际用到的 Context 能力；其余 Android 方法走 ContextWrapper 默认实现。 */
internal class FakeContext(
    val prefsMap: MutableMap<String, FakeSharedPreferences> = linkedMapOf(),
    var filesDirOverride: File = Files.createTempDirectory("ai-test-files").toFile(),
) : ContextWrapper(null) {

    val strings = mutableMapOf<Int, String>()
    private val fakeResources = FakeResources(this)

    fun prefs(name: String): FakeSharedPreferences = synchronized(this) {
        prefsMap.getOrPut(name) { FakeSharedPreferences() }
    }

    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs(name.orEmpty())

    override fun getFilesDir(): File = filesDirOverride

    override fun getCacheDir(): File = File(filesDirOverride, "cache").also { it.mkdirs() }

    override fun getResources(): Resources = fakeResources

    override fun getPackageName(): String = "com.sukisu.ultra.test"

    override fun getApplicationInfo(): ApplicationInfo = ApplicationInfo().apply {
        packageName = "com.sukisu.ultra.test"
        dataDir = filesDirOverride.absolutePath
    }
}

internal class FakeAiHost(
    override val context: FakeContext,
    private val backupOverride: AiBackupService? = null,
) : AiHost {
    override val backup: AiBackupService? = backupOverride

    override fun isBackgroundImageActive(): Boolean = false

    override fun cardBackgroundAlpha(): Float = 1f

    override fun avatarDrawables(): AiAvatarDrawables? = null

    override fun showAiHomeCard(): Boolean = false

    override fun registerShowAiHomeCardListener(listener: () -> Unit): AutoCloseable =
        AutoCloseable { }

    override suspend fun executeRootShell(command: String): AiShellOutput = AiShellOutput("", 0)

    override val environment: AiEnvironmentService get() = unused("environment")
    override val theme: AiThemeService get() = unused("theme")
    override val extensions: AiExtensionsService get() = unused("extensions")
    override val superuser: AiSuperuserService get() = unused("superuser")
    override val modules: AiModuleService get() = unused("modules")
    override val features: AiFeatureService get() = unused("features")
    override val themeImages: AiThemeImageService get() = unused("themeImages")
    override val column: AiColumnService? get() = null
    override val moduleFlash: AiModuleFlashService? get() = null

    private fun <T> unused(name: String): T = error("FakeAiHost.$name is not configured for this test")
}

/** 安装一套全新 fake host（每个测试独立 prefs 与临时目录）。 */
internal fun installFakeAiHost(): FakeAiHost {
    val host = FakeAiHost(FakeContext())
    AiAssistant.install(host)
    AiSessionStore.resetForTest()
    return host
}