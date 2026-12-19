package com.example.macrosleep

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import kotlin.math.abs

class IosHoldSwitch @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var isSecondsMode = false
    private var trackCol = Color.parseColor("#1F2636")
    private var thumbCol = Color.parseColor("#334155")
    private var accentCol = Color.parseColor("#7C9BFF")
    private var activeTextCol = Color.WHITE
    private var inactiveTextCol = Color.parseColor("#94A3B8")
    private var thumbRatio = 1f
    private var holdScale = 0f
    private var downX = 0f
    private var startRatio = 1f
    private var isDragging = false
    private var snapAnim: ValueAnimator? = null
    private var holdAnim: ValueAnimator? = null
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; isFakeBoldText = true }
    private val bgRect = RectF()
    private val thumbRect = RectF()
    var onModeChanged: ((Boolean) -> Unit)? = null

    fun setPalette(track: Int, thumb: Int, accent: Int, activeTxt: Int, inactiveTxt: Int) {
        trackCol = track; thumbCol = thumb; accentCol = accent; activeTextCol = activeTxt; inactiveTextCol = inactiveTxt
        invalidate()
    }

    fun setSecondsMode(seconds: Boolean, animate: Boolean = false) {
        isSecondsMode = seconds
        val target = if (seconds) 0f else 1f
        if (animate) animateSnap(target) else { thumbRatio = target; invalidate() }
    }

    private fun animateHold(holding: Boolean) {
        holdAnim?.cancel()
        holdAnim = ValueAnimator.ofFloat(holdScale, if (holding) 1f else 0f).apply {
            duration = if (holding) 150L else 200L
            interpolator = if (holding) OvershootInterpolator(1.4f) else DecelerateInterpolator()
            addUpdateListener { holdScale = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private fun animateSnap(target: Float) {
        snapAnim?.cancel()
        snapAnim = ValueAnimator.ofFloat(thumbRatio, target).apply {
            duration = 220L; interpolator = OvershootInterpolator(1.05f)
            addUpdateListener { thumbRatio = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val d = resources.displayMetrics.density
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                snapAnim?.cancel(); downX = event.x; startRatio = thumbRatio; isDragging = false; animateHold(true); return true
            }
            MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val dx = event.x - downX
                if (abs(dx) > 6f * d) isDragging = true
                val newRatio = (startRatio + dx / (width / 2f).coerceAtLeast(1f)).coerceIn(0f, 1f)
                if ((newRatio < 0.5f) != (thumbRatio < 0.5f)) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                thumbRatio = newRatio; invalidate(); return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false); animateHold(false)
                val targetSec = if (!isDragging) event.x < width / 2f else thumbRatio < 0.5f
                animateSnap(if (targetSec) 0f else 1f)
                if (targetSec != isSecondsMode) {
                    isSecondsMode = targetSec; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onModeChanged?.invoke(isSecondsMode)
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        val w = width.toFloat(); val h = height.toFloat(); if (w <= 0f || h <= 0f) return
        val pad = 3.5f * d
        bgRect.set(0f, 0f, w, h); bgPaint.color = trackCol
        canvas.drawRoundRect(bgRect, h / 2f, h / 2f, bgPaint)

        val thumbW = (w - pad * 2f) / 2f
        val extraPad = (1.5f * (1f - holdScale)) * d
        val thumbLeft = pad + thumbRatio * thumbW
        val thumbTop = pad - (1.5f * holdScale * d)
        val thumbBottom = h - pad + (1.5f * holdScale * d)
        thumbRect.set(thumbLeft + extraPad, thumbTop, thumbLeft + thumbW - extraPad, thumbBottom)
        thumbPaint.color = if (holdScale > 0.2f) accentCol else thumbCol
        val tr = (thumbBottom - thumbTop) / 2f
        canvas.drawRoundRect(thumbRect, tr, tr, thumbPaint)

        textPaint.textSize = 13f * resources.displayMetrics.scaledDensity
        val fm = textPaint.fontMetrics; val textY = h / 2f - (fm.ascent + fm.descent) / 2f
        val secSel = thumbRatio < 0.5f
        textPaint.color = if (secSel) activeTextCol else inactiveTextCol
        canvas.drawText("ثواني", w * 0.25f, textY, textPaint)
        textPaint.color = if (!secSel) activeTextCol else inactiveTextCol
        canvas.drawText("دقائق", w * 0.75f, textY, textPaint)
    }
}
