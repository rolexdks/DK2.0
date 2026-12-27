package com.dk.assistant.studio

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 27 दिसंबर 2026 (मालिक: "app माँगने पर पहले छोटा plan दिखाओ") */
class StudioPlanTest {
    @After fun clear() { StudioPlan.pending = null }

    @Test fun yesNo() {
        listOf("हाँ", "हां बनाओ", "ok", "Yes", "ठीक है", "haan bana do").forEach { assertTrue(it, StudioPlan.isYes(it)) }
        listOf("todo ऐप बनाओ", "नहीं", "हाँ नहीं", "", "एक बहुत लंबी नई बात जिसमें हाँ भी है पर यह नया काम है").forEach { assertFalse(it, StudioPlan.isYes(it)) }
        listOf("नहीं", "रद्द करो", "no").forEach { assertTrue(it, StudioPlan.isNo(it)) }
        assertFalse(StudioPlan.isNo("हाँ"))
    }

    @Test fun planText() {
        val t = StudioPlan.text("Android नेटिव notes ऐप बनाओ")
        assertTrue(t.contains("योजना"))
        assertTrue(t.contains(StudioCore.Kind.ANDROID.hi))
        assertTrue(t.contains("MainActivity.kt"))
        assertTrue(t.contains("GitHub Actions"))
        assertTrue(t.contains("हाँ"))
        assertTrue(StudioPlan.text("todo वेब ऐप बनाओ").contains("index.html"))
    }

    @Test fun answerStartsOnlyAfterYes() {
        var started: String? = null
        assertNull("योजना नहीं = पुराना रास्ता", StudioPlan.answer("हाँ") { started = it.request; null })
        StudioPlan.offer("todo ऐप", StudioSession.WHO_CODER)
        assertNull("दूसरी बात = पुराना रास्ता", StudioPlan.answer("मौसम कैसा है") { started = it.request; null })
        assertNull(started)
        val r = StudioPlan.answer("हाँ") { started = it.request; null }
        assertEquals("todo ऐप", started)
        assertEquals(StudioRoute.STARTED_CODER to true, r)
        assertNull(StudioPlan.pending)
        StudioPlan.offer("x ऐप", StudioSession.WHO_COMPUTER)
        assertTrue(StudioPlan.answer("रद्द") { error("नहीं बनना चाहिए") }!!.first.contains("रद्द"))
        assertNull(StudioPlan.pending)
        StudioPlan.offer("y", StudioSession.WHO_COMPUTER, now = 0L)
        assertNull("पुरानी योजना", StudioPlan.waiting())
    }

    @Test fun wiring() {
        val f = { n: String -> java.io.File("src/main/java/com/dk/assistant/$n").readText() }
        assertTrue(f("studio/StudioLink.kt").contains("Act.BUILD -> StudioPlan.offer("))
        assertTrue(f("studio/StudioLink.kt").contains("StudioPlan.answer(raw)"))
        assertTrue(f("CodingActivity.kt").contains("StudioPlan.offer(want"))
        assertTrue(f("ComputerActivity.kt").contains("StudioPlan.offer(want"))
    }
}
