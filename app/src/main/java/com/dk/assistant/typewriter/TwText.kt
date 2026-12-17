package com.dk.assistant.typewriter

/** ⌫ एक बार में कितने char मिटाए - pure, JVM पर टेस्ट होता है */
object TwText {
    /**
     * हिंदी (देवनागरी) में एक बार में एक अक्षर / मात्रा (जैसे Gboard: "ते" → "त").
     * इमोजी (surrogate pair, ZWJ परिवार, झंडे, स्किन टोन) पूरा एक साथ, ताकि आधा इमोजी न बचे.
     */
    fun deleteCount(before: CharSequence): Int {
        if (before.isEmpty()) return 0
        val s = before.toString()
        val last = s.last()
        val emojiLike = Character.isSurrogate(last) || last == '\uFE0F' || last == '\u200D' || last == '\u20E3'
        if (!emojiLike) return 1
        var i = s.length
        fun take(): Int {
            val cp = Character.codePointBefore(s, i)
            i -= Character.charCount(cp)
            return cp
        }
        var cp = take()
        // पीछे से: स्किन टोन / FE0F / कीकैप → उसका आधार भी
        while (i > 0 && (isModifier(cp) || cp == 0xFE0F || cp == 0x20E3)) cp = take()
        // झंडा = दो Regional Indicator
        if (isRegional(cp) && i > 0 && isRegional(Character.codePointBefore(s, i))) take()
        // ZWJ परिवार (👨‍👩‍👧) - हर ZWJ के साथ उसके पहले वाला इमोजी भी
        while (i >= 2 && s[i - 1] == '\u200D') {
            i -= 1
            cp = take()
            while (i > 0 && (isModifier(cp) || cp == 0xFE0F)) cp = take()
        }
        val n = s.length - i
        return n.coerceIn(1, s.length)
    }

    private fun isModifier(cp: Int) = cp in 0x1F3FB..0x1F3FF
    private fun isRegional(cp: Int) = cp in 0x1F1E6..0x1F1FF

    /** 17 दिसंबर 2026: KB1 की पट्टी (TwStrip) हटी - KB2 की पट्टी के ये दो हिस्से यहाँ आए. खाने से कितने अक्षर पढ़ें */
    const val TYPED_MAX = 80

    /** पट्टी में दिखने वाली लाइन: कर्सर वाली लाइन का हिस्सा; password खाने में हर अक्षर की जगह बिंदु */
    fun typedLine(before: String, password: Boolean): String {
        val line = before.substringAfterLast('\n')
        return if (password) "•".repeat(line.codePointCount(0, line.length)) else line
    }
}
