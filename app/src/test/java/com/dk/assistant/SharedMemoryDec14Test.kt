package com.dk.assistant

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 14 दिसंबर 2026 (मालिक, "Unified Cross-Agent Shared Memory + Team Awareness"): पाँचों किरदारों की एक साझा याद -
 * सही नाम, आख़िरी 8 बारी, सार सिर्फ़ 20 से ज़्यादा पर (200 शब्द तक), ऐप दोबारा खुलने पर भी, हर किरदार को TEAM AWARENESS.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SharedMemoryDec14Test {
    private val c: Application get() = ApplicationProvider.getApplicationContext()
    private fun src(p: String) = listOf(File("src/main/java/com/dk/assistant/$p"), File("app/src/main/java/com/dk/assistant/$p")).first { it.exists() }.readText()

    @Before fun setUp() { SharedMemoryManager.resetForTest(); File(c.filesDir, SharedMemoryManager.FILE).delete(); PersonaCore.current = PersonaType.DK }
    @After fun tearDown() { SharedMemoryManager.resetForTest(); PersonaCore.current = PersonaType.DK }

    @Test fun labelsAreOwnerSpec() {
        assertEquals("User", SharedMemoryManager.label(null))
        assertEquals(listOf("DK", "Friday", "Venom", "Jarvis", "Ultron"),
            listOf(PersonaType.DK, PersonaType.FRIDAY, PersonaType.VENOM, PersonaType.JARVIS, PersonaType.ULTRON).map { SharedMemoryManager.label(it) })
    }

    @Test fun windowIsEightAndSummaryOnlyAfterTwenty() {
        val b = SharedMemoryManager.Book()
        for (i in 1..20) SharedMemoryManager.add(b, if (i % 2 == 0) "DK" else "User", "बात नंबर $i", i.toLong())
        assertEquals(20, b.turns.size); assertEquals("", b.summary)   // 20 तक कोई सार नहीं
        assertEquals(8, SharedMemoryManager.transcript(b).lines().size)
        assertTrue(SharedMemoryManager.transcript(b).startsWith("[User]: बात नंबर 13"))
        SharedMemoryManager.add(b, "User", "बात नंबर 21", 21)
        assertEquals(SharedMemoryManager.WINDOW, b.turns.size)
        assertTrue(b.summary.contains("बात नंबर 1 ") || b.summary.contains("बात नंबर 1;"))
        assertTrue(b.summary.contains("बात नंबर 13"))
        assertFalse(b.summary.contains("बात नंबर 14"))
        // अगला सार फिर 20 से ज़्यादा होने पर ही (हर बारी पर नहीं)
        val before = b.summary
        for (i in 22..32) SharedMemoryManager.add(b, "User", "और $i", i.toLong())
        assertEquals(before, b.summary)
    }

    @Test fun summaryNeverOver200Words() {
        val b = SharedMemoryManager.Book()
        for (i in 1..400) SharedMemoryManager.add(b, "User", "लाइन $i यह एक लंबी लाइन है जिसमें बहुत सारे शब्द हैं ताकि सार बड़ा हो जाए", i.toLong())
        assertTrue(b.summary.split(' ').filter { it.isNotBlank() }.size <= SharedMemoryManager.SUMMARY_WORDS)
        assertTrue(b.summary.contains("लाइन 390 "))   // सबसे नई पुरानी बातें बचती हैं (21 + 13k पर सार: आख़िरी 398 पर, 390 तक)
        assertFalse(b.summary.contains("लाइन 5 "))
    }

    @Test fun cleanStripsSwitchTagAndDedupes() {
        val b = SharedMemoryManager.Book()
        assertTrue(SharedMemoryManager.add(b, "Venom", "हम जा रहे हैं...\n[[SWITCH:DK]]", 1))
        assertEquals("हम जा रहे हैं...", b.turns[0].text)
        assertFalse(SharedMemoryManager.add(b, "Venom", "हम जा रहे हैं...", 2))
        assertFalse(SharedMemoryManager.add(b, "User", "   ", 3))
        assertTrue(SharedMemoryManager.clean("x".repeat(500)).length <= SharedMemoryManager.TURN_CHARS)
    }

    @Test fun nashikExampleReachesUltron() {
        SharedMemoryManager.recordUser(c, "Main Nashik mein hoon aur mujhe ek script likhni hai")
        SharedMemoryManager.record(c, SharedMemoryManager.label(PersonaType.DK), "Ji Boss, batao kis cheez ki script chahiye.")
        val live = SharedMemoryManager.liveBlock(c, PersonaType.ULTRON)
        assertTrue(live.contains("[User]: Main Nashik mein hoon aur mujhe ek script likhni hai"))
        assertTrue(live.contains("[DK]: Ji Boss"))
        assertTrue(live.contains("You are Ultron right now"))
        assertTrue(live.contains("Never pretend you don't know what happened with another agent."))
    }

    @Test fun persistsAcrossRestart() {
        SharedMemoryManager.recordUser(c, "Main Nashik mein hoon")
        SharedMemoryManager.record(c, "Jarvis", "Noted, Sir.")
        // पीछे वाला लिखना पूरा होने दो
        val f = File(c.filesDir, SharedMemoryManager.FILE)
        val end = System.currentTimeMillis() + 5000
        while (System.currentTimeMillis() < end && !(f.exists() && f.readText().contains("Noted"))) Thread.sleep(20)
        SharedMemoryManager.resetForTest()   // ऐप दोबारा खुला
        val line = SharedMemoryManager.recentLine(c)
        assertTrue(line, line.contains("User: Main Nashik mein hoon") && line.contains("Jarvis: Noted, Sir."))
        SharedMemoryManager.clear(c)
        assertEquals("", SharedMemoryManager.recentLine(c))
    }

    @Test fun teamBlockForAllFiveVerbatim() {
        for (p in PersonaType.values()) {
            val t = SharedMemoryManager.teamBlock(p)
            assertTrue(t.contains("## TEAM AWARENESS (YOU ARE PART OF BOSS'S 5-AGENT SQUAD)"))
            assertTrue(t.contains("Boss's (Dhiraj Kumar Singh) Android phone"))
            for (n in listOf("DK (Electric Blue)", "Friday (Emerald Green)", "Venom (Deep Purple/Black)", "Jarvis (Amber Gold)", "Ultron (Crimson Red)")) assertTrue(n, t.contains(n))
            assertTrue(t.contains("Ultron mocks Jarvis for being too polite"))
            assertTrue(t.contains("switch_agent(target_agent)"))
            assertTrue(t.contains("2-3 short lines"))
            assertTrue(t.length < 2200)   // Live prompt हल्का रहे
        }
    }

    @Test fun agentStateFollowsPersonaCore() {
        PersonaCore.current = PersonaType.JARVIS
        assertEquals(PersonaType.JARVIS, AgentState.activeAgentState.value)
        PersonaCore.current = PersonaType.DK
        assertEquals(PersonaType.DK, AgentState.activeAgentState.value)
    }

    @Test fun wiredIntoStateAndLive() {
        val st = src("DKState.kt")
        assertTrue(st.contains("SharedMemoryManager.recordUser(appCtx, t)"))
        assertTrue(st.contains("SharedMemoryManager.record(appCtx, SharedMemoryManager.label(speaker)"))
        val setup = src("GeminiLiveSetup.kt")
        assertTrue(setup.contains("DoneTasks.contextFor(svc) + SharedMemoryManager.liveBlock(svc, PersonaCore.active(svc))"))
        assertTrue(setup.contains("if (txt) put(\"maxOutputTokens\", MAX_OUT_TOKENS_TEXT)"))
        assertTrue(src("PersonaCore.kt").contains("SharedMemoryManager.recentLine(c)"))
    }
}
