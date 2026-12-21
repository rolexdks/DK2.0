package com.dk.assistant

/**
 * 21 दिसंबर 2026 (मालिक: "Listening लिखा है, यूज़र की बात खत्म होते ही उधर से Speaking लिख देना चाहिए. Thinking सिर्फ़
 * तब, जब सवाल में सच में सोचने की ज़रूरत हो - नॉर्मल बात में नहीं").
 *
 * पहले ([DKState.shownMode]): Live में बात खत्म = अंदर THINKING; बिना काम = स्क्रीन पर LISTENING, और कोई भी tool
 * (समय देखना, याद रखना, deep_think का "आम बात" वाला जवाब…) चलते ही तुरंत THINKING - छोटे काम पर भी Thinking झलकता था.
 *
 * अब (सिर्फ़ Live में, सिर्फ़ दिखावट - असली [DKState.mode] और अंदर के नियम वैसे ही):
 * - बात खत्म, कोई काम नहीं = तुरंत SPEAKING (जवाब आ ही रहा है). [SPEAK_AHEAD_MS] में भी आवाज़ न आए = LISTENING (अटका नहीं दिखे).
 * - काम चल रहा = पहले [WORK_SHOW_MS] तक भी SPEAKING (छोटा काम Thinking नहीं दिखाता); उससे लंबा = असली THINKING.
 * Pure (Android नहीं) -> JVM test.
 */
object LiveShownMode {
    /** काम इससे ज़्यादा चले तभी "Thinking" (छोटे tool पर नहीं झलकता) */
    const val WORK_SHOW_MS = 1_200L
    /** बात खत्म होने के बाद इतनी देर "Speaking"; तब तक आवाज़ नहीं आई = वापस "Listening" */
    const val SPEAK_AHEAD_MS = 5_000L

    /** स्क्रीन पर कौन-सी हालत. [since] = अंदर की हालत कब से [mode] है, [working] = सच में कोई काम (tool / खोज) चल रहा */
    fun shown(mode: Mode, live: Boolean, working: Boolean, since: Long, now: Long): Mode {
        if (mode != Mode.THINKING || !live) return mode
        val age = if (since > 0L) now - since else 0L
        if (working) return if (age < WORK_SHOW_MS) Mode.SPEAKING else Mode.THINKING
        return if (age < SPEAK_AHEAD_MS) Mode.SPEAKING else Mode.LISTENING
    }

    /** THINKING लगते ही इतने ms बाद स्क्रीन दोबारा देखे (Speaking -> Thinking / Listening का बदलाव अपने-आप दिखे) */
    val REFRESH_AFTER: List<Long> = listOf(WORK_SHOW_MS + 20L, SPEAK_AHEAD_MS + 20L)
}
