package com.dk.assistant.agentic

/**
 * 31 दिसंबर 2026 (मालिक: "वेबसाइट दिखती है, कर्सर वहाँ जाता है, पर टैप नहीं होता; लोड होने दे, फिर टैप करे"):
 *
 * जड़ (क्यों नहीं होता था):
 *  1. [com.dk.assistant.DKAccessibilityService.click] बटन के ऊपर वाले पहले "clickable" डिब्बे को ACTION_CLICK भेजता था.
 *     Chrome / वेबसाइट में बटन-लिंक अक्सर खुद clickable नहीं होते - ऊपर वाला डिब्बा पूरा फ़ॉर्म / पूरा पेज होता है.
 *     Android "true" लौटाता (= DK मान लेता "टैप हो गया"), पर वेबसाइट को असली छूना मिलता ही नहीं.
 *  2. DK की अपनी छूने लायक खिड़कियाँ (चंदू, नतीजे का कार्ड) उसी जगह हों तो DK का gesture उन्हीं पर गिरता.
 *  3. लोडिंग का इंतज़ार सिर्फ़ "ऐप के अंदर" वाले काम में था - ब्राउज़र का आधा लोड पेज = पुरानी जगह पर टैप.
 *
 * अब: वेबसाइट के अंदर = उस चीज़ की ताज़ा जगह पर असली उँगली जैसा टैप (स्क्रीन से बाहर हो तो पहले सामने लाओ);
 * बाकी ऐप में ऊपर वाला डिब्बा बहुत बड़ा हो = वहाँ भी असली टैप; gesture के पल DK की खिड़कियाँ आर-पार ([com.dk.assistant.caption.GesturePass]);
 * हर कदम से पहले ब्राउज़र का पेज लोड पूरा होने तक रुको ([PageWait]).
 *
 * Pure (कोई Android import नहीं) -> JVM test.
 */
object WebTap {
    const val WEB_CLASS = "android.webkit.WebView"

    val BROWSERS = setOf(
        "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary", "org.mozilla.firefox", "org.mozilla.firefox_beta",
        "com.microsoft.emmx", "com.sec.android.app.sbrowser", "com.brave.browser", "com.opera.browser", "com.opera.mini.native",
        "com.kiwibrowser.browser", "com.duckduckgo.mobile.android", "com.vivaldi.browser", "com.mi.globalbrowser", "com.heytap.browser",
        "com.android.browser", "com.UCMobile.intl", "com.google.android.googlequicksearchbox",
    )

    fun browser(pkg: String?): Boolean = pkg != null && pkg in BROWSERS

    /** यह class वेबसाइट (WebView / Chrome का पेज) है? */
    fun isWeb(cls: String?): Boolean = cls == WEB_CLASS

    /**
     * ऊपर वाला clickable डिब्बा उस चीज़ से बहुत बड़ा है? (3 गुना से ज़्यादा और स्क्रीन के 1/5 से ज़्यादा) = उसका ACTION_CLICK
     * किसी और चीज़ पर जाएगा / कुछ नहीं करेगा -> असली टैप.
     */
    fun tooBig(aw: Int, ah: Int, ew: Int, eh: Int, sw: Int, sh: Int): Boolean {
        val a = aw.toLong().coerceAtLeast(0) * ah.toLong().coerceAtLeast(0)
        val e = (ew.toLong().coerceAtLeast(1)) * (eh.toLong().coerceAtLeast(1))
        return a > 3L * e && a > sw.toLong() * sh.toLong() / 5
    }

    /** लोडिंग वाली चीज़ (ब्राउज़र की पट्टी / स्पिनर)? */
    fun progressLike(cls: String?, id: String?): Boolean {
        if (cls != null && cls.contains("ProgressBar")) return true
        val v = id?.substringAfter(":id/", "")?.lowercase().orEmpty()
        return v == "progress" || v.contains("progress_bar") || v.contains("progressbar") || v == "loading" || v.contains("spinner")
    }

    /**
     * टैप की जगह: चीज़ का जो हिस्सा स्क्रीन पर दिखता है (ऊपर status bar, नीचे navigation के बीच) उसका बीच.
     * कुछ नहीं दिखता = null (पहले सामने लाओ).
     */
    fun tapPoint(l: Int, t: Int, r: Int, b: Int, sw: Int, sh: Int, topInset: Int, bottomInset: Int): Pair<Float, Float>? {
        val vl = l.coerceAtLeast(0); val vr = r.coerceAtMost(sw)
        val vt = t.coerceAtLeast(topInset); val vb = b.coerceAtMost(sh - bottomInset)
        if (vr - vl < 2 || vb - vt < 2) return null
        return (vl + vr) / 2f to (vt + vb) / 2f
    }

    /** पेज रुकने के नियम: कितनी देर तक रुकें, कितनी देर कुछ न बदले तो "थमा" */
    const val LOAD_MAX_MS = 15_000L
    const val STABLE_MS = 700L
    const val POLL_MS = 350L
    /** लोडिंग का निशान दिखता रहे पर पेज इतनी देर से जस का तस = आगे बढ़ो */
    const val STUCK_SPINNER_MS = 3_000L
    /** ब्राउज़र के बाहर (किसी ऐप के अंदर) ज़्यादा से ज़्यादा इतना रुको */
    const val APP_MAX_MS = 6_000L
    /** इतनी देर से ज़्यादा रुकना पड़ा = पट्टी में एक बार "पेज लोड हो रहा है" */
    const val SAY_AFTER_MS = 1_500L

    /** पेज थम गया? लोडिंग नहीं दिख रही, कुछ लिखा है, और पिछली बार जैसा ही */
    fun settled(loading: Boolean, nodes: Int, sameAsLast: Boolean): Boolean = !loading && nodes > 0 && sameAsLast
}

/**
 * 31 दिसंबर 2026 (मालिक: "एक ही चीज़ को दो-तीन बार न बोले - 'टैप कर रहा हूँ, कर रहा हूँ' नहीं"): एक काम के अंदर वही कदम-लाइन
 * लगातार दोबारा या [gapMs] के अंदर दोबारा नहीं बोली / लिखी जाती. Pure.
 */
class StepVoice(private val gapMs: Long = 20_000L) {
    private var last = ""
    private val seen = HashMap<String, Long>()

    fun allow(line: String?, now: Long): Boolean {
        val k = line?.trim().orEmpty()
        if (k.isEmpty()) return false
        val t = seen[k]
        if (k == last || (t != null && now - t in 0 until gapMs)) return false
        last = k; seen[k] = now
        return true
    }
}

/**
 * 31 दिसंबर 2026 (मालिक: "जो एक बार बोल दिया, वो नोट करके रखे और उसी हिसाब से पूरा काम करे; जो डिटेल दी, उसी से"):
 * DK लाइव से आया काम (phone_task) Gemini का छोटा किया हुआ वाक्य होता है - नंबर / नाम / ID कभी छूट जाते थे.
 * अब मालिक के अपने हाल के शब्द (जैसे बोले, बिना बदले) हर कदम पर एजेंट के साथ जाते हैं. Pure.
 */
object OwnerNote {
    const val WITHIN_MS = 180_000L
    const val MAX_CHARS = 900

    fun text(turns: List<Pair<String, Long>>, now: Long, withinMs: Long = WITHIN_MS): String {
        val said = turns.filter { now - it.second in 0..withinMs }.map { it.first.trim() }.filter { it.isNotEmpty() }.distinct()
        if (said.isEmpty()) return ""
        var body = said.joinToString("\n") { "- \"$it\"" }
        if (body.length > MAX_CHARS) body = body.takeLast(MAX_CHARS)
        return "\nOWNER'S OWN WORDS (exact speech of the last few minutes - NOTE them and keep using them until the task is finished; " +
            "every detail he gave (numbers, names, IDs, dates, login id / password for a site he asked to log in to) must be used exactly as said; " +
            "if this differs from the USER GOAL summary, follow his own words):\n$body"
    }

    /** यह (पासवर्ड जैसा) लिखा मालिक ने खुद हाल में बोला था? (खाली जगह / बड़े-छोटे अक्षर छोड़कर) - तभी पासवर्ड खाने में भरें */
    fun said(turns: List<Pair<String, Long>>, text: String, now: Long, withinMs: Long = WITHIN_MS): Boolean {
        val want = text.filterNot { it.isWhitespace() }.lowercase()
        if (want.length < 3) return false
        return turns.any { now - it.second in 0..withinMs && it.first.filterNot { c -> c.isWhitespace() }.lowercase().contains(want) }
    }

    /** सामने खुला ऐप = वहीं से शुरू (WhatsApp की खुली चैट में वहीं लिखो / भेजो / डिलीट करो) */
    fun hereNote(pkg: String): String = when {
        pkg.startsWith("com.whatsapp") -> "\nSTART WHERE YOU ARE: WhatsApp is already open. If the chat of the person the owner named (or, if he named nobody, " +
            "the chat on screen) is open, do the work right here: type in the message box at the bottom and tap Send / long-press the message to delete. " +
            "Do NOT press back, do NOT search the contact again."
        pkg.isNotBlank() && pkg != "com.dk.assistant" -> "\nSTART WHERE YOU ARE: the app '$pkg' is already open - if it is the app for this task, continue on this screen; do not reopen it or go back first."
        else -> ""
    }
}
