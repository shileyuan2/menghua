package com.menghua.app

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.animation.ValueAnimator
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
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
import com.menghua.app.weather.WeatherInfo
import com.menghua.app.weather.WeatherRepository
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
    private lateinit var tvHeadlinePrefix: TextView
    private lateinit var tvHeadlineCount: TextView
    private lateinit var tvIntro: TextView
    private lateinit var quoteCard: View
    private lateinit var tvQuoteTime: TextView
    private lateinit var tvQuote: TextView
    private lateinit var tvQuoteDur: TextView
    private lateinit var btnPlayQuote: ImageButton
    private lateinit var statDuration: TextView
    private lateinit var statDream: TextView
    private lateinit var statSnore: TextView
    private lateinit var btnToggle: MaterialButton
    private lateinit var autoHint: TextView

    private lateinit var weatherScroll: HorizontalScrollView
    private lateinit var weatherTrack: LinearLayout
    private lateinit var tvWeatherA: TextView
    private lateinit var tvWeatherB: TextView
    private var weatherAnimator: ValueAnimator? = null
    private var weatherLoadedAt = 0L
    private var weatherLoading = false

    private lateinit var tvDailyQuoteLine: TextView
    private lateinit var tvDailyQuoteSub: TextView
    private lateinit var tvDailyQuoteWhisper: TextView
    private lateinit var tvDailyQuoteAuthor: TextView
    private var dailyQuoteIndex = 0

    private data class DailyQuote(
        val first: String,
        val second: String,
        val sub: String,
        val author: String,
        val whisper: String
    )

    private val dailyQuotes = listOf(
        DailyQuote("今夜月明", "人尽望", "不知秋思落谁家", "王建 ·《十五夜望月》", "愿你今夜，睡个好觉。"),
        DailyQuote("但愿人长久", "千里共婵娟", "", "苏轼 ·《水调歌头》", "读完这一句，就把手机放下。"),
        DailyQuote("夜阑卧听风吹雨", "铁马冰河入梦来", "", "陆游 ·《十一月四日风雨大作》", "把今天的念头留在今天，明天再想。"),
        DailyQuote("枕上诗书闲处好", "门前风景雨来佳", "", "李清照 ·《摊破浣溪沙》", "把睡前的时间，留一点给自己。"),
        DailyQuote("人生天地之间", "若白驹之过隙", "忽然而已", "庄子 ·《知北游》", "今晚不赶时间，慢慢睡。"),
        DailyQuote("明月松间照", "清泉石上流", "", "王维 ·《山居秋暝》", "听一会儿心里的水声。"),
        DailyQuote("深林人不知", "明月来相照", "", "王维 ·《竹里馆》", "今夜不必解释什么。"),
        DailyQuote("月出惊山鸟", "时鸣春涧中", "", "王维 ·《鸟鸣涧》", "让山里的安静陪你。"),
        DailyQuote("人闲桂花落", "夜静春山空", "", "王维 ·《鸟鸣涧》", "慢慢呼吸，夜还很长。"),
        DailyQuote("野旷天低树", "江清月近人", "", "孟浩然 ·《宿建德江》", "把心事放远一点。"),
        DailyQuote("移舟泊烟渚", "日暮客愁新", "", "孟浩然 ·《宿建德江》", "今天到此为止。"),
        DailyQuote("荷风送香气", "竹露滴清响", "", "孟浩然 ·《夏日南亭怀辛大》", "闻一闻夜里的凉意。"),
        DailyQuote("海上生明月", "天涯共此时", "", "张九龄 ·《望月怀远》", "同一轮月亮，照着很多人。"),
        DailyQuote("灭烛怜光满", "披衣觉露滋", "", "张九龄 ·《望月怀远》", "月光很满，你可以睡了。"),
        DailyQuote("月落乌啼霜满天", "江枫渔火对愁眠", "", "张继 ·《枫桥夜泊》", "愁先放下，明天再说。"),
        DailyQuote("姑苏城外寒山寺", "夜半钟声到客船", "", "张继 ·《枫桥夜泊》", "钟声远了，睡意会来。"),
        DailyQuote("天阶夜色凉如水", "卧看牵牛织女星", "", "杜牧 ·《秋夕》", "抬头看，星星在。"),
        DailyQuote("银烛秋光冷画屏", "轻罗小扇扑流萤", "", "杜牧 ·《秋夕》", "把夏夜的一点凉收好。"),
        DailyQuote("烟笼寒水月笼沙", "夜泊秦淮近酒家", "", "杜牧 ·《泊秦淮》", "今夜的雾，适合早睡。"),
        DailyQuote("二十四桥明月夜", "玉人何处教吹箫", "", "杜牧 ·《寄扬州韩绰判官》", "远处有箫声，近处有枕头。"),
        DailyQuote("举杯邀明月", "对影成三人", "", "李白 ·《月下独酌》", "一个人也不孤单。"),
        DailyQuote("床前明月光", "疑是地上霜", "", "李白 ·《静夜思》", "月光落下来，像一层薄霜。"),
        DailyQuote("月下飞天镜", "云生结海楼", "", "李白 ·《渡荆门送别》", "梦里可以走很远。"),
        DailyQuote("长安一片月", "万户捣衣声", "", "李白 ·《子夜吴歌》", "很多人和你一样，准备睡了。"),
        DailyQuote("玉阶生白露", "夜久侵罗袜", "", "李白 ·《玉阶怨》", "夜凉了，记得盖好被子。"),
        DailyQuote("却下水晶帘", "玲珑望秋月", "", "李白 ·《玉阶怨》", "看一眼月亮，就睡吧。"),
        DailyQuote("露从今夜白", "月是故乡明", "", "杜甫 ·《月夜忆舍弟》", "想家的时候，月亮最亮。"),
        DailyQuote("星垂平野阔", "月涌大江流", "", "杜甫 ·《旅夜书怀》", "天地很大，今晚先睡好。"),
        DailyQuote("春江潮水连海平", "海上明月共潮生", "", "张若虚 ·《春江花月夜》", "潮水会退，心事也会。"),
        DailyQuote("江畔何人初见月", "江月何年初照人", "", "张若虚 ·《春江花月夜》", "月亮见过很多个夜晚。"),
        DailyQuote("明月别枝惊鹊", "清风半夜鸣蝉", "", "辛弃疾 ·《西江月·夜行黄沙道中》", "夏夜的风，替你关灯。"),
        DailyQuote("稻花香里说丰年", "听取蛙声一片", "", "辛弃疾 ·《西江月·夜行黄沙道中》", "听见蛙声，就听见夏天。"),
        DailyQuote("七八个星天外", "两三点雨山前", "", "辛弃疾 ·《西江月·夜行黄沙道中》", "雨点很小，不用起身。"),
        DailyQuote("醉后不知天在水", "满船清梦压星河", "", "唐珙 ·《题龙阳县青草湖》", "做个清梦，压住星河。"),
        DailyQuote("今夜偏知春气暖", "虫声新透绿窗纱", "", "刘方平 ·《月夜》", "春天来了，夜也暖了。"),
        DailyQuote("更深月色半人家", "北斗阑干南斗斜", "", "刘方平 ·《月夜》", "夜已深，灯可以关了。"),
        DailyQuote("可怜九月初三夜", "露似真珠月似弓", "", "白居易 ·《暮江吟》", "月亮像弓，轻轻挂在天上。"),
        DailyQuote("夜深知雪重", "时闻折竹声", "", "白居易 ·《夜雪》", "雪落得很轻，睡吧。"),
        DailyQuote("已讶衾枕冷", "复见窗户明", "", "白居易 ·《夜雪》", "被子盖好，梦里不冷。"),
        DailyQuote("小楼一夜听春雨", "深巷明朝卖杏花", "", "陆游 ·《临安春雨初霁》", "明天的杏花，等天亮再看。"),
        DailyQuote("明月几时有", "把酒问青天", "", "苏轼 ·《水调歌头》", "月亮不回答，你就先睡。"),
        DailyQuote("起舞弄清影", "何似在人间", "", "苏轼 ·《水调歌头》", "人间也有好梦。"),
        DailyQuote("缺月挂疏桐", "漏断人初静", "", "苏轼 ·《卜算子》", "人静了，心也静了。"),
        DailyQuote("谁见幽人独往来", "缥缈孤鸿影", "", "苏轼 ·《卜算子》", "独处也可以很安稳。"),
        DailyQuote("今宵酒醒何处", "杨柳岸晓风残月", "", "柳永 ·《雨霖铃》", "明早醒来，又是新的一天。"),
        DailyQuote("云中谁寄锦书来", "雁字回时月满西楼", "", "李清照 ·《一剪梅》", "月光满楼，心事轻一点。"),
        DailyQuote("昨夜雨疏风骤", "浓睡不消残酒", "", "李清照 ·《如梦令》", "睡一觉，风就停了。"),
        DailyQuote("知否知否", "应是绿肥红瘦", "", "李清照 ·《如梦令》", "花事交给明天。"),
        DailyQuote("常记溪亭日暮", "沉醉不知归路", "", "李清照 ·《如梦令》", "记得回家的路，也记得睡。"),
        DailyQuote("月明星稀", "乌鹊南飞", "", "曹操 ·《短歌行》", "星星稀了，夜也深了。"),
        DailyQuote("对酒当歌", "人生几何", "", "曹操 ·《短歌行》", "人生很长，今夜先睡。"),
        DailyQuote("星汉灿烂", "若出其里", "", "曹操 ·《观沧海》", "银河很远，枕头很近。"),
        DailyQuote("秋风清", "秋月明", "", "李白 ·《三五七言》", "秋风凉，月色亮。"),
        DailyQuote("相思相见知何日", "此时此夜难为情", "", "李白 ·《三五七言》", "想念的人，梦里见。"),
        DailyQuote("鸡声茅店月", "人迹板桥霜", "", "温庭筠 ·《商山早行》", "天还没亮，再睡一会儿。"),
        DailyQuote("槲叶落山路", "枳花明驿墙", "", "温庭筠 ·《商山早行》", "路上有花，梦里有光。"),
        DailyQuote("月黑雁飞高", "单于夜遁逃", "", "卢纶 ·《塞下曲》", "夜里有风，别怕。"),
        DailyQuote("大漠沙如雪", "燕山月似钩", "", "李贺 ·《马诗》", "月亮像钩，钩住好梦。"),
        DailyQuote("月出皎兮", "佼人僚兮", "", "《诗经·陈风·月出》", "月亮出来，人也温柔。"),
        DailyQuote("蒹葭苍苍", "白露为霜", "", "《诗经·秦风·蒹葭》", "白露落下来，夜就深了。"),
    )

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
        tvHeadlinePrefix = findViewById(R.id.tvHeadlinePrefix)
        tvHeadlineCount = findViewById(R.id.tvHeadlineCount)
        tvIntro = findViewById(R.id.tvIntro)
        quoteCard = findViewById(R.id.quoteCard)
        tvQuoteTime = findViewById(R.id.tvQuoteTime)
        tvQuote = findViewById(R.id.tvQuote)
        tvQuoteDur = findViewById(R.id.tvQuoteDur)
        btnPlayQuote = findViewById(R.id.btnPlayQuote)
        statDuration = findViewById(R.id.statDuration)
        statDream = findViewById(R.id.statDream)
        statSnore = findViewById(R.id.statSnore)
        btnToggle = findViewById(R.id.btnToggle)
        autoHint = findViewById(R.id.autoHint)

        weatherScroll = findViewById(R.id.weatherScroll)
        weatherTrack = findViewById(R.id.weatherTrack)
        tvWeatherA = findViewById(R.id.tvWeatherA)
        tvWeatherB = findViewById(R.id.tvWeatherB)

        tvDailyQuoteLine = findViewById(R.id.tvDailyQuoteLine)
        tvDailyQuoteSub = findViewById(R.id.tvDailyQuoteSub)
        tvDailyQuoteWhisper = findViewById(R.id.tvDailyQuoteWhisper)
        tvDailyQuoteAuthor = findViewById(R.id.tvDailyQuoteAuthor)

        val openReportViews = listOf(
            findViewById<View>(R.id.scoreBlock), tvHeadlinePrefix, tvHeadlineCount, tvIntro
        )
        openReportViews.forEach { it.setOnClickListener { openReport() } }
        quoteCard.setOnClickListener { toggleQuote() }
        btnPlayQuote.setOnClickListener { toggleQuote() }
        btnToggle.setOnClickListener { onToggle() }
        findViewById<TextView>(R.id.btnNextQuote).setOnClickListener {
            if (dailyQuotes.size > 1) {
                var next = dailyQuoteIndex
                while (next == dailyQuoteIndex) {
                    next = kotlin.random.Random.nextInt(dailyQuotes.size)
                }
                dailyQuoteIndex = next
            }
            renderDailyQuote()
        }

        BottomNav.bind(this, BottomNav.HOME)
        renderDailyQuote()
        refreshWeatherIfNeeded()

        // 启动时顺带检查一次更新（有 12 小时节流，不会频繁请求）
        UpdateManager.autoCheck(this)
        armNightGuard()
    }

    override fun onResume() {
        super.onResume()
        maybePromptPendingUpdate()
        armNightGuard()
        if (autoLockPending && Prefs.autoScreenOff(this) &&
            RecordingState.isRunning && ScreenLocker.isEnabled(this)
        ) {
            autoLockPending = false
            ScreenLocker.lockNow(this)
        }
    }

    /**
     * 自动开始必须在 App 还可见时先把麦克风前台服务立起来。
     * Android 14 起后台不能新建麦克风 FGS，否则闹钟响了也会被系统拒绝。
     */
    private fun armNightGuard() {
        if (!Prefs.autoStart(this)) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) return
        RecordingService.startGuard(this)
        btnToggle.postDelayed({ refresh() }, 600)
    }

    override fun onStart() {
        super.onStart()
        refreshWeatherIfNeeded()
        if (!registered) {
            ContextCompat.registerReceiver(
                this,
                stateReceiver,
                IntentFilter().apply {
                    addAction(RecordingService.ACTION_STATE)
                },
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            registered = true
        }
        refresh()
    }

    override fun onStop() {
        stopPlayback()
        weatherAnimator?.cancel()
        weatherAnimator = null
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

        btnToggle.text = if (running) getString(R.string.home_stop) else "开始记录"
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
                    val time = String.format("%02d:%02d", minute / 60, minute % 60)
                    if (RecordingState.guardActive) {
                        "夜间守护已待命 · 今晚 $time 自动开始 · 锁屏也会继续"
                    } else {
                        "今晚 $time 自动开始 · 请保持梦话后台运行"
                    }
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
            setHeadline("还没有 ", "昨夜记录")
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
            setHeadline("你昨晚说了 ", "${night.dreamCount} 段梦话")
        } else {
            setHeadline("你昨晚 ", "一夜安静")
        }

        val whenText = best?.let { "最清晰的一段出现在 ${Fmt.time(night.startedAt + it.startMs)}。" }
            ?: "这一夜没有留下可播放的梦话片段。"
        tvIntro.text = "${Fmt.duration(night.effectiveRecordedMs())}，鼾声 ${night.snoreMinutes} 分钟，梦话 ${night.dreamCount} 段。$whenText"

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

        statDuration.text = Fmt.duration(night.effectiveRecordedMs())
        statDream.text = "${night.dreamCount} 段"
        statSnore.text = "${night.snoreMinutes} 分"

    }

    private fun setHeadline(first: String, second: String) {
        tvHeadlinePrefix.text = first
        tvHeadlineCount.text = second
    }

    private fun renderDailyQuote() {
        val quote = dailyQuotes[dailyQuoteIndex]
        val text = SpannableString("${quote.first}\n${quote.second}")
        val lineBreak = text.indexOf('\n')
        if (lineBreak >= 0) {
            text.setSpan(
                ForegroundColorSpan(ContextCompat.getColor(this, R.color.primary)),
                lineBreak + 1, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        tvDailyQuoteLine.text = text
        tvDailyQuoteSub.text = quote.sub
        tvDailyQuoteSub.visibility = if (quote.sub.isBlank()) View.GONE else View.VISIBLE
        tvDailyQuoteWhisper.text = quote.whisper
        tvDailyQuoteAuthor.text = quote.author
    }

    private fun refreshWeatherIfNeeded() {
        if (weatherLoading) return
        val now = System.currentTimeMillis()
        if (now - weatherLoadedAt < 30 * 60 * 1000L) {
            startWeatherTicker()
            return
        }
        weatherLoading = true
        lifecycleScope.launch {
            val info = WeatherRepository.fetch(this@MainActivity)
            weatherLoading = false
            if (info != null) {
                weatherLoadedAt = System.currentTimeMillis()
                renderWeather(info)
            } else if (weatherLoadedAt == 0L) {
                setWeatherText(fallbackWeatherText())
            }
        }
    }

    private fun renderWeather(info: WeatherInfo) {
        val sb = SpannableStringBuilder()
        appendPlain(sb, "明日 · ")
        appendStrong(sb, info.city)
        sb.append("  ")
        appendStrong(sb, info.condition)
        sb.append("  ")
        appendSpan(sb, "${info.minTemp}–${info.maxTemp}℃", R.color.primary, 1.0f, true)
        sb.append("  ·  建议 ")
        appendStrong(sb, info.advice)
        info.humidity?.let {
            sb.append("  ·  湿度 ")
            appendMeta(sb, "$it%")
        }
        info.sunrise?.let {
            sb.append("  ·  日出 ")
            appendMeta(sb, it)
        }
        info.air?.let {
            sb.append("  ·  空气 ")
            appendMeta(sb, it)
        }
        setWeatherText(sb)
    }

    private fun fallbackWeatherText(): CharSequence =
        "明日天气暂不可用  ·  连上网络后会自动更新本地天气与穿衣建议"

    private fun appendStrong(sb: SpannableStringBuilder, text: String) {
        val start = sb.length
        sb.append(text)
        val end = sb.length
        sb.setSpan(ForegroundColorSpan(ContextCompat.getColor(this, R.color.text_primary)), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(TypefaceSpan("serif"), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(StyleSpan(android.graphics.Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun appendMeta(sb: SpannableStringBuilder, text: String) {
        appendSpan(sb, text, R.color.text_tertiary, 0.84f, true)
    }

    private fun appendPlain(sb: SpannableStringBuilder, text: String) {
        appendSpan(sb, text, R.color.text_secondary, 1.0f, false)
    }

    private fun appendSpan(
        sb: SpannableStringBuilder,
        text: String,
        colorRes: Int,
        sizeScale: Float,
        sans: Boolean
    ) {
        val start = sb.length
        sb.append(text)
        val end = sb.length
        val color = ContextCompat.getColor(this, colorRes)
        sb.setSpan(ForegroundColorSpan(color), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (sizeScale != 1.0f) {
            sb.setSpan(RelativeSizeSpan(sizeScale), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (sans) {
            sb.setSpan(TypefaceSpan("sans-serif"), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(StyleSpan(android.graphics.Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun setWeatherText(text: CharSequence) {
        tvWeatherA.text = text
        tvWeatherB.text = text
        startWeatherTicker()
    }

    private fun startWeatherTicker() {
        weatherAnimator?.cancel()
        weatherAnimator = null
        weatherScroll.post {
            val first = weatherTrack.getChildAt(0) ?: return@post
            val width = first.width
            if (width <= 0) return@post
            weatherScroll.scrollTo(0, 0)
            weatherAnimator = ValueAnimator.ofInt(0, width).apply {
                duration = (width * 18L).coerceIn(12_000L, 30_000L)
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.RESTART
                interpolator = LinearInterpolator()
                addUpdateListener { weatherScroll.scrollTo(it.animatedValue as Int, 0) }
                start()
            }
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
