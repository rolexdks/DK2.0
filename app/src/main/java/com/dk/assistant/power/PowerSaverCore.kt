package com.dk.assistant.power

/**
 * 21 दिसंबर 2026 (मालिक): "DK पावर सेवर" - DK की कौन-सी सेवा कितनी बैटरी खा रही है (सबसे ज़्यादा ऊपर), हर एक को रोकने का
 * बटन, और एक मुख्य स्विच: चालू करने से पहले भारी सेवाओं की सूची दिखे, चालू = सिर्फ़ भारी सेवाएँ बंद, हल्की चालू रहें,
 * बंद = जो पहले चालू थीं वही फिर चालू.
 *
 * Android किसी ऐप को अपनी हर सेवा की असली बैटरी नहीं बताता (वह सिर्फ़ सिस्टम ऐप देख सकते हैं). इसलिए खपत = आज वह सेवा
 * कितनी देर सच में चली × उस तरह के काम की औसत खपत (mA). यह शुद्ध हिसाब वाला हिस्सा है (Android नहीं - टेस्ट होता है).
 */
object PowerSaverCore {
    /** एक सेवा: [mA] = चलते समय औसत खपत (अंदाज़ा) */
    data class Item(val key: String, val title: String, val mA: Double, val what: String)

    /** स्क्रीन की एक पंक्ति */
    data class Row(val item: Item, val onMs: Long, val on: Boolean) {
        val mAh get() = mAh(item.mA, onMs)
    }

    /** दो गिनतियों के बीच इससे ज़्यादा समय = फ़ोन सोया / DK रुका था - उतना ही जोड़ो (गलत बड़ा हिसाब नहीं) */
    const val MAX_GAP_MS = 20 * 60_000L
    /** आज की कुल DK खपत में इतना हिस्सा या ज़्यादा = भारी */
    const val HEAVY_SHARE = 0.15
    /** अभी तक हिसाब कम हो तब भी इतनी mA वाली सेवा भारी (जैसे हमेशा चालू माइक) */
    const val HEAVY_MA = 8.0
    /** इससे कम कुल हिसाब = अभी हिस्सा मत देखो, सिर्फ़ mA से तय करो */
    const val MIN_TOTAL_MAH = 1.0
    const val DEFAULT_CAPACITY_MAH = 4500

    fun mAh(mA: Double, ms: Long): Double = mA * ms.coerceAtLeast(0L) / 3_600_000.0

    /** पिछली गिनती से अब तक का समय (उल्टा / बहुत बड़ा अंतर = सुरक्षित सीमा में) */
    fun gap(lastAt: Long, now: Long): Long = if (lastAt <= 0L || now <= lastAt) 0L else minOf(now - lastAt, MAX_GAP_MS)

    /** जो सेवाएँ अभी चल रही हैं उनके आज के समय में [gapMs] जोड़ो */
    fun add(onMs: Map<String, Long>, running: Set<String>, gapMs: Long): Map<String, Long> {
        if (gapMs <= 0L || running.isEmpty()) return onMs
        val out = LinkedHashMap(onMs)
        running.forEach { out[it] = (out[it] ?: 0L) + gapMs }
        return out
    }

    /** सबसे ज़्यादा खाने वाली सबसे ऊपर; बराबर हो तो जिसकी mA ज़्यादा */
    fun rank(rows: List<Row>): List<Row> = rows.sortedWith(compareByDescending<Row> { it.mAh }.thenByDescending { it.item.mA })

    fun total(rows: List<Row>): Double = rows.sumOf { it.mAh }

    fun share(r: Row, rows: List<Row>): Double = total(rows).let { if (it <= 0.0) 0.0 else r.mAh / it }

    /** भारी = चालू हो और (आज की खपत का बड़ा हिस्सा या खुद भारी काम) */
    fun heavy(rows: List<Row>): List<Row> {
        val t = total(rows)
        return rank(rows).filter { r -> r.on && (r.item.mA >= HEAVY_MA || (t >= MIN_TOTAL_MAH && r.mAh / t >= HEAVY_SHARE)) }
    }

    /** फ़ोन की बैटरी का कितना % ([capacityMah] = कुल क्षमता) */
    fun pct(mAh: Double, capacityMah: Int): Double = if (capacityMah <= 0) 0.0 else mAh * 100.0 / capacityMah

    /** CHARGE_COUNTER (µAh) और % से फ़ोन की कुल क्षमता; न पता चले = [DEFAULT_CAPACITY_MAH] */
    fun capacity(chargeMicroAh: Long, levelPct: Int): Int {
        if (chargeMicroAh <= 0L || levelPct !in 5..100) return DEFAULT_CAPACITY_MAH
        val c = (chargeMicroAh / 1000.0 * 100.0 / levelPct).toInt()
        return if (c in 1000..20_000) c else DEFAULT_CAPACITY_MAH
    }

    fun hours(ms: Long): String {
        val m = ms / 60_000L
        return if (m < 60) "$m मिनट" else "%.1f घंटे".format(m / 60.0)
    }

    fun mAhText(v: Double): String = if (v < 10) "%.1f mAh".format(v) else "${v.toInt()} mAh"

    /** एक पंक्ति: "1. Hey DK सुनना — 42 mAh (0.9%) • आज 6.2 घंटे • चालू" */
    fun line(n: Int, r: Row, capacityMah: Int): String =
        "$n. ${r.item.title} — ${mAhText(r.mAh)} (${"%.1f".format(pct(r.mAh, capacityMah))}%) • आज ${hours(r.onMs)} चली • " +
            if (r.on) "चालू" else "बंद"

    /** मुख्य स्विच चालू करने से पहले का सवाल */
    fun confirmText(heavy: List<Row>, capacityMah: Int): String =
        if (heavy.isEmpty()) "अभी कोई भारी सेवा नहीं चल रही - सब हल्की हैं, कुछ बंद नहीं होगा।"
        else "ये सबसे ज़्यादा बैटरी खा रही हैं, पावर सेवर इन्हें बंद करेगा:\n\n" +
            heavy.mapIndexed { i, r -> line(i + 1, r, capacityMah) }.joinToString("\n") +
            "\n\nबाकी हल्की सेवाएँ चालू रहेंगी। पावर सेवर बंद करते ही ये फिर चालू हो जाएँगी।"

    /** पावर सेवर बंद = जिन्हें इसने बंद किया था वही वापस (बीच में आपने खुद चालू कीं तो कुछ नहीं) */
    fun restore(stoppedBySaver: Set<String>, nowOn: Set<String>): Set<String> = stoppedBySaver - nowOn
}
