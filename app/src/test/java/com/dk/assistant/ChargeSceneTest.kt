package com.dk.assistant

import com.dk.assistant.charge.ChargeFlow
import com.dk.assistant.charge.ChargeLooks
import com.dk.assistant.charge.ChargePrefs
import com.dk.assistant.charge.ChargeThemes
import com.dk.assistant.charge.ChargeWatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 9 दिसंबर 2026 (मालिक: 10 तस्वीरों जैसी एनिमेशन, "डॉट वाला हटा दो", चार्जिंग रहने तक दिखे,
 * पावर बटन से बंद / चालू, चार्जर से बैटरी (%) तक करंट की धार जो अंदर जाकर गायब हो)
 */
class ChargeSceneTest {
    private fun src(rel: String) = listOf(File("src/main/$rel"), File("app/src/main/$rel")).first { it.exists() }.readText()
    private val dir = "java/com/dk/assistant/charge/"

    // ---------------------------------------------------------------- करंट की धार
    @Test fun flow_fadesInAtCharger_andDisappearsInsideBattery() {
        assertEquals(0f, ChargeFlow.alpha(0f), 0f)
        assertEquals(1f, ChargeFlow.alpha(0.5f), 0f)
        assertEquals("अंदर पहुँचकर पूरी गायब", 0f, ChargeFlow.alpha(1f), 0f)
        assertEquals(0f, ChargeFlow.alpha(1.1f), 0f)
        // आख़िरी हिस्से (बैटरी के अंदर) में धीरे-धीरे फीकी और पतली - अचानक नहीं
        var prev = ChargeFlow.alpha(1f - ChargeFlow.FADE_END)
        var w = ChargeFlow.width(1f - ChargeFlow.FADE_END)
        for (i in 1..20) {
            val p = 1f - ChargeFlow.FADE_END + ChargeFlow.FADE_END * i / 20f
            assertTrue(ChargeFlow.alpha(p) <= prev); assertTrue(ChargeFlow.width(p) <= w)
            prev = ChargeFlow.alpha(p); w = ChargeFlow.width(p)
        }
        assertTrue(ChargeFlow.width(0.99f) < 0.4f)
        assertEquals(1f, ChargeFlow.width(0.3f), 0f)
    }

    @Test fun flow_movesUpSmoothly_fromCharger_andIsStaggered() {
        val cycle = ChargeFlow.cycleSec(1.5)
        // छोटे समय में धार आगे (ऊपर, बैटरी की ओर) बढ़ती है - उल्टी नहीं, कूदती नहीं
        val a = ChargeFlow.head(0.30f, 0, cycle); val b = ChargeFlow.head(0.32f, 0, cycle)
        assertTrue(b > a && b - a < 0.02f)
        val heads = (0 until ChargeFlow.PULSES).map { ChargeFlow.head(1f, it, cycle) }
        assertEquals("हर धार अलग जगह", ChargeFlow.PULSES, heads.map { (it * 100).toInt() }.toSet().size)
        // सिरा 1 से आगे = पूँछ अभी अंदर जा रही; उसके बाद कुछ नहीं बनता
        assertNotNull(ChargeFlow.span(0.5f))
        assertEquals(1f, ChargeFlow.span(1.05f)!!.second, 0f)
        assertNull(ChargeFlow.span(1f + ChargeFlow.LEN))
        assertNull(ChargeFlow.span(0f))
    }

    @Test fun flow_speedFollowsRealCurrent() {
        assertTrue("ज़्यादा करंट = तेज़ बहाव", ChargeFlow.cycleSec(4.0) < ChargeFlow.cycleSec(1.0))
        assertEquals(2.6f, ChargeFlow.cycleSec(null), 0f)
        assertTrue(ChargeFlow.cycleSec(50.0) >= 1.4f && ChargeFlow.cycleSec(0.0) <= 3.4f)
    }

    @Test fun flow_glowsWhenEnteringBattery_andAtBolt() {
        val c = 2f
        val ab = (0 until 200).map { ChargeFlow.absorb(it * 0.01f, c) }
        assertTrue(ab.any { it > 0.5f }); assertTrue(ab.all { it in 0f..1f })
        val bg = (0 until 200).map { ChargeFlow.boltGlow(it * 0.01f, c, 0.7f) }
        assertTrue(bg.any { it > 0.5f }); assertTrue(bg.any { it == 0f })
    }

    // ---------------------------------------------------------------- 10 दृश्य (तस्वीर वाली पंक्तियाँ)
    @Test fun tenLooks_matchThemes_andPhotoTaglines() {
        assertEquals(ChargeThemes.ALL.map { it.id }, ChargeLooks.ALL.map { it.id })
        assertEquals(listOf("Powering Your Life", "Smart Charging", "Green Power", "Flow Energy", "Super Charge",
            "Peace Charge", "Dream Big", "Tech Power", "Time Flow", "Infinite Energy"), ChargeLooks.ALL.map { it.tagline })
        assertEquals("cosmic", ChargeLooks.of("गलत").id)
        ChargeLooks.ALL.forEach { assertTrue(it.textDy in 0f..0.6f); assertTrue(it.about.isNotBlank()) }
        val scenes = src(dir + "ChargeScenes.kt")
        ChargeThemes.ALL.map { it.id }.filter { it != "cosmic" }.forEach { assertTrue("$it का दृश्य नहीं", scenes.contains("\"$it\" ->")) }
    }

    @Test fun dotsRemoved_smoothVectorScenes() {
        val scenes = src(dir + "ChargeScenes.kt") + src(dir + "ChargeSceneView.kt")
        listOf("drawBitmap", "drawPoint", "Particles(").forEach { assertFalse("$it - बिंदु वाली एनिमेशन नहीं चाहिए", scenes.contains(it)) }
        assertFalse(File("src/main/${dir}ChargeParticleView.kt").exists() || File("app/src/main/${dir}ChargeParticleView.kt").exists())
        val act = src(dir + "ChargeActivity.kt"); val set = src("java/com/dk/assistant/SettingsCharge.kt")
        assertTrue(act.contains("ChargeSceneView(this)") && set.contains("ChargeSceneView(this)"))
        assertTrue("धार डिब्बे, ⚡ और % तक", act.contains("particles.setGeometry(") && act.contains("particles.setAmps(a)"))
    }

    // ---------------------------------------------------------------- चार्जिंग रहने तक + पावर बटन
    @Test fun staysWhileCharging_byDefault() {
        assertEquals(0, ChargePrefs.DEF_SHOW_SEC)
        assertTrue(0 in ChargePrefs.SHOW_SECS && 30 in ChargePrefs.SHOW_SECS)
        val act = src(dir + "ChargeActivity.kt")
        assertTrue(act.contains("if (sec > 0) ui.postDelayed(releaseScreen, sec * 1000L)"))
    }

    @Test fun powerButton_offStops_onShowsAgain() {
        val act = src(dir + "ChargeActivity.kt")
        val off = act.substringAfter("override fun onReceive(c: Context, i: Intent) {").substringBefore("\n            }\n")
        assertTrue("स्क्रीन बंद = इंजन रुका", off.contains("particles.stop()"))
        assertTrue("चार्जिंग चालू = स्क्रीन बनी रहे", off.contains("if (preview || !ChargeWatch.isPlugged(this@ChargeActivity)) finish()"))
        assertTrue("स्क्रीन अपने-आप दोबारा न जागे", off.contains("setTurnScreenOn(false)"))
        val watch = src(dir + "ChargeWatch.kt")
        assertTrue(watch.contains("Intent.ACTION_SCREEN_ON") && watch.contains("screenRx = null"))
        assertTrue(ChargeWatch.reopenOnScreenOn(plugged = true, alive = false, locked = true, inUse = false, direct = true))
        assertFalse("चार्जर नहीं", ChargeWatch.reopenOnScreenOn(plugged = false, alive = false, locked = true, inUse = false, direct = true))
        assertFalse("पहले से बनी = वही लौटती है", ChargeWatch.reopenOnScreenOn(plugged = true, alive = true, locked = true, inUse = false, direct = true))
        assertFalse("फ़ोन खुला + इस्तेमाल में बंद", ChargeWatch.reopenOnScreenOn(plugged = true, alive = false, locked = false, inUse = false, direct = true))
        assertFalse("Android रोक = चुप (हर बार नोटिफ़िकेशन नहीं)", ChargeWatch.reopenOnScreenOn(plugged = true, alive = false, locked = true, inUse = false, direct = false))
    }
}
