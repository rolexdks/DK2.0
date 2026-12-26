package com.dk.assistant.ui

/**
 * 26 दिसंबर 2026 (मालिक: सेटिंग का तैरता चुनाव-डिब्बा) - [PickBox] का शुद्ध हिसाब (Android के बिना, JUnit से जाँचा).
 *
 * डिब्बा पूरी स्क्रीन जितना चौड़ा, ऊँचाई लगभग स्क्रीन का एक चौथाई, एक बार में [ROWS] पंक्तियाँ.
 */
object PickRules {
    const val ROWS = 4
    /** इससे ज़्यादा विकल्प हों तो ऊपर खोज-पट्टी */
    const val SEARCH_FROM = 11

    /** एक पंक्ति की ऊँचाई: (स्क्रीन / 4) / 4, पर उँगली के लिए कम-से-कम [minRow] */
    fun rowPx(screenH: Int, minRow: Int): Int = maxOf(minRow, screenH / 4 / ROWS)

    /** डिब्बे की ऊँचाई: n विकल्प, पर एक बार में ज़्यादा-से-ज़्यादा 4 पंक्तियाँ (बाकी अंदर सरकें) */
    fun heightPx(n: Int, rowPx: Int, headerPx: Int = 0): Int = headerPx + rowPx * n.coerceIn(1, ROWS)

    /**
     * डिब्बे का ऊपरी किनारा (y): नीचे जगह हो तो चीज़ के ठीक नीचे; नहीं तो ऊपर जगह हो तो ठीक ऊपर;
     * दोनों तरफ़ कम हो तो जिधर ज़्यादा जगह हो उधर, स्क्रीन के अंदर.
     */
    fun top(anchorTop: Int, anchorBottom: Int, h: Int, frameTop: Int, frameBottom: Int): Int {
        val below = frameBottom - anchorBottom
        val above = anchorTop - frameTop
        return when {
            below >= h -> anchorBottom
            above >= h -> anchorTop - h
            below >= above -> (frameBottom - h).coerceAtLeast(frameTop)
            else -> frameTop
        }
    }

    /** ऊपर खुलेगा? (सिर्फ़ जानकारी / जाँच के लिए) */
    fun opensUp(anchorTop: Int, anchorBottom: Int, h: Int, frameTop: Int, frameBottom: Int) =
        top(anchorTop, anchorBottom, h, frameTop, frameBottom) < anchorTop

    fun showSearch(n: Int) = n >= SEARCH_FROM

    /** खोज: खाली = सब; नहीं तो जिनके नाम में शब्द हो (छोटे-बड़े अक्षर का फ़र्क नहीं). शीर्षक (header) हमेशा रहें. */
    fun filter(labels: List<String>, headers: List<Boolean>, q: String): List<Int> {
        val k = q.trim().lowercase()
        return labels.indices.filter { k.isEmpty() || headers.getOrElse(it) { false } || labels[it].lowercase().contains(k) }
    }

    /** पहली चुनी पंक्ति तक सरकाओ, ताकि ✓ वाला दिखे (ऊपर एक पंक्ति छोड़कर) */
    fun scrollTo(checked: List<Boolean>): Int = (checked.indexOfFirst { it } - 1).coerceAtLeast(0)
}
