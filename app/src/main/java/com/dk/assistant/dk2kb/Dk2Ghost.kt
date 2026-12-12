package com.dk.assistant.dk2kb

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 11 दिसंबर 2026 (मालिक: "घोस्ट मोड - बोला हुआ लिखे, चाबियाँ अपने-आप धँसें, ऊपर कुंडलीदार तार जैसी लहर").
 * Android import नहीं -> JVM test.
 */
object Dk2Ghost {
    /** भूत के लिखे एक अक्षर पर कौन-सी चाबी धँसे और कितनी (1 = पूरी, 0.5 = हल्की) */
    data class Press(val cell: K2Cell, val depth: Float)

    /** देवनागरी -> सबसे नज़दीकी अंग्रेज़ी चाबी (जब अंग्रेज़ी लेआउट खुला हो) */
    private val ROMAN: Map<Char, Char> = buildMap {
        fun m(s: String, c: Char) = s.forEach { put(it, c) }
        m("कखक़ख़", 'k'); m("गघग़", 'g'); m("ङञणनं ँ", 'n'); m("चछ", 'c'); m("जझज़", 'j'); m("टठतथ", 't'); m("डढदधड़ढ़", 'd')
        m("प", 'p'); m("फफ़", 'f'); m("बभ", 'b'); m("म", 'm'); m("य", 'y'); m("रऱऋृ", 'r'); m("लळ", 'l'); m("व", 'v')
        m("शषस", 's'); m("हः", 'h'); m("अआा", 'a'); m("इईिी", 'i'); m("उऊुू", 'u'); m("एऐेैॅ", 'e'); m("ओऔोौॉऑ", 'o')
        remove(' ')
    }

    /**
     * [ch] लिखा गया - [geo] (अभी का पन्ना) और [other] (⇧ वाला दूसरा पन्ना, उसी लेआउट का) में उसकी चाबी.
     * - सीधे मिले = वही चाबी, पूरी धँसे.
     * - दूसरे पन्ने पर हो = उसी जगह (पंक्ति / खाना) वाली चाबी.
     * - देवनागरी अक्षर पर अंग्रेज़ी लेआउट = सबसे नज़दीकी अंग्रेज़ी चाबी, हल्की.
     * - कुछ न मिले = स्पेसबार हल्की. लिखावट पर इसका कोई असर नहीं (वह पहले ही सही लिखी जा चुकी).
     */
    fun pressFor(ch: String, geo: K2Geo, other: List<List<K2Key>>? = null): Press? {
        if (ch.isEmpty()) return null
        if (ch == " ") return geo.find(K2Kind.SPACE)?.let { Press(it, 1f) }
        if (ch == "\n") return geo.find(K2Kind.ENTER)?.let { Press(it, 1f) }
        geo.cells.firstOrNull { it.key.kind == K2Kind.LETTER && it.key.text.equals(ch, ignoreCase = true) }?.let { return Press(it, 1f) }
        other?.forEachIndexed { r, row ->
            row.forEachIndexed { c, k ->
                if (k.kind == K2Kind.LETTER && k.text == ch) geo.cells.firstOrNull { it.row == r && it.col == c }?.let { return Press(it, 1f) }
            }
        }
        ch.firstOrNull()?.let { c0 ->
            ROMAN[c0]?.let { r -> geo.cells.firstOrNull { it.key.kind == K2Kind.LETTER && it.key.text.equals(r.toString(), true) }?.let { return Press(it, 0.55f) } }
        }
        // अंक / चिह्न जिसकी चाबी अंक-पन्ने पर हो पर अभी अक्षर-पन्ना खुला = स्पेसबार हल्की
        return geo.find(K2Kind.SPACE)?.let { Press(it, 0.4f) }
    }

    /** पुराना अधूरा (partial) -> नया: कौन-से नए अक्षर जुड़े (चाबी दबाने के लिए). पीछे से बदला = सिर्फ़ नया हिस्सा */
    fun added(old: String, new: String): String {
        var i = 0
        while (i < old.length && i < new.length && old[i] == new[i]) i++
        return new.substring(i)
    }

    /** लिखे टेक्स्ट को "अक्षर" में तोड़ो (मात्रा अलग चाबी है, इसलिए हर code point एक) */
    fun chars(s: String): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            val n = Character.charCount(cp)
            out.add(s.substring(i, i + n))
            i += n
        }
        return out
    }
}

/**
 * टेलीफ़ोन के कुंडलीदार तार जैसी लहर: prolate cycloid  x = a·θ − b·sinθ,  y = −b·cosθ.
 * b > a = गोल छल्ले (ज़ोर की आवाज़), b बहुत छोटा = लगभग सीधी रेखा (चुप).
 */
object Dk2Coil {
    /**
     * [x0]..[x1] तक के बिंदु (x, y, x, y ...). [pitch] = एक छल्ले की लंबाई, [level] 0..1 आवाज़,
     * [phase] = घूमना (समय के साथ बढ़ता), [reveal] 0..1 = बाएँ से कितना फैला, [h] = ऊपर-नीचे की ज़्यादा से ज़्यादा जगह.
     */
    fun points(x0: Float, x1: Float, cy: Float, pitch: Float, level: Float, phase: Float, reveal: Float, h: Float, step: Float = 0.18f, loud: Float = 1.92f, narrow: Float = 0f): FloatArray {
        val end = x0 + (x1 - x0) * reveal.coerceIn(0f, 1f)
        if (end <= x0 + 1f) return FloatArray(0)
        val a = pitch / (2 * PI.toFloat())
        val lv = level.coerceIn(0f, 1f)
        // चुप = b = 0.18a (हल्की लहर), ज़ोर = 2.1a (ऊँचे गोल छल्ले); ऊँचाई [h] से बाहर नहीं
        val b = (a * (0.18f + loud * lv)).coerceAtMost(h / 2f)
        // [narrow] > 0: छल्ले की चौड़ाई सीमित (फ़ोटो जैसे पतले-ऊँचे "llll" छल्ले), ऊँचाई b ही
        val bx = if (narrow > 0f) minOf(b, a * narrow) else b
        val out = ArrayList<Float>()
        var th = 0f
        while (true) {
            val t = th + phase
            val x = x0 + a * th - bx * sin(t) + bx * sin(phase)
            if (x > end) break
            // किनारों पर (शुरू / आख़िर) ऊँचाई धीरे-धीरे शून्य - तार दोनों तरफ़ से बँधा लगे
            val edge = ((x - x0) / (pitch * 0.8f)).coerceIn(0f, 1f) * ((end - x) / (pitch * 0.8f)).coerceIn(0f, 1f)
            out.add(x); out.add(cy - b * cos(t) * edge)
            th += step
            if (out.size > 20_000) break
        }
        return out.toFloatArray()
    }
}
