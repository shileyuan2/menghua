package com.menghua.app

import android.app.AlertDialog
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.util.Pair
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.menghua.app.audio.RecordingState
import com.menghua.app.data.RecordRepository
import com.menghua.app.data.SleepDay
import com.menghua.app.export.NightExporter
import com.menghua.app.transcribe.OfflineTranscriberWorker
import com.menghua.app.ui.NightHistoryAdapter
import com.menghua.app.util.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** 所有夜晚的录音存档：保留期内的每一夜都能进来回看，不再只有最近一次。 */
class HistoryActivity : AppCompatActivity() {

    private val repo by lazy { RecordRepository.get(this) }
    private lateinit var adapter: NightHistoryAdapter
    private lateinit var tvSubtitle: TextView
    private lateinit var tvEmpty: TextView

    private var pendingStartKey = ""
    private var pendingEndKey = ""

    private val createZip = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) {
            Toast.makeText(this, R.string.export_cancelled, Toast.LENGTH_SHORT).show()
        } else {
            startExport(uri, pendingStartKey, pendingEndKey)
        }
    }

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
        findViewById<View>(R.id.btnExport).setOnClickListener { chooseExportRange() }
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
                    OfflineTranscriberWorker.submit(this@HistoryActivity)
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

    // ---- 按日期打包导出：只写本机或用户在系统选择器里挑的目标（含网盘 App），不上传服务器 ----

    private fun chooseExportRange() {
        lifecycleScope.launch {
            val nights = withContext(Dispatchers.IO) { repo.nights(5000) }
            if (nights.isEmpty()) {
                Toast.makeText(this@HistoryActivity, R.string.export_empty, Toast.LENGTH_SHORT).show()
                return@launch
            }
            val oldest = SleepDay.key(nights.last().startedAt)
            val newest = SleepDay.key(nights.first().startedAt)
            MaterialAlertDialogBuilder(this@HistoryActivity)
                .setTitle(R.string.export_title)
                .setItems(arrayOf(getString(R.string.export_all), getString(R.string.export_pick_range))) { _, which ->
                    if (which == 0) {
                        askFileName(oldest, newest)
                    } else {
                        pickRange(oldest, newest)
                    }
                }
                .setNegativeButton(R.string.dialog_cancel, null)
                .show()
        }
    }

    private fun pickRange(oldest: String, newest: String) {
        val picker = MaterialDatePicker.Builder.dateRangePicker()
            .setTitleText(getString(R.string.export_pick_range))
            .setSelection(Pair(keyToUtc(oldest), keyToUtc(newest)))
            .build()
        picker.addOnPositiveButtonClickListener { range ->
            val start = utcToKey(range.first ?: keyToUtc(oldest))
            val end = utcToKey(range.second ?: keyToUtc(newest))
            askFileName(start, end)
        }
        picker.show(supportFragmentManager, "export-range")
    }

    private fun askFileName(startKey: String, endKey: String) {
        pendingStartKey = startKey
        pendingEndKey = endKey
        createZip.launch("梦话录音存档_${displayKey(startKey)}_至_${displayKey(endKey)}.zip")
    }

    private fun startExport(target: Uri, startKey: String, endKey: String) {
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
        }
        val wrap = android.widget.FrameLayout(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(bar, android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT
            ))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.export_running)
            .setMessage(getString(R.string.export_preparing))
            .setView(wrap)
            .setCancelable(false)
            .create()
        dialog.show()

        lifecycleScope.launch {
            try {
                val nights = withContext(Dispatchers.IO) {
                    repo.nights(5000).filter {
                        val key = SleepDay.key(it.startedAt)
                        key >= startKey && key <= endKey
                    }.sortedBy { it.startedAt }
                }
                if (nights.isEmpty()) {
                    dialog.dismiss()
                    Toast.makeText(this@HistoryActivity, R.string.export_empty_range, Toast.LENGTH_SHORT).show()
                    return@launch
                }

                val totalEstimate = nights.size
                val result = withContext(Dispatchers.IO) {
                    NightExporter.export(this@HistoryActivity, nights, target) { done, total ->
                        runOnUiThread {
                            bar.max = total.coerceAtLeast(1)
                            bar.progress = done
                            dialog.setMessage(getString(R.string.export_progress, done, total, totalEstimate))
                        }
                    }
                }
                dialog.dismiss()
                showDone(result, target)
            } catch (t: Throwable) {
                dialog.dismiss()
                Toast.makeText(
                    this@HistoryActivity,
                    getString(R.string.export_failed, t.message ?: ""),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun showDone(result: NightExporter.Result, uri: Uri) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.export_done_title)
            .setMessage(getString(R.string.export_done_message, result.nights, result.clips))
            .setPositiveButton(R.string.export_share) { _, _ -> shareArchive(uri) }
            .setNegativeButton(R.string.export_done_close, null)
            .show()
    }

    private fun shareArchive(uri: Uri) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(contentResolver, "梦话录音存档", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(Intent.createChooser(send, getString(R.string.export_share))) }
            .onFailure { Toast.makeText(this, R.string.export_no_share_app, Toast.LENGTH_SHORT).show() }
    }

    private fun dp(value: Int): Int = (resources.displayMetrics.density * value).toInt()

    private fun utcToKey(ms: Long): String =
        Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
            .format(DateTimeFormatter.BASIC_ISO_DATE)

    private fun keyToUtc(key: String): Long =
        LocalDate.parse(key, DateTimeFormatter.BASIC_ISO_DATE)
            .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    private fun displayKey(key: String): String =
        "${key.substring(0, 4)}-${key.substring(4, 6)}-${key.substring(6, 8)}"
}
