package com.dk.assistant

/**
 * 30 नवंबर 2026 (मालिक: "क्रोम पे जाओ, वेबसाइट खोलो और वहाँ वो काम करो - तो सिर्फ़ क्रोम/वेबसाइट खोल देता है, टैप नहीं करता.
 * प्ले स्टोर खोलो, X डाउनलोड करके इंस्टॉल करके ओपन कर दो. लॉग इन कर दो - जो माँग रहा है देखकर. कदम दर कदम, फटाफट"):
 *
 * जड़: [LocalRouter] "क्रोम में X वेबसाइट खोलो और डाउनलोड कर दो" को पूरा फ़ोन वाला काम मान लेता था (डाउनलोड वाला टुकड़ा
 * पिछले "खोलो" में जुड़ जाता / ऐप का नाम बन जाता) = वेबसाइट खुली और काम ख़त्म. अब: खोलने के बाद वाला असली काम
 * (डाउनलोड / इंस्टॉल / लॉग इन / टैप / फॉर्म भरना) बचा हो तो खोलना फ़ोन पर तुरंत, बाकी स्क्रीन वाला एजेंट उसी स्क्रीन से -
 * और एजेंट को साफ़ कदम ([hint]).
 *
 * Android import नहीं -> JVM test.
 */
object SiteWork {
    enum class Kind { DOWNLOAD, INSTALL, LOGIN, TAP, FORM, APK }

    private val DOWNLOAD = listOf("डाउनलोड", "डॉउनलोड", "download", "downlod", "dawnload", "सेव कर लो", "save कर")
    private val INSTALL = listOf("इंस्टॉल", "इंस्टाल", "इनस्टॉल", "इन्स्टॉल", "install", "instal", "इंस्टॉलेशन")
    private val LOGIN = listOf("लॉग इन", "लॉगिन", "लॉग-इन", "लोगिन", "लॉग इन", "login", "log in", "log-in", "sign in", "signin", "साइन इन", "साइन-इन",
        "sign up", "signup", "साइन अप", "रजिस्टर", "register", "अकाउंट बना", "account बना", "account bana")
    private val TAP = listOf("टैप", "tap", "क्लिक", "click", "दबा", "दबाओ", "दबा दो", "प्रेस", "press", "चुनो", "select", "सेलेक्ट")
    private val FORM = listOf("फॉर्म", "फ़ॉर्म", "form", "भर दो", "भरो", "भर के", "भरके", "fill", "सबमिट", "submit", "अप्लाई", "apply")

    /** खोलने वाले काम - इनके बाद बचा काम स्क्रीन वाले एजेंट को */
    val OPENERS = setOf("open_app", "browser_search", "web_search", "open_url", "app_search", "shop_search", "youtube_search")

    private fun has(t: String, w: List<String>) = w.any { t.contains(it) }

    /** 30 नवंबर 2026 (मालिक: "Chrome खोलो, X का APK डाउनलोड करो - ऑफ़िशियल वेबसाइट से, डाउनलोड हुआ या नहीं देखो, बताओ, इंस्टॉल करो") */
    private val APK = listOf("apk", "एपीके", "ए पी के", "ऐपीके", "एपिके", "a p k")
    fun apk(raw: String): Boolean = has(raw.lowercase(), APK)
    /** APK के साथ "इंस्टॉल" भी कहा? */
    fun apkInstall(raw: String): Boolean = apk(raw) && has(raw.lowercase(), INSTALL)

    /** pure: बात में खोलने के बाद कौन-कौन से असली काम हैं */
    fun kinds(raw: String): Set<Kind> {
        val t = raw.lowercase()
        val out = linkedSetOf<Kind>()
        // APK = वेबसाइट से फ़ाइल (प्ले स्टोर नहीं) - "APK डाउनलोड करके इंस्टॉल" भी प्ले स्टोर वाला INSTALL नहीं
        if (apk(t) && (has(t, DOWNLOAD) || has(t, INSTALL) || t.contains("चाहिए") || t.contains("दो"))) out += Kind.APK
        if (has(t, INSTALL) && Kind.APK !in out) out += Kind.INSTALL
        if (has(t, DOWNLOAD) && Kind.APK !in out) out += if (playStore(t) || has(t, listOf(" ऐप", " app", "एप "))) Kind.INSTALL else Kind.DOWNLOAD
        if (has(t, LOGIN)) out += Kind.LOGIN
        if (has(t, FORM)) out += Kind.FORM
        if (has(t, TAP)) out += Kind.TAP
        return out
    }

    fun more(raw: String): Boolean = kinds(raw).isNotEmpty()

    fun playStore(t: String): Boolean = has(t.lowercase(), listOf("प्ले स्टोर", "प्लेस्टोर", "play store", "playstore", "गूगल प्ले", "google play"))

    /**
     * pure: [LocalRouter.split] का नतीजा ठीक करो. फ़ोन पर सिर्फ़ खोलना हुआ (या कुछ नहीं) और बात में आगे का काम बचा = बाकी (rest) AI एजेंट को.
     * फ़ोन वाले काम ने ही डाउनलोड/लॉग इन जैसे शब्द निगल लिए (जैसे ऐप का नाम "X डाउनलोड करके") = वह गलत, पूरा AI को.
     */
    fun fix(sp: LocalRouter.Split, raw: String): LocalRouter.Split {
        // 30 नवंबर 2026: प्ले स्टोर से ऐप इंस्टॉल = पहले सीधे उसी ऐप का Play Store खोज-पेज ([playInstall]), फिर एजेंट वहीं से Install
        if (sp.local == null || typesOf(sp.local.action).let { it.isNotEmpty() && it.all { t -> t in OPENERS } })
            playInstall(raw)?.let { return LocalRouter.Split(it, raw) }
        val local = sp.local ?: return sp
        if (sp.rest != null) return sp
        val k = kinds(raw)
        if (k.isEmpty()) return sp
        val types = typesOf(local.action)
        if (types.isEmpty() || !types.all { it in OPENERS }) return sp       // टैप / स्क्रॉल जैसा काम फ़ोन पर ही हो गया = पूरा
        val words = local.action.toString().lowercase()
        if (has(words, DOWNLOAD + INSTALL + LOGIN + FORM)) return LocalRouter.Split(null, raw)
        return LocalRouter.Split(local, raw)
    }

    private fun typesOf(a: org.json.JSONObject): List<String> {
        val t = a.optString("type")
        if (t != "steps") return listOf(t)
        val arr = a.optJSONArray("steps") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("type") }
    }

    // ---------- 30 नवंबर 2026 (मालिक: "Play Store पे जाके ऐप इंस्टॉल कर दो - नहीं करती, जाके सर्च करके इंस्टॉल नहीं करती") ----------
    // जड़: पूरी बात स्क्रीन वाले एजेंट को जाती थी - वह Play Store खोलकर उसके (Compose वाले) खोज-बॉक्स में नाम लिखने में
    // अटकता / लिखा पर खोज नहीं दबी / बीच में "खुल गया" कहकर रुक जाता. अब: ऐप का नाम बात से निकालो और सीधे Play Store का
    // खोज-पेज (market://search) खोलो - टाइप करने की ज़रूरत ही नहीं; एजेंट उसी स्क्रीन से सही ऐप पर Install दबाता है.

    private val NOT_INSTALL = listOf("अनइंस्टॉल", "अन इंस्टॉल", "अनइंस्टाल", "uninstall", "un install", "हटा", "डिलीट", "delete", "remove",
        "है क्या", "हैं क्या", "है या नहीं", "हुआ क्या", "हुआ या नहीं", "कितने", "कौन सा", "कौन से", "कौनसे", "installed", "इंस्टॉल्ड")
    private val PS_PHRASES = listOf("गूगल प्ले स्टोर", "google play store", "प्ले स्टोर", "प्लेस्टोर", "play store", "playstore", "गूगल प्ले", "google play",
        "कर दो", "कर दे", "कर दीजिए", "कर दीजिये", "कर देना", "कर के", "करके", "kar do", "kar de", "kar ke", "karke", "जा के", "जा कर", "जाके", "जाकर",
        "ja ke", "jake", "ja kar", "jakar", "खोल के", "खोल कर", "खोलके", "खोलकर", "khol ke", "khol kar", "मेरे फोन में", "मेरे फ़ोन में", "फोन में", "फ़ोन में")
    private val PS_WORDS = setOf("डीके", "dk", "इंस्टॉल", "इंस्टाल", "इनस्टॉल", "इन्स्टॉल", "install", "instal", "इंस्टॉलेशन", "डाउनलोड", "डॉउनलोड", "download",
        "downlod", "करो", "कर", "करना", "karo", "kar", "karna", "दो", "दे", "do", "de", "जाओ", "जाइए", "jao", "खोलो", "kholo", "open", "ओपन", "सर्च", "search",
        "ढूंढो", "ढूँढो", "ढूंढ", "ढूँढ", "खोजो", "खोज", "के", "में", "मे", "पे", "पर", "से", "par", "pe", "se", "me", "mein", "को", "ko", "और", "aur", "and",
        "फिर", "then", "ऐप", "एप", "app", "apps", "application", "एप्लीकेशन", "एप्लिकेशन", "वाला", "वाली", "wala", "wali", "मेरे", "मेरा", "मेरी", "मुझे",
        "फोन", "फ़ोन", "phone", "मोबाइल", "mobile", "ज़रा", "जरा", "please", "प्लीज़", "प्लीज", "the", "on", "from", "in", "to", "go", "and", "it", "for",
        "है", "हैं", "लो", "ले", "इसे", "उसे", "एक", "चाहिए", "जल्दी", "अभी", "abhi", "बॉस", "सर", "जी", "ji", "plz", "pls", "na", "ना", "भी")

    /** pure: "प्ले स्टोर पे जाके इंस्टाग्राम इंस्टॉल कर दो" -> "इंस्टाग्राम"; नाम नहीं / सवाल / अनइंस्टॉल = null */
    fun installName(raw: String): String? {
        var t = " " + raw.lowercase().replace(Regex("[,.।!?\"'()]+"), " ") + " "
        if (has(t, NOT_INSTALL)) return null
        for (p in PS_PHRASES.sortedByDescending { it.length }) t = t.replace(" $p ", " ").replace(p, " ")
        val words = t.split(Regex("\\s+")).filter { it.isNotBlank() && it !in PS_WORDS }
        if (words.isEmpty() || words.size > 5) return null
        return words.joinToString(" ") { PS_LATIN[it] ?: it }.takeIf { it.length >= 2 }
    }

    /** हिंदी में बोले जाने वाले आम ऐप-नाम -> Play Store वाला नाम (खोज पक्की) */
    private val PS_LATIN = mapOf("इंस्टाग्राम" to "instagram", "इन्स्टाग्राम" to "instagram", "व्हाट्सएप" to "whatsapp", "व्हाट्सऐप" to "whatsapp",
        "वॉट्सऐप" to "whatsapp", "फेसबुक" to "facebook", "यूट्यूब" to "youtube", "फ्री" to "free", "फायर" to "fire", "फोनपे" to "phonepe",
        "फ़ोनपे" to "phonepe", "पेटीएम" to "paytm", "गूगल" to "google", "पे" to "pay", "स्नैपचैट" to "snapchat", "टेलीग्राम" to "telegram",
        "फ्लिपकार्ट" to "flipkart", "अमेज़न" to "amazon", "अमेजन" to "amazon", "मीशो" to "meesho", "लूडो" to "ludo", "किंग" to "king",
        "ट्रूकॉलर" to "truecaller", "ज़ोमैटो" to "zomato", "जोमैटो" to "zomato", "स्विगी" to "swiggy", "शेयरचैट" to "sharechat", "मोज" to "moj",
        "जोश" to "josh", "बिजनेस" to "business", "बिज़नेस" to "business", "चैटजीपीटी" to "chatgpt", "जेमिनी" to "gemini", "कैपकट" to "capcut",
        "पबजी" to "pubg", "बीजीएमआई" to "bgmi", "हॉटस्टार" to "hotstar", "नेटफ्लिक्स" to "netflix", "स्पॉटिफाई" to "spotify", "ओला" to "ola", "उबर" to "uber")

    /** pure: Play Store से इंस्टॉल वाली बात = उसी ऐप का Play Store खोज-पेज (बिना टाइप किए). नहीं = null */
    fun playInstall(raw: String): QuickCommands.Quick? {
        if (Kind.INSTALL !in kinds(raw)) return null
        val name = installName(raw) ?: return null
        val url = "market://search?q=" + java.net.URLEncoder.encode(name, "UTF-8") + "&c=apps"
        return QuickCommands.Quick(org.json.JSONObject().put("type", "open_url").put("url", url), "")
    }

    /**
     * 30 नवंबर 2026 (मालिक का log): आपने कहा "Play Store से X इंस्टॉल कर दो", पर Gemini Live ने phone_task में सिर्फ़
     * "Play Store open karo" (या "X APK इंस्टॉल कर दो") भेजा -> फ़ोन ने Play Store खोला और "हो गया" / APK वाली वेबसाइट. जड़ यही.
     * pure: आपकी अपनी बात में Play Store इंस्टॉल ([playInstall]) है और Gemini की बात में नहीं = आपकी बात ही काम. वरना Gemini वाली.
     */
    fun liveGoal(req: String, user: String): String {
        val u = user.trim().trimEnd('…')
        if (u.isBlank() || playInstall(req) != null) return req
        val mine = playInstall(u) ?: return req
        return if (mine.action.optString("url").isNotBlank()) u else req
    }

    /** pure: स्क्रीन वाले एजेंट के लिए साफ़ कदम (USER GOAL के साथ). कुछ न बचा हो = null */
    fun hint(raw: String): String? {
        val k = kinds(raw)
        if (k.isEmpty()) return null
        return buildString {
            append("SITE/APP WORK RULE (owner: do the whole job step by step, fast - opening the site/app is only the first step): ")
            append("after the app or website is open, keep going on the CURRENT screen until the user's goal is really done; never stop with done=true just because it opened. ")
            if (Kind.APK in k) append(apkSteps(apkInstall(raw)))
            if (Kind.DOWNLOAD in k) append("DOWNLOAD: find the download button/link for exactly what he named (scroll if needed), tap it, accept the browser's 'Download' / 'Download anyway' / 'Keep' prompt, and say done only when the screen shows the download started or finished. ")
            if (Kind.INSTALL in k) append("INSTALL: if the Play Store search results for the app are already open (DONE note), do NOT search again - tap 'Install' on the card of the right app (check name + developer; skip 'Ad'/'Sponsored' cards of other apps), or tap the app card first and then its green 'Install' button. Otherwise in Play Store search the app name, open the right app (check name + developer), tap 'Install' (if it says 'Open' it is already installed), wait - read the screen again until the button becomes 'Open' (use look / wait steps, it can take a minute), then tap 'Open' if he asked to open it. Never tap paid/buy buttons without his yes. Hindi Play Store labels: 'इंस्टॉल करें' = Install, 'खोलें' = Open, 'रद्द करें' = Cancel (still downloading). Keep looking at the screen after tapping Install until it really shows Open/खोलें, then say done with the app name. ")
            if (Kind.LOGIN in k) append("LOGIN: read what the login screen asks (email / phone / username / password / OTP / 'Continue with Google'). Prefer 'Continue with Google' / the phone's saved account if shown. Login id / password the owner himself said (OWNER'S OWN WORDS) = type exactly that; for anything you do not know (password, OTP, PIN) use ask to get it from the user - never guess, never invent. Type each field, tap the login/continue button, then check the screen. ")
            if (Kind.FORM in k) append("FORM: fill each field from what he said; ask for anything missing; submit only after his clear yes if it sends money or personal data. ")
            if (Kind.TAP in k) append("TAP: tap exactly the button/link he named on the opened page. ")
        }.trim()
    }

    /** APK: ऑफ़िशियल साइट -> डाउनलोड -> पक्का पूरा हुआ (सूचना से) -> बताओ -> (कहा हो तो) इंस्टॉल */
    fun apkSteps(install: Boolean): String = buildString {
        append("APK (file from a WEBSITE, not Play Store): ")
        append("1) if the browser is not on the app's site yet, use browser_search with '<app name> official website APK download'. ")
        append("2) open the OFFICIAL website of that app/company (its own domain, e.g. the brand's .com/.in site or its GitHub releases page) - not mirror sites like apkpure / uptodown / apkmirror unless he named them or the official site has no APK; if the official site only links to Play Store, tell him and offer Play Store. ")
        append("3) on the page find the 'Download APK' / 'Download for Android' / '.apk' button or link (scroll if needed, use look if the button is an image) and tap it - you CAN tap links and buttons on websites. ")
        append("4) accept the browser prompts: 'Download', 'Download anyway' / 'Keep' (file may be harmful warning - he asked for it), choose the .apk file if a list is shown. ")
        append("5) then use {\"type\":\"download_status\",\"name\":\"<app name>\"} - it waits up to 2 minutes and tells if the download is still running, finished or failed. Repeat it while it says DOWNLOADING. ")
        append("Only when it says DOWNLOAD_DONE: tell him in say 'X का APK डाउनलोड हो गया'. If it cannot see downloads, open the browser menu (⋮) -> Downloads and read the screen. ")
        if (install) {
            append("6) INSTALL (he asked): use {\"type\":\"open_download\",\"name\":\"<app name>\"} (or tap 'Open' on the browser's download message / the file in Downloads). ")
            append("If Android says installing from this source is not allowed: tap 'Settings', but before switching ON 'Allow from this source' use ask once ('इंस्टॉल के लिए Chrome को अनुमति देनी होगी - दे दूँ?'), after his yes switch it on and press back. ")
            append("Tap 'Install' (and 'Update' if shown). A Play Protect warning ('unsafe app' / 'Install anyway') = tell him what it says and ask before 'Install anyway'. Wait (look again) until it shows 'App installed', then tell him; tap 'Open' only if he asked to open. ")
        } else append("Do not install unless he asks. ")
    }

    /** इंस्टॉल / डाउनलोड लंबा चलता है - DK लाइव पीछे इतना इंतज़ार करे */
    fun waitMs(raw: String): Long = if (kinds(raw).any { it == Kind.INSTALL || it == Kind.DOWNLOAD || it == Kind.LOGIN || it == Kind.APK } || YtBrief.request(raw) != null) 300_000L else 120_000L
}
