@file:Suppress("RETURN_VALUE_NOT_USED")

package com.sukisu.ultra.ai.host

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.sukisu.ultra.R
import com.sukisu.ultra.ai.api.AiModuleFlashPhase
import com.sukisu.ultra.ai.api.AiModuleFlashState
import com.sukisu.ultra.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * 刷入期间的前台服务。
 *
 * 刷入是挂在进程上的阻塞 root shell（见 ui/util/KsuCli.kt 的 flashWithIO）：用户切到桌面、
 * 或系统回收后台进程，脚本就会连同等待中的音量键提示一起消失，留下半装状态。
 * 前台服务把进程钉住，通知栏也顺便告诉用户「还在刷」。
 */
class ModuleFlashService : Service() {

    companion object {
        private const val CHANNEL_ID = "module_flash_channel"
        private const val NOTIFICATION_ID = 9001
        private const val ACTION_START = "com.sukisu.ultra.action.MODULE_FLASH_START"
        private const val ACTION_STOP = "com.sukisu.ultra.action.MODULE_FLASH_STOP"

        fun start(context: Context, taskId: String) {
            val intent = Intent(context, ModuleFlashService::class.java).apply {
                action = ACTION_START
                putExtra("taskId", taskId)
            }
            // 后台启动前台服务在部分 ROM 上会被拒；失败只是少了进程保活，刷入本身照跑。
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            // 用 stopService 而不是 startService(ACTION_STOP)：后台应用在部分 ROM 上不允许
            // 再起服务，那样 ACTION_STOP 根本送不到，前台通知会一直挂着。
            runCatching { context.stopService(Intent(context, ModuleFlashService::class.java)) }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectJob: Job? = null
    private var lastTitle: String? = null
    private var lastPhase: AiModuleFlashPhase? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                startForegroundCompat(buildNotification(ModuleFlashManager.state.value))
                observeState()
            }
            ACTION_STOP -> {
                collectJob?.cancel()
                stopForegroundCompat()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun observeState() {
        if (collectJob?.isActive == true) return
        collectJob = serviceScope.launch {
            ModuleFlashManager.state.collect { snapshot ->
                if (snapshot == null) {
                    shutdown()
                    return@collect
                }
                if (!snapshot.isRunning) {
                    // 终态：把前台身份摘掉（通知改成可划走的普通通知），然后停掉自己。
                    // 旧实现只 notify 不释放，前台服务与常驻通知会一直挂到进程被杀。
                    notify(buildNotification(snapshot))
                    detachForeground()
                    stopSelf()
                    return@collect
                }
                notify(buildNotification(snapshot))
            }
        }
    }

    private fun buildNotification(snapshot: AiModuleFlashState?): Notification {
        val title = when {
            snapshot == null -> getString(R.string.app_name)
            snapshot.phase == AiModuleFlashPhase.DOWNLOADING ->
                getString(R.string.ai_module_flash_notification_title, snapshot.displayName)
            snapshot.phase == AiModuleFlashPhase.FLASHING ->
                getString(R.string.ai_module_flash_notification_title, snapshot.displayName)
            else -> getString(R.string.ai_module_flash_notification_done, snapshot.displayName)
        }
        lastTitle = title
        lastPhase = snapshot?.phase
        val text = when {
            // 没有任务时别说「正在刷入」：这条通知只在服务刚起来、状态还没写进
            // ModuleFlashManager 的瞬间出现，说正在刷入会让用户以为后台真在装东西。
            snapshot == null -> getString(R.string.ai_module_flash_notification_starting)
            snapshot.awaitingKey -> getString(R.string.ai_module_flash_awaiting_key_hint)
            snapshot.phase == AiModuleFlashPhase.DOWNLOADING ->
                getString(R.string.ai_module_flash_notification_progress, snapshot.progress.coerceIn(0, 100))
            snapshot.text.isNotBlank() -> snapshot.text.trim().lineSequence().lastOrNull().orEmpty().take(120)
            else -> getString(R.string.ai_module_flash_phase_flashing)
        }
        val pending = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(snapshot?.isRunning == true)
            // 终态通知要能划掉：刷入结束后它没有常驻的理由，留着只会堆在通知栏里。
            .setAutoCancel(snapshot?.isRunning != true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pending)
        if (snapshot?.phase == AiModuleFlashPhase.DOWNLOADING) {
            builder.setProgress(100, snapshot.progress.coerceIn(0, 100), false)
        } else if (snapshot?.isRunning == true) {
            builder.setProgress(0, 0, true)
        }
        return builder.build()
    }

    private fun notify(notification: Notification) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    /** 摘掉前台身份但保留结果通知，让用户还能看到「已完成」并点进来看日志。 */
    private fun detachForeground() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_DETACH)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(false)
        }
    }

    private fun shutdown() {
        stopForegroundCompat()
        stopSelf()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.ai_module_flash_notification_channel),
            NotificationManager.IMPORTANCE_LOW,
        )
        manager.createNotificationChannel(channel)
    }

    override fun onDestroy() {
        collectJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }
}