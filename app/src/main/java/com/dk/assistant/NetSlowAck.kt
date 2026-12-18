package com.dk.assistant

/**
 * 18 दिसंबर 2026 (मालिक: "इंटरनेट नहीं चल रहा या Gemini से जवाब नहीं आ रहा, तो एक रिकॉर्डेड आवाज़ - 'ठीक है, देखता हूँ' /
 * 'इंटरनेट स्लो है, थोड़ा टाइम लग रहा है' - और जैसे ही जवाब आए, तुरंत बोलना शुरू"):
 * आपके बोलना खत्म करने के [FIRST_MS] बाद भी Gemini की कोई आवाज़ नहीं (न कोई tool चल रहा, न DK बोल रहा, न आप फिर बोले) =
 * पहले से बनी छोटी लाइन; [SECOND_MS] पर भी नहीं = "इंटरनेट थोड़ा धीमा है…". एक बात पर हर लाइन ज़्यादा से ज़्यादा एक बार.
 * Gemini का जवाब आते ही वह इसी कतार में पीछे बजता है (कुछ रद्द नहीं होता).
 *
 * Android import नहीं -> JVM test.
 */
object NetSlowAck {
    const val KEY = "live_net_slow_ack"
    const val FIRST_MS = 2_500L
    const val SECOND_MS = 6_000L
    const val LINE_F = "ठीक है, देखती हूँ…"
    const val LINE_M = "ठीक है, देखता हूँ…"
    const val SLOW_F = "इंटरनेट थोड़ा धीमा है, बस एक पल…"
    const val SLOW_M = SLOW_F

    val ALL_LINES = listOf(LINE_F, LINE_M, SLOW_F)

    /** pure: कौन सी लाइन - [stage] 1 = पहली, 2 = "इंटरनेट धीमा" */
    fun line(stage: Int, female: Boolean): String = if (stage >= 2) (if (female) SLOW_F else SLOW_M) else (if (female) LINE_F else LINE_M)

    /** pure: [stage] की घड़ी */
    fun delayFor(stage: Int): Long = if (stage >= 2) SECOND_MS else FIRST_MS

    /**
     * pure: अभी बोलें? [sameTurn] = अभी भी वही बात (नई बात शुरू नहीं हुई); [gotAudio] = Gemini की आवाज़ आ चुकी;
     * [playing] = कुछ बज रहा; [toolBusy] = कोई काम चल रहा (वहाँ [SlowAck] बोलता है); [userTalking] = आप फिर बोलने लगे.
     */
    fun due(enabled: Boolean, sameTurn: Boolean, gotAudio: Boolean, playing: Boolean, toolBusy: Boolean, userTalking: Boolean, muted: Boolean): Boolean =
        enabled && sameTurn && !gotAudio && !playing && !toolBusy && !userTalking && !muted
}
