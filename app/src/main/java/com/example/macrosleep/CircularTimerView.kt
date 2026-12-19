package com.example.macrosleep

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator

class CircularTimerView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var animatedProgress = 0f
    private var targetProgress = 0f
    private var timeText = "00:00"
    private var statusText = "جاهز"
    private var trackColor = Color.parseColor("#232B3D")
    private var arcColor = Color.parseColor("#7C9BFF")
    private var targetArcColor = arcColor
    private var primaryTextColor = Color.WHITE
    private var secondaryTextColor = Color.parseColor("#94A3B8")

    private var progAnim: ValueAnimator? = null
    private var colAnim: ValueAnimator? = null
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; isFakeBoldText = true; fontFeatureSettings = "tnum"
    }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val rect = RectF()

    fun setBaseColors(track: Int, mainTxt: Int, subTxt: Int) {
        trackColor = track; primaryTextColor = mainTxt; secondaryTextColor = subTxt; invalidate()
    }

    fun updateState(remainingSec: Int, totalSec: Int, label: String, desiredArcColor: Int, immediate: Boolean = false) {
        val newProg = if (totalSec > 0) (remainingSec.toFloat() / totalSec.toFloat()).coerceIn(0f, 1f) else 0f
        timeText = String.format("%02d:%02d", remainingSec / 60, remainingSec % 60)
        statusText = label

        if (immediate || !AnimUtil.animationsEnabled(context)) {
            animatedProgress = newProg; targetProgress = newProg
            arcColor = desiredArcColor; targetArcColor = desiredArcColor
            invalidate(); return
        }

        if (kotlin.math.abs(newProg - targetProgress) > 0.001f) {
            targetProgress = newProg
            progAnim?.cancel()
            progAnim = ValueAnimator.ofFloat(animatedProgress, targetProgress).apply {
                duration = 360L; interpolator = DecelerateInterpolator()
                addUpdateListener { animatedProgress = it.animatedValue as Float; invalidate() }
                start()
            }
        }
        if (desiredArcColor != targetArcColor) {
            val from = arcColor; targetArcColor = desiredArcColor
            colAnim?.cancel()
            colAnim = ValueAnimator.ofObject(ArgbEvaluator(), from, desiredArcColor).apply {
                duration = 280L
                addUpdateListener { arcColor = it.animatedValue as Int; invalidate() }
                start()
            }
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        val size = minOf(width, height).toFloat(); if (size <= 0f) return
        val stroke = 10f * d
        val pad = stroke / 2f + 6f * d
        val left = (width - size) / 2f + pad; val top = (height - size) / 2f + pad
        rect.set(left, top, left + size - pad * 2f, top + size - pad * 2f)

        trackPaint.strokeWidth = stroke; trackPaint.color = trackColor
        canvas.drawOval(rect, trackPaint)

        if (animatedProgress > 0.002f) {
            arcPaint.strokeWidth = stroke; arcPaint.color = arcColor
            canvas.drawArc(rect, -90f, 360f * animatedProgress, false, arcPaint)
        }

        val sd = resources.displayMetrics.scaledDensity
        timePaint.textSize = 30f * sd; timePaint.color = primaryTextColor
        canvas.drawText(timeText, width / 2f, height / 2f + 4f * d, timePaint)

        subPaint.textSize = 12f * sd; subPaint.color = secondaryTextColor
        canvas.drawText(statusText, width / 2f, height / 2f + 26f * d, subPaint)
    }
}
