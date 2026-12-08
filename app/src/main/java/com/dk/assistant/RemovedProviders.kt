package com.dk.assistant

import android.content.Context

/**
 * 8 दिसंबर 2026 (मालिक): हटाई गई कंपनी (पुराने ऐप का "एक key वाली" AI provider, id नीचे [GONE]) का पुराना सेव डेटा.
 * ऐप खुलते ही एक बार: उसका चुनाव किसी दूसरे चालू provider पर, उसकी keys / मॉडल-सूची फ़ोन से पूरी मिटाई.
 * कुछ नहीं मिला = कुछ नहीं बदलता. कोई गलती = ऐप नहीं रुकता (सिर्फ़ log).
 */
object RemovedProviders {
    /** पुराना id - सिर्फ़ पुराना डेटा पहचानने के लिए (नए कोड में यह कंपनी कहीं नहीं) */
    const val GONE = "oneai"

    internal const val DONE = "removed_provider_${GONE}_v1"

    /** उस कंपनी की सारी पुरानी prefs (keys, मॉडल-सूची, पसंद) */
    fun oldPrefs(): List<String> =
        listOf("one_key_$GONE", "${GONE}_models_only", "${GONE}_model", "models_$GONE") +
            ApiScopes.ALL.flatMap { s -> listOf("key", "base", "model").map { ApiScopes.pref(s, it, GONE) } }

    /** कोडिंग एजेंट: पुराना चुनाव [GONE] था → पहली चालू कंपनी (जिसकी key भरी है), कोई नहीं = "कोई नहीं (पहले जैसा)" */
    fun coderTarget(saved: String, order: List<String>, ready: (String) -> Boolean): String? {
        if (saved.trim() != GONE) return null
        return order.firstOrNull(ready) ?: CoderPick.NONE
    }

    fun run(c: Context) {
        if (Prefs.bool(c, DONE, false)) return
        try {
            val saved = Prefs.str(c, "coder_pick_company", "")
            coderTarget(saved, CoderPick.ALL_COMPANIES) { CoderPick.ready(c, it) }?.let { CoderPick.setCompany(c, it) }
            // चैट का चिप: वह कंपनी चुनी थी = पहली कस्टम API (हो तो), नहीं तो Auto (DK की अपनी चालू chain)
            val chip = com.dk.assistant.dkai.SelectedModel.get(c)
            if (chip?.provider == GONE) {
                val custom = CustomApi.setups(c).firstOrNull()
                com.dk.assistant.dkai.SelectedModel.set(c, custom?.let { com.dk.assistant.dkai.SelectedModel.Choice(CustomApi.ID, it.model, false) })
            }
            // हर हिस्से (चैट / लाइव / कोडिंग / DK कंप्यूटर) की "मुख्य कंपनी" वही थी = Gemini (पहले जैसी default)
            for (s in ApiScopes.ALL) if (Prefs.str(c, ApiScopes.activePref(s), "") == GONE) Prefs.edit(c) { putString(ApiScopes.activePref(s), "gemini") }
            Prefs.edit(c) { oldPrefs().forEach { remove(it) } }
        } catch (e: Exception) {
            DKLog.d("पुराना provider डेटा साफ़ नहीं हुआ: ${e.javaClass.simpleName}")
        }
        Prefs.edit(c) { putBoolean(DONE, true) }
    }
}
