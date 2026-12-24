package com.dk.assistant

/**
 * 24 दिसंबर 2026 (issue #747, मालिक की आवाज़ रिपोर्ट: "आज का न्यूज़ बताओ" के बाद 5 बार सुना पर जवाब नहीं, बीच में connection बदला).
 * जड़: tool (खोज / सोच / फ़ोन का काम) चलते-चलते connection बदला. नतीजा आया तब नया connection अभी तैयार नहीं था
 * (ready = false) - पहले नतीजा चुपचाप फेंक दिया जाता था, Gemini को कभी पता नहीं चला, DK चुप.
 * अब: नए connection के तैयार होने तक [WAIT_MS] रुको, फिर नतीजा SYSTEM NOTE में. Android import नहीं -> JVM test.
 */
object LiveToolCarry {
    /** नया connection इतनी देर में तैयार हो जाता है (रिपोर्ट: ~1.1-1.4 s setup) - ऊपर से धीमे नेट की गुंजाइश */
    const val WAIT_MS = 15_000L
    const val POLL_MS = 200L
    /** इससे धीमा tool रिपोर्ट की घटनाओं में */
    const val SLOW_MS = 4_000L

    /** ये tool सिर्फ़ अंदर के हिसाब के - इनका नतीजा बोलने लायक नहीं */
    private val SILENT = setOf("task_status", "remember_fact")

    fun matters(name: String) = name !in SILENT

    /** अभी तैयार है = रुकना नहीं; नहीं = [WAIT_MS] तक */
    fun waitMs(readyNow: Boolean): Long = if (readyNow) 0L else WAIT_MS

    /** नया connection तैयार है और नतीजा बोलने लायक = भेजो */
    fun carry(name: String, readyNow: Boolean) = readyNow && matters(name)

    fun slow(ms: Long) = ms >= SLOW_MS

    fun note(name: String, result: String): String =
        "SYSTEM NOTE: the connection was renewed while the user's earlier request ($name) was running. Its result: \"" +
            result.take(600) + "\". Tell the user briefly now if it is still relevant. Do not invent details."

    /** DK ने खुद बदला (Google ने goAway नहीं भेजा) की रिपोर्ट वाली वजह - [com.dk.assistant.voicereport.VoiceReportCore.closeWhy] इसे पहचानता है */
    const val SELF = "DK ने खुद बदला"

    fun selfReason(serverGoAway: Boolean, why: String?): String =
        if (serverGoAway) "goAway" else "$SELF: ${why?.takeIf { it.isNotBlank() } ?: "connection बदला"}"
}
