package com.example.macrosleep

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private var selectedPackage = ""
    private var selectedAppName = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val btnSelectApp = findViewById<Button>(R.id.btnSelectApp)
        val tvSelectedApp = findViewById<TextView>(R.id.tvSelectedApp)
        val etMinutes = findViewById<EditText>(R.id.etMinutes)
        val switchEnable = findViewById<Switch>(R.id.switchEnable)
        val btnSave = findViewById<Button>(R.id.btnSave)
        val btnAccessibility = findViewById<Button>(R.id.btnAccessibility)

        val prefs = getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE)
        selectedPackage = prefs.getString("target_package", "") ?: ""
        selectedAppName = prefs.getString("target_name", "لم يتم اختيار تطبيق") ?: "لم يتم اختيار تطبيق"
        tvSelectedApp.text = "التطبيق المختار: $selectedAppName"
        etMinutes.setText(prefs.getInt("minutes", 10).toString())
        switchEnable.isChecked = prefs.getBoolean("is_enabled", false)

        btnSelectApp.setOnClickListener {
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = packageManager.queryIntentActivities(mainIntent, 0)
                .sortedBy { it.loadLabel(packageManager).toString() }

            val appNames = resolveInfos.map { it.loadLabel(packageManager).toString() }.toTypedArray()
            val appPackages = resolveInfos.map { it.activityInfo.packageName }

            AlertDialog.Builder(this)
                .setTitle("اختر التطبيق")
                .setItems(appNames) { _, which ->
                    selectedAppName = appNames[which]
                    selectedPackage = appPackages[which]
                    tvSelectedApp.text = "التطبيق المختار: $selectedAppName"
                }
                .show()
        }

        btnSave.setOnClickListener {
            val mins = etMinutes.text.toString().toIntOrNull() ?: 10
            prefs.edit().apply {
                putString("target_package", selectedPackage)
                putString("target_name", selectedAppName)
                putInt("minutes", if (mins > 0) mins else 1)
                putBoolean("is_enabled", switchEnable.isChecked)
                apply()
            }
            Toast.makeText(this, "تم حفظ الماكرو بنجاح!", Toast.LENGTH_SHORT).show()
        }

        btnAccessibility.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Toast.makeText(this, "ابحث عن Macro Sleep Service وقم بتفعيله", Toast.LENGTH_LONG).show()
        }
    }
}
