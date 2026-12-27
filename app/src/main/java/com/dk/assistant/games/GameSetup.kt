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
