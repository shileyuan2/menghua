package com.menghua.app

import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.menghua.app.data.NightSession
import com.menghua.app.data.RecordRepository
import com.menghua.app.util.Fmt
import com.menghua.app.view.BarChartView
import com.menghua.app.view.TrendChartView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import kotlin.math.roundToInt

class TrendActivity : AppCompatActivity() {

    private val repo by lazy { RecordRepository.get(this) }
    private var days = 7

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_trend)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        BottomNav.bind(this, BottomNav.TREND)
        findViewById<View>(R.id.tvWeek).setOnClickListener {
            days = 7
            load()
        }
        findViewById<View>(R.id.tvMonth).setOnClickListener {
            days = 30
            load()
        }
        load()
    }

    private fun load() {
        findViewById<View>(R.id.tvWeek).isSelected = days == 7
        findViewById<View>(R.id.tvMonth).isSelected = days == 30

        lifecycleScope.launch {
            val nights = withContext(Dispatchers.IO) {
                val start = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                    add(Calendar.DAY_OF_YEAR, -(days - 1))
                }.timeInMillis
                repo.nightsBetween(start, System.currentTimeMillis())
            }
            render(nights)
        }
    }

    private fun render(nights: List<NightSession>) {
        val scoreChart = findViewById<TrendChartView>(R.id.scoreChart)
        val dreamChart = findViewById<BarChartView>(R.id.dreamChart)
        val empty = findViewById<TextView>(R.id.tvEmpty)

        if (nights.isEmpty()) {
            scoreChart.setData(emptyList(), emptyList())
            dreamChart.setData(emptyList(), emptyList())
            empty.visibility = View.VISIBLE
            findViewById<TextView>(R.id.tvAvgScore).text = "--"
            findViewById<TextView>(R.id.tvAvgDuration).text = "--"
            findViewById<TextView>(R.id.tvAvgDream).text = "--"
            return
        }
        empty.visibility = View.GONE

        val labels = nights.map {
            if (days <= 7) Fmt.week(it.startedAt) else Fmt.date(it.startedAt)
        }
        scoreChart.setData(nights.map { it.score }, labels)
        dreamChart.setData(nights.map { it.dreamCount }, labels)

        val avgScore = nights.map { it.score }.average().roundToInt()
        val avgDuration = nights.map { it.durationMs }.average().toLong()
        val avgDream = nights.map { it.dreamCount }.average().roundToInt()

        findViewById<TextView>(R.id.tvAvgScore).text = "$avgScore"
        findViewById<TextView>(R.id.tvAvgDuration).text = Fmt.duration(avgDuration)
        findViewById<TextView>(R.id.tvAvgDream).text = "$avgDream 次"
    }
}
