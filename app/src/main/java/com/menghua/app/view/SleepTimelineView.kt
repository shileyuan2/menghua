package com.menghua.app.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import com.menghua.app.data.SoundEvent
import kotlin.math.min

/**
 * 整夜睡眠时间轴：声音越大颜色越暖，上方圆点为捕捉到的事件。
 */
class SleepTimelineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val eventPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFC0392B.toInt() }
    private val clipPath = Path()
    private val rect = RectF()

    private var timeline: IntArray = IntArray(0)
    private var events: List<SoundEvent> = emptyList()
    private var durationMs: Long = 0

    fun setData(timeline: IntArray, events: List<SoundEvent>, durationMs: Long) {
        this.timeline = timeline
        this.events = events
        this.durationMs = durationMs
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val barHeight = dp(16)
        val top = height / 2f - barHeight / 2f + dp(6)
        val bottom = top + barHeight
        rect.set(0f, top, width.toFloat(), bottom)

        clipPath.reset()
        clipPath.addRoundRect(rect, barHeight / 2f, barHeight / 2f, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clipPath)

        if (timeline.isEmpty()) {
            barPaint.color = 0xFFE7DDCD.toInt()
            canvas.drawRect(rect, barPaint)
        } else {
            val segWidth = width.toFloat() / timeline.size
            for (i in timeline.indices) {
                barPaint.color = colorForDb(timeline[i])
                canvas.drawRect(
                    i * segWidth,
                    top,
                    (i + 1) * segWidth + 1f,
                    bottom,
                    barPaint
                )
            }
        }
        canvas.restore()

        if (timeline.isEmpty()) {
            barPaint.color = 0xFF9A8E7D.toInt()
            barPaint.textSize = sp(11)
            barPaint.textAlign = Paint.Align.CENTER
            canvas.drawText("暂无时间轴数据", width / 2f, top + barHeight / 2f + dp(4), barPaint)
            return
        }

        // 事件点
        val total = if (durationMs > 0) durationMs.toFloat() else 1f
        val dotRadius = dp(2.5f)
        eventPaint.alpha = 255
        for (event in events) {
            val x = (event.startMs.toFloat() / total).coerceIn(0f, 1f) * width
            canvas.drawCircle(x, top - dp(7), dotRadius, eventPaint)
        }
    }

    private fun colorForDb(db: Int): Int {
        val t = ((db + 60f) / 35f).coerceIn(0f, 1f)
        val quietR = 0xE7
        val quietG = 0xDD
        val quietB = 0xCD
        val warmR = 0xC0
        val warmG = 0x39
        val warmB = 0x2B
        return Color.rgb(
            (quietR + (warmR - quietR) * t).toInt().coerceIn(0, 255),
            (quietG + (warmG - quietG) * t).toInt().coerceIn(0, 255),
            (quietB + (warmB - quietB) * t).toInt().coerceIn(0, 255)
        )
    }

    private fun dp(value: Number): Float = value.toFloat() * resources.displayMetrics.density
    private fun sp(value: Number): Float = value.toFloat() * resources.displayMetrics.scaledDensity
}
