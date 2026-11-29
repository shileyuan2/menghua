package com.menghua.app.audio

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.menghua.app.util.Prefs
import java.util.Calendar

object AlarmScheduler {

    const val ACTION_START_ALARM = "com.menghua.ALARM_START"
    const val ACTION_STOP_ALARM = "com.menghua.ALARM_STOP"

    fun reschedule(context: Context) {
        val app = context.applicationContext
        cancel(app, ACTION_START_ALARM)
        cancel(app, ACTION_STOP_ALARM)
        if (Prefs.autoStart(app)) {
            schedule(app, ACTION_START_ALARM, Prefs.autoStartMinute(app))
        }
        if (Prefs.autoStop(app)) {
            schedule(app, ACTION_STOP_ALARM, Prefs.autoStopMinute(app))
        }
    }

    private fun schedule(context: Context, action: String, minuteOfDay: Int) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val triggerAt = nextTrigger(minuteOfDay)
        val pending = pendingIntent(context, action)

        try {
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                alarmManager.canScheduleExactAlarms()
            if (canExact) {
                // 用“闹钟”语义排程：系统会把它当作真正的闹钟，在 Doze/锁屏下也尽量准时唤醒。
                val showIntent = PendingIntent.getActivity(
                    context,
                    action.hashCode(),
                    Intent(context, com.menghua.app.MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                alarmManager.setAlarmClock(
                    AlarmManager.AlarmClockInfo(triggerAt, showIntent),
                    pending
                )
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            }
        } catch (t: Throwable) {
            runCatching {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            }
        }
    }

    private fun cancel(context: Context, action: String) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        runCatching { alarmManager.cancel(pendingIntent(context, action)) }
    }

    private fun pendingIntent(context: Context, action: String): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(
            context,
            action.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun nextTrigger(minuteOfDay: Int): Long {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, minuteOfDay / 60)
            set(Calendar.MINUTE, minuteOfDay % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (target.timeInMillis <= now.timeInMillis) {
            target.add(Calendar.DAY_OF_YEAR, 1)
        }
        return target.timeInMillis
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            AlarmScheduler.ACTION_START_ALARM -> RecordingService.start(context)
            AlarmScheduler.ACTION_STOP_ALARM -> RecordingService.stop(context)
        }
        // 无论触发哪个，都重排下一次，形成每日循环
        AlarmScheduler.reschedule(context)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            AlarmScheduler.reschedule(context)
            com.menghua.app.update.UpdateJobScheduler.schedule(context)
        }
    }
}
