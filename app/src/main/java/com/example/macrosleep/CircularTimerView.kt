package com.example.macrosleep

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

class CircularTimerView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var progress = 0f
    private var timeText = "00:00"
    private var statusText = "جاهز"
    private var trackColor = Color.parseColor("#263044")
    private var arcColor = Color.parseColor("#7C9BFF")
    private var primaryTextColor = Color.WHITE
    private var secondaryTextColor = Color.parseColor("#94A3B8")

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
        fontFeatureSettings = "tnum"
    }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val rect = RectF()

    fun setColors(track: Int, arc: Int, mainTxt: Int, subTxt: Int) {
        trackColor = track; arcColor = arc; primaryTextColor = mainTxt; secondaryTextColor = subTxt
        invalidate()
    }

    fun updateState(remainingSec: Int, totalSec: Int, label: String) {
        progress = if (totalSec > 0) (remainingSec.toFloat() / totalSec.toFloat()).coerceIn(0f, 1f) else 0f
        val m = remainingSec / 60
        val s = remainingSec % 60
        timeText = String.format("%02d:%02d", m, s)
        statusText = label
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        val size = minOf(width, height).toFloat()
        if (size <= 0f) return
        val stroke = 9f * d
        val pad = stroke / 2f + 4f * d
        val left = (width - size) / 2f + pad
        val top = (height - size) / 2f + pad
        rect.set(left, top, left + size - pad * 2f, top + size - pad * 2f)

        trackPaint.strokeWidth = stroke
        trackPaint.color = trackColor
        canvas.drawOval(rect, trackPaint)

        if (progress > 0f) {
            arcPaint.strokeWidth = stroke
            arcPaint.color = arcColor
            canvas.drawArc(rect, -90f, 360f * progress, false, arcPaint)
        }

        val sd = resources.displayMetrics.scaledDensity
        timePaint.textSize = 27f * sd
        timePaint.color = primaryTextColor
        canvas.drawText(timeText, width / 2f, height / 2f + 4f * d, timePaint)

        subPaint.textSize = 11.5f * sd
        subPaint.color = secondaryTextColor
        canvas.drawText(statusText, width / 2f, height / 2f + 24f * d, subPaint)
    }
}
