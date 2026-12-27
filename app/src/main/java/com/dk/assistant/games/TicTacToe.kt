package com.dk.assistant.games

import kotlin.random.Random

/**
 * 27 दिसंबर 2026 (मालिक: "DK Game Hub - Tic-Tac-Toe (शून्य-काटा, 2); नियम और चाल की जाँच app के code से हो,
 * DK सिर्फ़ सही चालों में से चुने; कठिनाई आसान / मध्यम / कठिन"). Android के बिना - JUnit से जाँचा.
 * खाना: 0 = खाली, 1 = X (पहला खिलाड़ी), 2 = O.
 */
object TicTacToe {
    const val EMPTY = 0
    const val DRAW = 3
    val LINES = listOf(
        intArrayOf(0, 1, 2), intArrayOf(3, 4, 5), intArrayOf(6, 7, 8),
        intArrayOf(0, 3, 6), intArrayOf(1, 4, 7), intArrayOf(2, 5, 8),
        intArrayOf(0, 4, 8), intArrayOf(2, 4, 6)
    )

    fun legal(b: IntArray): List<Int> = if (winner(b) != 0) emptyList() else b.indices.filter { b[it] == EMPTY }

    fun isLegal(b: IntArray, cell: Int): Boolean = cell in b.indices && cell in legal(b)

    /** चाल लगाओ (गलत चाल = null, बोर्ड वैसा ही) */
    fun play(b: IntArray, cell: Int, who: Int): IntArray? {
        if (!isLegal(b, cell) || (who != 1 && who != 2)) return null
        return b.copyOf().also { it[cell] = who }
    }

    /** 1 / 2 = जीता, [DRAW] = बराबरी, 0 = खेल जारी */
    fun winner(b: IntArray): Int {
        for (l in LINES) { val v = b[l[0]]; if (v != EMPTY && v == b[l[1]] && v == b[l[2]]) return v }
        return if (b.all { it != EMPTY }) DRAW else 0
    }

    fun winLine(b: IntArray): IntArray? = LINES.firstOrNull { l -> b[l[0]] != EMPTY && b[l[0]] == b[l[1]] && b[l[0]] == b[l[2]] }

    /** ऐसी चाल जिससे [who] अभी जीत जाए */
    fun winningMove(b: IntArray, who: Int): Int? = legal(b).firstOrNull { c -> winner(b.copyOf().also { it[c] = who }) == who }

    class Choice(val cell: Int, val why: String)

    /** DK की चाल - हमेशा [legal] में से */
    fun choose(b: IntArray, me: Int, level: Level, rnd: Random = Random.Default): Choice? {
        val moves = legal(b)
        if (moves.isEmpty()) return null
        val foe = 3 - me
        if (level == Level.EASY && rnd.nextInt(100) < 65) return Choice(moves.random(rnd), "कोई भी खाली खाना")
        winningMove(b, me)?.let { return Choice(it, "इससे मेरी लाइन पूरी होती है") }
        winningMove(b, foe)?.let { return Choice(it, "यहाँ आपकी लाइन रोकनी ज़रूरी है") }
        if (level == Level.HARD) {
            var best = moves.first(); var bestScore = Int.MIN_VALUE
            for (c in moves) {
                val s = -negamax(b.copyOf().also { it[c] = me }, foe, 1)
                if (s > bestScore || (s == bestScore && rnd.nextBoolean())) { bestScore = s; best = c }
            }
            return Choice(best, if (bestScore > 0) "यहाँ से जीत पक्की बनती है" else "सबसे सुरक्षित खाना यही है")
        }
        if (4 in moves) return Choice(4, "बीच का खाना सबसे मज़बूत है")
        val corners = moves.filter { it in intArrayOf(0, 2, 6, 8) }
        if (corners.isNotEmpty()) return Choice(corners.random(rnd), "कोना अच्छा रहता है")
        return Choice(moves.random(rnd), "बचा हुआ खाना")
    }

    /** [who] की बारी: + = who जीतेगा, - = हारेगा, 0 = बराबरी (जल्दी जीत बेहतर) */
    private fun negamax(b: IntArray, who: Int, depth: Int): Int {
        val w = winner(b)
        if (w == DRAW) return 0
        if (w != 0) return if (w == who) 10 - depth else depth - 10
        var best = Int.MIN_VALUE
        for (c in b.indices) if (b[c] == EMPTY) {
            b[c] = who
            best = maxOf(best, -negamax(b, 3 - who, depth + 1))
            b[c] = EMPTY
        }
        return best
    }

    fun cellName(c: Int): String {
        val r = when (c / 3) { 0 -> "ऊपर"; 1 -> "बीच"; else -> "नीचे" }
        val col = when (c % 3) { 0 -> "बाएँ"; 1 -> "बीच"; else -> "दाएँ" }
        return if (c == 4) "बीच का खाना" else "$r $col"
    }
}

/** कठिनाई (मालिक: "आसान, मध्यम, कठिन") */
enum class Level(val hi: String) {
    EASY("आसान"), MEDIUM("मध्यम"), HARD("कठिन");
    companion object { fun of(s: String?) = values().firstOrNull { it.name == s } ?: MEDIUM }
}
