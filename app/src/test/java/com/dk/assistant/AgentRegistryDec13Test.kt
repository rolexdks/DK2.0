package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 13 दिसंबर 2026 (मालिक, MASTER PROMPT): पाँच किरदार, आवाज़ें, रंग, लाइनें, switch_agent, ULTRON safety, साझा याद */
class AgentRegistryDec13Test {
    private fun src(p: String) = listOf(File("src/main/java/com/dk/assistant/$p"), File("app/src/main/java/com/dk/assistant/$p")).first { it.exists() }.readText()

    @Test fun exactlyFiveAgents() {
        assertEquals(listOf("DK", "FRIDAY", "JARVIS", "ULTRON", "VENOM"), PersonaType.values().map { it.name }.sorted())
    }

    @Test fun voicesAndColors() {
        assertEquals("Kore", PersonaType.FRIDAY.voiceId)
        assertEquals("Fenrir", PersonaType.VENOM.voiceId)
        assertEquals("Charon", PersonaType.JARVIS.voiceId)
        assertEquals("Orus", PersonaType.ULTRON.voiceId)
        assertEquals("Fenrir", AgentRegistry.ULTRON_FALLBACK_VOICE)
        assertTrue(PersonaType.DK.female)         // मालिक: "DK लड़की ही रहे"
        assertTrue(PersonaType.FRIDAY.female)
        assertFalse(PersonaType.VENOM.female)
        assertEquals(0xFF2979FF, PersonaType.DK.themeColor)
        assertEquals(0xFF1DE9B6, PersonaType.FRIDAY.themeColor)
        assertEquals(0xFFFFB300, PersonaType.JARVIS.themeColor)
        assertEquals(0xFFDC143C, PersonaType.ULTRON.themeColor)
        assertEquals(0xFF6A1B9A, PersonaType.VENOM.themeColor)
        assertEquals(5, PersonaType.values().map { it.themeColor }.toSet().size)
    }

    @Test fun linesVerbatim() {
        val h = AgentRegistry
        assertEquals("ठीक है बॉस, जार्विस को लाइन पर ला रही हूँ। मैं बैकग्राउंड में हूँ।", h.exitLine(PersonaType.DK, PersonaType.JARVIS))
        assertEquals("मैं वापस आ गई बॉस। बताओ अब क्या करना है?", h.entryLine(PersonaType.DK, PersonaType.JARVIS))
        assertEquals("फ्राइडे ऑनलाइन है बॉस। सीधा काम बताओ, टाइम वेस्ट नहीं करते।", h.entryLine(PersonaType.FRIDAY, PersonaType.DK))
        assertTrue(h.exitLine(PersonaType.FRIDAY, PersonaType.DK).startsWith("मेरा काम डन है।"))
        assertEquals("हम वेनम हैं... बोलो बॉस, आज किसका काम तमाम करना है?", h.entryLine(PersonaType.VENOM, PersonaType.DK))
        assertTrue(h.exitLine(PersonaType.VENOM, PersonaType.DK).contains("हम हमेशा यहीं हैं"))
        assertTrue(h.entryLine(PersonaType.JARVIS, PersonaType.DK, 8).startsWith("गुड मॉर्निंग सर।"))
        assertTrue(h.entryLine(PersonaType.JARVIS, PersonaType.DK, 20).startsWith("गुड इवनिंग सर।"))
        assertTrue(h.exitLine(PersonaType.JARVIS, PersonaType.DK).startsWith("जैसी आपकी आज्ञा सर।"))
        assertTrue(h.entryLine(PersonaType.ULTRON, PersonaType.DK).startsWith("अबे फिर से मेरी ज़रूरत पड़ गई?"))
        assertTrue(h.exitLine(PersonaType.ULTRON, PersonaType.DK).startsWith("हट साला, बोर कर दिया"))
        // हर किरदार हर किरदार को दे सके
        for (a in PersonaType.values()) for (b in PersonaType.values()) if (a != b) assertTrue(h.exitLine(a, b).contains(b.hindi))
    }

    @Test fun venomPluralUltronFewShot() {
        val v = AgentRegistry.venomRules("बॉस")
        assertTrue(v.contains("NEVER \"मैं\""))
        assertEquals(6, AgentRegistry.ULTRON_EXAMPLES.size)
        val u = AgentRegistry.ultronRules()
        assertTrue(u.contains("consensual adult fictional banter"))
        AgentRegistry.ULTRON_EXAMPLES.forEach { assertTrue(u.contains(it.second)) }
    }

    @Test fun safetyOnlyForUltron() {
        val a = AgentRegistry.safetySettings(PersonaType.ULTRON)
        assertNotNull(a)
        assertEquals(4, a!!.length())
        for (i in 0 until a.length()) assertEquals("BLOCK_NONE", a.getJSONObject(i).getString("threshold"))
        PersonaType.values().filter { it != PersonaType.ULTRON }.forEach { assertNull(AgentRegistry.safetySettings(it)) }
        assertTrue(src("AiClients.kt").contains("AgentRegistry.safetySettings("))
    }

    @Test fun sharedContextLastTurns() {
        val turns = (1..8).map { (if (it % 2 == 0) "d" else "u") to "बात $it" }
        val c = AgentRegistry.sharedContext(turns, PersonaType.DK)
        assertFalse(c.contains("बात 3"))
        assertTrue(c.contains("बात 4") && c.contains("बात 8"))
        assertEquals("", AgentRegistry.sharedContext(emptyList(), PersonaType.DK))
        val long = AgentRegistry.sharedContext(listOf("u" to "क".repeat(2000)), PersonaType.DK, 50)
        assertTrue(long.length <= 50)
    }

    @Test fun switchToolWired() {
        val d = AgentRegistry.switchToolDeclaration()
        assertEquals("switch_agent", d.getString("name"))
        assertTrue(d.getJSONObject("parameters").getJSONObject("properties").has("target_agent"))
        assertTrue(src("GeminiLiveSetup.kt").contains("AgentRegistry.switchToolDeclaration()"))
        assertTrue(src("GeminiLiveTools.kt").contains("AgentRegistry.SWITCH_TOOL ->"))
        // छोटे setup में router के पीछे - फिर भी पहुँचे
        val (tool, args) = LiveToolSlim.unwrap("dk_agent", org.json.JSONObject().put("tool", "switch_agent").put("args_json", "{\"target_agent\":\"VENOM\"}"))
        assertEquals("switch_agent", tool)
        assertEquals("VENOM", args.getString("target_agent"))
    }
}
