package com.example.macrosleep

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast

class MacroLockService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var isWatcherRunning = false
    private var isCounting = false
    private var remainingSeconds = 0
    private var awayTicks = 0
    private var currentTrackedPackage = ""

    private val watcherRunnable = object : Runnable {
        override fun run() {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isInteractive) {
                resetCountdown()
                isWatcherRunning = false
                return
            }

            val prefs = getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE)
            val isEnabled = prefs.getBoolean("is_enabled", false)
            val targetPackage = prefs.getString("target_package", "") ?: ""
            val totalSeconds = prefs.getInt("duration_seconds", prefs.getInt("minutes", 10) * 60)
            val showToast = prefs.getBoolean("show_toast", true)

            if (!isEnabled || targetPackage.isEmpty() || totalSeconds <= 0) {
                resetCountdown()
                handler.postDelayed(this, 1000)
                return
            }

            if (currentTrackedPackage != targetPackage) {
                resetCountdown()
                currentTrackedPackage = targetPackage
            }

            val activePkg = getActiveAppPackage()

            if (activePkg == targetPackage) {
                awayTicks = 0
                if (!isCounting) {
                    isCounting = true
                    remainingSeconds = totalSeconds
                    if (showToast) {
                        val label = formatDuration(totalSeconds)
                        Toast.makeText(
                            applicationContext,
                            "Macro Sleep: سيُقفل بعد $label",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } else {
                    remainingSeconds--
                    if (remainingSeconds <= 0) {
                        resetCountdown()
                        if (pm.isInteractive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
                        }
                        isWatcherRunning = false
                        return
                    }
                }
            } else if (activePkg != null) {
                awayTicks++
                if (awayTicks >= 2) {
                    resetCountdown()
                }
            }

            handler.postDelayed(this, 1000)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        ensureWatcherRunning()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        ensureWatcherRunning()
    }

    private fun ensureWatcherRunning() {
        if (!isWatcherRunning) {
            isWatcherRunning = true
            handler.removeCallbacks(watcherRunnable)
            handler.post(watcherRunnable)
        }
    }

    private fun getActiveAppPackage(): String? {
        try {
            val winList = windows
            if (winList != null) {
                for (win in winList) {
                    if (win.type == AccessibilityWindowInfo.TYPE_APPLICATION && (win.isActive || win.isFocused)) {
                        val pkg = win.root?.packageName?.toString()
                        if (!pkg.isNullOrEmpty() && !isIgnoredOverlay(pkg)) {
                            return pkg
                        }
                    }
                }
                for (win in winList) {
                    if (win.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
                        val pkg = win.root?.packageName?.toString()
                        if (!pkg.isNullOrEmpty() && !isIgnoredOverlay(pkg)) {
                            return pkg
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        val rootPkg = rootInActiveWindow?.packageName?.toString()
        if (!rootPkg.isNullOrEmpty() && !isIgnoredOverlay(rootPkg)) {
            return rootPkg
        }
        return null
    }

    private fun isIgnoredOverlay(pkg: String): Boolean {
        return pkg == "com.android.systemui" ||
            pkg == "com.samsung.android.app.cocktailbarservice" ||
            pkg == "com.samsung.android.honeyboard" ||
            pkg.contains("inputmethod") ||
            pkg.contains("keyboard") ||
            pkg == "com.samsung.android.game.gametools" ||
            pkg == "com.samsung.android.permissioncontroller" ||
            pkg == "com.google.android.permissioncontroller"
    }

    private fun formatDuration(totalSec: Int): String {
        return if (totalSec < 60) {
            "$totalSec ثانية"
        } else {
            val m = totalSec / 60
            val s = totalSec % 60
            if (s == 0) "$m دقيقة" else "$m د و $s ث"
        }
    }

    private fun resetCountdown() {
        isCounting = false
        remainingSeconds = 0
        awayTicks = 0
    }

    override fun onInterrupt() {
        resetCountdown()
        isWatcherRunning = false
        handler.removeCallbacks(watcherRunnable)
    }

    override fun onDestroy() {
        super.onDestroy()
        resetCountdown()
        isWatcherRunning = false
        handler.removeCallbacks(watcherRunnable)
    }
}
