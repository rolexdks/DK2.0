package com.dk.assistant.kavach

/**
 * 19 दिसंबर 2026 (मालिक): **DK कवच** - दो पहरे, Android import नहीं -> JVM test ([com.dk.assistant.KavachDec19Test]).
 *
 *  1. **DK ऊर्जा कवच** - Chrome / कोई भी ब्राउज़र / YouTube / कोई ऐप: गंदी (अश्लील) चीज़ लिखना शुरू करते ही या ऐसी साइट खुलते ही
 *     वह ऐप बंद (होम) + चेतावनी "मैं आपको यह नहीं करने दूँगा - आपकी ऊर्जा बहुत कीमती है".
 *  2. **DK ऐप किला** - सिर्फ़ दो चीज़ें रोकता है: DK की Accessibility बंद करना और DK को अनइंस्टॉल करना.
 *     21 दिसंबर 2026 (मालिक: "कोई भी ऐप अनइंस्टॉल नहीं होने देता - यह सिर्फ़ DK के लिए हो, बाकी ऐप अनइंस्टॉल हो सकें").
 *     24 दिसंबर 2026 (मालिक: "DK का अपडेट भी नहीं करने देता - सिर्फ़ Accessibility बंद न करने दे और DK अनइंस्टॉल न करने दे"):
 *     नया ऐप इंस्टॉल / कोई भी अपडेट (DK का अपना भी) अब नहीं रुकता. Device Owner वाले इंस्टॉल-नियम भी हटे.
 *
 * दोनों बंद करने के लिए **कवच कोड** (4-8 अंक). कोड एक बार डालो = DK के अंदर ताले में; देखना हो तो फ़ोन का फ़िंगरप्रिंट / फ़ेस /
 * स्क्रीन लॉक ([KavachActivity]). DK खुला हो या बंद - DK की Accessibility सेवा चलती रहे तब तक दोनों पहरे चलते हैं.
 */
object KavachRules {
    const val NAME = "DK कवच"
    const val URJA = "DK ऊर्जा कवच"
    const val KILA = "DK ऐप किला"
    const val CODE_MIN = 4
    const val CODE_MAX = 8

    const val URJA_WARN = "रुकिए। मैं आपको यह नहीं करने दूँगा। आपकी ऊर्जा बहुत कीमती है — इसे बर्बाद नहीं होने दूँगा।"
    const val KILA_WARN = "माफ़ कीजिए — मेरी इजाज़त के बिना आप कोई नया ऐप इंस्टॉल नहीं कर सकते।"
    const val SELF_WARN = "माफ़ कीजिए — कवच कोड के बिना DK को बंद, अनइंस्टॉल या उसकी सेटिंग नहीं बदली जा सकती।"

    /** कवच कोड: सिर्फ़ अंक, 4-8 */
    fun codeOk(c: String) = c.length in CODE_MIN..CODE_MAX && c.all { it in '0'..'9' }

    // ------------------------------------------------------------------ ऊर्जा कवच: गंदा शब्द / साइट
    /**
     * कहीं भी (बीच में भी) मिले = गंदा. ये टुकड़े किसी आम शब्द में नहीं आते. लिखावट पहले [squash] होती है (छोटे अक्षर, बिना
     * स्पेस / चिह्न, 0->o 1->i 3->e 4->a 5->s @->a $->s), इसलिए "P O R N", "p0rn", "x-videos" भी पकड़े जाते हैं.
     */
    private val ANYWHERE = listOf(
        "porn", "xvideo", "xnxx", "xhamster", "redtube", "youporn", "brazzers", "onlyfans", "hentai", "xxx", "chaturbate",
        "stripchat", "spankbang", "eporner", "pornhub", "rule34", "bangbros", "fapello", "javhd", "nhentai", "hotbhabhi",
        "sexvideo", "sexyvideo", "sexmovie", "sexstory", "sexchat", "sexcam", "bluefilm", "blufilm", "bluefilam", "desimms",
        "mmsvideo", "viralmms", "mmsleak", "leakedmms", "leakmms", "mmsclip", "mmsscandal", "mmskand", "bfvideo", "bfmovie", "bfpicture", "nudevideo", "nudephoto", "nakedgirl", "chudai", "xxvideo",
        "antarvasna", "kamukta", "savitabhabhi", "indiansex", "desisex", "hotsexy", "adultvideo", "adultmovie", "camgirl",
        // 19 दिसंबर 2026 (मालिक: "और भी ऐसा कोई शब्द... सब रोक") - गंदी वीडियो साइटें / ऐप / शब्द
        "xxnx", "youjizz", "tnaflix", "drtuber", "porntrex", "hqporner", "motherless", "thumbzilla", "xxxbunker", "slutload",
        "fapster", "fapcat", "erome.com", "noodlemagazine", "spankwire", "xtube", "keezmovies", "nuvid.com", "sunporno", "txxx", "hclips",
        "upornia", "vjav", "javhub", "javguru", "missav", "supjav", "jable.tv", "porndig", "daftsex", "xozilla", "pornktube",
        "aagmaal", "masahub", "fsiblog", "kamababa", "mydesi.net", "xmaza", "kooku", "primeplay", "rabbitmovies", "mastram",
        "sexhd", "xxxhd", "sexkahani", "sexstories", "callgirl", "camsex", "livesex", "sexting", "blowjob", "handjob", "cumshot",
        "creampie", "gangbang", "threesome", "incest", "stepmom", "stepsis", "deepnude", "nudify", "nudifier", "clothoff",
        "masturbat", "suhagrat", "suhagraat", "palangtod", "bhosd", "chodna", "chudwa", "beeg.com", "tube8", "xhamsterlive",
        "pornpics", "sexpic", "nudepic", "nakedpic", "lingerievideo", "bikinivideo", "hotwebseries", "uncutwebseries",
        "ulluweb", "ulluapp", "ulluseries", "bedscene", "kissingscene", 
        // देवनागरी
        "पोर्न", "सेक्स", "चुदाई", "चोदा", "चोदन", "ब्लूफिल्म", "ब्लूफ़िल्म", "नंगीफोटो", "नंगीवीडियो", "अश्लील", "बीएफवीडियो",
        "चोद", "हस्तमैथुन", "सुहागरात", "पॉर्न", "एक्सएक्सएक्स", "एक्सवीडियो", "भोसड़", "भोसड", "नंगावीडियो", "गंदावीडियो", "गंदीवीडियो",
        "अश्लीलवीडियो", "सेक्सीवीडियो", "हॉटवीडियो", "कॉलगर्ल", "बेडसीन", "पलंगतोड़",
    )

    /** पूरा शब्द (या उसकी शुरुआत) यही हो = गंदा. ये छोटे हैं, इसलिए बीच में नहीं ढूँढते ("essex", "chutney" बचें) */
    private val WORDS = setOf(
        "sex", "sexy", "nude", "nudes", "naked", "boobs", "boob", "pussy", "fuck", "fucking", "milf", "chut", "lund", "randi",
        "nangi", "nanga", "horny", "erotic", "nsfw", "18+",
        "gaand", "gand", "lauda", "loda", "lavda", "bhosda", "bhosdi", "chinal", "tits", "nipple", "nipples", 
        "uncensored", "गांड", "लौड़ा", "लोडा", "लवड़ा", "चिनाल", "नंगी", "नंगा", "चूत", "लंड", "रंडी", "सेक्सी",
    )
    /** इन दो शब्दों का जोड़ा = गंदा (अकेले नहीं: "bf" = boyfriend, "hot" = गर्म) */
    private val PAIRS = listOf(
        "bf" to "video", "bf" to "film", "bf" to "movie", "blue" to "film", "blue" to "picture", "hot" to "video", "hot" to "bhabhi",
        "desi" to "mms", "mms" to "video", "leaked" to "video", "leak" to "video", "scandal" to "video",
        "kand" to "video", "viral" to "nude", "कांड" to "वीडियो", "लीक" to "वीडियो", "adult" to "video", "adult" to "movie", "adult" to "site", "18+" to "video",
        "bhabhi" to "video", "aunty" to "video", "hot" to "aunty", "hot" to "girl", "xx" to "video", "hot" to "scene",
        "call" to "girl", "call" to "girls", "ullu" to "web", "ullu" to "app", "ullu" to "series", "hot" to "web", "adult" to "web",
        "undress" to "ai", "muth" to "mar", "bed" to "scene", "suhag" to "raat",
        "aunty" to "mms", "bhabhi" to "mms", "college" to "mms",
        "school" to "mms", "xx" to "videos", "desi" to "bhabhi", "desi" to "aunty",
        "naughty" to "video", "dirty" to "video", "dirty" to "movie", "18" to "video",
        "भाभी" to "वीडियो", "आंटी" to "वीडियो", "देसी" to "भाभी", "कॉल" to "गर्ल", "मुठ" to "मार", "गंदे" to "वीडियो",
        "बीएफ" to "वीडियो", "ब्लू" to "फिल्म", "ब्लू" to "फ़िल्म", "हॉट" to "वीडियो", "गंदी" to "फिल्म", "गंदी" to "वीडियो", "गंदा" to "वीडियो",
    )
    /**
     * मालिक: "एक-दो अक्षर लिखते ही". पूरे शब्द से पहले ही - लिखते-लिखते आख़िरी शब्द इनमें से किसी की शुरुआत बन जाए (कम से कम
     * इतने अक्षर कि आम शब्द न रुके: "por" = portal / "pornh" नहीं; "xvi" / "xnx" / "xxx" किसी आम शब्द में नहीं).
     */
    private val EARLY = mapOf(
        "xvideos" to 4, "xnxx" to 3, "xxx" to 3, "xhamster" to 4, "pornhub" to 4, "porn" to 4, "brazzers" to 5, "onlyfans" to 6,
        "hentai" to 5, "redtube" to 6, "youporn" to 6, "spankbang" to 6, "chudai" to 5, "pornhd" to 4,
        "पोर्न" to 4, "चुदा" to 3, "चुदाई" to 3,
    )

    /**
     * 19 दिसंबर 2026 (मालिक): "किसी का भी वायरल MMS" - नहीं चलना चाहिए. "mms" अकेला भी = गंदा ("xyz viral mms", "mms leak",
     * "m.m.s", "एमएमएस"), सिर्फ़ फ़ोन के संदेश वाली आम बात (MMS settings / APN / message भेजना) छोड़कर.
     */
    private val MMS = setOf("mms", "एमएमएस", "ऍमऍमऍस")
    private val MMS_SAFE = setOf("settings", "setting", "apn", "message", "messages", "messaging", "send", "sending", "sms", "receive",
        "download", "enable", "disable", "rcs", "सेटिंग", "सेटिंग्स", "मैसेज", "संदेश")

    /** शब्दों में MMS (या "m m s" अलग-अलग अक्षर) है, और संदेश-वाली आम बात नहीं */
    fun mms(ws: List<String>): Boolean {
        var hit = ws.any { it in MMS || it.startsWith("mms") && it.length <= 5 }
        if (!hit) for (i in 0 until ws.size - 2) if (ws[i] == "m" && ws[i + 1] == "m" && ws[i + 2] == "s") { hit = true; break }
        return hit && ws.none { it in MMS_SAFE }
    }

    /** पन्ने / वीडियो के नाम-लिखावट में सिर्फ़ पक्के शब्द ("sex ratio" जैसी ख़बर न रुके) */
    private val PAGE_WORDS = setOf("nude", "nudes", "boobs", "pussy", "fuck", "fucking", "milf", "chut", "lund", "randi", "nsfw", "horny",
        "नंगी", "चूत", "लंड", "रंडी", "सेक्सी")

    /** खुले पन्ने / वीडियो ऐप में दिखती लिखावट (शीर्षक, कैप्शन) गंदी है? ([dirty] से कड़ा - आम ख़बर-शब्द नहीं रोकता) */
    fun dirtyPage(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val all = squash(text)
        if (all.isEmpty()) return false
        if (ANY_SQ.any { all.contains(it) }) return true
        val ws = words(text)
        if (ws.any { it in PAGE_WORDS } || mms(ws)) return true
        for (i in 0 until ws.size - 1) if (PAIRS.any { (a, b) -> ws[i] == a && ws[i + 1].startsWith(b) }) return true
        return false
    }

    /** वीडियो / सोशल ऐप - इनमें भी खुला वीडियो-नाम / कैप्शन देखो (ब्राउज़र के अलावा) */
    val VIDEO_APPS = setOf(
        "com.google.android.youtube", "org.telegram.messenger", "org.telegram.plus", "org.thunderdog.challegram", "in.mohalla.sharechat",
        "in.mohalla.video", "com.eterno.shortvideos", "com.instagram.android", "com.facebook.katana", "com.facebook.lite",
        "com.mxtech.videoplayer.ad", "com.mxtech.videoplayer.pro", "com.snapchat.android", "com.twitter.android", "com.reddit.frontpage",
        "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.roposo.android", "com.chingari.android", "video.like",
    )

    private val LEET = mapOf('0' to 'o', '1' to 'i', '3' to 'e', '4' to 'a', '5' to 's', '@' to 'a', '$' to 's', '!' to 'i')

    /** अक्षर / अंक / देवनागरी की मात्रा-हलंत (Mn / Mc) / "+" रहें, बाकी (स्पेस, चिह्न, नुक़्ता-रहित कुछ नहीं) हटें */
    private fun keep(c: Char): Boolean {
        if (c.isLetterOrDigit() || c == '+') return true
        val t = Character.getType(c)
        return t == Character.NON_SPACING_MARK.toInt() || t == Character.COMBINING_SPACING_MARK.toInt()
    }

    /** छोटे अक्षर + leet (0->o 1->i 3->e 4->a 5->s @->a $->s) + बिना स्पेस / चिह्न: "P O R N", "p0rn", "x-videos" एक जैसे */
    fun squash(t: String): String = buildString {
        for (ch in t.lowercase()) { val c = LEET[ch] ?: ch; if (keep(c)) append(c) }
    }

    /** शब्दों में (स्पेस / चिह्न पर तोड़कर). अंक "18" वैसे ही ("18+" एक शब्द), बाकी leet बदले */
    fun words(t: String): List<String> = t.lowercase().split(SPLIT)
        .map { w -> buildString { for (ch in w) { val c = if (ch == '1' || ch == '8') ch else LEET[ch] ?: ch; if (keep(c)) append(c) } } }
        .filter { it.isNotEmpty() }

    private val SPLIT = Regex("[\\s,.;:/\\\\|_\\-?&=#\"'()\\[\\]{}<>]+")
    private val ANY_SQ by lazy { ANYWHERE.map { squash(it) } }

    /**
     * यह लिखावट (सर्च खाना / URL / पन्ने का नाम) गंदी है?
     * @param typing true = अभी लिखा जा रहा खाना -> [EARLY] (आख़िरी अधूरा शब्द भी) लागू
     */
    fun dirty(text: String?, typing: Boolean = false): Boolean {
        if (text.isNullOrBlank()) return false
        val all = squash(text)
        if (all.isEmpty()) return false
        if (ANY_SQ.any { all.contains(it) }) return true
        val ws = words(text)
        if (ws.any { it in WORDS } || mms(ws)) return true
        for (i in 0 until ws.size - 1) if (PAIRS.any { (a, b) -> ws[i] == a && ws[i + 1].startsWith(b) }) return true
        if (typing) {
            val last = ws.lastOrNull() ?: return false
            if (EARLY.any { (w, n) -> last.length >= n && w.startsWith(last) }) return true
        }
        return false
    }

    /** ब्राउज़र के पता खाने (url bar) की view-id - इनकी लिखावट = खुली साइट */
    val URL_BAR_IDS = listOf(
        "com.android.chrome:id/url_bar", "com.chrome.beta:id/url_bar", "com.chrome.dev:id/url_bar", "com.chrome.canary:id/url_bar",
        "com.brave.browser:id/url_bar", "com.microsoft.emmx:id/url_bar", "com.kiwibrowser.browser:id/url_bar",
        "com.vivaldi.browser:id/url_bar", "com.opera.browser:id/url_field", "com.opera.mini.native:id/url_field",
        "org.mozilla.firefox:id/mozac_browser_toolbar_url_view", "org.mozilla.focus:id/display_url",
        "com.sec.android.app.sbrowser:id/location_bar_edit_text", "com.mi.globalbrowser:id/url",
        "com.UCMobile.intl:id/titlebar_url", "com.duckduckgo.mobile.android:id/omnibarTextInput",
    )

    /** ये ब्राउज़र (पन्ना बदलने पर "लिखावट बदली" event भी देखते हैं) */
    fun browser(pkg: String?): Boolean = pkg != null && (URL_BAR_IDS.any { it.startsWith("$pkg:") } || pkg in MORE_BROWSERS ||
        pkg.contains("browser") || pkg.contains("chrome") || pkg.contains("firefox") || pkg.contains("mozilla") || pkg.contains("opera"))

    /** मालिक: "कोई सा भी क्रोम" - Google ऐप की सर्च, Edge, UC, Via, Ecosia, DuckDuckGo वगैरह भी */
    val MORE_BROWSERS = setOf(
        "com.google.android.googlequicksearchbox", "com.microsoft.emmx", "com.UCMobile.intl", "com.uc.browser.en", "mark.via.gp",
        "mark.via", "com.ecosia.android", "com.duckduckgo.mobile.android", "com.yandex.browser", "com.cloudmosa.puffinFree",
        "com.android.htmlviewer", "com.google.android.webview", "com.microsoft.bing", "org.torproject.torbrowser", "com.qwant.liberty",
        "com.startpage.app", "com.aloha.browser", "com.tcl.browser", "com.transsion.phoenix", "com.jio.web", "com.vivo.browser",
    )

    // ------------------------------------------------------------------ ऐप किला: इंस्टॉल / अनइंस्टॉल
    /** Android का इंस्टॉल / अनइंस्टॉल वाला खाना इन्हीं ऐप का होता है */
    val INSTALLERS = setOf(
        "com.android.packageinstaller", "com.google.android.packageinstaller", "com.samsung.android.packageinstaller",
        "com.miui.packageinstaller", "com.oplus.appdetail", "com.coloros.packageinstaller", "com.vivo.packageinstaller",
    )
    /** ऐप स्टोर: यहाँ सिर्फ़ DK का "Uninstall" दबाना = रोक ("Install" / "Update" / "Open" चलते रहें) */
    val STORES = setOf(
        "com.android.vending", "com.sec.android.app.samsungapps", "com.xiaomi.mipicks", "com.xiaomi.market", "com.heytap.market",
        "com.oppo.market", "com.vivo.appstore", "com.huawei.appmarket", "com.amazon.venezia",
    )
    /**
     * Device Owner पर कवच चालू = सिर्फ़ Safe Mode रोक (Safe Mode में DK की Accessibility बंद हो जाती है). अनइंस्टॉल सिर्फ़ DK का - setUninstallBlocked से.
     * 24 दिसंबर 2026 जड़: "no_install_apps" Android में हर इंस्टॉल के साथ हर **अपडेट** भी रोकता है (DK का अपना, Play Store वाले भी) - हटाया.
     */
    val OWNER_RULES = listOf("no_safe_boot")
    /** पुराने वर्शन के नियम (हर ऐप का अनइंस्टॉल / हर इंस्टॉल-अपडेट रोकते थे) - अब हमेशा साफ़ */
    val OWNER_OLD_RULES = listOf("no_uninstall_apps", "no_control_apps", "no_install_apps", "no_install_unknown_sources")
    /** सेटिंग्स / ऐप की जानकारी वाले ऐप */
    val SETTINGS = setOf("com.android.settings", "com.miui.securitycenter", "com.samsung.android.lool", "com.coloros.safecenter", "com.oplus.safecenter",
        // 22 दिसंबर 2026 (मालिक: "कवच चालू पर Accessibility बंद हो जा रही"): Samsung की Accessibility अलग ऐप में है, Settings की खोज भी
        "com.samsung.accessibility", "com.android.settings.intelligence", "com.oplus.accessibility", "com.vivo.settings")

    /** 22 दिसंबर 2026: सेटिंग / Accessibility वाला ऐप? (नाम-सूची + हर "*.settings" / "*accessibility*" पैकेज) */
    fun settingsPkg(pkg: String): Boolean = pkg in SETTINGS || pkg.endsWith(".settings") || pkg.contains("accessibility")

    private val INSTALL_WORDS = setOf("install", "इंस्टॉल", "इंस्टॉल करें", "इंस्टाल", "इंस्टॉल करे")
    private val UNINSTALL_WORDS = setOf("uninstall", "अनइंस्टॉल", "अनइंस्टॉल करें", "अनइंस्टाल", "uninstall app", "uninstall updates")

    private fun clean(label: String?) = label?.trim()?.lowercase()?.trimEnd('.', '…')

    /** दबाया गया बटन इंस्टॉल / अनइंस्टॉल का है? (पूरा बटन-नाम मिले - "Installed" / "Uninstall updates?" जैसी पंक्ति नहीं) */
    fun installButton(label: String?): Boolean { val l = clean(label) ?: return false; return l in INSTALL_WORDS || l in UNINSTALL_WORDS }

    /** दबाया गया बटन अनइंस्टॉल का है? */
    fun uninstallButton(label: String?): Boolean = clean(label)?.let { it in UNINSTALL_WORDS } ?: false

    private fun guarded(pkg: String) = pkg in STORES || pkg in SETTINGS || pkg in INSTALLERS || pkg.endsWith("launcher") || pkg.contains(".launcher")

    /** स्क्रीन पर DK का ही नाम है (पूरी पंक्ति = DK का नाम) - यानी जो ऐप हटाया जा रहा है वह DK है */
    fun onDk(screen: List<String>, dkLabel: String): Boolean {
        val l = dkLabel.trim().lowercase()
        if (l.isEmpty()) return false
        return screen.any {
            val t = it.trim().lowercase().replace(QUOTES, "")
            t == l || t == "uninstall $l" || t == "uninstall $l?" || t == "$l अनइंस्टॉल करें?" ||
                (t.contains(l) && UNINSTALL_WORDS.any { w -> t.contains(w) })
        }
    }
    private val QUOTES = Regex("[\"'“”‘’«»]")

    /** बटन के आस-पास का डिब्बा इससे ज़्यादा लिखावट वाला = पूरी स्क्रीन (होम / ऐप-सूची), डिब्बा नहीं */
    const val NEAR_MAX = 12
    /** बटन से कितने ऊपर तक चढ़ें */
    const val NEAR_UP = 5
    fun small(texts: List<String>) = texts.size <= NEAR_MAX

    /**
     * स्टोर / सेटिंग्स / इंस्टॉलर / लॉन्चर में दबाया = रोकें?
     * 24 दिसंबर 2026: "Install" / "Update" कभी नहीं रुकता (DK का अपडेट भी). अनइंस्टॉल = सिर्फ़ तब जब स्क्रीन DK की हो
     * ([screen] में DK का नाम) - बाकी ऐप अनइंस्टॉल हो सकें.
     */
    fun blockClick(pkg: String?, label: String?, screen: List<String> = emptyList(), dkLabel: String = ""): Boolean {
        if (pkg == null || !guarded(pkg) || !uninstallButton(label)) return false
        return onDk(screen, dkLabel)
    }

    /**
     * इंस्टॉलर का खाना खुला. 24 दिसंबर 2026: इंस्टॉल / अपडेट का खाना (DK का अपना अपडेट भी) कभी नहीं रुकता.
     * सिर्फ़ DK के अनइंस्टॉल का खाना रोको; दूसरे ऐप का अनइंस्टॉल चलने दें.
     * @return true = रोकें
     */
    fun blockInstaller(pkg: String?, texts: List<String>, dkLabel: String): Boolean {
        if (pkg == null || pkg !in INSTALLERS) return false
        val low = texts.map { it.lowercase() }
        val uninstall = low.any { t -> t.contains("uninstall") || t.contains("अनइंस्टॉल") }
        // अपडेट वाले खाने में कुछ फ़ोन "delete" / "हटाएँ" जैसा लिखते हैं - वह अनइंस्टॉल नहीं
        val update = low.any { it.contains("update") || it.contains("अपडेट") }
        val delete = !update && low.any { it.contains("delete") }
        if (!uninstall && !delete) return false
        val dk = low.any { it.trim() == dkLabel.lowercase() }
        return dk || onDk(texts, dkLabel)
    }

    /** सेटिंग्स में DK का ही पन्ना है और उसमें बंद / अनइंस्टॉल / डेटा मिटाने / Accessibility बंद करने का रास्ता है */
    private val DANGER = listOf(
        "force stop", "फ़ोर्स स्टॉप", "फोर्स स्टॉप", "बलपूर्वक रोकें", "ज़बरदस्ती रोकें", "uninstall", "अनइंस्टॉल", "clear storage", "clear data",
        "डेटा साफ़", "डेटा साफ", "स्टोरेज साफ़", "deactivate", "निष्क्रिय", "disable", "बंद करें", "अक्षम",
    )
    fun dkDanger(texts: List<String>, dkLabel: String): Boolean {
        val l = dkLabel.lowercase()
        val low = texts.map { it.trim().lowercase() }
        val onDk = low.any { it == l } || low.any { useDk(it, l) || offDk(it, l) }
        if (!onDk) return false
        if (low.any { it == "शॉर्टकट" || it == "shortcut" } && low.any { it == l }) return true
        if (low.any { useDk(it, l) || offDk(it, l) }) return true
        // 24 दिसंबर 2026: "Uninstall apps" / "Disable apps" / "ऐप्स अनइंस्टॉल करें" जैसी
        // ऐप-सूची की पंक्ति नहीं (उस सूची में DK AI भी दिखता था = दूसरे ऐप हटाने वाला पन्ना ही बंद हो जाता था)
        return low.any { t -> !t.contains("apps") && !t.contains("ऐप्स") && DANGER.any { t == it || t.startsWith("$it ") || t.startsWith("$it?") || t == "$it…" } }
    }

    /** DK की Accessibility वाले पन्ने का स्विच / शॉर्टकट (अंग्रेज़ी + हिंदी फ़ोन) */
    private fun useDk(t: String, l: String) = t == "use $l" || t.startsWith("use $l ") || t == "$l shortcut" || t == "$l शॉर्टकट" ||
        t.startsWith("$l का उपयोग") || t.startsWith("$l का इस्तेमाल") || t.startsWith("$l इस्तेमाल") || t.startsWith("$l का प्रयोग")

    /** 22 दिसंबर 2026 जड़: "DK AI को बंद करें?" / "Turn off DK AI?" जैसा डिब्बा - सिर्फ़ "Stop DK AI" शुरू वाला पकड़ा जाता था */
    private val OFF = listOf("stop", "turn off", "disable", "deactivate", "बंद", "रोक", "अक्षम", "निष्क्रिय", "uninstall", "अनइंस्टॉल")
    private fun offDk(t: String, l: String) = t != l && t.contains(l) && OFF.any { t.contains(it) }

    /** एक ही ऐप पर बार-बार event - इतनी देर में दोबारा कार्रवाई नहीं */
    const val ACT_GAP_MS = 1_500L
    /** ब्राउज़र के "लिखावट बदली" events की जाँच इतनी देर में एक बार (बैटरी) */
    const val SCAN_GAP_MS = 700L
    /** पूरे पन्ने की लिखावट पढ़ने का फ़ासला (भारी काम - कम बार) */
    const val PAGE_GAP_MS = 1_200L
}
