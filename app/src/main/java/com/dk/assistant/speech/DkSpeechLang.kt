package com.dk.assistant.speech

/**
 * 2 जनवरी 2027 (मालिक): DK आवाज़ (tinyasr) की सिर्फ़ ये 4 भाषाएँ. tinyasr एक बार में एक ही कोड लेता है.
 * असली जाँच (TTS आवाज़, tinyasr v10): "hi" / "mr" = मिली-जुली बोली में अंग्रेज़ी शब्द अंग्रेज़ी (Latin) में
 * ("कल मेरी office में meeting है"), "hi-Deva" / "mr-Deva" = देवनागरी में ("ऑफिस में मीटिंग"). इसलिए + English वाले
 * विकल्प सादा "hi" / "mr". hi / mr / ur एक ही फ़ाइल (hi-mr-ur), en अलग.
 */
enum class DkSpeechLang(val id: String, val code: String, val title: String) {
    HI("hi", "hi", "हिंदी + English"),
    EN("en", "en", "English"),
    MR("mr", "mr", "मराठी + English"),
    UR("ur", "ur", "اردو (उर्दू)");

    /** एक टैप में अगली (कीबोर्ड / चैट) */
    fun next(): DkSpeechLang = entries[(ordinal + 1) % entries.size]

    companion object {
        val DEFAULT = HI
        fun of(id: String?): DkSpeechLang = entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: DEFAULT
    }
}
