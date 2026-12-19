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
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var minVal = 1
    private var maxVal = 60
    private var currentVal = 10
    private var isDark = true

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

    fun setDarkMode(dark: Boolean) {
        isDark = dark
        invalidate()
    }

    fun setConfig(min: Int, max: Int, value: Int) {
        minVal = min
        maxVal = max
        currentVal = value.coerceIn(minVal, maxVal)
        invalidate()
    }

    fun setValue(value: Int) {
        val clamped = value.coerceIn(minVal, maxVal)
        if (clamped != currentVal) {
            currentVal = clamped
            invalidate()
        }
    }

    fun getValue(): Int = currentVal

    private fun animateHold(holding: Boolean) {
        holdAnimator?.cancel()
        val target = if (holding) 1f else 0f
        holdAnimator = ValueAnimator.ofFloat(holdFraction, target).apply {
            duration = if (holding) 180L else 220L
            interpolator = if (holding) OvershootInterpolator(1.6f) else DecelerateInterpolator()
            addUpdateListener {
                holdFraction = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                animateHold(true)
                onScrubStateChanged?.invoke(true)
                updateFromTouch(event.x)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                updateFromTouch(event.x)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                animateHold(false)
                onScrubStateChanged?.invoke(false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun updateFromTouch(touchX: Float) {
        val w = width.toFloat()
        if (w <= 0f) return
        val pad = resources.displayMetrics.density * 6f
        val usable = (w - pad * 2f).coerceAtLeast(1f)
        val ratio = ((touchX - pad) / usable).coerceIn(0f, 1f)
        val newVal = (minVal + Math.round(ratio * (maxVal - minVal))).coerceIn(minVal, maxVal)
        if (newVal != currentVal) {
            currentVal = newVal
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            onValueChanged?.invoke(currentVal)
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val baseHeight = 40f * d
        val maxHeight = 50f * d
        val barHeight = baseHeight + (maxHeight - baseHeight) * holdFraction
        val top = (h - barHeight) / 2f
        val bottom = top + barHeight
        val sidePad = (6f - 4f * holdFraction) * d
        val radius = barHeight / 2f

        trackRect.set(sidePad, top, w - sidePad, bottom)
        trackPaint.color = if (isDark) Color.parseColor("#2C2C2E") else Color.parseColor("#E5E5EA")
        canvas.drawRoundRect(trackRect, radius, radius, trackPaint)

        val ratio = if (maxVal > minVal) {
            (currentVal - minVal).toFloat() / (maxVal - minVal).toFloat()
        } else 0f

        val minFillW = barHeight
        val fullW = trackRect.width()
        val fillW = (minFillW + ratio * (fullW - minFillW)).coerceIn(minFillW, fullW)

        clipPath.reset()
        clipPath.addRoundRect(trackRect, radius, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clipPath)

        fillPaint.color = if (holdFraction > 0.2f) {
            Color.parseColor("#2997FF")
        } else {
            Color.parseColor("#0A84FF")
        }
        fillRect.set(trackRect.left, trackRect.top, trackRect.left + fillW, trackRect.bottom)
        canvas.drawRect(fillRect, fillPaint)

        // علامة المقبض البيضاء داخل شريط الـ iOS
        val knobW = 4.5f * d
        val knobH = barHeight * 0.44f
        val knobRight = trackRect.left + fillW - (9f * d)
        val knobLeft = (knobRight - knobW).coerceAtLeast(trackRect.left + 8f * d)
        val knobTop = (h - knobH) / 2f
        knobRect.set(knobLeft, knobTop, knobLeft + knobW, knobTop + knobH)
        knobPaint.color = Color.argb((210 + (45 * holdFraction)).toInt(), 255, 255, 255)
        canvas.drawRoundRect(knobRect, knobW / 2f, knobW / 2f, knobPaint)

        canvas.restore()
    }
}
