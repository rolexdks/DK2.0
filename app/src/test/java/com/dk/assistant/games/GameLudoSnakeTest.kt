package com.dk.assistant.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 27 दिसंबर 2026 (मालिक: Ludo / साँप-सीढ़ी सुधार) - खिलाड़ी-नाम, कोने, पासा, स्थान, Live नोट, आवाज़ें, पुराना बटन हटा */
class GameLudoSnakeTest {
    @Test fun seatPlanNamesAndKinds() {
        val s = SeatPlan.seats(GameKind.LUDO, 3, listOf("  राम  ", "", null), listOf(false, true, false))
        assertEquals(3, s.size)
        assertEquals("राम", s[0].name)
        assertEquals("DK", s[1].name); assertFalse(s[1].human)
        assertEquals("खिलाड़ी 2", s[2].name); assertTrue(s[2].human)
        // सब DK चुने = पहला इंसान (कम-से-कम एक)
        assertTrue(SeatPlan.seats(GameKind.SNAKE, 2, emptyList(), listOf(true, true))[0].human)
        // दोस्त के साथ = कोई DK नहीं
        assertTrue((0 until 4).none { SeatPlan.defaultDk(Mode.FRIEND, it) })
        assertEquals(listOf(false, true, true, true), (0 until 4).map { SeatPlan.defaultDk(Mode.DK, it) })
        // लंबा नाम कटे
        assertEquals(SeatPlan.MAX_NAME, SeatPlan.seats(GameKind.LUDO, 2, listOf("क".repeat(60)), listOf(false, false))[0].name.length)
        assertEquals(4, SeatPlan.seats(GameKind.LUDO, 9, emptyList(), emptyList()).size)
    }

    @Test fun twoPlayersSitDiagonal() {
        assertEquals(0, SeatPlan.corner(2, 0)); assertEquals(2, SeatPlan.corner(2, 1))
        assertEquals(listOf(0, 1, 2, 3), (0 until 4).map { SeatPlan.corner(4, it) })
        assertEquals(3, (0 until 3).map { SeatPlan.corner(3, it) }.toSet().size)
    }

    @Test fun diceIsInRangeAndNotFixed() {
        val n = IntArray(7)
        repeat(6000) { n[GameDice.roll()]++ }
        assertEquals(0, n[0])
        for (v in 1..6) assertTrue("हर अंक आए: $v=${n[v]}", n[v] in 700..1300)
        val seq = List(30) { GameDice.roll() }
        assertTrue("तय क्रम नहीं", seq.toSet().size > 2)
    }

    @Test fun ranks() {
        assertEquals(listOf(1, 0, 2), GameRank.snake(intArrayOf(40, 100, 12), 1).toList())
        val st = Ludo.State.new(Ludo.colorsFor(2))
        val r = GameRank.ludo(st, st.colors[1])
        assertEquals(0, r[1]); assertEquals(1, r[0])
        assertEquals("पहला", GameRank.WORDS[0])
    }

    @Test fun liveRouteAndNotes() {
        assertEquals(GameLiveRules.Route.MUTE, GameLiveRules.route(false, true, true))
        assertEquals(GameLiveRules.Route.LIVE, GameLiveRules.route(true, true, true))
        assertEquals(GameLiveRules.Route.LOCAL, GameLiveRules.route(true, false, true))
        assertTrue(GameLiveRules.banner(GameLiveRules.Route.LOCAL, false, false)!!.contains("इंटरनेट नहीं"))
        assertNull(GameLiveRules.banner(GameLiveRules.Route.MUTE, true, true))
        val seats = SeatPlan.seats(GameKind.SNAKE, 2, listOf("राम", ""), listOf(false, true))
        val u = GameLiveRules.update(GameKind.SNAKE, seats, GameLiveRules.snakeBoard(intArrayOf(5, 0)) { seats[it].name }, "राम rolled 5", "DK", true)
        assertTrue(u.contains("square 5")); assertTrue(u.contains("Next turn: DK")); assertTrue(u.endsWith("SPEAK"))
        assertTrue(GameLiveRules.update(GameKind.SNAKE, seats, "", "x", null, false).endsWith("SILENT"))
        val friends = SeatPlan.seats(GameKind.LUDO, 2, emptyList(), listOf(false, false))
        assertTrue(GameLiveRules.intro(GameKind.LUDO, friends, Level.EASY).contains("never take a turn"))
        val lb = GameLiveRules.ludoBoard(Ludo.State.new(Ludo.colorsFor(2))) { friends[it].name }
        assertTrue(lb.contains("in yard"))
    }

    @Test fun soundsExist() { GameSfx.Kind.values().forEach { assertTrue(it.name, GameSfx.make(it).isNotEmpty()) } }

    @Test fun tableFitsSmallPhoneAndTablet() {
        for ((w, h, d) in listOf(Triple(720, 1000, 2f), Triple(1080, 1500, 2.75f), Triple(1600, 2100, 2f), Triple(2560, 1300, 2f))) {
            val (box, side) = GameTable.sizes(w, h, d)
            assertTrue("$w x $h", side > 0 && side <= w && side + 2 * box <= h)
            assertTrue(box >= (44 * d).toInt())
        }
    }

    @Test fun playScreenUsesCornerDiceAndNoAutoMove() {
        val play = File("src/main/java/com/dk/assistant/games/GamePlayActivity.kt").readText()
        assertFalse("बड़ा पासा-बटन हटा", play.contains("button(a, \"पासा फेंकें\"") || play.contains("diceTv"))
        assertTrue(play.contains("GameDice.roll()"))
        assertTrue(play.contains("DiceBox("))
        assertFalse("इंसान की अकेली चाल अपने-आप नहीं", play.contains("legal.size == 1"))
        assertTrue(play.contains("\"फिर खेलो\""))
        assertTrue(play.contains("talk.close()"))
    }
}
