package com.menghua.app.util

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.menghua.app.MainActivity
import com.menghua.app.R

object Notifications {

    const val CHANNEL_RECORDING = "recording"
    const val CHANNEL_TIPS = "tips"
    const val CHANNEL_UPDATES = "updates"
    const val RECORDING_ID = 1001
    const val TIPS_ID = 1002
    const val UPDATE_ID = 1003

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val recording = NotificationChannel(
            CHANNEL_RECORDING,
            "梦话监测",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "整夜录音与梦话捕捉的常驻通知"
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        manager.createNotificationChannel(recording)

        val tips = NotificationChannel(
            CHANNEL_TIPS,
            "提醒与提示",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = "自动监测失败、数据清理等提示" }
        manager.createNotificationChannel(tips)

        val updates = NotificationChannel(
            CHANNEL_UPDATES,
            "应用更新",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "新版本下载完成后提醒安装"
            setShowBadge(true)
        }
        manager.createNotificationChannel(updates)
    }

    fun recording(context: Context, text: String): Notification {
        ensureChannels(context)
        val intent = Intent(context, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(context, com.menghua.app.audio.RecordingService::class.java)
            .setAction(com.menghua.app.audio.RecordingService.ACTION_STOP)
        val stopPending = PendingIntent.getService(
            context, 9, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_RECORDING)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("梦话 · 正在监测")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pending)
            .addAction(0, "结束监测", stopPending)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    /**
     * 夜间守护：App 在前台时先把麦克风类型的前台服务立起来，到点直接开始录音。
     * Android 14 起，后台不能再新建麦克风前台服务，所以必须提前“占位”。
     */
    fun guard(context: Context, text: String): Notification {
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java)
        val openPending = PendingIntent.getActivity(
            context, 7, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val startIntent = Intent(context, com.menghua.app.audio.RecordingService::class.java)
            .setAction(com.menghua.app.audio.RecordingService.ACTION_START)
        val startPending = PendingIntent.getService(
            context, 8, startIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_RECORDING)
            .setSmallIcon(R.drawable.ic_moon)
            .setContentTitle("梦话 · 夜间守护待命")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(0, "立即开始", startPending)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    fun updateGuard(context: Context, text: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.notify(RECORDING_ID, guard(context, text))
    }

    fun updateRecording(context: Context, text: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.notify(RECORDING_ID, recording(context, text))
    }

    fun showTip(context: Context, title: String, text: String) {
        ensureChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val notification = NotificationCompat.Builder(context, CHANNEL_TIPS)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, 1, Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()
        runCatching { manager.notify(TIPS_ID, notification) }
    }

    fun cancelRecording(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.cancel(RECORDING_ID)
    }

    fun showUpdateReady(context: Context, versionName: String) {
        ensureChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            context, 3, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(R.drawable.ic_moon)
            .setContentTitle("梦话 $versionName 已下载")
            .setContentText("点此完成安装，原有记录会保留")
            .setStyle(NotificationCompat.BigTextStyle().bigText("新版本已自动下载完成，点此完成安装。原有睡眠记录与设置都会保留。"))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { manager.notify(UPDATE_ID, notification) }
    }

    fun cancelUpdate(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.cancel(UPDATE_ID)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.POST_NOTIFICATIONS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }
}
