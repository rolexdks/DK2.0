package com.dk.assistant

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.dk.assistant.ironlock.IronAdbActivity
import com.dk.assistant.ironlock.IronAdmin
import com.dk.assistant.ironlock.IronLock
import com.dk.assistant.ironlock.IronRules
import com.dk.assistant.ironlock.IronStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 6 दिसंबर 2026 (मालिक): Settings → सुरक्षा → DK आयरन लॉक.
 * बड़ा स्विच (चालू = टाइमर शुरू, पूरा होते ही लॉक) • टाइमर • लॉक अवधि • पहेली • इमरजेंसी • सीक्रेट पिन (पहली बार अनिवार्य)
 * • ज़रूरी इजाज़तें • मज़बूत लॉक (ADB) • हिस्ट्री.
 */
internal fun SettingsActivity.secIronLock() {
    lateinit var state: TextView
    fun refresh() {
        val ph = IronStore.phase(this)
        state.text = UiLang.s(when (ph) {
            IronRules.Phase.OFF -> "✗ बंद"
            IronRules.Phase.TIMER -> "टाइमर चल रहा - ${IronRules.clock(IronStore.left(this, IronStore.timerDl(this)))} बाद ${IronRules.durLabel(IronStore.lockMin(this))} का लॉक"
            IronRules.Phase.LOCKED -> "लॉक लगा है - ${IronRules.clock(IronStore.left(this, IronStore.lockDl(this)))} बचे"
        } + " • पिन: " + (if (IronStore.hasPin(this)) "सेट है ●●●●" else "सेट नहीं") + " • " + IronRules.badge(IronStore.emgLeft(this), IronStore.emgMax(this)))
    }

    card("DK आयरन लॉक", "टाइमर पूरा होते ही फ़ोन तय समय तक लॉक • सिर्फ़ कॉल, 112 और अलार्म") { box ->
        state = TextView(this).apply { textSize = 13f; setTextColor(com.dk.assistant.ui.ClayTheme.t.sub); setPadding((4 * dp).toInt(), (8 * dp).toInt(), 0, 0) }
        box.addView(state)
        val sw = switch(box, "DK आयरन लॉक चालू", IronLock.active(this)).apply { textSize = 20f; setTypeface(typeface, android.graphics.Typeface.BOLD) }
        sw.isEnabled = !IronLock.locked(this)
        var quiet = false
        sw.setOnCheckedChangeListener { _, on ->
            if (quiet) return@setOnCheckedChangeListener
            fun back(v: Boolean) { quiet = true; sw.isChecked = v; quiet = false }
            when {
                on && !IronStore.hasPin(this) -> { back(false); ironPinFlow { toast("सीक्रेट पिन सेव - अब फिर से स्विच चालू करें"); refresh() } }
                on && !Setup.accessibilityOn(this) && !IronAdmin.isOwner(this) -> { back(false); toast("पहले DK Accessibility चालू करें - लॉक की स्क्रीन उसी से दिखती है"); askAccess() }
                on -> { toast(IronLock.arm(this)); refresh() }
                else -> if (!IronLock.cancel(this)) { back(true); toast("लॉक लग चुका है - अब सिर्फ़ सीक्रेट पिन से") } else { toast("आयरन लॉक बंद"); refresh() }
            }
        }
        refresh()
        hint(box, "बोलकर भी: \"डीके, आयरन लॉक ऑन करो, 20 मिनट टाइमर, 2 घंटे लॉक\"। लॉक लगने के बाद आवाज़ से बंद नहीं होगा - सिर्फ़ सीक्रेट पिन से।")
    }

    card("टाइमर", "स्विच चालू करने के कितनी देर बाद लॉक लगे") { box ->
        val opts = IronRules.TIMERS.map { it.toString() to "${it} मिनट" } + ("custom" to "कस्टम")
        val cur = IronStore.timerMin(this).let { m -> if (m in IronRules.TIMERS) m.toString() else "custom" }
        val g = radios(box, opts, cur, 7900)
        val custom = numField(box, "कस्टम टाइमर (मिनट)", IronStore.timerMin(this))
        g.setOnCheckedChangeListener { _, id ->
            val v = opts.getOrNull(id - 7900)?.first ?: return@setOnCheckedChangeListener
            v.toIntOrNull()?.let { IronStore.setTimerMin(this, it); toast("टाइमर: $it मिनट") }
        }
        row(box, button("कस्टम सेव करें") { custom.text.toString().toIntOrNull()?.let { IronStore.setTimerMin(this, it); toast("टाइमर: ${IronRules.durLabel(IronStore.timerMin(this))}") } })
    }

    card("लॉक अवधि", "इतनी देर फ़ोन नहीं खुलेगा") { box ->
        val opts = IronRules.LOCKS.map { it.toString() to IronRules.durLabel(it) } + ("custom" to "कस्टम")
        val cur = IronStore.lockMin(this).let { m -> if (m in IronRules.LOCKS) m.toString() else "custom" }
        val g = radios(box, opts, cur, 7920)
        val custom = numField(box, "कस्टम लॉक (मिनट)", IronStore.lockMin(this))
        g.setOnCheckedChangeListener { _, id ->
            val v = opts.getOrNull(id - 7920)?.first ?: return@setOnCheckedChangeListener
            v.toIntOrNull()?.let { IronStore.setLockMin(this, it); toast("लॉक: ${IronRules.durLabel(it)}") }
        }
        row(box, button("कस्टम सेव करें") { custom.text.toString().toIntOrNull()?.let { IronStore.setLockMin(this, it); toast("लॉक: ${IronRules.durLabel(IronStore.lockMin(this))}") } })
    }

    card("जल्दी अनलॉक की पहेली", "6 पहेलियाँ (मैथ, याददाश्त, टाइपिंग, 30 टैप, क्रम, उल्टा नंबर) पूरी = लॉक खुले") { box ->
        val sw = switch(box, "पहेली से खोलने का रास्ता चालू", IronStore.puzzleOn(this))
        sw.setOnCheckedChangeListener { _, v -> IronStore.setPuzzleOn(this, v) }
        hint(box, "${IronRules.durLabel(IronRules.PUZZLE_MAX_MIN)} से लंबे लॉक पर यह रास्ता अपने-आप बंद रहता है।")
    }

    card("इमरजेंसी उपयोग", "लॉक में कोई भी ऐप थोड़ी देर के लिए • रोज़ रात 12 बजे गिनती फिर से") { box ->
        val n = numField(box, "दिन में कितनी बार (अभी ${IronStore.emgMax(this)})", IronStore.emgMax(this))
        val m = numField(box, "हर बार कितने मिनट (अभी ${IronStore.emgMin(this)})", IronStore.emgMin(this))
        row(box, button("सेव करें") {
            if (IronLock.locked(this)) { toast("लॉक के दौरान नहीं बदलेगा"); return@button }
            n.text.toString().toIntOrNull()?.let { IronStore.setEmgMax(this, it) }
            m.text.toString().toIntOrNull()?.let { IronStore.setEmgMin(this, it) }
            toast("इमरजेंसी: ${IronStore.emgMax(this)} बार, ${IronStore.emgMin(this)} मिनट"); refresh()
        })
        hint(box, "गिनती पूरी होने पर बटन बंद - कोई छूट नहीं। फ़ोन की Settings में \"ऑटोमैटिक तारीख और समय\" चालू रखें (घड़ी बदलकर गिनती नहीं लौटती)।")
    }

    card("सीक्रेट इमरजेंसी पिन", "सही पिन = लॉक तुरंत टूटे • 5 बार गलत = 30 मिनट पिन बंद") { box ->
        row(box, button(if (IronStore.hasPin(this)) "पिन बदलें" else "पिन सेट करें") {
            if (IronLock.locked(this)) toast("लॉक के दौरान नहीं बदलेगा") else ironPinFlow { toast("सीक्रेट पिन सेव"); refresh() }
        })
        hint(box, "पिन ${AppLockRules.PIN_MIN}–${AppLockRules.PIN_MAX} अंक का, कहीं लिखकर किसी भरोसेमंद के पास रखें। सेव होने के बाद दिखता नहीं।")
    }

    card("ज़रूरी इजाज़तें", "इनके बिना लॉक कमज़ोर या बंद") { box ->
        fun mark(ok: Boolean) = if (ok) "✓" else "✗"
        hint(box, "${mark(IronLock.batteryFree(this))} बैटरी बचत से छूट (सिस्टम DK को बंद न करे)")
        row(box, button("छूट दें") {
            try { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) } catch (e: Exception) { Quiet.note(e) }
        })
        hint(box, "${mark(Setup.accessibilityOn(this))} DK Accessibility (लॉक की स्क्रीन, अलार्म / डायलर पहचानना, नोटिफ़िकेशन पट्टी रोकना)")
        row(box, button("Accessibility खोलें") { askAccess() })
        hint(box, "${mark(androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.READ_PHONE_STATE) == android.content.pm.PackageManager.PERMISSION_GRANTED)} फ़ोन की स्थिति (आती कॉल पर लॉक हटे)")
        if (Build.VERSION.SDK_INT >= 33) hint(box, "${mark(androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED)} सूचना (बचा समय दिखाना)")
        row(box, button("फ़ोन / सूचना की इजाज़त") {
            val ps = mutableListOf(android.Manifest.permission.READ_PHONE_STATE)
            if (Build.VERSION.SDK_INT >= 33) ps.add(android.Manifest.permission.POST_NOTIFICATIONS)
            requestPermissions(ps.toTypedArray(), 7940)
        })
    }

    card("मज़बूत लॉक (ADB सेटअप)", if (IronAdmin.isOwner(this)) "✓ चालू - Lock Task Mode" else "✗ बंद - साधारण लॉक चलेगा") { box ->
        hint(box, "एक बार कंप्यूटर से ADB कमांड चलाकर DK को Device Owner बनाएँ - फिर लॉक में होम / रीसेंट / Safe Mode से निकलना बंद।")
        row(box, button("ADB सेटअप गाइड खोलें") { startActivity(Intent(this, IronAdbActivity::class.java)) })
    }

    card("हिस्ट्री", "कब लॉक लगा, कितनी देर चला, कितने इमरजेंसी उपयोग") { box ->
        val h = IronStore.history(this)
        if (h.isEmpty()) hint(box, "अभी कोई लॉक नहीं लगा।")
        val f = SimpleDateFormat("d MMM, h:mm a", Locale("hi", "IN"))
        h.take(30).forEach { e ->
            hint(box, "${f.format(Date(e.start))} • तय ${IronRules.durLabel(e.plannedMin)} • चला ${IronRules.durLabel(((e.ranMs + 59_999) / 60_000).toInt())} • " +
                "इमरजेंसी ${e.emg} • खुला: ${e.how.hi}" + if (e.tamper) " • ⚠ घड़ी बदली गई थी" else "")
        }
    }
}

private fun SettingsActivity.askAccess() {
    try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } catch (e: Exception) { Quiet.note(e) }
}

private fun SettingsActivity.numField(box: LinearLayout, title: String, v: Int): EditText {
    label(box, title)
    val e = EditText(this).apply {
        setText(v.toString()); inputType = InputType.TYPE_CLASS_NUMBER; isSingleLine = true
        background = com.dk.assistant.ui.Clay.inset(this@numField, 18f, 3f)
        setTextColor(com.dk.assistant.ui.ClayTheme.t.text); textSize = 15f
        val pd = (12 * dp).toInt(); setPadding(pd + 4, pd, pd, pd)
    }
    box.addView(e, LinearLayout.LayoutParams(-1, -2))
    return e
}

/** नया सीक्रेट पिन: (पुराना) -> नया -> दोबारा. आयरन लॉक का अपना पिन (ऐप लॉक से अलग) */
private fun SettingsActivity.ironPinFlow(done: () -> Unit) {
    fun dialog(title: String, onPin: (String, AlertDialog, TextView, NeonPinPad) -> Unit) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(com.dk.assistant.ui.ClayTheme.t.surface); val p = (16 * dp).toInt(); setPadding(p, p, p, p)
        }
        val msg = TextView(this).apply { text = UiLang.s(title); setTextColor(com.dk.assistant.ui.ClayTheme.t.sub); textSize = 15f; gravity = Gravity.CENTER }
        box.addView(msg)
        val pad = NeonPinPad(this)
        box.addView(pad, LinearLayout.LayoutParams((280 * dp).toInt(), -2))
        val dlg = AlertDialog.Builder(this).setView(box).setNegativeButton(UiLang.s("रद्द करें"), null).create()
        pad.onDone = { p -> onPin(p, dlg, msg, pad) }
        dlg.show()
    }
    fun newPin() {
        var first = ""
        dialog("नया सीक्रेट इमरजेंसी पिन (${AppLockRules.PIN_MIN}–${AppLockRules.PIN_MAX} अंक), फिर OK") { p, dlg, msg, _ ->
            when {
                first.isEmpty() && !AppLockRules.pinOk(p) -> msg.text = UiLang.s("${AppLockRules.PIN_MIN}–${AppLockRules.PIN_MAX} अंक का पिन डालें")
                first.isEmpty() && AppLockRules.weakPin(p) -> msg.text = UiLang.s("बहुत आसान पिन (1111 / 1234 जैसा) — दूसरा डालें")
                first.isEmpty() -> { first = p; msg.text = UiLang.s("वही पिन दोबारा डालें") }
                p != first -> { first = ""; msg.text = UiLang.s("✗ दोनों पिन अलग — फिर से नया पिन डालें") }
                else -> { IronStore.setPin(this, p); dlg.dismiss(); done() }
            }
        }
    }
    if (!IronStore.hasPin(this)) { newPin(); return }
    dialog("पहले अभी वाला सीक्रेट पिन") { p, dlg, msg, pad ->
        when (val r = IronStore.checkPin(this, p)) {
            is IronStore.PinResult.Ok -> { dlg.dismiss(); newPin() }
            is IronStore.PinResult.Wrong -> { pad.reject(); msg.text = UiLang.s("✗ गलत पिन - ${r.left} कोशिश बची") }
            is IronStore.PinResult.Blocked -> { pad.reject(); msg.text = UiLang.s("पिन 30 मिनट के लिए बंद") }
        }
    }
}
