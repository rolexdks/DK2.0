package com.dk.assistant.speech

/** DK आवाज़ के छोटे नियम / संदेश - Android नहीं (JVM test) */
object DkSpeechRules {
    // 2 जनवरी 2027 (मालिक: "सेटिंग में और जहाँ भी चुनने की जगह हो वहाँ DK STT लिखो, ताकि ढूँढ सकूँ"): पहले "DK आवाज़ (tinyasr)"
    const val NAME = "DK STT"
    const val READ = 1600                    // 0.1 s @16 kHz
    const val RATE = 16_000
    /** रोकने पर आख़िरी शब्द निकलने तक ज़्यादा से ज़्यादा */
    const val STOP_WAIT_MS = 1500L
    /** models.json दोबारा कब (INTEGRATION.md: करीब रोज़) */
    const val CATALOG_MAX_AGE_MS = 24 * 60 * 60_000L

    const val RETRY = "फिर कोशिश करें"
    const val NO_LIB = "$NAME इस फ़ोन पर नहीं चलती (सिर्फ़ 64-bit फ़ोन)"
    const val NO_NET = "$NAME का मॉडल अभी फ़ोन में नहीं है - एक बार इंटरनेट चालू करके फिर कोशिश करें"
    const val NO_LIST = "$NAME: मॉडल की सूची नहीं मिली - इंटरनेट देखकर फिर कोशिश करें"
    const val NO_MIC = "माइक नहीं खुला - कोई दूसरा ऐप माइक पर हो तो बंद करके फिर कोशिश करें"
    const val BAD_MODEL = "$NAME का मॉडल खराब निकला - दोबारा उतारकर भी नहीं चला"
    const val NO_LANG = "$NAME: यह भाषा शुरू नहीं हुई"

    fun mb(bytes: Long): String = String.format(java.util.Locale.US, "%.1f", bytes / 1_048_576.0)

    /** "मॉडल उतर रहा है: हिंदी + English 42% (13.4 / 31.8 MB)" */
    fun progress(what: String, done: Long, total: Long): String =
        if (total > 0) "$NAME उतर रहा है: $what ${(done * 100 / total).coerceIn(0, 100)}% (${mb(done)} / ${mb(total)} MB)"
        else "$NAME उतर रहा है: $what (${mb(done)} MB)"

    /**
     * पूरी खामोशी (सब 0) पर tinyasr का live रूप कभी-कभी नकली शब्द जोड़ता है (जाँच: "…हूँ. और यह एक बहुत ही").
     * असली माइक में हल्का शोर होता है, पर Bluetooth / म्यूट माइक ठीक 0 देता है - तब बहुत हल्का शोर (-70 dB) मिलाओ.
     */
    fun dither(f: FloatArray, n: Int, seed: Int): Boolean {
        for (i in 0 until n) if (f[i] != 0f) return false
        var x = seed or 1
        for (i in 0 until n) { x = x xor (x shl 13); x = x xor (x ushr 17); x = x xor (x shl 5); f[i] = (x % 1000) / 3_300_000f }
        return true
    }
}
