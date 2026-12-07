package com.dk.assistant

import android.widget.EditText

// ------------------------------------------------------------ 7 दिसंबर 2026 (मालिक): कस्टम API (कोई भी कंपनी) - [CustomApi]

/** टेस्ट: एक छोटा सवाल, "✓ …" या "✗ कारण" */
private suspend fun SettingsActivity.checkCustom(base: String, model: String, key: String): String {
    CustomApi.problem(base, model).takeIf { it.isNotEmpty() }?.let { return "✗ $it" }
    if (base.isBlank()) return "✗ पहले पता (Base URL) और मॉडल का नाम भरें"
    return try {
        val t = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            OpenAiCompatClient(CustomApi.TITLE, CustomApi.normBase(base), key.trim(), model.trim())
                .complete("Reply with just one word: ok", emptyList(), "ok?", null)
        }
        if (t.isBlank()) "✗ जवाब खाली आया — मॉडल का नाम जाँचें" else "✓ कस्टम API चली (${model.trim()})"
    } catch (e: kotlinx.coroutines.CancellationException) { throw e
    } catch (e: Exception) { "✗ " + BrainManager(this).explain(e).take(140) }
}

/**
 * हर API वाली जगह एक कस्टम API: DK लाइव / DK चैट / कोडिंग एजेंट / DK कंप्यूटर का अपना कार्ड.
 * ऑल-राउंडर ([CustomApi.ALL]) का अलग कार्ड नहीं - वह "एक key से सब" कार्ड के अंदर ([customApiFields]).
 * OpenAI जैसा /chat/completions देने वाली किसी भी कंपनी का पता + मॉडल + key. सेव = Settings का आम "सेव" ([keyFields]).
 */
internal fun SettingsActivity.customApiCard(slot: String) {
    val what = if (slot == ApiScopes.LIVE) "DK लाइव (सोच / टेक्स्ट)" else ApiScopes.title(slot)
    card("कस्टम API — $what", "किसी भी कंपनी की API (OpenAI जैसा /chat/completions): पता, मॉडल का नाम और key भरें") { box ->
        customApiFields(box, slot)
    }
}

/** कस्टम API के खाने (नाम, पता, मॉडल, key + टेस्ट). ऑल-राउंडर = "एक key से सब" कार्ड में One AI के नीचे */
internal fun SettingsActivity.customApiFields(box: android.widget.LinearLayout, slot: String) {
    fun put(pref: String, e: EditText) = e.also { keyFields[pref] = it }
    if (slot == CustomApi.ALL) label(box, "कस्टम API (कोई भी कंपनी) — Gemini न चले / limit खत्म हो तो सारे काम इस पर")
    put(CustomApi.namePref(slot), field(box, "कस्टम API का नाम (ज़रूरी नहीं)", Prefs.raw(this, CustomApi.namePref(slot)), "जैसे: Mistral, Together, मेरा सर्वर"))
    val base = put(CustomApi.basePref(slot), field(box, "कस्टम API का पता (Base URL)", Prefs.raw(this, CustomApi.basePref(slot)), "https://api.example.com/v1"))
    val model = put(CustomApi.modelPref(slot), field(box, "कस्टम API का मॉडल", Prefs.raw(this, CustomApi.modelPref(slot)), "जैसे: mistral-small-latest"))
    put(CustomApi.keyPref(slot), field(box, "कस्टम API key", Prefs.raw(this, CustomApi.keyPref(slot)), "उस कंपनी की API key यहाँ पेस्ट करें",
        secret = true, keyUrl = "", tip = "पता, मॉडल और key तीनों उसी कंपनी के हों। key फ़ोन में ताले में रहती है।") { k ->
        checkCustom(base.text.toString(), model.text.toString(), k)
    })
    hint(box, if (slot == ApiScopes.LIVE) "सिर्फ़ लिखकर सोचने / जवाब वाले हिस्से के लिए। आवाज़ वाली बातचीत (Gemini Live) पहले जैसी Gemini key से।"
        else if (slot == CustomApi.ALL) "एक key वाली Gemini न चले (key गलत / limit खत्म / नेट) तो सारे काम अपने-आप इस कस्टम API पर — यह न चले तो One AI, फिर DK सर्वर। खाली छोड़ें तो पहले जैसा।"
        else "क्रम: इस हिस्से की डली keys → यह कस्टम API → One AI → DK सर्वर।")
}
