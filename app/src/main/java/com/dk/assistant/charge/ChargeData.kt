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

    // ------------------------------------------------------------------ चार्जर (9 दिसंबर 2026, मालिक: "कितने वॉट का चार्जर लगा - असली")
    /** ACTION_BATTERY_CHANGED के छिपे extra - Android का अपना SystemUI इन्हीं से "तेज़ / धीमी चार्जिंग" तय करता है */
    const val X_MAX_CURRENT = "max_charging_current"   // µA (कुछ फ़ोन mA)
    const val X_MAX_VOLTAGE = "max_charging_voltage"   // µV (कुछ फ़ोन mV)
    /** SystemUI जैसा: फ़ोन वोल्टेज न बताए तो USB का 5 V */
    const val DEFAULT_CHARGER_V = 5.0

    /**
     * चार्जर की पावर (W) = फ़ोन और चार्जर ने आपस में जो तय की (max_charging_current × max_charging_voltage).
     * करंट न मिले / 0 = फ़ोन नहीं बताता = null (कोई अंदाज़ा नहीं). 0.5 W से कम या 300 W से ज़्यादा = गलत = null.
     */
    fun chargerWatts(maxCurrentRaw: Int?, maxVoltageRaw: Int?): Double? {
        val a = amps(maxCurrentRaw) ?: return null
        val v = volts(maxVoltageRaw) ?: DEFAULT_CHARGER_V
        val w = v * a
        return if (w in 0.5..300.0) w else null
    }

    /** "18 W" / "7.5 W" (पूरे जैसा दिखे तो दशमलव नहीं) */
    fun fmtCharger(w: Double?): String = when {
        w == null -> NA
        kotlin.math.abs(w - kotlin.math.round(w)) < 0.05 -> String.format(Locale.US, "%.0f W", w)
        else -> String.format(Locale.US, "%.1f W", w)
    }

    enum class Speed(val label: String) { SLOW("धीमी चार्जिंग"), NORMAL("सामान्य चार्जिंग"), FAST("फ़ास्ट चार्जिंग"), SUPER("सुपर फ़ास्ट चार्जिंग") }

    /** Android SystemUI की सीमा: 5 W से कम = धीमी, 7.5 W तक = सामान्य; उसके ऊपर फ़ास्ट; 20 W+ = सुपर फ़ास्ट */
    const val SLOW_BELOW_W = 5.0
    const val FAST_FROM_W = 7.5
    const val SUPER_FROM_W = 20.0

    /**
     * चार्जिंग की रफ़्तार - पहले चार्जर की पावर (असली तय हुई), वो न मिले तो अभी बैटरी में जा रही पावर (V × A).
     * दोनों न मिलें = null = स्क्रीन पर रफ़्तार नहीं दिखती (बनाकर नहीं).
     */
    fun speed(chargerW: Double?, liveW: Double?): Speed? {
        val w = chargerW ?: liveW ?: return null
        return when {
            w < SLOW_BELOW_W -> Speed.SLOW
            w < FAST_FROM_W -> Speed.NORMAL
            w < SUPER_FROM_W -> Speed.FAST
            else -> Speed.SUPER
        }
    }

    fun pct(level: Int, scale: Int): Int = if (level < 0 || scale <= 0) -1 else (level * 100 / scale).coerceIn(0, 100)
}
