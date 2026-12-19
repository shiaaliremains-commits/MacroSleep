package com.example.macrosleep

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast

class MacroLockService : AccessibilityService() {

    companion object {
        @Volatile var isConnected = false
        @Volatile var lastDetectedPkg = ""
        @Volatile var instance: MacroLockService? = null
        private const val CHANNEL_ID = "macro_sleep_timer"
        private const val NOTIF_ID = 4041
    }

    private val handler = Handler(Looper.getMainLooper())
    private var isWatcherRunning = false
    private var isCounting = false
    private var remainingSeconds = 0
    private var awayTicks = 0
    private var currentTrackedPackage = ""
    private var lastEventPackage = ""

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
            val targetName = prefs.getString("target_name", "التطبيق") ?: "التطبيق"
            val totalSeconds = prefs.getInt("duration_seconds", prefs.getInt("minutes", 10) * 60)
            val showToast = prefs.getBoolean("show_toast", true)

            val activePkg = getActiveAppPackage()
            if (!activePkg.isNullOrEmpty()) {
                lastDetectedPkg = activePkg
            }

            if (!isEnabled || targetPackage.isEmpty() || totalSeconds <= 0) {
                resetCountdown()
                handler.postDelayed(this, 1000)
                return
            }

            if (currentTrackedPackage != targetPackage) {
                resetCountdown()
                currentTrackedPackage = targetPackage
            }

            if (activePkg == targetPackage) {
                awayTicks = 0
                if (!isCounting) {
                    isCounting = true
                    remainingSeconds = totalSeconds
                    updateTimerNotification(targetName, remainingSeconds)
                    if (showToast) {
                        val label = formatDuration(totalSeconds)
                        try { Toast.makeText(applicationContext, "Macro Sleep: سيُقفل بعد $label", Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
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
                    } else {
                        updateTimerNotification(targetName, remainingSeconds)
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

    fun lockNow(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        } else false
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isConnected = true
        instance = this
        createNotifChannel()
        ensureWatcherRunning()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        isConnected = false
        instance = null
        resetCountdown()
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString()
        if (!pkg.isNullOrEmpty() && !isIgnoredOverlay(pkg)) {
            lastEventPackage = pkg
            lastDetectedPkg = pkg
        }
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
                        if (!pkg.isNullOrEmpty() && !isIgnoredOverlay(pkg)) return pkg
                    }
                }
                for (win in winList) {
                    if (win.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
                        val pkg = win.root?.packageName?.toString()
                        if (!pkg.isNullOrEmpty() && !isIgnoredOverlay(pkg)) return pkg
                    }
                }
            }
        } catch (_: Exception) {}
        val rootPkg = rootInActiveWindow?.packageName?.toString()
        if (!rootPkg.isNullOrEmpty() && !isIgnoredOverlay(rootPkg)) return rootPkg
        return if (lastEventPackage.isNotEmpty()) lastEventPackage else null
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

    private fun createNotifChannel() {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(CHANNEL_ID, "مؤقت الإغلاق", NotificationManager.IMPORTANCE_LOW)
            ch.setShowBadge(false)
            nm.createNotificationChannel(ch)
        } catch (_: Exception) {}
    }

    private fun updateTimerNotification(appName: String, secsLeft: Int) {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val notif = Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("Macro Sleep  •  $appName")
                .setContentText("سيتم قفل الشاشة بعد ${formatDuration(secsLeft)}")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build()
            nm.notify(NOTIF_ID, notif)
        } catch (_: Exception) {}
    }

    private fun formatDuration(totalSec: Int): String {
        return if (totalSec < 60) "$totalSec ثانية"
        else {
            val m = totalSec / 60
            val s = totalSec % 60
            if (s == 0) "$m دقيقة" else "$m د و $s ث"
        }
    }

    private fun resetCountdown() {
        isCounting = false
        remainingSeconds = 0
        awayTicks = 0
        try { (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_ID) } catch (_: Exception) {}
    }

    override fun onInterrupt() {
        isConnected = false
        resetCountdown()
        isWatcherRunning = false
        handler.removeCallbacks(watcherRunnable)
    }

    override fun onDestroy() {
        super.onDestroy()
        isConnected = false
        instance = null
        resetCountdown()
        isWatcherRunning = false
        handler.removeCallbacks(watcherRunnable)
    }
}
