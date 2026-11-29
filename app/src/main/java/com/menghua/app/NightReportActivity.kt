package com.menghua.app

import android.content.Intent
import android.os.Bundle
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.menghua.app.data.RecordRepository
import com.menghua.app.data.SleepScore
import com.menghua.app.util.Fmt
import com.menghua.app.view.ScoreRingView
import com.menghua.app.view.SleepTimelineView

class NightReportActivity : AppCompatActivity() {

    private val repo by lazy { RecordRepository.get(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_night_report)

        val id = intent.getLongExtra("night_id", -1L)
        val night = if (id > 0) repo.night(id) else repo.latestNight()
        if (night == null || night.durationMs <= 0) {
            Toast.makeText(this, R.string.toast_report_missing, Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val events = repo.events(night.id)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        BottomNav.bind(this, BottomNav.REPORT)

        findViewById<TextView>(R.id.tvDate).text =
            "${Fmt.dateFull(night.startedAt)} ${Fmt.week(night.startedAt)}"

        val ring = findViewById<ScoreRingView>(R.id.reportRing)
        ring.setScore(night.score, "睡眠评分 · ${SleepScore.label(night.score)}")

        findViewById<TextView>(R.id.pillarDuration).text = night.durationScore.toString()
        findViewById<TextView>(R.id.pillarQuality).text = night.qualityScore.toString()
        findViewById<TextView>(R.id.pillarRegularity).text = night.regularityScore.toString()

        val timeline = findViewById<SleepTimelineView>(R.id.timelineView)
        timeline.setData(night.timelineValues(), events, night.durationMs)

        findViewById<TextView>(R.id.tvStartTime).text = Fmt.time(night.startedAt)
        findViewById<TextView>(R.id.tvEndTime).text = Fmt.time(night.endedAt)

        findViewById<TextView>(R.id.tvDream).text =
            getString(R.string.report_unit_times, night.dreamCount)
        findViewById<TextView>(R.id.tvSnore).text =
            getString(R.string.report_unit_minutes, night.snoreMinutes)
        findViewById<TextView>(R.id.tvCough).text =
            getString(R.string.report_unit_times, night.coughCount)
        findViewById<TextView>(R.id.tvBruxism).text =
            getString(R.string.report_unit_minutes, night.bruxismMinutes)
        findViewById<TextView>(R.id.tvNoise).text =
            getString(R.string.report_unit_minutes, night.noiseMinutes)

        findViewById<com.google.android.material.button.MaterialButton>(R.id.btnClips)
            .setOnClickListener {
                startActivity(
                    Intent(this, ClipsActivity::class.java).putExtra("night_id", night.id)
                )
            }
    }
}
