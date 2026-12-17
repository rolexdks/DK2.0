package com.dk.assistant

import android.Manifest
import android.content.Intent
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.ActivityCompat
import com.dk.assistant.awareness.CheckIn
import com.dk.assistant.plus.FeatureFlags
import com.dk.assistant.remote.TelegramBot

/**
 * 17 दिसंबर 2026 (मालिक का MASTER PROMPT, Module 4-6): Setting में नए हिस्सों के रास्ते - नई category नहीं,
 * DK का स्वभाव और मोड वाले हिस्से में ही (Voice & Persona के ठीक नीचे).
 */
internal fun SettingsActivity.secMasterModules() {
    card("सब-एजेंट, डैशबोर्ड और बिज़नेस", "हर कदम बोलो / सिर्फ़ नतीजा • DK डैशबोर्ड • मेमोरी ब्रेन • बिज़नेस") { box ->
        label(box, "सब-एजेंट काम करें तो DK क्या बोले")
        val vals = listOf(AgentSpeak.FINAL, AgentSpeak.STEPS)
        val g = radios(box, listOf(AgentSpeak.FINAL to "सिर्फ़ आख़िरी नतीजा (Bubble Only) - कदम स्क्रीन पर", AgentSpeak.STEPS to "हर कदम बोलो (Every Step)"),
            AgentSpeak.mode(this), 7100)
        g.setOnCheckedChangeListener { gr, _ -> AgentSpeak.set(this, radioValue(gr, vals, 7100)) }
        row(box, button("DK डैशबोर्ड") { DkDashboardActivity.open(this) }, button("मेमोरी ब्रेन (3D)") { MemoryBrainActivity.open(this) })
        row(box, button("बिज़नेस डैशबोर्ड") { com.dk.assistant.biz.BusinessActivity.open(this) })
        switch(box, "बोलकर Excel बनाना (.xlsx)", FeatureFlags.on(this, FeatureFlags.MAKE_EXCEL))
            .setOnCheckedChangeListener { _, on -> FeatureFlags.set(this, FeatureFlags.MAKE_EXCEL, on) }
        switch(box, "नया नंबर contact में सेव", FeatureFlags.on(this, FeatureFlags.SAVE_CONTACT))
            .setOnCheckedChangeListener { _, on ->
                FeatureFlags.set(this, FeatureFlags.SAVE_CONTACT, on)
                if (on) ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE), 9261)
            }
        hint(box, "डैशबोर्ड: Virtual Office / सूची, काम, फ़ाइलें, आज का Recap, System Monitor. बिज़नेस: कॉल, लीड, ग्राहक, ऑर्डर, उधार, Excel/CSV कॉल-कतार - सब फ़ोन के SQLite में.")
    }
    card("Telegram रिमोट कंट्रोल", "अपने Telegram bot से फ़ोन वाले DK को काम दें (मुफ़्त)") { box ->
        val st = TextView(this).apply { textSize = 13f; setTextColor(com.dk.assistant.ui.ClayTheme.t.text) }
        fun refresh() {
            val paired = TelegramBot.owner(this).isNotBlank()
            st.text = UiLang.s(when {
                TelegramBot.token(this).isBlank() -> "Bot token नहीं डाला"
                paired -> "✓ जुड़ा हुआ" + (TelegramBot.lastError.takeIf { it.isNotBlank() }?.let { " • आख़िरी दिक़्क़त: $it" } ?: "")
                else -> "जोड़ने के लिए अपने bot को भेजें:  /start ${TelegramBot.pairCode(this)}"
            })
        }
        switch(box, "Telegram रिमोट चालू", FeatureFlags.on(this, FeatureFlags.TELEGRAM))
            .setOnCheckedChangeListener { _, on -> FeatureFlags.set(this, FeatureFlags.TELEGRAM, on); TelegramBot.ensure(this); refresh() }
        field(box, "Telegram bot token (@BotFather से, मुफ़्त)", TelegramBot.token(this), "123456:ABC...", secret = true,
            onSave = { t -> TelegramBot.setToken(this, t); refresh() })
        box.addView(st)
        row(box, button("जोड़ना हटाओ") { TelegramBot.unpair(this); TelegramBot.ensure(this); refresh(); toast("Telegram जोड़ना हटाया") })
        hint(box, "1) Telegram में @BotFather → /newbot → token यहाँ. 2) अपने bot को ऊपर वाला /start कोड भेजें - सिर्फ़ वही chat DK चला सकेगी. " +
            "कमांड: /status /files /get 1 /tasks /say <बात> /do <काम>; सीधा लिखा = काम. फ़ाइल / फ़ोटो भेजें = DK फ़ाइलों में सेव.")
        refresh()
    }
    card("जागरूकता: कमरा, कैमरा, चेक-इन", "कमरे की आवाज़ • कैमरा • इतने घंटे हलचल नहीं तो DK पूछे") { box ->
        switch(box, "कमरे की आवाज़ पहचान (टाइपिंग / पंखा / TV / शांत)", FeatureFlags.on(this, FeatureFlags.ROOM_SENSE))
            .setOnCheckedChangeListener { _, on ->
                FeatureFlags.set(this, FeatureFlags.ROOM_SENSE, on)
                if (on) ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 9262)
            }
        label(box, "फ़ोन पर इतनी देर कोई हलचल न हो तो DK चेक-इन करे")
        val hv = CheckIn.CHOICES.map { it.toString() }
        val g = radios(box, CheckIn.CHOICES.map { it.toString() to (if (it == 0) "बंद" else "$it घंटे") }, CheckIn.hours(this).toString(), 7200)
        g.setOnCheckedChangeListener { gr, _ -> CheckIn.set(this, radioValue(gr, hv, 7200).toInt()) }
        switch(box, "कैमरा जागरूकता (चेक-इन पर वॉचमैन कैमरा का सुझाव)", CheckIn.camera(this))
            .setOnCheckedChangeListener { _, on ->
                CheckIn.setCamera(this, on)
                if (on) ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 9263)
            }
        row(box, button("वॉचमैन कैमरा खोलो") { try { startActivity(Intent(this, WatchmanActivity::class.java)) } catch (e: Exception) { toast("नहीं खुला: ${e.message}") } })
        hint(box, "चेक-इन: समय पूरा होने पर notification + DK बोलकर \"सब ठीक है?\". फिर 30 मिनट जवाब नहीं और Telegram जुड़ा हो = वहाँ अलर्ट. " +
            "स्क्रीन की समझ और mood पहले से DK Live में हैं. कमरे की आवाज़ फ़ोन पर ही परखी जाती है - रिकॉर्डिंग सेव / अपलोड नहीं.")
    }
}
