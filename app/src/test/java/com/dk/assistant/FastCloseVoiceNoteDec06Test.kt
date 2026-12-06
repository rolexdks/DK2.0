package com.dk.assistant

import com.dk.assistant.agent.social.Platform
import com.dk.assistant.agent.social.PlanStep
import com.dk.assistant.agent.social.SocialPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * 6 दिसंबर 2026 (मालिक): "YouTube क्लोज कर दो / बैकग्राउंड हटा दो" - समय लगा, हुआ नहीं; वॉइस मैसेज पर OK खुद दबाना पड़ा,
 * आवाज़ फ़ोन की ऑफलाइन TTS की गई.
 */
@RunWith(RobolectricTestRunner::class)
class FastCloseVoiceNoteDec06Test {
    private val wake = listOf("डीके", "dk")
    private fun src(n: String) = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()
    private fun route(t: String) = LocalRouter.split(t, wake, "com.google.android.youtube").also { assertNull(t, it.rest) }.local!!.action

    @Test fun closeNamedApp_isInstant() {
        for (t in listOf("YouTube बंद करो", "यूट्यूब क्लोज कर दो", "YouTube को क्लोज कर दो", "close YouTube")) {
            val a = route(t)
            assertEquals(t, "close_app", a.optString("type"))
            assertTrue(t, a.optString("name").isNotBlank())
        }
    }

    @Test fun homeAndClose_bothOnPhone() {
        val a = route("Go to home screen and close YouTube")
        assertEquals("steps", a.optString("type"))
        val st = a.getJSONArray("steps")
        assertEquals("home", st.getJSONObject(0).optString("type"))
        assertEquals("close_app", st.getJSONObject(1).optString("type"))
        assertEquals("youtube", st.getJSONObject(1).optString("name"))
    }

    @Test fun background_isClearAll_notBack() {
        for (t in listOf("बैकग्राउंड हटा दो", "बैकग्राउंड के ऐप हटा दो", "recent apps clear करो", "रीसेंट ऐप्स हटा दो", "close all background apps"))
            assertEquals(t, "close_all_apps", route(t).optString("type"))
        assertEquals("back", route("वापस जाओ").optString("type"))
    }

    @Test fun notAppThings_stayAsBefore() {
        assertNull(AppClose.name("टॉर्च बंद करो"))
        assertNull(AppClose.name("आवाज़ बंद करो"))
        assertNull(AppClose.name("इसे बंद करो"))
        assertEquals("netflix", AppClose.name("netflix बंद करो"))
        assertEquals("phonepe", AppClose.name("phonepe बंद करो"))
        assertEquals(false, route("टॉर्च बंद करो").optBoolean("on", true))
    }

    @Test fun closeImpl_waitsRealRecents_andIsHonest() {
        val s = src("DKAccessibilityScreen.kt")
        assertTrue(s.contains("fun DKAccessibilityService.closeApp(name: String = \"\")"))
        assertTrue(s.contains("AppLauncher.findPkg(this, name)"))
        assertTrue(s.contains("private suspend fun DKAccessibilityService.openRecents()"))
        assertFalse(s.contains("\"सभी हटाएं\", \"सभी साफ करें\", \"x\")"))           // "x" से कुछ भी दब जाता था
        assertTrue(s.contains("ERROR_CLEAR:"))                                        // बटन न मिला = "हो गया" नहीं
        assertTrue(src("DKAccessibilityService.kt").contains("\"close_app\" -> closeApp(a.optString(\"name\"))"))
    }

    @Test fun voiceNote_tapsWhatsAppAudioDialog() {
        val req = com.dk.assistant.agent.social.SocialRequest(Platform.WHATSAPP, com.dk.assistant.agent.social.SocialAction.SEND_FILE,
            com.dk.assistant.agent.social.TaskMode.values().first(), "", "", "राहुल", "", "", file = "x")
        val m = com.dk.assistant.agent.social.SharedItem("content://x/v.m4a", "audio/mp4", 0L, "")
        val t = SocialPlanner.plan("t1", req, m, "919876543210", "राहुल")
        val f = t.steps.single() as PlanStep.Final
        assertTrue(f.spec.labels.contains("ok") && f.spec.viewIds.contains("button1"))
        assertTrue(f.waits >= 10 && f.goneIsProof)
    }

    @Test fun voiceNote_onlyGeminiVoice() {
        val v = src("WaVoiceNote.kt")
        assertTrue(v.contains("VoicePolicy.PHONE_TTS_ALLOWED && phoneTts("))
        assertTrue(v.contains("Prefs.ttsGeminiKey(c)") && v.contains("GeminiTts.synthesizeDialog("))
        assertFalse(VoicePolicy.PHONE_TTS_ALLOWED)
    }
}
