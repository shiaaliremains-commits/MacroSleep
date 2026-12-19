package com.example.macrosleep

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator

class IosScrubSlider @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var minVal = 1
    private var maxVal = 60
    private var currentVal = 10
    private var trackCol = Color.parseColor("#1F2636")
    private var accentCol = Color.parseColor("#7C9BFF")
    private var holdFraction = 0f
    private var holdAnimator: ValueAnimator? = null
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackRect = RectF()
    private val fillRect = RectF()
    private val knobRect = RectF()
    private val clipPath = Path()
    var onValueChanged: ((Int) -> Unit)? = null
    var onScrubStateChanged: ((Boolean) -> Unit)? = null

    fun setPalette(track: Int, accent: Int) { trackCol = track; accentCol = accent; invalidate() }
    fun setConfig(min: Int, max: Int, value: Int) { minVal = min; maxVal = max; currentVal = value.coerceIn(minVal, maxVal); invalidate() }
    fun setValue(value: Int) { val c = value.coerceIn(minVal, maxVal); if (c != currentVal) { currentVal = c; invalidate() } }

    private fun animateHold(holding: Boolean) {
        holdAnimator?.cancel()
        holdAnimator = ValueAnimator.ofFloat(holdFraction, if (holding) 1f else 0f).apply {
            duration = if (holding) 170L else 210L
            interpolator = if (holding) OvershootInterpolator(1.5f) else DecelerateInterpolator()
            addUpdateListener { holdFraction = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { parent?.requestDisallowInterceptTouchEvent(true); animateHold(true); onScrubStateChanged?.invoke(true); updateFromTouch(event.x); return true }
            MotionEvent.ACTION_MOVE -> { parent?.requestDisallowInterceptTouchEvent(true); updateFromTouch(event.x); return true }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { parent?.requestDisallowInterceptTouchEvent(false); animateHold(false); onScrubStateChanged?.invoke(false); return true }
        }
        return super.onTouchEvent(event)
    }

    private fun updateFromTouch(touchX: Float) {
        val w = width.toFloat(); if (w <= 0f) return
        val pad = resources.displayMetrics.density * 6f
        val ratio = ((touchX - pad) / (w - pad * 2f).coerceAtLeast(1f)).coerceIn(0f, 1f)
        val newVal = (minVal + Math.round(ratio * (maxVal - minVal))).coerceIn(minVal, maxVal)
        if (newVal != currentVal) {
            currentVal = newVal; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            onValueChanged?.invoke(currentVal); invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        val w = width.toFloat(); val h = height.toFloat(); if (w <= 0f || h <= 0f) return
        val barH = (38f + 9f * holdFraction) * d
        val top = (h - barH) / 2f
        val sidePad = (6f - 4f * holdFraction) * d
        val radius = barH / 2f

        trackRect.set(sidePad, top, w - sidePad, top + barH)
        trackPaint.color = trackCol
        canvas.drawRoundRect(trackRect, radius, radius, trackPaint)

        val ratio = if (maxVal > minVal) (currentVal - minVal).toFloat() / (maxVal - minVal).toFloat() else 0f
        val fullW = trackRect.width()
        val fillW = (barH + ratio * (fullW - barH)).coerceIn(barH, fullW)

        clipPath.reset(); clipPath.addRoundRect(trackRect, radius, radius, Path.Direction.CW)
        canvas.save(); canvas.clipPath(clipPath)
        fillPaint.color = accentCol
        fillRect.set(trackRect.left, trackRect.top, trackRect.left + fillW, trackRect.bottom)
        canvas.drawRect(fillRect, fillPaint)

        val knobW = 4f * d; val knobH = barH * 0.44f
        val knobLeft = (trackRect.left + fillW - 9f * d - knobW).coerceAtLeast(trackRect.left + 8f * d)
        knobRect.set(knobLeft, (h - knobH) / 2f, knobLeft + knobW, (h + knobH) / 2f)
        knobPaint.color = Color.argb((215 + (40 * holdFraction)).toInt(), 255, 255, 255)
        canvas.drawRoundRect(knobRect, knobW / 2f, knobW / 2f, knobPaint)
        canvas.restore()
    }
}
