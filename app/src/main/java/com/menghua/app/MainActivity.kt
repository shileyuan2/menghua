package com.menghua.app

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.menghua.app.audio.RecordingService
import com.menghua.app.audio.RecordingState
import com.menghua.app.data.NightSession
import com.menghua.app.data.RecordRepository
import com.menghua.app.data.SleepScore
import com.menghua.app.power.ScreenLocker
import com.menghua.app.update.ApkInstaller
import com.menghua.app.update.UpdateManager
import com.menghua.app.util.Fmt
import com.menghua.app.util.Prefs
import com.menghua.app.view.ScoreRingView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : AppCompatActivity() {

    private val repo by lazy { RecordRepository.get(this) }
    private lateinit var scoreRing: ScoreRingView
    private lateinit var statDuration: TextView
    private lateinit var statDream: TextView
    private lateinit var statSnore: TextView
    private lateinit var statusTitle: TextView
    private lateinit var statusHint: TextView
    private lateinit var statusDot: android.view.View
    private lateinit var btnToggle: MaterialButton
    private lateinit var autoHint: TextView
    private lateinit var statusCard: MaterialCardView

    private var registered = false

    /** 用户点了“开始监测”后，等待录音服务真正跑起来再熄屏 */
    private var autoLockPending = false
    private var autoLockRetries = 0

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refresh()
            if (autoLockPending && RecordingState.isRunning) {
                attemptAutoLock()
            }
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result[Manifest.permission.RECORD_AUDIO] == true) {
            startRecording()
        } else {
            Toast.makeText(this, R.string.perm_mic_required, Toast.LENGTH_LONG).show()
        }
        refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        scoreRing = findViewById(R.id.scoreRing)
        statDuration = findViewById(R.id.statDuration)
        statDream = findViewById(R.id.statDream)
        statSnore = findViewById(R.id.statSnore)
        statusTitle = findViewById(R.id.statusTitle)
        statusHint = findViewById(R.id.statusHint)
        statusDot = findViewById(R.id.statusDot)
        btnToggle = findViewById(R.id.btnToggle)
        autoHint = findViewById(R.id.autoHint)
        statusCard = findViewById(R.id.statusCard)

        statusCard.setOnClickListener { openReport() }
        btnToggle.setOnClickListener { onToggle() }
        findViewById<ImageButton>(R.id.btnSettings).setOnClickListener { openSettings() }

        findViewById<android.view.View>(R.id.navHome).setOnClickListener { refresh() }
        findViewById<android.view.View>(R.id.navReport).setOnClickListener { openReport() }
        findViewById<android.view.View>(R.id.navClips).setOnClickListener { openClips() }
        findViewById<android.view.View>(R.id.navTrend).setOnClickListener {
            startActivity(Intent(this, TrendActivity::class.java))
        }
        findViewById<android.view.View>(R.id.navSettings).setOnClickListener { openSettings() }

        val homeIcon = findViewById<ImageView>(R.id.navHomeIcon)
        findViewById<TextView>(R.id.navHomeLabel).setTextColor(
            ContextCompat.getColor(this, R.color.primary)
        )
        homeIcon.setColorFilter(ContextCompat.getColor(this, R.color.primary))

        // 启动时顺带检查一次更新（有 12 小时节流，不会频繁请求）
        UpdateManager.autoCheck(this)
    }

    override fun onResume() {
        super.onResume()
        maybePromptPendingUpdate()
        if (autoLockPending && Prefs.autoScreenOff(this) &&
            RecordingState.isRunning && ScreenLocker.isEnabled(this)
        ) {
            autoLockPending = false
            ScreenLocker.lockNow(this)
        }
    }

    override fun onStart() {
        super.onStart()
        if (!registered) {
            ContextCompat.registerReceiver(
                this,
                stateReceiver,
                IntentFilter(RecordingService.ACTION_STATE),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            registered = true
        }
        refresh()
    }

    override fun onStop() {
        if (registered) {
            runCatching { unregisterReceiver(stateReceiver) }
            registered = false
        }
        super.onStop()
    }

    private fun onToggle() {
        if (RecordingState.isRunning) {
            RecordingService.stop(this)
            Toast.makeText(this, "正在保存这一夜的数据…", Toast.LENGTH_SHORT).show()
            refresh()
            return
        }
        val missing = ArrayList<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            missing.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            missing.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            startRecording()
        }
    }

    private fun startRecording() {
        autoLockPending = Prefs.autoScreenOff(this)
        autoLockRetries = 0
        RecordingService.start(this)
        btnToggle.postDelayed({ refresh() }, 400)
        btnToggle.postDelayed({ attemptAutoLock() }, 1_500)
    }

    private fun attemptAutoLock() {
        if (!autoLockPending) return
        if (!RecordingState.isRunning) {
            // 服务还在启动，最多重试 5 次
            if (autoLockRetries++ < 5) {
                btnToggle.postDelayed({ attemptAutoLock() }, 1_000)
            }
            return
        }
        if (!ScreenLocker.isEnabled(this)) {
            // 保持 pending：用户从授权页返回后 onResume 会立即熄屏
            showScreenOffPermissionDialog()
            return
        }
        autoLockPending = false
        if (!ScreenLocker.lockNow(this)) {
            showScreenOffPermissionDialog()
        }
    }

    private fun showScreenOffPermissionDialog() {
        AlertDialog.Builder(this)
            .setTitle("开启自动熄屏")
            .setMessage("开始监测后想立刻黑屏，需要先授予「梦话」设备管理权限（仅用于锁屏，不会清除数据或修改密码）。")
            .setPositiveButton("去开启") { _, _ -> ScreenLocker.requestAdmin(this) }
            .setNegativeButton("暂不") { _, _ ->
                autoLockPending = false
                Prefs.setAutoScreenOff(this, false)
            }
            .show()
    }

    private fun maybePromptPendingUpdate() {
        val path = Prefs.pendingApkPath(this) ?: return
        val versionCode = Prefs.pendingVersionCode(this)
        if (versionCode <= 0) return
        if (System.currentTimeMillis() < Prefs.pendingSnoozeUntil(this)) return

        val file = File(path)
        if (!file.exists()) {
            Prefs.clearPendingUpdate(this)
            return
        }

        val versionName = Prefs.pendingVersionName(this) ?: "新版本"
        AlertDialog.Builder(this)
            .setTitle("发现新版本 $versionName")
            .setMessage("安装包已自动下载完成。覆盖安装后，原有睡眠记录与设置都会保留。")
            .setPositiveButton("立即安装") { _, _ -> startInstall(file) }
            .setNegativeButton("稍后提醒") { _, _ ->
                Prefs.setPendingSnoozeUntil(this, System.currentTimeMillis() + 24 * 60 * 60 * 1000L)
            }
            .setNeutralButton("跳过此版本") { _, _ ->
                Prefs.setSkippedVersionCode(this, versionCode)
                Prefs.clearPendingUpdate(this)
                runCatching { file.delete() }
            }
            .show()
    }

    private fun startInstall(file: File) {
        if (!ApkInstaller.canInstall(this)) {
            AlertDialog.Builder(this)
                .setTitle("需要安装权限")
                .setMessage("请在系统设置里允许「梦话」安装未知应用，返回后再点一次“立即安装”。")
                .setPositiveButton("去设置") { _, _ -> ApkInstaller.openPermissionSettings(this) }
                .setNegativeButton("取消", null)
                .show()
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

    private fun refresh() {
        lifecycleScope.launch {
            val latest = withContext(Dispatchers.IO) { repo.latestNight() }
            render(latest)
        }
    }

    private fun render(night: NightSession?) {
        val running = RecordingState.isRunning

        if (night != null && night.durationMs > 0) {
            scoreRing.setScore(night.score, "昨晚睡眠 · ${SleepScore.label(night.score)}")
            statDuration.text = Fmt.duration(night.durationMs)
            statDream.text = "${night.dreamCount} 次"
            statSnore.text = "${night.snoreMinutes} 分钟"
        } else {
            scoreRing.setScore(null, if (running) "正在记录第一夜" else "还没有记录")
            statDuration.text = "--"
            statDream.text = "--"
            statSnore.text = "--"
        }

        btnToggle.text = getString(if (running) R.string.home_stop else R.string.home_start)
        btnToggle.backgroundTintList = ColorStateList.valueOf(
            ContextCompat.getColor(this, if (running) R.color.primary else R.color.primary)
        )

        if (Prefs.autoStart(this)) {
            val minute = Prefs.autoStartMinute(this)
            autoHint.text = getString(
                R.string.home_auto_hint,
                String.format("%02d:%02d", minute / 60, minute % 60)
            )
        } else {
            autoHint.text = getString(R.string.home_manual_hint)
        }

        if (running) {
            val elapsed = System.currentTimeMillis() - RecordingState.startedAt
            statusTitle.text = getString(R.string.home_status_recording, RecordingState.eventCount)
            statusHint.text = "已监测 ${Fmt.duration(elapsed)} · 手机放床头，息屏即可"
            statusDot.backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.primary)
            )
        } else if (night != null) {
            statusTitle.text = "${Fmt.date(night.startedAt)} · ${Fmt.duration(night.durationMs)} · ${night.score} 分"
            statusHint.text = "梦话 ${night.dreamCount} 次 · 点这里查看完整报告"
            statusDot.backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.text_tertiary)
            )
        } else {
            statusTitle.text = getString(R.string.home_status_idle)
            statusHint.text = getString(R.string.home_status_hint)
            statusDot.backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.text_tertiary)
            )
        }
    }

    private fun latestNightId(): Long? {
        val night = repo.latestNight() ?: return null
        return if (night.durationMs > 0) night.id else null
    }

    private fun openReport() {
        val id = latestNightId()
        if (id == null) {
            Toast.makeText(this, R.string.toast_report_missing, Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(Intent(this, NightReportActivity::class.java).putExtra("night_id", id))
    }

    private fun openClips() {
        val id = latestNightId()
        if (id == null) {
            Toast.makeText(this, R.string.toast_report_missing, Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(Intent(this, ClipsActivity::class.java).putExtra("night_id", id))
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }
}
