package com.menghua.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaPlayer
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.menghua.app.data.RecordRepository
import com.menghua.app.data.SoundEvent
import com.menghua.app.data.SoundType
import com.menghua.app.transcribe.OfflineTranscriberWorker
import com.menghua.app.ui.ClipAdapter
import com.menghua.app.util.Fmt
import java.io.File

class ClipsActivity : AppCompatActivity() {

    private val repo by lazy { RecordRepository.get(this) }
    private lateinit var adapter: ClipAdapter
    private lateinit var tvCount: TextView
    private lateinit var tvEmpty: TextView

    private var currentNightId = -1L
    private var allEvents: List<SoundEvent> = emptyList()
    private var filterType: String? = null
    private var player: MediaPlayer? = null
    private var playingId = -1L
    private var registered = false

    private val transcriptReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            reloadEvents()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_clips)

        val id = intent.getLongExtra("night_id", -1L)
        val night = if (id > 0) repo.night(id) else repo.latestNight()
        if (night == null) {
            Toast.makeText(this, R.string.toast_report_missing, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        currentNightId = night.id

        allEvents = repo.events(night.id)
        tvCount = findViewById(R.id.tvCount)
        tvEmpty = findViewById(R.id.tvEmpty)
        findViewById<TextView>(R.id.tvNight).text =
            "${Fmt.date(night.startedAt)} ${Fmt.time(night.startedAt)}–${Fmt.time(night.endedAt)}"

        adapter = ClipAdapter(night.startedAt, ::playEvent, ::shareEvent)
        val recycler = findViewById<RecyclerView>(R.id.recyclerClips)
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        // 这是具体某一夜的片段详情：高亮“片段”，但再点“片段”去所有录音的存档列表。
        BottomNav.bind(this, BottomNav.CLIPS, current = null)

        findViewById<View>(R.id.filterAll).setOnClickListener { applyFilter(null) }
        findViewById<View>(R.id.filterDream).setOnClickListener { applyFilter(SoundType.DREAM) }
        findViewById<View>(R.id.filterSnore).setOnClickListener { applyFilter(SoundType.SNORE) }
        findViewById<View>(R.id.filterCough).setOnClickListener { applyFilter(SoundType.COUGH) }
        findViewById<View>(R.id.filterBruxism).setOnClickListener { applyFilter(SoundType.BRUXISM) }
        findViewById<View>(R.id.filterNoise).setOnClickListener { applyFilter(SoundType.NOISE) }

        applyFilter(null)
        OfflineTranscriberWorker.submit(this, currentNightId)
    }

    override fun onStart() {
        super.onStart()
        if (!registered) {
            ContextCompat.registerReceiver(
                this,
                transcriptReceiver,
                IntentFilter(OfflineTranscriberWorker.ACTION_UPDATED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            registered = true
        }
    }

    override fun onStop() {
        stopPlayback()
        if (registered) {
            runCatching { unregisterReceiver(transcriptReceiver) }
            registered = false
        }
        super.onStop()
    }

    private fun reloadEvents() {
        if (currentNightId <= 0) return
        allEvents = repo.events(currentNightId)
        applyFilter(filterType)
    }

    private fun applyFilter(type: String?) {
        filterType = type
        val list = if (type == null) allEvents else allEvents.filter { it.type == type }
        adapter.submit(list)
        tvCount.text = getString(R.string.clips_count, list.size)
        tvEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE

        findViewById<View>(R.id.filterAll).isSelected = type == null
        findViewById<View>(R.id.filterDream).isSelected = type == SoundType.DREAM
        findViewById<View>(R.id.filterSnore).isSelected = type == SoundType.SNORE
        findViewById<View>(R.id.filterCough).isSelected = type == SoundType.COUGH
        findViewById<View>(R.id.filterBruxism).isSelected = type == SoundType.BRUXISM
        findViewById<View>(R.id.filterNoise).isSelected = type == SoundType.NOISE
    }

    private fun playEvent(event: SoundEvent) {
        if (playingId == event.id) {
            stopPlayback()
            return
        }
        stopPlayback()
        val file = File(event.filePath)
        if (!file.exists()) {
            Toast.makeText(this, "音频文件已被清理", Toast.LENGTH_SHORT).show()
            return
        }
        val mp = MediaPlayer()
        try {
            mp.setDataSource(file.absolutePath)
            mp.prepare()
            mp.start()
            player = mp
            playingId = event.id
            adapter.setPlaying(event.id)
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
        playingId = -1
        adapter.setPlaying(-1)
    }

    private fun shareEvent(event: SoundEvent) {
        val file = File(event.filePath)
        if (!file.exists()) {
            Toast.makeText(this, "音频文件已被清理", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "audio/wav"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(
                Intent.EXTRA_TEXT,
                getString(R.string.clips_share_text, SoundType.label(event.type))
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, getString(R.string.clips_share_chooser)))
    }
}
