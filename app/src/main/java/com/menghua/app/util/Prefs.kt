package com.menghua.app.util

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Prefs {
    private const val NAME = "menghua_prefs"
    private const val KEY_THRESHOLD = "threshold_db"
    private const val KEY_AUTO_START = "auto_start"
    private const val KEY_AUTO_START_MINUTE = "auto_start_minute"
    private const val KEY_AUTO_STOP = "auto_stop"
    private const val KEY_AUTO_STOP_MINUTE = "auto_stop_minute"
    private const val KEY_KEEP_DAYS = "keep_days"
    private const val KEY_AUTO_SCREEN_OFF = "auto_screen_off"
    private const val KEY_AUTO_UPDATE = "auto_update"
    private const val KEY_UPDATE_URL = "update_url"
    private const val KEY_OFFLINE_TRANSCRIBE = "offline_transcribe"
    private const val DEFAULT_UPDATE_URL = "github:shileyuan2/menghua"
    private const val KEY_LAST_UPDATE_CHECK = "last_update_check"
    private const val KEY_PENDING_APK = "pending_apk"
    private const val KEY_PENDING_VERSION_CODE = "pending_version_code"
    private const val KEY_PENDING_VERSION_NAME = "pending_version_name"
    private const val KEY_PENDING_SNOOZE_UNTIL = "pending_snooze_until"
    private const val KEY_SKIPPED_VERSION_CODE = "skipped_version_code"

    fun thresholdDb(context: Context): Int =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getInt(KEY_THRESHOLD, -38)

    fun setThresholdDb(context: Context, value: Int) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putInt(KEY_THRESHOLD, value).apply()
    }

    fun autoStart(context: Context): Boolean =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getBoolean(KEY_AUTO_START, false)

    fun setAutoStart(context: Context, value: Boolean) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putBoolean(KEY_AUTO_START, value).apply()
    }

    fun autoStartMinute(context: Context): Int =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getInt(KEY_AUTO_START_MINUTE, 23 * 60 + 30)

    fun setAutoStartMinute(context: Context, value: Int) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putInt(KEY_AUTO_START_MINUTE, value).apply()
    }

    fun autoStop(context: Context): Boolean =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getBoolean(KEY_AUTO_STOP, false)

    fun setAutoStop(context: Context, value: Boolean) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putBoolean(KEY_AUTO_STOP, value).apply()
    }

    fun autoStopMinute(context: Context): Int =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getInt(KEY_AUTO_STOP_MINUTE, 7 * 60)

    fun setAutoStopMinute(context: Context, value: Int) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putInt(KEY_AUTO_STOP_MINUTE, value).apply()
    }

    fun keepDays(context: Context): Int =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getInt(KEY_KEEP_DAYS, 30)

    fun setKeepDays(context: Context, value: Int) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putInt(KEY_KEEP_DAYS, value).apply()
    }

    fun autoScreenOff(context: Context): Boolean =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getBoolean(KEY_AUTO_SCREEN_OFF, true)

    fun setAutoScreenOff(context: Context, value: Boolean) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putBoolean(KEY_AUTO_SCREEN_OFF, value).apply()
    }

    /** 纯离线普通话转写，默认开启；模型随 APK 打包，不联网。 */
    fun offlineTranscribe(context: Context): Boolean =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getBoolean(KEY_OFFLINE_TRANSCRIBE, true)

    fun setOfflineTranscribe(context: Context, value: Boolean) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putBoolean(KEY_OFFLINE_TRANSCRIBE, value).apply()
    }

    fun autoUpdate(context: Context): Boolean =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getBoolean(KEY_AUTO_UPDATE, true)

    fun setAutoUpdate(context: Context, value: Boolean) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putBoolean(KEY_AUTO_UPDATE, value).apply()
    }

    fun updateUrl(context: Context): String =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getString(KEY_UPDATE_URL, DEFAULT_UPDATE_URL).orEmpty()

    fun setUpdateUrl(context: Context, value: String) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putString(KEY_UPDATE_URL, value).apply()
    }

    fun lastUpdateCheck(context: Context): Long =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getLong(KEY_LAST_UPDATE_CHECK, 0L)

    fun setLastUpdateCheck(context: Context, value: Long) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putLong(KEY_LAST_UPDATE_CHECK, value).apply()
    }

    fun pendingApkPath(context: Context): String? =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getString(KEY_PENDING_APK, null)

    fun pendingVersionCode(context: Context): Int =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getInt(KEY_PENDING_VERSION_CODE, 0)

    fun pendingVersionName(context: Context): String? =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getString(KEY_PENDING_VERSION_NAME, null)

    fun pendingSnoozeUntil(context: Context): Long =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getLong(KEY_PENDING_SNOOZE_UNTIL, 0L)

    fun setPendingSnoozeUntil(context: Context, value: Long) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putLong(KEY_PENDING_SNOOZE_UNTIL, value).apply()
    }

    fun setPendingUpdate(context: Context, path: String, versionName: String, versionCode: Int) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_PENDING_APK, path)
            .putString(KEY_PENDING_VERSION_NAME, versionName)
            .putInt(KEY_PENDING_VERSION_CODE, versionCode)
            .apply()
    }

    fun clearPendingUpdate(context: Context) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit()
            .remove(KEY_PENDING_APK)
            .remove(KEY_PENDING_VERSION_NAME)
            .remove(KEY_PENDING_VERSION_CODE)
            .apply()
    }

    fun skippedVersionCode(context: Context): Int =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getInt(KEY_SKIPPED_VERSION_CODE, 0)

    fun setSkippedVersionCode(context: Context, value: Int) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putInt(KEY_SKIPPED_VERSION_CODE, value).apply()
    }
}

object Fmt {
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dateFormat = SimpleDateFormat("M月d日", Locale.getDefault())
    private val dateFullFormat = SimpleDateFormat("yyyy年M月d日", Locale.getDefault())
    private val weekFormat = SimpleDateFormat("E", Locale.getDefault())
    private val clockFormat = SimpleDateFormat("mm:ss", Locale.getDefault())

    fun time(timestamp: Long): String = timeFormat.format(Date(timestamp))
    fun date(timestamp: Long): String = dateFormat.format(Date(timestamp))
    fun dateFull(timestamp: Long): String = dateFullFormat.format(Date(timestamp))
    fun week(timestamp: Long): String = weekFormat.format(Date(timestamp)).replace("星期", "周")

    fun duration(ms: Long): String {
        val totalMinutes = (ms / 60_000).coerceAtLeast(0)
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return if (hours > 0) "${hours}h ${minutes.toString().padStart(2, '0')}m" else "${minutes}m"
    }

    fun clock(ms: Long): String = clockFormat.format(Date(ms.coerceAtLeast(0)))
}
