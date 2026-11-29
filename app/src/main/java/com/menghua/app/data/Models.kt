package com.menghua.app.data

/**
 * 一夜的监测记录。timeline 为整夜每 30 秒的平均分贝值（CSV），用于绘制时间轴。
 */
data class NightSession(
    val id: Long,
    val startedAt: Long,
    val endedAt: Long,
    val durationMs: Long,
    val score: Int,
    val durationScore: Int,
    val qualityScore: Int,
    val regularityScore: Int,
    val dreamCount: Int,
    val snoreMinutes: Int,
    val coughCount: Int,
    val bruxismMinutes: Int,
    val noiseMinutes: Int,
    val timeline: String,
    /** 真正录到声音的累计时长（多次开合 App 时小于 durationMs） */
    val recordedMs: Long = durationMs,
    /** 这一夜一共开了几次监测 */
    val sessionCount: Int = 1
) {
    fun timelineValues(): IntArray {
        if (timeline.isBlank()) return IntArray(0)
        return timeline.split(",").mapNotNull { it.trim().toIntOrNull() }.toIntArray()
    }

    /** 展示用有效时长；老数据没有 recorded_ms 时退回 durationMs */
    fun effectiveRecordedMs(): Long = if (recordedMs > 0) recordedMs else durationMs
}

/**
 * 一次声音事件。type 取值见 [SoundType]。
 */
data class SoundEvent(
    val id: Long,
    val nightId: Long,
    val type: String,
    val startMs: Long,
    val durationMs: Long,
    val peakDb: Float,
    val filePath: String,
    val peaks: String,
    val transcript: String = "",
    val transcriptStatus: String = TranscriptStatus.NONE
) {
    fun peakValues(): FloatArray {
        if (peaks.isBlank()) return FloatArray(0)
        return peaks.split(",").mapNotNull { it.trim().toFloatOrNull() }.toFloatArray()
    }
}

object TranscriptStatus {
    const val NONE = "NONE"
    const val PENDING = "PENDING"
    const val OK = "OK"
    const val EMPTY = "EMPTY"
    const val FAILED = "FAILED"
}

object SoundType {
    const val DREAM = "DREAM"
    const val SNORE = "SNORE"
    const val COUGH = "COUGH"
    const val BRUXISM = "BRUXISM"
    const val NOISE = "NOISE"

    val all = listOf(DREAM, SNORE, COUGH, BRUXISM, NOISE)

    fun label(type: String): String = when (type) {
        DREAM -> "梦话"
        SNORE -> "鼾声"
        COUGH -> "咳嗽"
        BRUXISM -> "磨牙"
        else -> "环境噪音"
    }
}
