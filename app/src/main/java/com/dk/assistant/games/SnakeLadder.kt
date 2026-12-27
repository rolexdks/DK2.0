package com.dk.assistant.games

/**
 * 27 दिसंबर 2026 (मालिक: "साँप-सीढ़ी (2-4 खिलाड़ी)"). 1..100 खाने, 0 = अभी बोर्ड के बाहर.
 * नियम: पासे जितना आगे; 100 से आगे जाए तो वहीं रुके (ठीक 100 पर ही जीत); सीढ़ी = ऊपर, साँप का मुँह = नीचे;
 * 6 आए तो एक और बारी (लगातार तीन 6 = बारी ख़त्म). यहाँ चाल चुननी नहीं होती - पासा ही तय करता है,
 * इसलिए कठिनाई सिर्फ़ DK की बातों का अंदाज़ बदलती है, नतीजा नहीं (मालिक को साफ़ बताया).
 */
object SnakeLadder {
    const val END = 100
    /** सीढ़ी: नीचे → ऊपर */
    val LADDERS: Map<Int, Int> = mapOf(1 to 38, 4 to 14, 9 to 31, 21 to 42, 28 to 84, 36 to 44, 51 to 67, 71 to 91, 80 to 100)
    /** साँप: मुँह → पूँछ */
    val SNAKES: Map<Int, Int> = mapOf(16 to 6, 47 to 26, 49 to 11, 56 to 53, 62 to 19, 64 to 60, 87 to 24, 93 to 73, 95 to 75, 98 to 78)

    class Move(val from: Int, val dice: Int, val landed: Int, val to: Int) {
        val ladder get() = to > landed
        val snake get() = to < landed
        val blocked get() = landed == from
        val won get() = to == END
    }

    /** पासे से चाल (हमेशा नियम के अंदर) */
    fun move(from: Int, dice: Int): Move {
        require(dice in 1..6) { "पासा 1-6" }
        val t = from + dice
        if (t > END) return Move(from, dice, from, from)
        val to = LADDERS[t] ?: SNAKES[t] ?: t
        return Move(from, dice, t, to)
    }

    fun extraTurn(dice: Int, sixesInRow: Int): Boolean = dice == 6 && sixesInRow < 3

    /** DK की बात (हर चाल के बाद) */
    fun say(m: Move, who: String): String = when {
        m.won -> "$who ${m.dice} लाकर सौ पर पहुँचे - जीत!"
        m.blocked -> "$who को ${m.dice} आया, पर सौ से आगे नहीं जा सकते, वहीं रुकेंगे"
        m.ladder -> "$who ${m.dice} लाकर ${m.landed} पर सीढ़ी चढ़े, सीधे ${m.to} पर"
        m.snake -> "अरे! $who ${m.landed} पर साँप ने काटा, नीचे ${m.to} पर"
        else -> "$who ${m.dice} चलकर ${m.to} पर"
    }

    /** 10x10 बोर्ड: खाना n (1..100) की पंक्ति (नीचे से 0) और कॉलम (साँप जैसा मोड़) */
    fun cellRowCol(n: Int): Pair<Int, Int> {
        val i = (n - 1).coerceIn(0, 99)
        val row = i / 10
        val col = if (row % 2 == 0) i % 10 else 9 - i % 10
        return row to col
    }
}
