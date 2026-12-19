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
import android.os.BatteryManager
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

    enum class TimerState { INACTIVE, RUNNING, AUTO_PAUSED, MANUALLY_PAUSED, COMPLETED }

    companion object {
        @Volatile var isConnected = false
        @Volatile var lastDetectedPkg = ""
        @Volatile var instance: MacroLockService? = null

        @Volatile var timerState = TimerState.INACTIVE
        @Volatile var activeRuleId = ""
        @Volatile var activeRuleName = ""
        @Volatile var activePkg = ""
        @Volatile var remainingSec = 0
        @Volatile var totalSec = 0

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
    private var screenOffAt = 0L

    private val actionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_EXTEND -> extendActiveTimer()
                ACTION_CANCEL -> cancelActiveTimer(true)
                ACTION_PAUSE_TOGGLE -> toggleManualPause()
            }
        }
    }

    private val watcherRunnable = object : Runnable {
        override fun run() {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isInteractive) {
                if (screenOffAt == 0L) screenOffAt = System.currentTimeMillis()
                if (timerState == TimerState.RUNNING && activeRuleObj?.pauseOnExit == true) {
                    timerState = TimerState.AUTO_PAUSED
                } else if (timerState == TimerState.COMPLETED || activeRuleObj?.pauseOnExit == false) {
                    resetToInactive()
                }
                isWatcherRunning = false
                return
            }

            if (screenOffAt > 0L) {
                val offDuration = System.currentTimeMillis() - screenOffAt
                screenOffAt = 0L
                if (offDuration >= 120_000L && timerState != TimerState.MANUALLY_PAUSED) {
                    suppressedRuleId = ""
                    resetToInactive()
                }
            }

            val prefs = getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE)
            if (!prefs.getBoolean("global_enabled", true)) {
                resetToInactive()
                handler.postDelayed(this, 1000)
                return
            }

            val rules = MacroStorage.loadRules(applicationContext).filter { it.enabled && it.packages.isNotEmpty() }
            if (rules.isEmpty()) {
                resetToInactive()
                handler.postDelayed(this, 1000)
                return
            }

            if (activeRuleObj != null) {
                val latest = rules.find { it.id == activeRuleId }
                if (latest == null) {
                    resetToInactive()
                } else {
                    activeRuleObj = latest
                    activeRuleName = latest.name
                }
            }

            val (state, matchedRule, matchedPkg) = inspectRules(rules)

            when (state) {
                ScreenState.MATCHED -> {
                    awayTicks = 0
                    val rule = matchedRule!!
                    if (suppressedRuleId == rule.id) {
                        handler.postDelayed(this, 1000); return
                    }

                    when (timerState) {
                        TimerState.INACTIVE, TimerState.COMPLETED -> {
                            startRuleCountdown(rule, matchedPkg)
                        }
                        TimerState.AUTO_PAUSED -> {
                            if (rule.id == activeRuleId) {
                                timerState = TimerState.RUNNING
                                activePkg = matchedPkg
                                updateTimerNotification(rule, remainingSec)
                                if (prefs.getBoolean("notify_start", true)) {
                                    try { Toast.makeText(applicationContext, "${rule.name}: تم الاستئناف (${formatDuration(remainingSec)})", Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
                                }
                            } else {
                                startRuleCountdown(rule, matchedPkg)
                            }
                        }
                        TimerState.MANUALLY_PAUSED -> {
                            activePkg = matchedPkg
                        }
                        TimerState.RUNNING -> {
                            if (rule.id != activeRuleId && activeRuleObj?.pauseOnExit == false) {
                                startRuleCountdown(rule, matchedPkg)
                            } else if (rule.id == activeRuleId) {
                                tickSecond(rule, prefs)
                            }
                        }
                    }
                }
                ScreenState.SHADE_OR_OVERLAY -> {
                    awayTicks = 0
                    val rule = activeRuleObj
                    if (timerState == TimerState.RUNNING && rule != null) {
                        tickSecond(rule, prefs)
                    }
                }
                ScreenState.AWAY -> {
                    val rule = activeRuleObj
                    if (rule != null && (timerState == TimerState.RUNNING || timerState == TimerState.AUTO_PAUSED)) {
                        if (rule.pauseOnExit) {
                            if (timerState == TimerState.RUNNING) {
                                timerState = TimerState.AUTO_PAUSED
                                updateTimerNotification(rule, remainingSec)
                            }
                        } else {
                            val grace = prefs.getInt("grace_seconds", 3).coerceIn(1, 30)
                            awayTicks++
                            if (awayTicks >= grace) {
                                MacroStorage.addLog(applicationContext, ActivityLogItem(ruleName = rule.name, pkg = activePkg, timestamp = System.currentTimeMillis(), status = "skipped", detail = "تم التصفير بعد الخروج من التطبيق"))
                                suppressedRuleId = ""
                                resetToInactive()
                            }
                        }
                    } else if (timerState == TimerState.COMPLETED) {
                        awayTicks++
                        if (awayTicks >= 4) resetToInactive()
                    }
                }
            }
            handler.postDelayed(this, 1000)
        }
    }

    private fun tickSecond(rule: MacroRule, prefs: android.content.SharedPreferences) {
        remainingSec--
        if (rule.warningEnabled && !warnedForSession && remainingSec == rule.warningSeconds && remainingSec > 0) {
            warnedForSession = true
            if (prefs.getBoolean("notify_warning", true)) {
                try { Toast.makeText(applicationContext, "تحذير: سيُغلق ${rule.name} خلال ${remainingSec}ث", Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
            }
        }
        if (remainingSec <= 0) {
            val finishedPkg = activePkg
            timerState = TimerState.COMPLETED
            remainingSec = 0
            cancelNotification()
            executeRuleActions(rule, finishedPkg)
            handler.postDelayed({ if (timerState == TimerState.COMPLETED) resetToInactive() }, 4000)
        } else {
            updateTimerNotification(rule, remainingSec)
        }
    }

    private fun startRuleCountdown(rule: MacroRule, pkg: String) {
        activeRuleObj = rule
        activeRuleId = rule.id
        activeRuleName = rule.name
        activePkg = pkg
        totalSec = rule.durationSeconds.coerceAtLeast(3)
        remainingSec = totalSec
        timerState = TimerState.RUNNING
        warnedForSession = false
        awayTicks = 0

        val prefs = getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE)
        prefs.edit().putInt("triggers_today", prefs.getInt("triggers_today", 0) + 1).apply()
        updateTimerNotification(rule, remainingSec)
        if (prefs.getBoolean("notify_start", true)) {
            try { Toast.makeText(applicationContext, "${rule.name}: سيُقفل بعد ${formatDuration(totalSec)}", Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
        }
    }

    fun toggleManualPause() {
        val rule = activeRuleObj ?: return
        when (timerState) {
            TimerState.RUNNING, TimerState.AUTO_PAUSED -> {
                timerState = TimerState.MANUALLY_PAUSED
                updateTimerNotification(rule, remainingSec)
            }
            TimerState.MANUALLY_PAUSED -> {
                timerState = TimerState.RUNNING
                updateTimerNotification(rule, remainingSec)
            }
            else -> {}
        }
    }

    fun extendActiveTimer() {
        val rule = activeRuleObj ?: return
        if (timerState == TimerState.INACTIVE || timerState == TimerState.COMPLETED) return
        val add = if (rule.isSecondsMode) 60 else 300
        remainingSec += add
        totalSec = maxOf(totalSec, remainingSec)
        updateTimerNotification(rule, remainingSec)
        try { Toast.makeText(applicationContext, "تم التمديد +${if (add == 60) "1 د" else "5 د"}", Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
    }

    fun cancelActiveTimer(suppress: Boolean) {
        val rule = activeRuleObj
        if (timerState != TimerState.INACTIVE && rule != null) {
            MacroStorage.addLog(applicationContext, ActivityLogItem(ruleName = rule.name, pkg = activePkg, timestamp = System.currentTimeMillis(), status = "skipped", detail = "تم الإلغاء يدوياً"))
        }
        if (suppress && rule != null) suppressedRuleId = rule.id
        resetToInactive()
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
                if (pm.isInteractive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) ok = performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            }
            MacroStorage.addLog(applicationContext, ActivityLogItem(ruleName = rule.name, pkg = pkg, timestamp = System.currentTimeMillis(), status = if (ok) "success" else "error", detail = if (ok) "اكتمل المؤقت وتم التنفيذ" else "تعذر قفل الشاشة"))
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
                    if (pkg != null && isShadeOrOverlay(pkg) && (win.isActive || win.isFocused)) shadeOpen = true
                }
                val rootPkg = rootInActiveWindow?.packageName?.toString()
                if (rootPkg != null && isShadeOrOverlay(rootPkg)) shadeOpen = true
                if (shadeOpen) return Triple(ScreenState.SHADE_OR_OVERLAY, null, "")

                for (win in winList) {
                    if (win.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
                        val pkg = win.root?.packageName?.toString() ?: continue
                        if (!isShadeOrOverlay(pkg)) { lastDetectedPkg = pkg; visiblePkgs.add(pkg) }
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
            } else return Triple(ScreenState.SHADE_OR_OVERLAY, null, "")
        }

        val activeMatch = rules.find { it.id == activeRuleId && conditionsMet(it) && visiblePkgs.any { p -> p in it.packages } }
        if (activeMatch != null) {
            val matchedPkg = visiblePkgs.first { it in activeMatch.packages }
            return Triple(ScreenState.MATCHED, activeMatch, matchedPkg)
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
            val s = bm?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            if (s != BatteryManager.BATTERY_STATUS_CHARGING && s != BatteryManager.BATTERY_STATUS_FULL) return false
        }
        val cal = Calendar.getInstance()
        if ((rule.daysMask and (1 shl (cal.get(Calendar.DAY_OF_WEEK) - 1))) == 0) return false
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
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()).build()
                am.requestAudioFocus(req)
                handler.postDelayed({ try { am.abandonAudioFocusRequest(req) } catch (_: Exception) {} }, 400)
            }
        } catch (_: Exception) {}
    }

    private fun lowerMediaVolume() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val target = (am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * 0.15).toInt().coerceAtLeast(0)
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

    override fun onUnbind(intent: Intent?): Boolean { isConnected = false; instance = null; resetToInactive(); return super.onUnbind(intent) }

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
            val isP = timerState == TimerState.AUTO_PAUSED || timerState == TimerState.MANUALLY_PAUSED
            val pauseLabel = if (isP) "استئناف" else "إيقاف مؤقت"
            val stateTitle = when (timerState) {
                TimerState.AUTO_PAUSED -> "متوقف بانتظار التطبيق"
                TimerState.MANUALLY_PAUSED -> "متوقف يدوياً"
                else -> formatDuration(secsLeft)
            }
            val extPi = PendingIntent.getBroadcast(this, 1, Intent(ACTION_EXTEND).setPackage(packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val pausePi = PendingIntent.getBroadcast(this, 3, Intent(ACTION_PAUSE_TOGGLE).setPackage(packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val cancelPi = PendingIntent.getBroadcast(this, 2, Intent(ACTION_CANCEL).setPackage(packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val notif = Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("${rule.name}  •  $stateTitle")
                .setContentText("متبقي: ${formatDuration(secsLeft)}")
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

    private fun cancelNotification() {
        try { (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_ID) } catch (_: Exception) {}
    }

    private fun resetToInactive() {
        timerState = TimerState.INACTIVE; remainingSec = 0; totalSec = 0; activeRuleId = ""; activeRuleName = ""; activeRuleObj = null; awayTicks = 0
        cancelNotification()
    }

    override fun onInterrupt() { isConnected = false; resetToInactive(); isWatcherRunning = false; handler.removeCallbacks(watcherRunnable) }
    override fun onDestroy() {
        super.onDestroy(); isConnected = false; instance = null; resetToInactive(); isWatcherRunning = false; handler.removeCallbacks(watcherRunnable)
        try { unregisterReceiver(actionReceiver) } catch (_: Exception) {}
    }
}
