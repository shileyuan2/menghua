package com.menghua.app.data

import java.util.Calendar

/**
 * 睡眠评分：完全基于麦克风声音的估算，不是医学睡眠分期。
 * 三个支柱：时长 45%、质量（声音干扰）35%、规律（入睡时间稳定性）20%。
 */
object SleepScore {

    data class Result(
        val score: Int,
        val durationScore: Int,
        val qualityScore: Int,
        val regularityScore: Int
    )

    fun label(score: Int): String = when {
        score >= 85 -> "优秀"
        score >= 75 -> "良好"
        score >= 60 -> "一般"
        else -> "偏差"
    }

    /**
     * @param durationMs 有效监测时长
     * @param interferenceMs 所有声音事件的累计时长（同类型不叠加，按事件总和）
     * @param startedAt 开始时间
     * @param previous 之前若干夜（按时间倒序或正序均可）
     */
    fun compute(
        durationMs: Long,
        interferenceMs: Long,
        startedAt: Long,
        previous: List<NightSession>
    ): Result {
        val hours = durationMs / 3_600_000.0
        val durationScore = if (hours <= 0) 0 else (hours / 7.5 * 100).coerceIn(0.0, 100.0).toInt()

        val ratio = if (durationMs <= 0) 0.0 else (interferenceMs.toDouble() / durationMs).coerceIn(0.0, 0.5)
        // 10% 的干扰时长 -> 约 70 分；20% -> 40 分。
        val qualityScore = (100 - ratio * 300).coerceIn(0.0, 100.0).toInt()

        val regularityScore = if (previous.isEmpty()) {
            80
        } else {
            val avgMinute = previous.take(7).map { minuteOfDay(it.startedAt) }.average()
            val diff = circularMinuteDiff(minuteOfDay(startedAt), avgMinute)
            (100 - diff * 1.2).coerceIn(0.0, 100.0).toInt()
        }

        val score = (durationScore * 0.45 + qualityScore * 0.35 + regularityScore * 0.20)
            .coerceIn(0.0, 100.0)
            .toInt()

        return Result(score, durationScore, qualityScore, regularityScore)
    }

    fun minuteOfDay(timestamp: Long): Double {
        val c = Calendar.getInstance().apply { timeInMillis = timestamp }
        return c.get(Calendar.HOUR_OF_DAY) * 60.0 + c.get(Calendar.MINUTE)
    }

    private fun circularMinuteDiff(a: Double, b: Double): Double {
        val raw = kotlin.math.abs(a - b)
        return kotlin.math.min(raw, 1440.0 - raw)
    }
}
