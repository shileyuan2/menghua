package com.menghua.app

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.view.View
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
import com.menghua.app.audio.RecordingService
import com.menghua.app.audio.RecordingState
import com.menghua.app.data.NightSession
import com.menghua.app.data.RecordRepository
import com.menghua.app.data.SleepScore
import com.menghua.app.data.SoundEvent
import com.menghua.app.data.SoundType
import com.menghua.app.power.ScreenLocker
import com.menghua.app.update.ApkInstaller
import com.menghua.app.update.UpdateManager
import com.menghua.app.util.Fmt
import com.menghua.app.util.Prefs
import com.menghua.app.view.WeeklyChartView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private val repo by lazy { RecordRepository.get(this) }

    private lateinit var tvMastheadDate: TextView
    private lateinit var tvStatus: TextView
    private lateinit var tvScore: TextView
    private lateinit var tvScoreCaption: TextView
    private lateinit var tvPercentile: TextView
    private lateinit var tvStreak: TextView
    private lateinit var tvHeadline1: TextView
    private lateinit var tvHeadline2: TextView
    private lateinit var tvIntro: TextView
    private lateinit var quoteCard: View
    private lateinit var tvQuoteTime: TextView
    private lateinit var tvQuote: TextView
    private lateinit var tvQuoteDur: TextView
    private lateinit var btnPlayQuote: ImageButton
    private lateinit var statDuration: TextView
    private lateinit var statDream: TextView
    private lateinit var statSnore: TextView
    private lateinit var weeklyChart: WeeklyChartView
    private lateinit var tvWeeklySummary: TextView
    private lateinit var tvTip: TextView
    private lateinit var btnToggle: MaterialButton
    private lateinit var autoHint: TextView

    private var quoteEvent: SoundEvent? = null
    private var player: MediaPlayer? = null

    private var registered = false

    /** 用户点了“开始监测”后，等待录音服务真正跑起来再熄屏 */
    private var autoLockPending = false
    private var autoLockRetries = 0

    private val dateStamp = SimpleDateFormat("MM.dd", Locale.getDefault())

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

        tvMastheadDate = findViewById(R.id.tvMastheadDate)
        tvStatus = findViewById(R.id.tvStatus)
        tvScore = findViewById(R.id.tvScore)
        tvScoreCaption = findViewById(R.id.tvScoreCaption)
        tvPercentile = findViewById(R.id.tvPercentile)
        tvStreak = findViewById(R.id.tvStreak)
        tvHeadline1 = findViewById(R.id.tvHeadline1)
        tvHeadline2 = findViewById(R.id.tvHeadline2)
        tvIntro = findViewById(R.id.tvIntro)
        quoteCard = findViewById(R.id.quoteCard)
        tvQuoteTime = findViewById(R.id.tvQuoteTime)
        tvQuote = findViewById(R.id.tvQuote)
        tvQuoteDur = findViewById(R.id.tvQuoteDur)
        btnPlayQuote = findViewById(R.id.btnPlayQuote)
        statDuration = findViewById(R.id.statDuration)
        statDream = findViewById(R.id.statDream)
        statSnore = findViewById(R.id.statSnore)
        weeklyChart = findViewById(R.id.weeklyChart)
        tvWeeklySummary = findViewById(R.id.tvWeeklySummary)
        tvTip = findViewById(R.id.tvTip)
        btnToggle = findViewById(R.id.btnToggle)
        autoHint = findViewById(R.id.autoHint)

        val openReportViews = listOf(
            findViewById<View>(R.id.scoreBlock), tvHeadline1, tvHeadline2, tvIntro
        )
        openReportViews.forEach { it.setOnClickListener { openReport() } }
        quoteCard.setOnClickListener { toggleQuote() }
        btnPlayQuote.setOnClickListener { toggleQuote() }
        btnToggle.setOnClickListener { onToggle() }

        findViewById<View>(R.id.navHome).setOnClickListener { refresh() }
        findViewById<View>(R.id.navReport).setOnClickListener { openReport() }
        findViewById<View>(R.id.navClips).setOnClickListener { openClips() }
        findViewById<View>(R.id.navTrend).setOnClickListener {
            startActivity(Intent(this, TrendActivity::class.java))
        }
        findViewById<View>(R.id.navSettings).setOnClickListener { openSettings() }

        findViewById<ImageView>(R.id.navHomeIcon).setColorFilter(
            ContextCompat.getColor(this, R.color.primary)
        )
        findViewById<TextView>(R.id.navHomeLabel).setTextColor(
            ContextCompat.getColor(this, R.color.primary)
        )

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
        stopPlayback()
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
            .setMessage("安装包已自动下载完成。覆盖安装后，原有睡眠记录、梦话片段与设置都会保留。")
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
            val nights = withContext(Dispatchers.IO) { repo.nights(7) }
            val events = withContext(Dispatchers.IO) {
                latest?.let { repo.events(it.id) } ?: emptyList()
            }
            render(latest, nights, events)
        }
    }

    private fun render(night: NightSession?, nights: List<NightSession>, events: List<SoundEvent>) {
        val running = RecordingState.isRunning
        val now = System.currentTimeMillis()
        tvMastheadDate.text = "${dateStamp.format(Date(now))} / ${Fmt.week(now)}"

        btnToggle.text = if (running) getString(R.string.home_stop) else "今晚开始记录"
        btnToggle.backgroundTintList = ColorStateList.valueOf(
            ContextCompat.getColor(this, if (running) R.color.ink else R.color.primary)
        )

        when {
            running -> {
                tvStatus.text = "● 正在监测 · ${RecordingState.eventCount} 段"
                tvStatus.setTextColor(ContextCompat.getColor(this, R.color.primary))
                autoHint.text = "锁屏后仍在后台记录，不用留在这一页"
            }
            night != null -> {
                tvStatus.text = "昨夜已存档 · 数据仅本机"
                tvStatus.setTextColor(ContextCompat.getColor(this, R.color.text_tertiary))
                autoHint.text = if (Prefs.autoStart(this)) {
                    val minute = Prefs.autoStartMinute(this)
                    "今晚 ${String.format("%02d:%02d", minute / 60, minute % 60)} 自动开始 · 开始后自动熄屏"
                } else {
                    getString(R.string.home_manual_hint)
                }
            }
            else -> {
                tvStatus.text = "设备就绪"
                tvStatus.setTextColor(ContextCompat.getColor(this, R.color.text_tertiary))
                autoHint.text = getString(R.string.home_manual_hint)
            }
        }

        if (night == null || night.durationMs <= 0) {
            tvScore.text = "--"
            tvScoreCaption.text = if (running) "正在记录第一夜" else "昨夜睡眠评分 / 100"
            tvPercentile.text = "等待第一夜"
            tvStreak.text = ""
            tvHeadline1.text = "还没有"
            tvHeadline2.text = "昨夜记录"
            tvIntro.text = if (running) {
                "正在记录第一夜，锁屏后录音与识别都会继续。"
            } else {
                "今晚点下面的按钮，开始第一夜的记录。"
            }
            quoteCard.visibility = View.GONE
            quoteEvent = null
            statDuration.text = "--"
            statDream.text = "--"
            statSnore.text = "--"
            weeklyChart.setData(emptyList(), emptyList(), -1)
            tvWeeklySummary.text = "还没有数据"
            tvTip.text = "把上床时间固定下来，临睡前 30 分钟放下手机。"
            return
        }

        tvScore.text = night.score.toString()
        tvScoreCaption.text = "${Fmt.date(night.startedAt)} · ${SleepScore.label(night.score)} / 100"

        val pct = if (nights.size <= 1) 0
        else (nights.count { it.score < night.score } * 100f / nights.size).toInt()
        tvPercentile.text = if (nights.size <= 1) "本机第一夜" else "高于本机 $pct% 的夜晚"

        val streak = nights.takeWhile { it.score >= 80 }.size
        tvStreak.text = when {
            streak >= 2 -> "连续第 $streak 晚 ≥ 80 分"
            night.score >= 80 -> "昨夜 ≥ 80 分"
            else -> ""
        }

        val dreamEvents = events.filter {
            it.type == SoundType.DREAM && it.filePath.isNotBlank() && File(it.filePath).isFile
        }
        val best = dreamEvents.maxByOrNull { it.peakDb }

        if (night.dreamCount > 0) {
            tvHeadline1.text = "你昨晚说了"
            tvHeadline2.text = "${night.dreamCount} 段梦话"
        } else {
            tvHeadline1.text = "你昨晚"
            tvHeadline2.text = "一夜安静"
        }

        val whenText = best?.let { "最清晰的一段出现在 ${Fmt.time(night.startedAt + it.startMs)}。" }
            ?: "这一夜没有留下可播放的梦话片段。"
        tvIntro.text = "${Fmt.duration(night.durationMs)}，鼾声 ${night.snoreMinutes} 分钟，梦话 ${night.dreamCount} 段。$whenText"

        if (best != null) {
            quoteCard.visibility = View.VISIBLE
            quoteEvent = best
            tvQuoteTime.text = "${Fmt.time(night.startedAt + best.startMs)} / 最清晰片段"
            tvQuote.text = "昨夜最清晰的一段梦话录音，点开听听。"
            tvQuoteDur.text = Fmt.clock(best.durationMs)
        } else {
            quoteCard.visibility = View.GONE
            quoteEvent = null
        }

        statDuration.text = Fmt.duration(night.durationMs)
        statDream.text = "${night.dreamCount} 段"
        statSnore.text = "${night.snoreMinutes} 分"

        val recent = nights.reversed()
        weeklyChart.setData(
            recent.map { Fmt.week(it.startedAt) },
            recent.map { it.score },
            recent.lastIndex
        )
        val avg = if (nights.isEmpty()) 0 else nights.sumOf { it.score } / nights.size
        tvWeeklySummary.text = "昨夜 ${night.score} · 平均 $avg"

        tvTip.text = when {
            avg < 70 -> "本周平均偏低，今晚试着提前 30 分钟上床，房间保持安静。"
            night.snoreMinutes >= 30 -> "鼾声偏多，今晚试着侧卧入睡，并把枕头垫高一点。"
            else -> "把上床时间固定下来，临睡前 30 分钟放下手机。"
        }
    }

    private fun toggleQuote() {
        if (player != null) {
            stopPlayback()
            return
        }
        val event = quoteEvent ?: return
        val file = File(event.filePath)
        if (!file.isFile) {
            Toast.makeText(this, "这段录音已被清理", Toast.LENGTH_SHORT).show()
            return
        }
        val mp = MediaPlayer()
        try {
            mp.setDataSource(file.absolutePath)
            mp.prepare()
            mp.start()
            player = mp
            btnPlayQuote.setImageResource(R.drawable.ic_pause)
            mp.setOnCompletionListener { stopPlayback() }
        } catch (t: Throwable) {
            runCatching { mp.release() }
            Toast.makeText(this, "播放失败", Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopPlayback() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        btnPlayQuote.setImageResource(R.drawable.ic_play)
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
