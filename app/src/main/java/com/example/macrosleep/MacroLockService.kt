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

        @Volatile var activeRuleId = ""
        @Volatile var activeRuleName = ""
        @Volatile var activePkg = ""
        @Volatile var remainingSec = 0
        @Volatile var totalSec = 0
        @Volatile var isPaused = false
        @Volatile var isCounting = false

        private const val CHANNEL_ID = "macro_sleep_timer"
        private const val NOTIF_ID = 4041
        const val ACTION_EXTEND = "com.example.macrosleep.ACTION_EXTEND"
        const val ACTION_CANCEL = "com.example.macrosleep.ACTION_CANCEL"
        const val ACTION_PAUSE_TOGGLE = "com.example.macrosleep.ACTION_PAUSE_TOGGLE"
    }

    private enum class ScreenState { MATCHED, SHADE_OR_OVERLAY, AWAY }

    private val handler = Handler(Looper.getMainLooper())
    private var isWatcherRunning = false
    private var awayTicks = 0
    private var suppressedRuleId = ""
    private var warnedForSession = false
    private var lastEventPackage = ""
    private var activeRuleObj: MacroRule? = null

    private val actionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_EXTEND -> extendActiveTimer()
                ACTION_CANCEL -> cancelActiveTimer(true)
                ACTION_PAUSE_TOGGLE -> togglePauseTimer()
            }
        }
    }

    private val watcherRunnable = object : Runnable {
        override fun run() {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isInteractive) {
                suppressedRuleId = ""
                resetCountdown()
                isWatcherRunning = false
                return
            }

            val prefs = getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE)
            val globalEnabled = prefs.getBoolean("global_enabled", true)
            if (!globalEnabled) {
                resetCountdown()
                handler.postDelayed(this, 1000)
                return
            }

            val rules = MacroStorage.loadRules(applicationContext).filter { it.enabled && it.packages.isNotEmpty() }
            if (rules.isEmpty()) {
                resetCountdown()
                handler.postDelayed(this, 1000)
                return
            }

            val (state, matchedRule, matchedPkg) = inspectRules(rules)

            when (state) {
                ScreenState.MATCHED -> {
                    awayTicks = 0
                    val rule = matchedRule!!
                    if (suppressedRuleId == rule.id) {
                        handler.postDelayed(this, 1000)
                        return
                    }

                    if (!isCounting || activeRuleId != rule.id) {
                        startRuleCountdown(rule, matchedPkg)
                    } else if (!isPaused) {
                        remainingSec--
                        if (rule.warningEnabled && !warnedForSession && remainingSec == rule.warningSeconds && remainingSec > 0) {
                            warnedForSession = true
                            val showWarn = prefs.getBoolean("notify_warning", true)
                            if (showWarn) {
                                try { Toast.makeText(applicationContext, "تحذير: سيُغلق ${rule.name} خلال ${remainingSec}ث", Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
                            }
                        }

                        if (remainingSec <= 0) {
                            val finishedPkg = activePkg
                            resetCountdown()
                            suppressedRuleId = ""
                            executeRuleActions(rule, finishedPkg)
                            isWatcherRunning = false
                            return
                        } else {
                            updateTimerNotification(rule, remainingSec)
                        }
                    }
                }
                ScreenState.SHADE_OR_OVERLAY -> {
                    awayTicks = 0
                    val rule = activeRuleObj
                    if (isCounting && !isPaused && rule != null) {
                        remainingSec--
                        if (remainingSec <= 0) {
                            val finishedPkg = activePkg
                            resetCountdown()
                            executeRuleActions(rule, finishedPkg)
                            isWatcherRunning = false
                            return
                        } else {
                            updateTimerNotification(rule, remainingSec)
                        }
                    }
                }
                ScreenState.AWAY -> {
                    val rule = activeRuleObj
                    if (rule != null && rule.pauseOnExit && isCounting) {
                        isPaused = true
                        updateTimerNotification(rule, remainingSec)
                    } else {
                        awayTicks++
                        if (awayTicks >= 3) {
                            if (isCounting && rule != null) {
                                MacroStorage.addLog(applicationContext, ActivityLogItem(ruleName = rule.name, pkg = activePkg, timestamp = System.currentTimeMillis(), status = "skipped", detail = "تم الإلغاء بعد الخروج من التطبيق"))
                            }
                            suppressedRuleId = ""
                            resetCountdown()
                        }
                    }
                }
            }
            handler.postDelayed(this, 1000)
        }
    }

    private fun startRuleCountdown(rule: MacroRule, pkg: String) {
        activeRuleObj = rule
        activeRuleId = rule.id
        activeRuleName = rule.name
        activePkg = pkg
        totalSec = rule.durationSeconds.coerceAtLeast(3)
        remainingSec = totalSec
        isPaused = false
        isCounting = true
        warnedForSession = false
        awayTicks = 0

        val prefs = getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE)
        val todayCount = prefs.getInt("triggers_today", 0) + 1
        prefs.edit().putInt("triggers_today", todayCount).apply()

        updateTimerNotification(rule, remainingSec)
        if (prefs.getBoolean("notify_start", true)) {
            try { Toast.makeText(applicationContext, "${rule.name}: سيُقفل بعد ${formatDuration(totalSec)}", Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
        }
    }

    fun togglePauseTimer() {
        if (!isCounting) return
        isPaused = !isPaused
        activeRuleObj?.let { updateTimerNotification(it, remainingSec) }
    }

    fun extendActiveTimer() {
        if (!isCounting) return
        val add = if (activeRuleObj?.isSecondsMode == true) 60 else 300
        remainingSec += add
        totalSec = maxOf(totalSec, remainingSec)
        activeRuleObj?.let { updateTimerNotification(it, remainingSec) }
        try { Toast.makeText(applicationContext, "تم التمديد +${if (add == 60) "1 د" else "5 د"}", Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
    }

    fun cancelActiveTimer(suppress: Boolean) {
        val rule = activeRuleObj
        if (isCounting && rule != null) {
            MacroStorage.addLog(applicationContext, ActivityLogItem(ruleName = rule.name, pkg = activePkg, timestamp = System.currentTimeMillis(), status = "skipped", detail = "تم الإلغاء يدوياً"))
        }
        if (suppress && rule != null) suppressedRuleId = rule.id
        resetCountdown()
    }

    private fun executeRuleActions(rule: MacroRule, pkg: String) {
        val prefs = getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE)
        prefs.edit().putInt("completed_sessions", prefs.getInt("completed_sessions", 0) + 1).apply()

        if (rule.actionStopMedia) pauseMediaPlayback()
        if (rule.actionLowerVolume) lowerMediaVolume()
        if (rule.actionDnd) enableDoNotDisturb()
        if (rule.actionHome) performGlobalAction(GLOBAL_ACTION_HOME)

        val delay = if (rule.actionStopMedia || rule.actionHome) 240L else 0L
        handler.postDelayed({
            var ok = true
            if (rule.actionLock) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                if (pm.isInteractive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ok = performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
                }
            }
            MacroStorage.addLog(
                applicationContext,
                ActivityLogItem(
                    ruleName = rule.name,
                    pkg = pkg,
                    timestamp = System.currentTimeMillis(),
                    status = if (ok) "success" else "error",
                    detail = if (ok) "تم التنفيذ بنجاح" else "تعذر تنفيذ القفل"
                )
            )
        }, delay)
    }

    private fun inspectRules(rules: List<MacroRule>): Triple<ScreenState, MacroRule?, String> {
        val visiblePkgs = mutableListOf<String>()
        var shadeOpen = false

        try {
            val winList = windows
            if (winList != null && winList.isNotEmpty()) {
                for (win in winList) {
                    val pkg = win.root?.packageName?.toString()
                    if (pkg != null && isShadeOrOverlay(pkg) && (win.isActive || win.isFocused)) {
                        shadeOpen = true
                    }
                }
                val rootPkg = rootInActiveWindow?.packageName?.toString()
                if (rootPkg != null && isShadeOrOverlay(rootPkg)) shadeOpen = true
                if (shadeOpen) return Triple(ScreenState.SHADE_OR_OVERLAY, null, "")

                for (win in winList) {
                    if (win.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
                        val pkg = win.root?.packageName?.toString() ?: continue
                        if (!isShadeOrOverlay(pkg)) {
                            lastDetectedPkg = pkg
                            visiblePkgs.add(pkg)
                        }
                    }
                }
                if (rootPkg != null && !isShadeOrOverlay(rootPkg) && rootPkg !in visiblePkgs) visiblePkgs.add(rootPkg)
            }
        } catch (_: Exception) {}

        if (visiblePkgs.isEmpty()) {
            val rootPkg = rootInActiveWindow?.packageName?.toString()
            if (rootPkg != null) {
                if (isShadeOrOverlay(rootPkg)) return Triple(ScreenState.SHADE_OR_OVERLAY, null, "")
                lastDetectedPkg = rootPkg; visiblePkgs.add(rootPkg)
            } else if (lastEventPackage.isNotEmpty()) {
                if (isShadeOrOverlay(lastEventPackage)) return Triple(ScreenState.SHADE_OR_OVERLAY, null, "")
                visiblePkgs.add(lastEventPackage)
            } else {
                return Triple(ScreenState.SHADE_OR_OVERLAY, null, "")
            }
        }

        for (rule in rules) {
            if (!conditionsMet(rule)) continue
            for (pkg in visiblePkgs) {
                if (pkg in rule.packages) return Triple(ScreenState.MATCHED, rule, pkg)
            }
        }
        return Triple(ScreenState.AWAY, null, "")
    }

    private fun conditionsMet(rule: MacroRule): Boolean {
        if (rule.onlyCharging) {
            val bm = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val status = bm?.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING || status == android.os.BatteryManager.BATTERY_STATUS_FULL
            if (!charging) return false
        }
        val cal = Calendar.getInstance()
        val dow = cal.get(Calendar.DAY_OF_WEEK) - 1
        if ((rule.daysMask and (1 shl dow)) == 0) return false
        if (rule.useSchedule && rule.startMin != rule.endMin) {
            val now = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            val ok = if (rule.startMin < rule.endMin) now in rule.startMin until rule.endMin else (now >= rule.startMin || now < rule.endMin)
            if (!ok) return false
        }
        return true
    }

    private fun pauseMediaPlayback() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
            if (am.isMusicActive) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()).build()
                am.requestAudioFocus(req)
                handler.postDelayed({ try { am.abandonAudioFocusRequest(req) } catch (_: Exception) {} }, 400)
            }
        } catch (_: Exception) {}
    }

    private fun lowerMediaVolume() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val target = (max * 0.15).toInt().coerceAtLeast(0)
            if (am.getStreamVolume(AudioManager.STREAM_MUSIC) > target) am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        } catch (_: Exception) {}
    }

    private fun enableDoNotDisturb() {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.isNotificationPolicyAccessGranted) nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        } catch (_: Exception) {}
    }

    private fun isShadeOrOverlay(pkg: String): Boolean {
        return pkg == "com.android.systemui" || pkg == "com.samsung.android.app.cocktailbarservice" ||
            pkg == "com.samsung.android.honeyboard" || pkg.contains("inputmethod") || pkg.contains("keyboard") ||
            pkg == "com.samsung.android.game.gametools" || pkg == "com.samsung.android.app.smartcapture" ||
            pkg == "com.samsung.android.permissioncontroller" || pkg == "com.google.android.permissioncontroller"
    }

    fun lockNow(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) else false

    override fun onServiceConnected() {
        super.onServiceConnected(); isConnected = true; instance = this; createNotifChannel()
        try {
            val f = IntentFilter().apply { addAction(ACTION_EXTEND); addAction(ACTION_CANCEL); addAction(ACTION_PAUSE_TOGGLE) }
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(actionReceiver, f, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(actionReceiver, f)
        } catch (_: Exception) {}
        ensureWatcherRunning()
    }

    override fun onUnbind(intent: Intent?): Boolean { isConnected = false; instance = null; resetCountdown(); return super.onUnbind(intent) }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString()
        if (!pkg.isNullOrEmpty() && !isShadeOrOverlay(pkg)) { lastEventPackage = pkg; lastDetectedPkg = pkg }
        ensureWatcherRunning()
    }

    private fun ensureWatcherRunning() {
        if (!isWatcherRunning) { isWatcherRunning = true; handler.removeCallbacks(watcherRunnable); handler.post(watcherRunnable) }
    }

    private fun createNotifChannel() {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "مؤقت الإغلاق", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        } catch (_: Exception) {}
    }

    private fun updateTimerNotification(rule: MacroRule, secsLeft: Int) {
        try {
            val extLabel = if (rule.isSecondsMode) "+1 د" else "+5 د"
            val pauseLabel = if (isPaused) "استئناف" else "إيقاف مؤقت"
            val extPi = PendingIntent.getBroadcast(this, 1, Intent(ACTION_EXTEND).setPackage(packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val pausePi = PendingIntent.getBroadcast(this, 3, Intent(ACTION_PAUSE_TOGGLE).setPackage(packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val cancelPi = PendingIntent.getBroadcast(this, 2, Intent(ACTION_CANCEL).setPackage(packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val notif = Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("${rule.name}  •  ${if (isPaused) "متوقف مؤقتاً" else formatDuration(secsLeft)}")
                .setContentText("تطبيق نشط: ${activePkg.substringAfterLast('.')}")
                .addAction(Notification.Action.Builder(null, pauseLabel, pausePi).build())
                .addAction(Notification.Action.Builder(null, extLabel, extPi).build())
                .addAction(Notification.Action.Builder(null, "إلغاء", cancelPi).build())
                .setOngoing(true).setOnlyAlertOnce(true).build()
            nm.notify(NOTIF_ID, notif)
        } catch (_: Exception) {}
    }

    private fun formatDuration(totalSec: Int): String {
        return if (totalSec < 60) "$totalSec ثانية"
        else { val m = totalSec / 60; val s = totalSec % 60; if (s == 0) "$m دقيقة" else "$m د و $s ث" }
    }

    private fun resetCountdown() {
        isCounting = false; isPaused = false; remainingSec = 0; totalSec = 0; activeRuleId = ""; activeRuleName = ""; activeRuleObj = null; awayTicks = 0
        try { (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_ID) } catch (_: Exception) {}
    }

    override fun onInterrupt() { isConnected = false; resetCountdown(); isWatcherRunning = false; handler.removeCallbacks(watcherRunnable) }
    override fun onDestroy() {
        super.onDestroy(); isConnected = false; instance = null; resetCountdown(); isWatcherRunning = false; handler.removeCallbacks(watcherRunnable)
        try { unregisterReceiver(actionReceiver) } catch (_: Exception) {}
    }
}
