@file:Suppress("RETURN_VALUE_NOT_USED")

package com.sukisu.ultra

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.UserManager
import android.system.Os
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.sukisu.ultra.BuildConfig
import okhttp3.Cache
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.io.File
import java.util.Locale

lateinit var ksuApp: KernelSUApplication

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
    }

    lateinit var okhttpClient: OkHttpClient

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
     * 换成统一入口后，至少作用域只有一个，失败栈也能落到同一个名字上。
     */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val appViewModelStore by lazy { ViewModelStore() }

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
            // Shares the theme preview loader's memory cache so a cover decoded for the store
            // grid is reused by the detail screen instead of being decoded a second time.
            .memoryCache { com.sukisu.ultra.data.repository.ThemeStorePreviewLoader.sharedMemoryCache(this) }
        if (::okhttpClient.isInitialized) {
            val client = okhttpClient.newBuilder()
                .addInterceptor(ThemeMediaInterceptor)
                .protectThemeStoreRedirectCredentials()
                // Screenshots are loaded through this loader; send them straight to the
                // CNB prefix once a store redirect has revealed it.
                .addInterceptor(com.sukisu.ultra.data.repository.ThemeStoreMediaOffload)
                .build()
            builder.okHttpClient(client)
        }
        return builder.build()
    }

    private fun isUserUnlocked(): Boolean =
        getSystemService(UserManager::class.java)?.isUserUnlocked == true

    override fun onCreate() {
        super.onCreate()
        ksuApp = this
        if (AiFeatureBridge.isAvailable) AiFeatureBridge.install(ManagerAiHost(this))

        if (!isUserUnlocked()) {
            return
        }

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
            val enable = SettingsRepositoryImpl().enablePredictiveBack
            HiddenApiBypass.addHiddenApiExemptions("Landroid/content/pm/ApplicationInfo;->setEnableOnBackInvokedCallback")
            setEnableOnBackInvokedCallback(applicationInfo, enable)
        }

        val appListReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                SuperUserRepositoryImpl.invalidateAppList()
            }
        }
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
            addAction("android.intent.action.USER_UNLOCKED")
        }, ContextCompat.RECEIVER_NOT_EXPORTED)

        val superUserViewModel = ViewModelProvider(this)[SuperUserViewModel::class.java]
        superUserViewModel.loadAppList()

        val webroot = File(dataDir, "webroot")
        if (!webroot.exists()) {
            webroot.mkdir()
        }

        // Provide working env for rust's temp_dir()
        Os.setenv("TMPDIR", cacheDir.absolutePath, true)

        okhttpClient =
            OkHttpClient.Builder().cache(Cache(File(cacheDir, "okhttp"), 10 * 1024 * 1024))
                // 兜底超时：连接 15s、读/写各 30s，避免某个慢地址把请求无限挂起。
                // 这里刻意不设 callTimeout（整次调用上限）：主题/模块大包下载链路本来就不设整次上限，
                // 靠 readTimeout 做「两次收包之间停顿多久」的检测；若在全局加整次上限，
                // 慢速镜像上的大文件会读到一半被掐断。需要整次封顶的短请求由各链路自行 newBuilder 设置。
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .addInterceptor { block ->
                    block.proceed(
                        block.request().newBuilder()
                            .header("User-Agent", "SukiSU/${BuildConfig.VERSION_CODE}")
                            .header("Accept-Language", Locale.getDefault().toLanguageTag()).build()
                    )
                }.build()
    }

    override val viewModelStore: ViewModelStore
        get() = appViewModelStore
}
