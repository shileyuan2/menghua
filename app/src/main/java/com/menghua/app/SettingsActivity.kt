package com.menghua.app

import android.app.AlarmManager
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.switchmaterial.SwitchMaterial
import com.menghua.app.audio.AlarmScheduler
import com.menghua.app.data.RecordRepository
import com.menghua.app.power.ScreenLocker
import com.menghua.app.transcribe.OfflineTranscriberWorker
import com.menghua.app.update.ApkInstaller
import com.menghua.app.update.GitHubReleases
import com.menghua.app.update.UpdateChecker
import com.menghua.app.update.UpdateManager
import com.menghua.app.update.UpdateManifest
import com.menghua.app.util.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class SettingsActivity : AppCompatActivity() {

    private val repo by lazy { RecordRepository.get(this) }

    private lateinit var tvSensitivity: TextView
    private lateinit var tvStartTime: TextView
    private lateinit var tvStopTime: TextView
    private lateinit var tvKeepDays: TextView
    private lateinit var tvStorageUsed: TextView
    private lateinit var swAutoStart: SwitchMaterial
    private lateinit var swAutoStop: SwitchMaterial
    private lateinit var swAutoScreenOff: SwitchMaterial
    private lateinit var swOfflineTranscribe: SwitchMaterial
    private lateinit var swAutoUpdate: SwitchMaterial
    private lateinit var rowStartTime: View
    private lateinit var rowStopTime: View
    private lateinit var tvUpdateStatus: TextView
    private lateinit var tvUpdateChannel: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        tvSensitivity = findViewById(R.id.tvSensitivity)
        tvStartTime = findViewById(R.id.tvStartTime)
        tvStopTime = findViewById(R.id.tvStopTime)
        tvKeepDays = findViewById(R.id.tvKeepDays)
        tvStorageUsed = findViewById(R.id.tvStorageUsed)
        swAutoStart = findViewById(R.id.swAutoStart)
        swAutoStop = findViewById(R.id.swAutoStop)
        swAutoScreenOff = findViewById(R.id.swAutoScreenOff)
        swAutoUpdate = findViewById(R.id.swAutoUpdate)
        tvUpdateStatus = findViewById(R.id.tvUpdateStatus)
        tvUpdateChannel = findViewById(R.id.tvUpdateChannel)
        rowStartTime = findViewById(R.id.rowStartTime)
        rowStopTime = findViewById(R.id.rowStopTime)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        BottomNav.bind(this, BottomNav.SETTINGS)

        // 先赋初值再挂监听，避免初始化时触发写配置
        swAutoStart.isChecked = Prefs.autoStart(this)
        swAutoStop.isChecked = Prefs.autoStop(this)

        tvStartTime.text = minuteText(Prefs.autoStartMinute(this))
        tvStopTime.text = minuteText(Prefs.autoStopMinute(this))
        tvSensitivity.text = sensitivityLabel(Prefs.thresholdDb(this))
        tvKeepDays.text = keepDaysLabel(Prefs.keepDays(this))

        updateTimeRows()
        refreshStorage()

        findViewById<View>(R.id.rowSensitivity).setOnClickListener { showSensitivityDialog() }
        findViewById<View>(R.id.rowKeepDays).setOnClickListener { showKeepDaysDialog() }

        findViewById<View>(R.id.rowStartTime).setOnClickListener {
            pickTime(Prefs.autoStartMinute(this)) { minute ->
                Prefs.setAutoStartMinute(this, minute)
                tvStartTime.text = minuteText(minute)
                AlarmScheduler.reschedule(this)
            }
        }
        findViewById<View>(R.id.rowStopTime).setOnClickListener {
            pickTime(Prefs.autoStopMinute(this)) { minute ->
                Prefs.setAutoStopMinute(this, minute)
                tvStopTime.text = minuteText(minute)
                AlarmScheduler.reschedule(this)
            }
        }

        swAutoStart.setOnCheckedChangeListener { _, checked ->
            Prefs.setAutoStart(this, checked)
            updateTimeRows()
            AlarmScheduler.reschedule(this)
            if (checked) ensureExactAlarmPermission()
        }
        swAutoStop.setOnCheckedChangeListener { _, checked ->
            Prefs.setAutoStop(this, checked)
            updateTimeRows()
            AlarmScheduler.reschedule(this)
        }

        swAutoScreenOff.isChecked = Prefs.autoScreenOff(this)
        swAutoScreenOff.setOnCheckedChangeListener { _, checked ->
            Prefs.setAutoScreenOff(this, checked)
            if (checked && !ScreenLocker.isEnabled(this)) {
                ScreenLocker.requestAdmin(this)
            }
        }

        swOfflineTranscribe = findViewById(R.id.swOfflineTranscribe)
        swOfflineTranscribe.isChecked = Prefs.offlineTranscribe(this)
        swOfflineTranscribe.setOnCheckedChangeListener { _, checked ->
            Prefs.setOfflineTranscribe(this, checked)
            if (checked) OfflineTranscriberWorker.submit(this)
        }

        swAutoUpdate.isChecked = Prefs.autoUpdate(this)
        swAutoUpdate.setOnCheckedChangeListener { _, checked ->
            Prefs.setAutoUpdate(this, checked)
        }

        val versionName = UpdateChecker.installedVersionName(this)
        findViewById<TextView>(R.id.tvVersionNow).text = "v$versionName"
        findViewById<TextView>(R.id.tvVersionFooter).text = "梦话 $versionName · 本地版"
        tvUpdateStatus.text = lastCheckText()
        tvUpdateChannel.text = channelLabel()

        findViewById<View>(R.id.rowCheckUpdate).setOnClickListener { startCheckUpdate() }
        findViewById<View>(R.id.rowUpdateChannel).setOnClickListener { showUpdateChannelDialog() }

        findViewById<View>(R.id.rowPrivacy).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(R.string.settings_privacy_row)
                .setMessage(R.string.settings_privacy_tip)
                .setPositiveButton(R.string.dialog_confirm, null)
                .show()
        }
        findViewById<View>(R.id.rowClear).setOnClickListener { confirmClear() }
    }

    private fun updateTimeRows() {
        val startEnabled = swAutoStart.isChecked
        val stopEnabled = swAutoStop.isChecked
        rowStartTime.isEnabled = startEnabled
        rowStartTime.alpha = if (startEnabled) 1f else 0.45f
        rowStopTime.isEnabled = stopEnabled
        rowStopTime.alpha = if (stopEnabled) 1f else 0.45f
    }

    private fun pickTime(current: Int, onPicked: (Int) -> Unit) {
        TimePickerDialog(
            this,
            { _, hour, minute -> onPicked(hour * 60 + minute) },
            current / 60,
            current % 60,
            true
        ).show()
    }

    private fun minuteText(minute: Int): String =
        String.format(Locale.getDefault(), "%02d:%02d", minute / 60, minute % 60)

    private fun sensitivityLabel(value: Int): String = when {
        value <= -44 -> getString(R.string.settings_sensitivity_high)
        value >= -32 -> getString(R.string.settings_sensitivity_low)
        else -> getString(R.string.settings_sensitivity_mid)
    }

    private fun showSensitivityDialog() {
        val values = intArrayOf(-30, -38, -45)
        val labels = arrayOf(
            getString(R.string.settings_sensitivity_low),
            getString(R.string.settings_sensitivity_mid),
            getString(R.string.settings_sensitivity_high)
        )
        val current = values.indexOfFirst { it == Prefs.thresholdDb(this) }.coerceAtLeast(1)
        AlertDialog.Builder(this)
            .setTitle(R.string.dialog_sensitivity)
            .setSingleChoiceItems(labels, current) { dialog, which ->
                Prefs.setThresholdDb(this, values[which])
                tvSensitivity.text = sensitivityLabel(values[which])
                dialog.dismiss()
            }
            .setNegativeButton(R.string.dialog_cancel, null)
            .show()
    }

    private fun keepDaysLabel(days: Int): String =
        if (days <= 0) getString(R.string.settings_keep_forever)
        else getString(R.string.settings_keep_days_value, days)

    private fun showKeepDaysDialog() {
        val values = intArrayOf(7, 30, 90, 0)
        val labels = arrayOf("7 天", "30 天", "90 天", getString(R.string.settings_keep_forever))
        val current = values.indexOfFirst { it == Prefs.keepDays(this) }.coerceAtLeast(1)
        AlertDialog.Builder(this)
            .setTitle(R.string.dialog_keep_days)
            .setSingleChoiceItems(labels, current) { dialog, which ->
                Prefs.setKeepDays(this, values[which])
                tvKeepDays.text = keepDaysLabel(values[which])
                dialog.dismiss()
            }
            .setNegativeButton(R.string.dialog_cancel, null)
            .show()
    }

    private fun ensureExactAlarmPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = getSystemService(AlarmManager::class.java)
            if (!alarmManager.canScheduleExactAlarms()) {
                AlertDialog.Builder(this)
                    .setTitle("允许精确闹钟")
                    .setMessage("为了准点自动开始监测，需要允许梦话使用精确闹钟。否则系统可能延迟执行。")
                    .setPositiveButton("去设置") { _, _ ->
                        runCatching {
                            startActivity(
                                Intent(
                                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                    Uri.parse("package:$packageName")
                                )
                            )
                        }
                    }
                    .setNegativeButton(R.string.dialog_cancel, null)
                    .show()
            }
        }
    }

    private fun refreshStorage() {
        lifecycleScope.launch {
            val size = withContext(Dispatchers.IO) { storageSize() }
            val mb = size / 1024.0 / 1024.0
            tvStorageUsed.text = String.format(Locale.getDefault(), "%.1f MB", mb)
        }
    }

    private fun storageSize(): Long {
        val dir = getExternalFilesDir("recordings") ?: return 0L
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun lastCheckText(): String {
        val last = Prefs.lastUpdateCheck(this)
        if (last <= 0) return getString(R.string.settings_update_never)
        val format = java.text.SimpleDateFormat("M月d日 HH:mm", Locale.getDefault())
        return getString(R.string.settings_update_last, format.format(java.util.Date(last)))
    }

    private fun startCheckUpdate() {
        if (Prefs.updateUrl(this).isBlank()) {
            showUpdateChannelDialog(firstTime = true)
            return
        }
        tvUpdateStatus.text = getString(R.string.settings_update_checking)
        UpdateManager.checkNow(this) { result ->
            if (isFinishing || isDestroyed) return@checkNow
            result.onSuccess { manifest ->
                if (manifest == null) {
                    tvUpdateStatus.text = getString(R.string.settings_update_latest)
                    Toast.makeText(this, R.string.settings_update_latest, Toast.LENGTH_SHORT).show()
                } else {
                    tvUpdateStatus.text = getString(R.string.settings_update_found, manifest.versionName)
                    showUpdateDialog(manifest)
                }
            }.onFailure { error ->
                tvUpdateStatus.text = getString(R.string.settings_update_failed)
                Toast.makeText(this, "检查更新失败：${error.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showUpdateChannelDialog(firstTime: Boolean = false) {
        val input = EditText(this).apply {
            setText(Prefs.updateUrl(this@SettingsActivity))
            hint = "github:用户名/仓库名 或 https://…/update.json"
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(context, R.color.text_tertiary))
            minLines = 2
        }
        val container = FrameLayout(this).apply {
            setPadding(48, 20, 48, 0)
            addView(input)
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("更新通道")
            .setMessage("填 GitHub 仓库：github:用户名/仓库名（读取最新 Release 的 APK）；也可以填 update.json 地址。留空则关闭在线检查。")
            .setView(container)
            .setPositiveButton("保存", null)
            .setNegativeButton("取消", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = input.text.toString().trim()
                val isHttp = value.startsWith("http://") || value.startsWith("https://")
                val isGitHub = GitHubReleases.parseRepo(value) != null
                if (value.isNotEmpty() && !isHttp && !isGitHub) {
                    Toast.makeText(
                        this,
                        "请填 github:用户名/仓库名，或以 http:// / https:// 开头的清单地址",
                        Toast.LENGTH_SHORT
                    ).show()
                    return@setOnClickListener
                }
                Prefs.setUpdateUrl(this, value)
                tvUpdateChannel.text = channelLabel()
                tvUpdateStatus.text = lastCheckText()
                dialog.dismiss()
                if (value.isNotBlank() && firstTime) startCheckUpdate()
            }
        }
        dialog.show()
    }

    private fun channelLabel(): String {
        val value = Prefs.updateUrl(this)
        if (value.isBlank()) return getString(R.string.settings_update_channel_none)
        val repo = GitHubReleases.parseRepo(value)
        return if (repo != null) "GitHub · $repo" else getString(R.string.settings_update_channel_set)
    }

    private fun showUpdateDialog(manifest: UpdateManifest) {
        val size = manifest.sizeBytes?.let {
            String.format(Locale.getDefault(), "%.1f MB", it / 1024.0 / 1024.0)
        } ?: "未知大小"
        val notes = manifest.notes.ifBlank { "包含体验优化与问题修复。" }

        AlertDialog.Builder(this)
            .setTitle("发现新版本 ${manifest.versionName}")
            .setMessage("$notes\n\n安装包 $size，下载完成后需在系统弹窗中确认安装。")
            .setPositiveButton("立即更新") { _, _ -> downloadAndInstall(manifest) }
            .setNegativeButton("稍后", null)
            .setNeutralButton("跳过此版本") { _, _ ->
                Prefs.setSkippedVersionCode(this, manifest.versionCode)
            }
            .show()
    }

    private fun downloadAndInstall(manifest: UpdateManifest) {
        if (!ApkInstaller.canInstall(this)) {
            showInstallPermissionDialog()
            return
        }

        val progress = AlertDialog.Builder(this)
            .setTitle("正在下载 ${manifest.versionName}")
            .setMessage("0%")
            .setCancelable(false)
            .create()
        progress.show()

        UpdateManager.download(this, manifest, { percent ->
            if (!isFinishing) progress.setMessage("$percent%")
        }) { result ->
            progress.dismiss()
            if (isFinishing || isDestroyed) return@download
            result.onSuccess { file -> startInstall(file) }
                .onFailure {
                    Toast.makeText(this, "下载失败：${it.message}", Toast.LENGTH_LONG).show()
                }
        }
    }

    private fun showInstallPermissionDialog() {
        AlertDialog.Builder(this)
            .setTitle("需要安装权限")
            .setMessage("请允许「梦话」安装未知应用，返回后再次点“立即更新”。")
            .setPositiveButton("去设置") { _, _ -> ApkInstaller.openPermissionSettings(this) }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun startInstall(file: File) {
        if (!ApkInstaller.canInstall(this)) {
            showInstallPermissionDialog()
            return
        }
        runCatching { ApkInstaller.install(this, file) }
            .onSuccess {
                Prefs.clearPendingUpdate(this)
                com.menghua.app.util.Notifications.cancelUpdate(this)
                Toast.makeText(this, "请在系统弹窗中确认安装", Toast.LENGTH_LONG).show()
            }
            .onFailure {
                Toast.makeText(this, "无法启动安装：${it.message}", Toast.LENGTH_LONG).show()
            }
    }

    private fun confirmClear() {
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_clear)
            .setMessage(R.string.settings_clear_confirm)
            .setPositiveButton(R.string.dialog_confirm) { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        runCatching { getExternalFilesDir("recordings")?.deleteRecursively() }
                        repo.clearAll()
                    }
                    refreshStorage()
                    Toast.makeText(this@SettingsActivity, R.string.settings_clear_done, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.dialog_cancel, null)
            .show()
    }
}
