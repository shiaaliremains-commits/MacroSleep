package com.example.macrosleep

import android.content.Context
import android.graphics.Color

data class AppColors(
    val bgMain: Int, val bgSecondary: Int, val cardBg: Int, val tonalSurface: Int, val border: Int,
    val accent: Int, val accentContainer: Int, val onAccent: Int, val onAccentContainer: Int,
    val textPrimary: Int, val textSecondary: Int, val textDisabled: Int,
    val success: Int, val warning: Int, val error: Int, val isDark: Boolean
)

object ThemePalette {
    fun get(ctx: Context): AppColors {
        val p = ctx.getSharedPreferences("MacroPrefs", Context.MODE_PRIVATE)
        val mode = p.getString("theme_mode", "dark") ?: "dark"
        val amoled = p.getBoolean("amoled_black", false)
        val accentIdx = p.getInt("accent_idx", 0)
        val sysDark = (ctx.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val dark = when (mode) { "light" -> false; "system" -> sysDark; else -> true }

        val (accD, accL, cD, cL) = when (accentIdx) {
            1 -> listOf("#34D399", "#059669", "#12352A", "#D1FAE5")
            2 -> listOf("#A78BFA", "#6D28D9", "#271F44", "#EDE9FE")
            3 -> listOf("#FB7185", "#E11D48", "#3E1824", "#FFE4E6")
            else -> listOf("#7C9BFF", "#3B5BDB", "#1E2A4A", "#E0E7FF")
        }.map { Color.parseColor(it) }

        return if (dark) {
            AppColors(
                bgMain = if (amoled) Color.BLACK else Color.parseColor("#0A0D12"),
                bgSecondary = if (amoled) Color.parseColor("#08080A") else Color.parseColor("#10141E"),
                cardBg = if (amoled) Color.parseColor("#121318") else Color.parseColor("#151A25"),
                tonalSurface = if (amoled) Color.parseColor("#1B1D24") else Color.parseColor("#1E2536"),
                border = if (amoled) Color.parseColor("#252832") else Color.parseColor("#252E42"),
                accent = accD, accentContainer = cD, onAccent = Color.parseColor("#071024"),
                onAccentContainer = Color.parseColor("#E6EEFF"),
                textPrimary = Color.parseColor("#F1F5F9"), textSecondary = Color.parseColor("#94A3B8"),
                textDisabled = Color.parseColor("#475569"), success = Color.parseColor("#4ADE80"),
                warning = Color.parseColor("#FBBF24"), error = Color.parseColor("#F87171"), isDark = true
            )
        } else {
            AppColors(
                bgMain = Color.parseColor("#F5F7FB"), bgSecondary = Color.parseColor("#ECEFF7"),
                cardBg = Color.parseColor("#FFFFFF"), tonalSurface = Color.parseColor("#E8EDF6"),
                border = Color.parseColor("#DDE4EF"), accent = accL, accentContainer = cL,
                onAccent = Color.WHITE, onAccentContainer = Color.parseColor("#132148"),
                textPrimary = Color.parseColor("#0F172A"), textSecondary = Color.parseColor("#64748B"),
                textDisabled = Color.parseColor("#94A3B8"), success = Color.parseColor("#16A34A"),
                warning = Color.parseColor("#D97706"), error = Color.parseColor("#DC2626"), isDark = false
            )
        }
    }
}
