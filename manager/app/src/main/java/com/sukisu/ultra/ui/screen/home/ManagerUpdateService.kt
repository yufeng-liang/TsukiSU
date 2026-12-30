package com.sukisu.ultra.ui.screen.home

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * 管理器自更新下载的前台服务：保活下载进程，并把 [ManagerUpdateController.progress]
 * 渲染成通知栏进度（Android 16+ 使用 Live Update 的 ProgressStyle + 焦点通知短文本，
 * 低版本退回普通常驻进度通知）。所有操作动作都直接转给唯一的 [ManagerUpdateController]。
 */
class ManagerUpdateService : Service() {

    companion object {
        const val CHANNEL_ID = "manager_update_channel"
        const val NOTIFICATION_ID = 42001
        const val ACTION_PAUSE = "com.sukisu.ultra.action.MANAGER_UPDATE_PAUSE"
        const val ACTION_RESUME = "com.sukisu.ultra.action.MANAGER_UPDATE_RESUME"
        const val ACTION_DELETE = "com.sukisu.ultra.action.MANAGER_UPDATE_DELETE"
        const val ACTION_INSTALL = "com.sukisu.ultra.action.MANAGER_UPDATE_INSTALL"
        const val ACTION_DISMISS = "com.sukisu.ultra.action.MANAGER_UPDATE_DISMISS"

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, ManagerUpdateService::class.java),
                )
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var notificationManager: NotificationManager
    private var stopped = false
    private var collectorStarted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NotificationManager::class.java)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val current = ManagerUpdateController.progress.value
        // 先同步进入前台满足 startForeground 时限；真正的恢复/动作处理放到协程里，
        // 避免进程被杀后 onCreate 的 collector 先收到 null 把 Service 收掉。
        promoteForeground(buildNotification(current))
        if (!collectorStarted) {
            collectorStarted = true
            scope.launch {
                if (action != null) {
                    ManagerUpdateController.restoreStateIfNeeded()
                    handleAction(action)
                }
                ManagerUpdateController.progress.collect { progress -> render(progress) }
            }
        } else if (action != null) {
            scope.launch { handleAction(action) }
        }
        return START_NOT_STICKY
    }

    private fun handleAction(action: String) {
        when (action) {
            ACTION_PAUSE -> ManagerUpdateController.pause()
            ACTION_RESUME -> ManagerUpdateController.resume()
            ACTION_DELETE -> ManagerUpdateController.delete()
            ACTION_INSTALL -> ManagerUpdateController.retryInstall()
            ACTION_DISMISS -> ManagerUpdateController.dismiss()
        }
    }

    private fun render(progress: UpdateProgress?) {
        if (stopped) return
        if (progress == null) {
            finishAndStop(removeNotification = true)
            return
        }
        val notification = buildNotification(progress)
        when (progress.stage) {
            UpdateStage.DOWNLOADING, UpdateStage.VERIFYING, UpdateStage.INSTALLING -> {
                promoteForeground(notification)
            }

            UpdateStage.PAUSED, UpdateStage.FAILED, UpdateStage.AWAITING_USER -> {
                notificationManager.notify(NOTIFICATION_ID, notification)
                finishAndStop(removeNotification = false)
            }

            UpdateStage.COMPLETED -> {
                finishAndStop(removeNotification = true)
            }
        }
    }

    private fun promoteForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun finishAndStop(removeNotification: Boolean) {
        if (stopped) return
        stopped = true
        if (removeNotification) {
            notificationManager.cancel(NOTIFICATION_ID)
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            // 保留通知（暂停/失败/等待确认），只脱离前台。
            stopForeground(STOP_FOREGROUND_DETACH)
        }
        stopSelf()
    }

    private fun buildNotification(progress: UpdateProgress?): Notification {
        val title = if (progress == null) {
            getString(R.string.update_progress_downloading_manager_unknown)
        } else {
            updateProgressTitleText(progress)
        }
        val detail = progress?.let { updateProgressDetailText(it) }
        val channel = progress?.let { updateProgressChannelText(it) }
        val body = listOfNotNull(detail, channel).filter { it.isNotBlank() }.joinToString(" · ")
        val percent = progress?.percent ?: 0
        val indeterminate = progress == null ||
            (progress.stage == UpdateStage.DOWNLOADING && progress.percent == null) ||
            progress.stage == UpdateStage.VERIFYING || progress.stage == UpdateStage.INSTALLING
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val deleteIntent = when (progress?.stage) {
            UpdateStage.DOWNLOADING -> actionIntent(ACTION_PAUSE)
            UpdateStage.FAILED, UpdateStage.AWAITING_USER -> actionIntent(ACTION_DISMISS)
            // 暂停态通知是 ongoing，不应因为系统清理/滑动而意外触发「继续下载」。
            else -> null
        }

        if (Build.VERSION.SDK_INT >= 36) {
            val builder = Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(body.ifBlank { "$percent%" })
                .setContentIntent(contentIntent)
                .setOngoing(progress?.isRunning == true || progress?.isPaused == true)
                .setOnlyAlertOnce(true)
                .setRequestPromotedOngoing(progress?.isRunning == true)
                .apply {
                    if (deleteIntent != null) setDeleteIntent(deleteIntent)
                    if (progress?.isRunning == true || progress?.isPaused == true) {
                        setShortCriticalText(if (indeterminate) "--" else "$percent%")
                    }
                }
            if (progress != null && (progress.isRunning || progress.isPaused)) {
                val style = Notification.ProgressStyle()
                    .setStyledByProgress(true)
                    .setProgressIndeterminate(indeterminate)
                if (!indeterminate) {
                    style.setProgress(percent)
                }
                builder.setStyle(style)
            }
            addPlatformActions(builder, progress)
            return builder.build()
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(body.ifBlank { if (indeterminate) null else "$percent%" })
            .setContentIntent(contentIntent)
            .setOngoing(progress?.isRunning == true || progress?.isPaused == true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .apply { if (deleteIntent != null) setDeleteIntent(deleteIntent) }
        if (progress != null && (progress.isRunning || progress.isPaused)) {
            builder.setProgress(100, percent, indeterminate)
        }
        addCompatActions(builder, progress)
        return builder.build()
    }

    @androidx.annotation.RequiresApi(36)
    private fun addPlatformActions(builder: Notification.Builder, progress: UpdateProgress?) {
        if (progress == null) return
        when {
            progress.stage == UpdateStage.DOWNLOADING -> {
                builder.addAction(platformAction(android.R.drawable.ic_media_pause, R.string.update_action_pause, ACTION_PAUSE))
                builder.addAction(platformAction(android.R.drawable.ic_menu_delete, R.string.update_action_delete, ACTION_DELETE))
            }

            progress.stage == UpdateStage.PAUSED -> {
                builder.addAction(platformAction(android.R.drawable.ic_media_play, R.string.update_action_resume, ACTION_RESUME))
                builder.addAction(platformAction(android.R.drawable.ic_menu_delete, R.string.update_action_delete, ACTION_DELETE))
            }

            progress.canInstallManually -> {
                builder.addAction(platformAction(android.R.drawable.ic_menu_save, R.string.install, ACTION_INSTALL))
                builder.addAction(platformAction(android.R.drawable.ic_menu_close_clear_cancel, R.string.close, ACTION_DISMISS))
            }

            progress.stage == UpdateStage.FAILED -> {
                builder.addAction(platformAction(android.R.drawable.ic_menu_close_clear_cancel, R.string.close, ACTION_DISMISS))
            }
        }
    }

    @androidx.annotation.RequiresApi(36)
    private fun platformAction(iconRes: Int, labelRes: Int, action: String): Notification.Action {
        return Notification.Action.Builder(
            Icon.createWithResource(this, iconRes),
            getString(labelRes),
            actionIntent(action),
        ).build()
    }

    private fun addCompatActions(builder: NotificationCompat.Builder, progress: UpdateProgress?) {
        if (progress == null) return
        when {
            progress.stage == UpdateStage.DOWNLOADING -> {
                builder.addAction(android.R.drawable.ic_media_pause, getString(R.string.update_action_pause), actionIntent(ACTION_PAUSE))
                builder.addAction(android.R.drawable.ic_menu_delete, getString(R.string.update_action_delete), actionIntent(ACTION_DELETE))
            }

            progress.stage == UpdateStage.PAUSED -> {
                builder.addAction(android.R.drawable.ic_media_play, getString(R.string.update_action_resume), actionIntent(ACTION_RESUME))
                builder.addAction(android.R.drawable.ic_menu_delete, getString(R.string.update_action_delete), actionIntent(ACTION_DELETE))
            }

            progress.canInstallManually -> {
                builder.addAction(android.R.drawable.ic_menu_save, getString(R.string.install), actionIntent(ACTION_INSTALL))
                builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.close), actionIntent(ACTION_DISMISS))
            }

            progress.stage == UpdateStage.FAILED -> {
                builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.close), actionIntent(ACTION_DISMISS))
            }
        }
    }

    private fun actionIntent(action: String): PendingIntent {
        val intent = Intent(this, ManagerUpdateService::class.java).setAction(action)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(this, action.hashCode(), intent, flags)
        } else {
            PendingIntent.getService(this, action.hashCode(), intent, flags)
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.manager_update_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.manager_update_channel_desc)
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}