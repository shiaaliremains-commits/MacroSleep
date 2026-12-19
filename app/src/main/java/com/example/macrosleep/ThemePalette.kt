package com.example.macrosleep

import android.content.Context
import android.graphics.Color

data class AppColors(
    val bgMain: Int,
    val bgSecondary: Int,
    val cardBg: Int,
    val tonalSurface: Int,
    val border: Int,
    val accent: Int,
    val accentContainer: Int,
    val onAccent: Int,
    val onAccentContainer: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val textDisabled: Int,
    val success: Int,
    val warning: Int,
    val error: Int,
    val isDark: Boolean
)

object ThemePalette {
    fun get(ctx: Context): AppColors {
        val p = ctx.getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE)
        val mode = p.getString("theme_mode", "dark") ?: "dark"
        val amoled = p.getBoolean("amoled_black", false)
        val accentIdx = p.getInt("accent_idx", 0)

        val sysDark = (ctx.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val dark = when (mode) {
            "light" -> false
            "system" -> sysDark
            else -> true
        }

        val (accDark, accLight, contDark, contLight) = when (accentIdx) {
            1 -> listOf("#34D399", "#059669", "#12352A", "#D1FAE5")
            2 -> listOf("#A78BFA", "#6D28D9", "#271F44", "#EDE9FE")
            3 -> listOf("#FB7185", "#E11D48", "#3E1824", "#FFE4E6")
            else -> listOf("#7C9BFF", "#3B5BDB", "#1F2B4D", "#E0E7FF")
        }.map { Color.parseColor(it) }

        return if (dark) {
            AppColors(
                bgMain = if (amoled) Color.BLACK else Color.parseColor("#0B0E14"),
                bgSecondary = if (amoled) Color.parseColor("#0A0A0C") else Color.parseColor("#111520"),
                cardBg = if (amoled) Color.parseColor("#111216") else Color.parseColor("#161B26"),
                tonalSurface = if (amoled) Color.parseColor("#1A1C22") else Color.parseColor("#1F2636"),
                border = if (amoled) Color.parseColor("#24262E") else Color.parseColor("#263044"),
                accent = accDark,
                accentContainer = contDark,
                onAccent = Color.parseColor("#091024"),
                onAccentContainer = Color.parseColor("#E6EDFF"),
                textPrimary = Color.parseColor("#F1F5F9"),
                textSecondary = Color.parseColor("#94A3B8"),
                textDisabled = Color.parseColor("#475569"),
                success = Color.parseColor("#4ADE80"),
                warning = Color.parseColor("#FBBF24"),
                error = Color.parseColor("#F87171"),
                isDark = true
            )
        } else {
            AppColors(
                bgMain = Color.parseColor("#F6F8FC"),
                bgSecondary = Color.parseColor("#EDF1F8"),
                cardBg = Color.parseColor("#FFFFFF"),
                tonalSurface = Color.parseColor("#E9EEF7"),
                border = Color.parseColor("#DCE3EE"),
                accent = accLight,
                accentContainer = contLight,
                onAccent = Color.WHITE,
                onAccentContainer = Color.parseColor("#14224A"),
                textPrimary = Color.parseColor("#0F172A"),
                textSecondary = Color.parseColor("#64748B"),
                textDisabled = Color.parseColor("#94A3B8"),
                success = Color.parseColor("#16A34A"),
                warning = Color.parseColor("#D97706"),
                error = Color.parseColor("#DC2626"),
                isDark = false
            )
        }
    }
}
