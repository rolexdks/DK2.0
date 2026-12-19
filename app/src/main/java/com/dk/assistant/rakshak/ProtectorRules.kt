package com.dk.assistant.rakshak

/**
 * 18 दिसंबर 2026 (मालिक): **DK प्रोटेक्टर - Find My DK** (DK रक्षक का नया रूप). Pure नियम (Android import नहीं, JUnit से जाँच).
 *  - गुप्त कोड: "HELP DK <पिन>" (ट्रिगर शब्द मालिक बदल सकता है), रोकना: "STOP DK <पिन>". पिन 4-6 अंक.
 *  - पिन ग़लत / न हो = कुछ नहीं, कोई जवाब नहीं (हमलावर को पता ही न चले कि सुविधा चालू है).
 *  - एक भेजने वाले से 5 ग़लत कोशिश = 1 घंटे अनदेखा + मालिक को ख़बर.
 *  - भरोसेमंद नंबर (एक या ज़्यादा) - उन्हें भी लोकेशन, और फ़ोन लौटाने के लिए इन्हीं पर कॉल.
 *  - जवाब का संदेश मालिक बदल सकता है ([नाम] [नंबर] [लोकेशन]); लोकेशन कितनी पुरानी है, साथ में.
 *  - आवाज़ में सिर्फ़ विनम्र अपील, नंबर अंक-अंक करके. पुलिस / धमकी / डराने वाली बात कभी नहीं.
 */
object ProtectorRules {
    const val NAME = "DK प्रोटेक्टर"
    const val NAME_FULL = "DK प्रोटेक्टर - Find My DK"

    const val DEFAULT_TRIGGER = "HELP DK"
    const val DEFAULT_STOP = "STOP DK"

    const val PIN_MIN = 4
    const val PIN_MAX = 6
    fun pinOk(pin: String): Boolean = pin.length in PIN_MIN..PIN_MAX && pin.all { it in '0'..'9' }

    /** 1 मिनट में वही कोड फिर = दोबारा शुरू नहीं, सिर्फ़ ताज़ा लोकेशन */
    const val REPEAT_MS = 60_000L
    /** GPS से ताज़ा लोकेशन का इंतज़ार, फिर आख़िरी ज्ञात / नेटवर्क */
    const val GPS_WAIT_MS = 15_000L

    const val MAX_WRONG = 5
    const val BLOCK_MS = 60 * 60_000L
    /** ग़लत कोशिशें इतनी देर में गिनी जाती हैं */
    const val WRONG_WINDOW_MS = 60 * 60_000L

    /** लंबा मैसेज कोड नहीं (आम बातचीत में "help dk ..." गलती से न गिने) */
    private const val MAX_LEN = 40

    /** सिर्फ़ अक्षर + अंक, छोटे अक्षर, बीच की जगह/चिह्न हटे: "Help-DK  1234!" -> "helpdk1234" */
    fun compact(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }

    /** ट्रिगर / रोकने का शब्द सेव करने लायक? (2-20 अक्षर, कम से कम एक अक्षर, अंक नहीं - वरना पिन से मिल जाए) */
    fun phraseOk(p: String): Boolean {
        val t = p.trim()
        return t.length in 2..20 && t.any { it.isLetter() } && t.none { it.isDigit() }
    }

    fun phrase(p: String, def: String): String = p.trim().replace(Regex("\\s+"), " ").let { if (phraseOk(it)) it.uppercase() else def }

    sealed class Cmd {
        object None : Cmd()
        /** ट्रिगर शब्द + अंक आए (सही या ग़लत - Android हिस्सा जाँचेगा) */
        data class Help(val pin: String) : Cmd()
        data class Stop(val pin: String) : Cmd()
    }

    /**
     * मैसेज में कोड है? "HELP DK 1234" / "help dk1234" / "Help-DK 1234." = Help("1234").
     * सिर्फ़ "HELP DK" (पिन नहीं) या "help dk app kaise chalaun" = None (कुछ नहीं, जवाब नहीं).
     * ट्रिगर शब्द के बाद सिर्फ़ अंक (4-8) हों तभी गिना जाता है.
     */
    fun parse(body: String, trigger: String = DEFAULT_TRIGGER, stop: String = DEFAULT_STOP): Cmd {
        if (body.isBlank() || body.trim().length > MAX_LEN) return Cmd.None
        val b = compact(body)
        fun after(p: String): String? {
            val c = compact(p)
            if (c.isEmpty() || !b.startsWith(c)) return null
            val rest = b.removePrefix(c)
            return rest.takeIf { it.length in PIN_MIN..8 && it.all { ch -> ch in '0'..'9' } }
        }
        after(stop)?.let { return Cmd.Stop(it) }
        after(trigger)?.let { return Cmd.Help(it) }
        return Cmd.None
    }

    /**
     * 19 दिसंबर 2026 (मालिक: "HELP / HELP DK लिखता हूँ तो न लोकेशन आती है न फ़ोन बजता है"): जड़ - [parse] सिर्फ़ "कोड + पिन"
     * मानता था, अकेला कोड = [Cmd.None] = चुप. अब मालिक चाहे ([allowed], Settings में, शुरू में चालू) तो पूरा मैसेज सिर्फ़ गुप्त कोड
     * (DK में लिखा ट्रिगर, जैसे "HELP DK") = Help("") - पिन बिना. लंबी बातचीत में आया कोड नहीं गिनता; रोकना हमेशा पिन से.
     */
    fun codeOnly(cmd: Cmd, body: String, trigger: String, allowed: Boolean): Cmd {
        if (cmd !is Cmd.None || !allowed || body.isBlank() || body.trim().length > MAX_LEN) return cmd
        val t = compact(trigger)
        return if (t.length >= 2 && compact(body) == t) Cmd.Help("") else cmd
    }

    /**
     * 19 दिसंबर 2026 (मालिक, सुधार 2): "पिन याद न हो तो - जिस नंबर से HELP DK भेजा था, उसी नंबर से सिर्फ़ STOP DK = बंद".
     * जड़ - [parse] STOP को सिर्फ़ पिन के साथ मानता था, अकेला "STOP DK" = [Cmd.None] = चुप. अब: [fromHelper] (इसी भेजने वाले
     * ने सही HELP भेजा था) और पूरा मैसेज सिर्फ़ रोकने का शब्द = Stop(""). कोई और नंबर = पहले जैसा (बिना पिन कुछ नहीं).
     */
    fun stopFromHelper(cmd: Cmd, body: String, stop: String, fromHelper: Boolean): Cmd {
        if (cmd !is Cmd.None || !fromHelper || body.isBlank() || body.trim().length > MAX_LEN) return cmd
        val s = compact(stop)
        return if (s.length >= 2 && compact(body) == s) Cmd.Stop("") else cmd
    }

    /** पिन बिना STOP (सिर्फ़ HELP भेजने वाले नंबर से) */
    fun helperStop(cmd: Cmd): Boolean = cmd is Cmd.Stop && cmd.pin.isEmpty()

    /**
     * 19 दिसंबर 2026 (मालिक: "कोई भी अनजान नंबर से कोड भेजे, उसी नंबर पर जाना चाहिए"): जड़ - भेजने वालों की सूची में भरोसेमंद
     * नंबर भी गिने जाते थे ([RakshakRules.MAX_SENDERS] = 5). 4-5 भरोसेमंद नंबर हों तो नए अनजान नंबर की जगह ही नहीं बचती थी =
     * उसे कोई जवाब नहीं. अब सीमा सिर्फ़ अनजान भेजने वालों पर; भरोसेमंद नंबर अलग.
     */
    fun withSender(list: List<String>, from: String, trusted: List<String>): List<String> {
        if (from.isBlank() || list.any { RakshakRules.sameId(it, from) }) return list
        val strangers = list.count { s -> trusted.none { RakshakRules.sameId(it, s) } }
        return if (strangers >= RakshakRules.MAX_SENDERS) list else list + from.trim()
    }

    fun withTrusted(list: List<String>, trusted: List<String>, own: String): List<String> {
        var l = list
        trusted.forEach { t -> if (!RakshakRules.same(t, own) && l.none { RakshakRules.sameId(it, t) }) l = l + t }
        return l
    }

    // ------------------------------------------------------------------ काली स्क्रीन का पिन-खाना

    /**
     * 19 दिसंबर 2026 (मालिक: "छोटा प्रीमियम खाना - सीक्रेट पिन, चार खाने; सही पिन पर ही खुलें का बटन; 3 बार ग़लत = 10 / 20 मिनट
     * पिन का खाना ही नहीं"). [wrong] = इस दौर की ग़लत कोशिशें, [round] = कितनी बार रोका जा चुका, [until] = कब तक रोका.
     */
    data class ScreenLock(val wrong: Int = 0, val round: Int = 0, val until: Long = 0L)

    const val SCREEN_MAX_WRONG = 3
    const val SCREEN_LOCK_1_MS = 10 * 60_000L
    const val SCREEN_LOCK_2_MS = 20 * 60_000L

    /** पहली रोक 10 मिनट, उसके बाद हर रोक 20 मिनट */
    fun screenLockMs(round: Int): Long = if (round <= 1) SCREEN_LOCK_1_MS else SCREEN_LOCK_2_MS

    fun screenLocked(s: ScreenLock, now: Long): Boolean = s.until > now

    /** ग़लत पिन: [SCREEN_MAX_WRONG] बार = रोक (पिन का खाना छिपे) */
    fun screenWrong(s: ScreenLock, now: Long): ScreenLock {
        if (screenLocked(s, now)) return s
        val n = s.wrong + 1
        if (n < SCREEN_MAX_WRONG) return s.copy(wrong = n)
        val r = s.round + 1
        return ScreenLock(0, r, now + screenLockMs(r))
    }

    /** "09:59" - रोक कितनी बची */
    fun screenLeft(s: ScreenLock, now: Long): String {
        val sec = ((s.until - now).coerceAtLeast(0L) + 999L) / 1000L
        return String.format(java.util.Locale.US, "%02d:%02d", sec / 60, sec % 60)
    }

    /** कितने खाने: पिन की लंबाई पता हो तो उतने, नहीं तो 4 */
    fun cells(pinLen: Int): Int = if (pinLen in RakshakRules.PIN_MIN..RakshakRules.PIN_MAX) pinLen else 4

    /** इतने अंक हो गए - अब ग़लत गिनो? लंबाई पता = पूरे खाने भरे; पता नहीं = सबसे लंबा पिन भर गया */
    fun judgeNow(typed: Int, pinLen: Int): Boolean =
        if (pinLen in RakshakRules.PIN_MIN..RakshakRules.PIN_MAX) typed >= pinLen else typed >= RakshakRules.PIN_MAX

    // ------------------------------------------------------------------ सायरन कितनी देर

    /**
     * 19 दिसंबर 2026 (मालिक: "फ़ोन हमेशा नहीं बजेगा, बैटरी ख़त्म हो जाएगी - पहली लोकेशन पर ~5 मिनट बजे, फिर चुप; उधर से फिर
     * HELP DK आए तो फिर 5 मिनट; फ़ोन फिर भी नहीं खुलेगा जब तक सीक्रेट पिन / STOP न आए"). लोकेशन हर N मिनट पहले जैसी.
     */
    const val RING_MS = 5 * 60_000L

    /** हर सही HELP पर बजना अब से [RING_MS] तक */
    fun ringUntil(now: Long): Long = now + RING_MS

    fun ringing(now: Long, until: Long): Boolean = now < until

    // ------------------------------------------------------------------ अपना नंबर-पैड (ओवरले पर कीबोर्ड नीचे दब जाता है)

    const val KEY_DEL = "⌫"
    val KEYS = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", KEY_DEL)

    /** नंबर-पैड का बटन दबा: अंक = जुड़े ([max] तक), ⌫ = आख़िरी हटे, खाली = कुछ नहीं */
    fun press(typed: String, key: String, max: Int): String = when {
        key == KEY_DEL -> typed.dropLast(1)
        key.length == 1 && key[0] in '0'..'9' && typed.length < max -> typed + key
        else -> typed
    }

    // ------------------------------------------------------------------ कॉल के समय

    /** फ़ोन की कॉल वाली स्क्रीन (आती कॉल उठाना / बात करना) */
    fun isCallUi(pkg: String): Boolean {
        val p = pkg.lowercase()
        return p.contains("incallui") || p.contains("dialer") || p.contains("telecom") || p == "com.android.phone" ||
            p.contains("incall") || p.contains("callui")
    }

    /**
     * 19 दिसंबर 2026 (मालिक: "कॉल आए तो सिर्फ़ उठा सके, बात कर सके; कॉल की स्क्रीन से हटते ही फिर लॉक + काली स्क्रीन"):
     * कॉल चलते हुए अभी काली स्क्रीन ऊपर लानी है? घंटी बज रही (mode 1) = नहीं (उठाने दो). कॉल की स्क्रीन / DK खुद / पता नहीं = नहीं.
     * बाकी कोई भी ऐप / होम / लॉक स्क्रीन = हाँ (कॉल चलती रहती है, बस फ़ोन इस्तेमाल नहीं हो सकता).
     */
    fun coverDuringCall(mode: Int, fg: String, own: String): Boolean {
        if (mode == 1 || fg.isBlank() || fg == own) return false
        return !isCallUi(fg)
    }

    /** कॉल अभी ख़त्म हुई = तुरंत फिर लॉक + काली स्क्रीन (सायरन के अगले दौर का इंतज़ार नहीं) */
    fun callEnded(wasInCall: Boolean, inCall: Boolean): Boolean = wasInCall && !inCall

    /** पिन जाँचना है? (सिर्फ़ कोड वाला HELP = नहीं; STOP हमेशा) */
    fun pinNeeded(cmd: Cmd): Boolean = !(cmd is Cmd.Help && cmd.pin.isEmpty())

    /** Settings में दिखाने के लिए (पिन कभी नहीं छपता) */
    fun example(trigger: String): String = "$trigger <पिन>"

    // ------------------------------------------------------------------ ग़लत कोशिशें

    data class Strikes(val count: Int = 0, val firstAt: Long = 0L, val blockedUntil: Long = 0L)

    fun blocked(s: Strikes, now: Long): Boolean = s.blockedUntil > now

    /** ग़लत पिन. @return नई गिनती + अभी रोका गया? (तभी मालिक को एक बार ख़बर) */
    fun wrong(s: Strikes, now: Long): Pair<Strikes, Boolean> {
        if (blocked(s, now)) return s to false
        val fresh = s.count == 0 || now - s.firstAt > WRONG_WINDOW_MS
        val n = if (fresh) 1 else s.count + 1
        val first = if (fresh) now else s.firstAt
        return if (n >= MAX_WRONG) Strikes(0, 0L, now + BLOCK_MS) to true else Strikes(n, first, 0L) to false
    }

    /** भेजने वाले का छिपा नाम (लॉग / मालिक की ख़बर में आख़िरी 4 अंक) */
    fun mask(id: String): String {
        val d = id.filter { it.isDigit() }
        return when {
            d.length >= 6 -> "xxxxxx" + d.takeLast(4)
            id.contains(":") -> id.substringAfter(":").take(20)
            else -> id.take(20)
        }
    }

    fun blockedNote(who: String): String =
        "DK Protector: ${mask(who)} se $MAX_WRONG baar galat code aaya - 1 ghante ke liye andekha kiya. Aapka phone surakshit hai."

    // ------------------------------------------------------------------ भरोसेमंद नंबर

    const val MAX_TRUSTED = 5

    fun trustedOk(n: String): Boolean = n.filter { it.isDigit() }.length in 10..15

    /** "98..., +91 97...; 96..." -> साफ़ सूची (दोहराव / ग़लत हटे, ज़्यादा से ज़्यादा [MAX_TRUSTED]) */
    fun parseTrusted(s: String): List<String> {
        val out = ArrayList<String>()
        s.split(',', ';', '\n').map { it.trim() }.filter { trustedOk(it) }.forEach { n ->
            if (out.none { RakshakRules.same(it, n) } && out.size < MAX_TRUSTED) out.add(n.filter { c -> c.isDigit() || c == '+' })
        }
        return out
    }

    // ------------------------------------------------------------------ लोकेशन + संदेश

    /** लोकेशन कितनी पुरानी: "अभी की" / "3 मिनट पुरानी" / "2 घंटे पुरानी" / "1 दिन पुरानी" */
    fun age(ms: Long): String {
        val m = (ms.coerceAtLeast(0L) / 60_000L)
        return when {
            m < 1 -> "अभी की"
            m < 60 -> "$m मिनट पुरानी"
            m < 48 * 60 -> "${m / 60} घंटे पुरानी"
            else -> "${m / (24 * 60)} दिन पुरानी"
        }
    }

    const val T_NAME = "[नाम]"
    const val T_NUMBER = "[नंबर]"
    const val T_LOC = "[लोकेशन]"
    const val DEFAULT_TEMPLATE = "यह फ़ोन $T_NAME का है। कृपया इसे लौटा दीजिए। संपर्क: $T_NUMBER। फ़ोन की लोकेशन: $T_LOC"

    fun templateOk(t: String): Boolean = t.trim().length in 10..300

    /**
     * जवाब का संदेश. [link] null = लोकेशन नहीं मिली. [where] = "(3 मिनट पुरानी, GPS ±8 m)".
     * मालिक के संदेश में [लोकेशन] न हो तो भी आख़िर में लोकेशन जुड़ती है.
     */
    fun reply(template: String, owner: String, trusted: List<String>, link: String?, where: String, battery: Int = -1): String {
        val t = if (templateOk(template)) template.trim() else DEFAULT_TEMPLATE
        val name = owner.trim().ifEmpty { "इसके मालिक" }
        val num = trusted.joinToString(", ").ifEmpty { "इसी फ़ोन पर दिखे नंबर" }
        val loc = if (link != null) (link + if (where.isNotBlank()) " $where" else "") else "अभी लोकेशन नहीं मिली, थोड़ी देर में फिर भेजेंगे"
        var s = t.replace(T_NAME, name).replace(T_NUMBER, num)
        s = if (s.contains(T_LOC)) s.replace(T_LOC, loc) else "$s ${if (link != null) "लोकेशन: " else ""}$loc"
        if (battery in 0..100) s += " • बैटरी $battery%"
        return s
    }

    /** "(3 मिनट पुरानी, GPS ±8 m)" */
    fun where(ageMs: Long, gps: Boolean, accM: Float): String =
        "(" + age(ageMs) + ", " + (if (gps) "GPS" else "नेटवर्क") + (if (accM in 0f..9_000f) " ±${accM.toInt().coerceAtLeast(1)} m" else "") + ")"

    // ------------------------------------------------------------------ आवाज़

    private val DIGIT_HI = listOf("शून्य", "एक", "दो", "तीन", "चार", "पाँच", "छह", "सात", "आठ", "नौ")

    /** नंबर अंक-अंक करके, साफ़: "98 76" -> "नौ, आठ, सात, छह" (+91 / 0 हटे - आख़िरी 10) */
    fun digits(n: String): String = RakshakRules.norm(n).map { DIGIT_HI[it - '0'] }.joinToString(", ")

    /** कभी न बोलें (डराना / धमकी) - [say] इनसे बचा है, test जाँचता है */
    val NEVER_SAY = listOf("पुलिस", "police", "जेल", "केस", "FIR", "धमकी", "सज़ा", "पकड़")

    /** सायरन के बीच की विनम्र अपील (मालिक के शब्द) */
    fun say(trusted: List<String>): String {
        val num = trusted.firstOrNull()?.let { digits(it) }.orEmpty()
        return "यह फ़ोन आपका नहीं है। जिसका फ़ोन है उसे लौटा दीजिए। " +
            (if (num.isNotEmpty()) "कृपया $num पर कॉल कीजिए और यह फ़ोन लौटा दीजिए, धन्यवाद।" else "कृपया यह फ़ोन लौटा दीजिए, धन्यवाद।")
    }

    /** काली स्क्रीन: इतनी देर दबाए रखो = पिन का खाना; खुला खाना इतनी देर बाद फिर काला */
    const val HOLD_MS = 3_000L
    const val PANEL_MS = 30_000L

    /** स्क्रीन पर बड़ा संदेश */
    fun screen(owner: String, trusted: List<String>): String {
        val who = owner.trim()
        return (if (who.isNotEmpty()) "यह फ़ोन $who का है। " else "") + "जिसका फ़ोन है उसे लौटा दीजिए।" +
            (trusted.firstOrNull()?.let { " कृपया $it पर कॉल कीजिए और यह फ़ोन लौटा दीजिए, धन्यवाद।" } ?: " धन्यवाद।")
    }

    // ------------------------------------------------------------------ माध्यम (SMS / WhatsApp / मैसेंजर)

    /** मैसेंजर ऐप जिनके notification से कोड सुना जाता है और "जवाब दें" से जवाब जाता है */
    val CHAT_PKGS = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram",
        "com.facebook.orca", "com.facebook.mlite", "com.instagram.android", "org.thoughtcrime.securesms", "com.snapchat.android",
        "jp.naver.line.android", "com.viber.voip", "com.imo.android.imoim", "com.discord", "com.microsoft.teams", "com.google.android.apps.dynamite",
    )
    /** SMS वाले ऐप - इनका मैसेज SMS रिसीवर भी सुनता है; जवाब सीधे SMS से (notification से नहीं) */
    val SMS_PKGS = setOf("com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms", "com.android.messaging",
        "com.oneplus.mms", "com.miui.mms", "com.xiaomi.mms")

    fun isChat(pkg: String): Boolean = pkg in CHAT_PKGS
    fun isSmsApp(pkg: String): Boolean = pkg in SMS_PKGS

    enum class Via { SMS, WHATSAPP, MESSENGER }

    fun via(pkg: String): Via = when {
        RakshakRules.isWa(pkg) -> Via.WHATSAPP
        isChat(pkg) -> Via.MESSENGER
        else -> Via.SMS
    }

    fun viaLabel(v: Via): String = when (v) { Via.SMS -> "SMS"; Via.WHATSAPP -> "WhatsApp"; Via.MESSENGER -> "मैसेंजर" }

    /** मैसेंजर (WhatsApp नहीं) से आया, नंबर पता नहीं - सूची में "im:<नाम>" (सिर्फ़ notification से जवाब) */
    const val IM_ONLY = "im:"
    fun imId(number: String, title: String): String = if (number.isNotBlank()) number else IM_ONLY + title.trim().take(40)

    /** सिर्फ़ notification से जवाब जा सकता है (नंबर पता नहीं) */
    fun notifOnly(id: String): Boolean = RakshakRules.waOnly(id) || id.startsWith(IM_ONLY)

    // ------------------------------------------------------------------ सेटअप

    /** चालू करने से पहले क्या कमी है (खाली = सब ठीक) */
    fun missing(trusted: Boolean, pinSet: Boolean, smsIn: Boolean, smsOut: Boolean, location: Boolean): List<String> = buildList {
        if (!trusted) add("कम से कम एक भरोसेमंद नंबर")
        if (!pinSet) add("गुप्त पिन (4-6 अंक)")
        if (!smsIn) add("SMS पढ़ने की इजाज़त")
        if (!smsOut) add("SMS भेजने की इजाज़त")
        if (!location) add("लोकेशन की इजाज़त")
    }

    /** ज़रूरी पर वैकल्पिक (चालू हो सकता है, पर पूरा काम नहीं) - सेटअप में एक बार दिखे */
    fun advice(bgLocation: Boolean, notif: Boolean, a11y: Boolean, battery: Boolean, fullScreen: Boolean, dnd: Boolean): List<String> = buildList {
        if (!bgLocation) add("हर समय की लोकेशन")
        if (!notif) add("Notification access (WhatsApp/मैसेंजर)")
        if (!a11y) add("Accessibility (चेतावनी ऊपर लाना + पावर मेनू)")
        if (!battery) add("बैटरी की रोक हटाना")
        if (!fullScreen) add("पूरी स्क्रीन का notification")
        if (!dnd) add("DND पार करना (साइलेंट में सायरन)")
    }
}
