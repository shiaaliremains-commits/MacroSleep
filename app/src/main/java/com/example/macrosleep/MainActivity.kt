package com.example.macrosleep

import android.app.Activity
import android.app.Dialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.*

data class AppItem(
    val name: String,
    val packageName: String,
    val icon: Drawable
)

class MainActivity : Activity() {

    private var selectedPackage = ""
    private var selectedAppName = ""
    private var isDarkMode = true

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
    private lateinit var cardApp: LinearLayout
    private lateinit var tvLabelApp: TextView
    private lateinit var ivSelectedAppIcon: ImageView
    private lateinit var tvSelectedApp: TextView
    private lateinit var tvSelectedPkg: TextView
    private lateinit var ivChevronApp: ImageView
    private lateinit var cardTimer: LinearLayout
    private lateinit var tvLabelTimer: TextView
    private lateinit var segmentContainer: LinearLayout
    private lateinit var chip5: TextView
    private lateinit var chip10: TextView
    private lateinit var chip15: TextView
    private lateinit var chip30: TextView
    private lateinit var etMinutes: EditText
    private lateinit var tvMinuteUnit: TextView
    private lateinit var cardControl: LinearLayout
    private lateinit var tvLabelEnable: TextView
    private lateinit var tvMacroStatus: TextView
    private lateinit var switchEnable: Switch
    private lateinit var btnSave: Button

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
        cardApp = findViewById(R.id.cardApp)
        tvLabelApp = findViewById(R.id.tvLabelApp)
        ivSelectedAppIcon = findViewById(R.id.ivSelectedAppIcon)
        tvSelectedApp = findViewById(R.id.tvSelectedApp)
        tvSelectedPkg = findViewById(R.id.tvSelectedPkg)
        ivChevronApp = findViewById(R.id.ivChevronApp)
        cardTimer = findViewById(R.id.cardTimer)
        tvLabelTimer = findViewById(R.id.tvLabelTimer)
        segmentContainer = findViewById(R.id.segmentContainer)
        chip5 = findViewById(R.id.chip5)
        chip10 = findViewById(R.id.chip10)
        chip15 = findViewById(R.id.chip15)
        chip30 = findViewById(R.id.chip30)
        etMinutes = findViewById(R.id.etMinutes)
        tvMinuteUnit = findViewById(R.id.tvMinuteUnit)
        cardControl = findViewById(R.id.cardControl)
        tvLabelEnable = findViewById(R.id.tvLabelEnable)
        tvMacroStatus = findViewById(R.id.tvMacroStatus)
        switchEnable = findViewById(R.id.switchEnable)
        btnSave = findViewById(R.id.btnSave)

        val prefs = getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE)
        selectedPackage = prefs.getString("target_package", "") ?: ""
        selectedAppName = prefs.getString("target_name", "لم يتم اختيار تطبيق") ?: "لم يتم اختيار تطبيق"
        isDarkMode = prefs.getBoolean("is_dark_mode", true)

        val savedMinutes = prefs.getInt("minutes", 10)
        etMinutes.setText(savedMinutes.toString())
        switchEnable.isChecked = prefs.getBoolean("is_enabled", false)

        updateSelectedAppUI()
        applyTheme()
        updateChips(savedMinutes)

        btnThemeToggle.setOnClickListener {
            isDarkMode = !isDarkMode
            prefs.edit().putBoolean("is_dark_mode", isDarkMode).apply()
            applyTheme()
            val m = etMinutes.text.toString().toIntOrNull() ?: 10
            updateChips(m)
        }

        btnOpenAppInfo.setOnClickListener {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            startActivity(intent)
        }

        btnOpenAccessibility.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Toast.makeText(this, "ادخل التطبيقات المثبتة وفعّل Macro Sleep Service", Toast.LENGTH_LONG).show()
        }

        cardApp.setOnClickListener {
            showAppPickerDialog()
        }

        chip5.setOnClickListener { setMinutesFromChip(5) }
        chip10.setOnClickListener { setMinutesFromChip(10) }
        chip15.setOnClickListener { setMinutesFromChip(15) }
        chip30.setOnClickListener { setMinutesFromChip(30) }

        etMinutes.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                updateChips(s?.toString()?.toIntOrNull() ?: -1)
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        btnSave.setOnClickListener {
            val mins = etMinutes.text.toString().toIntOrNull() ?: 10
            val finalMins = if (mins > 0) mins else 1
            etMinutes.setText(finalMins.toString())
            prefs.edit().apply {
                putString("target_package", selectedPackage)
                putString("target_name", selectedAppName)
                putInt("minutes", finalMins)
                putBoolean("is_enabled", switchEnable.isChecked)
                apply()
            }
            Toast.makeText(this, "تم حفظ الإعدادات بنجاح", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        updatePermissionUI()
    }

    private fun setMinutesFromChip(mins: Int) {
        etMinutes.setText(mins.toString())
        etMinutes.setSelection(etMinutes.text.length)
        updateChips(mins)
    }

    private fun updateChips(activeMins: Int) {
        val chips = listOf(chip5 to 5, chip10 to 10, chip15 to 15, chip30 to 30)
        val activeBg = if (isDarkMode) R.drawable.segment_active_dark else R.drawable.segment_active_light
        val activeText = if (isDarkMode) Color.WHITE else Color.parseColor("#111111")
        val inactiveText = if (isDarkMode) Color.parseColor("#AEAEB2") else Color.parseColor("#636366")

        for ((chip, value) in chips) {
            if (value == activeMins) {
                chip.setBackgroundResource(activeBg)
                chip.setTextColor(activeText)
            } else {
                chip.background = null
                chip.setTextColor(inactiveText)
            }
        }
    }

    private fun updateSelectedAppUI() {
        tvSelectedApp.text = selectedAppName
        if (selectedPackage.isNotEmpty()) {
            tvSelectedPkg.text = selectedPackage
            try {
                ivSelectedAppIcon.setImageDrawable(packageManager.getApplicationIcon(selectedPackage))
            } catch (e: Exception) {
                ivSelectedAppIcon.setImageResource(R.mipmap.ic_launcher)
            }
        } else {
            tvSelectedPkg.text = "اضغط هنا لاختيار التطبيق"
            ivSelectedAppIcon.setImageResource(R.mipmap.ic_launcher)
        }
    }

    private fun isAccessibilityEnabled(): Boolean {
        val expected = ComponentName(this, MacroLockService::class.java)
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabledServices.split(':').any {
            ComponentName.unflattenFromString(it) == expected
        }
    }

    private fun updatePermissionUI() {
        if (isAccessibilityEnabled()) {
            ivPermissionIcon.setImageResource(R.drawable.ic_shield_ok)
            tvPermissionStatus.text = "صلاحية قفل الشاشة مفعلة"
            tvPermissionStatus.setTextColor(Color.parseColor("#30D158"))
            tvPermissionHint.text = "الخدمة جاهزة وتعمل بالخلفية"
            permissionActionsRow.visibility = View.GONE
        } else {
            ivPermissionIcon.setImageResource(R.drawable.ic_shield_warn)
            tvPermissionStatus.text = "الصلاحية غير مفعلة"
            tvPermissionStatus.setTextColor(Color.parseColor("#FF9F0A"))
            tvPermissionHint.text = "افتح معلومات التطبيق واسمح بالإعدادات المقيدة من الثلاث نقاط"
            permissionActionsRow.visibility = View.VISIBLE
        }
    }

    private fun applyTheme() {
        val mainText = if (isDarkMode) Color.WHITE else Color.parseColor("#111111")
        val subText = if (isDarkMode) Color.parseColor("#8E8E93") else Color.parseColor("#636366")
        val cardBg = if (isDarkMode) R.drawable.card_glass_dark else R.drawable.card_glass_light
        val pillBg = if (isDarkMode) R.drawable.pill_dark else R.drawable.pill_light
        val inputBg = if (isDarkMode) R.drawable.input_glass_dark else R.drawable.input_glass_light
        val secBtnBg = if (isDarkMode) R.drawable.btn_ios_secondary_dark else R.drawable.btn_ios_secondary_light

        rootScroll.setBackgroundResource(if (isDarkMode) R.drawable.bg_dark else R.drawable.bg_light)
        tvTitle.setTextColor(mainText)
        tvSubtitle.setTextColor(subText)

        btnThemeToggle.setBackgroundResource(pillBg)
        ivThemeIcon.setImageResource(if (isDarkMode) R.drawable.ic_sun else R.drawable.ic_moon)

        cardPermission.setBackgroundResource(cardBg)
        tvPermissionHint.setTextColor(subText)
        btnOpenAppInfo.setBackgroundResource(secBtnBg)
        btnOpenAppInfo.setTextColor(mainText)

        cardApp.setBackgroundResource(cardBg)
        tvLabelApp.setTextColor(subText)
        tvSelectedApp.setTextColor(mainText)
        tvSelectedPkg.setTextColor(subText)
        ivChevronApp.setColorFilter(subText)

        cardTimer.setBackgroundResource(cardBg)
        tvLabelTimer.setTextColor(subText)
        segmentContainer.setBackgroundResource(if (isDarkMode) R.drawable.segment_container_dark else R.drawable.segment_container_light)
        etMinutes.setBackgroundResource(inputBg)
        etMinutes.setTextColor(mainText)
        tvMinuteUnit.setTextColor(subText)

        cardControl.setBackgroundResource(cardBg)
        tvLabelEnable.setTextColor(mainText)
        tvMacroStatus.setTextColor(subText)
    }

    private fun showAppPickerDialog() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_app_picker)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.92).toInt(),
            (resources.displayMetrics.heightPixels * 0.78).toInt()
        )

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
        ivCloseIcon.setColorFilter(mainText)
        searchContainer.setBackgroundResource(rowBg)
        etSearchApp.setTextColor(mainText)

        btnCloseDialog.setOnClickListener { dialog.dismiss() }

        val allApps = mutableListOf<AppItem>()
        val filteredApps = mutableListOf<AppItem>()

        val adapter = object : BaseAdapter() {
            override fun getCount(): Int = filteredApps.size
            override fun getItem(position: Int): AppItem = filteredApps[position]
            override fun getItemId(position: Int): Long = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val view = convertView ?: LayoutInflater.from(this@MainActivity)
                    .inflate(R.layout.item_app, parent, false)
                val itemRoot = view.findViewById<LinearLayout>(R.id.itemRoot)
                val ivIcon = view.findViewById<ImageView>(R.id.ivAppIcon)
                val tvName = view.findViewById<TextView>(R.id.tvAppName)
                val tvPkg = view.findViewById<TextView>(R.id.tvAppPkg)
                val ivCheck = view.findViewById<ImageView>(R.id.ivAppCheck)

                val item = filteredApps[position]
                itemRoot.setBackgroundResource(rowBg)
                ivIcon.setImageDrawable(item.icon)
                tvName.text = item.name
                tvName.setTextColor(mainText)
                tvPkg.text = item.packageName
                tvPkg.setTextColor(subText)
                ivCheck.visibility = if (item.packageName == selectedPackage) View.VISIBLE else View.GONE
                return view
            }
        }

        listApps.adapter = adapter

        listApps.setOnItemClickListener { _, _, position, _ ->
            val picked = filteredApps[position]
            selectedAppName = picked.name
            selectedPackage = picked.packageName
            updateSelectedAppUI()
            dialog.dismiss()
        }

        etSearchApp.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString()?.trim()?.lowercase() ?: ""
                filteredApps.clear()
                if (q.isEmpty()) {
                    filteredApps.addAll(allApps)
                } else {
                    filteredApps.addAll(allApps.filter {
                        it.name.lowercase().contains(q) || it.packageName.lowercase().contains(q)
                    })
                }
                adapter.notifyDataSetChanged()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        dialog.show()

        Thread {
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val loaded = packageManager.queryIntentActivities(mainIntent, 0)
                .map {
                    AppItem(
                        name = it.loadLabel(packageManager).toString(),
                        packageName = it.activityInfo.packageName,
                        icon = it.loadIcon(packageManager)
                    )
                }
                .distinctBy { it.packageName }
                .sortedBy { it.name.lowercase() }

            runOnUiThread {
                progressApps.visibility = View.GONE
                allApps.addAll(loaded)
                filteredApps.addAll(loaded)
                adapter.notifyDataSetChanged()
            }
        }.start()
    }
}
