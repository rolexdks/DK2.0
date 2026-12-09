package com.dk.assistant

import com.dk.assistant.charge.ChargeData
import com.dk.assistant.charge.ChargeEta
import com.dk.assistant.charge.ChargeThemes
import com.dk.assistant.charge.ChargeWatch
import com.dk.assistant.charge.Particles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 9 दिसंबर 2026 (मालिक: "DK CHARGING ANIMATION SYSTEM"): असली आँकड़े, बचा समय, 10 अलग थीम, सुरक्षा के नियम */
class ChargeAnimationTest {
    private fun src(rel: String) = listOf(File("src/main/$rel"), File("app/src/main/$rel")).first { it.exists() }.readText()
    private val act by lazy { src("java/com/dk/assistant/charge/ChargeActivity.kt") }

    // ---------------------------------------------------------------- इकाई (units) और N/A
    @Test fun voltage_units() {
        assertEquals(4.35, ChargeData.volts(4350)!!, 1e-9)          // mV (सामान्य)
        assertEquals(4.0, ChargeData.volts(4)!!, 1e-9)              // कुछ फ़ोन V देते
        assertEquals(4.35, ChargeData.volts(4_350_000)!!, 1e-9)     // µV
        assertNull(ChargeData.volts(-1)); assertNull(ChargeData.volts(0)); assertNull(ChargeData.volts(500)); assertNull(ChargeData.volts(null))
        assertNull(ChargeData.volts(25_000))                         // 25 V बैटरी = गलत रीडिंग
    }

    @Test fun current_units_and_unavailable() {
        assertEquals(1.5, ChargeData.amps(1_500_000)!!, 1e-9)       // µA
        assertEquals(1.5, ChargeData.amps(-1_500_000)!!, 1e-9)      // उल्टा चिह्न
        assertEquals(1.5, ChargeData.amps(1500)!!, 1e-9)            // mA वाले फ़ोन
        assertNull(ChargeData.amps(0)); assertNull(ChargeData.amps(Int.MIN_VALUE)); assertNull(ChargeData.amps(null))
        assertNull(ChargeData.amps(20_000_000))                      // 20 A = अविश्वसनीय
    }

    @Test fun power_isRealProduct_orNA() {
        assertEquals(6.0, ChargeData.watts(4.0, 1.5)!!, 1e-9)
        assertNull(ChargeData.watts(null, 1.5)); assertNull(ChargeData.watts(4.0, null))
        assertEquals("N/A", ChargeData.fmtW(null)); assertEquals("N/A", ChargeData.fmtA(null)); assertEquals("N/A", ChargeData.fmtV(null))
        assertEquals("6.0 W", ChargeData.fmtW(6.0)); assertEquals("1.50 A", ChargeData.fmtA(1.5)); assertEquals("4.35 V", ChargeData.fmtV(4.35))
        assertEquals(31.2, ChargeData.celsius(312)!!, 1e-9); assertNull(ChargeData.celsius(Int.MIN_VALUE))
        assertEquals(78, ChargeData.pct(78, 100)); assertEquals(-1, ChargeData.pct(-1, 100))
    }

    // ---------------------------------------------------------------- बचा समय
    @Test fun eta_needsData_thenEstimates() {
        val e = ChargeEta(); val m = 60_000L
        e.feed(0, 50, true)
        assertNull(e.minutesLeft(0))
        e.feed(1 * m, 51, true)          // पहला बदलाव = घड़ी शुरू
        e.feed(4 * m, 52, true)
        assertNull("1 ही पूरा % = अभी Calculating", e.minutesLeft(4 * m))
        e.feed(7 * m, 53, true)          // 3 मिनट / %
        // 27% × 3 + 20% × 3 × 1.6 = 81 + 96 = 177
        assertEquals(177L, e.minutesLeft(7 * m))
        assertTrue("देर हुई = अनुमान घटता नहीं, बढ़ता", e.minutesLeft(20 * m)!! > 177L)
        assertEquals("00h 32m", ChargeEta.fmt(32)); assertEquals("02h 05m", ChargeEta.fmt(125))
    }

    @Test fun eta_resetsOnInterruption() {
        val e = ChargeEta(); val m = 60_000L
        e.feed(0, 50, true); e.feed(m, 51, true); e.feed(4 * m, 52, true); e.feed(7 * m, 53, true)
        assertTrue(e.ready(7 * m))
        e.feed(8 * m, 53, false)         // चार्जर हटा
        assertNull(e.minutesLeft(8 * m))
        e.feed(0, 60, true); e.feed(m, 61, true); e.feed(4 * m, 62, true); e.feed(7 * m, 63, true)
        e.feed(8 * m, 58, true)          // % घटा (भारी इस्तेमाल)
        assertFalse(e.ready(8 * m))
        val full = ChargeEta(); full.feed(0, 100, true)
        assertEquals(0L, full.minutesLeft(0))
    }

    // ---------------------------------------------------------------- 10 थीम, सच में अलग चाल
    @Test fun tenThemes_uniqueAndDefault() {
        assertEquals(10, ChargeThemes.ALL.size)
        assertEquals(10, ChargeThemes.ALL.map { it.id }.toSet().size)
        assertEquals(listOf("Cosmic Energy", "Liquid Battery", "Green Nature", "Jellyfish Flow", "Fire Storm",
            "Lotus Peace", "Space Dream", "Cyber HUD", "Time Flow", "Infinite Energy"), ChargeThemes.ALL.map { it.title })
        assertEquals("cosmic", ChargeThemes.byId("कुछ भी गलत").id)
        assertEquals("hud", ChargeThemes.byId("hud").id)
    }

    private fun snap(id: String, t: Float, level: Float = 0.5f): FloatArray {
        val p = Particles(300)
        ChargeThemes.byId(id).step(p, t, level)
        return FloatArray(600) { if (it < 300) p.x[it] else p.y[it - 300] }
    }

    private fun diff(a: FloatArray, b: FloatArray) = a.indices.sumOf { ((a[it] - b[it]) * (a[it] - b[it])).toDouble() } / a.size

    @Test fun everyThemeMoves_andMovesDifferently() {
        val ids = ChargeThemes.ALL.map { it.id }
        ids.forEach { assertTrue("$it हिलती नहीं", diff(snap(it, 1f), snap(it, 2.5f)) > 1e-4) }
        val frames = ids.associateWith { snap(it, 3f) }
        for (i in ids.indices) for (j in i + 1 until ids.size)
            assertTrue("${ids[i]} और ${ids[j]} एक जैसी", diff(frames.getValue(ids[i]), frames.getValue(ids[j])) > 0.01)
        frames.values.forEach { f -> assertTrue(f.all { it.isFinite() && it in -1.6f..1.6f }) }
    }

    @Test fun liquidBattery_followsRealLevel() {
        val low = snap("liquid", 2f, 0.1f); val high = snap("liquid", 2f, 0.9f)
        // भरे तरल के कण ऊँचे (y छोटा) = ज़्यादा % पर ऊपर तक
        val avgLow = (90 until 300).map { low[300 + it] }.average(); val avgHigh = (90 until 300).map { high[300 + it] }.average()
        assertTrue("$avgHigh < $avgLow", avgHigh < avgLow - 0.2)
    }

    // ---------------------------------------------------------------- कब खुले + सुरक्षा
    @Test fun launchRules() {
        assertTrue(ChargeWatch.shouldShow(interactive = false, locked = false, inUse = false))
        assertTrue(ChargeWatch.shouldShow(interactive = true, locked = true, inUse = false))
        assertFalse("फ़ोन इस्तेमाल में = default नहीं खुलता", ChargeWatch.shouldShow(interactive = true, locked = false, inUse = false))
        assertTrue(ChargeWatch.canOpenFromBackground(28, false))
        assertFalse(ChargeWatch.canOpenFromBackground(34, false))
        assertTrue(ChargeWatch.canOpenFromBackground(34, true))
    }

    @Test fun neverBypassesLock_noNewPowerfulPermissions() {
        val all = act + src("java/com/dk/assistant/charge/ChargeWatch.kt")
        listOf("requestDismissKeyguard", "disableKeyguard", "FLAG_DISMISS_KEYGUARD", "setFullScreenIntent", "TYPE_APPLICATION_OVERLAY", "newWakeLock")
            .forEach { assertFalse("$it नहीं होना चाहिए", all.contains(it)) }
        val man = src("AndroidManifest.xml")
        assertFalse(man.contains("USE_FULL_SCREEN_INTENT")); assertFalse(man.contains("SYSTEM_ALERT_WINDOW"))
        val block = man.substringAfter(".charge.ChargeActivity").substringBefore("/>")
        assertTrue(block.contains("android:exported=\"false\"") && block.contains("showWhenLocked") && block.contains("configChanges"))
        assertTrue("स्क्रीन बंद = ख़त्म", act.contains("ACTION_SCREEN_OFF") && act.contains("clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)"))
        assertTrue("छिपी = इंजन रुका", act.substringAfter("override fun onStop()").substringBefore("}").contains("particles.stop()"))
    }

    @Test fun eachChargingValue_shownExactlyOnce() {
        listOf("cell(stats, UiLang.s(\"चार्जिंग पावर\"))", "cell(stats, UiLang.s(\"करंट\"))", "cell(stats, UiLang.s(\"वोल्टेज\"))", "tEta = txt(")
            .forEach { assertEquals(it, 1, Regex(Regex.escape(it)).findAll(act).count()) }
        listOf("set(tW,", "set(tA,", "set(tV,", "set(tEta,").forEach { assertEquals(it, 1, Regex(Regex.escape(it)).findAll(act).count()) }
        assertTrue("कोई बनाया हुआ मान नहीं - सिर्फ़ ChargeData से", act.contains("ChargeData.fmtW(ChargeData.watts(vShow, a))"))
    }

    @Test fun settingsSection_wired_andSavedThemeRestored() {
        assertEquals("DK चार्जिंग एनिमेशन", SettingsSearch.SECTIONS["charge"])
        assertEquals(R.drawable.ic_s_charge, settingsIcon("charge"))
        val sa = src("java/com/dk/assistant/SettingsActivity.kt")
        assertTrue(sa.contains("\"charge\" -> {") && sa.contains("secCharge()"))
        // ऐप फिर खुले तो सेव थीम ही (SharedPreferences से) - स्क्रीन वहीं से पढ़ती है
        assertTrue(act.contains("ChargePrefs.theme(this)"))
        assertTrue(src("java/com/dk/assistant/charge/ChargePrefs.kt").contains("getString(K_THEME, ChargeThemes.DEFAULT_ID)"))
        assertTrue(src("java/com/dk/assistant/DKApp.kt").contains("ChargeWatch.sync(this)"))
    }

    // 9 दिसंबर 2026 (मालिक: "कितने वॉट का चार्जर लगा - असली; फ़ास्ट या धीमी")
    @Test fun chargerWatts_fromAndroidExtras_noGuessing() {
        assertEquals(18.0, (ChargeData.chargerWatts(2_000_000, 9_000_000) ?: -1.0), 0.001)      // µA × µV
        assertEquals(18.0, (ChargeData.chargerWatts(2_000, 9_000) ?: -1.0), 0.001)              // mA × mV
        assertEquals("वोल्टेज न बताए = USB 5 V (SystemUI जैसा)", 10.0, (ChargeData.chargerWatts(2_000_000, 0) ?: -1.0), 0.001)
        assertNull("करंट न बताए = N/A", ChargeData.chargerWatts(0, 9_000_000))
        assertNull(ChargeData.chargerWatts(-1, -1))
        assertNull(ChargeData.chargerWatts(Int.MIN_VALUE, 9_000_000))
        assertEquals("18 W", ChargeData.fmtCharger(18.0)); assertEquals("2.5 W", ChargeData.fmtCharger(2.5)); assertEquals("N/A", ChargeData.fmtCharger(null))
    }

    @Test fun chargingSpeed_thresholds() {
        assertEquals(ChargeData.Speed.SLOW, ChargeData.speed(2.5, null))
        assertEquals(ChargeData.Speed.NORMAL, ChargeData.speed(5.0, null))
        assertEquals(ChargeData.Speed.FAST, ChargeData.speed(18.0, null))
        assertEquals(ChargeData.Speed.SUPER, ChargeData.speed(67.0, null))
        assertEquals("चार्जर न पता = बैटरी में जा रही पावर", ChargeData.Speed.FAST, ChargeData.speed(null, 9.0))
        assertEquals("चार्जर वाला पहले", ChargeData.Speed.SLOW, ChargeData.speed(4.0, 30.0))
        assertNull("कुछ न पता = रफ़्तार नहीं दिखती", ChargeData.speed(null, null))
    }

    @Test fun percentAndStatus_notSqueezedToLogoWidth() {
        assertTrue(act.contains("fun line(v: TextView)") && act.contains("LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)"))
        assertTrue(act.contains("stage.addView(tc, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT"))
        assertEquals(1, Regex(Regex.escape("cell(stats, UiLang.s(\"चार्जर\"))")).findAll(act).count())
    }
}
