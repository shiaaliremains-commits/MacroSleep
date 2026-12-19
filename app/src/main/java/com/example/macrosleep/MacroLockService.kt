package com.example.macrosleep

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import java.util.Calendar

class MacroLockService : AccessibilityService() {

    companion object {
        @Volatile var isConnected = false
        @Volatile var lastDetectedPkg = ""
        @Volatile var instance: MacroLockService? = null
        private const val CHANNEL_ID = "macro_sleep_timer"
        private const val NOTIF_ID = 4041
        const val ACTION_EXTEND = "com.example.macrosleep.ACTION_EXTEND"
        const val ACTION_CANCEL = "com.example.macrosleep.ACTION_CANCEL"
    }

    private enum class ScreenState { TARGET_VISIBLE, SHADE_OR_OVERLAY, AWAY }

    private val handler = Handler(Looper.getMainLooper())
    private var isWatcherRunning = false
    private var isCounting = false
    private var remainingSeconds = 0
    private var awayTicks = 0
    private var suppressedForSession = false
    private var lastMatchedPkg = ""
    private var lastTrackedKey = ""
    private var lastEventPackage = ""

    private val actionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_EXTEND -> {
                    if (isCounting) {
                        val prefs = getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE)
                        val isSec = prefs.getBoolean("is_seconds_mode", false)
                        val add = if (isSec) 60 else 300
                        remainingSeconds += add
                        updateTimerNotification(getAppLabel(lastMatchedPkg), remainingSeconds)
                        val txt = if (isSec) "+1 دقيقة" else "+5 دقائق"
                        try { Toast.makeText(applicationContext, "تم التمديد $txt", Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
                    }
                }
                ACTION_CANCEL -> {
                    suppressedForSession = true
                    resetCountdown()
                    try { Toast.makeText(applicationContext, "تم إلغاء المؤقت لهذه الجلسة", Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
                }
            }
        }
    }

    private val watcherRunnable = object : Runnable {
        override fun run() {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isInteractive) {
                suppressedForSession = false
                resetCountdown()
                isWatcherRunning = false
                return
            }

            val prefs = getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE)
            val isEnabled = prefs.getBoolean("is_enabled", false)
            val targets = getTargetPackages(prefs)
            val totalSeconds = prefs.getInt("duration_seconds", prefs.getInt("minutes", 10) * 60)
            val showToast = prefs.getBoolean("show_toast", true)
            val pauseAudio = prefs.getBoolean("pause_audio", true)
            val useSchedule = prefs.getBoolean("use_schedule", false)
            val startMin = prefs.getInt("schedule_start", 23 * 60)
            val endMin = prefs.getInt("schedule_end", 7 * 60)

            val trackKey = targets.sorted().joinToString(",")
            if (lastTrackedKey != trackKey) {
                suppressedForSession = false
                resetCountdown()
                lastTrackedKey = trackKey
            }

            if (!isEnabled || targets.isEmpty() || totalSeconds <= 0 || (useSchedule && !isWithinSchedule(startMin, endMin))) {
                resetCountdown()
                handler.postDelayed(this, 1000)
                return
            }

            val state = inspectScreenState(targets)

            when (state) {
                ScreenState.TARGET_VISIBLE -> {
                    awayTicks = 0
                    if (!suppressedForSession) {
                        if (!isCounting) {
                            isCounting = true
                            remainingSeconds = totalSeconds
                            updateTimerNotification(getAppLabel(lastMatchedPkg), remainingSeconds)
                            if (showToast) {
                                try { Toast.makeText(applicationContext, "Macro Sleep: سيُقفل بعد ${formatDuration(totalSeconds)}", Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
                            }
                        } else {
                            remainingSeconds--
                            if (remainingSeconds <= 0) {
                                resetCountdown()
                                suppressedForSession = false
                                val count = prefs.getInt("lock_count", 0) + 1
                                prefs.edit().putInt("lock_count", count).apply()
                                if (pauseAudio) pauseMediaPlayback()
                                handler.postDelayed({
                                    if (pm.isInteractive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                        performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
                                    }
                                }, if (pauseAudio) 220L else 0L)
                                isWatcherRunning = false
                                return
                            } else {
                                updateTimerNotification(getAppLabel(lastMatchedPkg), remainingSeconds)
                            }
                        }
                    }
                }
                ScreenState.SHADE_OR_OVERLAY -> {
                    // شريط الإشعارات أو تراكب نظام مفتوح: لا تصفر العداد!
                    awayTicks = 0
                    if (isCounting) {
                        remainingSeconds--
                        if (remainingSeconds <= 0) {
                            resetCountdown()
                            if (pauseAudio) pauseMediaPlayback()
                            handler.postDelayed({
                                if (pm.isInteractive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                    performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
                                }
                            }, if (pauseAudio) 220L else 0L)
                            isWatcherRunning = false
                            return
                        } else {
                            updateTimerNotification(getAppLabel(lastMatchedPkg), remainingSeconds)
                        }
                    }
                }
                ScreenState.AWAY -> {
                    awayTicks++
                    if (awayTicks >= 3) {
                        suppressedForSession = false
                        resetCountdown()
                    }
                }
            }
            handler.postDelayed(this, 1000)
        }
    }

    private fun inspectScreenState(targets: Set<String>): ScreenState {
        try {
            val winList = windows
            if (winList != null && winList.isNotEmpty()) {
                // 1. إذا نافذة النظام (شريط الإشعارات / الصوت) نشطة أو مركزة
                for (win in winList) {
                    val pkg = win.root?.packageName?.toString()
                    if (pkg != null && isShadeOrOverlay(pkg) && (win.isActive || win.isFocused)) {
                        return ScreenState.SHADE_OR_OVERLAY
                    }
                }
                val rootPkg = rootInActiveWindow?.packageName?.toString()
                if (rootPkg != null && isShadeOrOverlay(rootPkg)) {
                    return ScreenState.SHADE_OR_OVERLAY
                }

                // 2. فحص كل نوافذ التطبيقات (يدعم تقسيم الشاشة وتطبيقين معاً!)
                var foundOtherApp = false
                for (win in winList) {
                    if (win.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
                        val pkg = win.root?.packageName?.toString() ?: continue
                        if (!isShadeOrOverlay(pkg)) {
                            lastDetectedPkg = pkg
                            if (pkg in targets) {
                                lastMatchedPkg = pkg
                                return ScreenState.TARGET_VISIBLE
                            }
                            foundOtherApp = true
                        }
                    }
                }
                if (rootPkg != null && rootPkg in targets) {
                    lastMatchedPkg = rootPkg
                    return ScreenState.TARGET_VISIBLE
                }
                if (foundOtherApp) return ScreenState.AWAY
                return ScreenState.SHADE_OR_OVERLAY
            }
        } catch (_: Exception) {}

        val rootPkg = rootInActiveWindow?.packageName?.toString()
        if (rootPkg != null) {
            if (isShadeOrOverlay(rootPkg)) return ScreenState.SHADE_OR_OVERLAY
            lastDetectedPkg = rootPkg
            if (rootPkg in targets) { lastMatchedPkg = rootPkg; return ScreenState.TARGET_VISIBLE }
            return ScreenState.AWAY
        }

        if (lastEventPackage.isNotEmpty()) {
            if (lastEventPackage in targets) { lastMatchedPkg = lastEventPackage; return ScreenState.TARGET_VISIBLE }
            if (isShadeOrOverlay(lastEventPackage)) return ScreenState.SHADE_OR_OVERLAY
            return ScreenState.AWAY
        }
        return ScreenState.SHADE_OR_OVERLAY
    }

    private fun getTargetPackages(prefs: android.content.SharedPreferences): Set<String> {
        val multi = prefs.getString("target_packages", "") ?: ""
        if (multi.isNotEmpty()) return multi.split(',').filter { it.isNotEmpty() }.toSet()
        val single = prefs.getString("target_package", "") ?: ""
        return if (single.isNotEmpty()) setOf(single) else emptySet()
    }

    private fun isWithinSchedule(startMin: Int, endMin: Int): Boolean {
        if (startMin == endMin) return true
        val cal = Calendar.getInstance()
        val now = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return if (startMin < endMin) now in startMin until endMin else (now >= startMin || now < endMin)
    }

    private fun pauseMediaPlayback() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
            if (am.isMusicActive) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
                    .build()
                am.requestAudioFocus(req)
                handler.postDelayed({ try { am.abandonAudioFocusRequest(req) } catch (_: Exception) {} }, 400)
            }
        } catch (_: Exception) {}
    }

    private fun isShadeOrOverlay(pkg: String): Boolean {
        return pkg == "com.android.systemui" ||
            pkg == "com.samsung.android.app.cocktailbarservice" ||
            pkg == "com.samsung.android.honeyboard" ||
            pkg.contains("inputmethod") ||
            pkg.contains("keyboard") ||
            pkg == "com.samsung.android.game.gametools" ||
            pkg == "com.samsung.android.app.smartcapture" ||
            pkg == "com.samsung.android.permissioncontroller" ||
            pkg == "com.google.android.permissioncontroller"
    }

    private fun getAppLabel(pkg: String): String {
        if (pkg.isEmpty()) return "التطبيق"
        return try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (_: Exception) { "التطبيق" }
    }

    fun lockNow(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) else false
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isConnected = true
        instance = this
        createNotifChannel()
        try {
            val filter = IntentFilter().apply { addAction(ACTION_EXTEND); addAction(ACTION_CANCEL) }
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(actionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            else registerReceiver(actionReceiver, filter)
        } catch (_: Exception) {}
        ensureWatcherRunning()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        isConnected = false; instance = null; resetCountdown()
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString()
        if (!pkg.isNullOrEmpty() && !isShadeOrOverlay(pkg)) {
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
            val prefs = getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE)
            val isSec = prefs.getBoolean("is_seconds_mode", false)
            val extendLabel = if (isSec) "+1 د" else "+5 د"

            val extendPi = PendingIntent.getBroadcast(this, 1, Intent(ACTION_EXTEND).setPackage(packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val cancelPi = PendingIntent.getBroadcast(this, 2, Intent(ACTION_CANCEL).setPackage(packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val notif = Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("Macro Sleep  •  $appName")
                .setContentText("سيتم قفل الشاشة بعد ${formatDuration(secsLeft)}")
                .addAction(Notification.Action.Builder(null, "تمديد $extendLabel", extendPi).build())
                .addAction(Notification.Action.Builder(null, "إلغاء", cancelPi).build())
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build()
            nm.notify(NOTIF_ID, notif)
        } catch (_: Exception) {}
    }

    private fun formatDuration(totalSec: Int): String {
        return if (totalSec < 60) "$totalSec ثانية"
        else {
            val m = totalSec / 60; val s = totalSec % 60
            if (s == 0) "$m دقيقة" else "$m د و $s ث"
        }
    }

    private fun resetCountdown() {
        isCounting = false; remainingSeconds = 0; awayTicks = 0
        try { (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_ID) } catch (_: Exception) {}
    }

    override fun onInterrupt() {
        isConnected = false; resetCountdown(); isWatcherRunning = false; handler.removeCallbacks(watcherRunnable)
    }

    override fun onDestroy() {
        super.onDestroy()
        isConnected = false; instance = null; resetCountdown(); isWatcherRunning = false; handler.removeCallbacks(watcherRunnable)
        try { unregisterReceiver(actionReceiver) } catch (_: Exception) {}
    }
}
