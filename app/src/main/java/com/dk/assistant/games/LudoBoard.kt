package com.dk.assistant.games

/**
 * 15x15 Ludo बोर्ड के खाने (कॉलम, पंक्ति). लाल ऊपर-बाएँ, हरा ऊपर-दाएँ, पीला नीचे-दाएँ, नीला नीचे-बाएँ.
 * [TRACK] का 0 = लाल की शुरुआत (1,6); हर रंग की शुरुआत 13 खाने आगे. Pure (JUnit से जाँचा).
 */
object LudoBoard {
    const val N = 15
    val TRACK: List<Pair<Int, Int>> = buildList {
        for (c in 1..5) add(c to 6)
        for (r in 5 downTo 0) add(6 to r)
        add(7 to 0); add(8 to 0)
        for (r in 1..5) add(8 to r)
        for (c in 9..14) add(c to 6)
        add(14 to 7); add(14 to 8)
        for (c in 13 downTo 9) add(c to 8)
        for (r in 9..14) add(8 to r)
        add(7 to 14); add(6 to 14)
        for (r in 13 downTo 9) add(6 to r)
        for (c in 5 downTo 0) add(c to 8)
        add(0 to 7); add(0 to 6)
    }

    /** रंगीन रास्ता: rel 51..55 */
    fun lane(color: Int, step: Int): Pair<Int, Int> = when (color) {
        0 -> step to 7
        1 -> 7 to step
        2 -> (14 - step) to 7
        else -> 7 to (14 - step)
    }

    /** घर (yard) का कोना: ऊपर-बाएँ खाना */
    fun yardCorner(color: Int): Pair<Int, Int> = when (color) { 0 -> 0 to 0; 1 -> 9 to 0; 2 -> 9 to 9; else -> 0 to 9 }

    /** घर में गोटी t की जगह (खाने के बीच का बिंदु, खानों में) */
    fun yardSpot(color: Int, t: Int): Pair<Float, Float> {
        val (c, r) = yardCorner(color)
        return (c + 1.75f + (t % 2) * 2.5f) to (r + 1.75f + (t / 2) * 2.5f)
    }

    /** गोटी की जगह का बीच (खानों में). [HOME] = बीच के त्रिकोण में अपने रंग की ओर */
    fun spot(color: Int, rel: Int, token: Int): Pair<Float, Float> = when {
        rel == Ludo.YARD -> yardSpot(color, token)
        rel <= Ludo.LAST_MAIN -> TRACK[(Ludo.startAbs(color) + rel) % Ludo.TRACK].let { (c, r) -> c + 0.5f to r + 0.5f }
        rel < Ludo.HOME -> lane(color, rel - Ludo.LAST_MAIN).let { (c, r) -> c + 0.5f to r + 0.5f }
        else -> when (color) { 0 -> 6.6f to 7.5f; 1 -> 7.5f to 6.6f; 2 -> 8.4f to 7.5f; else -> 7.5f to 8.4f }
    }
}
