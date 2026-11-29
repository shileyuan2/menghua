package com.menghua.app.audio

import com.menghua.app.data.SoundType
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * 轻量的声音特征提取与事件分类。
 * 只使用时域特征（能量、过零率、低频占比、自相关周期性），适合长时间低功耗运行。
 */
class SoundClassifier {

    data class FrameFeature(
        val db: Float,
        val rms: Double,
        val zcr: Double,
        val lowRatio: Double,
        val periodicity: Double
    )

    private var lowState = 0.0
    private val alpha = 0.0755 // 约 200Hz 的单极点低通，采样率 16kHz

    fun analyze(frame: ShortArray, count: Int): FrameFeature {
        var energy = 0.0
        var lowEnergy = 0.0
        var zeroCross = 0

        for (i in 0 until count) {
            val s = frame[i].toDouble()
            energy += s * s
            lowState += alpha * (s - lowState)
            lowEnergy += lowState * lowState
            if (i > 0 && ((frame[i] >= 0) != (frame[i - 1] >= 0))) zeroCross++
        }

        val rms = sqrt(energy / count.coerceAtLeast(1))
        val db = if (rms < 1e-9) -100f else (20.0 * log10(rms / 32768.0)).toFloat()
        val lowRatio = if (energy < 1e-9) 0.0 else lowEnergy / energy
        val zcr = zeroCross.toDouble() / count.coerceAtLeast(1)

        return FrameFeature(db, rms, zcr, lowRatio, periodicity(frame, count))
    }

    /**
     * 下采样后计算 40–120Hz 区间自相关的最大值，用来识别鼾声的周期性。
     */
    private fun periodicity(frame: ShortArray, count: Int): Double {
        val step = 4
        val size = count / step
        if (size < 120) return 0.0
        val ds = DoubleArray(size)
        for (i in 0 until size) ds[i] = frame[i * step].toDouble()

        var total = 0.0
        for (v in ds) total += v * v
        if (total < 1e-6) return 0.0

        var best = 0.0
        // 16kHz 下采样 4 倍后 40Hz -> lag 100，120Hz -> lag 33
        for (lag in 33..100 step 2) {
            var cross = 0.0
            val limit = size - lag
            for (i in 0 until limit) cross += ds[i] * ds[i + lag]
            val norm = cross / total
            if (norm > best) best = norm
        }
        return best.coerceIn(0.0, 1.0)
    }

    /**
     * 根据累计特征判定事件类型。
     */
    fun classify(
        durationMs: Long,
        avgZcr: Double,
        avgLowRatio: Double,
        avgPeriodicity: Double,
        peakDb: Float
    ): String = when {
        durationMs in 1..1600 && peakDb > -18f -> SoundType.COUGH
        avgLowRatio > 0.45 && avgPeriodicity > 0.30 && durationMs >= 2000 -> SoundType.SNORE
        avgZcr > 0.30 && durationMs >= 1500 -> SoundType.BRUXISM
        durationMs >= 500 && avgZcr in 0.03..0.40 -> SoundType.DREAM
        else -> SoundType.NOISE
    }
}
