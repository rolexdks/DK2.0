package com.dk.assistant.ui

/**
 * 26 दिसंबर 2026 (मालिक: सेटिंग का तैरता चुनाव-डिब्बा) - [PickBox] का शुद्ध हिसाब (Android के बिना, JUnit से जाँचा).
 *
 * 27 दिसंबर 2026 (मालिक: "विकल्प उसी कार्ड के अंदर सीधे खुलें, बीच में कोई अलग पट्टी, खोज का खाना या तैरता डिब्बा न हो,
 * एक बार में 4, बाकी उसी जगह सरकें, चुने पर नीला + ✓, खुलते समय वह सामने"): तैरना / खोज बंद, सूची कार्ड के अंदर.
 * [top] / [filter] पुराने हिसाब हैं (अब डिब्बा तैरता नहीं) - सिर्फ़ जाँच के लिए बचे.
 */
object PickRules {
    const val ROWS = 4
    /** 27 दिसंबर 2026 (मालिक: "खोज का खाना न हो"): कभी नहीं */
    const val SEARCH_FROM = Int.MAX_VALUE
    /** चुनी पंक्ति का नीला (मालिक: "चुने हुए विकल्प पर नीला रंग और ✓") - गहरी थीम पर ज़रा उजला, हल्की पर गहरा */
    const val BLUE_DARK_THEME = 0xFF4C8DFF.toInt()
    const val BLUE_LIGHT_THEME = 0xFF2563EB.toInt()
    /** RadioGroup के ऊपर का label इससे छोटा हो तो वही सूची का नाम */
    const val TITLE_MAX = 70
    fun blue(lightTheme: Boolean): Int = if (lightTheme) BLUE_LIGHT_THEME else BLUE_DARK_THEME
    /** चुनी पंक्ति का भराव: कार्ड के रंग में कितना नीला */
    fun selMix(lightTheme: Boolean): Float = if (lightTheme) 0.16f else 0.30f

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

    /** दिखने वाली पंक्तियाँ: कम विकल्प = उतनी, ज़्यादा = [ROWS] (बाकी उसी जगह अंदर सरकें) */
    fun visibleRows(n: Int): Int = n.coerceIn(1, ROWS)

    /**
     * एक डिब्बे में कई सूचियाँ (मालिक: "हर सूची का अपना नाम हो और दबाने पर इसी तरह खुले"): शीर्षक (header) से
     * अगले शीर्षक तक = एक सूची. हर हिस्सा = (शीर्षक का क्रमांक या -1, विकल्पों के क्रमांक). खाली हिस्सा छूटे.
     */
    fun groups(headers: List<Boolean>): List<Pair<Int, List<Int>>> {
        val out = ArrayList<Pair<Int, List<Int>>>()
        var head = -1
        var cur = ArrayList<Int>()
        for (i in headers.indices) {
            if (headers[i]) {
                if (cur.isNotEmpty() || head >= 0) out.add(head to cur)
                head = i; cur = ArrayList()
            } else cur.add(i)
        }
        if (cur.isNotEmpty() || head >= 0) out.add(head to cur)
        return out.filter { it.second.isNotEmpty() }
    }

    /** पहले कौन-सी सूची खुली मिले: जिसमें ✓ वाला है, नहीं तो पहली */
    fun openGroup(groups: List<Pair<Int, List<Int>>>, checked: List<Boolean>): Int =
        groups.indexOfFirst { g -> g.second.any { checked.getOrElse(it) { false } } }.coerceAtLeast(0)

    /** खोज: खाली = सब; नहीं तो जिनके नाम में शब्द हो (छोटे-बड़े अक्षर का फ़र्क नहीं). शीर्षक (header) हमेशा रहें. */
    fun filter(labels: List<String>, headers: List<Boolean>, q: String): List<Int> {
        val k = q.trim().lowercase()
        return labels.indices.filter { k.isEmpty() || headers.getOrElse(it) { false } || labels[it].lowercase().contains(k) }
    }

    /** पहली चुनी पंक्ति तक सरकाओ, ताकि ✓ वाला दिखे (ऊपर एक पंक्ति छोड़कर) */
    fun scrollTo(checked: List<Boolean>): Int = (checked.indexOfFirst { it } - 1).coerceAtLeast(0)
}
