package com.example.macrosleep

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.*

data class AppItem(val name: String, val packageName: String, val icon: Drawable)

class MainActivity : Activity() {
    private var selectedPackage = ""
    private var selectedAppName = ""
    private var isDarkMode = true
    private var isSecondsMode = false
    private var currentSliderValue = 10
    private val testHandler = Handler(Looper.getMainLooper())

    private lateinit var rootScroll: ScrollView
    private lateinit var tvTitle: TextView
    private lateinit var tvSubtitle: TextView
    private lateinit var btnThemeToggle: LinearLayout
    private lateinit var ivThemeIcon: ImageView
    private lateinit var cardPermission: LinearLayout
    private lateinit var ivPermissionIcon: ImageView
    private lateinit var tvPermissionStatus: TextView
    private lateinit var tvPermissionHint: TextView
    private lateinit var permissionActionsRow: LinearLayout
    private lateinit var btnOpenAppInfo: Button
    private lateinit var btnOpenAccessibility: Button
    private lateinit var btnBattery: Button
    private lateinit var cardApp: LinearLayout
    private lateinit var tvLabelApp: TextView
    private lateinit var ivSelectedAppIcon: ImageView
    private lateinit var tvSelectedApp: TextView
    private lateinit var tvSelectedPkg: TextView
    private lateinit var ivChevronApp: ImageView
    private lateinit var cardTimer: LinearLayout
    private lateinit var tvLabelTimer: TextView
    private lateinit var holdSwitchMode: IosHoldSwitch
    private lateinit var btnMinus: TextView
    private lateinit var btnPlus: TextView
    private lateinit var tvHeroTime: TextView
    private lateinit var scrubSlider: IosScrubSlider
    private lateinit var tvSliderHint: TextView
    private lateinit var cardControl: LinearLayout
    private lateinit var tvLabelEnable: TextView
    private lateinit var tvMacroStatus: TextView
    private lateinit var switchEnable: Switch
    private lateinit var tvLabelToast: TextView
    private lateinit var tvToastHint: TextView
    private lateinit var switchToast: Switch
    private lateinit var btnTestLock: Button
    private lateinit var btnSave: Button

    @SuppressLint("BatteryLife")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        rootScroll = findViewById(R.id.rootScroll)
        tvTitle = findViewById(R.id.tvTitle)
        tvSubtitle = findViewById(R.id.tvSubtitle)
        btnThemeToggle = findViewById(R.id.btnThemeToggle)
        ivThemeIcon = findViewById(R.id.ivThemeIcon)
        cardPermission = findViewById(R.id.cardPermission)
        ivPermissionIcon = findViewById(R.id.ivPermissionIcon)
        tvPermissionStatus = findViewById(R.id.tvPermissionStatus)
        tvPermissionHint = findViewById(R.id.tvPermissionHint)
        permissionActionsRow = findViewById(R.id.permissionActionsRow)
        btnOpenAppInfo = findViewById(R.id.btnOpenAppInfo)
        btnOpenAccessibility = findViewById(R.id.btnOpenAccessibility)
        btnBattery = findViewById(R.id.btnBattery)
        cardApp = findViewById(R.id.cardApp)
        tvLabelApp = findViewById(R.id.tvLabelApp)
        ivSelectedAppIcon = findViewById(R.id.ivSelectedAppIcon)
        tvSelectedApp = findViewById(R.id.tvSelectedApp)
        tvSelectedPkg = findViewById(R.id.tvSelectedPkg)
        ivChevronApp = findViewById(R.id.ivChevronApp)
        cardTimer = findViewById(R.id.cardTimer)
        tvLabelTimer = findViewById(R.id.tvLabelTimer)
        holdSwitchMode = findViewById(R.id.holdSwitchMode)
        btnMinus = findViewById(R.id.btnMinus)
        btnPlus = findViewById(R.id.btnPlus)
        tvHeroTime = findViewById(R.id.tvHeroTime)
        scrubSlider = findViewById(R.id.scrubSlider)
        tvSliderHint = findViewById(R.id.tvSliderHint)
        cardControl = findViewById(R.id.cardControl)
        tvLabelEnable = findViewById(R.id.tvLabelEnable)
        tvMacroStatus = findViewById(R.id.tvMacroStatus)
        switchEnable = findViewById(R.id.switchEnable)
        tvLabelToast = findViewById(R.id.tvLabelToast)
        tvToastHint = findViewById(R.id.tvToastHint)
        switchToast = findViewById(R.id.switchToast)
        btnTestLock = findViewById(R.id.btnTestLock)
        btnSave = findViewById(R.id.btnSave)

        val prefs = getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE)
        selectedPackage = prefs.getString("target_package", "") ?: ""
        selectedAppName = prefs.getString("target_name", "لم يتم اختيار تطبيق") ?: "لم يتم اختيار تطبيق"
        isDarkMode = prefs.getBoolean("is_dark_mode", true)

        val totalSeconds = prefs.getInt("duration_seconds", 600)
        isSecondsMode = prefs.getBoolean("is_seconds_mode", totalSeconds < 60)
        currentSliderValue = if (isSecondsMode) totalSeconds.coerceIn(3, 120) else (totalSeconds / 60).coerceIn(1, 60)
        switchEnable.isChecked = prefs.getBoolean("is_enabled", false)
        switchToast.isChecked = prefs.getBoolean("show_toast", true)

        updateSelectedAppUI()
        applyTheme()
        holdSwitchMode.setSecondsMode(isSecondsMode, false)
        configureSliderForMode()

        listOf(cardPermission, cardApp, cardTimer, cardControl).forEachIndexed { idx, c ->
            c.alpha = 0f; c.translationY = 32f
            c.animate().alpha(1f).translationY(0f).setStartDelay((idx * 60).toLong()).setDuration(300).setInterpolator(DecelerateInterpolator()).start()
        }

        btnThemeToggle.setOnClickListener {
            it.animate().scaleX(0.9f).scaleY(0.9f).setDuration(90).withEndAction { it.animate().scaleX(1f).scaleY(1f).setDuration(140).start() }.start()
            isDarkMode = !isDarkMode
            prefs.edit().putBoolean("is_dark_mode", isDarkMode).apply()
            applyTheme()
        }

        btnOpenAppInfo.setOnClickListener {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply { data = Uri.fromParts("package", packageName, null) })
        }

        btnOpenAccessibility.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Toast.makeText(this, "فعّل Macro Sleep Service", Toast.LENGTH_LONG).show()
        }

        btnBattery.setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply { data = Uri.parse("package:$packageName") })
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }

        cardApp.setOnClickListener {
            it.animate().scaleX(0.97f).scaleY(0.97f).setDuration(80).withEndAction { it.animate().scaleX(1f).scaleY(1f).setDuration(120).start() }.start()
            showAppPickerDialog()
        }

        holdSwitchMode.onModeChanged = { seconds ->
            isSecondsMode = seconds
            currentSliderValue = if (isSecondsMode) 10 else 10
            configureSliderForMode()
            popHeroText()
            saveSettings(silent = true)
        }

        scrubSlider.onValueChanged = { v -> currentSliderValue = v; updateHeroTimeText() }
        scrubSlider.onScrubStateChanged = { holding ->
            val s = if (holding) 1.09f else 1.0f
            tvHeroTime.animate().scaleX(s).scaleY(s).setDuration(160).setInterpolator(OvershootInterpolator(1.2f)).start()
            tvHeroTime.setTextColor(if (holding) Color.parseColor("#0A84FF") else if (isDarkMode) Color.WHITE else Color.parseColor("#111111"))
            if (!holding) saveSettings(silent = true)
        }

        btnMinus.setOnClickListener {
            val min = if (isSecondsMode) 3 else 1
            if (currentSliderValue > min) { currentSliderValue--; scrubSlider.setValue(currentSliderValue); updateHeroTimeText(); popHeroText(); saveSettings(silent = true) }
        }
        btnPlus.setOnClickListener {
            val max = if (isSecondsMode) 120 else 60
            if (currentSliderValue < max) { currentSliderValue++; scrubSlider.setValue(currentSliderValue); updateHeroTimeText(); popHeroText(); saveSettings(silent = true) }
        }

        switchEnable.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
            saveSettings(silent = true)
        }
        switchToast.setOnCheckedChangeListener { _, _ -> saveSettings(silent = true) }

        btnTestLock.setOnClickListener {
            val svc = MacroLockService.instance
            if (svc == null || !MacroLockService.isConnected) {
                Toast.makeText(this, "فعّل Macro Sleep Service أولاً!", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            btnTestLock.isEnabled = false
            var left = 3
            val r = object : Runnable {
                override fun run() {
                    if (left > 0) {
                        btnTestLock.text = "سيُقفل بعد $left..."
                        left--
                        testHandler.postDelayed(this, 1000)
                    } else {
                        btnTestLock.text = "اختبار القفل (3 ث)"
                        btnTestLock.isEnabled = true
                        svc.lockNow()
                    }
                }
            }
            testHandler.post(r)
        }

        btnSave.setOnClickListener {
            it.animate().scaleX(0.96f).scaleY(0.96f).setDuration(80).withEndAction { it.animate().scaleX(1f).scaleY(1f).setDuration(140).setInterpolator(OvershootInterpolator(1.4f)).start() }.start()
            saveSettings(silent = false)
        }
    }

    override fun onResume() { super.onResume(); updatePermissionUI() }

    private fun saveSettings(silent: Boolean) {
        val totalSecs = if (isSecondsMode) currentSliderValue else currentSliderValue * 60
        getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE).edit().apply {
            putString("target_package", selectedPackage)
            putString("target_name", selectedAppName)
            putBoolean("is_seconds_mode", isSecondsMode)
            putInt("duration_seconds", totalSecs)
            putInt("minutes", if (isSecondsMode) 1 else currentSliderValue)
            putBoolean("is_enabled", switchEnable.isChecked)
            putBoolean("show_toast", switchToast.isChecked)
            apply()
        }
        if (!silent) Toast.makeText(this, "تم الحفظ وتطبيق الإعدادات", Toast.LENGTH_SHORT).show()
    }

    private fun popHeroText() {
        tvHeroTime.animate().scaleX(1.07f).scaleY(1.07f).setDuration(80).withEndAction { tvHeroTime.animate().scaleX(1f).scaleY(1f).setDuration(120).start() }.start()
    }

    private fun configureSliderForMode() {
        if (isSecondsMode) scrubSlider.setConfig(3, 120, currentSliderValue) else scrubSlider.setConfig(1, 60, currentSliderValue)
        updateHeroTimeText()
    }

    private fun updateHeroTimeText() {
        tvHeroTime.text = if (isSecondsMode) "$currentSliderValue ثانية" else "$currentSliderValue دقيقة"
    }

    private fun updateSelectedAppUI() {
        tvSelectedApp.text = selectedAppName
        if (selectedPackage.isNotEmpty()) {
            tvSelectedPkg.text = selectedPackage
            try { ivSelectedAppIcon.setImageDrawable(packageManager.getApplicationIcon(selectedPackage)) } catch (_: Exception) { ivSelectedAppIcon.setImageResource(R.mipmap.ic_launcher) }
        } else {
            tvSelectedPkg.text = "اضغط هنا لاختيار التطبيق"
            ivSelectedAppIcon.setImageResource(R.mipmap.ic_launcher)
        }
    }

    private fun isAccessibilityEnabled(): Boolean {
        val expected = ComponentName(this, MacroLockService::class.java)
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
    }

    private fun updatePermissionUI() {
        val enabledInSettings = isAccessibilityEnabled()
        val liveConnected = MacroLockService.isConnected

        if (enabledInSettings && liveConnected) {
            ivPermissionIcon.setImageResource(R.drawable.ic_shield_ok)
            tvPermissionStatus.text = "الخدمة متصلة وتعمل بنجاح"
            tvPermissionStatus.setTextColor(Color.parseColor("#30D158"))
            val last = MacroLockService.lastDetectedPkg
            tvPermissionHint.text = if (last.isNotEmpty()) "آخر تطبيق تم رصده: $last" else "جاهز لمراقبة التطبيق المحدد"
            permissionActionsRow.visibility = View.GONE
        } else if (enabledInSettings && !liveConnected) {
            ivPermissionIcon.setImageResource(R.drawable.ic_shield_warn)
            tvPermissionStatus.text = "الخدمة متوقفة من النظام!"
            tvPermissionStatus.setTextColor(Color.parseColor("#FF453A"))
            tvPermissionHint.text = "اضغط 2. تفعيل الصلاحية وطفي Macro Sleep Service وشغلها من جديد"
            permissionActionsRow.visibility = View.VISIBLE
        } else {
            ivPermissionIcon.setImageResource(R.drawable.ic_shield_warn)
            tvPermissionStatus.text = "الصلاحية غير مفعلة"
            tvPermissionStatus.setTextColor(Color.parseColor("#FF9F0A"))
            tvPermissionHint.text = "افتح معلومات التطبيق واسمح بالإعدادات المقيدة ثم فعلها"
            permissionActionsRow.visibility = View.VISIBLE
        }

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        btnBattery.visibility = if (pm.isIgnoringBatteryOptimizations(packageName)) View.GONE else View.VISIBLE
    }

    private fun applyTheme() {
        val mainText = if (isDarkMode) Color.WHITE else Color.parseColor("#111111")
        val subText = if (isDarkMode) Color.parseColor("#8E8E93") else Color.parseColor("#636366")
        val cardBg = if (isDarkMode) R.drawable.card_glass_dark else R.drawable.card_glass_light
        val pillBg = if (isDarkMode) R.drawable.pill_dark else R.drawable.pill_light
        val secBg = if (isDarkMode) R.drawable.btn_ios_secondary_dark else R.drawable.btn_ios_secondary_light

        rootScroll.setBackgroundResource(if (isDarkMode) R.drawable.bg_dark else R.drawable.bg_light)
        tvTitle.setTextColor(mainText); tvSubtitle.setTextColor(subText)
        btnThemeToggle.setBackgroundResource(pillBg)
        ivThemeIcon.setImageResource(if (isDarkMode) R.drawable.ic_sun else R.drawable.ic_moon)
        cardPermission.setBackgroundResource(cardBg); tvPermissionHint.setTextColor(subText)
        btnOpenAppInfo.setBackgroundResource(secBg); btnOpenAppInfo.setTextColor(mainText)
        btnBattery.setBackgroundResource(secBg)
        cardApp.setBackgroundResource(cardBg); tvLabelApp.setTextColor(subText)
        tvSelectedApp.setTextColor(mainText); tvSelectedPkg.setTextColor(subText); ivChevronApp.setColorFilter(subText)
        cardTimer.setBackgroundResource(cardBg); tvLabelTimer.setTextColor(subText)
        holdSwitchMode.setDarkMode(isDarkMode)
        btnMinus.setBackgroundResource(pillBg); btnMinus.setTextColor(mainText)
        btnPlus.setBackgroundResource(pillBg); btnPlus.setTextColor(mainText)
        tvHeroTime.setTextColor(mainText); tvSliderHint.setTextColor(subText); scrubSlider.setDarkMode(isDarkMode)
        cardControl.setBackgroundResource(cardBg)
        tvLabelEnable.setTextColor(mainText); tvMacroStatus.setTextColor(subText)
        tvLabelToast.setTextColor(mainText); tvToastHint.setTextColor(subText)
        btnTestLock.setBackgroundResource(secBg); btnTestLock.setTextColor(mainText)
    }

    private fun showAppPickerDialog() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_app_picker)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.92).toInt(), (resources.displayMetrics.heightPixels * 0.78).toInt())

        val dialogRoot = dialog.findViewById<LinearLayout>(R.id.dialogRoot)
        val tvDialogTitle = dialog.findViewById<TextView>(R.id.tvDialogTitle)
        val btnCloseDialog = dialog.findViewById<LinearLayout>(R.id.btnCloseDialog)
        val ivCloseIcon = dialog.findViewById<ImageView>(R.id.ivCloseIcon)
        val searchContainer = dialog.findViewById<LinearLayout>(R.id.searchContainer)
        val etSearchApp = dialog.findViewById<EditText>(R.id.etSearchApp)
        val progressApps = dialog.findViewById<ProgressBar>(R.id.progressApps)
        val listApps = dialog.findViewById<ListView>(R.id.listApps)

        val mainText = if (isDarkMode) Color.WHITE else Color.parseColor("#111111")
        val subText = if (isDarkMode) Color.parseColor("#8E8E93") else Color.parseColor("#636366")
        val rowBg = if (isDarkMode) R.drawable.input_glass_dark else R.drawable.input_glass_light

        dialogRoot.setBackgroundResource(if (isDarkMode) R.drawable.dialog_bg_dark else R.drawable.dialog_bg_light)
        tvDialogTitle.setTextColor(mainText)
        btnCloseDialog.setBackgroundResource(if (isDarkMode) R.drawable.pill_dark else R.drawable.pill_light)
        ivCloseIcon.setColorFilter(mainText); searchContainer.setBackgroundResource(rowBg); etSearchApp.setTextColor(mainText)
        btnCloseDialog.setOnClickListener { dialog.dismiss() }

        val allApps = mutableListOf<AppItem>()
        val filteredApps = mutableListOf<AppItem>()
        val adapter = object : BaseAdapter() {
            override fun getCount() = filteredApps.size
            override fun getItem(p: Int) = filteredApps[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, cv: View?, parent: ViewGroup?): View {
                val v = cv ?: LayoutInflater.from(this@MainActivity).inflate(R.layout.item_app, parent, false)
                val item = filteredApps[p]
                v.findViewById<LinearLayout>(R.id.itemRoot).setBackgroundResource(rowBg)
                v.findViewById<ImageView>(R.id.ivAppIcon).setImageDrawable(item.icon)
                v.findViewById<TextView>(R.id.tvAppName).apply { text = item.name; setTextColor(mainText) }
                v.findViewById<TextView>(R.id.tvAppPkg).apply { text = item.packageName; setTextColor(subText) }
                v.findViewById<ImageView>(R.id.ivAppCheck).visibility = if (item.packageName == selectedPackage) View.VISIBLE else View.GONE
                return v
            }
        }
        listApps.adapter = adapter
        listApps.setOnItemClickListener { _, _, p, _ ->
            selectedAppName = filteredApps[p].name; selectedPackage = filteredApps[p].packageName
            updateSelectedAppUI(); saveSettings(silent = true); dialog.dismiss()
        }
        etSearchApp.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun afterTextChanged(s: Editable?) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {
                val q = s?.toString()?.trim()?.lowercase() ?: ""
                filteredApps.clear()
                filteredApps.addAll(if (q.isEmpty()) allApps else allApps.filter { it.name.lowercase().contains(q) || it.packageName.lowercase().contains(q) })
                adapter.notifyDataSetChanged()
            }
        })
        dialog.show()

        Thread {
            val loaded = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { AppItem(it.loadLabel(packageManager).toString(), it.activityInfo.packageName, it.loadIcon(packageManager)) }
                .distinctBy { it.packageName }.sortedBy { it.name.lowercase() }
            runOnUiThread { progressApps.visibility = View.GONE; allApps.addAll(loaded); filteredApps.addAll(loaded); adapter.notifyDataSetChanged() }
        }.start()
    }
}
