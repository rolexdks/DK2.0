package com.dk.assistant

import org.json.JSONObject

/**
 * "आगे करो" के लिए टीम की याद: काम कहाँ तक पहुँचा.
 * जो हिस्सा पूरा हो चुका (branch, कोड, पास हुए tests) वह दोबारा नहीं चलता -
 * काम ठीक उसी जगह से आगे बढ़ता है जहाँ रुका था.
 *
 * phase:
 *  NONE   = कुछ शुरू नहीं हुआ
 *  BRANCH = backup + branch बन चुकी
 *  CODED  = कोड बदल चुका - अब सिर्फ़ जाँच/सुधार बाकी
 *  PASSED = build + tests (और QA) पास - सिर्फ़ PR तैयार करना बाकी
 *
 * failLog: आखिरी फ़ेल जाँच का log. code तब से नहीं बदला, इसलिए "आगे करो" पर टेस्ट दोबारा नहीं - सीधे सुधार.
 * 21 दिसंबर 2026: पुराने 7-एजेंट प्लान के कदम (steps/stepsDone) हटाए - काम एक ही एजेंट करता है. पुरानी सेव में वे हों तो अनदेखे.
 */
data class TeamProgress(
    val phase: Int = NONE,
    val rootCause: String = "",
    val changes: Map<String, String> = emptyMap(),
    val failLog: String = "",
    val failUrl: String = "",
    val commit: String = "",
    val title: String = "",
    val backup: String = "",
    val qaOk: Boolean = false,
) {
    /** यूज़र को एक लाइन: कहाँ तक पहुँचे थे */
    fun hindi(): String = when {
        phase >= PASSED -> "build और tests पहले ही पास हो चुके थे — सिर्फ़ PR तैयार करना बाकी"
        phase >= CODED && failLog.isNotBlank() -> "पिछली जाँच की गलती याद है — टेस्ट दोबारा नहीं, सीधे उसी गलती को ठीक कर रहा हूँ"
        phase >= CODED -> "कोड पहले ही बदल चुका था (${changes.size} फ़ाइल) — कोडिंग दोबारा नहीं, सीधे जाँच"
        phase >= BRANCH -> "branch पहले ही बन चुकी थी — backup/branch दोबारा नहीं"
        else -> "शुरुआत से"
    }

    fun json(): String = JSONObject()
        .put("phase", phase).put("root", rootCause)
        .put("changes", JSONObject().apply { changes.forEach { (k, v) -> put(k, v) } })
        .put("failLog", failLog.take(MAX_LOG)).put("failUrl", failUrl)
        .put("commit", commit).put("title", title).put("backup", backup).put("qaOk", qaOk)
        .toString()

    companion object {
        const val NONE = 0
        const val BRANCH = 1
        const val CODED = 2
        const val PASSED = 3
        /** फ़ोन में रखा फ़ेल log इतना (डिबगर को इतना काफ़ी) */
        const val MAX_LOG = 20_000

        fun parse(s: String?): TeamProgress? = if (s.isNullOrBlank()) null else try {
            val o = JSONObject(s)
            val ch = LinkedHashMap<String, String>()
            o.optJSONObject("changes")?.let { c -> c.keys().forEach { k -> ch[k] = c.optString(k) } }
            TeamProgress(o.optInt("phase"), o.optString("root"), ch,
                o.optString("failLog"), o.optString("failUrl"), o.optString("commit"), o.optString("title"),
                o.optString("backup"), o.optBoolean("qaOk"))
        } catch (_: Exception) { null }

    }
}
