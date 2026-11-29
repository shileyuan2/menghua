package com.menghua.app.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import kotlin.math.max

/**
 * 晨间早报里的“本周评分”小柱图。最后一根为昨夜，用砖红标出。
 */
class WeeklyChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF9A8E7D.toInt()
        textSize = sp(9)
        textAlign = Paint.Align.CENTER
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF6F655A.toInt()
        textSize = sp(8)
        textAlign = Paint.Align.CENTER
    }
    private val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF9A8E7D.toInt()
        textSize = sp(10)
        textAlign = Paint.Align.CENTER
    }

    private var labels: List<String> = emptyList()
    private var scores: List<Int> = emptyList()
    private var highlight = -1

    fun setData(labels: List<String>, scores: List<Int>, highlightIndex: Int = -1) {
        this.labels = labels
        this.scores = scores
        this.highlight = highlightIndex
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (scores.isEmpty()) {
            canvas.drawText("还没有足够的数据", width / 2f, height / 2f + dp(3), emptyPaint)
            return
        }

        val top = dp(10)
        val bottom = height - dp(18)
        val slot = width.toFloat() / scores.size
        val barWidth = minOf(slot * 0.52f, dp(22))
        val maxScore = max(100, scores.maxOrNull() ?: 100)

        for (i in scores.indices) {
            val cx = slot * (i + 0.5f)
            val ratio = (scores[i].toFloat() / maxScore).coerceIn(0.08f, 1f)
            val barBottom = bottom
            val barTop = bottom - (bottom - top) * ratio

            barPaint.color = if (i == highlight) 0xFFC0392B.toInt()
            else Color.argb(120, 0x9A, 0x8E, 0x7D)
            canvas.drawRoundRect(
                cx - barWidth / 2f, barTop, cx + barWidth / 2f, barBottom,
                dp(1.5f), dp(1.5f), barPaint
            )

            if (i < labels.size) {
                labelPaint.color = if (i == highlight) 0xFFC0392B.toInt() else 0xFF9A8E7D.toInt()
                canvas.drawText(labels[i], cx, height - dp(5), labelPaint)
            }
            valuePaint.color = if (i == highlight) 0xFFC0392B.toInt() else 0xFF8A7F72.toInt()
            canvas.drawText(scores[i].toString(), cx, barTop - dp(3), valuePaint)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            resolveSize(dp(320).toInt(), widthMeasureSpec),
            resolveSize(dp(62).toInt(), heightMeasureSpec)
        )
    }

    private fun dp(value: Number): Float = value.toFloat() * resources.displayMetrics.density
    private fun sp(value: Number): Float = value.toFloat() * resources.displayMetrics.scaledDensity
}
