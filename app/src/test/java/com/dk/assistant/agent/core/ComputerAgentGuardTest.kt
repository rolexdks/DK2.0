package com.dk.assistant.agent.core

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 16 दिसंबर 2026 (DK कंप्यूटर एजेंट ऑडिट): असर की जाँच (बेअसर कदम / वही स्क्रीन पर वही कदम / आगे-पीछे loop),
 * x,y की जाँच + screenshot का पैमाना, Pause/Resume, और AgentRunner / ComputerAgent / DKAccessibilityService में जुड़ाव.
 */
class ComputerAgentGuardTest {
    private fun click(id: Int) = JSONObject().put("type", "click").put("id", id)
    private val screenA = ProgressGuard.screenSig("com.app", "[0] Button \"Search\" @540,200\n[1] EditText \"\" @540,120")
    private val screenB = ProgressGuard.screenSig("com.app", "[0] Text \"Results\" @540,200\n[1] Button \"Play\" @540,900")

    // ---------------------------------------------------------------- ProgressGuard: असर की जाँच
    @Test fun clickThatChangesScreenIsOk() {
        val g = ProgressGuard()
        val k = ProgressGuard.keyOf(listOf(click(0)))
        assertEquals(ProgressGuard.Verdict.OK, g.record(screenA, k, true, false, screenB).verdict)
    }

    @Test fun okResultButSameScreenIsNoEffectAndToldToAi() {
        val g = ProgressGuard()
        val o = g.record(screenA, ProgressGuard.keyOf(listOf(click(0))), true, false, screenA)
        assertEquals(ProgressGuard.Verdict.NO_EFFECT, o.verdict)
        assertTrue(o.note.contains("NO EFFECT")); assertTrue(o.note.contains("Do NOT repeat"))
    }

    @Test fun sameActionOnSameScreenThreeTimesStops() {
        // duplicate-action prevention: स्क्रीन वही, कदम वही - तीसरी बार में रुको
        val g = ProgressGuard()
        val k = ProgressGuard.keyOf(listOf(click(0)))
        assertNotEquals(ProgressGuard.Verdict.STOP, g.record(screenA, k, true, false, screenA).verdict)
        assertNotEquals(ProgressGuard.Verdict.STOP, g.record(screenA, k, true, false, screenA).verdict)
        val third = g.record(screenA, k, true, false, screenA)
        assertEquals(ProgressGuard.Verdict.STOP, third.verdict)
        assertTrue(third.note.isNotBlank())
    }

    @Test fun sameIdOnDifferentScreensIsNotStuck() {
        // पुरानी गलती (Stuck का maxSame) दोबारा नहीं: अलग स्क्रीन पर वही id = सामान्य काम
        val g = ProgressGuard()
        val k = ProgressGuard.keyOf(listOf(click(3)))
        repeat(6) { i ->
            val before = ProgressGuard.screenSig("com.app", "screen $i")
            val after = ProgressGuard.screenSig("com.app", "screen ${i + 1}")
            assertEquals(ProgressGuard.Verdict.OK, g.record(before, k, true, false, after).verdict)
        }
    }

    @Test fun failedActionIsNotCountedAsNoEffect() {
        // ERROR वाला कदम = पुराना Stuck / HonestGuard संभालता है; यहाँ "बेअसर" नहीं गिनते
        val g = ProgressGuard()
        val o = g.record(screenA, ProgressGuard.keyOf(listOf(click(9))), true, true, screenA)
        assertEquals(ProgressGuard.Verdict.OK, o.verdict)
    }

    @Test fun pingPongLoopBetweenTwoScreensStops() {
        // unexpected loop: A -> B -> A -> B ... (हर बार अलग कदम, फिर भी प्रगति नहीं)
        val g = ProgressGuard()
        var v = ProgressGuard.Verdict.OK
        val seq = listOf(screenB, screenA, screenB, screenA, screenB, screenA)
        seq.forEachIndexed { i, after ->
            val before = if (after == screenA) screenB else screenA
            v = g.record(before, "step$i", true, false, after).verdict
        }
        assertEquals(ProgressGuard.Verdict.STOP, v)
    }

    @Test fun passiveActionsAreIgnoredAndScrollIsEffectful() {
        assertEquals("", ProgressGuard.keyOf(listOf(JSONObject().put("type", "look"), JSONObject().put("type", "wait").put("ms", 500))))
        assertTrue(ProgressGuard.effectful(listOf(JSONObject().put("type", "scroll").put("direction", "down"))))
        assertTrue(ProgressGuard.effectful(listOf(JSONObject().put("type", "back"))))
        assertFalse(ProgressGuard.effectful(listOf(JSONObject().put("type", "open_app").put("name", "YouTube"))))
        val steps = JSONObject().put("type", "steps").put("steps", org.json.JSONArray().put(click(1)))
        assertTrue(ProgressGuard.effectful(listOf(steps)))
    }

    @Test fun clockTickDoesNotLookLikeScreenChange() {
        val a = ProgressGuard.screenSig("com.app", "[0] Text \"10:41\"\n[1] Button \"OK\"")
        val b = ProgressGuard.screenSig("com.app", "[0] Text \"10:42\"\n[1] Button \"OK\"")
        assertEquals(a, b)
        assertNotEquals(a, ProgressGuard.screenSig("com.other", "[0] Text \"10:42\"\n[1] Button \"OK\""))
    }

    @Test fun typedTextKeyDependsOnText() {
        val t1 = JSONObject().put("type", "type").put("id", 1).put("text", "lofi")
        val t2 = JSONObject().put("type", "type").put("id", 1).put("text", "bhajan")
        assertNotEquals(ProgressGuard.keyOf(listOf(t1)), ProgressGuard.keyOf(listOf(t2)))
    }

    // ---------------------------------------------------------------- TapGuard: x,y + screenshot पैमाना
    @Test fun coordinatesInsideScreenPass() {
        assertEquals(540f to 1200f, TapGuard.fit(540f, 1200f, 1080, 2400))
    }

    @Test fun badCoordinatesRejected() {
        assertNull(TapGuard.fit(-500f, 100f, 1080, 2400))
        assertNull(TapGuard.fit(100f, 9000f, 1080, 2400))
        assertNull(TapGuard.fit(Float.NaN, 100f, 1080, 2400))
        assertNull(TapGuard.fit(100f, 100f, 0, 0))
    }

    @Test fun edgeCoordinatesClampedNotNegative() {
        val p = TapGuard.fit(-3f, 1f, 1080, 2400)
        assertNotNull(p); assertTrue(p!!.first >= 1f); assertTrue(p.second >= 1f)
        val q = TapGuard.fit(1085f, 100f, 1080, 2400)!!
        assertTrue(q.first <= 1079f)
    }

    @Test fun shotNoteTellsRealScaleToAi() {
        val n = TapGuard.shotNote(1080, 2400)
        assertTrue(n.contains("540x1200")); assertTrue(n.contains("1080x2400")); assertTrue(n.contains("2.00"))
        assertEquals("", TapGuard.shotNote(0, 0))
    }

    // ---------------------------------------------------------------- PauseGate
    @Test fun pauseHoldsUntilResume() = runBlocking {
        val g = PauseGate()
        assertFalse(g.await(10))        // pause नहीं = तुरंत आगे
        g.pause()
        val waiter = async { g.await(10) }
        delay(80)
        assertFalse(waiter.isCompleted)   // रुका हुआ
        g.resume()
        assertTrue(withTimeout(1000) { waiter.await() })
        assertTrue(g.pausedMs > 0)
    }

    @Test fun pausedWaitIsCancellable() = runBlocking {
        val g = PauseGate(); g.pause()
        val waiter = async { g.await(10) }
        delay(40); waiter.cancel()
        delay(40)
        assertTrue(waiter.isCancelled)   // Stop = Pause में भी तुरंत बाहर
    }

    // ---------------------------------------------------------------- जुड़ाव (असली code में लगा है)
    private fun src(p: String) = File("src/main/java/com/dk/assistant/$p").readText()

    @Test fun agentRunnerUsesProgressGuardAndShotNote() {
        val s = src("AgentRunner.kt")
        assertTrue(s.contains("ProgressGuard()"))
        assertTrue(s.contains("progress.record("))
        assertTrue(s.contains("TapGuard.shotNote("))
        assertTrue(s.contains("ComputerSession.gate.await()"))
        // OTP / कार्ड अंक AI-log में छिपे
        assertTrue(s.contains("AppAgent.mask(resp.toString())"))
    }

    @Test fun computerPhoneTaskReportsFailure() {
        val s = src("ComputerAgent.kt")
        assertTrue(s.contains("val failBefore = DKState.failedAt"))
        assertTrue(s.contains("ERROR: phone agent could not finish"))
        assertTrue(s.contains("ComputerSession.gate.await()"))
    }

    @Test fun accessibilityTapIsGuardedAndNoBlindStaleTap() {
        val s = src("DKAccessibilityService.kt")
        assertTrue(s.contains("TapGuard.fit("))
        assertTrue(s.contains("ERROR_STALE"))
        // अब भी सिर्फ़ एक ही AccessibilityService (कोई दूसरी नहीं बनी)
        val services = File("src/main/java").walkTopDown().filter { it.extension == "kt" }
            .count { Regex(":\\s*AccessibilityService\\(\\)").containsMatchIn(it.readText()) }
        assertEquals(1, services)
    }
}
