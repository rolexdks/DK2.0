package com.dk.assistant.wake

import com.dk.assistant.VolumeRule
import com.dk.assistant.wake.MicShareRules.Why
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 16 दिसंबर 2026: वेक वर्ड चालू हो तब भी दूसरे ऐप को माइक मिले, और कोई आवाज़ कम न हो */
class MicShareTest {
    private fun src(f: String) = File("src/main/java/com/dk/assistant/$f").readText()

    @Test fun othersCountExcludesOurSession() {
        assertEquals(0, MicShareRules.others(listOf(42), 42))
        assertEquals(1, MicShareRules.others(listOf(42, 77), 42))
        assertEquals(1, MicShareRules.others(listOf(77), -1))   // माइक खोलने से पहले: कोई भी recording = दूसरा ऐप
        assertEquals(0, MicShareRules.others(emptyList(), -1))
    }

    @Test fun freeMicMeansListen() {
        assertNull(MicShareRules.reason(10_000, 0, false, 0, 0, 0))
    }

    @Test fun otherAppSilencedOrCallYields() {
        assertEquals(Why.OTHER_APP, MicShareRules.reason(10_000, 1, false, 0, 0, 0))
        assertEquals(Why.SILENCED, MicShareRules.reason(10_000, 0, true, 0, 0, 0))
        assertEquals(Why.CALL, MicShareRules.reason(10_000, 0, false, MicShareRules.MODE_IN_CALL, 0, 0))
        assertEquals(Why.CALL, MicShareRules.reason(10_000, 0, false, MicShareRules.MODE_IN_COMMUNICATION, 0, 0))   // WhatsApp कॉल
        assertNull(MicShareRules.reason(10_000, 0, false, MicShareRules.MODE_RINGTONE, 0, 0))   // घंटी - DK का कॉल-जवाब अलग से
    }

    @Test fun micTapHoldsThenFrees() {
        val tap = 100_000L
        assertEquals(Why.MIC_TAP, MicShareRules.reason(tap + 500, 0, false, 0, tap, 0))
        assertEquals(Why.MIC_TAP, MicShareRules.reason(tap + MicShareRules.TAP_HOLD_MS - 1, 0, false, 0, tap, 0))
        assertNull(MicShareRules.reason(tap + MicShareRules.TAP_HOLD_MS, 0, false, 0, tap, 0))
    }

    @Test fun cooldownAfterOtherAppStops() {
        val busy = 50_000L
        assertEquals(Why.COOLDOWN, MicShareRules.reason(busy + 1_000, 0, false, 0, 0, busy))
        assertNull(MicShareRules.reason(busy + MicShareRules.RESUME_QUIET_MS, 0, false, 0, 0, busy))
        assertTrue(MicShareRules.countsAsBusy(Why.OTHER_APP))
        assertFalse(MicShareRules.countsAsBusy(Why.COOLDOWN))   // ठहराव खुद को आगे न बढ़ाए
        assertFalse(MicShareRules.countsAsBusy(null))
    }

    @Test fun micButtonDetection() {
        assertTrue(MicShareRules.micButton("Voice message", null, null))
        assertTrue(MicShareRules.micButton(null, null, "voice_note_btn"))
        assertTrue(MicShareRules.micButton("Search by voice", null, null))
        assertTrue(MicShareRules.micButton("Use voice typing", null, null))
        assertTrue(MicShareRules.micButton(null, "Hold to record", null))
        assertTrue(MicShareRules.micButton("Microphone", null, null))
        assertTrue(MicShareRules.micButton("माइक", null, null))
        assertTrue(MicShareRules.micButton(null, "बोलकर खोजें", null))
        assertFalse(MicShareRules.micButton("Speaker", null, null))
        assertFalse(MicShareRules.micButton("Invoice", null, null))
        assertFalse(MicShareRules.micButton("Send", "Add to cart", "btn_send"))
        assertFalse(MicShareRules.micButton(null, null, null))
        assertFalse(MicShareRules.micButton(null, "voice ".repeat(40), null))   // लंबा पाठ = बटन नहीं
    }

    @Test fun wakeLoopChecksMicShare() {
        val w = src("wake/WakeWord.kt")
        assertTrue(w.contains("MicShare.yieldWhy(c, -1)"))          // माइक खोलने से पहले
        assertTrue(w.contains("MicShare.yieldWhy(c, ours, now)"))   // सुनते समय
        assertTrue(src("DKAccessibilityService.kt").contains("wake.MicShare.onEvent(this, event)"))
        assertTrue(File("src/main/res/xml/accessibility_config.xml").readText().contains("typeViewLongClicked"))
    }

    @Test fun wakeWordNeverTouchesVolume() {
        assertFalse(VolumeRule.AUTO_CHANGE)
        val bad = Regex("setStreamVolume|adjustStreamVolume|requestAudioFocus|setStreamMute|\\.mode\\s*=|setCommunicationDevice|startBluetoothSco")
        for (f in File("src/main/java/com/dk/assistant/wake").listFiles()!!.filter { it.name.endsWith(".kt") })
            assertFalse("${f.name} वॉल्यूम / audio mode छूता है", bad.containsMatchIn(f.readText()))
    }
}
