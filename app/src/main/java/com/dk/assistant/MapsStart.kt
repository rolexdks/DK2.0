package com.dk.assistant

/**
 * 2 जनवरी 2027 (मालिक: "4-5 काम एक साथ दूँ - अलार्म, WhatsApp, Maps में रास्ता, YouTube पर गाना - तो Maps सब कर देता है पर
 * Start नहीं दबाता और फटाक से अगला काम करने लग जाता है. काम फ़ास्ट हो पर एक्यूरेट: Maps खुले, लोड होने तक रुके, रास्ता आए,
 * Start / Directions टैप करे, फिर देखे कि सच में शुरू हुआ - तभी अगला काम; नहीं हुआ तो दोबारा").
 *
 * जड़: [TaskChain.judge] में Maps का सबूत `ROUTE` था - उसमें "start" / "शुरू करें" भी गिना जाता था. यानी रास्ते वाली स्क्रीन पर
 * **Start बटन दिखना** ही "हो गया" मान लिया जाता था (Start दबा ही नहीं) और कतार तुरंत अगले काम पर चली जाती थी.
 *
 * अब (pure, Android import नहीं -> MapsStartJan02Test):
 *  - [wantsStart]: मालिक ने रास्ता *लगाने / जाने / नेविगेशन* को कहा (सिर्फ़ "रास्ता दिखाओ" / दूरी = नहीं, वह पहले जैसा)
 *  - [navigating]: स्क्रीन पर सच में नेविगेशन चालू है (Exit / Re-center / आवाज़ वाले निर्देश) - Start बटन अब भी दिखे = नहीं
 *  - [isStart] / [isDirections]: कौन-सा बटन दबाना है
 *  - [next]: अभी क्या करें (रुको / Directions / Start / हो गया)
 * फ़ोन पर चलाने वाला हिस्सा [MapsGo].
 */
object MapsStart {
    val PKGS = setOf("com.google.android.apps.maps", "com.google.android.apps.mapslite", "com.mapmyindia.app")

    /** एक दौर में स्क्रीन कितनी बार देखें (हर [POLL_MS]) - Maps लोड होने / रास्ता आने का इंतज़ार */
    const val POLLS = 20
    const val POLL_MS = 500L
    /** Start दबाने के बाद नेविगेशन खुलने का इंतज़ार */
    const val AFTER_TAP_MS = 1_800L
    /** Start दबाने के ज़्यादा से ज़्यादा दौर (हर दौर में नई स्क्रीन पढ़कर) */
    const val ROUNDS = 3

    private val GO = Regex(
        "(नेविगेशन|नेविगेट|navigat|ले\\s*चलो|लेकर\\s*चलो|ले\\s*के\\s*चलो|पहुँचा|पहुंचा|स्टार्ट|start|शुरू|चालू|जाने\\s*के\\s*लि[एये]|जाना\\s*है|" +
            "लगा|सेट|set|डायरेक्शन|डाइरेक्शन|डिरेक्शन|direction|रूट|route)",
        RegexOption.IGNORE_CASE
    )
    /** साफ़ "शुरू करो" वाले शब्द - "दिखाओ" के साथ भी हों तो Start दबाना है */
    private val HARD_GO = Regex("(नेविगेशन|नेविगेट|navigat|ले\\s*चलो|लेकर\\s*चलो|स्टार्ट|start|शुरू|चालू|जाने\\s*के\\s*लि[एये])", RegexOption.IGNORE_CASE)
    private val VIEW_ONLY = Regex("(दिखा|show|देख|दूरी|distance|कितनी\\s*दूर|कितना\\s*दूर|कितने\\s*किलोमीटर)", RegexOption.IGNORE_CASE)

    /** मालिक चाहता है कि Maps में नेविगेशन सच में शुरू हो (Start दबे). "नासिक का रास्ता दिखाओ" = नहीं (पहले जैसा) */
    fun wantsStart(text: String): Boolean {
        val t = text.lowercase()
        if (!GO.containsMatchIn(t)) return false
        return !VIEW_ONLY.containsMatchIn(t) || HARD_GO.containsMatchIn(t)
    }

    /** Google Maps के नेविगेशन वाले पर्दे के निशान (अंग्रेज़ी + हिंदी) - रास्ते की झलक (preview) में ये नहीं होते */
    private val NAV = listOf(
        "exit navigation", "close navigation", "end navigation", "re-center", "re-centre", "recenter", "recentre",
        "voice guidance", "mute voice", "unmute", "show route overview", "route overview", "then turn", "head north", "head south",
        "head east", "head west", "नेविगेशन बंद", "नेविगेशन से बाहर", "नेविगेशन खत्म", "नेविगेशन ख़त्म", "फिर से बीच में", "दोबारा बीच में",
        "बीच में लाएं", "आवाज़ वाले निर्देश", "आवाज़ से निर्देश", "रास्ते की खास जानकारी", "रास्ते की ख़ास जानकारी", "रूट की खास जानकारी", "उत्तर की ओर चलें",
        "दक्षिण की ओर चलें", "पूर्व की ओर चलें", "पश्चिम की ओर चलें"
    )

    private fun norm(s: String) = s.lowercase().replace(Regex("\\s+"), " ").trim()

    /** स्क्रीन के text में नेविगेशन चालू दिखा? */
    fun navigating(screen: String): Boolean {
        val s = norm(screen)
        return NAV.any { s.contains(it) }
    }

    private val START_LABELS = setOf("start", "start navigation", "शुरू करें", "शुरू करो", "शुरू", "प्रारंभ करें", "प्रारंभ", "स्टार्ट", "नेविगेशन शुरू करें")
    private val DIR_LABELS = setOf("directions", "direction", "get directions", "route", "दिशा-निर्देश", "दिशा निर्देश", "दिशानिर्देश", "रास्ता", "रास्ता पाएं", "डायरेक्शन")

    /** बटन का नाम "Start" / "शुरू करें" (पूरा नाम - "Start a new list" जैसे लंबे नाम नहीं) */
    fun isStart(label: String): Boolean = norm(label).trim('.', '!', ' ') in START_LABELS

    /** बटन का नाम "Directions" / "दिशा-निर्देश" */
    fun isDirections(label: String): Boolean = norm(label).trim('.', '!', ' ') in DIR_LABELS

    enum class Step { WAIT, TAP_DIRECTIONS, TAP_START, DONE, NOT_MAPS }

    /**
     * अभी क्या करें. [pkg] = सामने का ऐप, [screen] = स्क्रीन का text, [labels] = दबाने लायक बटनों के नाम,
     * [startTapped] = इस दौर में Start दब चुका, [dirTapped] = Directions दब चुका, [poll] = इस दौर की गिनती (0..)
     */
    fun next(pkg: String, screen: String, labels: List<String>, startTapped: Boolean, dirTapped: Boolean, poll: Int): Step {
        if (pkg !in PKGS) return Step.NOT_MAPS
        if (navigating(screen)) return Step.DONE
        if (!startTapped && labels.any { isStart(it) }) return Step.TAP_START
        // जगह का पेज खुला पर रास्ता अभी नहीं = Directions (थोड़ा रुककर - पहले Maps ख़ुद रास्ता ला रहा हो सकता है)
        if (!dirTapped && poll >= 4 && labels.any { isDirections(it) }) return Step.TAP_DIRECTIONS
        return Step.WAIT
    }

    /** कतार की "सफल कब" लाइन */
    const val SUCCESS = "Maps में नेविगेशन शुरू दिखे (Start दब चुका)"
    const val NOT_STARTED = "Maps में रास्ता दिखा पर Start नहीं दबा - नेविगेशन शुरू नहीं हुआ"
    const val STARTED = "Maps में नेविगेशन शुरू है (Start दबाकर जाँचा)"
}
