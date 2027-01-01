package com.dk.assistant.agentic

import com.dk.assistant.agent.hybrid.AgentCursor
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1 जनवरी 2027 (मालिक का वीडियो - "भविष्य" जैसा एजेंटिक मोड): कई काम एक साथ, ऐप इंस्टॉल + Google / फ़ोन नंबर से लॉगिन,
 * OTP की "Allow", कोई इधर-उधर की बात / "और कुछ?" नहीं, हर कदम कर्सर के बुलबुले में, और Skydive जैसा बादल वाला कर्सर.
 */
class SkydiveAgenticJan01Test {
    private fun src(p: String): String {
        val roots = listOf("src/main/java/com/dk/assistant/", "app/src/main/java/com/dk/assistant/")
        return roots.map { File(it + p) }.first { it.exists() }.readText()
    }

    @Test fun phoneNoteCoversVideoFlow() {
        val n = AgenticCore.phoneNote(AgenticCore.Grants())
        for (k in listOf("SEVERAL TASKS", "Play Store", "Continue with Google", "Allow", "NO CHIT-CHAT")) assertTrue(k, n.contains(k))
    }

    @Test fun noFollowUpQuestionInAgentic() {
        val l = AgenticCore.liveLine(true, AgenticCore.Grants())
        assertTrue(l.contains("और कुछ?"))
        assertTrue(AgenticCore.TAIL_ON.contains("overrides") && AgenticCore.TAIL_ON.contains("phone_task"))
        assertTrue(AgenticCore.LITE_ON.length < 140)
        // हर Live / chat prompt में नाम-नियम से पहले एजेंटिक आख़िरी नियम
        val b = src("BrainManager.kt")
        val tails = Regex("AgenticMode\\.tailLine\\(ctx\\)").findAll(b).count()
        val names = Regex("append\\(NameRule\\.placement(Short)?\\(").findAll(b).count()
        assertTrue("tail=$tails names=$names", tails >= names && tails >= 3)
    }

    @Test fun cursorIsSkydiveCloudAndNarrates() {
        val v = src("agent/hybrid/SkyCursorView.kt")
        assertTrue(v.contains("Path.Op.UNION") && v.contains("fun motion(") && v.contains("fun label("))
        assertTrue(src("AgentRunner.kt").contains("TapCursor.say(line)"))
        assertTrue(src("caption/CaptionCore.kt").contains("onFinish"))
    }

    @Test fun bubbleFlipsToRoomySide() {
        assertFalse(AgentCursor.flipFor(100, 1080, 600))   // दाएँ जगह बहुत
        assertTrue(AgentCursor.flipFor(900, 1080, 600))    // दाएँ कम, बाएँ ज़्यादा
        assertFalse(AgentCursor.flipFor(200, 500, 600))    // दोनों कम, बाएँ और भी कम = दाएँ ही
    }
}
