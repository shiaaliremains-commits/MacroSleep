package com.example.macrosleep

import android.app.Activity
import android.app.Dialog
import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.transition.TransitionManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.*
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.materialswitch.MaterialSwitch

data class PickerAppItem(val name: String, val packageName: String, val icon: Drawable)

object MacroBuilderHelper {

    fun roundedBg(fill: Int, stroke: Int, radiusDp: Float, ctx: Activity): GradientDrawable {
        val d = ctx.resources.displayMetrics.density
        return GradientDrawable().apply { setColor(fill); setStroke((1f * d).toInt(), stroke); cornerRadius = radiusDp * d }
    }

    fun format12(min: Int): String {
        val h24 = min / 60; val m = min % 60
        val suf = if (h24 >= 12) "م" else "ص"
        val h12 = when { h24 == 0 -> 12; h24 > 12 -> h24 - 12; else -> h24 }
        return String.format("%d:%02d %s", h12, m, suf)
    }

    private fun animateDialogEnter(root: View, ctx: Activity) {
        if (!AnimUtil.animationsEnabled(ctx)) return
        root.alpha = 0f; root.translationY = 48f; root.scaleX = 0.96f; root.scaleY = 0.96f
        root.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(280).setInterpolator(DecelerateInterpolator()).start()
    }

    fun openBuilder(act: Activity, c: AppColors, existing: MacroRule?, onSaved: (MacroRule) -> Unit) {
        val dlg = Dialog(act)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.setContentView(R.layout.dialog_macro_builder)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val w = minOf((act.resources.displayMetrics.widthPixels * 0.94).toInt(), (560 * act.resources.displayMetrics.density).toInt())
        dlg.window?.setLayout(w, (act.resources.displayMetrics.heightPixels * 0.88).toInt())

        val rule = existing?.copy(packages = existing.packages.toMutableList()) ?: MacroRule()
        var isSec = rule.isSecondsMode
        var sliderVal = if (isSec) rule.durationSeconds.coerceIn(3, 120) else (rule.durationSeconds / 60).coerceIn(1, 60)

        val root = dlg.findViewById<LinearLayout>(R.id.builderRoot).apply { background = roundedBg(c.cardBg, c.border, 24f, act) }
        val content = dlg.findViewById<LinearLayout>(R.id.builderContent)

        dlg.findViewById<TextView>(R.id.tvBuilderTitle).apply {
            text = if (existing == null) "إنشاء قاعدة جديدة" else "تعديل القاعدة"; setTextColor(c.textPrimary)
        }
        dlg.findViewById<ImageView>(R.id.btnCloseBuilder).apply {
            background = roundedBg(c.tonalSurface, Color.TRANSPARENT, 100f, act); setColorFilter(c.textPrimary)
            AnimUtil.applyPress(this); setOnClickListener { dlg.dismiss() }
        }

        val etName = dlg.findViewById<EditText>(R.id.etRuleName).apply {
            setText(rule.name); setTextColor(c.textPrimary); setHintTextColor(c.textSecondary)
            background = roundedBg(c.tonalSurface, c.border, 16f, act)
        }
        listOf(R.id.lblBName, R.id.lblBApps, R.id.lblBTimer, R.id.lblBActions).forEach { dlg.findViewById<TextView>(it).setTextColor(c.textSecondary) }
        listOf(R.id.lblBWarn, R.id.lblBSched, R.id.lblBCharge, R.id.lblBPause).forEach { dlg.findViewById<TextView>(it).setTextColor(c.textPrimary) }

        dlg.findViewById<MaterialButton>(R.id.btnPickApps).apply {
            text = "اختر التطبيقات (${rule.packages.size})"
            setBackgroundColor(c.accentContainer); setTextColor(c.onAccentContainer); AnimUtil.applyPress(this)
            setOnClickListener {
                openAppPicker(act, c, rule.packages) { chosen ->
                    rule.packages.clear(); rule.packages.addAll(chosen); text = "اختر التطبيقات (${rule.packages.size})"
                }
            }
        }

        val tvHero = dlg.findViewById<TextView>(R.id.tvBHeroTime).apply { setTextColor(c.textPrimary) }
        val holdSw = dlg.findViewById<IosHoldSwitch>(R.id.bHoldSwitch).apply {
            setPalette(c.tonalSurface, c.cardBg, c.accent, c.textPrimary, c.textSecondary); setSecondsMode(isSec, false)
        }
        val slider = dlg.findViewById<IosScrubSlider>(R.id.bSlider).apply { setPalette(c.tonalSurface, c.accent) }

        fun syncTimeUi() {
            slider.setConfig(if (isSec) 3 else 1, if (isSec) 120 else 60, sliderVal)
            tvHero.text = if (isSec) "$sliderVal ثانية" else "$sliderVal دقيقة"
        }
        syncTimeUi()

        holdSw.onModeChanged = { sec -> isSec = sec; sliderVal = 15; syncTimeUi() }
        slider.onValueChanged = { v -> sliderVal = v; tvHero.text = if (isSec) "$v ثانية" else "$v دقيقة" }
        slider.onScrubStateChanged = { hold ->
            tvHero.animate().scaleX(if (hold) 1.07f else 1f).scaleY(if (hold) 1.07f else 1f).setDuration(140).start()
            tvHero.setTextColor(if (hold) c.accent else c.textPrimary)
        }

        listOf(R.id.bChip5 to 5, R.id.bChip15 to 15, R.id.bChip30 to 30, R.id.bChip45 to 45).forEach { (id, mins) ->
            dlg.findViewById<Chip>(id).setOnClickListener {
                AnimUtil.tick(it); isSec = false; holdSw.setSecondsMode(false, true); sliderVal = mins; syncTimeUi()
            }
        }

        val chkLock = dlg.findViewById<Chip>(R.id.chkLock).apply { isChecked = rule.actionLock }
        val chkMedia = dlg.findViewById<Chip>(R.id.chkMedia).apply { isChecked = rule.actionStopMedia }
        val chkHome = dlg.findViewById<Chip>(R.id.chkHome).apply { isChecked = rule.actionHome }
        val chkVol = dlg.findViewById<Chip>(R.id.chkVol).apply { isChecked = rule.actionLowerVolume }
        val chkDnd = dlg.findViewById<Chip>(R.id.chkDnd).apply { isChecked = rule.actionDnd }

        val swWarn = dlg.findViewById<MaterialSwitch>(R.id.swBWarn).apply { isChecked = rule.warningEnabled }
        val swPause = dlg.findViewById<MaterialSwitch>(R.id.swBPause).apply { isChecked = rule.pauseOnExit }
        val advCont = dlg.findViewById<LinearLayout>(R.id.advancedContainer)
        dlg.findViewById<TextView>(R.id.btnToggleAdvanced).apply {
            setTextColor(c.accent)
            setOnClickListener {
                TransitionManager.beginDelayedTransition(content)
                val show = advCont.visibility != View.VISIBLE
                advCont.visibility = if (show) View.VISIBLE else View.GONE
                text = if (show) "إخفاء الخيارات المتقدمة  ▴" else "خيارات وشروط متقدمة  ▾"
            }
        }

        val schedRow = dlg.findViewById<LinearLayout>(R.id.bSchedTimes).apply { visibility = if (rule.useSchedule) View.VISIBLE else View.GONE }
        dlg.findViewById<MaterialButton>(R.id.btnBStart).apply {
            text = "من: ${format12(rule.startMin)}"; setBackgroundColor(c.tonalSurface); setTextColor(c.textPrimary)
            setOnClickListener { TimePickerDialog(act, { _, h, m -> rule.startMin = h * 60 + m; text = "من: ${format12(rule.startMin)}" }, rule.startMin / 60, rule.startMin % 60, false).show() }
        }
        dlg.findViewById<MaterialButton>(R.id.btnBEnd).apply {
            text = "إلى: ${format12(rule.endMin)}"; setBackgroundColor(c.tonalSurface); setTextColor(c.textPrimary)
            setOnClickListener { TimePickerDialog(act, { _, h, m -> rule.endMin = h * 60 + m; text = "إلى: ${format12(rule.endMin)}" }, rule.endMin / 60, rule.endMin % 60, false).show() }
        }
        val swSched = dlg.findViewById<MaterialSwitch>(R.id.swBSched).apply {
            isChecked = rule.useSchedule
            setOnCheckedChangeListener { _, on -> TransitionManager.beginDelayedTransition(content); schedRow.visibility = if (on) View.VISIBLE else View.GONE }
        }
        val swCharge = dlg.findViewById<MaterialSwitch>(R.id.swBCharge).apply { isChecked = rule.onlyCharging }

        dlg.findViewById<MaterialButton>(R.id.btnTestRule).apply {
            setBackgroundColor(c.tonalSurface); setTextColor(c.textPrimary); AnimUtil.applyPress(this)
            setOnClickListener {
                val svc = MacroLockService.instance
                if (svc == null || !MacroLockService.isConnected) {
                    Toast.makeText(act, "فعّل Macro Sleep Service من الإعدادات أولاً", Toast.LENGTH_LONG).show(); return@setOnClickListener
                }
                isEnabled = false
                val h = Handler(Looper.getMainLooper()); var left = 3
                h.post(object : Runnable {
                    override fun run() {
                        if (left > 0) { text = "قفل خلال $left..."; left--; h.postDelayed(this, 1000) }
                        else { text = "اختبار (3 ث)"; isEnabled = true; svc.lockNow() }
                    }
                })
            }
        }

        dlg.findViewById<MaterialButton>(R.id.btnSaveRule).apply {
            setBackgroundColor(c.accent); setTextColor(c.onAccent); AnimUtil.applyPress(this)
            setOnClickListener {
                val nameStr = etName.text.toString().trim().ifEmpty { "قاعدة نوم" }
                if (rule.packages.isEmpty()) { Toast.makeText(act, "اختر تطبيقاً واحداً على الأقل", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                rule.name = nameStr; rule.isSecondsMode = isSec
                rule.durationSeconds = if (isSec) sliderVal else sliderVal * 60
                rule.actionLock = chkLock.isChecked; rule.actionStopMedia = chkMedia.isChecked
                rule.actionHome = chkHome.isChecked; rule.actionLowerVolume = chkVol.isChecked; rule.actionDnd = chkDnd.isChecked
                rule.warningEnabled = swWarn.isChecked; rule.pauseOnExit = swPause.isChecked
                rule.useSchedule = swSched.isChecked; rule.onlyCharging = swCharge.isChecked
                AnimUtil.tick(it); onSaved(rule); dlg.dismiss()
            }
        }

        dlg.show(); animateDialogEnter(root, act)
    }

    fun openAppPicker(act: Activity, c: AppColors, preselected: List<String>, onDone: (List<String>) -> Unit) {
        val dlg = Dialog(act)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.setContentView(R.layout.dialog_app_picker)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val w = minOf((act.resources.displayMetrics.widthPixels * 0.92).toInt(), (540 * act.resources.displayMetrics.density).toInt())
        dlg.window?.setLayout(w, (act.resources.displayMetrics.heightPixels * 0.80).toInt())

        val root = dlg.findViewById<LinearLayout>(R.id.dialogRoot).apply { background = roundedBg(c.cardBg, c.border, 24f, act) }
        dlg.findViewById<TextView>(R.id.tvDialogTitle).setTextColor(c.textPrimary)
        dlg.findViewById<LinearLayout>(R.id.btnCloseDialog).apply {
            background = roundedBg(c.tonalSurface, Color.TRANSPARENT, 100f, act); AnimUtil.applyPress(this); setOnClickListener { dlg.dismiss() }
        }
        dlg.findViewById<ImageView>(R.id.ivCloseIcon).setColorFilter(c.textPrimary)
        dlg.findViewById<LinearLayout>(R.id.searchContainer).background = roundedBg(c.tonalSurface, c.border, 16f, act)
        val etSearch = dlg.findViewById<EditText>(R.id.etSearchApp).apply { setTextColor(c.textPrimary); setHintTextColor(c.textSecondary) }
        val progress = dlg.findViewById<ProgressBar>(R.id.progressApps)
        val listApps = dlg.findViewById<ListView>(R.id.listApps)
        val btnClear = dlg.findViewById<TextView>(R.id.btnClearApps).apply { setTextColor(c.error) }
        val btnConfirm = dlg.findViewById<Button>(R.id.btnConfirmApps).apply {
            background = roundedBg(c.accent, Color.TRANSPARENT, 16f, act); setTextColor(c.onAccent); AnimUtil.applyPress(this)
        }

        val temp = linkedSetOf<String>().apply { addAll(preselected) }
        fun syncBtn() { btnConfirm.text = "تأكيد الاختيار (${temp.size})" }
        syncBtn()

        val allApps = mutableListOf<PickerAppItem>()
        val filtered = mutableListOf<PickerAppItem>()
        val rowBg = roundedBg(c.tonalSurface, c.border, 16f, act)
        val adapter = object : BaseAdapter() {
            override fun getCount() = filtered.size
            override fun getItem(p: Int) = filtered[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, cv: View?, parent: ViewGroup?): View {
                val v = cv ?: LayoutInflater.from(act).inflate(R.layout.item_app, parent, false)
                val it = filtered[p]
                v.findViewById<LinearLayout>(R.id.itemRoot).background = rowBg
                v.findViewById<ImageView>(R.id.ivAppIcon).setImageDrawable(it.icon)
                v.findViewById<TextView>(R.id.tvAppName).apply { text = it.name; setTextColor(c.textPrimary) }
                v.findViewById<TextView>(R.id.tvAppPkg).apply { text = it.packageName; setTextColor(c.textSecondary) }
                v.findViewById<ImageView>(R.id.ivAppCheck).apply { setColorFilter(c.accent); visibility = if (it.packageName in temp) View.VISIBLE else View.GONE }
                return v
            }
        }
        listApps.adapter = adapter
        listApps.setOnItemClickListener { _, v, p, _ ->
            val pkg = filtered[p].packageName
            if (pkg in temp) temp.remove(pkg) else temp.add(pkg)
            AnimUtil.tick(v)
            v.findViewById<ImageView>(R.id.ivAppCheck).apply {
                visibility = if (pkg in temp) View.VISIBLE else View.GONE
                if (pkg in temp) { scaleX = 0.5f; scaleY = 0.5f; animate().scaleX(1f).scaleY(1f).setDuration(160).setInterpolator(OvershootInterpolator()).start() }
            }
            syncBtn()
        }
        btnClear.setOnClickListener { temp.clear(); adapter.notifyDataSetChanged(); syncBtn() }
        btnConfirm.setOnClickListener { onDone(temp.toList()); dlg.dismiss() }
        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, cnt: Int, a: Int) {}
            override fun afterTextChanged(s: Editable?) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, cnt: Int) {
                val q = s?.toString()?.trim()?.lowercase() ?: ""
                filtered.clear()
                filtered.addAll(if (q.isEmpty()) allApps else allApps.filter { it.name.lowercase().contains(q) || it.packageName.lowercase().contains(q) })
                adapter.notifyDataSetChanged()
            }
        })
        dlg.show(); animateDialogEnter(root, act)

        Thread {
            val loaded = act.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { PickerAppItem(it.loadLabel(act.packageManager).toString(), it.activityInfo.packageName, it.loadIcon(act.packageManager)) }
                .distinctBy { it.packageName }.sortedWith(compareByDescending<PickerAppItem> { it.packageName in temp }.thenBy { it.name.lowercase() })
            act.runOnUiThread { progress.visibility = View.GONE; allApps.addAll(loaded); filtered.addAll(loaded); adapter.notifyDataSetChanged() }
        }.start()
    }
}
