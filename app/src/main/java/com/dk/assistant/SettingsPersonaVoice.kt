package com.dk.assistant

import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.Executors

/**
 * 17 दिसंबर 2026 (मालिक, MASTER PROMPT मॉड्यूल 1): Setting → DK का स्वभाव और मोड → "Voice & Persona".
 * पाँचों किरदार (DK / FRIDAY / VENOM / JARVIS / ULTRON) - हर एक की आवाज़ अलग चुनो, "▶ सुनो" से सुनकर देखो,
 * और किरदार बदलते समय scene / UI animation का स्विच. आवाज़ें = Gemini की अपनी मुफ़्त आवाज़ें ([PersonaVoices]).
 */
private val personaPreview = Executors.newSingleThreadExecutor { r -> Thread(r, "dk-persona-preview").apply { isDaemon = true } }

internal fun SettingsActivity.secPersonaVoices() {
    card("Voice & Persona (आवाज़ और किरदार)", "पाँचों किरदारों की अपनी आवाज़ • सुनकर चुनें • बदलते समय animation") { box ->
        val status = TextView(this).apply { textSize = 13f; setTextColor(com.dk.assistant.ui.ClayTheme.t.text) }
        for (p in PersonaType.values()) {
            label(box, "${p.displayName} — ${personaLine(p)}")
            val pick = button("आवाज़: ${PersonaVoices.get(this, p)}") {}
            pick.setOnClickListener { anchor ->
                // 26 दिसंबर 2026 (मालिक): "${p.displayName} की आवाज़" = बटन के पास तैरता डिब्बा, चुनते ही सेव, ✓ = अभी वाली
                val list = PersonaVoices.all
                com.dk.assistant.ui.PickBox.show(anchor, {
                    listOf(com.dk.assistant.ui.PickBox.Item(UiLang.s("${p.displayName} की आवाज़"), header = true)) +
                        list.map { v -> com.dk.assistant.ui.PickBox.Item(v, VoiceCatalog.GEMINI_INFO[v] ?: "", v == PersonaVoices.get(this, p),
                            action = "▶" to { hearVoice(p, v, status) }) }   // 27 दिसंबर 2026: हर आवाज़ के साथ ▶ सुनो
                }) { pos ->
                    val v = list.getOrNull(pos - 1) ?: return@show
                    PersonaVoices.set(this, p, v); pick.text = UiLang.s("आवाज़: $v")
                    toast("${p.displayName}: $v — DK चुप होते ही नई आवाज़")
                }
            }
            val hear = button("▶ सुनो") { hearVoice(p, PersonaVoices.get(this, p), status) }
            row(box, pick, hear)
        }
        box.addView(status)
        switch(box, "किरदार बदलते समय scene / UI animation (ORB की 1.5 सेकंड चमक)", Prefs.bool(this, PersonaCore.SCENE_PREF, true))
            .setOnCheckedChangeListener { _, on -> Prefs.edit(this) { putBoolean(PersonaCore.SCENE_PREF, on) } }
        switch(box, "VENOM की भारी गूँज (pitch नीचे + bass + dark echo)", Prefs.bool(this, VenomFx.PREF, true))
            .setOnCheckedChangeListener { _, on -> Prefs.edit(this) { putBoolean(VenomFx.PREF, on) } }
        hint(box, "बोलकर तुरंत बदलें: \"वेनम को बुलाओ\" / \"जार्विस से बात करनी है\" / \"फ्राइडे को लाओ\" / \"अल्ट्रॉन को बुलाओ\" / \"डीके वापस आओ\". " +
            "सुनने (▶) के लिए Gemini key चाहिए (मुफ़्त). ULTRON का तीखा अंदाज़ सिर्फ़ आपसे निजी बात में — किसी और को कॉल / मैसेज करके गाली कभी नहीं.")
    }
}

/** किरदार की किसी आवाज़ का नमूना (▶) - चुनाव नहीं बदलता */
private fun SettingsActivity.hearVoice(p: PersonaType, voice: String, status: TextView) {
    status.text = UiLang.s("बज रहा है: ${p.displayName} ($voice) …")
    personaPreview.execute {
        val e = com.dk.assistant.voice.engine.GeminiTtsEngine
        val r = e.notReady(this)?.let { "${p.displayName}: $it" } ?: try {
            com.dk.assistant.voice.engine.PreviewPlayer.stop()
            val ms = e.preview(this, PersonaVoices.sample(p), voice)
            if (ms < 0) "${p.displayName}: कोई आवाज़ नहीं आई" else "${p.displayName} ($voice) ✓"
        } catch (ex: Exception) { "${p.displayName}: दिक़्क़त - ${(ex.message ?: ex.javaClass.simpleName).take(80)}" }
        runOnUiThread { status.text = UiLang.s(r) }
    }
}

private fun personaLine(p: PersonaType): String = when (p) {
    PersonaType.DK -> "गर्मजोशी भरी, दोस्ताना, भावनाएँ समझने वाली (मुख्य असिस्टेंट)"
    PersonaType.FRIDAY -> "तेज़, सधी हुई, प्रोफ़ेशनल महिला आवाज़ (शेड्यूल, रिमाइंडर)"
    PersonaType.VENOM -> "बहुत भारी, गहरी, गूँजती डरावनी आवाज़"
    PersonaType.JARVIS -> "शांत, गंभीर, विनम्र AI बटलर (सिस्टम, मीडिया, टेक्निकल)"
    PersonaType.ULTRON -> "बेबाक, तीखा दोस्त (सिर्फ़ निजी बात में)"
}
