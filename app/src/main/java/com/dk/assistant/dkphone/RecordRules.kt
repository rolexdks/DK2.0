package com.dk.assistant.dkphone

/** कॉल रिकॉर्डिंग - स्रोत का क्रम और साफ़ संदेश */
object RecordRules {
    enum class Src { VOICE_CALL, VOICE_COMMUNICATION, MIC }

    val ORDER = listOf(Src.VOICE_CALL, Src.VOICE_COMMUNICATION, Src.MIC)

    /** इस स्रोत में सामने वाले की आवाज़ आती है या नहीं (अनुमान) */
    fun capturesOtherSide(s: Src, speakerOn: Boolean): Boolean = when (s) {
        Src.VOICE_CALL -> true
        Src.VOICE_COMMUNICATION -> false
        Src.MIC -> speakerOn
    }

    fun next(s: Src): Src? = ORDER.getOrNull(ORDER.indexOf(s) + 1)

    fun note(s: Src, speakerOn: Boolean): String = when {
        s == Src.VOICE_CALL -> "दोनों तरफ़ की आवाज़ रिकॉर्ड हो रही है (VOICE_CALL)"
        s == Src.MIC && speakerOn -> "माइक से रिकॉर्ड - स्पीकर चालू है, सामने वाले की आवाज़ भी आएगी (हल्की)"
        else -> "सिर्फ़ आपकी आवाज़ रिकॉर्ड हो रही है - इस फ़ोन पर सामने वाले की आवाज़ नहीं पकड़ी जा सकती। स्पीकर चालू करें।"
    }

    /** फ़ाइल नाम: call_<नाम/नंबर>_<समय>.m4a */
    fun fileName(who: String?, stamp: String): String {
        val w = (who ?: "").replace(Regex("[^\\p{L}\\p{N}+]+"), "_").trim('_').take(32).ifEmpty { "unknown" }
        return "call_${w}_$stamp.m4a"
    }

    /** नाम बदलते समय सुरक्षित नाम */
    fun safeRename(name: String): String? {
        val n = name.trim().replace(Regex("[/\\\\:*?\"<>|]"), "_")
        if (n.isEmpty() || n == "." || n == "..") return null
        return if (n.endsWith(".m4a", true)) n else "$n.m4a"
    }
}
