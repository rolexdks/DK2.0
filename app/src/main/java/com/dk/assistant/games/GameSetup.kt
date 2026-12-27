package com.dk.assistant.games

/**
 * 27 दिसंबर 2026 (मालिक: "हर game में चुनाव: DK के साथ या friend के साथ, एक ही फ़ोन पर; चार खिलाड़ी वाले खेल में
 * खाली जगह पर DK खेले"). कौन-सी कुर्सी इंसान, कौन DK - Pure.
 */
enum class GameKind(val id: String, val title: String, val sub: String, val minSeats: Int, val maxSeats: Int) {
    LUDO("ludo", "Ludo", "2-4 खिलाड़ी • पासा, गोटी, काटना", 2, 4),
    SNAKE("snake", "साँप-सीढ़ी", "2-4 खिलाड़ी • सीढ़ी चढ़ो, साँप से बचो", 2, 4),
    TTT("ttt", "Tic-Tac-Toe (शून्य-काटा)", "2 खिलाड़ी • तीन एक लाइन में", 2, 2);
    companion object { fun of(id: String?) = values().firstOrNull { it.id == id } }
}

enum class Mode(val hi: String) { DK("DK के साथ"), FRIEND("दोस्त के साथ") }

class Seat(val index: Int, val human: Boolean, val name: String)

object GameSetup {
    /** DK के साथ = 1 इंसान; दोस्त के साथ = कम-से-कम 2 इंसान (कुर्सियों से ज़्यादा नहीं) */
    fun humans(mode: Mode, seats: Int, wanted: Int): Int = when (mode) {
        Mode.DK -> 1
        Mode.FRIEND -> wanted.coerceIn(2, seats.coerceAtLeast(2))
    }

    /** इंसान पहले, बची कुर्सियों पर DK */
    fun seats(kind: GameKind, seats: Int, humans: Int): List<Seat> {
        val n = seats.coerceIn(kind.minSeats, kind.maxSeats)
        val h = humans.coerceIn(1, n)
        val dks = n - h
        var dkNo = 0
        return (0 until n).map { i ->
            if (i < h) Seat(i, true, if (h == 1) "आप" else "खिलाड़ी ${i + 1}")
            else { dkNo++; Seat(i, false, if (dks == 1) "DK" else "DK $dkNo") }
        }
    }
}

/**
 * 27 दिसंबर 2026 (मालिक: "2, 3 या 4 खिलाड़ी; हर खिलाड़ी का नाम लिखने / बदलने का विकल्प; हर खिलाड़ी इंसान है या DK; नाम याद रहें;
 * 'दोस्त के साथ' में कोई DK नहीं चुना तो DK कोई चाल न चले"). Pure - Ludo / साँप-सीढ़ी की कुर्सियाँ.
 */
object SeatPlan {
    /** [mode] बदलने पर हर कुर्सी का शुरुआती रूप: DK के साथ = पहली इंसान, बाकी DK; दोस्त के साथ = सब इंसान */
    fun defaultDk(mode: Mode, i: Int): Boolean = mode == Mode.DK && i > 0

    /** खाली नाम पर अपने-आप वाला नाम (पुराने [GameSetup.seats] जैसा) */
    fun defaultName(dk: List<Boolean>, i: Int): String {
        val humans = dk.count { !it }; val dks = dk.size - humans
        return if (!dk[i]) { if (humans == 1) "आप" else "खिलाड़ी ${dk.take(i + 1).count { !it }}" }
        else { if (dks == 1) "DK" else "DK ${dk.take(i + 1).count { it }}" }
    }

    /** कम-से-कम एक इंसान (सब DK हों तो पहली कुर्सी इंसान) */
    fun fix(dk: List<Boolean>): List<Boolean> = if (dk.isNotEmpty() && dk.all { it }) listOf(false) + dk.drop(1) else dk

    /** नाम + इंसान / DK से कुर्सियाँ. नाम छोटा-साफ़ (24 अक्षर तक) */
    fun seats(kind: GameKind, n0: Int, names: List<String?>, dk0: List<Boolean>): List<Seat> {
        val n = n0.coerceIn(kind.minSeats, kind.maxSeats)
        val dk = fix((0 until n).map { dk0.getOrElse(it) { it > 0 } })
        return (0 until n).map { i ->
            val nm = names.getOrNull(i)?.replace(Regex("\\s+"), " ")?.trim()?.take(MAX_NAME)
            Seat(i, !dk[i], if (nm.isNullOrEmpty()) defaultName(dk, i) else nm)
        }
    }

    /** कुर्सी i किस कोने / रंग पर: 0 ऊपर-बाएँ लाल, 1 ऊपर-दाएँ हरा, 2 नीचे-दाएँ पीला, 3 नीचे-बाएँ नीला. 2 = तिरछे आमने-सामने */
    fun corner(n: Int, i: Int): Int = Ludo.colorsFor(n)[i]

    const val MAX_NAME = 24
}

/** 27 दिसंबर 2026 (मालिक: "पासे का अंक सचमुच यादृच्छिक हो, DK के लिए भी"): हर फेंक [java.security.SecureRandom] से - कोई तय क्रम / seed नहीं */
object GameDice {
    private val sr = java.security.SecureRandom()
    fun roll(): Int = sr.nextInt(6) + 1
}

/** 27 दिसंबर 2026 (मालिक: "सभी खिलाड़ियों के डिब्बों पर नाम और स्थान - पहला, दूसरा..."): Pure */
object GameRank {
    val WORDS = listOf("पहला", "दूसरा", "तीसरा", "चौथा")

    /** Ludo: विजेता पहला, फिर पहुँची गोटियाँ और कुल आगे बढ़े कदम. लौटाता है: कुर्सी -> स्थान (0 = पहला) */
    fun ludo(s: Ludo.State, winnerColor: Int?): IntArray {
        val order = s.colors.indices.sortedWith(compareByDescending<Int> { if (s.colors[it] == winnerColor) 1 else 0 }
            .thenByDescending { s.finished(s.colors[it]) }
            .thenByDescending { i -> s.pos[s.colors[i]].sumOf { maxOf(0, it + 1) } })
        return IntArray(s.colors.size).also { r -> order.forEachIndexed { place, seat -> r[seat] = place } }
    }

    /** साँप-सीढ़ी: विजेता पहला, फिर जो आगे है */
    fun snake(pos: IntArray, winner: Int?): IntArray {
        val order = pos.indices.sortedWith(compareByDescending<Int> { if (it == winner) 1 else 0 }.thenByDescending { pos[it] })
        return IntArray(pos.size).also { r -> order.forEachIndexed { place, seat -> r[seat] = place } }
    }
}
