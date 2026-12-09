package com.dk.assistant.typewriter

/**
 * 9 दिसंबर 2026 (मालिक: "DK Typewriter Keyboard - English, Hindi, Marathi और बाकी भाषाएँ"): कीबोर्ड की भाषाएँ.
 * हर भाषा = लेआउट ([TwLayouts]) + बोली-पहचान की भाषा + सुझाव का तरीका. Android import नहीं -> JVM test.
 *
 * [script] = देवनागरी से उस लिपि का Unicode खिसकाव (गुजराती +0x180, बांग्ला +0x80, गुरमुखी +0x100) - वही बटन-क्रम,
 * उस लिपि में जो अक्षर नहीं होता वह बटन नहीं दिखता ([TwLayouts.indic]).
 */
enum class TwLang(
    val id: String,
    /** पट्टी / Settings में */
    val title: String,
    /** Android बोली-पहचान */
    val speech: String,
    /** देवनागरी से लिपि का खिसकाव; -1 = लैटिन (QWERTY) */
    val script: Int,
) {
    EN("en", "English", "en-IN", -1),
    HI("hi", "हिंदी", "hi-IN", 0),
    MR("mr", "मराठी", "mr-IN", 0),
    /** अंग्रेज़ी अक्षरों से लिखो, देवनागरी में बदले */
    HINGLISH("hinglish", "Hinglish", "hi-IN", -1),
    GU("gu", "ગુજરાતી", "gu-IN", 0x180),
    BN("bn", "বাংলা", "bn-IN", 0x80),
    PA("pa", "ਪੰਜਾਬੀ", "pa-IN", 0x100);

    val latin: Boolean get() = script < 0
    val indic: Boolean get() = script >= 0

    companion object {
        val DEFAULT_ON = listOf(EN, HI, MR, HINGLISH)

        fun of(id: String?): TwLang? = values().firstOrNull { it.id == id }

        /** "en,hi" -> सूची (खाली / गलत = डिफ़ॉल्ट) */
        fun parse(s: String?): List<TwLang> = s.orEmpty().split(',').mapNotNull { of(it.trim()) }.distinct().ifEmpty { DEFAULT_ON }

        fun join(l: List<TwLang>): String = l.joinToString(",") { it.id }

        /** भाषा बटन टैप = अगली चालू भाषा */
        fun next(cur: TwLang, on: List<TwLang>): TwLang {
            val l = on.ifEmpty { DEFAULT_ON }
            val i = l.indexOf(cur)
            return if (i < 0) l.first() else l[(i + 1) % l.size]
        }

        /** Android subtype (method.xml का extraValue "dk=mr") -> भाषा */
        fun fromSubtype(extra: String?, locale: String?): TwLang? {
            Regex("dk=([a-z]+)").find(extra.orEmpty())?.groupValues?.get(1)?.let { id -> of(id)?.let { return it } }
            val l = locale.orEmpty().lowercase()
            return values().firstOrNull { it != HINGLISH && l.startsWith(it.id) }
        }
    }
}
