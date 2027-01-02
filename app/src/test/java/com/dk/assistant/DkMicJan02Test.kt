package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 2 जनवरी 2027: टीचर / गेम का माइक = DK STT (Google popup नहीं) + नाम DK STT / DK TTS */
class DkMicJan02Test {
    private fun kt(p: String) = listOf("src/main/java/com/dk/assistant/$p", "app/src/main/java/com/dk/assistant/$p").map(::File).first { it.exists() }.readText()

    @Test fun autoStopRules() {
        assertFalse(DkMicRules.autoStop("नमस्ते", 500, 2_000))
        assertTrue("बोलना रुका", DkMicRules.autoStop("नमस्ते", DkMicRules.QUIET_END_MS, 5_000))
        assertFalse("अभी कुछ नहीं बोला - रुको", DkMicRules.autoStop("", 5_000, 5_000))
        assertTrue(DkMicRules.autoStop("", 8_000, DkMicRules.NOTHING_MS))
        assertTrue(DkMicRules.autoStop("लंबी बात", 0, DkMicRules.MAX_MS))
    }

    @Test fun noGooglePopupInTeacherAndGame() {
        for (f in listOf("TeacherActivity.kt", "games/GameHubActivity.kt")) {
            val s = kt(f)
            assertFalse(f, s.contains("ACTION_RECOGNIZE_SPEECH"))
            assertTrue(f, s.contains("DkMic("))
        }
        assertTrue(kt("DkMic.kt").contains("SherpaDictation.pick("))
    }

    @Test fun names() {
        assertEquals("DK STT", DkMicRules.STT_NAME)
        assertEquals("DK STT", com.dk.assistant.speech.DkSpeechRules.NAME)
        assertTrue(kt("voice/engine/St3VoiceEngine.kt").contains("override val title = \"DK TTS"))
        assertTrue(SettingsSearch.ENTRIES.any { it.section == "voice" && it.card == "DK STT" })
    }
}
