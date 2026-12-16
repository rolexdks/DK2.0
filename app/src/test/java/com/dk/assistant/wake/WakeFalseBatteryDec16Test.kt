package com.dk.assistant.wake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 16 दिसंबर 2026 (मालिक): "बिना हे डीके बोले DK अपने-आप चालू हो जाता है" + "वेक वर्ड चालू रहे तो भी बैटरी कम खाए".
 */
class WakeFalseBatteryDec16Test {
    private fun f(p: String) = listOf(File("src/main/$p"), File("app/src/main/$p")).first { it.exists() }
    private fun src(n: String) = f("java/com/dk/assistant/$n").readText()

    @Test fun decider_runBrokenBySilence_noStaleWake() {
        val d = WakeRules.Decider()
        // पहली बात के आख़िरी 2 ऊँचे कदम
        assertFalse(d.hit(0.9f, 0.7f, 1_000, need = 3))
        assertFalse(d.hit(0.9f, 0.7f, 1_080, need = 3))
        d.breakRun()                                  // चुप्पी (gate बंद)
        // दूसरी बात का सिर्फ़ 1 ऊँचा कदम = जागना नहीं (पहले यही "लगातार 3" बन जाता था)
        assertFalse("पुरानी गिनती मिट गई", d.hit(0.9f, 0.7f, 5_000, need = 3))
        assertFalse(d.hit(0.9f, 0.7f, 5_080, need = 3))
        assertTrue("असली लगातार 3 = जागो", d.hit(0.9f, 0.7f, 5_160, need = 3))
    }

    @Test fun midSense_needsFourSteps() {
        assertEquals(4, WakeRules.Sense.MID.need)
        assertEquals(0.70f, WakeRules.Sense.MID.th, 0.0001f)
        assertTrue(WakeRules.Sense.LOW.need >= WakeRules.Sense.MID.need && WakeRules.Sense.MID.need >= WakeRules.Sense.HIGH.need)
    }

    @Test fun agc_boostsOnlyClearSpeech() {
        assertFalse("शोर-स्तर के पास वाला शोर बोल नहीं", WakeRules.agcSpeech(700.0, 300.0))
        assertTrue("साफ़ बोल", WakeRules.agcSpeech(3_000.0, 300.0))
        val a = WakeRules.Agc()
        val noise = ShortArray(1280) { (if (it % 2 == 0) 300 else -300).toShort() }
        repeat(30) { a.apply(noise.copyOf(), speech = false) }
        assertEquals("शोर पर gain नहीं बढ़ता", 1.0, a.gain, 0.0001)
    }

    @Test fun gate_closesOnSteadyNoise_savesBattery() {
        val g = WakeRules.Gate()
        repeat(10) { g.feed(100.0) }
        assertTrue(g.feed(1_500.0))                    // पंखा / कूलर चालू
        var closedAt = -1
        for (i in 0 until 2_000) { g.feed(1_500.0); if (!g.open) { closedAt = i; break } }
        assertTrue("लगातार एक जैसा शोर = gate आख़िर बंद (मॉडल रुके)", closedAt > 0)
        assertTrue("8 सेकंड से पहले नहीं (असली बोल नहीं कटता)", closedAt * 80 >= WakeRules.LONG_OPEN_MS)
        // शोर के ऊपर ज़ोर से बोला = फिर खुलता है
        repeat(30) { g.feed(1_500.0) }
        assertTrue(g.feed(6_000.0))
    }

    @Test fun gate_shortSpeech_unchanged() {
        val g = WakeRules.Gate()
        repeat(10) { g.feed(50.0) }
        assertTrue(g.feed(3_000.0))
        repeat(12) { g.feed(3_000.0) }                  // ~1 s का "हे डीके"
        assertTrue(g.open)
        assertTrue(g.openMs < WakeRules.LONG_OPEN_MS)
    }

    @Test fun warmBudget_backsOffWhenWasted() {
        val b = WakeRules.WarmBudget()
        assertTrue(b.ok(0))
        b.used(0)
        assertFalse(b.ok(10_000))
        assertTrue(b.ok(WakeRules.WARM_GAP_MS))
        b.used(WakeRules.WARM_GAP_MS)                 // पहली आहट बेकार गई
        assertEquals(1, b.wasted)
        assertFalse("बेकार आहट = अगला इंतज़ार दोगुना", b.ok(WakeRules.WARM_GAP_MS * 2))
        assertTrue(b.ok(WakeRules.WARM_GAP_MS * 3))
        repeat(20) { b.used(Long.MAX_VALUE / 4) }
        assertEquals("अधिकतम 10 मिनट", WakeRules.WARM_MAX_GAP_MS, b.gapMs())
        b.hit()
        assertEquals(0, b.wasted)
        assertEquals("असली हे डीके = फिर 45 s", WakeRules.WARM_GAP_MS, b.gapMs())
    }

    @Test fun restart_noAutoLiveWhenWakeWordOn() {
        assertFalse("वेक वर्ड चालू = Live अपने-आप नहीं", WakeRules.resumeLiveOnStart(liveMode = true, wakeOn = true))
        assertTrue("वेक वर्ड बंद = पहले जैसा", WakeRules.resumeLiveOnStart(liveMode = true, wakeOn = false))
        assertFalse(WakeRules.resumeLiveOnStart(liveMode = false, wakeOn = false))
    }

    @Test fun wiring() {
        val ww = src("wake/WakeWord.kt")
        assertTrue(ww.contains("dec.breakRun()"))
        assertTrue(ww.contains("WakeRules.agcSpeech(lv, gate.floor)"))
        assertFalse("शोर पर हमेशा gain नहीं", ww.contains("agc.apply(x, true)"))
        assertTrue(ww.contains("warmBudget.ok(now)") && ww.contains("warmBudget.used(now)") && ww.contains("warmBudget.hit()"))
        val svc = src("DKAccessibilityService.kt")
        assertTrue(svc.contains("WakeRules.resumeLiveOnStart(Prefs.liveMode(this)"))
        assertTrue(svc.contains("if (resumeLive) startLive() else ensureLoop()"))
        assertFalse(svc.contains("if (Prefs.liveMode(this)) startLive() else ensureLoop()"))
    }
}
