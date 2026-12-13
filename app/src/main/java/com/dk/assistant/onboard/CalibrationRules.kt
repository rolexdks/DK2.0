package com.dk.assistant.onboard

import java.util.Locale
import kotlin.math.roundToInt

/**
 * 13 दिसंबर 2026 (मालिक, "ANDROID PHONE INTRO & SELF-CALIBRATION FLOW"): पहली बार फ़ोन में जागना - DK फ़ोन को "अपना घर" बनाती है.
 * 7 कदम: जागना -> फ़ोन की जाँच (RAM / स्टोरेज / बैटरी / मॉडल) -> हाथ (ऐप्स + Accessibility) -> आँखें (Downloads) ->
 * आवाज़ (वॉल्यूम 25% -> 80% -> पहले जैसा) -> रोशनी (धीमी -> तेज़ -> पहले जैसी) -> तैयार ([KEY] = true).
 * इजाज़तें एक साथ नहीं - कहानी के बीच एक-एक करके, हर बार "अभी नहीं" भी (कभी अटके नहीं).
 * DK लड़की है - उसकी लाइनें स्त्रीलिंग ("रही हूँ"). Pure (Android import नहीं) - JVM test.
 */
object CalibrationRules {
    /** SharedPreferences (Prefs) - true = कैलिब्रेशन हो चुका; Settings → "कैलिब्रेशन दोबारा" से फिर चलता है */
    const val KEY = "is_calibrated"

    const val STEPS = 7

    const val VOL_LOW = 0.25f
    const val VOL_HIGH = 0.80f

    /** स्क्रीन की रोशनी (0-255 सिस्टम पैमाना) - धीमी / तेज़ */
    const val BRIGHT_LOW = 20
    const val BRIGHT_HIGH = 255
    /** खिड़की वाली (बिना इजाज़त) रोशनी 0..1 */
    const val WIN_LOW = 0.08f
    const val WIN_HIGH = 1.0f

    // ------------------------------------------------------------------ DK की लाइनें (मालिक की, शब्दशः - DK स्त्रीलिंग)

    const val WAKE = "नमस्ते बॉस, मैं डीके हूँ। आज पहली बार इस फोन में जाग रही हूँ। ज़रा देख लूँ, मेरा नया घर कैसा है।"

    fun specsLine(ramGb: String, freeGb: String, battery: Int): String =
        "हम्म... $ramGb जीबी रैम, $freeGb जीबी स्टोरेज खाली है, और बैटरी $battery प्रतिशत पर है। सिस्टम बढ़िया है, अब ये फोन मेरे कंट्रोल में है।"

    fun appsLine(count: Int): String =
        "ये रहे तुम्हारे $count ऐप्स। व्हाट्सएप, यूट्यूब, कॉल—बस बोलो और मैं खोल दूँगी। बस मुझे अपने 'हाथ' यानी एक्सेसिबिलिटी की परमिशन दे दो।"

    const val APPS_READY = "हाथ पहले से तैयार हैं बॉस - एक्सेसिबिलिटी चालू है।"

    /** Downloads: [count] = -1 मतलब देख नहीं पाई (इजाज़त नहीं) */
    fun downloadsLine(count: Int): String = when {
        count < 0 -> "डाउनलोड्स देखने की इजाज़त नहीं मिली, कोई बात नहीं। जब कहो तब देख लूँगी।"
        count == 0 -> "अब मेरी आंखें तुम्हारे डाउनलोड्स देख रही हैं। यहाँ अभी एकदम साफ़-सफ़ाई है।"
        else -> "अब मेरी आंखें तुम्हारे डाउनलोड्स देख रही हैं। यहाँ काफी फाइल्स जमा हैं, जब कहो ऑर्गनाइज़ कर दूँगी।"
    }

    /** आवाज़ जाँच - तीन टुकड़े, बीच में वॉल्यूम बदलता है */
    val VOICE_PARTS = listOf("अब मेरी आवाज़ चेक करते हैं...", "थोड़ा धीरे...", "और थोड़ा तेज़।", "एकदम क्लियर है।")

    /** रोशनी जाँच - टुकड़े, बीच में रोशनी बदलती है */
    val LIGHT_PARTS = listOf("अब स्क्रीन की रोशनी...", "थोड़ी धीमी...", "और वापस तेज़।", "कैलिब्रेशन पूरा हुआ बॉस, अब ये फोन मेरा घर है!")

    // ------------------------------------------------------------------ हिसाब (pure)

    private const val GB = 1024.0 * 1024.0 * 1024.0

    /** RAM: फ़ोन बताता 7.6 GB = बोलने में "8" (कंपनी वाला नंबर) - पूरा GB ऊपर की ओर, कम से कम 1 */
    fun ramGb(totalBytes: Long): String {
        if (totalBytes <= 0) return "0"
        val g = totalBytes / GB
        return maxOf(1, kotlin.math.ceil(g - 0.15).toInt()).toString()
    }

    /** खाली स्टोरेज: 10 से कम = एक दशमलव ("3.4"), वरना पूरा ("57") */
    fun freeGb(bytes: Long): String {
        if (bytes <= 0) return "0"
        val g = bytes / GB
        return if (g < 10) String.format(Locale.US, "%.1f", g) else g.roundToInt().toString()
    }

    /** स्क्रीन पर: "512 MB" / "2.3 GB" */
    fun size(bytes: Long): String = when {
        bytes >= GB -> String.format(Locale.US, "%.1f GB", bytes / GB)
        bytes >= 1024 * 1024 -> String.format(Locale.US, "%.0f MB", bytes / (1024.0 * 1024.0))
        bytes > 0 -> String.format(Locale.US, "%.0f KB", maxOf(1.0, bytes / 1024.0))
        else -> "0 KB"
    }

    /** STREAM_MUSIC का index: [frac] (0..1) of [max], कम से कम 1 (0 = म्यूट नहीं) */
    fun volIndex(max: Int, frac: Float): Int = if (max <= 0) 0 else (max * frac).roundToInt().coerceIn(1, max)

    /** एक मान से दूसरे तक धीरे-धीरे ([n] कदम, आख़िरी = [to]) */
    fun ramp(from: Int, to: Int, n: Int): List<Int> {
        if (n <= 1 || from == to) return listOf(to)
        return (1..n).map { i -> from + ((to - from) * i / n.toFloat()).roundToInt() }.distinct()
    }

    fun rampF(from: Float, to: Float, n: Int): List<Float> =
        if (n <= 1) listOf(to) else (1..n).map { i -> from + (to - from) * i / n }

    /** दिखाने के लिए: पहली बार = नया install + पहले नहीं हुआ. Settings वाला बटन [force] */
    fun shouldShow(calibrated: Boolean, onboarded: Boolean, force: Boolean = false): Boolean = force || (onboarded && !calibrated)

    /** बोलने में लगने वाला अंदाज़न समय (आवाज़ न चले तब भी कहानी उसी रफ़्तार से) */
    fun readMs(text: String): Long = (900L + text.length * 55L).coerceAtMost(9_000L)
}
