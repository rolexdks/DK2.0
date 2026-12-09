package com.dk.assistant.charge

import java.util.Locale

/**
 * 9 दिसंबर 2026: DK चार्जिंग एनिमेशन - बैटरी के असली आँकड़े (सिर्फ़ शुद्ध हिसाब, Android पर निर्भर नहीं = JUnit से जाँच).
 *
 * ईमानदारी का नियम: ये सब **बैटरी की तरफ़** के माप हैं (BatteryManager), चार्जर के इनपुट के नहीं.
 * जो मान फ़ोन न दे या भरोसे लायक न हो = null = स्क्रीन पर "N/A". कोई मान बनाया / अंदाज़े से भरा नहीं जाता.
 */
object ChargeData {
    const val NA = "N/A"

    /**
     * EXTRA_VOLTAGE आम तौर पर मिलीवोल्ट (4350 = 4.35 V) होता है. कुछ फ़ोन वोल्ट (4) या माइक्रोवोल्ट (4350000) देते हैं.
     * बैटरी का वोल्टेज 2.5 V से 20 V के बाहर = गलत रीडिंग = null.
     */
    fun volts(raw: Int?): Double? {
        if (raw == null || raw <= 0 || raw == Int.MIN_VALUE) return null
        val v = when {
            raw <= 20 -> raw.toDouble()
            raw in 1_000..20_000 -> raw / 1_000.0
            raw >= 1_000_000 -> raw / 1_000_000.0
            else -> return null
        }
        return if (v in 2.5..20.0) v else null
    }

    /**
     * BATTERY_PROPERTY_CURRENT_NOW नियम से माइक्रोएम्पियर (µA) है; कुछ कंपनियाँ मिलीएम्पियर (mA) देती हैं.
     * |मान| 10000 से कम = mA मानो, वरना µA. 0 / Int.MIN_VALUE = फ़ोन नहीं बताता = null. 15 A से ज़्यादा = गलत = null.
     * चिह्न (+/-) कंपनी के हिसाब से उल्टा होता है, इसलिए सिर्फ़ मात्रा (magnitude) दिखाते हैं.
     */
    fun amps(raw: Int?): Double? {
        if (raw == null || raw == 0 || raw == Int.MIN_VALUE || raw == Int.MAX_VALUE) return null
        val m = kotlin.math.abs(raw.toLong())
        val a = if (m < 10_000) m / 1_000.0 else m / 1_000_000.0
        return if (a > 0.0 && a <= 15.0) a else null
    }

    /** पावर (W) = वोल्टेज × करंट. दोनों में से एक भी न हो = null (कोई अंदाज़ा नहीं) */
    fun watts(v: Double?, a: Double?): Double? = if (v == null || a == null) null else v * a

    fun fmtW(w: Double?) = if (w == null) NA else String.format(Locale.US, "%.1f W", w)
    fun fmtA(a: Double?) = if (a == null) NA else String.format(Locale.US, "%.2f A", a)
    fun fmtV(v: Double?) = if (v == null) NA else String.format(Locale.US, "%.2f V", v)

    /** EXTRA_TEMPERATURE दसवें डिग्री में (312 = 31.2 °C). -40..100 के बाहर = null */
    fun celsius(raw: Int?): Double? {
        if (raw == null || raw == Int.MIN_VALUE) return null
        val c = raw / 10.0
        return if (c in -40.0..100.0) c else null
    }

    fun fmtC(c: Double?) = if (c == null) NA else String.format(Locale.US, "%.1f°C", c)

    /** BatteryManager.BATTERY_HEALTH_* (2 = अच्छी ...) */
    fun health(code: Int): String = when (code) {
        2 -> "अच्छी"
        3 -> "ज़्यादा गर्म"
        4 -> "खराब"
        5 -> "ज़्यादा वोल्टेज"
        6 -> "गड़बड़ी"
        7 -> "ठंडी"
        else -> NA
    }

    /** BatteryManager.BATTERY_PLUGGED_*: 1 = AC, 2 = USB, 4 = वायरलेस, 8 = डॉक */
    fun plug(code: Int): String = when (code) {
        1 -> "AC"
        2 -> "USB"
        4 -> "Wireless"
        8 -> "Dock"
        else -> ""
    }

    /** BatteryManager.BATTERY_STATUS_*: 2 = चार्ज हो रहा, 5 = पूरा */
    fun status(code: Int, pct: Int, plugged: Boolean): String = when {
        code == 5 || (plugged && pct >= 100) -> "पूरा चार्ज"
        code == 2 -> "चार्ज हो रहा है"
        plugged -> "चार्जर लगा है (चार्ज रुका)"
        else -> "चार्जर नहीं लगा"
    }

    fun pct(level: Int, scale: Int): Int = if (level < 0 || scale <= 0) -1 else (level * 100 / scale).coerceIn(0, 100)
}
