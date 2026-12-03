package com.dk.assistant

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.voice.engine.ExprTags
import com.dk.assistant.voice.engine.St3VoiceEngine
import com.dk.assistant.voice.engine.VoiceEngines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 3 दिसंबर 2026 (मालिक): "ठहराव, साँस, हल्की हँसी, आह - इंसान जैसी हल्की आवाज़; Gemini Live चुनो या Gemini TTS, दोनों में चले".
 * Gemini TTS = टैग ([short pause] [long pause] [breath] [chuckle] [sigh]) असली आवाज़ में; Live = वही अपनी आवाज़ से; बाक़ी जगह टैग नहीं.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VoiceTagsDec3Test {
    private val c: Context get() = ApplicationProvider.getApplicationContext()
    private fun src(n: String) = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()

    @Test fun gemini38GetsAngleTags() {
        // दो टैग साथ-साथ नहीं - पहला रहता है
        assertEquals("अरे वाह! <short pause> देखिए... आसान है।", ExprTags.forTts("अरे वाह! [short pause] [breath] देखिए... आसान है।", true))
        assertEquals("<breath> देखिए, ऐसा है। <long pause> अच्छा, आगे बताऊँ?", ExprTags.forTts("[breath] देखिए, ऐसा है। [long pause] अच्छा, आगे बताऊँ?", true))
        assertEquals("हाहा नहीं <chuckle> सही कहा। <sigh> समझ सकती हूँ।", ExprTags.forTts("हाहा नहीं [chuckle] सही कहा। <sigh> समझ सकती हूँ।", true))
        assertEquals("अरे <laugh> वाह", ExprTags.forTts("अरे [laugh] वाह", true))
        assertEquals("<sigh> ठीक है", ExprTags.forTts("[Sighs] ठीक है", true))
        assertEquals("आज [1] का मौसम", ExprTags.forTts("आज [1] का मौसम", true))
    }

    @Test fun oldModelsGetSquareTagsNoBreath() {
        assertEquals("अच्छा, [short pause] सुनिए [laughing] हाँ", ExprTags.forTts("अच्छा, <short pause> सुनिए [chuckle] हाँ", false))
        assertEquals("देखिए [long pause] ठीक [sigh] है", ExprTags.forTts("[breath] देखिए [long pause] ठीक [sigh] है", false))
    }

    @Test fun stripRemovesEveryTagEverywhereElse() {
        assertEquals("अरे वाह! देखिए... आसान है।", ExprTags.strip("अरे वाह! <short pause> [breath] देखिए... [long pause] आसान है।"))
        assertEquals("हाँ सही कहा। समझ सकती हूँ।", ExprTags.strip("हाँ [chuckle] सही कहा। [sigh] समझ सकती हूँ।"))
        assertEquals("आज [1] का मौसम <3", ExprTags.strip("आज [1] का मौसम <3"))
        assertFalse(ExprTags.hasWords("[short pause]  <breath>"))
        assertTrue(ExprTags.hasWords("[breath] हाँ"))
    }

    @Test fun supertonicKeepsOnlyLaughBreath() {
        assertEquals("<breath> देखिए, ठीक है।", ExprTags.toSt3("[breath] देखिए, [short pause] ठीक है। [sigh]"))
        assertEquals("<laugh> सही कहा", ExprTags.toSt3("<chuckle> सही <long pause> कहा"))
        assertEquals("<laugh> हाँ सर", St3VoiceEngine.speakable("<short pause> [laugh] हाँ सर"))
    }

    @Test fun promptOnlyForItsVoice() {
        for (w in listOf("[short pause]", "[long pause]", "[breath]", "[chuckle]", "[sigh]", "never two tags back-to-back", "max 1"))
            assertTrue(w, ExprTags.prompt(jarvis = false, st3 = false, gemini = true).contains(w))
        val live = ExprTags.prompt(jarvis = false, st3 = false, live = true)
        for (w in listOf("breath", "short pause", "longer pause", "chuckle", "sigh", "never say or write"))
            assertTrue(w, live.contains(w))
        assertFalse(live.contains("["))
        assertEquals("", ExprTags.prompt(jarvis = true, st3 = false, gemini = true, live = true))
        assertEquals(ExprTags.DK_ST3, ExprTags.prompt(jarvis = false, st3 = true, gemini = true))
        assertTrue(ExprTags.DK_GEMINI.length < 700 && ExprTags.DK_LIVE.length < 450)
        assertTrue(ExprTags.DK_GEMINI_LITE.length < 115 && ExprTags.DK_LIVE_LITE.length < 115)
        assertEquals(ExprTags.DK_GEMINI_LITE, ExprTags.prompt(jarvis = false, st3 = false, gemini = true, lite = true))
    }

    @Test fun wired() {
        assertTrue(src("voice/engine/GeminiTtsDirect.kt").contains("ExprTags.forTts(text.trim(), v38)"))
        val b38 = org.json.JSONObject(com.dk.assistant.voice.engine.GeminiTtsDirect.body("gemini-3.8-flash-tts", "[breath] देखिए [short pause] हाँ", "Sulafat", "warm")).toString()
        assertTrue(b38, b38.contains("<breath> देखिए <short pause> हाँ"))
        val b31 = org.json.JSONObject(com.dk.assistant.voice.engine.GeminiTtsDirect.body("gemini-3.1-flash-tts-preview", "[breath] देखिए <short pause> हाँ", "Sulafat", "")).toString()
        assertTrue(b31, b31.contains("देखिए [short pause] हाँ") && !b31.contains("breath"))
        assertTrue(src("GeminiTts.kt").contains("ExprTags.forTts(text0, v38)"))
        assertTrue(src("voice/engine/SpeechPipeline.kt").contains("if (st3 || gem) text1 else ExprTags.strip(text1)"))
        assertTrue(src("BrainManager.kt").contains("gemini = id == com.dk.assistant.voice.engine.VoiceEngines.GEMINI_TTS"))
    }

    @Test fun livePromptsStayUnderLimit() {
        Prefs.edit(c) { putBoolean(JarvisMode.PREF, false) }; JarvisMode.refresh(c)
        VoiceEngines.activeId(c)   // पुराने बदलाव पहले हो जाएँ
        for ((id, block, short) in listOf(Triple(VoiceEngines.GEMINI_TTS, ExprTags.DK_GEMINI, ExprTags.DK_GEMINI_LITE), Triple(VoiceEngines.LIVE_NATIVE, ExprTags.DK_LIVE, ExprTags.DK_LIVE_LITE))) {
            VoiceEngines.sp(c).edit().putString("active", id).apply()
            if (VoiceEngines.activeId(c) != id) continue
            Prefs.setLivePromptLite(c, false)   // छोटे निर्देश डिफ़ॉल्ट चालू हैं - पूरा देखने के लिए बंद
            assertTrue(id, BrainManager(c).liveSystemPrompt(withMemory = false).contains(block))
            Prefs.setLivePromptLite(c, true)
            val lite = BrainManager(c).liveSystemPrompt(withMemory = false)
            assertTrue(id, lite.contains(short) && !lite.contains(block))
            assertTrue("Live निर्देश $id ${lite.length}", lite.length + 120 < 29_000)
        }
    }
}
