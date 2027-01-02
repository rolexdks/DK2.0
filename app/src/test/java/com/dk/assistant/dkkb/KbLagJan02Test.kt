package com.dk.assistant.dkkb

import com.dk.assistant.typewriter.TwPredict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2 जनवरी 2027 (मालिक: "कीबोर्ड टैप पर लैग"): तेज़ सुझाव, नतीजे वही */
class KbLagJan02Test {
    private val p = TwPredict(listOf("the", "hello", "help", "India", "Indian", "world", "work"))

    @Test fun mixedCaseBaseStillMatches() {
        assertEquals("India", p.suggest("ind", null).first())
        assertTrue(p.suggest("hel", null).containsAll(listOf("hello", "help")))
    }

    @Test fun learnedAndPairWordsStillCome() {
        repeat(3) { p.learn("kal", "milte") }
        assertEquals("milte", p.suggest("mil", "kal").first())
        assertTrue(p.suggest("wor", null).contains("work"))
    }

    @Test fun hinglishLearnedOrderKept() {
        repeat(5) { p.learn(null, "karna") }
        repeat(2) { p.learn(null, "karte") }
        val out = p.hinglish("kar", listOf("कर"), listOf("karo")) { it }
        assertEquals(listOf("कर", "karna", "\"kar\""), out)
    }

    @Test fun fixAnswerRefreshesAfterLearn() {
        assertEquals("world", p.fix("wrold"))
        assertEquals("world", p.fix("wrold"))
        p.learn(null, "wrold")
        assertEquals(null, p.fix("wrold"))
        p.forget("wrold")
        assertEquals("world", p.fix("wrold"))
    }

    @Test fun manyKeysStayFast() {
        val big = TwPredict((0 until 12000).map { i -> (0..5).map { 'a' + (i * 7 + it * 13) % 26 }.joinToString("") + i })
        val rnd = java.util.Random(3)
        repeat(3000) { big.learn(null, (1..6).map { 'a' + rnd.nextInt(26) }.joinToString("")) }
        val t0 = System.nanoTime()
        repeat(500) { DkWords.suggestions(big, emptyList(), "", "hello wor" + ('a' + it % 26), true, true) }
        val perKeyMs = (System.nanoTime() - t0) / 500 / 1_000_000.0
        assertTrue("per key $perKeyMs ms", perKeyMs < 25.0)
    }
}
