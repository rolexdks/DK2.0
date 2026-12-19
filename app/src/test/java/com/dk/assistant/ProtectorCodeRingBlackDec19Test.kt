package com.dk.assistant

import com.dk.assistant.rakshak.ProtectorRules
import com.dk.assistant.rakshak.ProtectorRules.Cmd
import com.dk.assistant.rakshak.RakshakRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 19 दिसंबर 2026 (मालिक): "HELP / HELP DK भेजता हूँ तो न लोकेशन आती है न फ़ोन बजता है; चलते समय लॉक + काली स्क्रीन" */
class ProtectorCodeRingBlackDec19Test {
    private fun src(p: String): String =
        listOf("src/main/java/com/dk/assistant/$p", "app/src/main/java/com/dk/assistant/$p").map { File(it) }.first { it.exists() }.readText()

    private fun cmd(body: String, trigger: String = ProtectorRules.DEFAULT_TRIGGER, allowed: Boolean = true) =
        ProtectorRules.codeOnly(ProtectorRules.parse(body, trigger), body, trigger, allowed)

    @Test fun codeAlone_works() {
        assertEquals(Cmd.Help(""), cmd("HELP DK"))
        assertEquals(Cmd.Help(""), cmd("help dk"))
        assertEquals(Cmd.Help(""), cmd(" Help-DK! "))
        assertEquals(Cmd.Help(""), cmd("HELP", "HELP"))
        assertEquals(Cmd.Help(""), cmd("bachao", "BACHAO"))
        // पिन के साथ पहले जैसा
        assertEquals(Cmd.Help("1234"), cmd("HELP DK 1234"))
        assertEquals(Cmd.Stop("1234"), cmd("STOP DK 1234"))
        // बंद हो तो पहले जैसा (सिर्फ़ कोड = कुछ नहीं)
        assertEquals(Cmd.None, cmd("HELP DK", allowed = false))
        // आम बातचीत / अलग शब्द नहीं
        assertEquals(Cmd.None, cmd("help dk app kaise chalaun"))
        assertEquals(Cmd.None, cmd("HELP"))                  // कोड "HELP DK" है, सिर्फ़ "HELP" नहीं
        assertEquals(Cmd.None, cmd("STOP DK"))               // रोकना हमेशा पिन से
        assertEquals(Cmd.None, cmd(""))
        assertFalse(ProtectorRules.pinNeeded(Cmd.Help("")))
        assertTrue(ProtectorRules.pinNeeded(Cmd.Help("1234")) && ProtectorRules.pinNeeded(Cmd.Stop("1234")))
    }

    @Test fun sirenNotSilencedByStuckCallMode() {
        assertFalse(RakshakRules.callMode(3, Long.MAX_VALUE))          // DK लाइव / Bluetooth का कॉल-mode = असली कॉल नहीं
        assertTrue(RakshakRules.callMode(3, 60_000L))                  // स्क्रीन से लौटाने वाली कॉल दबाई
        assertFalse(RakshakRules.callMode(3, RakshakRules.CALL_TAP_MS))
        assertTrue(RakshakRules.callMode(2, Long.MAX_VALUE) && RakshakRules.callMode(1, Long.MAX_VALUE))
        assertFalse(RakshakRules.callMode(0, 0L))
        val r = src("rakshak/Rakshak.kt")
        assertTrue(r.contains("RakshakRules.callMode(m, System.currentTimeMillis() - callTapAt)"))
        assertTrue(r.contains("am.mode = AudioManager.MODE_NORMAL"))
        assertTrue(r.contains("ProtectorRules.codeOnly(it, body, trigger(app), codeOnly(app))") && r.contains("ProtectorRules.codeOnly(it, text, trigger(app), codeOnly(app))"))
        assertTrue(r.contains("ProtectorRules.pinNeeded(cmd) && !pinOk(app, pin)"))
        assertTrue(r.contains("lockScreen(c)") && r.contains("GLOBAL_ACTION_LOCK_SCREEN"))
    }

    @Test fun blackScreen() {
        val a = src("rakshak/RakshakActivity.kt")
        assertTrue(a.contains("setBackgroundColor(0xFF000000.toInt())") && a.contains("screenBrightness = 0.01f"))
        assertTrue(a.contains("visibility = android.view.View.GONE") && a.contains("ProtectorRules.HOLD_MS"))
        assertFalse(a.contains("0xFFB00020"))                         // लाल चेतावनी वाली स्क्रीन नहीं
        assertTrue(a.contains("Rakshak.callTapped()"))
        assertTrue(src("rakshak/RakshakService.kt").contains("VISIBILITY_SECRET"))
        assertTrue(src("SettingsRakshak.kt").contains("Rakshak.setCodeOnly(this, v)"))
        assertTrue(ProtectorRules.HOLD_MS >= 2_000L)
    }
}
