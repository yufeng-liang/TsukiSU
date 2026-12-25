@file:Suppress("RETURN_VALUE_NOT_USED")

package com.sukisu.ultra

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import android.system.Os
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import com.sukisu.ultra.ai.api.AiFeatureBridge
import com.sukisu.ultra.ai.host.ManagerAiHost
import com.sukisu.ultra.core.pkgrename.PackageRenameRecovery
import com.sukisu.ultra.data.repository.SettingsRepositoryImpl
import com.sukisu.ultra.data.repository.SuperUserRepositoryImpl
import com.sukisu.ultra.ui.util.BuiltinAppIcons
import com.sukisu.ultra.ui.viewmodel.SuperUserViewModel
import com.sukisu.ultra.data.repository.ThemeMediaInterceptor
import com.sukisu.ultra.data.repository.protectThemeStoreRedirectCredentials
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.sukisu.ultra.BuildConfig
import okhttp3.Cache
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.lang.ref.WeakReference
import java.util.concurrent.TimeUnit
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.io.File
import java.util.Locale

lateinit var ksuApp: KernelSUApplication

// 图片缓存目录升级到 v2：旧版本可能把 EdgeOne 的 567 拦截 HTML 按 30 天 max-age
// 存进了旧目录，继续复用旧目录会在去掉 no-cache 后重新命中这些坏缓存。换新目录让旧条目
// 自然失效，启动后再在后台把旧目录清掉。Coil 默认磁盘缓存目录名是 image_cache。
private const val OKHTTP_CACHE_DIR = "okhttp"
private const val COIL_DISK_CACHE_DIR = "image_cache"
private const val OKHTTP_CACHE_DIR_V2 = "okhttp_v2"
private const val COIL_DISK_CACHE_DIR_V2 = "image_cache_v2"

class KernelSUApplication : Application(), ViewModelStoreOwner, coil.ImageLoaderFactory {

    companion object {
        fun setEnableOnBackInvokedCallback(appInfo: ApplicationInfo, enable: Boolean) {
            runCatching {
                val applicationInfoClass = ApplicationInfo::class.java
                val method = applicationInfoClass.getDeclaredMethod("setEnableOnBackInvokedCallback", Boolean::class.javaPrimitiveType)
                method.isAccessible = true
                method.invoke(appInfo, enable)
            }
        }

        /**
         * 把预测性返回开关同步到当前进程的 [ApplicationInfo]。
         *
         * Android 14+ 系统读取的是 ApplicationInfo 上的内存标记；已创建的 Activity 窗口不会
         * 自动刷新 OnBackInvokedDispatcher，值真正变化时还需要 [recreateCurrentActivity]。
         * 低于 Android 14 没有这个隐藏字段，统一按原行为忽略。
         */
        fun applyPredictiveBackFlag(enabled: Boolean) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
            HiddenApiBypass.addHiddenApiExemptions(
                "Landroid/content/pm/ApplicationInfo;->setEnableOnBackInvokedCallback",
            )
            setEnableOnBackInvokedCallback(ksuApp.applicationInfo, enabled)
        }

        /** 在当前 Activity 上按需重建窗口，让新的预测性返回标记生效；可在任意线程调用。 */
        fun recreateCurrentActivity(activity: Activity? = null) {
            val target = activity?.takeUnless { it.isFinishing || it.isDestroyed }
                ?: ksuApp.resumedActivity()
            if (target == null) {
                // App 在后台（没有 resumed Activity）时改了预测性返回开关：已创建的窗口不会
                // 自动刷新 OnBackInvokedDispatcher，等下次回到前台再补一次重建。
                ksuApp.pendingRecreateOnResume = true
                return
            }
            ksuApp.pendingRecreateOnResume = false
            val action = Runnable {
                if (!target.isFinishing && !target.isDestroyed) target.recreate()
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                action.run()
            } else {
                Handler(Looper.getMainLooper()).post(action)
            }
        }
    }

    /** 记录当前前台（resumed）Activity，供没有 Context 的 AI/主题恢复路径按需 recreate。 */
    @Volatile
    private var resumedActivityRef: WeakReference<Activity>? = null

    /** 后台期间改过预测性返回开关，等下一个 Activity resume 后补重建。 */
    @Volatile
    private var pendingRecreateOnResume = false

    private fun installActivityTracker() {
        registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                resumedActivityRef = WeakReference(activity)
                if (pendingRecreateOnResume) {
                    pendingRecreateOnResume = false
                    // 等本次 resume 流程走完再重建，避免在生命周期分发中途重入。
                    Handler(Looper.getMainLooper()).post {
                        if (!activity.isFinishing && !activity.isDestroyed) activity.recreate()
                    }
                }
            }

            override fun onActivityPaused(activity: Activity) {
                if (resumedActivityRef?.get() === activity) resumedActivityRef = null
            }

            override fun onActivityDestroyed(activity: Activity) {
                if (resumedActivityRef?.get() === activity) resumedActivityRef = null
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        })
    }

    internal fun resumedActivity(): Activity? {
        val activity = resumedActivityRef?.get() ?: return null
        return activity.takeUnless { it.isFinishing || it.isDestroyed }
    }

    /**
     * 全局 OkHttp 客户端。
     *
     * 必须是 lazy：构造时会同步读磁盘上 10MB 缓存的 journal（DiskLruCache），还会触发
     * OkHttp 的平台探测等类加载，放在 Application.onCreate 主线程会直接拖慢冷启动首帧。
     * 改成首次真正发请求时才初始化；`newImageLoader` 里也会在这时补上主题拦截器。
     */
    val okhttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder().cache(Cache(File(cacheDir, OKHTTP_CACHE_DIR_V2), 10 * 1024 * 1024))
            // 兜底超时：连接 15s、读/写各 30s，避免某个慢地址把请求无限挂起。
            // 这里刻意不设 callTimeout（整次调用上限）：主题/模块大包下载链路本来就不设整次上限，
            // 靠 readTimeout 做「两次收包之间停顿多久」的检测；在全局加整次上限会让慢速镜像下载被掐断。
            // 需要整次封顶的短请求由各链路自行 newBuilder 设置。
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { block ->
                // 只给没显式指定的请求头兜底；酷安图床等图片请求会自带移动端 UA，
                // 之前无条件覆盖成 SukiSU/… 导致全屏看图加载不了、界面一直转圈。
                block.proceed(
                    block.request().withDefaultHeaders(
                        defaultUserAgent = "SukiSU/${BuildConfig.VERSION_CODE}",
                        acceptLanguage = Locale.getDefault().toLanguageTag(),
                    )
                )
            }
            // EdgeOne 风控的 567 拦截页带 30 天 Cache-Control，而 OkHttp 缓存键只含 URL、
            // 不看请求头；若被缓存，后续即使带上正确 UA 也会命中 HTML 直到过期。
            .addNetworkInterceptor { chain ->
                val response = chain.proceed(chain.request())
                if (response.code == 567) {
                    response.newBuilder()
                        .header("Cache-Control", "no-store")
                        .removeHeader("Expires")
                        .build()
                } else {
                    response
                }
            }
            .build()
    }

    /**
     * 应用内所有 Coil ImageLoader 共用的磁盘缓存。默认的 SingletonDiskCache 会落在旧目录
     * `image_cache`，和 [okhttpClient] 一样统一切到 v2 目录，避开旧版可能缓存的 567 HTML。
     */
    val imageDiskCache: coil.disk.DiskCache by lazy {
        coil.disk.DiskCache.Builder()
            .directory(File(cacheDir, COIL_DISK_CACHE_DIR_V2))
            .build()
    }

    /**
     * 查模块更新专用客户端。
     *
     * 一次刷新可能有十几个模块同时查更新，如果和主题商店、图片这些请求共用 Dispatcher，
     * 它们会互相排队；这里给更新检查一个独立 Dispatcher，并加整体超时，
     * 保证某个慢地址不会把这一轮刷新拖到没有尽头（对应上游 b5291a799 的一部分）。
     */
    val updateHttpClient: OkHttpClient by lazy {
        okhttpClient.newBuilder()
            .dispatcher(Dispatcher())
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
    }
    /**
     * 应用级协程作用域：进程活着它就活着，不绑定任何页面或服务。
     *
     * 给「刷入完成后跑一次自动备份」这类必须比页面活得久的任务用。之前那处用的是临时
     * `CoroutineScope(Dispatchers.IO)`——没有父 Job，没人能取消、也没人观察失败；
     * 换成统一入口后，至少作用域只有一个。SupervisorJob 不会向上抛子异常，
     * 这里再挂一个统一的异常处理器，把未捕获异常落到日志里，避免静默半成品状态。
     */
    private val appScopeExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e("KernelSUApplication", "Uncaught exception in appScope", throwable)
    }
    val appScope: CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.IO + appScopeExceptionHandler)

    private val appViewModelStore by lazy { ViewModelStore() }

    /** 解锁态初始化是否已完成；保证 `ensureUnlockedInit()` 可重入、只跑一次。 */
    @Volatile
    private var unlockedInitDone = false

    /** 锁定态下注册的解锁接收器；补做初始化完成后注销。 */
    private var unlockedReceiver: BroadcastReceiver? = null

    /** 应用列表变化接收器：进程生命周期内常驻，原实现保持不变。 */
    private val appListReceiver: BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            SuperUserRepositoryImpl.invalidateAppList()
        }
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(com.sukisu.ultra.ui.util.LocaleHelper.wrap(base))
    }

    /**
     * Theme screenshots use the default Coil loader, so it must be able to open
     * CNB media envelopes and must drop theme credentials on cross-origin
     * redirects. Other images are unaffected: the interceptor only touches
     * responses that start with the SKM1 magic.
     */
    override fun newImageLoader(): coil.ImageLoader {
        val builder = coil.ImageLoader.Builder(this).crossfade(true)
            .diskCache { imageDiskCache }
            // Shares the theme preview loader's memory cache so a cover decoded for the store
            // grid is reused by the detail screen instead of being decoded a second time.
            .memoryCache { com.sukisu.ultra.data.repository.ThemeStorePreviewLoader.sharedMemoryCache(this) }
        val client = okhttpClient.newBuilder()
            // 图片同主机并发降到 2：VPN 下同时新建多条 TLS 连接容易在握手阶段被对端提前关闭
            // （SSLHandshakeException: connection closed），排队复用已有 keep-alive 连接更稳。
            .dispatcher(Dispatcher().apply {
                maxRequestsPerHost = 2
            })
            .addInterceptor(ThemeMediaInterceptor)
            .protectThemeStoreRedirectCredentials()
            // Screenshots are loaded through this loader; send them straight to the
            // CNB prefix once a store redirect has revealed it.
            .addInterceptor(com.sukisu.ultra.data.repository.ThemeStoreMediaOffload)
            .build()
        builder.okHttpClient(client)
        return builder.build()
    }

    private fun isUserUnlocked(): Boolean =
        getSystemService(UserManager::class.java)?.isUserUnlocked == true

    override fun onCreate() {
        super.onCreate()
        ksuApp = this
        installActivityTracker()
        if (AiFeatureBridge.isAvailable) AiFeatureBridge.install(ManagerAiHost(this))

        if (isUserUnlocked()) {
            ensureUnlockedInit()
        } else {
            // 设备/工作资料未解锁：Android 在用户解锁后不会重跑 Application.onCreate，
            // 必须先挂上 USER_UNLOCKED 接收器，等解锁回调里再补做全部解锁态初始化，
            // 否则改名恢复、图标、预测返回、应用列表、webroot/TMPDIR、okhttp 都会缺失。
            registerUnlockedReceiver()
        }
    }

    private fun registerUnlockedReceiver() {
        if (unlockedReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_USER_UNLOCKED) {
                    ensureUnlockedInit()
                }
            }
        }
        ContextCompat.registerReceiver(
            this,
            receiver,
            IntentFilter(Intent.ACTION_USER_UNLOCKED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        unlockedReceiver = receiver
    }

    /**
     * 解锁态必须完成的初始化，可重入、只跑一次。
     *
     * 直接在解锁态 onCreate 调用；锁定态由 [registerUnlockedReceiver] 的接收器在
     * USER_UNLOCKED 后回调。内部用 `unlockedInitDone` + 同步块保证并发/重复触发下
     * 不会重复注册接收器或应用初始化。
     */
    private fun ensureUnlockedInit() {
        if (unlockedInitDone) return
        synchronized(this) {
            if (unlockedInitDone) return

            // 上次换包名如果死在「已提交安装、还没内核登记」这一步，这里幂等补做。
            PackageRenameRecovery.recoverAsync(this)

            SettingsRepositoryImpl().let { settings ->
                // Only touch launcher components when the state actually drifted; re-applying an
                // unchanged alias can restart the process on some ROMs right as we are starting.
                BuiltinAppIcons.applyIfNeeded(
                    context = this,
                    icon = BuiltinAppIcons.find(settings.appIconId),
                    dynamicColor = settings.appIconDynamicColor,
                )
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                applyPredictiveBackFlag(SettingsRepositoryImpl().enablePredictiveBack)
            }

            registerAppListReceiver()

            val superUserViewModel = ViewModelProvider(this)[SuperUserViewModel::class.java]
            superUserViewModel.loadAppList()

            // webroot 只在首次或清数据后缺失，放到后台线程建，不占主线程首帧。
            appScope.launch {
                val webroot = File(dataDir, "webroot")
                if (!webroot.exists()) webroot.mkdir()
                // 旧版图片/接口缓存已不再被读取；后台清理一次，避免占空间。
                try {
                    File(cacheDir, OKHTTP_CACHE_DIR).deleteRecursively()
                } catch (_: Throwable) {
                }
                try {
                    File(cacheDir, COIL_DISK_CACHE_DIR).deleteRecursively()
                } catch (_: Throwable) {
                }
            }

            // Provide working env for rust's temp_dir()
            Os.setenv("TMPDIR", cacheDir.absolutePath, true)

            unlockedInitDone = true
            // 解锁态初始化已补做，接收器不再需要；注销避免长期持有与重复回调。
            unlockedReceiver?.let { runCatching { unregisterReceiver(it) } }
            unlockedReceiver = null
        }
    }

    private fun registerAppListReceiver() {
        ContextCompat.registerReceiver(this, appListReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        ContextCompat.registerReceiver(this, appListReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_LOCALE_CHANGED)
            addAction(Intent.ACTION_EXTERNAL_APPLICATIONS_AVAILABLE)
            addAction(Intent.ACTION_EXTERNAL_APPLICATIONS_UNAVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_ADDED)
            addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
            addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
            addAction("android.intent.action.USER_ADDED")
            addAction("android.intent.action.USER_REMOVED")
            addAction(Intent.ACTION_USER_UNLOCKED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override val viewModelStore: ViewModelStore
        get() = appViewModelStore
}
