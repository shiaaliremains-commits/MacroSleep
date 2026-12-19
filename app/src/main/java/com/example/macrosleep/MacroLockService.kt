package com.example.macrosleep

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent

class MacroLockService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var lockRunnable: Runnable? = null
    private var isTimerRunning = false

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val currentPackage = event.packageName?.toString() ?: return
        if (currentPackage == "com.android.systemui") return

        val prefs = getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE)
        val isEnabled = prefs.getBoolean("is_enabled", false)
        val targetPackage = prefs.getString("target_package", "") ?: ""
        val minutes = prefs.getInt("minutes", 10)

        if (!isEnabled || targetPackage.isEmpty()) {
            cancelTimer()
            return
        }

        if (currentPackage == targetPackage) {
            if (!isTimerRunning) {
                startTimer(minutes)
            }
        } else {
            cancelTimer()
        }
    }

    private fun startTimer(minutes: Int) {
        cancelTimer()
        isTimerRunning = true
        val delayMillis = minutes * 60 * 1000L

        lockRunnable = Runnable {
            isTimerRunning = false
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (powerManager.isInteractive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            }
        }
        handler.postDelayed(lockRunnable!!, delayMillis)
    }

    private fun cancelTimer() {
        lockRunnable?.let { handler.removeCallbacks(it) }
        lockRunnable = null
        isTimerRunning = false
    }

    override fun onInterrupt() {
        cancelTimer()
    }

    override fun onDestroy() {
        super.onDestroy()
        cancelTimer()
    }
}
