package com.dk.assistant

/**
 * 30 नवंबर 2026 (मालिक: "कोई चीज़ देखने में टाइम लग रहा है, सोच रहा है, तो पहले बता दे - 'ठीक है, 1 मिनट देखती हूँ' - ताकि
 * यूज़र को पता रहे"): धीमे tool (लोकेशन, खोज, गहरी सोच, स्क्रीन/फोटो देखना…) शुरू होने के [DELAY_MS] बाद भी कोई आवाज़ नहीं
 * बजी = DK खुद पहले से बनी छोटी आवाज़ [LINE] बजा दे (Live मॉडल ने खुद "रुकिए सर" बोल दिया हो तो नहीं). [GAP_MS] में एक ही बार.
 *
 * Android import नहीं -> JVM test.
 */
object SlowAck {
    const val LINE = "ठीक है सर, एक मिनट देखती हूँ।"
    const val DELAY_MS = 1_800L
    const val GAP_MS = 20_000L
    val SLOW_TOOLS = setOf("local_info", "web_search", "deep_research", "deep_think", "look_screen", "look_photo", "connector_task")

    @Volatile var lastAt = 0L

    /** pure: इस tool पर "एक मिनट" बोलना है? */
    fun wants(tool: String): Boolean = tool in SLOW_TOOLS

    /**
     * pure: अभी बजाएँ? [jobActive] = काम अभी चल रहा; [playing] = कोई आवाज़ बज रही; [playEnd] = आख़िरी आवाज़ कब तक बजी
     * (tool शुरू होने [startedAt] के बाद कुछ बजा = मॉडल खुद बोल चुका); [last] = पिछली बार कब बोला.
     */
    fun due(jobActive: Boolean, playing: Boolean, playEnd: Long, startedAt: Long, last: Long, now: Long): Boolean =
        jobActive && !playing && playEnd < startedAt && now - last >= GAP_MS
}
