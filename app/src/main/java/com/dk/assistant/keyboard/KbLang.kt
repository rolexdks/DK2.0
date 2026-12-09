package com.dk.assistant.keyboard

/**
 * कीबोर्ड की भाषाएँ (अभी तीन - बनाकर जाँची हुई). नई भारतीय भाषा = यहाँ एक नाम + [KbLayouts] में लेआउट
 * (+ चाहें तो [Translit] जैसा रोमन -> लिपि नियम). झूठा दावा नहीं: जो यहाँ नहीं, वह कीबोर्ड में नहीं.
 */
enum class KbLang(
    val id: String,
    /** कीबोर्ड पर / Settings में */
    val title: String,
    val spaceLabel: String,
    /** Android की बोली-पहचान की भाषा */
    val speech: String,
    /** DK ट्रांसलेटर ([com.dk.assistant.translate.TrLang]) का code */
    val tr: String,
) {
    EN("en", "English (India)", "English", "en-IN", "en"),
    HI("hi", "हिंदी", "हिंदी", "hi-IN", "hi"),
    /** अंग्रेज़ी अक्षरों से लिखो, हिंदी (देवनागरी) में बदले */
    HINGLISH("hinglish", "Hinglish → हिंदी", "Hinglish → हिंदी", "hi-IN", "hi");

    companion object {
        val DEFAULT_ON = listOf(EN, HI, HINGLISH)

        fun of(id: String?): KbLang? = values().firstOrNull { it.id == id }

        /** "en,hi" -> सूची (खाली / गलत = सब) */
        fun parse(s: String?): List<KbLang> = s.orEmpty().split(',').mapNotNull { of(it.trim()) }.distinct().ifEmpty { DEFAULT_ON }

        fun join(l: List<KbLang>): String = l.joinToString(",") { it.id }

        /** 🌐 दबाने पर अगली चालू भाषा */
        fun next(cur: KbLang, on: List<KbLang>): KbLang {
            val l = on.ifEmpty { DEFAULT_ON }
            val i = l.indexOf(cur)
            return if (i < 0) l.first() else l[(i + 1) % l.size]
        }

        /** Android subtype (method.xml का extraValue "dk=hinglish") -> भाषा */
        fun fromSubtype(extra: String?, locale: String?): KbLang? {
            val e = extra.orEmpty()
            Regex("dk=([a-z]+)").find(e)?.groupValues?.get(1)?.let { id -> of(id)?.let { return it } }
            val l = locale.orEmpty().lowercase()
            return when {
                l.startsWith("hi") -> HI
                l.startsWith("en") -> EN
                else -> null
            }
        }
    }
}
