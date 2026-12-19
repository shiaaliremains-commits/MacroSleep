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
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.NestedScrollView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.ChipGroup
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.materialswitch.MaterialSwitch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private var currentTab = 0
    private var rulesFilter = 0
    private var logFilter = 0
    private var rulesQuery = ""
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
        setContentView(R.layout.activity_main)

        bottomNav = findViewById(R.id.bottomNav)
        fab = findViewById(R.id.fabNewMacro)
        pages = listOf(
            findViewById(R.id.pageDashboard),
            findViewById(R.id.pageMacros),
            findViewById(R.id.pagePresets),
            findViewById(R.id.pageActivity),
            findViewById(R.id.pageSettings)
        )

        setupNavigation()
        setupDashboardControls()
        setupMacrosControls()
        setupActivityControls()
        setupSettingsControls()
        refreshAllUI()
    }

    override fun onResume() {
        super.onResume()
        refreshAllUI()
        uiHandler.post(tickSync)
    }

    override fun onPause() {
        super.onPause()
        uiHandler.removeCallbacks(tickSync)
    }

    private fun setupNavigation() {
        bottomNav.setOnItemSelectedListener { item ->
            val idx = when (item.itemId) {
                R.id.nav_dashboard -> 0
                R.id.nav_macros -> 1
                R.id.nav_presets -> 2
                R.id.nav_activity -> 3
                R.id.nav_settings -> 4
                else -> 0
            }
            if (idx != currentTab) {
                pages[currentTab].visibility = View.GONE
                currentTab = idx
                pages[idx].alpha = 0f
                pages[idx].visibility = View.VISIBLE
                pages[idx].animate().alpha(1f).setDuration(200).start()
                if (idx <= 1) fab.show() else fab.hide()
                refreshAllUI()
            }
            true
        }

        findViewById<NestedScrollView>(R.id.pageDashboard).setOnScrollChangeListener(NestedScrollView.OnScrollChangeListener { _, _, sy, _, osy ->
            if (sy > osy + 10) fab.shrink() else if (sy < osy - 10) fab.extend()
        })

        fab.setOnClickListener {
            MacroBuilderHelper.openBuilder(this, colors, null) { newRule ->
                val list = MacroStorage.loadRules(this)
                list.add(0, newRule)
                MacroStorage.saveRules(this, list)
                refreshAllUI()
                Toast.makeText(this, "تم حفظ القاعدة بنجاح", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setupDashboardControls() {
        val prefs = getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE)
        findViewById<ImageView>(R.id.btnQuickTheme).setOnClickListener {
            val cur = prefs.getString("theme_mode", "dark") ?: "dark"
            val next = if (cur == "dark") "light" else "dark"
            prefs.edit().putString("theme_mode", next).apply()
            refreshAllUI()
        }
        findViewById<MaterialSwitch>(R.id.switchGlobal).apply {
            isChecked = prefs.getBoolean("global_enabled", true)
            setOnCheckedChangeListener { _, on ->
                if (on && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
                }
                prefs.edit().putBoolean("global_enabled", on).apply()
                refreshHeaderBadge()
            }
        }
        findViewById<MaterialButton>(R.id.btnFixPermDash).setOnClickListener {
            bottomNav.selectedItemId = R.id.nav_settings
        }
        findViewById<MaterialButton>(R.id.btnPauseTimer).setOnClickListener { MacroLockService.instance?.togglePauseTimer(); syncDashboardCountdown() }
        findViewById<MaterialButton>(R.id.btnExtendTimer).setOnClickListener { MacroLockService.instance?.extendActiveTimer(); syncDashboardCountdown() }
        findViewById<MaterialButton>(R.id.btnCancelTimer).setOnClickListener { MacroLockService.instance?.cancelActiveTimer(true); syncDashboardCountdown() }
    }

    private fun setupMacrosControls() {
        findViewById<EditText>(R.id.etSearchRules).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun afterTextChanged(s: Editable?) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {
                rulesQuery = s?.toString()?.trim()?.lowercase() ?: ""
                renderMacrosList()
            }
        })
        findViewById<ChipGroup>(R.id.chipsRulesFilter).setOnCheckedStateChangeListener { _, checkedIds ->
            val id = checkedIds.firstOrNull()
            rulesFilter = when (id) { R.id.chipFilterOn -> 1; R.id.chipFilterOff -> 2; else -> 0 }
            renderMacrosList()
        }
    }

    private fun setupActivityControls() {
        findViewById<ChipGroup>(R.id.chipsLogFilter).setOnCheckedStateChangeListener { _, checkedIds ->
            val id = checkedIds.firstOrNull()
            logFilter = when (id) { R.id.chipLogOk -> 1; R.id.chipLogSkip -> 2; else -> 0 }
            renderActivityList()
        }
        findViewById<TextView>(R.id.btnClearLogs).setOnClickListener {
            MacroStorage.clearLogs(this); renderActivityList()
        }
    }

    @SuppressLint("BatteryLife")
    private fun setupSettingsControls() {
        val prefs = getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE)
        findViewById<MaterialButton>(R.id.btnSetAppInfo).setOnClickListener {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply { data = Uri.fromParts("package", packageName, null) })
        }
        findViewById<MaterialButton>(R.id.btnSetAcc).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        findViewById<MaterialButton>(R.id.btnSetBattery).setOnClickListener {
            try { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply { data = Uri.parse("package:$packageName") }) }
            catch (_: Exception) { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
        findViewById<MaterialButton>(R.id.btnSetDnd).setOnClickListener {
            try { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) } catch (_: Exception) {}
        }
        findViewById<MaterialSwitch>(R.id.switchNotifyStart).apply {
            isChecked = prefs.getBoolean("notify_start", true)
            setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean("notify_start", on).apply() }
        }
        findViewById<MaterialSwitch>(R.id.switchNotifyWarn).apply {
            isChecked = prefs.getBoolean("notify_warning", true)
            setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean("notify_warning", on).apply() }
        }
        findViewById<MaterialSwitch>(R.id.switchAmoled).apply {
            isChecked = prefs.getBoolean("amoled_black", false)
            setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean("amoled_black", on).apply(); refreshAllUI() }
        }

        val themeChipId = when (prefs.getString("theme_mode", "dark")) {
            "light" -> R.id.chipThemeLight; "system" -> R.id.chipThemeSys; else -> R.id.chipThemeDark
        }
        findViewById<ChipGroup>(R.id.chipsThemeMode).apply {
            check(themeChipId)
            setOnCheckedStateChangeListener { _, ids ->
                val mode = when (ids.firstOrNull()) { R.id.chipThemeLight -> "light"; R.id.chipThemeSys -> "system"; else -> "dark" }
                prefs.edit().putString("theme_mode", mode).apply(); refreshAllUI()
            }
        }

        val accIds = listOf(R.id.chipAcc0, R.id.chipAcc1, R.id.chipAcc2, R.id.chipAcc3)
        findViewById<ChipGroup>(R.id.chipsAccent).apply {
            check(accIds.getOrElse(prefs.getInt("accent_idx", 0)) { R.id.chipAcc0 })
            setOnCheckedStateChangeListener { _, ids ->
                val idx = accIds.indexOf(ids.firstOrNull()).coerceAtLeast(0)
                prefs.edit().putInt("accent_idx", idx).apply(); refreshAllUI()
            }
        }

        findViewById<MaterialButton>(R.id.btnExport).setOnClickListener {
            val json = MacroStorage.exportBackupJson(this)
            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("MacroBackup", json))
            Toast.makeText(this, "تم نسخ النسخة الاحتياطية للحافظة", Toast.LENGTH_SHORT).show()
        }
        findViewById<MaterialButton>(R.id.btnImport).setOnClickListener {
            val clip = (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
            val txt = clip?.getItemAt(0)?.text?.toString() ?: ""
            if (MacroStorage.importBackupJson(this, txt)) {
                refreshAllUI(); Toast.makeText(this, "تمت الاستعادة بنجاح", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "الحافظة لا تحتوي نسخة صالحة", Toast.LENGTH_SHORT).show()
            }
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
        syncDashboardCountdown()
    }

    private fun applyPaletteToShell() {
        findViewById<View>(R.id.rootCoordinator).setBackgroundColor(colors.bgMain)
        findViewById<TextView>(R.id.tvHeaderTitle).setTextColor(colors.textPrimary)
        findViewById<TextView>(R.id.tvHeaderSub).setTextColor(colors.textSecondary)
        findViewById<ImageView>(R.id.btnQuickTheme).apply {
            setImageResource(if (colors.isDark) R.drawable.ic_sun else R.drawable.ic_moon)
            setColorFilter(colors.textPrimary)
            background = MacroBuilderHelper.roundedBg(colors.tonalSurface, colors.border, 100f, this@MainActivity)
        }

        bottomNav.setBackgroundColor(colors.bgSecondary)
        val navStates = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(colors.accent, colors.textSecondary))
        bottomNav.itemIconTintList = navStates
        bottomNav.itemTextColor = navStates
        bottomNav.itemActiveIndicatorColor = ColorStateList.valueOf(colors.accentContainer)

        fab.backgroundTintList = ColorStateList.valueOf(colors.accent)
        fab.setTextColor(colors.onAccent)
        fab.iconTint = ColorStateList.valueOf(colors.onAccent)
    }

    private fun styleCard(card: MaterialCardView) {
        card.setCardBackgroundColor(colors.cardBg)
        card.strokeColor = colors.border
    }

    private fun refreshHeaderBadge() {
        val enabled = getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE).getBoolean("global_enabled", true)
        val badge = findViewById<TextView>(R.id.tvHeaderBadge)
        if (enabled && MacroLockService.isConnected) {
            badge.text = "نشط"
            badge.setTextColor(colors.success)
            badge.background = MacroBuilderHelper.roundedBg(Color.argb(30, Color.red(colors.success), Color.green(colors.success), Color.blue(colors.success)), colors.success, 100f, this)
        } else {
            badge.text = if (!enabled) "متوقف" else "بحاجة صلاحية"
            badge.setTextColor(colors.warning)
            badge.background = MacroBuilderHelper.roundedBg(Color.argb(30, Color.red(colors.warning), Color.green(colors.warning), Color.blue(colors.warning)), colors.warning, 100f, this)
        }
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

        val permCard = findViewById<MaterialCardView>(R.id.cardDashPerm)
        styleCard(permCard)
        val ok = isAccEnabled() && MacroLockService.isConnected
        permCard.visibility = if (ok) View.GONE else View.VISIBLE
        findViewById<TextView>(R.id.tvDashPermTitle).apply {
            text = if (isAccEnabled()) "الخدمة متوقفة — أعد تفعيلها" else "الصلاحية غير مفعلة"
            setTextColor(colors.warning)
        }
        findViewById<TextView>(R.id.tvDashPermSub).setTextColor(colors.textSecondary)
        findViewById<MaterialButton>(R.id.btnFixPermDash).apply { setBackgroundColor(colors.accent); setTextColor(colors.onAccent) }

        styleCard(findViewById(R.id.cardCountdown))
        findViewById<TextView>(R.id.tvActiveRuleName).setTextColor(colors.textPrimary)
        findViewById<TextView>(R.id.tvActiveRuleSub).setTextColor(colors.textSecondary)
        findViewById<CircularTimerView>(R.id.circularTimer).setColors(colors.tonalSurface, colors.accent, colors.textPrimary, colors.textSecondary)

        listOf(R.id.statCard1, R.id.statCard2, R.id.statCard3).forEach { styleCard(findViewById(it)) }
        val rules = MacroStorage.loadRules(this)
        findViewById<TextView>(R.id.tvStatRules).apply { text = "${rules.count { it.enabled }}"; setTextColor(colors.accent) }
        findViewById<TextView>(R.id.tvStatTriggers).apply { text = "${prefs.getInt("triggers_today", 0)}"; setTextColor(colors.textPrimary) }
        findViewById<TextView>(R.id.tvStatCompleted).apply { text = "${prefs.getInt("completed_sessions", 0)}"; setTextColor(colors.success) }
        listOf(R.id.tvStatRulesLbl, R.id.tvStatTriggersLbl, R.id.tvStatCompletedLbl, R.id.tvDashPreviewHeader, R.id.tvDashEmpty).forEach {
            findViewById<TextView>(it).setTextColor(colors.textSecondary)
        }

        val prev = findViewById<LinearLayout>(R.id.dashPreviewContainer)
        prev.removeAllViews()
        val activeRules = rules.filter { it.enabled }.take(4)
        findViewById<TextView>(R.id.tvDashEmpty).visibility = if (rules.isEmpty()) View.VISIBLE else View.GONE
        activeRules.forEach { prev.addView(buildRuleCardView(it, prev)) }
    }

    private fun syncDashboardCountdown() {
        val timerView = findViewById<CircularTimerView>(R.id.circularTimer)
        val row = findViewById<LinearLayout>(R.id.countdownActionsRow)
        val tvName = findViewById<TextView>(R.id.tvActiveRuleName)
        val tvSub = findViewById<TextView>(R.id.tvActiveRuleSub)
        val ivIcon = findViewById<ImageView>(R.id.ivActiveAppIcon)

        if (MacroLockService.isCounting) {
            row.visibility = View.VISIBLE
            tvName.text = MacroLockService.activeRuleName
            tvSub.text = if (MacroLockService.isPaused) "المؤقت متوقف مؤقتاً" else "تطبيق نشط: ${MacroLockService.activePkg.substringAfterLast('.')}"
            timerView.updateState(MacroLockService.remainingSec, MacroLockService.totalSec, if (MacroLockService.isPaused) "متوقف" else "متبقي")
            findViewById<MaterialButton>(R.id.btnPauseTimer).text = if (MacroLockService.isPaused) "استئناف" else "إيقاف مؤقت"
            try { ivIcon.setImageDrawable(packageManager.getApplicationIcon(MacroLockService.activePkg)) } catch (_: Exception) { ivIcon.setImageResource(R.mipmap.ic_launcher) }
        } else {
            row.visibility = View.GONE
            tvName.text = "لا يوجد مؤقت نشط"
            tvSub.text = "افتح أي تطبيق ضمن قواعدك لبدء العد"
            timerView.updateState(0, 1, "جاهز")
            ivIcon.setImageResource(R.mipmap.ic_launcher)
        }
    }

    private fun renderMacrosList() {
        findViewById<EditText>(R.id.etSearchRules).apply {
            background = MacroBuilderHelper.roundedBg(colors.tonalSurface, colors.border, 16f, this@MainActivity)
            setTextColor(colors.textPrimary); setHintTextColor(colors.textSecondary)
        }
        val cont = findViewById<LinearLayout>(R.id.macrosListContainer)
        cont.removeAllViews()
        val all = MacroStorage.loadRules(this)
        val filtered = all.filter { r ->
            val matchFilter = when (rulesFilter) { 1 -> r.enabled; 2 -> !r.enabled; else -> true }
            val matchQuery = rulesQuery.isEmpty() || r.name.lowercase().contains(rulesQuery) || r.packages.any { it.lowercase().contains(rulesQuery) }
            matchFilter && matchQuery
        }
        if (filtered.isEmpty()) {
            val empty = TextView(this).apply {
                text = if (all.isEmpty()) "لا توجد قواعد — أضف قاعدة جديدة" else "لا توجد نتائج مطابقة للبحث"
                setTextColor(colors.textSecondary); gravity = android.view.Gravity.CENTER; setPadding(0, 60, 0, 60)
            }
            cont.addView(empty)
        } else {
            filtered.forEach { cont.addView(buildRuleCardView(it, cont)) }
        }
    }

    private fun buildRuleCardView(rule: MacroRule, parent: ViewGroup): View {
        val v = LayoutInflater.from(this).inflate(R.layout.item_rule_card, parent, false)
        styleCard(v.findViewById(R.id.ruleCardRoot))
        val iv = v.findViewById<ImageView>(R.id.ivRuleAppIcon)
        val firstPkg = rule.packages.firstOrNull() ?: ""
        try { iv.setImageDrawable(packageManager.getApplicationIcon(firstPkg)) } catch (_: Exception) { iv.setImageResource(R.mipmap.ic_launcher) }

        v.findViewById<TextView>(R.id.tvRuleTitle).apply { text = rule.name; setTextColor(if (rule.enabled) colors.textPrimary else colors.textDisabled) }
        val dur = if (rule.isSecondsMode) "${rule.durationSeconds} ثانية" else "${rule.durationSeconds / 60} دقيقة"
        v.findViewById<TextView>(R.id.tvRuleMeta).apply {
            text = "$dur  •  ${rule.packages.size} تطبيقات"
            setTextColor(colors.textSecondary)
        }
        v.findViewById<MaterialSwitch>(R.id.switchRule).apply {
            isChecked = rule.enabled
            setOnCheckedChangeListener { _, on ->
                val list = MacroStorage.loadRules(this@MainActivity)
                list.find { it.id == rule.id }?.enabled = on
                MacroStorage.saveRules(this@MainActivity, list)
                renderDashboard()
            }
        }
        v.setOnClickListener {
            MacroBuilderHelper.openBuilder(this, colors, rule) { updated ->
                val list = MacroStorage.loadRules(this)
                val idx = list.indexOfFirst { it.id == updated.id }
                if (idx >= 0) list[idx] = updated
                MacroStorage.saveRules(this, list); refreshAllUI()
            }
        }
        v.findViewById<ImageView>(R.id.btnRuleMenu).setOnClickListener { anchor ->
            val pop = PopupMenu(this, anchor)
            pop.menu.add(0, 1, 0, "تعديل")
            pop.menu.add(0, 2, 1, "تكرار")
            pop.menu.add(0, 3, 2, "حذف")
            pop.setOnMenuItemClickListener { mi ->
                val list = MacroStorage.loadRules(this)
                when (mi.itemId) {
                    1 -> v.performClick()
                    2 -> { list.add(0, rule.copy(id = java.util.UUID.randomUUID().toString(), name = "${rule.name} (نسخة)")); MacroStorage.saveRules(this, list); refreshAllUI() }
                    3 -> { list.removeAll { it.id == rule.id }; MacroStorage.saveRules(this, list); refreshAllUI() }
                }
                true
            }
            pop.show()
        }
        return v
    }

    private fun renderPresetsList() {
        val cont = findViewById<LinearLayout>(R.id.presetsContainer)
        cont.removeAllViews()
        MacroStorage.presets().forEach { tpl ->
            val v = LayoutInflater.from(this).inflate(R.layout.item_preset_card, cont, false)
            styleCard(v.findViewById(R.id.presetCardRoot))
            val iv = v.findViewById<ImageView>(R.id.ivPresetIcon)
            val foundPkg = tpl.suggestedPkgs.firstOrNull { p -> try { packageManager.getApplicationInfo(p, 0); true } catch (_: Exception) { false } }
            if (foundPkg != null) { try { iv.setImageDrawable(packageManager.getApplicationIcon(foundPkg)) } catch (_: Exception) { iv.setImageResource(R.mipmap.ic_launcher) } }
            else iv.setImageResource(R.mipmap.ic_launcher)

            v.findViewById<TextView>(R.id.tvPresetTitle).apply { text = tpl.title; setTextColor(colors.textPrimary) }
            v.findViewById<TextView>(R.id.tvPresetDesc).apply { text = tpl.subtitle; setTextColor(colors.textSecondary) }
            v.findViewById<TextView>(R.id.tvPresetDuration).apply {
                text = if (tpl.isSecMode) "${tpl.durationSec} ث" else "${tpl.durationSec / 60} د"
                setTextColor(colors.onAccentContainer)
                background = MacroBuilderHelper.roundedBg(colors.accentContainer, Color.TRANSPARENT, 100f, this@MainActivity)
            }
            v.findViewById<MaterialButton>(R.id.btnUsePreset).apply {
                setBackgroundColor(colors.accent); setTextColor(colors.onAccent)
                setOnClickListener {
                    val rule = MacroRule(
                        name = tpl.title,
                        packages = tpl.suggestedPkgs.toMutableList(),
                        durationSeconds = tpl.durationSec,
                        isSecondsMode = tpl.isSecMode,
                        actionStopMedia = tpl.stopMedia,
                        actionHome = tpl.goHome,
                        actionLowerVolume = tpl.lowerVol,
                        actionLock = tpl.lockScreen
                    )
                    MacroBuilderHelper.openBuilder(this@MainActivity, colors, rule) { saved ->
                        val list = MacroStorage.loadRules(this@MainActivity)
                        list.add(0, saved); MacroStorage.saveRules(this@MainActivity, list)
                        refreshAllUI(); bottomNav.selectedItemId = R.id.nav_macros
                    }
                }
            }
            cont.addView(v)
        }
    }

    private fun renderActivityList() {
        findViewById<TextView>(R.id.btnClearLogs).setTextColor(colors.error)
        val cont = findViewById<LinearLayout>(R.id.activityListContainer)
        cont.removeAllViews()
        val logs = MacroStorage.loadLogs(this).filter {
            when (logFilter) { 1 -> it.status == "success"; 2 -> it.status == "skipped"; else -> true }
        }
        if (logs.isEmpty()) {
            cont.addView(TextView(this).apply {
                text = "لا يوجد نشاط مسجل بعد"; setTextColor(colors.textSecondary)
                gravity = android.view.Gravity.CENTER; setPadding(0, 80, 0, 80)
            })
            return
        }
        val fmt = SimpleDateFormat("hh:mm a", Locale.getDefault())
        logs.forEach { item ->
            val v = LayoutInflater.from(this).inflate(R.layout.item_activity_row, cont, false)
            styleCard(v.findViewById(R.id.actCardRoot))
            val iv = v.findViewById<ImageView>(R.id.ivActIcon)
            try { iv.setImageDrawable(packageManager.getApplicationIcon(item.pkg)) } catch (_: Exception) { iv.setImageResource(R.mipmap.ic_launcher) }
            v.findViewById<TextView>(R.id.tvActTitle).apply { text = item.ruleName; setTextColor(colors.textPrimary) }
            v.findViewById<TextView>(R.id.tvActDetail).apply {
                text = item.detail
                setTextColor(when (item.status) { "success" -> colors.success; "error" -> colors.error; else -> colors.warning })
            }
            v.findViewById<TextView>(R.id.tvActTime).apply { text = fmt.format(Date(item.timestamp)); setTextColor(colors.textSecondary) }
            cont.addView(v)
        }
    }

    private fun renderSettingsStatus() {
        listOf(R.id.cardSetPerms, R.id.cardSetNotif, R.id.cardSetAppear, R.id.cardSetData).forEach { styleCard(findViewById(it)) }
        listOf(R.id.tvSetPermsHdr, R.id.tvSetNotifHdr, R.id.tvSetAppHdr, R.id.tvSetDataHdr, R.id.tvVersionInfo).forEach {
            findViewById<TextView>(it).setTextColor(colors.textSecondary)
        }
        listOf(R.id.tvSetNotifyStartLbl, R.id.tvSetNotifyWarnLbl, R.id.tvSetAmoledLbl).forEach {
            findViewById<TextView>(it).setTextColor(colors.textPrimary)
        }
        val accOk = isAccEnabled() && MacroLockService.isConnected
        findViewById<TextView>(R.id.tvSetAccStatus).apply {
            text = if (accOk) "خدمة القفل: متصلة وتعمل ✓" else if (isAccEnabled()) "خدمة القفل: متوقفة — أعد تفعيلها" else "خدمة القفل: غير مفعلة ✕"
            setTextColor(if (accOk) colors.success else colors.warning)
        }
        findViewById<MaterialButton>(R.id.btnSetAcc).apply { setBackgroundColor(colors.accent); setTextColor(colors.onAccent) }
    }
}
