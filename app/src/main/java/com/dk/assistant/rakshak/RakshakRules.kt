package com.dk.assistant.rakshak

/**
 * 18 दिसंबर 2026 (मालिक): "Find My DK" - नाम **DK रक्षक**.
 * जिस फ़ोन में DK है उसमें मालिक अपना चालू सिम नंबर डालता है. कोई भी दूसरे फ़ोन से उस नंबर पर SMS में "HELP" लिखे =
 *  - उसी नंबर पर फ़ोन की अभी की लोकेशन (SMS हमेशा; इंटरनेट हो तो WhatsApp भी),
 *  - फ़ोन पूरी आवाज़ में सायरन बजाए और बीच-बीच में बोले "यह फ़ोन आपका नहीं है, लौटा दीजिए",
 *  - जब तक सीक्रेट PIN न डले: न बंद, न आवाज़ कम, स्क्रीन ऊपर,
 *  - हर [RakshakRules.INTERVALS] मिनट (मालिक चुने) पर फिर ताज़ा लोकेशन उसी नंबर पर.
 * कॉल करने वाला हिस्सा अभी नहीं (मालिक: "पहले देखेंगे").
 *
 * यह pure हिस्सा है (Android import नहीं) - JUnit से जाँचा जाता है.
 */
object RakshakRules {
    const val NAME = "DK रक्षक"
    const val NAME_EN = "DK Rakshak (Find My DK)"

    /** लोकेशन फिर भेजने के विकल्प (मिनट) - मालिक: "2, 3, 5 या 10 मिनट" */
    val INTERVALS = listOf(2, 3, 5, 10)
    const val DEFAULT_INTERVAL = 5

    fun interval(min: Int): Int = if (min in INTERVALS) min else DEFAULT_INTERVAL

    const val PIN_MIN = 4
    const val PIN_MAX = 8
    fun pinOk(pin: String): Boolean = pin.length in PIN_MIN..PIN_MAX && pin.all { it.isDigit() }

    /** एक ही नंबर से बार-बार HELP = हर बार लोकेशन तुरंत, पर इससे जल्दी नहीं (SMS का बिल / spam न बने) */
    const val SAME_SENDER_GAP_MS = 30_000L

    /** इतने अलग नंबरों तक लोकेशन (कोई सैकड़ों नंबर से HELP भेजकर बिल न बढ़ाए) */
    const val MAX_SENDERS = 5

    /** सायरन का एक दौर, फिर DK बोले */
    const val SIREN_MS = 6_000L
    /** आवाज़ कम की गई हो तो इतनी देर में फिर पूरी */
    const val VOLUME_CHECK_MS = 250L

    private val TRIGGERS = setOf("help", "हेल्प", "helps", "help!", "मदद")

    private fun words(t: String): List<String> =
        t.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N}\\s]"), " ").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

    /**
     * SMS "HELP" है? [code] खाली = सिर्फ़ "help" (मालिक जैसा चाहता है). [code] भरा = "help <code>" (किसी भी क्रम में) -
     * तब कोई अनजान "help" लिखकर लोकेशन नहीं ले सकता. "please help me" जैसा लंबा मैसेज नहीं गिनते (गलती से न बजे).
     */
    fun isTrigger(body: String, code: String = ""): Boolean {
        val w = words(body)
        if (w.isEmpty() || w.size > 3) return false
        if (w.none { it in TRIGGERS }) return false
        val c = code.trim().lowercase()
        if (c.isEmpty()) return w.size == 1
        val rest = w.filter { it !in TRIGGERS }
        return rest.size == 1 && rest[0] == c
    }

    /** Settings में दिखाने के लिए - क्या लिखकर SMS भेजना है */
    fun triggerText(code: String): String = code.trim().lowercase().let { if (it.isEmpty()) "HELP" else "HELP $it" }

    /** नंबर के सिर्फ़ अंक, भारत के लिए आख़िरी 10 (+91 / 0 हटे) - तुलना के लिए */
    fun norm(n: String): String {
        val d = n.filter { it.isDigit() }
        return if (d.length > 10) d.takeLast(10) else d
    }

    fun same(a: String, b: String): Boolean = norm(a).isNotEmpty() && norm(a) == norm(b)

    /** मालिक का डाला सिम नंबर ठीक है? (10-15 अंक) */
    fun simOk(n: String): Boolean = n.filter { it.isDigit() }.length in 10..15

    /** जवाब भेजने लायक नंबर? (छोटे कोड / कंपनी वाले "AX-HDFC" नहीं) */
    fun replyable(from: String): Boolean = from.any { it.isDigit() } && from.filter { it.isDigit() }.length >= 10 &&
        from.none { it.isLetter() }

    /** WhatsApp के लिए देश-कोड वाला नंबर (10 अंक = भारत 91) */
    fun waNumber(n: String): String {
        val d = n.filter { it.isDigit() }
        return when {
            d.length == 10 -> "91$d"
            d.length == 11 && d.startsWith("0") -> "91" + d.drop(1)
            else -> d
        }
    }

    fun mapsLink(lat: Double, lon: Double): String =
        "https://maps.google.com/?q=" + String.format(java.util.Locale.US, "%.6f,%.6f", lat, lon)

    /**
     * लोकेशन वाला मैसेज (SMS + WhatsApp). सामने वाला कोई भी भाषा पढ़े - छोटा Hinglish + English.
     * [n] 0 = पहला, 1.. = अपडेट. [accM] < 0 = पता नहीं.
     */
    fun message(lat: Double?, lon: Double?, accM: Float, gps: Boolean, battery: Int, time: String, n: Int): String = buildString {
        append("DK Rakshak: ")
        append(if (n == 0) "Phone yahan hai / Phone location" else "Location update #$n")
        append(": ")
        if (lat != null && lon != null) {
            append(mapsLink(lat, lon))
            if (accM >= 0f) append(" (±${accM.toInt().coerceAtLeast(1)} m, ${if (gps) "GPS" else "network"})")
        } else append("abhi location nahi mili, thodi der me phir bhejenge")
        if (battery in 0..100) append(" • Battery $battery%")
        if (time.isNotBlank()) append(" • $time")
    }

    /** PIN से बंद होने पर पूछने वालों को */
    const val STOPPED_MSG = "DK Rakshak: sahi PIN dala gaya - alarm aur location bhejna band."

    /** सायरन के बीच DK बोले. मालिक का नाम हो तो "यह फ़ोन <नाम> का है" */
    fun say(owner: String): String {
        val who = owner.trim()
        return (if (who.isNotEmpty()) "यह फ़ोन $who का है, आपका नहीं है। " else "यह फ़ोन आपका नहीं है। ") +
            "कृपया इसे रख दीजिए और इसके मालिक को लौटा दीजिए। इस फ़ोन की लोकेशन मालिक को भेजी जा रही है।"
    }

    /** इसी नंबर को अभी फिर लोकेशन भेजें? (पहले कभी नहीं भेजी / [SAME_SENDER_GAP_MS] से पहले नहीं) */
    fun replyNow(lastSentAt: Long, now: Long): Boolean = lastSentAt <= 0L || now - lastSentAt >= SAME_SENDER_GAP_MS

    /** अगला अपडेट कब ([intervalMin] मिनट) */
    fun nextAt(lastAt: Long, intervalMin: Int): Long = lastAt + interval(intervalMin) * 60_000L

    /** सूची में नया नंबर (पहले से हो = वही सूची; [MAX_SENDERS] से ज़्यादा = नया नहीं जुड़ता) */
    fun addSender(list: List<String>, from: String): List<String> {
        if (list.any { same(it, from) }) return list
        if (list.size >= MAX_SENDERS) return list
        return list + from.trim()
    }

    /** WhatsApp भी? इंटरनेट हो + WhatsApp चलाने के लिए Accessibility */
    fun whatsapp(netOn: Boolean, a11yOn: Boolean, waInstalled: Boolean): Boolean = netOn && a11yOn && waInstalled

    /** चालू करने के लिए क्या कमी है (खाली = सब ठीक) */
    fun missing(simOk: Boolean, pinSet: Boolean, smsIn: Boolean, smsOut: Boolean, location: Boolean): List<String> = buildList {
        if (!simOk) add("इस फ़ोन का चालू सिम नंबर")
        if (!pinSet) add("सीक्रेट PIN (4-8 अंक)")
        if (!smsIn) add("SMS पढ़ने की इजाज़त")
        if (!smsOut) add("SMS भेजने की इजाज़त")
        if (!location) add("लोकेशन की इजाज़त")
    }
}
