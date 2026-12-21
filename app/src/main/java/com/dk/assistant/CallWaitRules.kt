package com.dk.assistant

/**
 * 21 दिसंबर 2026 (मालिक): कॉल के नियम - Android import नहीं -> JVM test.
 *  1. एक कॉल चल रही हो और दूसरी आए (call waiting) = DK कुछ नहीं बोलेगा, कुछ नहीं सुनेगा, कुछ नहीं काटेगा/उठाएगा.
 *     यूज़र खुद स्क्रीन पर उठाए/काटे - न पहली कॉल कटे, न दूसरी. (जड़: घंटी पर DK एलान करता और बात चलती कॉल की
 *     बातचीत से "हाँ / ठीक है / काट" सुनकर कॉल उठा/काट देता; Android उठाने पर पहली कॉल hold/ख़त्म कर देता है.)
 *  2. नई कॉल पर DK सिर्फ़ 2 बार बताएगा, फिर घंटी पूरी आवाज़ में बजेगी.
 */
object CallWaitRules {
    /** TelephonyManager की हालतें (Android import नहीं) */
    const val IDLE = 0
    const val RINGING = 1
    const val OFFHOOK = 2

    /** नई घंटी, पर पहले से कॉल चल रही (SIM OFFHOOK, या WhatsApp-जैसी ऐप कॉल) = call waiting */
    fun waiting(prev: Int, now: Int, appCallOngoing: Boolean): Boolean =
        now == RINGING && (prev == OFFHOOK || appCallOngoing)

    /** call waiting कब तक: घंटी बज रही (RINGING) और पहले से waiting था. उठी (OFFHOOK) या सब ख़त्म (IDLE) = नहीं */
    fun stillWaiting(wasWaiting: Boolean, now: Int): Boolean = wasWaiting && now == RINGING

    /** एलान कितनी बार */
    const val ANNOUNCE_TIMES = 2
    /** पहले और दूसरे एलान के बीच रुकना (घंटी सुनाई दे, यूज़र बोल सके) */
    const val ANNOUNCE_GAP_MS = 1_200L

    /**
     * दूसरा एलान करें? घंटी अभी बज रही, जवाब बाकी, यूज़र ने चुप/काटने को नहीं कहा, कॉल उठी नहीं, यूज़र अभी बोल नहीं रहा.
     */
    fun announceAgain(ringing: Boolean, pending: Boolean, silenced: Boolean, inCall: Boolean, userSpeaking: Boolean): Boolean =
        ringing && pending && !silenced && !inCall && !userSpeaking
}
