package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 30 नवंबर 2026 (मालिक): (1) "ठीक है, देखता हूँ" सिर्फ़ उस काम में, जिसमें सच में समय लगे - आम सवाल / तुरंत होने वाले काम में नहीं.
 * (2) बोलना ख़त्म होते ही "Speaking" से तुरंत Thinking / Processing / Researching - अटका न दिखे.
 */
class SpeakStateNov30Test {
    private fun src(rel: String) = listOf(File("src/main/java/com/dk/assistant/$rel"), File("app/src/main/java/com/dk/assistant/$rel"))
        .first { it.exists() }.readText()

    // ---------- (2) Speaking अटकना नहीं ----------
    @Test fun speaking_ends_into_thinking_when_work_runs() {
        // जड़ वाला हाल: बारी खुली (tool बीच में) + खोज चल रही -> पहले null (Speaking पर अटका), अब तुरंत THINKING
        assertEquals(Mode.THINKING, SpeakEnd.next(Mode.SPEAKING, playing = false, turnActive = true, work = true, silentMs = 0))
        // फ़ोन का काम (WORKING) था -> वही लौटे (Processing)
        assertEquals(Mode.WORKING, SpeakEnd.next(Mode.SPEAKING, false, true, true, 0, before = Mode.WORKING))
        // बारी ख़त्म, कोई काम नहीं -> सुनना
        assertEquals(Mode.LISTENING, SpeakEnd.next(Mode.SPEAKING, false, false, false, 0))
        // अभी बज रहा = कुछ नहीं बदलो
        assertNull(SpeakEnd.next(Mode.SPEAKING, true, true, true, 0))
        // बारी खुली, कोई काम नहीं: शब्दों के बीच का छोटा ठहराव = Speaking ही; लंबा = THINKING
        assertNull(SpeakEnd.next(Mode.SPEAKING, false, true, false, 200))
        assertEquals(Mode.THINKING, SpeakEnd.next(Mode.SPEAKING, false, true, false, SpeakEnd.GRACE_MS))
        // Speaking था ही नहीं = छुओ मत
        assertNull(SpeakEnd.next(Mode.THINKING, false, true, true, 5_000))
    }

    @Test fun quick_line_keeps_thinking_old_rules_same() {
        // "एक सेकंड, सर्च करके बताती हूँ" (quick) के बाद खोज चल रही = THINKING (पहले IDLE)
        assertEquals(Mode.THINKING, SpeakEnd.afterLine(Mode.SPEAKING, Mode.THINKING, quick = true))
        assertEquals(Mode.WORKING, SpeakEnd.afterLine(Mode.SPEAKING, Mode.WORKING, quick = true))
        // पुराना व्यवहार वैसा ही (पूरा जवाब बोला = IDLE; WORKING = WORKING)
        assertEquals(Mode.IDLE, SpeakEnd.afterLine(Mode.SPEAKING, Mode.THINKING, quick = false))
        assertEquals(Mode.WORKING, SpeakEnd.afterLine(Mode.SPEAKING, Mode.WORKING, quick = false))
        assertEquals(Mode.IDLE, SpeakEnd.afterLine(Mode.LISTENING, Mode.IDLE, quick = false))
        assertNull(SpeakEnd.afterLine(Mode.WORKING, Mode.IDLE, quick = false))
    }

    @Test fun wiring_in_player_and_speaker() {
        val p = src("GeminiLivePlayer.kt")
        assertTrue(p.contains("speakDone()") && p.contains("SpeakEnd.next(") && p.contains("markSpeaking()"))
        // पुरानी शर्त (बारी ख़त्म = सुनना) वैसी ही, उसके बाद नई जाँच - बारी खुली हो तब भी Speaking न अटके
        assertTrue(p.indexOf("if (!turnActive && DKState.mode == Mode.SPEAKING) idleMode()") < p.indexOf("if (speakDone() != null) speakingSet = false"))
        assertTrue(src("GeminiLive.kt").contains("SpeakEnd.RECHECKS"))
        assertTrue(src("Speaker.kt").contains("SpeakEnd.afterLine(DKState.mode, prev, quick)"))
    }

    // ---------- (1) "देखता हूँ" सिर्फ़ धीमे काम में ----------
    @Test fun wait_line_only_when_slow() {
        // आम बात / याद वाले tool पर कभी नहीं
        assertFalse(SlowAck.wants("remember_fact") || SlowAck.wants("current_time") || SlowAck.wants("task_status"))
        // खोज जैसे धीमे काम = 1.8 s बाद भी चले तो; फ़ोन का काम = 4.5 s बाद भी चले तो (टॉर्च / ऐप खोलना तुरंत होता है)
        assertTrue(SlowAck.wants("web_search") && SlowAck.wants("phone_task"))
        assertEquals(SlowAck.DELAY_MS, SlowAck.delayFor("web_search"))
        assertEquals(SlowAck.WORK_DELAY_MS, SlowAck.delayFor("phone_task"))
        assertTrue(SlowAck.WORK_DELAY_MS > SlowAck.DELAY_MS)
        // लड़का / लड़की
        assertEquals("ठीक है सर, एक मिनट देखता हूँ।", SlowAck.line("web_search", female = false))
        assertEquals(SlowAck.LINE, SlowAck.line("local_info", female = true))
        assertEquals("ठीक है सर, कर रहा हूँ।", SlowAck.line("phone_task", female = false))
        assertTrue(SlowAck.ALL_LINES.containsAll(listOf(SlowAck.LINE, SlowAck.LINE_M, SlowAck.WORK_LINE, SlowAck.WORK_LINE_M)))
        assertTrue(src("voice/HeyDk.kt").contains("SlowAck.ALL_LINES"))
        assertTrue(src("GeminiLiveTools.kt").contains("SlowAck.delayFor(name)") && src("GeminiLiveTools.kt").contains("SlowAck.line(name, female)"))
    }

    @Test fun prompts_no_waiting_line_before_tools() {
        val lite = LivePromptLite.rules(female = false, oneKey = false)
        assertTrue(lite.contains("NO waiting line"))
        assertFalse(lite.contains("say ONE short line"))
        val bm = src("BrainManager.kt")
        assertFalse(bm.contains("FIRST say one short honest line that you are checking"))
        assertTrue(bm.contains("Do NOT say a waiting line first"))
        // DK की अपनी (बैकअप) खोज: तुरंत नहीं, देर हो तभी
        val ar = src("AgentRunner.kt")
        assertTrue(ar.contains("delay(SlowAck.SEARCH_DELAY_MS)") && ar.contains("if (d.isCompleted) return@launch"))
    }
}
