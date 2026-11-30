package com.dk.assistant

/**
 * 30 नवंबर 2026 (मालिक: "स्पीकिंग लिखता है, उसके बाद थिंकिंग / प्रोसेसिंग / सर्चिंग कर रहा है तो भी वो स्पीकिंग पे ही रह जाता है -
 * देखने वाले को लगेगा अटक गया. बोलना ख़त्म होते ही तुरंत बदल जाना चाहिए").
 *
 * जड़: DK Live में आवाज़ ख़त्म होने पर हालत तभी बदलती थी जब Gemini की बारी (turn) ख़त्म हो. "एक मिनट देखती हूँ" बोलकर
 * Gemini उसी बारी में खोज / काम (tool) चलाता है - बारी अभी खुली = हालत "Speaking" पर ही रुकी रहती, जब तक अगली आवाज़ न आए.
 *
 * अब: आवाज़ ख़त्म और कुछ नहीं बज रहा = (1) काम चल रहा -> तुरंत THINKING (स्क्रीन पर Thinking / Researching / Processing);
 * (2) बारी ख़त्म -> सुनना (LISTENING); (3) बारी खुली पर कोई काम नहीं -> [GRACE_MS] तक रुको (शब्दों के बीच का छोटा
 * ठहराव - झपकना नहीं), फिर THINKING.
 *
 * Android import नहीं -> JVM test.
 */
object SpeakEnd {
    /** बारी खुली, कोई काम नहीं - इतनी ख़ामोशी के बाद "Speaking" हटे (बीच के छोटे ठहराव पर नहीं) */
    const val GRACE_MS = 900L
    /** बँटवारे वाली आवाज़ (Gemini TTS) रुकी: इतनी बार [GRACE_MS] पर फिर देखो (~18 s), फिर छोड़ो - बाक़ी जाँचें सँभालती हैं */
    const val RECHECKS = 20

    /**
     * pure: आवाज़ के बाद नई हालत; null = अभी कुछ मत बदलो. [mode] = अभी की हालत, [playing] = अभी कुछ बज रहा,
     * [turnActive] = Gemini की बारी खुली, [work] = खोज / tool / फ़ोन का काम चल रहा, [silentMs] = आख़िरी आवाज़ के बाद कितनी देर.
     * [before] = बोलने से पहले की हालत (फ़ोन का काम WORKING था = वही लौटे, "Processing" दिखे).
     * LISTENING लौटे तो बुलाने वाला idleMode() करे (WORKING वहीं सँभलता है).
     */
    fun next(mode: Mode, playing: Boolean, turnActive: Boolean, work: Boolean, silentMs: Long, before: Mode = Mode.IDLE): Mode? = when {
        mode != Mode.SPEAKING || playing -> null
        work -> if (before == Mode.WORKING) Mode.WORKING else Mode.THINKING
        !turnActive -> Mode.LISTENING
        silentMs >= GRACE_MS -> Mode.THINKING
        else -> null
    }

    /**
     * pure: छोटी "एक सेकंड / ठीक है" वाली लाइन (quick) बोलने के बाद क्या दिखे - पहले खोज / काम (THINKING / WORKING) चल रहा
     * था तो वही (काम अभी बाकी है), वरना पहले जैसा IDLE. null = हालत मत छुओ.
     */
    fun afterLine(now: Mode, prev: Mode, quick: Boolean): Mode? = when {
        now == Mode.SPEAKING && quick && (prev == Mode.THINKING || prev == Mode.WORKING) -> prev
        now == Mode.SPEAKING || now == Mode.LISTENING || now == Mode.THINKING && prev != Mode.THINKING ->
            if (prev == Mode.WORKING) prev else Mode.IDLE
        else -> null
    }
}
