package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * 6 दिसंबर 2026 (मालिक): (1) "thinking" सिर्फ़ असली सोच पर, बाकी असली हालत (जवाब का इंतज़ार / Reading / Editing / Running),
 * (2) DK Live पूरा सुने, हूबहू लिखे, अधूरी बात पर "शायद आपने कहा …? सही है?".
 */
class RealStatusLiveHearDec06Test {
    private fun src(n: String) = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()
    private val P = CoderLive.Phase.values().toList()

    @Before fun reset() { CoderLive.clear() }

    @Test fun allStatesExist() {
        assertEquals(listOf("IDLE", "WAITING_API", "THINKING", "READING_FILE", "EDITING_FILE", "WRITING_FILE", "RUNNING_COMMAND", "SEARCHING", "DONE"), P.map { it.name })
    }

    @Test fun apiWait_isNotThinking() {
        CoderLive.begin()
        assertEquals("", CoderLive.phaseLabel())                       // कुछ नहीं चल रहा = छिपा
        CoderLive.thinkStart()
        assertEquals(CoderLive.Phase.WAITING_API, CoderLive.phase)
        assertEquals("जवाब का इंतज़ार", CoderLive.phaseLabel())
        CoderLive.thinkText("plan")                                    // जवाब का पाठ = सोच नहीं
        assertEquals(CoderLive.Phase.WAITING_API, CoderLive.phase)
        CoderLive.reasoning("मॉडल का असली reasoning")
        assertEquals("Thinking", CoderLive.phaseLabel())
        CoderLive.thinkEnd()
        assertEquals("", CoderLive.phaseLabel())                       // खत्म = तुरंत हटा
    }

    @Test fun errorOrTimeout_clearsLabel() {
        CoderLive.begin()
        try { CoderLive.doing(CoderLive.Phase.READING_FILE, "app/src/X.kt") { throw IllegalStateException("timeout") } } catch (_: IllegalStateException) { }
        assertEquals("", CoderLive.phaseLabel())
        CoderLive.thinkStart(); CoderLive.end()
        assertEquals(CoderLive.Phase.DONE, CoderLive.phase); assertEquals("", CoderLive.phaseLabel())
    }

    @Test fun toolLabels_fromRealCalls() {
        CoderLive.begin()
        val got = CoderLive.doing(CoderLive.phaseFor("read"), "app/src/main/Foo.kt") {
            assertEquals("Reading Foo.kt", CoderLive.phaseLabel())
            val t = CoderLive.toolStart("getContent")
            assertEquals("Running getContent", CoderLive.phaseLabel())   // अंदर की GitHub कॉल
            CoderLive.toolEnd(t, true)
            assertEquals("Reading Foo.kt", CoderLive.phaseLabel())       // वापस पिछली
            1
        }
        assertEquals(1, got)
        assertEquals("Editing Bar.kt", CoderLive.doing(CoderLive.phaseFor("edit"), "a/Bar.kt") { CoderLive.phaseLabel() })
        assertEquals("Writing New.kt", CoderLive.doing(CoderLive.phaseFor("write"), "a/New.kt") { CoderLive.phaseLabel() })
        assertTrue(CoderLive.doing(CoderLive.phaseFor("grep"), "app") { CoderLive.phaseLabel() }.startsWith("Searching"))
        assertEquals(null, CoderLive.phaseFor("suggest"))
        assertEquals("", CoderLive.phaseLabel())
        for (p in P) assertFalse(p.name, p != CoderLive.Phase.THINKING && CoderLive.phaseLabel(p, "x").contains("Thinking", true))
    }

    @Test fun doneList_hasRealTypes() {
        CoderLive.begin()
        CoderLive.file("a/X.kt", CoderLive.HOW_READ); CoderLive.file("a/Y.kt", CoderLive.HOW_WRITE)
        CoderLive.toolEnd(CoderLive.toolStart("listWorkflowRuns"), true)
        CoderLive.step("रिपॉज़िटरी क्लोन कर रहा हूँ…")
        val t = CoderLive.view().all.map { CoderLive.typeOf(it) }
        assertEquals(listOf("पढ़ा", "बदला", "चलाया", "पढ़ा"), t)
        assertEquals("[पढ़ा] फ़ाइल पढ़ी: X.kt", CoderLive.typedLabel(CoderLive.view().all.first()))
    }

    @Test fun screen_usesRealPhase_notThinkingFallback() {
        val v = src("CoderLiveView.kt")
        assertTrue(v.contains("CoderLive.phaseLabel(v.phase, v.phaseOf)"))
        assertFalse(v.contains("if (v.thinking) \"सोच रहा है…\" else \"सोच\""))
        assertTrue(v.contains("CoderLive.typedLabel(e)"))
        assertTrue(src("CodingAgent.kt").contains("CoderLive.doing(CoderLive.phaseFor(tool)"))
        val ai = src("CoderAi.kt")
        assertTrue(ai.contains("CoderLive.reasoning(") && ai.contains("reasoning_content"))
    }

    @Test fun live_listensFully_andVerbatim() {
        assertTrue(LiveListen.PATIENCE_MS in 200..400)
        val mic = src("GeminiLiveMic.kt")
        assertTrue(mic.contains("CLIENT_END_MS, now) + LiveListen.PATIENCE_MS else 0"))
        assertTrue(mic.contains("turnDet.silentMs >= TurnEnd.EARLY_END_MS + LiveListen.PATIENCE_MS"))
        assertTrue(src("GeminiLiveSetup.kt").contains("FAST_START + LiveListen.RULE"))
        assertTrue(LiveListen.RULE.contains("शायद आपने कहा") && LiveListen.RULE.contains("exact words") && LiveListen.RULE.contains("do NOT act"))
        assertEquals(listOf("hi-IN", "en-IN"), LiveListen.CAPTION_LANGS)
        assertEquals("VERBATIM", LiveListen.CAPTION_MODE)
        assertTrue(src("LiveCaption.kt").contains("LiveListen.hintRejected(code, r)"))
        assertTrue(LiveListen.hintRejected(1007, "Request contains an invalid argument."))
        assertFalse(LiveListen.hintRejected(1008, "models/x is not found"))
        assertFalse(LiveListen.hintRejected(1011, "model overloaded"))
        assertEquals("hi-IN", LiveVoice.LANGUAGE)
    }
}
