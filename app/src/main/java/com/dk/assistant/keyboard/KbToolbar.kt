package com.dk.assistant.keyboard

/**
 * कीबोर्ड के ऊपर की पट्टी के बटन: क्रम + चालू / बंद (Settings से). सेव = "mic,tr,-emoji,..." (- = बंद).
 * DK लोगो हमेशा सबसे बाएँ (सूची में नहीं). Android import नहीं -> JVM test.
 */
enum class KbTool(val id: String, val title: String) {
    LANG("lang", "भाषा"),
    MIC("mic", "बोलकर लिखें"),
    TRANSLATE("tr", "अनुवाद"),
    EMOJI("emoji", "इमोजी"),
    CLIP("clip", "क्लिपबोर्ड / एडिट"),
    THEME("theme", "थीम / फ़ोटो"),
    SETTINGS("set", "सेटिंग"),
}

data class KbToolbar(val order: List<KbTool> = KbTool.values().toList(), val off: Set<KbTool> = emptySet()) {
    val shown: List<KbTool> get() = order.filter { it !in off }

    fun toggle(t: KbTool, on: Boolean) = copy(off = if (on) off - t else off + t)

    fun move(t: KbTool, by: Int): KbToolbar {
        val i = order.indexOf(t)
        val j = (i + by).coerceIn(0, order.size - 1)
        if (i < 0 || i == j) return this
        val l = order.toMutableList()
        l.removeAt(i)
        l.add(j, t)
        return copy(order = l)
    }

    fun save(): String = order.joinToString(",") { (if (it in off) "-" else "") + it.id }

    companion object {
        fun load(s: String?): KbToolbar {
            if (s.isNullOrBlank()) return KbToolbar()
            val order = ArrayList<KbTool>()
            val off = HashSet<KbTool>()
            for (p in s.split(',')) {
                val id = p.trim().removePrefix("-")
                val t = KbTool.values().firstOrNull { it.id == id } ?: continue
                if (t in order) continue
                order.add(t)
                if (p.trim().startsWith("-")) off.add(t)
            }
            KbTool.values().forEach { if (it !in order) order.add(it) }   // नया बटन (नए version में) = आख़िर में, चालू
            return KbToolbar(order, off)
        }
    }
}
