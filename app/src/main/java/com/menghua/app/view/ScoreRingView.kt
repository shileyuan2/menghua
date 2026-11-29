package com.menghua.app.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import com.menghua.app.data.SleepScore
import kotlin.math.min

/**
 * 首页与报告页的评分圆环。分数为 null 时显示占位。
 */
class ScoreRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xFFE2D7C6.toInt()
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x22C0392B
    }
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xFFC0392B.toInt()
        strokeCap = Paint.Cap.ROUND
    }
    private val scorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF1D1B18.toInt()
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("serif", Typeface.BOLD)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF6F655A.toInt()
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()

    private var score: Int? = null
    private var label: String = ""
    private var showLabelChip = true

    fun setScore(value: Int?, text: String? = null) {
        score = value
        label = text ?: value?.let { "睡眠评分 · ${SleepScore.label(it)}" } ?: "等待记录"
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val defaultSize = dp(220).toInt()
        val width = resolveSize(defaultSize, widthMeasureSpec)
        val height = resolveSize(defaultSize, heightMeasureSpec)
        val size = min(width, height)
        setMeasuredDimension(size, size)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val stroke = dp(10)
        val radius = min(width, height) / 2f - stroke - dp(6)
        val centerRect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)

        trackPaint.strokeWidth = stroke
        canvas.drawCircle(cx, cy, radius, trackPaint)

        val value = score
        if (value != null) {
            val sweep = 360f * value.coerceIn(0, 100) / 100f
            glowPaint.strokeWidth = stroke * 2.2f
            canvas.drawArc(centerRect, -90f, sweep, false, glowPaint)
            progressPaint.strokeWidth = stroke
            canvas.drawArc(centerRect, -90f, sweep, false, progressPaint)
        }

        scorePaint.textSize = if (value == null) {
            min(sp(40), width * 0.30f)
        } else {
            min(sp(54), width * 0.36f)
        }
        canvas.drawText(value?.toString() ?: "--", cx, cy + scorePaint.textSize / 3f, scorePaint)

        labelPaint.textSize = min(sp(13), width * 0.09f)
        canvas.drawText(label, cx, cy + scorePaint.textSize / 2f + dp(22), labelPaint)
    }

    private fun dp(value: Number): Float = value.toFloat() * resources.displayMetrics.density
    private fun sp(value: Number): Float = value.toFloat() * resources.displayMetrics.scaledDensity
}
