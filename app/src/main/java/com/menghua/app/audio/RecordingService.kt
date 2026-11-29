package com.menghua.app.audio

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.menghua.app.data.RecordRepository
import com.menghua.app.data.SleepScore
import com.menghua.app.data.SoundType
import com.menghua.app.util.Fmt
import com.menghua.app.util.Notifications
import com.menghua.app.util.Prefs
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

object RecordingState {
    @Volatile var isRunning = false
    @Volatile var startedAt = 0L
    @Volatile var nightId = -1L
    @Volatile var eventCount = 0
    @Volatile var dreamCount = 0

    /** 夜间守护：前台服务已提前启动，等待自动开始。 */
    @Volatile var guardActive = false

    fun reset() {
        isRunning = false
        startedAt = 0
        nightId = -1
        eventCount = 0
        dreamCount = 0
    }
}

class RecordingService : Service() {

    private enum class Stage { IDLE, ACTIVE, TAIL }

    private val repo by lazy { RecordRepository.get(this) }
    private val classifier = SoundClassifier()

    @Volatile private var running = false
    /** 只保持前台服务、尚未真正录音。 */
    @Volatile private var guardOnly = false
    private var audioRecord: AudioRecord? = null
    private var recordThread: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var nightId = -1L
    private var startedAt = 0L
    private var sessionStartedAt = 0L
    private var sessionBaseMs = 0L
    private var recordedMsBefore = 0L
    private var sessionCountBefore = 0
    private var thresholdDb = -38
    private var baselineDb = -55.0
    private var frameIndex = 0L

    private val ring = ArrayList<ShortArray>()
    private var stage = Stage.IDLE

    private var writer: WavWriter? = null
    private var activeFile: File? = null
    private var activeStartMs = 0L
    private var activeFrames = 0
    private var activePeakDb = -100f
    private var activeZcrSum = 0.0
    private var activeLowSum = 0.0
    private var activePeriodSum = 0.0
    private var activeFeatureFrames = 0
    private var activePeaks = StringBuilder()
    private var lastPeakFrame = 0

    private var silenceFrames = 0
    private var loudFrames = 0
    private var tailFrames = 0

    private var totalInterferenceMs = 0L
    private var dreamCount = 0
    private var snoreMs = 0L
    private var coughCount = 0
    private var bruxismMs = 0L
    private var noiseMs = 0L

    private var timeline = ArrayList<Int>()
    private var timelineSum = 0.0
    private var timelineCount = 0

    private val finalized = AtomicBoolean(false)
    private var lastNotifyAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Notifications.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_GUARD -> startGuard()
            ACTION_STOP_GUARD -> stopGuardNow()
            ACTION_START -> begin()
            ACTION_STOP -> stopAndFinalize()
            else -> {
                // 系统重启服务时 intent 为空：如果开启了自动监测，就恢复到守护待命
                if (Prefs.autoStart(this)) startGuard() else if (!running) stopSelf()
            }
        }
        return if (guardOnly && !running) START_STICKY else START_NOT_STICKY
    }

    /** 在 App 还可见时先把麦克风前台服务建好，供到点直接开录。 */
    private fun startGuard() {
        if (running || guardOnly) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            stopSelf()
            return
        }
        try {
            startForegroundCompatGuard()
        } catch (t: Throwable) {
            Log.w(TAG, "夜间守护启动失败", t)
            Notifications.showTip(
                this,
                "夜间守护未开启",
                "系统拒绝了后台麦克风服务，请在梦话 App 里手动开始，并允许自启动和后台运行。"
            )
            stopSelf()
            return
        }
        guardOnly = true
        RecordingState.guardActive = true
        broadcastState()
    }

    private fun stopGuardNow() {
        if (running) {
            stopAndFinalize()
            return
        }
        guardOnly = false
        RecordingState.guardActive = false
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        Notifications.cancelRecording(this)
        broadcastState()
        stopSelf()
    }

    private fun begin() {
        if (running) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Notifications.showTip(this, "无法开始监测", "缺少麦克风权限，请打开梦话 App 授权后重试。")
            stopSelf()
            return
        }

        val wasGuard = guardOnly
        try {
            if (wasGuard) {
                // 服务已经在后台以麦克风前台服务运行，这里只更新通知，不再新建 FGS。
                Notifications.updateRecording(this, "正在启动录音…")
            } else {
                startForegroundCompat("正在启动录音…")
            }
        } catch (t: Throwable) {
            Log.w(TAG, "前台录音服务启动失败", t)
            Notifications.showTip(
                this,
                "自动监测未开启",
                "系统拒绝了后台录音。请先打开梦话 App，让“夜间守护”在通知栏待命，再允许自启动和后台运行。"
            )
            if (!wasGuard) stopSelf()
            return
        }
        guardOnly = false
        RecordingState.guardActive = false
        acquireWakeLock()

        // 先按“睡眠日”找回同一夜：同一天晚上多次打开 App，会接着上一段继续记。
        frameIndex = 0
        val start = repo.startOrResumeNight(System.currentTimeMillis())
        nightId = start.nightId
        startedAt = start.nightStartedAt
        sessionStartedAt = System.currentTimeMillis()
        sessionBaseMs = (sessionStartedAt - startedAt).coerceAtLeast(0)
        recordedMsBefore = start.recordedMs
        sessionCountBefore = start.sessionCount

        thresholdDb = Prefs.thresholdDb(this)
        baselineDb = -55.0
        stage = Stage.IDLE
        timeline = ArrayList()
        start.timeline.forEach { timeline.add(it) }
        val timelineBaseSlot = (sessionBaseMs / TIMELINE_SLOT_MS).toInt()
        while (timeline.size < timelineBaseSlot) timeline.add(-80)
        timelineSum = 0.0
        timelineCount = 0
        totalInterferenceMs = start.totalInterferenceMs
        dreamCount = start.dreamCount
        snoreMs = start.snoreMinutes.toLong() * 60_000
        coughCount = start.coughCount
        bruxismMs = start.bruxismMinutes.toLong() * 60_000
        noiseMs = start.noiseMinutes.toLong() * 60_000
        finalized.set(false)
        lastNotifyAt = 0

        RecordingState.isRunning = true
        RecordingState.startedAt = startedAt
        RecordingState.nightId = nightId
        RecordingState.eventCount = start.eventCount
        RecordingState.dreamCount = dreamCount

        running = true
        recordThread = Thread({ recordLoop() }, "menghua-recorder").apply { start() }

        Thread { cleanupOldRecords() }.start()
        broadcastState()
    }

    private fun recordLoop() {
        var record: AudioRecord? = null
        try {
            val minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val bufferBytes = max(minBuffer, FRAME_SAMPLES * 2 * 4)

            record = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferBytes
            )
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                Log.w(TAG, "AudioRecord 初始化失败")
                Notifications.showTip(this, "无法开始监测", "麦克风初始化失败，可能被其他应用占用。")
                running = false
                finalizeSession()
                return
            }
            audioRecord = record
            record.startRecording()

            val frame = ShortArray(FRAME_SAMPLES)
            while (running) {
                val read = record.read(frame, 0, FRAME_SAMPLES)
                if (read <= 0) {
                    if (read == AudioRecord.ERROR_INVALID_OPERATION) break
                    continue
                }
                try {
                    processFrame(frame, read)
                } catch (t: Throwable) {
                    Log.e(TAG, "处理音频帧失败", t)
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "录音循环异常", t)
            if (running) {
                running = false
                Notifications.showTip(this, "监测已中断", "录音过程中出现异常，已保存现有记录。")
            }
        } finally {
            runCatching { record?.stop() }
            runCatching { record?.release() }
            audioRecord = null
        }
    }

    private fun processFrame(frame: ShortArray, count: Int) {
        val feature = classifier.analyze(frame, count)
        val db = feature.db
        frameIndex++

        if (stage == Stage.IDLE) {
            baselineDb = baselineDb * 0.98 + db * 0.02
            if (baselineDb < -70.0) baselineDb = -70.0
            if (baselineDb > -30.0) baselineDb = -30.0
        }

        val threshold = max(thresholdDb.toDouble(), baselineDb + 10.0)
        val loud = db > threshold && feature.rms > 40.0

        // 每 30 秒记录一个时间轴数据点
        timelineSum += db
        timelineCount++
        if (timelineCount >= 300) {
            timeline.add((timelineSum / timelineCount).toInt())
            timelineSum = 0.0
            timelineCount = 0
        }

        when (stage) {
            Stage.IDLE -> {
                pushRing(frame, count)
                if (loud) {
                    loudFrames++
                    if (loudFrames >= MIN_LOUD_FRAMES) startEvent(feature)
                } else {
                    loudFrames = 0
                }
            }

            Stage.ACTIVE -> {
                accumulate(feature)
                writeFrame(frame, count)
                if (loud) {
                    silenceFrames = 0
                } else {
                    silenceFrames++
                    if (silenceFrames >= SILENCE_END_FRAMES) {
                        stage = Stage.TAIL
                        tailFrames = 0
                    }
                }
                if (activeFrames * FRAME_MS >= MAX_EVENT_MS) finishEvent()
            }

            Stage.TAIL -> {
                writeFrame(frame, count)
                if (loud) {
                    stage = Stage.ACTIVE
                    silenceFrames = 0
                } else {
                    tailFrames++
                    if (tailFrames >= TAIL_FRAMES) finishEvent()
                }
            }
        }

        maybeNotify()
    }

    private fun pushRing(frame: ShortArray, count: Int) {
        val copy = ShortArray(count)
        System.arraycopy(frame, 0, copy, 0, count)
        ring.add(copy)
        while (ring.size > PRE_ROLL_FRAMES) ring.removeAt(0)
    }

    private fun startEvent(feature: SoundClassifier.FrameFeature) {
        stage = Stage.ACTIVE
        silenceFrames = 0
        loudFrames = 0
        activePeakDb = -100f
        activeZcrSum = 0.0
        activeLowSum = 0.0
        activePeriodSum = 0.0
        activeFeatureFrames = 0
        activePeaks = StringBuilder()
        lastPeakFrame = 0

        val file = createClipFile()
        activeFile = file
        writer = WavWriter(file, SAMPLE_RATE)

        // 把事件前的 3 秒一起写进去，回放时能听到上下文
        activeFrames = 0
        for (chunk in ring) {
            writer?.write(chunk, chunk.size)
            activeFrames++
        }
        activeStartMs = sessionBaseMs + (frameIndex - ring.size) * FRAME_MS
        ring.clear()
        accumulate(feature)
    }

    private fun writeFrame(frame: ShortArray, count: Int) {
        writer?.write(frame, count)
        activeFrames++
    }

    private fun accumulate(feature: SoundClassifier.FrameFeature) {
        activeZcrSum += feature.zcr
        activeLowSum += feature.lowRatio
        activePeriodSum += feature.periodicity
        activeFeatureFrames++
        if (feature.db > activePeakDb) activePeakDb = feature.db

        lastPeakFrame++
        if (lastPeakFrame >= 10) {
            if (activePeaks.isNotEmpty()) activePeaks.append(",")
            activePeaks.append(activePeakDb.toInt())
            lastPeakFrame = 0
        }
    }

    private fun finishEvent() {
        val w = writer ?: return
        runCatching { w.close() }
        val durationMs = activeFrames * FRAME_MS
        val frames = activeFeatureFrames.coerceAtLeast(1)
        val avgZcr = activeZcrSum / frames
        val avgLow = activeLowSum / frames
        val avgPeriod = activePeriodSum / frames
        val type = classifier.classify(durationMs, avgZcr, avgLow, avgPeriod, activePeakDb)
        val path = activeFile?.absolutePath ?: ""

        if (durationMs >= 500 && activeFile != null) {
            repo.addEvent(
                nightId = nightId,
                type = type,
                startMs = activeStartMs.coerceAtLeast(0),
                durationMs = durationMs,
                peakDb = activePeakDb,
                filePath = path,
                peaks = activePeaks.toString()
            )
            totalInterferenceMs += durationMs
            RecordingState.eventCount++
            when (type) {
                SoundType.DREAM -> {
                    dreamCount++
                    RecordingState.dreamCount = dreamCount
                }
                SoundType.SNORE -> snoreMs += durationMs
                SoundType.COUGH -> coughCount++
                SoundType.BRUXISM -> bruxismMs += durationMs
                else -> noiseMs += durationMs
            }
        } else {
            activeFile?.delete()
        }

        writer = null
        activeFile = null
        stage = Stage.IDLE
        silenceFrames = 0
        loudFrames = 0
        tailFrames = 0
        activeFrames = 0
    }

    private fun maybeNotify() {
        val now = System.currentTimeMillis()
        if (now - lastNotifyAt < 30_000) return
        lastNotifyAt = now
        val elapsed = now - startedAt
        Notifications.updateRecording(
            this,
            "已记录 ${RecordingState.eventCount} 条 · ${Fmt.duration(elapsed)}"
        )
        broadcastState()
    }

    private fun stopAndFinalize() {
        if (!running) {
            stopGuardNow()
            return
        }
        running = false
        runCatching { audioRecord?.stop() }
        Thread({
            runCatching { recordThread?.join(3000) }
            finalizeSession()
        }, "menghua-finalize").start()
    }

    private fun finalizeSession() {
        if (!finalized.compareAndSet(false, true)) return
        if (stage != Stage.IDLE) finishEvent()

        if (timelineCount > 0) {
            timeline.add((timelineSum / timelineCount).toInt())
            timelineSum = 0.0
            timelineCount = 0
        }

        val endedAt = System.currentTimeMillis()
        val sessionDurationMs = (endedAt - sessionStartedAt).coerceAtLeast(0)
        val durationMs = (endedAt - startedAt).coerceAtLeast(0)
        val recordedMs = recordedMsBefore + sessionDurationMs
        val sessionCount = sessionCountBefore + 1
        val previous = runCatching {
            repo.nights(8).filter { it.id != nightId }
        }.getOrDefault(emptyList())

        val result = SleepScore.compute(
            durationMs = recordedMs,
            interferenceMs = totalInterferenceMs,
            startedAt = startedAt,
            previous = previous
        )

        runCatching {
            repo.finishNight(
                nightId = nightId,
                endedAt = endedAt,
                durationMs = durationMs,
                recordedMs = recordedMs,
                sessionCount = sessionCount,
                score = result.score,
                durationScore = result.durationScore,
                qualityScore = result.qualityScore,
                regularityScore = result.regularityScore,
                dreamCount = dreamCount,
                snoreMinutes = (snoreMs / 60_000).toInt(),
                coughCount = coughCount,
                bruxismMinutes = (bruxismMs / 60_000).toInt(),
                noiseMinutes = (noiseMs / 60_000).toInt(),
                timeline = timeline.joinToString(",")
            )
        }

        releaseWakeLock()
        RecordingState.reset()

        if (Prefs.autoStart(this)) {
            // 不退出前台服务：继续保持麦克风“占位”，明晚闹钟才能在后台直接开录。
            guardOnly = true
            RecordingState.guardActive = true
            val minute = Prefs.autoStartMinute(this)
            runCatching {
                Notifications.updateGuard(
                    this,
                    "昨夜已存档；今晚 ${String.format("%02d:%02d", minute / 60, minute % 60)} 自动开始"
                )
            }
            broadcastState()
            return
        }

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        Notifications.cancelRecording(this)
        broadcastState()
        stopSelf()
    }

    private fun broadcastState() {
        sendBroadcast(Intent(ACTION_STATE).setPackage(packageName))
    }

    private fun createClipFile(): File {
        val root = getExternalFilesDir("recordings") ?: File(filesDir, "recordings")
        val day = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        val dir = File(root, day)
        if (!dir.exists()) dir.mkdirs()
        val name = "clip_" + SimpleDateFormat("HHmmss_SSS", Locale.US).format(Date()) + ".wav"
        return File(dir, name)
    }

    private fun cleanupOldRecords() {
        runCatching {
            val keepDays = Prefs.keepDays(this)
            if (keepDays <= 0) return@runCatching
            val root = getExternalFilesDir("recordings") ?: return@runCatching
            val cutoff = System.currentTimeMillis() - keepDays.toLong() * 24 * 60 * 60 * 1000
            root.listFiles()?.forEach { dir ->
                if (dir.isDirectory) {
                    val parsed = runCatching {
                        SimpleDateFormat("yyyyMMdd", Locale.US).parse(dir.name)?.time ?: 0L
                    }.getOrDefault(0L)
                    if (parsed in 1..cutoff) dir.deleteRecursively()
                }
            }
            repo.deleteNightsBefore(cutoff)
        }
    }

    private fun startForegroundCompat(text: String) {
        val notification = Notifications.recording(this, text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                Notifications.RECORDING_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(Notifications.RECORDING_ID, notification)
        }
    }

    private fun startForegroundCompatGuard() {
        val minute = Prefs.autoStartMinute(this)
        val text = "今晚 ${String.format("%02d:%02d", minute / 60, minute % 60)} 自动开始 · 锁屏也会继续"
        val notification = Notifications.guard(this, text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                Notifications.RECORDING_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(Notifications.RECORDING_ID, notification)
        }
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "menghua:recording").apply {
            setReferenceCounted(false)
            acquire(12 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
    }

    override fun onDestroy() {
        running = false
        guardOnly = false
        RecordingState.guardActive = false
        runCatching { audioRecord?.stop() }
        if (nightId > 0 && !finalized.get()) {
            Thread { finalizeSession() }.start()
        }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "RecordingService"
        const val ACTION_GUARD = "com.menghua.action.GUARD"
        const val ACTION_STOP_GUARD = "com.menghua.action.STOP_GUARD"
        const val ACTION_START = "com.menghua.action.START"
        const val ACTION_STOP = "com.menghua.action.STOP"
        const val ACTION_STATE = "com.menghua.RECORDING_STATE"

        const val SAMPLE_RATE = 16000
        private const val FRAME_MS = 100L
        private const val FRAME_SAMPLES = 1600
        private const val PRE_ROLL_FRAMES = 30
        private const val TAIL_FRAMES = 20
        private const val MIN_LOUD_FRAMES = 5
        private const val SILENCE_END_FRAMES = 15
        private const val MAX_EVENT_MS = 60_000L
        private const val TIMELINE_SLOT_MS = 30_000L

        fun start(context: Context) {
            val app = context.applicationContext
            val intent = Intent(app, RecordingService::class.java).setAction(ACTION_START)
            try {
                ContextCompat.startForegroundService(app, intent)
            } catch (t: Throwable) {
                Log.w(TAG, "后台启动录音失败", t)
                Notifications.showTip(
                    app,
                    "自动监测未开启",
                    "系统限制了后台启动录音。请打开梦话 App，让通知栏出现“夜间守护待命”后再试。"
                )
            }
        }

        /** 必须在 App 可见时调用，提前建立麦克风前台服务。 */
        fun startGuard(context: Context) {
            val app = context.applicationContext
            val intent = Intent(app, RecordingService::class.java).setAction(ACTION_GUARD)
            try {
                ContextCompat.startForegroundService(app, intent)
            } catch (t: Throwable) {
                Log.w(TAG, "启动夜间守护失败", t)
                Notifications.showTip(
                    app,
                    "夜间守护未开启",
                    "系统限制了后台麦克风服务，请允许梦话自启动和后台运行。"
                )
            }
        }

        fun stopGuard(context: Context) {
            val app = context.applicationContext
            runCatching {
                app.startService(Intent(app, RecordingService::class.java).setAction(ACTION_STOP_GUARD))
            }
        }

        fun stop(context: Context) {
            val app = context.applicationContext
            runCatching {
                app.startService(Intent(app, RecordingService::class.java).setAction(ACTION_STOP))
            }
        }
    }
}
