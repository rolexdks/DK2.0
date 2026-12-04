package com.dk.assistant.agent.core

import com.dk.assistant.SiteWork

/**
 * 30 नवंबर 2026 (मालिक: "Play Store से कोई भी ऐप इंस्टॉल करने को कहूँ तो सिर्फ़ सर्च करता है, आगे Install नहीं दबाता.
 * अलग एजेंट बनाओ जो काम समझे, फटाक से इंस्टॉल कराए और इंस्टॉल होते ही बोले - इंस्टॉल हो गया").
 *
 * जड़: Play Store वाला काम दो हिस्सों में था - फ़ोन ने सिर्फ़ खोज-पेज (market://search) खोला, Install दबाना पूरा AI स्क्रीन-एजेंट
 * पर छोड़ा. वह एजेंट Play Store के (Compose) बटन पढ़ने / सही कार्ड चुनने / डाउनलोड पूरा होने तक रुकने में अटकता था, और Live में
 * "खुल गया" = हो गया मान लिया जाता था. अब: यह अलग इंस्टॉल एजेंट - सीधे स्क्रीन के बटन (AI नहीं), और "इंस्टॉल हो गया" तभी
 * जब फ़ोन (PackageManager) खुद बताए कि ऐप आ गया.
 *
 * यहाँ सिर्फ़ pure फ़ैसले (JVM test): कौन-सा ऐप, कौन-सा पेज खोलें, स्क्रीन पर अगला कदम क्या.
 */
object PlayInstall {
    const val VENDING = "com.android.vending"
    const val TOTAL_MS = 270_000L          // डाउनलोड धीमा हो तब भी (Live का बाद वाला संदेश 5 मिनट तक)

    /** pure: "प्ले स्टोर से इंस्टाग्राम इंस्टॉल कर दो" -> "instagram". APK (वेबसाइट) / अनइंस्टॉल / सवाल = null (पुराना रास्ता) */
    fun want(raw: String): String? {
        if (SiteWork.apk(raw)) {
            // "इंस्टाग्राम का APK इंस्टॉल करो" (आम Play Store ऐप, वेबसाइट / लिंक नहीं बोला) = Play Store से ही - सुरक्षित और पक्का.
            // अनजान ऐप का APK / वेबसाइट / Chrome से = पुराना वेबसाइट वाला रास्ता
            if (!SiteWork.apkInstall(raw) || Regex("(वेबसाइट|website|साइट|site|chrome|क्रोम|ब्राउज़र|browser|लिंक|link|http|\\.com)", RegexOption.IGNORE_CASE).containsMatchIn(raw)) return null
            val t = raw.replace(Regex("(?i)(apk|एपीके|ए पी के|ऐपीके|एपिके|a p k)(\\s*(फ़ाइल|फाइल|file))?"), " ").replace(Regex("\\s+(का|की|के)\\s+(?=\\S*\\s*(इंस्टॉल|इंस्टाल|install))"), " ")
            val n = SiteWork.installName(t) ?: return null
            return n.takeIf { pkgFor(it) != null }
        }
        if (SiteWork.playInstall(raw) == null) return null
        return SiteWork.installName(raw)
    }

    /** आम ऐप = सीधे उसी का Play Store पेज (खोज के कार्ड / विज्ञापन की उलझन नहीं) */
    private val KNOWN = mapOf(
        "instagram" to "com.instagram.android", "whatsapp" to "com.whatsapp", "whatsapp business" to "com.whatsapp.w4b",
        "facebook" to "com.facebook.katana", "messenger" to "com.facebook.orca", "youtube" to "com.google.android.youtube",
        "snapchat" to "com.snapchat.android", "telegram" to "org.telegram.messenger", "phonepe" to "com.phonepe.app",
        "paytm" to "net.one97.paytm", "google pay" to "com.google.android.apps.nbu.paisa.user", "gpay" to "com.google.android.apps.nbu.paisa.user",
        "flipkart" to "com.flipkart.android", "amazon" to "in.amazon.mShop.android.shopping", "meesho" to "com.meesho.supply",
        "truecaller" to "com.truecaller", "zomato" to "com.application.zomato", "swiggy" to "in.swiggy.android",
        "sharechat" to "in.mohalla.sharechat", "moj" to "in.mohalla.video", "josh" to "com.eterno.shortvideos",
        "chatgpt" to "com.openai.chatgpt", "gemini" to "com.google.android.apps.bard", "capcut" to "com.lemon.lvoverseas",
        "bgmi" to "com.pubg.imobile", "hotstar" to "in.startv.hotstar", "netflix" to "com.netflix.mediaclient",
        "spotify" to "com.spotify.music", "ola" to "com.olacabs.customer", "uber" to "com.ubercab", "free fire" to "com.dts.freefireth",
        "free fire max" to "com.dts.freefiremax", "ludo king" to "com.ludo.king", "google maps" to "com.google.android.apps.maps",
        "chrome" to "com.android.chrome", "gmail" to "com.google.android.gm", "x" to "com.twitter.android", "twitter" to "com.twitter.android",
        "threads" to "com.instagram.barcelona", "linkedin" to "com.linkedin.android", "pinterest" to "com.pinterest",
        "jiocinema" to "com.jio.media.ondemand", "myjio" to "com.jio.myjio", "airtel thanks" to "com.myairtelapp", "zoom" to "us.zoom.videomeetings",
        "google meet" to "com.google.android.apps.tachyon", "perplexity" to "ai.perplexity.app.android", "canva" to "com.canva.editor",
    )

    fun pkgFor(name: String): String? = KNOWN[name.trim().lowercase().replace(Regex("\\s+"), " ")]

    fun detailsUrl(pkg: String) = "market://details?id=$pkg"
    fun searchUrl(name: String) = "market://search?q=" + java.net.URLEncoder.encode(name, "UTF-8") + "&c=apps"

    /** pure: "इंस्टॉल करके खोल दो" = इंस्टॉल के बाद ऐप खोलो ("प्ले स्टोर खोल के X इंस्टॉल करो" = नहीं) */
    fun wantsOpen(raw: String): Boolean {
        val t = raw.lowercase()
        val at = Regex("(इंस्टॉल|इंस्टाल|इनस्टॉल|इन्स्टॉल|install|instal)").findAll(t).lastOrNull()?.range?.last ?: return false
        return Regex("(खोल|open|ओपन|चला|start)").containsMatchIn(t.substring(at + 1))
    }

    // ---------- स्क्रीन पढ़ना (Play Store अंग्रेज़ी + हिंदी)
    private val INSTALL_L = setOf("install", "इंस्टॉल करें", "इंस्टॉल करे", "इंस्टॉल", "इंस्टाल करें", "install on phone", "फ़ोन पर इंस्टॉल करें")
    private val OPEN_L = setOf("open", "खोलें", "खोले", "play", "खेलें", "चलाएं")
    private val UNINSTALL_L = setOf("uninstall", "अनइंस्टॉल करें", "अनइंस्टॉल")
    private val UPDATE_L = setOf("update", "अपडेट करें", "अपडेट")
    private val CANCEL_L = setOf("cancel", "रद्द करें", "रद्द करे")
    /** इंस्टॉल के बीच आने वाले छोटे सवाल (खाता सेटअप, auto-update…) - सुरक्षित "आगे" वाले बटन; खरीद / हटाना कभी नहीं */
    private val DIALOG_L = setOf("continue", "जारी रखें", "skip", "छोड़ें", "छोड़ें", "not now", "अभी नहीं", "got it", "समझ गया", "ok", "ठीक है",
        "no thanks", "नहीं, धन्यवाद", "accept", "स्वीकार करें")
    private val NEED_USER = Regex("(?i)choose an account|select an account|खाता चुनें|खाता चुनिए|अकाउंट चुनें|payment method|add payment|भुगतान का तरीका|भुगतान जोड़ें|" +
        "complete account setup|खाता सेटअप|verify it'?s you|पुष्टि करें कि यह आप हैं|enter your password|अपना पासवर्ड|parental approval|माता-पिता की अनुमति")

    /** स्क्रीन का छोटा हाल (अटकने पर मालिक को बताने के लिए) pure */
    fun describe(obs: ScreenObservation, max: Int = 4): String = obs.elements.asSequence().map { (it.text.ifBlank { it.desc }).trim() }
        .filter { it.length in 2..60 }.distinct().take(max).joinToString(" • ")

    /** स्क्रीन बदली? (पाठ का निशान) pure */
    fun sig(obs: ScreenObservation): Int = obs.elements.joinToString("|") { it.text + "/" + it.desc }.hashCode()

    const val STALL_MS = 60_000L

    private val AD_L = setOf("ad", "ads", "sponsored", "विज्ञापन", "प्रायोजित")
    private val PROGRESS = Regex("(\\d{1,3})\\s?%")
    private val BUSY = Regex("(pending|प्रतीक्षा|डाउनलोड हो रहा|downloading|installing|इंस्टॉल हो रहा|इंस्टॉल किया जा रहा|verifying|waiting for download)", RegexOption.IGNORE_CASE)
    private val PAID = Regex("^(₹|rs\\.?|\\$|buy\\b|खरीदें)", RegexOption.IGNORE_CASE)
    private val SIGNIN = Regex("^(sign in|साइन इन करें|साइन इन)$", RegexOption.IGNORE_CASE)
    private val NOT_FOUND = Regex("(item not found|आइटम नहीं मिला|no results for|कोई नतीजा नहीं|कोई परिणाम नहीं|couldn.t find|not available in your country|आपके देश में उपलब्ध नहीं|आपके डिवाइस के साथ काम नहीं|isn.t compatible|not compatible)", RegexOption.IGNORE_CASE)

    fun norm(s: String): String = s.trim().lowercase().trim('.', '…', ':', '!', ' ')

    private fun tokens(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.isNotBlank() }

    /** pure: ऐप का नाम इस text से मेल खाता है? (हर शब्द मौजूद; "Instagram" ~ "Instagram Lite" भी 1 से कम अंक) */
    fun score(name: String, text: String): Int {
        val want = tokens(name); val got = tokens(text)
        if (want.isEmpty() || got.isEmpty() || text.length > 80) return 0
        val hit = want.count { w -> got.any { g -> g == w || (w.length >= 4 && g.startsWith(w)) } }
        if (hit < want.size) return 0
        return 10 - (got.size - want.size).coerceIn(0, 9)          // ठीक वही नाम = 10
    }

    enum class Kind { INSTALL, DIALOG, TITLE }
    sealed class Step {
        data class Tap(val e: UiElement, val kind: Kind) : Step()
        data class Installed(val already: Boolean, val update: Boolean = false) : Step()
        data class Busy(val percent: Int?) : Step()
        data class Paid(val price: String) : Step()
        object SignIn : Step()
        /** खाता चुनना / भुगतान / पासवर्ड / पहचान = मालिक खुद करे (DK यहाँ कुछ नहीं दबाता) */
        data class NeedUser(val what: String) : Step()
        object NotFound : Step()
        object Wait : Step()
    }

    private fun isAd(obs: ScreenObservation, e: UiElement): Boolean =
        obs.elements.any { a -> norm(a.text.ifBlank { a.desc }) in AD_L && kotlin.math.abs(a.bounds.centerY - e.bounds.centerY) < 170 }

    /**
     * pure: Play Store की इस स्क्रीन पर अगला कदम. [tapped] = Install पहले ही दबा चुके.
     * सही ऐप का कार्ड = नाम से मेल खाता शीर्षक (विज्ञापन वाला नहीं); बटन = उसके सबसे पास वाला.
     */
    fun step(obs: ScreenObservation, name: String, tapped: Boolean): Step {
        if (obs.pkg != VENDING) return Step.Wait
        val els = obs.elements
        fun lab(e: UiElement) = norm(e.text.ifBlank { e.desc })
        // 0) 4 दिसंबर 2026 (मालिक): खाता चुनें / भुगतान / पासवर्ड = रुककर बताओ (इसके "Continue / Accept" भी नहीं दबाने)
        els.firstNotNullOfOrNull { e -> (e.text.ifBlank { e.desc }).takeIf { NEED_USER.containsMatchIn(it) } }?.let { return Step.NeedUser(it.take(60)) }
        // 1) बीच में आया छोटा सवाल
        els.firstOrNull { it.enabled && lab(it) in DIALOG_L && it.bounds.height < 260 }?.let { return Step.Tap(it, Kind.DIALOG) }
        if (els.any { NOT_FOUND.containsMatchIn(it.text) || NOT_FOUND.containsMatchIn(it.desc) }) return Step.NotFound
        if (els.any { SIGNIN.matches(lab(it)) } && els.none { lab(it) in INSTALL_L || lab(it) in OPEN_L }) return Step.SignIn
        val buttons = els.filter { e -> lab(e).let { it in INSTALL_L || it in OPEN_L || it in UNINSTALL_L || it in UPDATE_L || it in CANCEL_L || PAID.containsMatchIn(it) } }
        val titles = els.filter { it.text.isNotBlank() && lab(it) !in INSTALL_L && score(name, it.text) > 0 && !isAd(obs, it) }
            .sortedWith(compareByDescending<UiElement> { score(name, it.text) }.thenBy { it.bounds.top })
        val title = titles.firstOrNull()
        // सही ऐप के पास वाले बटन (शीर्षक से नीचे / बगल में, 650px तक); शीर्षक न मिले पर पूरे पेज पर एक ही ऐप (details) = वही बटन
        fun dist(b: UiElement) = kotlin.math.abs(b.bounds.centerY - (title?.bounds?.centerY ?: 0))
        val near = if (title != null) buttons.filter { b -> b.bounds.centerY >= title.bounds.top - 120 && b.bounds.centerY - title.bounds.bottom < 650 && !isAd(obs, b) }
                .let { l -> val m = l.minOfOrNull { dist(it) } ?: 0; l.filter { dist(it) <= m + 90 } }       // सिर्फ़ उसी कार्ड की कतार (अगले ऐप का बटन नहीं)
            else if (buttons.count { lab(it) in INSTALL_L } <= 1 && els.none { lab(it) in AD_L }) buttons else emptyList()
        // 2) डाउनलोड / इंस्टॉल चल रहा (Cancel बटन या %)
        val pct = els.firstNotNullOfOrNull { e -> PROGRESS.find(e.text)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 0..100 } }
        if (near.any { lab(it) in CANCEL_L } || (tapped && (pct != null || els.any { BUSY.containsMatchIn(it.text) || BUSY.containsMatchIn(it.desc) }))) return Step.Busy(pct)
        // 3) बटन के हिसाब से
        near.firstOrNull { lab(it) in UNINSTALL_L || (lab(it) in OPEN_L && it.enabled) }?.let { return Step.Installed(already = !tapped) }
        near.firstOrNull { lab(it) in UPDATE_L }?.let { return Step.Installed(already = true, update = true) }
        near.firstOrNull { lab(it) in INSTALL_L && it.enabled }?.let { return Step.Tap(it, Kind.INSTALL) }
        near.firstOrNull { PAID.containsMatchIn(lab(it)) }?.let { return Step.Paid(it.text.ifBlank { it.desc }) }
        // 4) खोज के नतीजे: सही ऐप का कार्ड खोलो (उसके पेज पर Install)
        if (title != null && !tapped) return Step.Tap(title, Kind.TITLE)
        return Step.Wait
    }

    /** बोलने वाला ऐप-नाम: फ़ोन का असली नाम मिले तो वही, नहीं तो बोला हुआ (पहला अक्षर बड़ा) */
    fun nice(label: String?, name: String): String = label?.trim()?.takeIf { it.isNotBlank() }
        ?: name.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

    fun progressLine(name: String, pct: Int?): String = if (pct != null) "$name डाउनलोड हो रहा है… $pct%" else "$name डाउनलोड / इंस्टॉल हो रहा है…"
}
