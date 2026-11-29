package com.menghua.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.menghua.app.audio.RecordingState
import com.menghua.app.data.RecordRepository
import com.menghua.app.ui.NightHistoryAdapter
import com.menghua.app.util.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 所有夜晚的录音存档：保留期内的每一夜都能进来回看，不再只有最近一次。 */
class HistoryActivity : AppCompatActivity() {

    private val repo by lazy { RecordRepository.get(this) }
    private lateinit var adapter: NightHistoryAdapter
    private lateinit var tvSubtitle: TextView
    private lateinit var tvEmpty: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)

        tvSubtitle = findViewById(R.id.tvSubtitle)
        tvEmpty = findViewById(R.id.tvEmpty)

        adapter = NightHistoryAdapter(
            eventCounts = emptyMap(),
            onOpenClips = { night ->
                startActivity(
                    Intent(this, ClipsActivity::class.java).putExtra("night_id", night.id)
                )
            },
            onOpenReport = { night ->
                startActivity(
                    Intent(this, NightReportActivity::class.java).putExtra("night_id", night.id)
                )
            }
        )
        findViewById<RecyclerView>(R.id.recyclerHistory).apply {
            layoutManager = LinearLayoutManager(this@HistoryActivity)
            adapter = this@HistoryActivity.adapter
        }
        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        BottomNav.bind(this, BottomNav.CLIPS)
        load()
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        lifecycleScope.launch {
            val data = withContext(Dispatchers.IO) {
                if (!RecordingState.isRunning) {
                    runCatching { repo.consolidateNights() }
                }
                val nights = repo.nights(1000)
                nights to repo.eventCounts()
            }
            val nights = data.first
            val counts = data.second
            adapter = NightHistoryAdapter(
                eventCounts = counts,
                onOpenClips = { night ->
                    startActivity(
                        Intent(this@HistoryActivity, ClipsActivity::class.java)
                            .putExtra("night_id", night.id)
                    )
                },
                onOpenReport = { night ->
                    startActivity(
                        Intent(this@HistoryActivity, NightReportActivity::class.java)
                            .putExtra("night_id", night.id)
                    )
                }
            )
            findViewById<RecyclerView>(R.id.recyclerHistory).adapter = adapter
            adapter.submit(nights)

            val keepDays = Prefs.keepDays(this@HistoryActivity)
            tvSubtitle.text = getString(R.string.history_subtitle, nights.size, keepDays)
            tvEmpty.visibility = if (nights.isEmpty()) View.VISIBLE else View.GONE
        }
    }
}
