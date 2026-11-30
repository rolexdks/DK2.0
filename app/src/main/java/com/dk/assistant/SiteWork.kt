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
    enum class Kind { DOWNLOAD, INSTALL, LOGIN, TAP, FORM }

    private val DOWNLOAD = listOf("डाउनलोड", "डॉउनलोड", "download", "downlod", "dawnload", "सेव कर लो", "save कर")
    private val INSTALL = listOf("इंस्टॉल", "इंस्टाल", "इनस्टॉल", "इन्स्टॉल", "install", "instal", "इंस्टॉलेशन")
    private val LOGIN = listOf("लॉग इन", "लॉगिन", "लॉग-इन", "लोगिन", "लॉग इन", "login", "log in", "log-in", "sign in", "signin", "साइन इन", "साइन-इन",
        "sign up", "signup", "साइन अप", "रजिस्टर", "register", "अकाउंट बना", "account बना", "account bana")
    private val TAP = listOf("टैप", "tap", "क्लिक", "click", "दबा", "दबाओ", "दबा दो", "प्रेस", "press", "चुनो", "select", "सेलेक्ट")
    private val FORM = listOf("फॉर्म", "फ़ॉर्म", "form", "भर दो", "भरो", "भर के", "भरके", "fill", "सबमिट", "submit", "अप्लाई", "apply")

    /** खोलने वाले काम - इनके बाद बचा काम स्क्रीन वाले एजेंट को */
    val OPENERS = setOf("open_app", "browser_search", "web_search", "open_url", "app_search", "shop_search", "youtube_search")

    private fun has(t: String, w: List<String>) = w.any { t.contains(it) }

    /** pure: बात में खोलने के बाद कौन-कौन से असली काम हैं */
    fun kinds(raw: String): Set<Kind> {
        val t = raw.lowercase()
        val out = linkedSetOf<Kind>()
        if (has(t, INSTALL)) out += Kind.INSTALL
        if (has(t, DOWNLOAD)) out += if (playStore(t) || has(t, listOf(" ऐप", " app", "एप "))) Kind.INSTALL else Kind.DOWNLOAD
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

    /** pure: स्क्रीन वाले एजेंट के लिए साफ़ कदम (USER GOAL के साथ). कुछ न बचा हो = null */
    fun hint(raw: String): String? {
        val k = kinds(raw)
        if (k.isEmpty()) return null
        return buildString {
            append("SITE/APP WORK RULE (owner: do the whole job step by step, fast - opening the site/app is only the first step): ")
            append("after the app or website is open, keep going on the CURRENT screen until the user's goal is really done; never stop with done=true just because it opened. ")
            if (Kind.DOWNLOAD in k) append("DOWNLOAD: find the download button/link for exactly what he named (scroll if needed), tap it, accept the browser's 'Download' / 'Download anyway' / 'Keep' prompt, and say done only when the screen shows the download started or finished. ")
            if (Kind.INSTALL in k) append("INSTALL: in Play Store search the app name, open the right app (check name + developer), tap 'Install' (if it says 'Open' it is already installed), wait - read the screen again until the button becomes 'Open' (use look / wait steps, it can take a minute), then tap 'Open' if he asked to open it. Never tap paid/buy buttons without his yes. ")
            if (Kind.LOGIN in k) append("LOGIN: read what the login screen asks (email / phone / username / password / OTP / 'Continue with Google'). Prefer 'Continue with Google' / the phone's saved account if shown. For anything you do not know (password, OTP, PIN) use ask to get it from the user - never guess, never invent. Type each field, tap the login/continue button, then check the screen. ")
            if (Kind.FORM in k) append("FORM: fill each field from what he said; ask for anything missing; submit only after his clear yes if it sends money or personal data. ")
            if (Kind.TAP in k) append("TAP: tap exactly the button/link he named on the opened page. ")
        }.trim()
    }

    /** इंस्टॉल / डाउनलोड लंबा चलता है - DK लाइव पीछे इतना इंतज़ार करे */
    fun waitMs(raw: String): Long = if (kinds(raw).any { it == Kind.INSTALL || it == Kind.DOWNLOAD || it == Kind.LOGIN }) 300_000L else 120_000L
}
