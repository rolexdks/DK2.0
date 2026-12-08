package com.dk.assistant.fx

import com.dk.assistant.Mode
import com.dk.assistant.fx.EdgeGlowRules.Look
import com.dk.assistant.fx.EdgeGlowRules.Pulse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** 7 दिसंबर 2026: 7-रंग वाली चलती Edge Glow (v2) - रंग, Start/End Point की चाल, हालत, झलक, सेटिंग */
class EdgeGlowV2Test {
    private val blue = 0xFF2F6BFF.toInt(); private val cyan = 0xFF00E5FF.toInt(); private val green = 0xFF34FF6B.toInt()
    private val yellow = 0xFFFFE600.toInt(); private val orange = 0xFFFF9500.toInt(); private val pink = 0xFFFF2DCB.toInt()
    private val purple = 0xFFB04DFF.toInt()

    @Test fun sevenColorsInOrder() {
        assertEquals(listOf(blue, cyan, green, yellow, orange, pink, purple), EdgeGlowRules.SEVEN.toList())
        assertEquals(7, EdgeGlowRules.SEVEN.toSet().size)
        val ring = EdgeGlowRules.ringColors(EdgeGlowRules.SEVEN)
        assertEquals("घेरे में जोड़ न दिखे", ring.first(), ring.last())
        assertEquals(EdgeGlowRules.SEVEN.toList(), EdgeGlowRules.palette("rainbow").toList())
        assertEquals(EdgeGlowRules.SEVEN.toList(), EdgeGlowRules.palette("कुछ भी").toList())
    }

    @Test fun lookPerState() {
        assertEquals(Look.OFF, EdgeGlowRules.look(false, true, Mode.SPEAKING))
        assertEquals(Look.OFF, EdgeGlowRules.look(true, false, Mode.IDLE))
        assertEquals(Look.READY, EdgeGlowRules.look(true, true, Mode.IDLE))
        assertEquals(Look.LISTENING, EdgeGlowRules.look(true, true, Mode.LISTENING))
        assertEquals(Look.THINKING, EdgeGlowRules.look(true, false, Mode.THINKING))
        assertEquals(Look.SPEAKING, EdgeGlowRules.look(true, true, Mode.SPEAKING))
        assertEquals(Look.WORKING, EdgeGlowRules.look(true, true, Mode.WORKING))
        for (m in Mode.values()) assertEquals(Look.OFF, EdgeGlowRules.look(false, true, m))
    }

    @Test fun perimeterIsContinuousUniformAndClockwise() {
        val pt = FloatArray(2); val prev = FloatArray(2)
        for ((w, h, r) in listOf(Triple(1080f, 2400f, 120f), Triple(2400f, 1080f, 120f), Triple(720f, 1280f, 0f), Triple(1600f, 2560f, 60f))) {
            val total = 2 * (w - 2 * r) + 2 * (h - 2 * r) + 2 * Math.PI.toFloat() * r
            val n = 4000; val step = total / n
            EdgeGlowRules.perimeterPoint(0f, 0f, 0f, w, h, r, pt)
            assertEquals(w / 2, pt[0], 0.01f); assertEquals(0f, pt[1], 0.01f)   // ऊपर बीच से शुरू
            prev[0] = pt[0]; prev[1] = pt[1]
            for (i in 1..n) {
                EdgeGlowRules.perimeterPoint(i / n.toFloat(), 0f, 0f, w, h, r, pt)
                val d = hypot(pt[0] - prev[0], pt[1] - prev[1])
                assertTrue("कोई उछाल नहीं ($w x $h, i=$i, d=$d)", d <= step * 1.05f + 0.01f)
                assertTrue("बराबर चाल, कोनों पर भी ($w x $h, i=$i, d=$d)", d >= step * (if (r > 0f) 0.9f else 0.7f))
                assertTrue(pt[0] in -0.01f..w + 0.01f && pt[1] in -0.01f..h + 0.01f)
                prev[0] = pt[0]; prev[1] = pt[1]
            }
            // घड़ी की दिशा: थोड़ा आगे = दाईं ओर (ऊपर वाले किनारे पर)
            EdgeGlowRules.perimeterPoint(0.01f, 0f, 0f, w, h, r, pt)
            assertTrue(pt[0] > w / 2)
        }
    }

    @Test fun startAndEndPointAreAlwaysOppositeSoBothMoveEvenly() {
        val a = FloatArray(2); val b = FloatArray(2)
        val w = 1080f; val h = 2400f; val r = 110f
        for (i in 0 until 500) {
            val u = i / 500f
            EdgeGlowRules.perimeterPoint(u, 0f, 0f, w, h, r, a)
            EdgeGlowRules.perimeterPoint(u - EdgeGlowRules.TRAIL, 0f, 0f, w, h, r, b)
            assertEquals(w, a[0] + b[0], 0.05f)          // बीच के बिंदु के आमने-सामने
            assertEquals(h, a[1] + b[1], 0.05f)
        }
    }

    @Test fun headAdvancesSmoothlyAndWraps() {
        var p = 0f; var laps = 0
        repeat(2000) {
            val n = EdgeGlowRules.advance(p, 0.016f, 2.8f)
            assertTrue(n in 0f..1f)
            val d = if (n >= p) n - p else n + 1f - p
            assertEquals(0.016f / 2.8f, d, 1e-4f)
            if (n < p) laps++
            p = n
        }
        assertTrue(laps >= 10)
        assertEquals(0.3f, EdgeGlowRules.advance(0.3f, 0f, 3f), 0f)
        assertEquals(0.3f, EdgeGlowRules.advance(0.3f, 0.1f, 0f), 0f)
    }

    @Test fun trailFadesFromEndToStartWithNoGaps() {
        val (c, pos) = EdgeGlowRules.trailStops(EdgeGlowRules.SEVEN)
        assertEquals(c.size, pos.size)
        assertEquals(0f, pos.first(), 0f); assertEquals(1f, pos.last(), 0f)
        for (i in 1 until pos.size) assertTrue("क्रम सही", pos[i] > pos[i - 1])
        fun a(x: Int) = (x ushr 24) and 0xFF
        assertEquals("पूँछ (End Point) नरम", 0, a(c.first()))
        assertEquals("सिर (Start Point) सबसे तेज़", 255, a(c[28]))
        assertEquals(0, a(c[29])); assertEquals(0, a(c.last()))
        // पूँछ से सिर तक तेज़ी कभी कम नहीं होती (टुकड़े / झिलमिल नहीं)
        for (i in 1..28) assertTrue(a(c[i]) >= a(c[i - 1]))
        // रंग धीरे-धीरे बदलते हैं - दो पास के रंगों में बड़ा उछाल नहीं
        for (i in 1..28) {
            val x = c[i - 1]; val y = c[i]
            for (s in intArrayOf(16, 8, 0)) assertTrue(kotlin.math.abs(((x shr s) and 0xFF) - ((y shr s) and 0xFF)) <= 80)
        }
        // सिर पर बैंगनी, पूँछ पर नीला
        assertEquals(purple and 0xFFFFFF, c[28] and 0xFFFFFF)
        assertEquals(blue and 0xFFFFFF, c[0] and 0xFFFFFF)
    }

    @Test fun brightnessPerStateNeverTooBright() {
        for (l in Look.values()) for (t in 0..60) for (mic in floatArrayOf(0f, 0.5f, 1f, 3f)) for (v in floatArrayOf(-1f, 0f, 1f)) {
            val b = EdgeGlowRules.brightness(l, mic, v, t / 7f, false)
            assertTrue(b in 0f..1f)
        }
        assertEquals(0f, EdgeGlowRules.brightness(Look.OFF, 1f, 1f, 1f, false), 0f)
        assertTrue(EdgeGlowRules.brightness(Look.LISTENING, 1f, -1f, 0f, false) > EdgeGlowRules.brightness(Look.LISTENING, 0f, -1f, 0f, false))
        assertTrue(EdgeGlowRules.brightness(Look.SPEAKING, 0f, 1f, 0f, false) > EdgeGlowRules.brightness(Look.SPEAKING, 0f, 0f, 0f, false))
        assertTrue(EdgeGlowRules.brightness(Look.READY, 0f, -1f, 0f, false) < EdgeGlowRules.brightness(Look.WORKING, 0f, -1f, 0f, false))
        // motion बंद = स्थिर
        assertEquals(EdgeGlowRules.brightness(Look.THINKING, 0f, -1f, 0f, true), EdgeGlowRules.brightness(Look.THINKING, 0f, -1f, 5f, true), 0f)
        assertTrue(EdgeGlowRules.ringUnder(Look.WORKING) > 0f)
        assertEquals(0f, EdgeGlowRules.ringUnder(Look.READY), 0f)
    }

    @Test fun speedPerStateAndSetting() {
        assertTrue(EdgeGlowRules.lapSeconds(Look.READY, 100) > EdgeGlowRules.lapSeconds(Look.LISTENING, 100))
        assertTrue(EdgeGlowRules.lapSeconds(Look.WORKING, 100) < EdgeGlowRules.lapSeconds(Look.THINKING, 100))
        assertEquals(EdgeGlowRules.lapSeconds(Look.READY, 100) / 2f, EdgeGlowRules.lapSeconds(Look.READY, 200), 1e-4f)
        assertEquals(EdgeGlowRules.lapSeconds(Look.READY, 200), EdgeGlowRules.lapSeconds(Look.READY, 999), 0f)
        assertEquals(0.5f, EdgeGlowRules.speedFactor(10), 0f)
        assertEquals(0.3f, EdgeGlowRules.intensityFactor(0), 0f)
        assertEquals(1f, EdgeGlowRules.intensityFactor(500), 0f)
    }

    @Test fun pulsesRiseAndFinishBackToPreviousGlow() {
        for (k in Pulse.values()) {
            assertEquals(0f, EdgeGlowRules.pulseLevel(k, -1), 0f)
            assertEquals(0f, EdgeGlowRules.pulseLevel(k, k.ms), 0f)
            assertEquals(0f, EdgeGlowRules.pulseLevel(k, k.ms + 5000), 0f)
            var peak = 0f; var prev = 0f; var bigJump = 0f
            for (ms in 0 until k.ms.toInt() step 8) {
                val v = EdgeGlowRules.pulseLevel(k, ms.toLong())
                assertTrue(v in 0f..1f); peak = maxOf(peak, v); bigJump = maxOf(bigJump, kotlin.math.abs(v - prev)); prev = v
            }
            assertTrue("$k साफ़ दिखे", peak > 0.7f)
            assertTrue("$k में झटका नहीं", bigJump < 0.12f)
        }
        // 8 दिसंबर 2026 (मालिक): कॉल = उठने/कटने तक लगातार धड़कन - हर CALL_BEAT_MS पर एक धक-धक, धीमी नहीं पड़ती
        val span = 10 * EdgeGlowRules.CALL_BEAT_MS
        var beats = 0; var up = false
        for (ms in 0 until span.toInt() step 10) {
            val v = EdgeGlowRules.pulseLevel(Pulse.CALL, ms.toLong())
            if (v > 0.75f && !up) { beats++; up = true } else if (v < 0.3f) up = false
        }
        assertEquals(10, beats)
        val first = EdgeGlowRules.pulseLevel(Pulse.CALL, 200L)
        assertEquals("धड़कन बाद में भी उतनी ही तेज़", first, EdgeGlowRules.pulseLevel(Pulse.CALL, 200L + 40 * EdgeGlowRules.CALL_BEAT_MS), 1e-4f)
        assertTrue("कॉल की चमक घंटी जितनी देर टिके", Pulse.CALL.ms >= 60_000L)
    }

    @Test fun pulsePriorityAndNoRepeatsForBursts() {
        assertTrue(EdgeGlowRules.pulseWins(null, 0, Pulse.NOTIF))
        assertFalse("कॉल चलती रहे", EdgeGlowRules.pulseWins(Pulse.CALL, 500, Pulse.NOTIF))
        assertFalse(EdgeGlowRules.pulseWins(Pulse.CALL, 500, Pulse.ERROR))
        assertTrue(EdgeGlowRules.pulseWins(Pulse.NOTIF, 500, Pulse.CALL))
        assertFalse("एक साथ कई notification = एक झलक", EdgeGlowRules.pulseWins(Pulse.NOTIF, 200, Pulse.NOTIF))
        assertTrue(EdgeGlowRules.pulseWins(Pulse.NOTIF, EdgeGlowRules.NOTIF_GAP_MS + 1, Pulse.NOTIF))
        assertTrue("ख़त्म झलक की जगह नई", EdgeGlowRules.pulseWins(Pulse.CALL, Pulse.CALL.ms, Pulse.NOTIF))
    }

    // 8 दिसंबर 2026 (मालिक): Notification Glow अब Edge Glow स्विच से बँधी नहीं - दोनों स्विच अलग
    @Test fun notificationGlowIndependentOfEdgeGlow() {
        assertTrue(EdgeGlowRules.notifAllowed(true))
        assertFalse(EdgeGlowRules.notifAllowed(false))
        // Edge Glow बंद + Notification Glow चालू = notification / कॉल की झलक दिखे
        assertTrue(EdgeGlowRules.pulseShown(Pulse.NOTIF, glowOn = false, notifOn = true))
        assertTrue(EdgeGlowRules.pulseShown(Pulse.CALL, glowOn = false, notifOn = true))
        // Notification Glow बंद = Edge Glow चालू हो तब भी notification / कॉल की झलक नहीं
        assertFalse(EdgeGlowRules.pulseShown(Pulse.NOTIF, glowOn = true, notifOn = false))
        assertFalse(EdgeGlowRules.pulseShown(Pulse.CALL, glowOn = true, notifOn = false))
        // DK की गड़बड़ वाली लाल झलक = Edge Glow का हिस्सा
        assertTrue(EdgeGlowRules.pulseShown(Pulse.ERROR, glowOn = true, notifOn = false))
        assertFalse(EdgeGlowRules.pulseShown(Pulse.ERROR, glowOn = false, notifOn = true))
        assertFalse(EdgeGlowRules.pulseShown(null, glowOn = true, notifOn = true))
    }

    @Test fun stylesAndPowerSave() {
        assertEquals("rainbow", EdgeGlowRules.validStyle(null))
        assertEquals("ocean", EdgeGlowRules.validStyle("ocean"))
        assertEquals("rainbow", EdgeGlowRules.validStyle("disco"))
        for ((k, _) in EdgeGlowRules.STYLES) assertTrue(EdgeGlowRules.palette(k).size >= 5)
        assertTrue(EdgeGlowRules.frameGapMs(true) >= 30)
        assertEquals(0L, EdgeGlowRules.frameGapMs(false))
    }

    @Test fun pulseHubRespectsPriority() {
        EdgeGlowPulse.fire(Pulse.CALL, now = 1_000_000L)
        EdgeGlowPulse.fire(Pulse.NOTIF, now = 1_000_500L)
        assertEquals(Pulse.CALL, EdgeGlowPulse.kind)
        assertTrue(EdgeGlowPulse.active(1_001_000L))
        assertFalse(EdgeGlowPulse.active(1_000_000L + Pulse.CALL.ms))
        // 8 दिसंबर 2026: कॉल अब उठने/कटने तक चलती है - 10 s बाद भी चालू, फिर कॉल उठी = बंद
        assertTrue(EdgeGlowPulse.active(1_010_000L))
        EdgeGlowPulse.stopCall()
        assertFalse(EdgeGlowPulse.active(1_010_000L))
        EdgeGlowPulse.fire(Pulse.NOTIF, now = 1_010_000L)
        assertEquals(Pulse.NOTIF, EdgeGlowPulse.kind)
        assertTrue(EdgeGlowPulse.level(1_010_300L) > 0f)
        assertEquals(0f, EdgeGlowPulse.level(1_010_000L + Pulse.NOTIF.ms), 0f)
        // stopCall सिर्फ़ कॉल वाली चमक बंद करे - notification की झलक नहीं
        EdgeGlowPulse.stopCall()
        assertEquals(Pulse.NOTIF, EdgeGlowPulse.kind)
    }
}
