package com.dk.assistant

import com.dk.assistant.dkai.ModelCatalog

/**
 * 2 दिसंबर 2026 (मालिक: "स्टोरी राइटर में ऊपर मॉडल चुनने का ऑप्शन; नया फ्री मॉडल अपने-आप आए, हटा हुआ अपने-आप हटे"):
 * कहानी का मॉडल - ऐप की ताज़ा मॉडल सूची ([com.dk.assistant.dkai.DkaiModelList], हर कंपनी की 24 घंटे में खुद ताज़ा, बंद/पुराने
 * छिपे, सिर्फ़ फ्री) से. चुना मॉडल सूची से हट गया = अपने-आप सबसे नया. JUnit: StoryModelsDec2Test
 */
object StoryModels {
    data class Pick(val provider: String, val model: String)

    fun encode(p: Pick?): String = if (p == null || p.model.isBlank()) "" else "${p.provider}|${p.model}"

    fun decode(s: String?): Pick? {
        val a = s.orEmpty().split('|', limit = 2)
        return if (a.size == 2 && a.all { it.isNotBlank() }) Pick(a[0], a[1]) else null
    }

    /** कहानी लिखने लायक (आवाज़ वाले Live मॉडल नहीं) */
    fun textEntries(groups: List<ModelCatalog.Group>): List<ModelCatalog.Entry> = groups.flatMap { it.entries }.filter { !it.supportsVoice }

    /** चुना मॉडल अभी भी सूची में? (सूची खाली = अभी पता नहीं, चुना ही रहे) */
    fun stillThere(p: Pick, groups: List<ModelCatalog.Group>): Boolean {
        val all = textEntries(groups)
        return all.isEmpty() || all.any { it.provider == p.provider && it.model == p.model }
    }

    /** अपने-आप: सबसे नया फ्री मॉडल (पहले Gemini, फिर बाकी कंपनियाँ - सूची पहले से नया-पहले है) */
    fun newest(groups: List<ModelCatalog.Group>, skip: Pick? = null): Pick? =
        textEntries(groups).firstOrNull { !(it.provider == skip?.provider && it.model == skip.model) && !it.paid }
            ?.let { Pick(it.provider, it.model) }

    /** सूची में दिखाने का नाम */
    fun label(e: ModelCatalog.Entry, groupTitle: String): String = "$groupTitle • ${e.title}"
}
