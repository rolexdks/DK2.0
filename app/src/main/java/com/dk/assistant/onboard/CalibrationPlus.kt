package com.dk.assistant.onboard

import kotlin.math.log10
import kotlin.math.sqrt

/**
 * 17 दिसंबर 2026 (मालिक का MASTER PROMPT, Module 2): कैलिब्रेशन के नए हिस्से - सिर्फ़ फ़ैसले (Android नहीं) = JVM test.
 *
 *  - कदम 2 में: CPU cores, स्क्रीन, माइक / स्पीकर, नेटवर्क.
 *  - कदम 5 में: कमरे का शोर (dB) + Echo Guard (टोन बजाकर माइक में DK की अपनी आवाज़ कितनी लौटी = गूँज) -> बीच में टोकने की सीमा अपने-आप.
 *  - कदम 7 में: "हे डीके" 3 बार (माइक स्तर + चालू), नाम (डिफ़ॉल्ट Dhiraj), भाषा (Hinglish / English).
 *
 * dB अंदाज़न है (फ़ोन का माइक calibrated meter नहीं) - सिर्फ़ "शांत / सामान्य / शोर" तय करने के लिए.
 */
object CalibrationPlus {
    const val P_NOISE_DB = "calib_noise_db"
    const val P_ECHO_LEAK_DB = "calib_echo_leak_db"
    const val P_WAKE_TRAINED = "calib_wake_trained"
    const val DEFAULT_NAME = "Dhiraj"

    /** 16-bit PCM का RMS */
    fun rms(pcm: ShortArray, n: Int = pcm.size): Double {
        val m = n.coerceIn(0, pcm.size)
        if (m == 0) return 0.0
        var s = 0.0
        for (i in 0 until m) { val v = pcm[i].toDouble(); s += v * v }
        return sqrt(s / m)
    }

    /** RMS -> dBFS (0 = सबसे तेज़, -90 = लगभग चुप) */
    fun dbfs(rms: Double): Double = if (rms <= 1.0) -90.0 else (20 * log10(rms / 32768.0)).coerceIn(-90.0, 0.0)

    /** अंदाज़न कमरे का dB (फ़ोन माइक: dBFS + 94, 20..110) */
    fun roomDb(rms: Double): Int = (dbfs(rms) + 94).toInt().coerceIn(20, 110)

    fun noiseLabel(db: Int): String = when {
        db < 40 -> "शांत"
        db < 55 -> "सामान्य"
        db < 70 -> "शोर वाला"
        else -> "बहुत शोर"
    }

    /** शोर वाले कमरे में "हे डीके" कम संवेदनशील (TV / पंखा से गलत न जागे) */
    fun wakeSense(db: Int): String = if (db >= 62) "low" else "mid"

    /** गूँज = टोन बजते समय माइक का dB - चुप कमरे का dB (0 = AEC ने पूरा हटाया) */
    fun leakDb(toneRms: Double, ambientRms: Double): Int = (dbfs(toneRms) - dbfs(ambientRms)).toInt().coerceIn(0, 60)

    /**
     * Echo Guard गुणक (DK बोलते समय टोकने की सीमा पर): गूँज कम = 1.0 (जैसा था); ज़्यादा = सीमा ऊपर, ताकि DK अपनी ही आवाज़ को यूज़र न समझे.
     * 6 dB तक 1.0, 6..20 dB पर 1.0 -> 1.4, उससे ऊपर 1.5. कभी 1.5 से ज़्यादा नहीं (वरना यूज़र का टोकना भी न सुने).
     */
    fun echoFactor(leakDb: Int): Double = when {
        leakDb <= 6 -> 1.0
        leakDb >= 20 -> 1.5
        else -> 1.0 + (leakDb - 6) * (0.4 / 14.0)
    }

    fun echoLabel(leakDb: Int): String = when {
        leakDb <= 6 -> "बहुत कम (फ़ोन का echo-cancel अच्छा)"
        leakDb < 20 -> "थोड़ी - Echo Guard सीमा ऊपर की"
        else -> "ज़्यादा - Echo Guard पूरा चालू"
    }

    /** "हे डीके" का एक नमूना ठीक = आवाज़ कमरे के शोर से कम से कम 10 dB ऊपर */
    fun wakeSampleOk(voiceRms: Double, ambientRms: Double): Boolean = dbfs(voiceRms) - dbfs(ambientRms) >= 10.0

    /** 3 में से कम से कम 2 ठीक = सीखा */
    fun wakeTrained(oks: List<Boolean>): Boolean = oks.count { it } >= 2

    /** नाम साफ़ (खाली = Dhiraj, 40 अक्षर तक) */
    fun cleanName(s: String?): String = s.orEmpty().trim().replace(Regex("\\s+"), " ").take(40).ifBlank { DEFAULT_NAME }

    /** नेटवर्क का नाम */
    fun netLabel(wifi: Boolean, cell: Boolean, eth: Boolean): String = when {
        wifi -> "Wi-Fi"
        cell -> "Mobile data"
        eth -> "Ethernet"
        else -> "ऑफ़लाइन"
    }

    fun yesNo(b: Boolean) = if (b) "हाँ" else "नहीं"

    /** 1 kHz साइन टोन (16-bit, mono) */
    fun tone(rate: Int, ms: Int, hz: Double = 1000.0, amp: Double = 0.35): ShortArray {
        val n = (rate.toLong() * ms / 1000).toInt().coerceAtLeast(1)
        return ShortArray(n) { i -> (kotlin.math.sin(2 * Math.PI * hz * i / rate) * amp * 32767).toInt().toShort() }
    }

    // ---- बोलने वाली लाइनें
    const val EARS_INTRO = "अब मेरे कान. एक पल चुप रहिए - कमरे का शोर नाप रहा हूँ."
    fun noiseLine(db: Int) = "कमरा लगभग $db dB - ${noiseLabel(db)}. अब एक छोटी टोन बजाकर देखता हूँ कि मेरी अपनी आवाज़ माइक में कितनी लौटती है."
    fun echoLine(leak: Int) = "गूँज ${echoLabel(leak)}. अब मैं अपनी ही आवाज़ को आपकी आवाज़ नहीं समझूँगा."
    const val WAKE_INTRO = "बस आख़िरी बात बॉस. मुझे जगाने के लिए \"हे डीके\" बोलिए - तीन बार, हर बीप के बाद."
    fun wakeTry(n: Int) = "$n. बोलिए: हे डीके"
    fun wakeDone(ok: Boolean) = if (ok) "बढ़िया, आपकी आवाज़ का स्तर सेव हो गया. \"हे डीके\" चालू करूँ?" else "आवाज़ थोड़ी धीमी आई. फिर भी \"हे डीके\" चालू करूँ? बाद में Setting से फिर कर सकते हैं."
    const val NAME_ASK = "मैं आपको किस नाम से बुलाऊँ?"
    fun nameSaved(n: String) = "ठीक है $n जी, नाम याद रख लिया."
    const val LANG_ASK = "बात किस भाषा में करें - Hinglish या English?"
}
