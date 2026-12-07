package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 7 दिसंबर 2026: स्पीड रिपोर्ट - हर काम का चरण-वार समय */
class SpeedReportTest {
    @Before fun clean() = SpeedReport.clear()

    @Test fun stagesOfOneTask() {
        val now = System.currentTimeMillis()
        val r = SpeedReport.begin("YouTube पर गाना चलाओ", heardAt = now - 400, now = now)
        SpeedReport.action(now + 100)
        SpeedReport.action(now + 900)            // सिर्फ़ पहली कार्रवाई गिनी जाती है
        SpeedReport.ai(1200); SpeedReport.ai(800)
        SpeedReport.settle(600)
        SpeedReport.verify(300)
        SpeedReport.path("बिना AI: youtube_play")
        SpeedReport.end(r, ok = true, now = now + 2600)
        val a = SpeedReport.all().single()
        assertEquals(500, a.firstActionMs)
        assertEquals(3000, a.totalMs)
        assertEquals(2, a.aiCalls); assertEquals(2000, a.aiMs)
        assertEquals(1, a.settles); assertEquals(600, a.settleMs)
        assertEquals(1, a.verifies); assertEquals(300, a.verifyMs)
        assertTrue(SpeedReport.line(a).contains("आवाज़→पहली कार्रवाई 500 ms"))
        assertTrue(SpeedReport.line(a).contains("बिना AI: youtube_play"))
    }

    @Test fun liveTaskJoinsAgent() {
        val now = System.currentTimeMillis()
        val live = SpeedReport.begin("Live: Flipkart में फ़ोन", now = now)
        val agent = SpeedReport.begin("Flipkart में फ़ोन", join = true, now = now + 50)
        assertSame(live, agent)
        SpeedReport.end(live, now = now + 7000)       // Live 7 s बाद लौटा - एजेंट अभी चल रहा
        assertTrue(SpeedReport.all().isEmpty())
        SpeedReport.ai(900)
        SpeedReport.end(agent, now = now + 12_000)
        assertEquals(12_000, SpeedReport.all().single().totalMs)
        assertEquals(1, SpeedReport.all().single().aiCalls)
    }

    @Test fun noJoinStartsNew() {
        val now = System.currentTimeMillis()
        val a = SpeedReport.begin("पहला", now = now)
        val b = SpeedReport.begin("दूसरा", join = false, now = now + 10)
        assertTrue(a !== b)
        SpeedReport.end(b, now = now + 20); SpeedReport.end(a, now = now + 30)
        assertEquals(2, SpeedReport.all().size)
    }

    @Test fun geminiTurnsBeforeAndAfter() {
        val now = System.currentTimeMillis()
        SpeedReport.gemini("बोलना खत्म → tool चुना", 900, now)       // काम शुरू होने से पहले
        val r = SpeedReport.begin("Live: टॉर्च जलाओ", now = now + 100)
        SpeedReport.end(r, now = now + 300)
        SpeedReport.gemini("बोलना खत्म → पूरा जवाब", 1500, now + 1500)   // काम के बाद Gemini का जवाब
        val a = SpeedReport.all().single()
        assertEquals(2, a.geminiTurns); assertEquals(2400, a.geminiMs)
    }

    @Test fun keepsLastTwenty() {
        val now = System.currentTimeMillis()
        repeat(25) { i -> SpeedReport.end(SpeedReport.begin("काम $i", join = false, now = now + i), now = now + i + 1) }
        assertEquals(SpeedReport.KEEP, SpeedReport.all().size)
        assertTrue(SpeedReport.all().first().label == "काम 5")
        assertTrue(SpeedReport.text().contains("पिछले 20 काम"))
    }

    @Test fun failMarked() {
        val r = SpeedReport.begin("x", join = false)
        SpeedReport.end(r, ok = false)
        assertTrue(SpeedReport.line(SpeedReport.all().single()).contains("गड़बड़"))
    }
}
