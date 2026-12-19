package com.example.macrosleep

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator

object AnimUtil {
    fun animationsEnabled(ctx: Context): Boolean {
        return try {
            Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        } catch (_: Exception) { true }
    }

    fun hapticsEnabled(ctx: Context): Boolean {
        return ctx.getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE).getBoolean("haptic_enabled", true)
    }

    fun tick(v: View) {
        if (hapticsEnabled(v.context)) {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun applyPress(v: View, scale: Float = 0.965f) {
        v.setOnTouchListener { view, ev ->
            if (!animationsEnabled(view.context)) return@setOnTouchListener false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> view.animate().scaleX(scale).scaleY(scale).setDuration(95).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.animate().scaleX(1f).scaleY(1f).setDuration(150).setInterpolator(OvershootInterpolator(1.1f)).start()
            }
            false
        }
    }
}
