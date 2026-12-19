package com.example.macrosleep

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.transition.TransitionManager
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.NestedScrollView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.ChipGroup
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.materialswitch.MaterialSwitch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private var currentTab = 0
    private var rulesFilter = 0
    private var logFilter = 0
    private var rulesQuery = ""
    private var lastRenderedState: MacroLockService.TimerState? = null
    private val uiHandler = Handler(Looper.getMainLooper())
    private lateinit var colors: AppColors
    private lateinit var bottomNav: BottomNavigationView
    private lateinit var fab: ExtendedFloatingActionButton
    private lateinit var pages: List<View>

    private val tickSync = object : Runnable {
        override fun run() {
            syncDashboardCountdown()
            uiHandler.postDelayed(this, 500)
        }
    }

    @SuppressLint("BatteryLife")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)

        bottomNav = findViewById(R.id.bottomNav)
        fab = findViewById(R.id.fabNewMacro)
        pages = listOf(findViewById(R.id.pageDashboard), findViewById(R.id.pageMacros), findViewById(R.id.pagePresets), findViewById(R.id.pageActivity), findViewById(R.id.pageSettings))

        setupInsetsAndResponsive()
        setupNavigation()
        setupDashboardControls()
        setupMacrosControls()
        setupActivityControls()
        setupSettingsControls()
        refreshAllUI()
    }

    override fun onResume() { super.onResume(); refreshAllUI(); uiHandler.post(tickSync) }
    override fun onPause() { super.onPause(); uiHandler.removeCallbacks(tickSync) }

    private fun setupInsetsAndResponsive() {
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.rootCoordinator)) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val d = resources.displayMetrics.density
            findViewById<View>(R.id.topHeader).setPadding((20 * d).toInt(), bars.top + (12 * d).toInt(), (20 * d).toInt(), (12 * d).toInt())
            bottomNav.setPadding(0, 0, 0, bars.bottom)
            (fab.layoutParams as? androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams)?.let { lp ->
                lp.bottomMargin = bars.bottom + (86 * d).toInt()
                fab.layoutParams = lp
            }
            insets
        }
    }

    private fun setupNavigation() {
        bottomNav.setOnItemSelectedListener { item ->
            val idx = when (item.itemId) {
                R.id.nav_dashboard -> 0; R.id.nav_macros -> 1; R.id.nav_presets -> 2
                R.id.nav_activity -> 3; R.id.nav_settings -> 4; else -> 0
            }
            if (idx != currentTab) {
                AnimUtil.tick(bottomNav)
                val oldV = pages[currentTab]
                val newV = pages[idx]
                val dir = if (idx > currentTab) 1 else -1
                oldV.visibility = View.GONE
                currentTab = idx
                newV.visibility = View.VISIBLE
                if (AnimUtil.animationsEnabled(this)) {
                    newV.alpha = 0f; newV.translationX = dir * 40f
                    newV.animate().alpha(1f).translationX(0f).setDuration(260).setInterpolator(DecelerateInterpolator()).start()
                }
                if (idx <= 1) fab.show() else fab.hide()
                refreshAllUI()
            }
            true
        }

        findViewById<NestedScrollView>(R.id.pageDashboard).setOnScrollChangeListener(NestedScrollView.OnScrollChangeListener { _, _, sy, _, osy ->
            if (sy > osy + 10) fab.shrink() else if (sy < osy - 10) fab.extend()
        })

        AnimUtil.applyPress(fab)
        fab.setOnClickListener {
            MacroBuilderHelper.openBuilder(this, colors, null) { newRule ->
                val list = MacroStorage.loadRules(this); list.add(0, newRule); MacroStorage.saveRules(this, list)
                refreshAllUI(); Toast.makeText(this, "تم حفظ القاعدة بنجاح", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setupDashboardControls() {
        val prefs = getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE)
        findViewById<ImageView>(R.id.btnQuickTheme).apply {
            AnimUtil.applyPress(this)
            setOnClickListener {
                val next = if ((prefs.getString("theme_mode", "dark") ?: "dark") == "dark") "light" else "dark"
                prefs.edit().putString("theme_mode", next).apply(); refreshAllUI()
            }
        }
        findViewById<MaterialSwitch>(R.id.switchGlobal).apply {
            isChecked = prefs.getBoolean("global_enabled", true)
            setOnCheckedChangeListener { _, on ->
                if (on && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
                }
                prefs.edit().putBoolean("global_enabled", on).apply(); refreshHeaderBadge()
            }
        }
        findViewById<MaterialButton>(R.id.btnFixPermDash).apply { AnimUtil.applyPress(this); setOnClickListener { bottomNav.selectedItemId = R.id.nav_settings } }
        findViewById<MaterialButton>(R.id.btnPauseTimer).apply { AnimUtil.applyPress(this); setOnClickListener { MacroLockService.instance?.toggleManualPause(); syncDashboardCountdown() } }
        findViewById<MaterialButton>(R.id.btnExtendTimer).apply { AnimUtil.applyPress(this); setOnClickListener { MacroLockService.instance?.extendActiveTimer(); syncDashboardCountdown() } }
        findViewById<MaterialButton>(R.id.btnCancelTimer).apply { AnimUtil.applyPress(this); setOnClickListener { MacroLockService.instance?.cancelActiveTimer(true); syncDashboardCountdown() } }
    }

    private fun setupMacrosControls() {
        findViewById<EditText>(R.id.etSearchRules).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun afterTextChanged(s: Editable?) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) { rulesQuery = s?.toString()?.trim()?.lowercase() ?: ""; renderMacrosList() }
        })
        findViewById<ChipGroup>(R.id.chipsRulesFilter).setOnCheckedStateChangeListener { _, ids ->
            rulesFilter = when (ids.firstOrNull()) { R.id.chipFilterOn -> 1; R.id.chipFilterOff -> 2; else -> 0 }; renderMacrosList()
        }
    }

    private fun setupActivityControls() {
        findViewById<ChipGroup>(R.id.chipsLogFilter).setOnCheckedStateChangeListener { _, ids ->
            logFilter = when (ids.firstOrNull()) { R.id.chipLogOk -> 1; R.id.chipLogSkip -> 2; else -> 0 }; renderActivityList()
        }
        findViewById<TextView>(R.id.btnClearLogs).setOnClickListener { MacroStorage.clearLogs(this); renderActivityList() }
    }

    @SuppressLint("BatteryLife")
    private fun setupSettingsControls() {
        val prefs = getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE)
        val graceIds = listOf(R.id.chipGrace2 to 2, R.id.chipGrace3 to 3, R.id.chipGrace5 to 5, R.id.chipGrace10 to 10)
        val savedGrace = prefs.getInt("grace_seconds", 3)
        findViewById<ChipGroup>(R.id.chipsGrace).apply {
            check(graceIds.firstOrNull { it.second == savedGrace }?.first ?: R.id.chipGrace3)
            setOnCheckedStateChangeListener { _, ids ->
                val sec = graceIds.firstOrNull { it.first == ids.firstOrNull() }?.second ?: 3
                prefs.edit().putInt("grace_seconds", sec).apply()
            }
        }
        findViewById<MaterialSwitch>(R.id.switchHaptic).apply {
            isChecked = prefs.getBoolean("haptic_enabled", true)
            setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean("haptic_enabled", on).apply() }
        }
        findViewById<MaterialButton>(R.id.btnSetAppInfo).setOnClickListener { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply { data = Uri.fromParts("package", packageName, null) }) }
        findViewById<MaterialButton>(R.id.btnSetAcc).setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        findViewById<MaterialButton>(R.id.btnSetBattery).setOnClickListener {
            try { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply { data = Uri.parse("package:$packageName") }) }
            catch (_: Exception) { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
        findViewById<MaterialButton>(R.id.btnSetDnd).setOnClickListener { try { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) } catch (_: Exception) {} }
        findViewById<MaterialSwitch>(R.id.switchNotifyStart).apply { isChecked = prefs.getBoolean("notify_start", true); setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean("notify_start", on).apply() } }
        findViewById<MaterialSwitch>(R.id.switchNotifyWarn).apply { isChecked = prefs.getBoolean("notify_warning", true); setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean("notify_warning", on).apply() } }
        findViewById<MaterialSwitch>(R.id.switchAmoled).apply { isChecked = prefs.getBoolean("amoled_black", false); setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean("amoled_black", on).apply(); refreshAllUI() } }

        val tChip = when (prefs.getString("theme_mode", "dark")) { "light" -> R.id.chipThemeLight; "system" -> R.id.chipThemeSys; else -> R.id.chipThemeDark }
        findViewById<ChipGroup>(R.id.chipsThemeMode).apply {
            check(tChip)
            setOnCheckedStateChangeListener { _, ids ->
                val mode = when (ids.firstOrNull()) { R.id.chipThemeLight -> "light"; R.id.chipThemeSys -> "system"; else -> "dark" }
                prefs.edit().putString("theme_mode", mode).apply(); refreshAllUI()
            }
        }
        val accIds = listOf(R.id.chipAcc0, R.id.chipAcc1, R.id.chipAcc2, R.id.chipAcc3)
        findViewById<ChipGroup>(R.id.chipsAccent).apply {
            check(accIds.getOrElse(prefs.getInt("accent_idx", 0)) { R.id.chipAcc0 })
            setOnCheckedStateChangeListener { _, ids -> prefs.edit().putInt("accent_idx", accIds.indexOf(ids.firstOrNull()).coerceAtLeast(0)).apply(); refreshAllUI() }
        }
        findViewById<MaterialButton>(R.id.btnExport).setOnClickListener {
            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("MacroBackup", MacroStorage.exportBackupJson(this)))
            Toast.makeText(this, "تم نسخ النسخة الاحتياطية للحافظة", Toast.LENGTH_SHORT).show()
        }
        findViewById<MaterialButton>(R.id.btnImport).setOnClickListener {
            val txt = (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)?.text?.toString() ?: ""
            if (MacroStorage.importBackupJson(this, txt)) { refreshAllUI(); Toast.makeText(this, "تمت الاستعادة بنجاح", Toast.LENGTH_SHORT).show() }
            else Toast.makeText(this, "الحافظة لا تحتوي نسخة صالحة", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshAllUI() {
        colors = ThemePalette.get(this)
        applyPaletteToShell()
        refreshHeaderBadge()
        renderDashboard()
        renderMacrosList()
        renderPresetsList()
        renderActivityList()
        renderSettingsStatus()
        syncDashboardCountdown(immediate = true)
    }

    private fun applyPaletteToShell() {
        findViewById<View>(R.id.rootCoordinator).setBackgroundColor(colors.bgMain)
        findViewById<TextView>(R.id.tvHeaderTitle).setTextColor(colors.textPrimary)
        findViewById<TextView>(R.id.tvHeaderSub).setTextColor(colors.textSecondary)
        findViewById<ImageView>(R.id.btnQuickTheme).apply {
            setImageResource(if (colors.isDark) R.drawable.ic_sun else R.drawable.ic_moon)
            setColorFilter(colors.textPrimary); background = MacroBuilderHelper.roundedBg(colors.tonalSurface, colors.border, 100f, this@MainActivity)
        }
        bottomNav.setBackgroundColor(colors.bgSecondary)
        val navSt = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(colors.accent, colors.textSecondary))
        bottomNav.itemIconTintList = navSt; bottomNav.itemTextColor = navSt
        bottomNav.itemActiveIndicatorColor = ColorStateList.valueOf(colors.accentContainer)
        fab.backgroundTintList = ColorStateList.valueOf(colors.accent); fab.setTextColor(colors.onAccent); fab.iconTint = ColorStateList.valueOf(colors.onAccent)
    }

    private fun styleCard(card: MaterialCardView) { card.setCardBackgroundColor(colors.cardBg); card.strokeColor = colors.border }

    private fun stylePill(tv: TextView, txt: String, col: Int) {
        tv.text = txt; tv.setTextColor(col)
        tv.background = MacroBuilderHelper.roundedBg(Color.argb(30, Color.red(col), Color.green(col), Color.blue(col)), col, 100f, this)
    }

    private fun refreshHeaderBadge() {
        val enabled = getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE).getBoolean("global_enabled", true)
        val badge = findViewById<TextView>(R.id.tvHeaderBadge)
        if (enabled && MacroLockService.isConnected) stylePill(badge, "نشط", colors.success)
        else stylePill(badge, if (!enabled) "متوقف" else "بحاجة صلاحية", colors.warning)
    }

    private fun isAccEnabled(): Boolean {
        val exp = ComponentName(this, MacroLockService::class.java)
        val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.split(':').any { ComponentName.unflattenFromString(it) == exp }
    }

    private fun renderDashboard() {
        val prefs = getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE)
        styleCard(findViewById(R.id.cardGlobalSwitch))
        findViewById<TextView>(R.id.tvGlobalTitle).setTextColor(colors.textPrimary)
        findViewById<TextView>(R.id.tvGlobalDesc).setTextColor(colors.textSecondary)

        val permCard = findViewById<MaterialCardView>(R.id.cardDashPerm).apply { styleCard(this) }
        permCard.visibility = if (isAccEnabled() && MacroLockService.isConnected) View.GONE else View.VISIBLE
        findViewById<TextView>(R.id.tvDashPermTitle).apply { text = if (isAccEnabled()) "الخدمة متوقفة — أعد تفعيلها" else "الصلاحية غير مفعلة"; setTextColor(colors.warning) }
        findViewById<TextView>(R.id.tvDashPermSub).setTextColor(colors.textSecondary)
        findViewById<MaterialButton>(R.id.btnFixPermDash).apply { setBackgroundColor(colors.accent); setTextColor(colors.onAccent) }

        styleCard(findViewById(R.id.cardCountdown))
        findViewById<TextView>(R.id.tvActiveRuleName).setTextColor(colors.textPrimary)
        findViewById<TextView>(R.id.tvActiveRuleSub).setTextColor(colors.textSecondary)
        findViewById<CircularTimerView>(R.id.circularTimer).setBaseColors(colors.tonalSurface, colors.textPrimary, colors.textSecondary)

        listOf(R.id.statCard1, R.id.statCard2, R.id.statCard3).forEach { styleCard(findViewById(it)) }
        val rules = MacroStorage.loadRules(this)
        findViewById<TextView>(R.id.tvStatRules).apply { text = "${rules.count { it.enabled }}"; setTextColor(colors.accent) }
        findViewById<TextView>(R.id.tvStatTriggers).apply { text = "${prefs.getInt("triggers_today", 0)}"; setTextColor(colors.textPrimary) }
        findViewById<TextView>(R.id.tvStatCompleted).apply { text = "${prefs.getInt("completed_sessions", 0)}"; setTextColor(colors.success) }
        listOf(R.id.tvStatRulesLbl, R.id.tvStatTriggersLbl, R.id.tvStatCompletedLbl, R.id.tvDashPreviewHeader, R.id.tvDashEmpty).forEach { findViewById<TextView>(it).setTextColor(colors.textSecondary) }

        val prev = findViewById<LinearLayout>(R.id.dashPreviewContainer).apply { removeAllViews() }
        findViewById<TextView>(R.id.tvDashEmpty).visibility = if (rules.isEmpty()) View.VISIBLE else View.GONE
        rules.filter { it.enabled }.take(4).forEach { prev.addView(buildRuleCardView(it, prev)) }
    }

    private fun syncDashboardCountdown(immediate: Boolean = false) {
        val timerView = findViewById<CircularTimerView>(R.id.circularTimer)
        val row = findViewById<LinearLayout>(R.id.countdownActionsRow)
        val tvName = findViewById<TextView>(R.id.tvActiveRuleName)
        val tvSub = findViewById<TextView>(R.id.tvActiveRuleSub)
        val ivIcon = findViewById<ImageView>(R.id.ivActiveAppIcon)
        val pill = findViewById<TextView>(R.id.tvTimerStatePill)
        val btnPause = findViewById<MaterialButton>(R.id.btnPauseTimer)
        val state = MacroLockService.timerState

        if (state != lastRenderedState && AnimUtil.animationsEnabled(this)) {
            TransitionManager.beginDelayedTransition(findViewById(R.id.countdownInner))
            lastRenderedState = state
        }

        when (state) {
            MacroLockService.TimerState.RUNNING -> {
                row.visibility = View.VISIBLE; btnPause.text = "إيقاف مؤقت"
                tvName.text = MacroLockService.activeRuleName
                tvSub.text = "نشط في: ${MacroLockService.activePkg.substringAfterLast('.')}"
                stylePill(pill, "جاري العد", colors.accent)
                timerView.updateState(MacroLockService.remainingSec, MacroLockService.totalSec, "متبقي", colors.accent, immediate)
                try { ivIcon.setImageDrawable(packageManager.getApplicationIcon(MacroLockService.activePkg)) } catch (_: Exception) { ivIcon.setImageResource(R.mipmap.ic_launcher) }
            }
            MacroLockService.TimerState.AUTO_PAUSED -> {
                row.visibility = View.VISIBLE; btnPause.text = "تثبيت الإيقاف"
                tvName.text = "متوقف — في انتظار التطبيق المستهدف"
                tvSub.text = "سيستأنف العد تلقائياً عند عودتك إلى ${MacroLockService.activeRuleName}"
                stylePill(pill, "توقف تلقائي", colors.warning)
                timerView.updateState(MacroLockService.remainingSec, MacroLockService.totalSec, "بانتظار العودة", colors.warning, immediate)
                try { ivIcon.setImageDrawable(packageManager.getApplicationIcon(MacroLockService.activePkg)) } catch (_: Exception) { ivIcon.setImageResource(R.mipmap.ic_launcher) }
            }
            MacroLockService.TimerState.MANUALLY_PAUSED -> {
                row.visibility = View.VISIBLE; btnPause.text = "استئناف"
                tvName.text = "متوقف مؤقتاً يدوياً"
                tvSub.text = "اضغط استئناف للمتابعة (${MacroLockService.activeRuleName})"
                stylePill(pill, "متوقف يدوياً", colors.textSecondary)
                timerView.updateState(MacroLockService.remainingSec, MacroLockService.totalSec, "متوقف يدوياً", colors.textSecondary, immediate)
                try { ivIcon.setImageDrawable(packageManager.getApplicationIcon(MacroLockService.activePkg)) } catch (_: Exception) { ivIcon.setImageResource(R.mipmap.ic_launcher) }
            }
            MacroLockService.TimerState.COMPLETED -> {
                row.visibility = View.GONE
                tvName.text = "تم إكمال المؤقت بنجاح"
                tvSub.text = "تم تنفيذ إجراءات ${MacroLockService.activeRuleName}"
                stylePill(pill, "مكتمل", colors.success)
                timerView.updateState(0, 1, "مكتمل", colors.success, immediate)
            }
            MacroLockService.TimerState.INACTIVE -> {
                row.visibility = View.GONE
                tvName.text = "لا يوجد مؤقت نشط"
                tvSub.text = "افتح أي تطبيق ضمن قواعدك لبدء العد"
                stylePill(pill, "جاهز", colors.textSecondary)
                timerView.updateState(0, 1, "جاهز", colors.tonalSurface, immediate)
                ivIcon.setImageResource(R.mipmap.ic_launcher)
            }
        }
    }

    private fun renderMacrosList() {
        findViewById<EditText>(R.id.etSearchRules).apply {
            background = MacroBuilderHelper.roundedBg(colors.tonalSurface, colors.border, 16f, this@MainActivity)
            setTextColor(colors.textPrimary); setHintTextColor(colors.textSecondary)
        }
        val cont = findViewById<LinearLayout>(R.id.macrosListContainer).apply { removeAllViews() }
        val all = MacroStorage.loadRules(this)
        val filtered = all.filter { r ->
            (when (rulesFilter) { 1 -> r.enabled; 2 -> !r.enabled; else -> true }) &&
                (rulesQuery.isEmpty() || r.name.lowercase().contains(rulesQuery) || r.packages.any { it.lowercase().contains(rulesQuery) })
        }
        if (filtered.isEmpty()) {
            cont.addView(TextView(this).apply {
                text = if (all.isEmpty()) "لا توجد قواعد — أضف قاعدة جديدة" else "لا توجد نتائج مطابقة للبحث"
                setTextColor(colors.textSecondary); gravity = Gravity.CENTER; setPadding(0, 80, 0, 80)
            })
        } else filtered.forEach { cont.addView(buildRuleCardView(it, cont)) }
    }

    private fun buildRuleCardView(rule: MacroRule, parent: ViewGroup): View {
        val v = LayoutInflater.from(this).inflate(R.layout.item_rule_card, parent, false)
        styleCard(v.findViewById(R.id.ruleCardRoot))
        AnimUtil.applyPress(v)
        val iv = v.findViewById<ImageView>(R.id.ivRuleAppIcon)
        try { iv.setImageDrawable(packageManager.getApplicationIcon(rule.packages.firstOrNull() ?: "")) } catch (_: Exception) { iv.setImageResource(R.mipmap.ic_launcher) }
        v.findViewById<TextView>(R.id.tvRuleTitle).apply { text = rule.name; setTextColor(if (rule.enabled) colors.textPrimary else colors.textDisabled) }
        val dur = if (rule.isSecondsMode) "${rule.durationSeconds} ث" else "${rule.durationSeconds / 60} د"
        val modeTxt = if (rule.pauseOnExit) "استئناف تلقائي" else "تصفير عند الخروج"
        v.findViewById<TextView>(R.id.tvRuleMeta).apply { text = "$dur  •  ${rule.packages.size} تطبيق  •  $modeTxt"; setTextColor(colors.textSecondary) }
        v.findViewById<MaterialSwitch>(R.id.switchRule).apply {
            isChecked = rule.enabled
            setOnCheckedChangeListener { _, on ->
                val list = MacroStorage.loadRules(this@MainActivity); list.find { it.id == rule.id }?.enabled = on
                MacroStorage.saveRules(this@MainActivity, list); renderDashboard()
            }
        }
        v.setOnClickListener {
            MacroBuilderHelper.openBuilder(this, colors, rule) { upd ->
                val list = MacroStorage.loadRules(this); val idx = list.indexOfFirst { it.id == upd.id }
                if (idx >= 0) list[idx] = upd; MacroStorage.saveRules(this, list); refreshAllUI()
            }
        }
        v.findViewById<ImageView>(R.id.btnRuleMenu).setOnClickListener { anchor ->
            PopupMenu(this, anchor).apply {
                menu.add(0, 1, 0, "تعديل"); menu.add(0, 2, 1, "تكرار"); menu.add(0, 3, 2, "حذف")
                setOnMenuItemClickListener { mi ->
                    val list = MacroStorage.loadRules(this@MainActivity)
                    when (mi.itemId) {
                        1 -> v.performClick()
                        2 -> { list.add(0, rule.copy(id = java.util.UUID.randomUUID().toString(), name = "${rule.name} (نسخة)")); MacroStorage.saveRules(this@MainActivity, list); refreshAllUI() }
                        3 -> { list.removeAll { it.id == rule.id }; MacroStorage.saveRules(this@MainActivity, list); refreshAllUI() }
                    }; true
                }
            }.show()
        }
        return v
    }

    private fun renderPresetsList() {
        val cont = findViewById<LinearLayout>(R.id.presetsContainer).apply { removeAllViews() }
        MacroStorage.presets().forEach { tpl ->
            val v = LayoutInflater.from(this).inflate(R.layout.item_preset_card, cont, false)
            styleCard(v.findViewById(R.id.presetCardRoot))
            val iv = v.findViewById<ImageView>(R.id.ivPresetIcon)
            val found = tpl.suggestedPkgs.firstOrNull { p -> try { packageManager.getApplicationInfo(p, 0); true } catch (_: Exception) { false } }
            if (found != null) { try { iv.setImageDrawable(packageManager.getApplicationIcon(found)) } catch (_: Exception) { iv.setImageResource(R.mipmap.ic_launcher) } }
            else iv.setImageResource(R.mipmap.ic_launcher)

            v.findViewById<TextView>(R.id.tvPresetTitle).apply { text = tpl.title; setTextColor(colors.textPrimary) }
            v.findViewById<TextView>(R.id.tvPresetDesc).apply { text = tpl.subtitle; setTextColor(colors.textSecondary) }
            v.findViewById<TextView>(R.id.tvPresetDuration).apply {
                text = if (tpl.isSecMode) "${tpl.durationSec} ث" else "${tpl.durationSec / 60} د"
                setTextColor(colors.onAccentContainer); background = MacroBuilderHelper.roundedBg(colors.accentContainer, Color.TRANSPARENT, 100f, this@MainActivity)
            }
            v.findViewById<MaterialButton>(R.id.btnUsePreset).apply {
                setBackgroundColor(colors.accent); setTextColor(colors.onAccent); AnimUtil.applyPress(this)
                setOnClickListener {
                    val rule = MacroRule(name = tpl.title, packages = tpl.suggestedPkgs.toMutableList(), durationSeconds = tpl.durationSec, isSecondsMode = tpl.isSecMode, actionStopMedia = tpl.stopMedia, actionHome = tpl.goHome, actionLowerVolume = tpl.lowerVol, actionLock = tpl.lockScreen)
                    MacroBuilderHelper.openBuilder(this@MainActivity, colors, rule) { saved ->
                        val list = MacroStorage.loadRules(this@MainActivity); list.add(0, saved); MacroStorage.saveRules(this@MainActivity, list)
                        refreshAllUI(); bottomNav.selectedItemId = R.id.nav_macros
                    }
                }
            }
            cont.addView(v)
        }
    }

    private fun renderActivityList() {
        findViewById<TextView>(R.id.btnClearLogs).setTextColor(colors.error)
        val cont = findViewById<LinearLayout>(R.id.activityListContainer).apply { removeAllViews() }
        val logs = MacroStorage.loadLogs(this).filter { when (logFilter) { 1 -> it.status == "success"; 2 -> it.status == "skipped"; else -> true } }
        if (logs.isEmpty()) {
            cont.addView(TextView(this).apply { text = "لا يوجد نشاط مسجل بعد"; setTextColor(colors.textSecondary); gravity = Gravity.CENTER; setPadding(0, 80, 0, 80) })
            return
        }
        val fmt = SimpleDateFormat("hh:mm a", Locale.getDefault())
        val dateFmt = SimpleDateFormat("dd MMM", Locale.getDefault())
        val todayCal = Calendar.getInstance()
        var lastHeader = ""
        logs.forEach { item ->
            val c = Calendar.getInstance().apply { timeInMillis = item.timestamp }
            val hdr = when {
                c.get(Calendar.YEAR) == todayCal.get(Calendar.YEAR) && c.get(Calendar.DAY_OF_YEAR) == todayCal.get(Calendar.DAY_OF_YEAR) -> "اليوم"
                c.get(Calendar.YEAR) == todayCal.get(Calendar.YEAR) && c.get(Calendar.DAY_OF_YEAR) == todayCal.get(Calendar.DAY_OF_YEAR) - 1 -> "أمس"
                else -> dateFmt.format(Date(item.timestamp))
            }
            if (hdr != lastHeader) {
                lastHeader = hdr
                cont.addView(TextView(this).apply { text = hdr; textSize = 12f; setTextColor(colors.textSecondary); setPadding(4, 12, 4, 8) })
            }
            val v = LayoutInflater.from(this).inflate(R.layout.item_activity_row, cont, false)
            styleCard(v.findViewById(R.id.actCardRoot))
            try { v.findViewById<ImageView>(R.id.ivActIcon).setImageDrawable(packageManager.getApplicationIcon(item.pkg)) } catch (_: Exception) { v.findViewById<ImageView>(R.id.ivActIcon).setImageResource(R.mipmap.ic_launcher) }
            v.findViewById<TextView>(R.id.tvActTitle).apply { text = item.ruleName; setTextColor(colors.textPrimary) }
            v.findViewById<TextView>(R.id.tvActDetail).apply { text = item.detail; setTextColor(when (item.status) { "success" -> colors.success; "error" -> colors.error; else -> colors.warning }) }
            v.findViewById<TextView>(R.id.tvActTime).apply { text = fmt.format(Date(item.timestamp)); setTextColor(colors.textSecondary) }
            cont.addView(v)
        }
    }

    private fun renderSettingsStatus() {
        listOf(R.id.cardSetGen, R.id.cardSetPerms, R.id.cardSetNotif, R.id.cardSetAppear, R.id.cardSetData).forEach { styleCard(findViewById(it)) }
        listOf(R.id.tvSetGenHdr, R.id.tvSetPermsHdr, R.id.tvSetNotifHdr, R.id.tvSetAppHdr, R.id.tvSetDataHdr, R.id.tvVersionInfo).forEach { findViewById<TextView>(it).setTextColor(colors.textSecondary) }
        listOf(R.id.tvGraceLbl, R.id.tvSetHapticLbl, R.id.tvSetNotifyStartLbl, R.id.tvSetNotifyWarnLbl, R.id.tvSetAmoledLbl).forEach { findViewById<TextView>(it).setTextColor(colors.textPrimary) }
        val accOk = isAccEnabled() && MacroLockService.isConnected
        findViewById<TextView>(R.id.tvSetAccStatus).apply {
            text = if (accOk) "خدمة القفل: متصلة وتعمل ✓" else if (isAccEnabled()) "خدمة القفل: متوقفة — أعد تفعيلها" else "خدمة القفل: غير مفعلة ✕"
            setTextColor(if (accOk) colors.success else colors.warning)
        }
        findViewById<MaterialButton>(R.id.btnSetAcc).apply { setBackgroundColor(colors.accent); setTextColor(colors.onAccent) }
    }
}
