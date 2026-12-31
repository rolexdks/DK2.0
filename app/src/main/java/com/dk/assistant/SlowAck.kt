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
    /** DK लड़का (आवाज़ male / JARVIS) - वही बात पुल्लिंग में */
    const val LINE_M = "ठीक है सर, एक मिनट देखता हूँ।"
    /** फ़ोन का लंबा काम (ऐप में कई कदम, इंस्टॉल…) - "देखती हूँ" नहीं, "कर रही हूँ" */
    const val WORK_LINE = "ठीक है सर, कर रही हूँ।"
    const val WORK_LINE_M = "ठीक है सर, कर रहा हूँ।"
    /** 7 दिसंबर 2026 (मालिक: "टाइम लगने वाले काम में पहले ही बता दे"): 1.8 s -> 0.8 s (खोज / देखना हमेशा धीमा) */
    const val DELAY_MS = 800L
    /**
     * 30 नवंबर 2026 (मालिक: "जिसमें सच में समय लग रहा है उसमें बोले, नॉर्मल सवाल / जो तुरंत हो जाए उसमें नहीं"): फ़ोन का काम
     * (टॉर्च, ऐप खोलना) अक्सर 1-3 सेकंड में हो जाता है - इसलिए वहाँ इतनी देर बाद भी चल रहा हो, तभी
     */
    // 7 दिसंबर 2026 (मालिक): 4.5 s -> 2.2 s - तेज़ रास्ते वाला काम (टॉर्च, ऐप खोलना) इससे पहले हो जाता है = वहाँ कुछ नहीं,
    // AI एजेंट वाला लंबा काम = 2.2 s पर ही "कर रहा हूँ" (पहले 4.5 s चुप्पी लगती थी)
    const val WORK_DELAY_MS = 2_200L
    /** DK का अपना (बैकअप / चैट) खोज: इतनी देर में जवाब न आए तभी "एक सेकंड, सर्च करके बताती हूँ" (पहले तुरंत बोलता था) */
    const val SEARCH_DELAY_MS = 1_500L
    const val GAP_MS = 20_000L
    val SLOW_TOOLS = setOf("local_info", "web_search", "deep_research", "deep_think", "look_screen", "look_photo", "connector_task")
    /** फ़ोन पर काम वाले tool - [WORK_DELAY_MS] बाद भी चल रहे हों तो [WORK_LINE] */
    val WORK_TOOLS = setOf("phone_task", "computer_task")

    @Volatile var lastAt = 0L

    /**
     * 31 दिसंबर 2026 (मालिक: "कमांड के बाद 'ठीक है सर, कर रहा हूँ' बोलता है - रिकॉर्ड की हुई आवाज़ जैसा. वह नहीं, सिर्फ़ DK लाइव बोले"):
     * फ़ोन के काम ([WORK_TOOLS]) पर पहले से बनी क्लिप अब कभी नहीं - DK लाइव खुद अपनी आवाज़ में असली कदम बताता है
     * ([com.dk.assistant.agentic.WorkFlow.liveStepNote]). धीमी खोज / देखना वाली छोटी लाइन पहले जैसी.
     */
    fun clip(tool: String): Boolean = wants(tool) && tool !in WORK_TOOLS

    /** pure: इस tool पर "एक मिनट" बोलना है? */
    fun wants(tool: String): Boolean = tool in SLOW_TOOLS || tool in WORK_TOOLS

    /** pure: कितनी देर बाद भी चले तो बोलें */
    fun delayFor(tool: String): Long = if (tool in WORK_TOOLS) WORK_DELAY_MS else DELAY_MS

    /** pure: कौन सी लाइन ([female] = DK लड़की) */
    fun line(tool: String, female: Boolean): String = when {
        tool in WORK_TOOLS -> if (female) WORK_LINE else WORK_LINE_M
        else -> if (female) LINE else LINE_M
    }

    /** पहले से बनाकर रखने वाली सारी लाइनें ([com.dk.assistant.voice.HeyDk.clipTexts]) */
    val ALL_LINES = listOf(LINE, LINE_M, WORK_LINE, WORK_LINE_M)

    /**
     * pure: अभी बजाएँ? [jobActive] = काम अभी चल रहा; [playing] = कोई आवाज़ बज रही; [playEnd] = आख़िरी आवाज़ कब तक बजी
     * (tool शुरू होने [startedAt] के बाद कुछ बजा = मॉडल खुद बोल चुका); [last] = पिछली बार कब बोला.
     */
    fun due(jobActive: Boolean, playing: Boolean, playEnd: Long, startedAt: Long, last: Long, now: Long): Boolean =
        jobActive && !playing && playEnd < startedAt && now - last >= GAP_MS
}
