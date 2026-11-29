package com.menghua.app.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.max
import kotlin.math.min

/**
 * 片段卡片里的迷你波形，数据为事件期间的峰值分贝。
 */
class WaveformView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFF9F5A.toInt()
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2A3548.toInt()
    }
    private var peaks: FloatArray = FloatArray(0)

    fun setPeaks(values: FloatArray) {
        peaks = values
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cy = height / 2f
        if (peaks.isEmpty()) {
            linePaint.strokeWidth = dp(2)
            canvas.drawLine(dp(4), cy, width - dp(4), cy, linePaint)
            return
        }

        val gap = dp(3.5f)
        val barWidth = dp(2.5f)
        val maxBars = max(1, (width / (barWidth + gap)).toInt())
        val count = min(peaks.size, maxBars)
        val totalWidth = count * (barWidth + gap) - gap
        val startX = (width - totalWidth) / 2f
        val maxHeight = height - dp(6)

        for (i in 0 until count) {
            val index = if (peaks.size <= count) i else (i * peaks.size / count)
            val v = peaks[index]
            val ratio = ((v + 70f) / 50f).coerceIn(0.05f, 1f)
            val h = max(dp(3), maxHeight * ratio)
            val left = startX + i * (barWidth + gap)
            val rect = RectF(left, cy - h / 2f, left + barWidth, cy + h / 2f)
            barPaint.alpha = (110 + 145 * ratio).toInt()
            canvas.drawRoundRect(rect, barWidth / 2f, barWidth / 2f, barPaint)
        }
    }

    private fun dp(value: Number): Float = value.toFloat() * resources.displayMetrics.density
}
