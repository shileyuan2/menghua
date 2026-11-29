package com.menghua.app.export

import android.content.Context
import android.net.Uri
import com.menghua.app.data.NightSession
import com.menghua.app.data.RecordRepository
import com.menghua.app.data.SleepDay
import com.menghua.app.data.SoundEvent
import com.menghua.app.data.SoundType
import com.menghua.app.data.TranscriptStatus
import com.menghua.app.util.Fmt
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 把指定日期范围内的夜晚打包成一个 ZIP：
 * - summary.csv：一夜一行的汇总
 * - 每个睡眠日一个目录：night.json + 原始 wav 片段（含转写文字）
 *
 * 只读取本机文件，写到用户通过系统文件选择器指定的位置，不上传网络。
 */
object NightExporter {

    data class Result(val nights: Int, val clips: Int)

    private val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA)
    private val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun export(
        context: Context,
        nights: List<NightSession>,
        target: Uri,
        onProgress: (done: Int, total: Int) -> Unit
    ): Result {
        val repo = RecordRepository.get(context)
        val output: OutputStream = context.contentResolver.openOutputStream(target)
            ?: throw IllegalIOException("无法打开目标文件")
        val total = nights.size + nights.sumOf { repo.events(it.id).size }
        var done = 0
        var clips = 0

        ZipOutputStream(BufferedOutputStream(output)).use { zip ->
            val root = "梦话录音存档_${nights.firstOrNull()?.let { day(it.startedAt) } ?: "空"}_${nights.lastOrNull()?.let { day(it.startedAt) } ?: ""}"
            putText(zip, "$root/说明.txt", readme(nights))
            putText(zip, "$root/summary.csv", summary(nights, repo))

            for (night in nights) {
                val dir = "$root/${day(night.startedAt)}"
                val events = repo.events(night.id)
                putText(zip, "$dir/night.json", nightJson(night, events))
                events.forEachIndexed { index, event ->
                    val source = File(event.filePath)
                    if (source.isFile) {
                        val entryName = "$dir/audio/${String.format(Locale.US, "%02d", index + 1)}-${typeKey(event.type)}.wav"
                        runCatching {
                            zip.putNextEntry(ZipEntry(entryName))
                            source.inputStream().use { it.copyTo(zip) }
                            zip.closeEntry()
                            clips++
                        }.onFailure { runCatching { zip.closeEntry() } }
                    }
                    done++
                    onProgress(done, total)
                }
                if (events.isEmpty()) {
                    done++
                    onProgress(done, total)
                }
            }
        }
        return Result(nights.size, clips)
    }

    private fun readme(nights: List<NightSession>): String = buildString {
        appendLine("梦话 · 录音存档")
        appendLine("导出时间：${stamp.format(Date())}")
        appendLine("包含夜晚：${nights.size} 夜")
        if (nights.isNotEmpty()) {
            appendLine("日期范围：${day(nights.first().startedAt)} 至 ${day(nights.last().startedAt)}")
        }
        appendLine()
        appendLine("目录结构：")
        appendLine("  summary.csv        每一夜的睡眠分、时长和声音统计")
        appendLine("  日期/night.json    这一夜的完整指标、时间轴和片段文字")
        appendLine("  日期/audio/*.wav   原始录音片段")
        appendLine()
        appendLine("说明：这些文件来自本机私有目录，导出后请自行妥善保存。")
        appendLine("音频只包含检测到的梦话、鼾声、咳嗽、磨牙和环境噪声片段，不是整夜连续录音。")
    }

    private fun summary(nights: List<NightSession>, repo: RecordRepository): String {
        val header = "日期,开始时间,结束时间,睡眠分,时长评分,质量评分,规律评分,梦话段数,鼾声分钟,咳嗽次数,磨牙分钟,环境噪声分钟,实际录音分钟,监测次数,片段文件数"
        val rows = nights.joinToString("\n") { night ->
            val events = repo.events(night.id)
            listOf(
                day(night.startedAt),
                Fmt.time(night.startedAt),
                Fmt.time(night.endedAt),
                night.score.toString(),
                night.durationScore.toString(),
                night.qualityScore.toString(),
                night.regularityScore.toString(),
                night.dreamCount.toString(),
                night.snoreMinutes.toString(),
                night.coughCount.toString(),
                night.bruxismMinutes.toString(),
                night.noiseMinutes.toString(),
                (night.recordedMs / 60_000L).toString(),
                night.sessionCount.toString(),
                events.count { File(it.filePath).isFile }.toString()
            ).joinToString(",") { csv(it) }
        }
        return header + "\n" + rows + "\n"
    }

    private fun nightJson(night: NightSession, events: List<SoundEvent>): String {
        val root = JSONObject()
        root.put("app", "梦话")
        root.put("sleepDay", SleepDay.key(night.startedAt))
        root.put("date", day(night.startedAt))
        root.put("startedAt", stamp.format(Date(night.startedAt)))
        root.put("endedAt", stamp.format(Date(night.endedAt)))
        root.put("durationMinutes", night.durationMs / 60_000L)
        root.put("recordedMinutes", night.recordedMs / 60_000L)
        root.put("sessionCount", night.sessionCount)
        root.put("score", night.score)
        root.put("durationScore", night.durationScore)
        root.put("qualityScore", night.qualityScore)
        root.put("regularityScore", night.regularityScore)
        root.put("dreamCount", night.dreamCount)
        root.put("snoreMinutes", night.snoreMinutes)
        root.put("coughCount", night.coughCount)
        root.put("bruxismMinutes", night.bruxismMinutes)
        root.put("noiseMinutes", night.noiseMinutes)
        root.put("timeline", night.timeline)

        val array = JSONArray()
        events.forEachIndexed { index, event ->
            array.put(JSONObject().apply {
                put("index", index + 1)
                put("type", event.type)
                put("time", Fmt.time(night.startedAt + event.startMs))
                put("offsetMs", event.startMs)
                put("durationMs", event.durationMs)
                put("peakDb", event.peakDb.toDouble())
                put("transcriptStatus", event.transcriptStatus)
                put("transcript", if (event.transcriptStatus == TranscriptStatus.OK) event.transcript else "")
                put("audio", "${String.format(Locale.US, "%02d", index + 1)}-${typeKey(event.type)}.wav")
            })
        }
        root.put("events", array)
        return root.toString(2)
    }

    private fun putText(zip: ZipOutputStream, name: String, text: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(text.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun day(epoch: Long): String = synchronized(dayFormat) { dayFormat.format(Date(epoch)) }

    private fun typeKey(type: String): String = when (type) {
        SoundType.DREAM -> "dream"
        SoundType.SNORE -> "snore"
        SoundType.COUGH -> "cough"
        SoundType.BRUXISM -> "bruxism"
        else -> "noise"
    }

    private fun csv(value: String): String {
        val clean = value.replace("\"", "\"\"")
        return if (clean.contains(',') || clean.contains('\n')) "\"$clean\"" else clean
    }

    class IllegalIOException(message: String) : Exception(message)
}
