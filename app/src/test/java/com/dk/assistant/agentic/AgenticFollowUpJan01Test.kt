package com.dk.assistant.agentic

import com.dk.assistant.MultiGate
import com.dk.assistant.agent.core.AppAgent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1 जनवरी 2027 (मालिक): "डाइट कोक ऐड हुआ, उसी टाइम बोला Red Bull सर्च करके उसे भी कार्ट में ऐड कर दो - नहीं कर पा रहा" +
 * "एजेंटिक मोड चालू = DK लाइव नहीं बोलेगा, फ़ोन का ऑफ़लाइन / फ़ोन का TTS सिर्फ़ काम की लाइन बोलेगा".
 */
class AgenticFollowUpJan01Test {
    private fun src(p: String): String {
        val roots = listOf("src/main/java/com/dk/assistant/", "app/src/main/java/com/dk/assistant/")
        return roots.map { File(it + p) }.first { it.exists() }.readText()
    }

    @Test fun followUpSearchTermIsClean() {
        assertEquals("Red Bull", AppAgent.cleanQuery("Red Bull सर्च करके उसे भी कार्ड में ऐड कर दो"))
        assertEquals("Red Bull", AppAgent.cleanQuery("Red Bull सर्च करके उसे भी कार्ट में ऐड कर दो"))
        assertTrue(AppAgent.queryOk(AppAgent.cleanQuery("Red Bull भी ऐड कर दो"), "Red Bull भी ऐड कर दो"))
        assertEquals("Diet Coke", AppAgent.cleanQuery("search Diet Coke add to cart"))   // पुराना वैसा ही
    }

    @Test fun addsMoreOnlyForAdditions() {
        assertTrue(AgenticCore.addsMore("Red Bull भी कार्ट में ऐड कर दो"))
        assertTrue(AgenticCore.addsMore("add red bull also"))
        assertFalse(AgenticCore.addsMore("नहीं, Pepsi डालो"))
        assertFalse(AgenticCore.addsMore("भीम ऐप खोलो"))
    }

    @Test fun staleUserLineNotUsed() {
        // पिछली बात नए काम को ढकती नहीं = Gemini का नया काम ही ([com.dk.assistant.userFor])
        assertFalse(MultiGate.covered("Red Bull कार्ट में ऐड करो", listOf("Blinkit खोलो और डाइट कोक कार्ट में डालो")))
        val q = src("GeminiLiveQueue.kt")
        assertTrue(q.contains("internal fun GeminiLive.userFor(req: String)"))
        assertTrue(q.contains("val user = userFor(args.optString(\"request\"))"))
    }

    @Test fun runnerChainsInsteadOfCancel() {
        val r = src("AgentRunner.kt")
        assertTrue(r.contains("AgenticCore.addsMore(command)") && r.contains("if (prev == null) job?.cancel()") && r.contains("prev.join()"))
    }

    @Test fun phoneVoiceInsteadOfLive() {
        assertTrue(src("GeminiLive.kt").contains("if (com.dk.assistant.agentic.AgenticVoice.muteLive) return"))
        assertTrue(src("GeminiLiveChecks.kt").contains("AgenticVoice.deafNow()"))
        assertTrue(src("AgentRunner.kt").contains("else if (phoneVoice()) com.dk.assistant.agentic.AgenticVoice.say(svc, line) else stepSink?.invoke(line)"))
        assertTrue(src("GeminiLiveQueue.kt").contains("AgenticVoice.begin()"))
        assertTrue(src("agentic/AgenticVoice.kt").contains("PhoneVoice.say(app, s)"))
        assertEquals("हो गया", AgenticCore.spokenLine("✅ हो गया"))
        assertTrue(AgenticCore.spokenLine("क".repeat(300)).length <= 121)
        assertTrue(AgenticCore.TAIL_ON.contains("say NOTHING"))
    }
}
