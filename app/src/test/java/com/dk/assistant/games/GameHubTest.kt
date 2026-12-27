package com.dk.assistant.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/** 27 दिसंबर 2026 (मालिक: DK Game Hub) - नियम, सही चालें, DK का चुनाव, कुर्सियाँ */
class GameHubTest {
    // ------------------------------------------------------------------ Tic-Tac-Toe
    @Test fun tttRules() {
        val b = IntArray(9)
        val b1 = TicTacToe.play(b, 4, 1)!!
        assertNull("भरे खाने पर चाल नहीं", TicTacToe.play(b1, 4, 2))
        assertNull(TicTacToe.play(b1, 9, 2))
        assertEquals(1, TicTacToe.winner(intArrayOf(1, 1, 1, 2, 2, 0, 0, 0, 0)))
        assertEquals(TicTacToe.DRAW, TicTacToe.winner(intArrayOf(1, 2, 1, 1, 2, 2, 2, 1, 1)))
        assertTrue("खेल ख़त्म = कोई चाल नहीं", TicTacToe.legal(intArrayOf(1, 1, 1, 2, 2, 0, 0, 0, 0)).isEmpty())
    }

    @Test fun tttDkWinsBlocksAndNeverLosesOnHard() {
        // जीत की चाल
        assertEquals(2, TicTacToe.choose(intArrayOf(2, 2, 0, 1, 1, 0, 0, 0, 0), 2, Level.MEDIUM)!!.cell)
        // रोकने की चाल
        assertEquals(5, TicTacToe.choose(intArrayOf(2, 0, 0, 1, 1, 0, 0, 0, 0), 2, Level.MEDIUM)!!.cell)
        // कठिन: हर तरह की शुरुआत से DK कभी नहीं हारता
        fun all(b: IntArray, turn: Int): Boolean {
            val w = TicTacToe.winner(b)
            if (w != 0) return w != 1
            return if (turn == 1) TicTacToe.legal(b).all { c -> all(TicTacToe.play(b, c, 1)!!, 2) }
            else all(TicTacToe.play(b, TicTacToe.choose(b, 2, Level.HARD, Random(7))!!.cell, 2)!!, 1)
        }
        assertTrue(all(IntArray(9), 1))
        // आसान भी सिर्फ़ सही चाल
        val r = Random(1)
        repeat(200) {
            val b = IntArray(9) { r.nextInt(3) }.also { x -> x[r.nextInt(9)] = 0 }
            val ch = TicTacToe.choose(b, 2, Level.EASY, r) ?: return@repeat
            assertTrue(ch.cell in TicTacToe.legal(b))
        }
    }

    // ------------------------------------------------------------------ साँप-सीढ़ी
    @Test fun snakeLadderRules() {
        assertEquals(38, SnakeLadder.move(0, 1).to)          // सीढ़ी
        assertEquals(6, SnakeLadder.move(10, 6).to)          // साँप
        val over = SnakeLadder.move(97, 5)
        assertTrue(over.blocked); assertEquals(97, over.to)  // सौ से आगे नहीं
        assertTrue(SnakeLadder.move(94, 6).won)
        assertTrue(SnakeLadder.extraTurn(6, 1)); assertFalse(SnakeLadder.extraTurn(6, 3)); assertFalse(SnakeLadder.extraTurn(5, 0))
        assertEquals(0 to 0, SnakeLadder.cellRowCol(1)); assertEquals(1 to 9, SnakeLadder.cellRowCol(11)); assertEquals(9 to 0, SnakeLadder.cellRowCol(100))
        for ((a, b) in SnakeLadder.LADDERS) assertTrue(b > a)
        for ((a, b) in SnakeLadder.SNAKES) assertTrue(b < a)
        assertTrue(SnakeLadder.LADDERS.keys.intersect(SnakeLadder.SNAKES.keys).isEmpty())
    }

    // ------------------------------------------------------------------ Ludo
    @Test fun ludoBoardGeometry() {
        assertEquals(52, LudoBoard.TRACK.size)
        assertEquals(52, LudoBoard.TRACK.toSet().size)
        assertEquals(1 to 6, LudoBoard.TRACK[0]); assertEquals(8 to 1, LudoBoard.TRACK[13])
        assertEquals(13 to 8, LudoBoard.TRACK[26]); assertEquals(6 to 13, LudoBoard.TRACK[39])
        // पास-पास के खाने सटे हुए - असली Ludo की तरह बीच के चौकोर के 4 कोनों पर ही तिरछा कदम
        var diagonal = 0
        for (i in 0 until 52) {
            val (a, b) = LudoBoard.TRACK[i]; val (c, d) = LudoBoard.TRACK[(i + 1) % 52]
            assertEquals("खाना $i", 1, maxOf(Math.abs(a - c), Math.abs(b - d)))
            if (Math.abs(a - c) + Math.abs(b - d) == 2) diagonal++
        }
        assertEquals(4, diagonal)
        // हर रंग का आख़िरी खाना उसके रंगीन रास्ते से सटा
        for (col in 0 until 4) {
            val (a, b) = LudoBoard.TRACK[Ludo.abs(col, Ludo.LAST_MAIN)!!]; val (c, d) = LudoBoard.lane(col, 1)
            assertEquals(1, Math.abs(a - c) + Math.abs(b - d))
        }
    }

    @Test fun ludoRules() {
        val s = Ludo.State.new(Ludo.colorsFor(4))
        assertTrue("छह के बिना बाहर नहीं", Ludo.legal(s, 0, 5).isEmpty())
        assertEquals(listOf(0, 1, 2, 3), Ludo.legal(s, 0, 6))
        val r = Ludo.play(s, 0, 0, 6)!!
        assertEquals(0, r.state.pos[0][0])
        assertNull("गलत चाल = null", Ludo.play(s, 0, 0, 3))
        // ठीक पासा चाहिए
        s.pos[0][1] = 54
        assertFalse(1 in Ludo.legal(s, 0, 3)); assertTrue(1 in Ludo.legal(s, 0, 2))
        assertTrue(Ludo.play(s, 0, 1, 2)!!.reachedHome)
        // काटना: लाल 5 पर, हरा उसी बड़े खाने (abs 5) पर उतरे
        val c = Ludo.State.new(Ludo.colorsFor(4))
        c.pos[0][0] = 5                                 // abs 5
        c.pos[1][0] = 50                                // हरा abs (13+50)%52 = 11 - पहुँच नहीं
        c.pos[3][0] = 16                                // नीला abs (39+16)%52 = 3 → +2 = 5
        val cap = Ludo.play(c, 3, 0, 2)!!
        assertEquals(listOf(0 to 0), cap.captured); assertEquals(Ludo.YARD, cap.state.pos[0][0]); assertTrue(cap.extra)
        // सुरक्षित खाने पर नहीं कटती
        val sf = Ludo.State.new(Ludo.colorsFor(4))
        sf.pos[0][0] = 8; sf.pos[3][0] = 15             // नीला abs 2 → +6 = 8 (तारा)
        assertTrue(Ludo.play(sf, 3, 0, 6)!!.captured.isEmpty())
        assertEquals(listOf(0, 2), Ludo.colorsFor(2))
    }

    @Test fun ludoDkPicksOnlyLegalAndPrefersCapture() {
        val c = Ludo.State.new(Ludo.colorsFor(4))
        c.pos[0][0] = 5; c.pos[3][0] = 16; c.pos[3][1] = 30
        assertEquals(0, Ludo.choose(c, 3, 2, Level.MEDIUM)!!.token)
        assertEquals(0, Ludo.choose(c, 3, 2, Level.HARD)!!.token)
        val r = Random(3)
        repeat(300) {
            val s = Ludo.State.new(Ludo.colorsFor(4))
            for (col in 0 until 4) for (t in 0 until 4) s.pos[col][t] = r.nextInt(-1, 57)
            val d = r.nextInt(1, 7)
            for (lv in Level.values()) {
                val ch = Ludo.choose(s, 1, d, lv, r)
                if (Ludo.legal(s, 1, d).isEmpty()) assertNull(ch) else assertTrue(ch!!.token in Ludo.legal(s, 1, d))
            }
        }
    }

    @Test fun ludoFullDkGameEnds() {
        val r = Random(11)
        var s = Ludo.State.new(Ludo.colorsFor(4))
        var turn = 0; var moves = 0
        while (Ludo.winner(s) == null && moves < 20_000) {
            val col = s.colors[turn]; val d = r.nextInt(1, 7)
            val ch = Ludo.choose(s, col, d, Level.HARD, r)
            var extra = false
            if (ch != null) { val res = Ludo.play(s, col, ch.token, d)!!; s = res.state; extra = Ludo.extraTurn(d, res, 0) }
            if (!extra) turn = (turn + 1) % s.colors.size
            moves++
        }
        assertNotNull("खेल ख़त्म होता है", Ludo.winner(s))
    }

    // ------------------------------------------------------------------ कुर्सियाँ
    @Test fun seatsFillWithDk() {
        val dk = GameSetup.seats(GameKind.LUDO, 4, GameSetup.humans(Mode.DK, 4, 3))
        assertEquals(listOf(true, false, false, false), dk.map { it.human })
        assertEquals(listOf("आप", "DK 1", "DK 2", "DK 3"), dk.map { it.name })
        val fr = GameSetup.seats(GameKind.LUDO, 4, GameSetup.humans(Mode.FRIEND, 4, 2))
        assertEquals(listOf(true, true, false, false), fr.map { it.human })
        assertEquals(2, GameSetup.humans(Mode.FRIEND, 2, 1))
        assertEquals(2, GameSetup.seats(GameKind.TTT, 4, 1).size)
        assertEquals("DK", GameSetup.seats(GameKind.TTT, 2, 1)[1].name)
        assertEquals(Level.MEDIUM, Level.of("x")); assertEquals(Level.HARD, Level.of("HARD"))
    }

    @Test fun wiredIntoApp() {
        val man = File("src/main/AndroidManifest.xml").readText()
        assertTrue(man.contains(".games.GameHubActivity")); assertTrue(man.contains(".games.GamePlayActivity"))
        val main = File("src/main/java/com/dk/assistant/MainActivity.kt").readText()
        assertEquals(2, Regex("games.GameHubActivity::class").findAll(main).count())
        val play = File("src/main/java/com/dk/assistant/games/GamePlayActivity.kt").readText()
        assertTrue("आवाज़ बंद करने का बटन", play.contains("GameVoice.set(a, !GameVoice.on(a))"))
        assertTrue("DK सिर्फ़ सही चाल", play.contains("Ludo.choose(") && play.contains("TicTacToe.choose("))
    }
}
