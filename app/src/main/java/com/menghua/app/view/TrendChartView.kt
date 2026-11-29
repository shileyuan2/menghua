package com.menghua.app.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.max

/**
 * 睡眠评分折线图，固定 0–100 分刻度。
 */
class TrendChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFF9F5A.toInt()
        strokeWidth = dp(2.5f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF9F5A.toInt() }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x1FFFFFFF
        strokeWidth = dp(1)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF5E6A80.toInt()
        textSize = sp(10)
    }

    private var values: List<Int> = emptyList()
    private var labels: List<String> = emptyList()

    fun setData(values: List<Int>, labels: List<String>) {
        this.values = values
        this.labels = labels
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (values.isEmpty()) return

        val left = dp(30)
        val right = width - dp(8)
        val top = dp(16)
        val bottom = height - dp(26)

        // 横向刻度
        for (v in intArrayOf(40, 60, 80, 100)) {
            val y = bottom - (v / 100f) * (bottom - top)
            canvas.drawLine(left, y, right, y, gridPaint)
            canvas.drawText(v.toString(), dp(2), y + dp(4), textPaint)
        }

        val n = values.size
        val points = ArrayList<Pair<Float, Float>>(n)
        for (i in 0 until n) {
            val x = if (n == 1) (left + right) / 2f
            else left + i * (right - left) / (n - 1f)
            val y = bottom - (values[i].coerceIn(0, 100) / 100f) * (bottom - top)
            points.add(x to y)
        }

        // 面积填充
        val fillPath = Path()
        fillPath.moveTo(points[0].first, bottom)
        for (p in points) fillPath.lineTo(p.first, p.second)
        fillPath.lineTo(points.last().first, bottom)
        fillPath.close()
        fillPaint.shader = LinearGradient(
            0f, top, 0f, bottom,
            intArrayOf(0x66FF9F5A, 0x00FF9F5A),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(fillPath, fillPaint)

        val linePath = Path()
        linePath.moveTo(points[0].first, points[0].second)
        for (i in 1 until n) linePath.lineTo(points[i].first, points[i].second)
        canvas.drawPath(linePath, linePaint)

        for (p in points) canvas.drawCircle(p.first, p.second, dp(2.6f), dotPaint)

        // 横轴标签
        val step = if (n > 7) 4 else 1
        textPaint.textAlign = Paint.Align.CENTER
        for (i in labels.indices) {
            if (i % step != 0) continue
            val x = if (n == 1) (left + right) / 2f
            else left + i * (right - left) / (n - 1f)
            canvas.drawText(labels[i], x, height - dp(6), textPaint)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            resolveSize(dp(320).toInt(), widthMeasureSpec),
            resolveSize(dp(170).toInt(), heightMeasureSpec)
        )
    }

    private fun dp(value: Number): Float = value.toFloat() * resources.displayMetrics.density
    private fun sp(value: Number): Float = value.toFloat() * resources.displayMetrics.scaledDensity
}

/**
 * 梦话次数柱状图。
 */
class BarChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF5E6A80.toInt()
        textSize = sp(10)
        textAlign = Paint.Align.CENTER
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x1FFFFFFF
        strokeWidth = dp(1)
    }

    private var values: List<Int> = emptyList()
    private var labels: List<String> = emptyList()

    fun setData(values: List<Int>, labels: List<String>) {
        this.values = values
        this.labels = labels
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (values.isEmpty()) return

        val left = dp(30)
        val right = width - dp(8)
        val top = dp(18)
        val bottom = height - dp(26)
        val maxValue = max(1, values.maxOrNull() ?: 1)

        canvas.drawLine(left, top, right, top, gridPaint)
        canvas.drawLine(left, bottom, right, bottom, gridPaint)
        canvas.drawText(maxValue.toString(), dp(2), top + dp(4), textPaint.also {
            it.textAlign = Paint.Align.LEFT
        })

        val slot = (right - left) / values.size
        val barWidth = slot * 0.5f
        val step = if (values.size > 7) 4 else 1

        for (i in values.indices) {
            val ratio = values[i].toFloat() / maxValue
            val h = (bottom - top) * ratio
            val cx = left + slot * (i + 0.5f)
            val rectLeft = cx - barWidth / 2f
            val rectRight = cx + barWidth / 2f
            barPaint.color = Color.argb(
                (110 + 120 * ratio).toInt().coerceIn(0, 255),
                0xFF, 0x9F, 0x5A
            )
            val rect = android.graphics.RectF(rectLeft, bottom - max(dp(2), h), rectRight, bottom)
            val radius = barWidth / 2.4f
            canvas.drawRoundRect(rect, radius, radius, barPaint)

            textPaint.textAlign = Paint.Align.CENTER
            if (i % step == 0 && i < labels.size) {
                canvas.drawText(labels[i], cx, height - dp(6), textPaint)
            }
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            resolveSize(dp(320).toInt(), widthMeasureSpec),
            resolveSize(dp(140).toInt(), heightMeasureSpec)
        )
    }

    private fun dp(value: Number): Float = value.toFloat() * resources.displayMetrics.density
    private fun sp(value: Number): Float = value.toFloat() * resources.displayMetrics.scaledDensity
}
