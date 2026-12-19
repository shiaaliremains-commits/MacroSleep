package com.example.macrosleep

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class MacroRule(
    val id: String = UUID.randomUUID().toString(),
    var name: String = "قاعدة جديدة",
    var packages: MutableList<String> = mutableListOf(),
    var durationSeconds: Int = 600,
    var isSecondsMode: Boolean = false,
    var enabled: Boolean = true,
    var warningEnabled: Boolean = true,
    var warningSeconds: Int = 15,
    var actionLock: Boolean = true,
    var actionStopMedia: Boolean = true,
    var actionHome: Boolean = false,
    var actionLowerVolume: Boolean = false,
    var actionDnd: Boolean = false,
    var useSchedule: Boolean = false,
    var startMin: Int = 23 * 60,
    var endMin: Int = 7 * 60,
    var daysMask: Int = 127,
    var onlyCharging: Boolean = false,
    var pauseOnExit: Boolean = false
)

data class ActivityLogItem(
    val id: String = UUID.randomUUID().toString(),
    val ruleName: String,
    val pkg: String,
    val timestamp: Long,
    val status: String,
    val detail: String
)

data class PresetTemplate(
    val id: String,
    val title: String,
    val subtitle: String,
    val durationSec: Int,
    val isSecMode: Boolean,
    val suggestedPkgs: List<String>,
    val stopMedia: Boolean,
    val goHome: Boolean,
    val lowerVol: Boolean,
    val lockScreen: Boolean
)

object MacroStorage {
    private const val PREF = "MacroPrefs"

    fun loadRules(ctx: Context): MutableList<MacroRule> {
        val prefs = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val raw = prefs.getString("rules_json", null)
        if (raw == null) {
            val migrated = mutableListOf<MacroRule>()
            val oldMulti = prefs.getString("target_packages", "") ?: ""
            val oldSingle = prefs.getString("target_package", "") ?: ""
            val pkgs = if (oldMulti.isNotEmpty()) oldMulti.split(',').filter { it.isNotEmpty() }.toMutableList()
            else if (oldSingle.isNotEmpty()) mutableListOf(oldSingle) else mutableListOf()

            if (pkgs.isNotEmpty()) {
                migrated.add(
                    MacroRule(
                        name = "القاعدة الرئيسية",
                        packages = pkgs,
                        durationSeconds = prefs.getInt("duration_seconds", 600),
                        isSecondsMode = prefs.getBoolean("is_seconds_mode", false),
                        enabled = prefs.getBoolean("is_enabled", true),
                        actionStopMedia = prefs.getBoolean("pause_audio", true),
                        useSchedule = prefs.getBoolean("use_schedule", false),
                        startMin = prefs.getInt("schedule_start", 23 * 60),
                        endMin = prefs.getInt("schedule_end", 7 * 60)
                    )
                )
            }
            saveRules(ctx, migrated)
            return migrated
        }
        val list = mutableListOf<MacroRule>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val pkgsArr = o.optJSONArray("packages") ?: JSONArray()
                val pkgs = mutableListOf<String>()
                for (j in 0 until pkgsArr.length()) pkgs.add(pkgsArr.getString(j))
                list.add(
                    MacroRule(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        name = o.optString("name", "قاعدة"),
                        packages = pkgs,
                        durationSeconds = o.optInt("durationSeconds", 600),
                        isSecondsMode = o.optBoolean("isSecondsMode", false),
                        enabled = o.optBoolean("enabled", true),
                        warningEnabled = o.optBoolean("warningEnabled", true),
                        warningSeconds = o.optInt("warningSeconds", 15),
                        actionLock = o.optBoolean("actionLock", true),
                        actionStopMedia = o.optBoolean("actionStopMedia", true),
                        actionHome = o.optBoolean("actionHome", false),
                        actionLowerVolume = o.optBoolean("actionLowerVolume", false),
                        actionDnd = o.optBoolean("actionDnd", false),
                        useSchedule = o.optBoolean("useSchedule", false),
                        startMin = o.optInt("startMin", 23 * 60),
                        endMin = o.optInt("endMin", 7 * 60),
                        daysMask = o.optInt("daysMask", 127),
                        onlyCharging = o.optBoolean("onlyCharging", false),
                        pauseOnExit = o.optBoolean("pauseOnExit", false)
                    )
                )
            }
        } catch (_: Exception) {}
        return list
    }

    fun saveRules(ctx: Context, rules: List<MacroRule>) {
        val arr = JSONArray()
        for (r in rules) {
            val o = JSONObject()
            o.put("id", r.id)
            o.put("name", r.name)
            val pa = JSONArray()
            r.packages.forEach { pa.put(it) }
            o.put("packages", pa)
            o.put("durationSeconds", r.durationSeconds)
            o.put("isSecondsMode", r.isSecondsMode)
            o.put("enabled", r.enabled)
            o.put("warningEnabled", r.warningEnabled)
            o.put("warningSeconds", r.warningSeconds)
            o.put("actionLock", r.actionLock)
            o.put("actionStopMedia", r.actionStopMedia)
            o.put("actionHome", r.actionHome)
            o.put("actionLowerVolume", r.actionLowerVolume)
            o.put("actionDnd", r.actionDnd)
            o.put("useSchedule", r.useSchedule)
            o.put("startMin", r.startMin)
            o.put("endMin", r.endMin)
            o.put("daysMask", r.daysMask)
            o.put("onlyCharging", r.onlyCharging)
            o.put("pauseOnExit", r.pauseOnExit)
            arr.put(o)
        }
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("rules_json", arr.toString()).apply()
    }

    fun loadLogs(ctx: Context): MutableList<ActivityLogItem> {
        val raw = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("logs_json", "[]") ?: "[]"
        val list = mutableListOf<ActivityLogItem>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    ActivityLogItem(
                        id = o.optString("id"),
                        ruleName = o.optString("ruleName"),
                        pkg = o.optString("pkg"),
                        timestamp = o.optLong("timestamp"),
                        status = o.optString("status"),
                        detail = o.optString("detail")
                    )
                )
            }
        } catch (_: Exception) {}
        return list
    }

    fun addLog(ctx: Context, item: ActivityLogItem) {
        val list = loadLogs(ctx)
        list.add(0, item)
        while (list.size > 50) list.removeAt(list.size - 1)
        val arr = JSONArray()
        for (l in list) {
            val o = JSONObject()
            o.put("id", l.id)
            o.put("ruleName", l.ruleName)
            o.put("pkg", l.pkg)
            o.put("timestamp", l.timestamp)
            o.put("status", l.status)
            o.put("detail", l.detail)
            arr.put(o)
        }
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("logs_json", arr.toString()).apply()
    }

    fun clearLogs(ctx: Context) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("logs_json", "[]").apply()
    }

    fun presets(): List<PresetTemplate> = listOf(
        PresetTemplate("yt_night", "يوتيوب الليلي", "إيقاف الصوت وقفل الشاشة تلقائياً", 20 * 60, false, listOf("com.google.android.youtube"), true, false, false, true),
        PresetTemplate("podcast", "مؤقت البودكاست والصوتيات", "خفض الصوت تدريجياً ثم الإيقاف", 30 * 60, false, listOf("com.spotify.music", "com.google.android.apps.youtube.music"), true, false, true, true),
        PresetTemplate("tiktok", "حد تيك توك اليومي", "خروج للشاشة الرئيسية وقفل بعد انتهاء المهلة", 15 * 60, false, listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"), true, true, false, true),
        PresetTemplate("reels", "تهدئة السوشيال ميديا", "تحديد وقت إنستغرام وتصفح الليل", 15 * 60, false, listOf("com.instagram.android"), true, false, false, true),
        PresetTemplate("quick_test", "اختبار سريع (10 ثواني)", "للتجربة الفورية والتأكد من عمل القفل", 10, true, listOf("com.google.android.youtube"), false, false, false, true)
    )

    fun exportBackupJson(ctx: Context): String {
        val prefs = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val o = JSONObject()
        o.put("rules", JSONArray(prefs.getString("rules_json", "[]") ?: "[]"))
        o.put("global_enabled", prefs.getBoolean("global_enabled", true))
        return o.toString()
    }

    fun importBackupJson(ctx: Context, json: String): Boolean {
        return try {
            val o = JSONObject(json)
            val rules = o.getJSONArray("rules")
            ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putString("rules_json", rules.toString())
                .putBoolean("global_enabled", o.optBoolean("global_enabled", true))
                .apply()
            true
        } catch (_: Exception) { false }
    }
}
