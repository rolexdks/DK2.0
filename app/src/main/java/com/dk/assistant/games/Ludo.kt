package com.dk.assistant.games

import kotlin.random.Random

/**
 * 27 दिसंबर 2026 (मालिक: "Ludo (2-4 खिलाड़ी); नियम और चाल की जाँच app के code से हो, DK सिर्फ़ सही चालों में से चुने").
 *
 * रंग 0 लाल, 1 हरा, 2 पीला, 3 नीला (घड़ी की दिशा). हर रंग की 4 गोटियाँ. गोटी की जगह = अपनी शुरुआत से गिने कदम:
 *  -1 = घर (yard) में, 0..50 = बड़ा रास्ता, 51..55 = अपना रंगीन रास्ता, 56 = पहुँच गई (बीच में).
 * नियम: घर से निकलने के लिए 6; 56 से आगे नहीं (ठीक पासा चाहिए); सुरक्षित खानों (हर रंग की शुरुआत + तारे) को छोड़
 * किसी विरोधी की गोटी पर उतरे = वह घर वापस; 6 / काटना / पहुँचना = एक और बारी; लगातार तीन 6 = बारी ख़त्म.
 */
object Ludo {
    const val YARD = -1
    const val HOME = 56
    const val TRACK = 52
    const val LAST_MAIN = 50
    val NAMES = listOf("लाल", "हरा", "पीला", "नीला")
    /** हर रंग का शुरुआती खाना (बड़े रास्ते पर) */
    fun startAbs(color: Int) = color * 13
    /** सुरक्षित खाने: चारों शुरुआत + चार तारे */
    val SAFE = setOf(0, 8, 13, 21, 26, 34, 39, 47)
    /** कितने खिलाड़ी = कौन-से रंग (2 = आमने-सामने) */
    fun colorsFor(n: Int): List<Int> = when (n) { 2 -> listOf(0, 2); 3 -> listOf(0, 1, 2); else -> listOf(0, 1, 2, 3) }

    /** बड़े रास्ते का खाना (0..51) या null (घर / रंगीन रास्ता / पहुँची) */
    fun abs(color: Int, rel: Int): Int? = if (rel in 0..LAST_MAIN) (startAbs(color) + rel) % TRACK else null

    class State(val colors: List<Int>, val pos: Array<IntArray>) {
        fun copy() = State(colors, Array(4) { pos[it].copyOf() })
        fun done(c: Int) = pos[c].all { it == HOME }
        fun finished(c: Int) = pos[c].count { it == HOME }
        companion object { fun new(colors: List<Int>) = State(colors, Array(4) { IntArray(4) { YARD } }) }
    }

    /** इस पासे पर कौन-सी गोटियाँ चल सकती हैं (सिर्फ़ यही सही चालें) */
    fun legal(s: State, color: Int, dice: Int): List<Int> {
        if (dice !in 1..6) return emptyList()
        return (0 until 4).filter { t ->
            val p = s.pos[color][t]
            when {
                p == HOME -> false
                p == YARD -> dice == 6
                else -> p + dice <= HOME
            }
        }
    }

    fun target(p: Int, dice: Int) = if (p == YARD) 0 else p + dice

    class Result(val state: State, val captured: List<Pair<Int, Int>>, val reachedHome: Boolean, val from: Int, val to: Int) {
        val extra get() = captured.isNotEmpty() || reachedHome
    }

    /** चाल लगाओ (गलत = null) */
    fun play(s: State, color: Int, token: Int, dice: Int): Result? {
        if (token !in legal(s, color, dice)) return null
        val n = s.copy()
        val from = n.pos[color][token]
        val to = target(from, dice)
        n.pos[color][token] = to
        val caps = ArrayList<Pair<Int, Int>>()
        val a = abs(color, to)
        if (a != null && a !in SAFE) for (oc in s.colors) if (oc != color) for (ot in 0 until 4) {
            if (abs(oc, n.pos[oc][ot]) == a) { n.pos[oc][ot] = YARD; caps.add(oc to ot) }
        }
        return Result(n, caps, to == HOME, from, to)
    }

    fun extraTurn(dice: Int, r: Result, sixesInRow: Int) = (dice == 6 && sixesInRow < 3) || r.extra

    /** बड़े रास्ते पर [square] को अगले 1..6 पासे में कौन-कौन विरोधी पकड़ सकता है */
    fun threats(s: State, color: Int, square: Int): Int {
        if (square in SAFE) return 0
        var n = 0
        for (oc in s.colors) if (oc != color) for (p in s.pos[oc]) {
            val oa = abs(oc, p) ?: continue
            val d = (square - oa + TRACK) % TRACK
            if (d in 1..6 && p + d <= LAST_MAIN) n++
        }
        return n
    }

    class Choice(val token: Int, val why: String, val score: Int)

    /** DK की चाल - हमेशा [legal] में से. आसान = कोई भी, मध्यम = सीधी समझ, कठिन = ख़तरा + फ़ायदा गिनकर */
    fun choose(s: State, color: Int, dice: Int, level: Level, rnd: Random = Random.Default): Choice? {
        val moves = legal(s, color, dice)
        if (moves.isEmpty()) return null
        if (moves.size == 1) return explain(s, color, moves[0], dice, 0)
        if (level == Level.EASY) return explain(s, color, moves.random(rnd), dice, 0)
        val scored = moves.map { t -> t to score(s, color, t, dice, level == Level.HARD) }
        val best = scored.maxOf { it.second }
        val pick = scored.filter { it.second == best }.map { it.first }.random(rnd)
        return explain(s, color, pick, dice, best)
    }

    private fun score(s: State, color: Int, t: Int, dice: Int, deep: Boolean): Int {
        val r = play(s, color, t, dice) ?: return Int.MIN_VALUE
        val from = r.from; val to = r.to
        var v = 0
        v += r.captured.sumOf { (oc, ot) -> 60 + maxOf(0, s.pos[oc][ot]) }
        if (r.reachedHome) v += 50
        if (from == YARD) v += 35
        if (to > LAST_MAIN && from <= LAST_MAIN) v += 25                    // रंगीन (सुरक्षित) रास्ते में
        v += to / 4                                                       // आगे वाली गोटी थोड़ी बेहतर
        if (deep) {
            val fa = abs(color, from); val ta = abs(color, to)
            if (fa != null) v += threats(s, color, fa) * (12 + from / 3)    // ख़तरे से निकली
            if (ta != null) v -= threats(r.state, color, ta) * (15 + to / 3) // ख़तरे में गई
            if (ta != null && ta in SAFE) v += 10
            if (fa != null && fa in SAFE && from > 0) v -= 6               // सुरक्षित जगह छोड़ी
        }
        return v
    }

    private fun explain(s: State, color: Int, t: Int, dice: Int, score: Int): Choice {
        val r = play(s, color, t, dice) ?: return Choice(t, "गोटी ${t + 1}", score)
        val name = "गोटी ${t + 1}"
        val why = when {
            r.captured.isNotEmpty() -> "$name से ${NAMES[r.captured[0].first]} की गोटी काटी"
            r.reachedHome -> "$name घर पहुँच गई"
            r.from == YARD -> "छह आया, $name बाहर निकाली"
            r.to > LAST_MAIN && r.from <= LAST_MAIN -> "$name अपने रंगीन रास्ते में, अब सुरक्षित"
            abs(color, r.to)?.let { it in SAFE } == true -> "$name सुरक्षित खाने पर रखी"
            else -> "$name $dice आगे"
        }
        return Choice(t, why, score)
    }

    /** जीत: जिसकी चारों गोटियाँ पहुँचीं */
    fun winner(s: State): Int? = s.colors.firstOrNull { s.done(it) }
}
