package com.dk.assistant.onboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 13 दिसंबर 2026 (मालिक): फ़ोन का खुद का कैलिब्रेशन - 7 कदम, एक-एक इजाज़त, वॉल्यूम / रोशनी पहले जैसी */
class CalibrationRulesTest {
    private fun src(p: String) = listOf(File("src/main/$p"), File("app/src/main/$p")).first { it.exists() }.readText()
    private val GB = 1024L * 1024 * 1024

    @Test fun keyAndSteps() {
        assertEquals("is_calibrated", CalibrationRules.KEY)
        assertEquals(7, CalibrationRules.STEPS)
        assertEquals(0.25f, CalibrationRules.VOL_LOW, 0.001f)
        assertEquals(0.80f, CalibrationRules.VOL_HIGH, 0.001f)
    }

    @Test fun showOnlyOnceAfterOnboarding() {
        assertTrue(CalibrationRules.shouldShow(calibrated = false, onboarded = true))
        assertFalse(CalibrationRules.shouldShow(calibrated = true, onboarded = true))
        assertFalse(CalibrationRules.shouldShow(calibrated = false, onboarded = false))
        assertTrue(CalibrationRules.shouldShow(calibrated = true, onboarded = true, force = true))
    }

    @Test fun numbers() {
        assertEquals("8", CalibrationRules.ramGb((7.6 * GB).toLong()))
        assertEquals("0", CalibrationRules.ramGb(0))
        assertEquals("3.4", CalibrationRules.freeGb((3.4 * GB).toLong()))
        assertEquals("57", CalibrationRules.freeGb(57 * GB))
        assertEquals("2.0 GB", CalibrationRules.size(2 * GB))
        assertEquals(4, CalibrationRules.volIndex(15, 0.25f))
        assertEquals(12, CalibrationRules.volIndex(15, 0.80f))
        assertEquals(1, CalibrationRules.volIndex(3, 0.01f))
        assertEquals(0, CalibrationRules.volIndex(0, 0.5f))
        assertEquals(10, CalibrationRules.ramp(2, 10, 4).last())
        assertEquals(listOf(5), CalibrationRules.ramp(5, 5, 4))
        assertEquals(1.0f, CalibrationRules.rampF(0.2f, 1.0f, 5).last(), 0.0001f)
        assertTrue(CalibrationRules.readMs("x".repeat(10_000)) <= 9_000L)
    }

    @Test fun linesFeminineAndGraceful() {
        assertTrue(CalibrationRules.WAKE.contains("जाग रही हूँ"))
        assertTrue(CalibrationRules.specsLine("8", "57", 80).contains("8 जीबी रैम"))
        assertTrue(CalibrationRules.appsLine(42).contains("42 ऐप्स"))
        assertTrue(CalibrationRules.downloadsLine(-1).contains("कोई बात नहीं"))
        assertTrue(CalibrationRules.LIGHT_PARTS.last().contains("कैलिब्रेशन पूरा"))
    }

    @Test fun activityWiredAndSafe() {
        val a = src("java/com/dk/assistant/onboard/CalibrationActivity.kt")
        assertTrue(a.contains("BRIGHTNESS_OVERRIDE_NONE"))          // खिड़की की रोशनी वापस
        assertTrue(a.contains("Settings.System.canWrite"))
        assertTrue(a.contains("ACTION_ACCESSIBILITY_SETTINGS"))
        assertTrue(a.contains("AudioManager.STREAM_MUSIC"))
        assertTrue(a.contains("override fun onDestroy()") && a.contains("restore()"))
        assertTrue(src("AndroidManifest.xml").contains(".onboard.CalibrationActivity"))
        assertTrue(src("java/com/dk/assistant/MainActivity.kt").contains("CalibrationActivity.maybeShow(this)"))
        assertTrue(src("java/com/dk/assistant/SettingsSystem.kt").contains("कैलिब्रेशन दोबारा चलाएँ"))
    }
}
