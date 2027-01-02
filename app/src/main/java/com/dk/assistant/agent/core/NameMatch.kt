package com.dk.assistant.agent.core

/**
 * 2 जनवरी 2027 (मालिक: "प्रोडक्ट सही खुलता है, पर सुझाव में आए किसी और प्रोडक्ट का ऐड टू कार्ट दबा देता है और बोलता है ऐड हो गया.
 * ऐड के बाद जाँचे कि जो बोला गया, वही प्रोडक्ट जुड़ा या नहीं"). सख़्त नाम-मिलान + सुझाव वाले हिस्से की पहचान. pure - JVM test.
 */
object NameMatch {
    /** "Similar products / You may also like / Frequently bought together" जैसे शीर्षक - इनके नीचे = दूसरे प्रोडक्ट */
    private val SUGGEST = Regex(
        "(?i)similar (?:products|items)|you (?:may|might) (?:also )?like|frequently bought|bought together|customers (?:also|who)|" +
            "people (?:also|who)|also bought|related (?:products|items)|recommended|suggested|top picks|more (?:from|like this|items)|" +
            "before you check ?out|did you forget|complete your (?:cart|order)|you may need|sponsored products|" +
            "मिलते[- ]जुलते|मिलते-जुलते|सुझाव|आपको ये भी|ये भी पसंद|साथ में खरीद",
    )

    /** यह पाठ सुझाव वाले हिस्से का शीर्षक है? (छोटा पाठ ही - पूरा पेज नहीं) */
    fun suggestHeader(text: String): Boolean = text.trim().let { it.length in 4..50 && SUGGEST.containsMatchIn(it) }

    /** स्क्रीन के पाठ में सुझाव वाला हिस्सा (पहले शीर्षक से आगे) काटकर सिर्फ़ ऊपर का हिस्सा */
    fun cutSuggestions(screen: String): String = SUGGEST.find(screen)?.let { screen.substring(0, it.range.first) } ?: screen

    private val STOP = setOf("का", "की", "के", "एक", "और", "वाला", "वाली", "वाले", "the", "and", "of", "a", "an", "ka", "ki", "ke", "ek", "wala", "wali")

    private fun toks(s: String): List<String> = s.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.isNotEmpty() && it !in STOP }

    private val LATIN = Regex("[a-z]{3,}")

    /**
     * [text] में मालिक की चीज़ [want] पक्की है? हर शब्द (कम से कम 3/4) मिले; एक अक्षर वाला शब्द ("parle g" का "g") अपने
     * पिछले शब्द के ठीक बाद ही गिना ("500 g" से नहीं). पहला अंग्रेज़ी शब्द (ब्रांड) मिलना ज़रूरी.
     */
    fun fits(text: String, want: String): Boolean {
        val w = toks(want).distinct(); if (w.isEmpty()) return false
        val s = text.lowercase()
        val words = toks(text).toSet()
        var hit = 0
        for ((i, x) in w.withIndex()) {
            val ok = if (x.length == 1) {
                val prev = w.getOrNull(i - 1)
                prev != null && Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(prev) + "[\\s\\-_.']{0,2}" + Regex.escape(x) + "(?![\\p{L}\\p{N}])").containsMatchIn(s)
            } else x in words || words.any { x.length >= 4 && it.startsWith(x) } || (x.length >= 4 && s.contains(x))
            if (ok) hit++
        }
        val brand = w.firstOrNull { LATIN.matches(it) || (LATIN.containsMatchIn(it) && it.length >= 3) }
        if (brand != null && LATIN.containsMatchIn(s) && brand !in words && words.none { brand.length >= 4 && it.startsWith(brand) }) return false
        return hit >= 1 && hit * 4 >= w.size * 3
    }

    /**
     * ADD वाले कार्ड का नाम [name] मालिक की चीज़ [want] से टकराता है? (दोनों अंग्रेज़ी अक्षरों में हों तभी - हिंदी-अंग्रेज़ी का फ़र्क नहीं रोकता)
     * टकराव = पहला शब्द (ब्रांड) नहीं मिला, या "parle g" जैसा अक्षर वाला हिस्सा नहीं मिला.
     */
    fun clash(name: String, want: String): Boolean {
        val n = name.lowercase(); val w = want.lowercase()
        if (name.isBlank() || !LATIN.containsMatchIn(w) || !LATIN.containsMatchIn(n)) return false
        val wt = toks(w).filter { LATIN.containsMatchIn(it) || it.length == 1 }
        if (wt.isEmpty()) return false
        val words = toks(n).toSet()
        val first = wt.first()
        if (first.length > 1 && first !in words && words.none { first.length >= 4 && it.startsWith(first) }) return true
        val letters = toks(w).withIndex().filter { (i, x) -> x.length == 1 && x[0].isLetter() && i > 0 }
        return letters.isNotEmpty() && !fits(name, want)
    }
}
