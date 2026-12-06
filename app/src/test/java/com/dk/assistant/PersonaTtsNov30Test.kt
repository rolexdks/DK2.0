package com.dk.assistant

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.voice.engine.ExprTags
import com.dk.assistant.voice.engine.St3VoiceEngine
import com.dk.assistant.voice.engine.VoiceTune
import com.dk.assistant.voice.engine.sanitizeForSupertonic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 30 नवंबर 2026 (मालिक): DK / JARVIS दो स्वभाव (temperature 0.8 / 0.3), "जार्विस को बुलाओ" से बदलना,
 * Supertonic के लिए sanitizeForSupertonic ([laugh]/[breath] ही), बाक़ी आवाज़ों और चैट में टैग नहीं.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PersonaTtsNov30Test {
    private val c: Context get() = ApplicationProvider.getApplicationContext()
    private fun src(n: String) = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()

    // ---------------- sanitizeForSupertonic
    @Test fun sanitizerKeepsHindiAndAllowedTags() {
        assertEquals("[laugh] हिंदी में बात करती हूँ, सर।", sanitizeForSupertonic("[laugh] हिंदी में बात करती हूँ, सर।"))
        assertEquals("[breath] क्षमा, ज़रूर।", sanitizeForSupertonic("[breath] क्षमा, ज़रूर।"))   // मात्रा, नुक़्ता, हलंत
        assertEquals("अरे वाह, बढ़िया!", sanitizeForSupertonic("[sigh] अरे वाह, [smile] **बढ़िया**! 😄👍🏽"))
        assertEquals("पहली लाइन दूसरी लाइन", sanitizeForSupertonic("पहली लाइन\nदूसरी लाइन"))   // शब्द चिपकें नहीं
        assertEquals("कीमत ₹500 है, 2+2=4", sanitizeForSupertonic("कीमत ₹500 है, `2+2=4`"))
        assertEquals("हम्म... समझ गई सर", sanitizeForSupertonic("# हम्म...   समझ गई ~सर_"))
        assertEquals("दिल", sanitizeForSupertonic("❤️ दिल"))   // emoji + U+FE0F
    }

    @Test fun st3GetsAngleTagsOthersGetNone() {
        assertEquals("<laugh> हाँ सर, सही कहा।", ExprTags.toSt3("[laugh] हाँ सर, सही कहा। [sigh]"))
        assertEquals("<breath> देखती हूँ...", ExprTags.toSt3("[breath] देखती हूँ..."))
        assertEquals("<laugh> हाँ सर", St3VoiceEngine.speakable("[laugh] हाँ सर"))   // [ ] बोला न जाए
        assertEquals("हाँ सर, सही कहा।", ExprTags.strip("[laugh] हाँ सर, सही कहा।"))
        assertEquals("सोचती हूँ... ठीक है", ExprTags.strip("[breath] सोचती हूँ... [laugh] ठीक है"))
        assertEquals("आज [1] का मौसम", ExprTags.strip("आज [1] का मौसम"))   // दूसरे [ ] निशान वैसे ही
        assertEquals("[laughing] अरे वाह", ExprTags.forGemini("अरे वाह [laugh]"))
        assertEquals("सोचती हूँ", ExprTags.forGemini("[breath] सोचती हूँ"))
    }

    @Test fun wiredBeforeEveryVoiceAndScreen() {
        assertTrue(src("voice/engine/St3VoiceEngine.kt").contains("HinglishText.toSpeakable(ExprTags.toSt3(text))"))
        assertTrue(src("voice/st3/OfflineVoice.kt").contains("ExprTags.toSt3(text)"))
        assertTrue(src("voice/engine/SpeechPipeline.kt").contains("ExprTags.strip(text1)"))
        assertTrue(src("GeminiTts.kt").contains("ExprTags.forGemini(text0)"))
        assertTrue(src("PhoneVoice.kt").contains("ExprTags.strip(text0)"))
        assertEquals(2, Regex(Regex.escape("ExprTags.strip(ReplyShape.")).findAll(src("DKState.kt")).count())
        assertEquals(5, Regex(Regex.escape("append(exprTagsBlock())")).findAll(src("BrainManager.kt")).count()) // 6 दिसंबर 2026: + हल्का Live कोर (liveCorePrompt)
    }

    // ---------------- prompt
    @Test fun promptRulesOnlyWhereTheyBelong() {
        val st3 = ExprTags.prompt(jarvis = false, st3 = true)
        for (w in listOf("धीरज कुमार सिंह", "[laugh]", "[breath]", "[sigh]", "पांच सौ", "साढ़े चार", "समझ गई सर", "emoji", "\"बॉस\""))
            assertTrue(w, st3.contains(w))
        assertEquals("", ExprTags.prompt(jarvis = true, st3 = true))
        assertEquals("", ExprTags.prompt(jarvis = false, st3 = false))
        val j = JarvisMode.block("")
        assertTrue(j.contains("Tum Jarvis ho") && j.contains("1 se 2 chhoti lines") && j.contains(JarvisMode.GREETING) && j.contains("Never write [laugh]"))
    }

    @Test fun st3PromptInLiveWhenSupertonicSpeaks() {
        Prefs.edit(c) { putBoolean(JarvisMode.PREF, false) }
        com.dk.assistant.voice.engine.VoiceEngines.activeId(c)   // पुराने बदलाव पहले हो जाएँ
        com.dk.assistant.voice.engine.VoiceEngines.sp(c).edit().putString("active", St3VoiceEngine.ID).apply()
        val p = BrainManager(c).liveSystemPrompt(withMemory = false)
        if (com.dk.assistant.voice.engine.VoiceEngines.activeId(c) == St3VoiceEngine.ID) assertTrue(p.contains(ExprTags.DK_ST3))
        Prefs.edit(c) { putBoolean(JarvisMode.PREF, true) }
        assertFalse(BrainManager(c).liveSystemPrompt(withMemory = false).contains(ExprTags.DK_ST3))
        Prefs.edit(c) { putBoolean(JarvisMode.PREF, false) }; JarvisMode.refresh(c)
    }

    // ---------------- temperature
    @Test fun temperatureFollowsMode() {
        VoiceTune.load(c); VoiceTune.setTemp(c, VoiceTune.DEFAULT_TEMP)
        Prefs.edit(c) { putBoolean(JarvisMode.PREF, false) }
        assertEquals(0.80, VoiceTune.temperature(c), 0.0001)
        JarvisMode.set(c, true)
        assertEquals(0.30, VoiceTune.temperature(), 0.0001)
        assertEquals(0.30, VoiceTune.temperature(c), 0.0001)
        JarvisMode.set(c, false)
        assertEquals(0.80, VoiceTune.temperature(), 0.0001)
        assertTrue(src("GeminiLiveSetup.kt").contains("it.temperature(svc)"))
        assertTrue(src("voice/engine/VoiceTune.kt").contains("tune_temp_080_v1"))
    }

    // ---------------- बोलकर बदलना
    @Test fun callJarvisAndDkByVoice() {
        for (t in listOf("जार्विस को बुलाओ", "डीके, जार्विस को बुलाओ", "जार्विस को स्विच करो", "जार्विस पर स्विच करो", "जारविस को बुला दो",
            "switch to jarvis", "jarvis ko bulao", "जार्विस से बात कराओ"))
            assertEquals(t, true, JarvisMode.parse(t))
        for (t in listOf("डीके को बुलाओ", "जार्विस, डीके को बुलाओ", "डीके को वापस लाओ", "switch to dk", "डीके पर स्विच करो"))
            assertEquals(t, false, JarvisMode.parse(t))
        for (t in listOf("जावेद को बुलाओ", "चार्ज को स्विच करो", "जार्विस को मत बुलाओ", "राहुल को बुलाओ", "जार्विस कौन है"))
            assertNull(t, JarvisMode.parse(t))
        assertEquals("जार्विस हाज़िर है सर। बताइए क्या करना है?", JarvisMode.quick(true).ack)
    }

    // ---------------- cleanup (30 नवंबर 2026): on() सिर्फ़ पढ़े, refresh() हाल बदले
    @Test fun onIsPureRefreshSyncs() {
        JarvisMode.set(c, false)
        Prefs.edit(c) { putBoolean(JarvisMode.PREF, true) }
        assertTrue(JarvisMode.on(c)); assertFalse(JarvisMode.active)          // on() = कोई side effect नहीं
        assertTrue(JarvisMode.refresh(c)); assertTrue(JarvisMode.active)      // refresh() = हाल Prefs जैसा
        assertEquals(0.30, VoiceTune.temperature(), 0.0001)
        JarvisMode.set(c, false); assertFalse(JarvisMode.active)
        assertTrue(src("BrainManager.kt").contains("JarvisMode.refresh(ctx) || AssistantPersona.active(ctx) != null"))
        assertTrue(src("voice/engine/VoiceTune.kt").contains("JarvisMode.refresh(c); return temperature()"))
    }

    @Test fun chatPromptDocSitsOnItsFunction() {
        assertTrue(src("BrainManager.kt").contains("/** Baatcheet ke liye chhota prompt = tez jawab. */\n    private fun buildChatPrompt()"))
    }

    @Test fun callNotSureNamesNeedMode() {
        for (n in JarvisMode.CALL_NOT_SURE) assertNull(n, JarvisMode.parse("$n को बुलाओ"))
        assertEquals(true, JarvisMode.parse("जावेद मोड ऑन करो"))             // "मोड" के साथ अब भी JARVIS
    }
}
