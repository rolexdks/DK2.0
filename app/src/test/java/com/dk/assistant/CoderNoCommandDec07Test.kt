package com.dk.assistant

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 7 दिसंबर 2026 (मालिक): कोडिंग एजेंट "AI ने 3 बार लगातार काम की कोई कमांड नहीं भेजी" पर रुकता था. जड़ें:
 * 1) खाली / "null" जवाब (सोचने वाले मॉडल की सीमा सोच में खत्म) कोडर तक जाता था, 2) "Read: x" / "### READ: x" / JSON कमांड अनदेखी,
 * 3) Lang.sys का "हमेशा हिंदी में जवाब" (final rule) कमांड वाले prompt पर भी - मॉडल हिंदी में योजना लिखते थे.
 */
class CoderNoCommandDec07Test {

    private fun src(name: String): String {
        var d: File? = File("").absoluteFile
        while (d != null) {
            listOf(File(d, "src/main/java/com/dk/assistant/$name"), File(d, "app/src/main/java/com/dk/assistant/$name"))
                .firstOrNull { it.exists() }?.let { return it.readText() }
            d = d.parentFile
        }
        error("$name नहीं मिला")
    }

    @Test fun lowercaseAndHeadingCommandsAreRead() {
        val acts = Solo.parse("Read: src/A.kt\n### GREP: fun go\nlist: app/src\nCheck")
        assertEquals(Solo.Act.Read("src/A.kt"), acts[0])
        assertEquals(Solo.Act.Grep("fun go"), acts[1])
        assertEquals(Solo.Act.ListFiles("app/src"), acts[2])
        assertEquals(Solo.Act.Check, acts[3])
        // आम वाक्य कमांड नहीं
        assertTrue(Solo.parse("Read the file first, then check everything").isEmpty())
        assertTrue(Solo.parse("मैं पहले docs पढ़ता हूँ").isEmpty())
    }

    @Test fun jsonCommandsAreRead() {
        val acts = Solo.parse("```json\n{\"tool\":\"read\",\"path\":\"app/src/main/A.kt\"}\n```\n{\"tool\":\"grep\",\"pattern\":\"fun x\"}")
        assertEquals(Solo.Act.Read("app/src/main/A.kt"), acts[0])
        assertEquals(Solo.Act.Grep("fun x"), acts[1])
        val many = Solo.parse("{\"commands\":[{\"action\":\"list\",\"path\":\"app\"},{\"action\":\"check\"},{\"action\":\"done\",\"title\":\"T\",\"summary\":\"हो गया\"}]}")
        assertEquals(listOf(Solo.Act.ListFiles("app"), Solo.Act.Check, Solo.Act.Done("T", "हो गया")), many)
        // बदलाव JSON में = साफ़ वजह (Bad), चुपचाप "कमांड नहीं" नहीं
        assertTrue(Solo.parse("{\"tool\":\"edit\",\"path\":\"a.kt\",\"find\":\"x\",\"replace\":\"y\"}").single() is Solo.Act.Bad)
        // इंटरनेट खोज वाला JSON यहाँ नहीं (AgentWeb उसे पहचानता है)
        assertTrue(Solo.parse("{\"web\":{\"query\":\"x\"}}").isEmpty())
        // कमांड पहले से हों तो JSON नहीं जुड़ता
        assertEquals(1, Solo.parse("READ: a.kt\n{\"tool\":\"read\",\"path\":\"b.kt\"}").size)
    }

    @Test fun missKindAndNudge() {
        assertEquals(Solo.Miss.EMPTY, Solo.miss(""))
        assertEquals(Solo.Miss.EMPTY, Solo.miss("null"))
        assertEquals(Solo.Miss.EMPTY, Solo.miss(Solo.EMPTY_REPLY))
        assertEquals(Solo.Miss.PROSE, Solo.miss("मैं पहले फ़ाइल देखूँगा"))
        assertTrue(Solo.missNote("").contains("खाली"))
        // रिपोर्ट में AI की बातें हूबहू नहीं (मनगढ़ंत बातें user तक नहीं) - सिर्फ़ स्क्रीन-लॉग में नमूना
        assertFalse(Solo.missNote("मैं पहले फ़ाइल देखूँगा").contains("देखूँगा"))
        assertTrue(Solo.missSample("मैं  पहले\nफ़ाइल देखूँगा") == "मैं पहले फ़ाइल देखूँगा")
        assertTrue(Solo.noAction("", 1, "काम").startsWith("Your last reply was EMPTY"))
        assertFalse(Solo.noAction("x", 1, "बटन जोड़ो").contains("बटन जोड़ो"))
        val second = Solo.noAction("x", 2, "बटन जोड़ो")
        assertTrue(second.contains("बटन जोड़ो")); assertTrue(second.contains("LIST: app/src/main"))
    }

    @Test fun commandPromptHasNoHindiReplyRule() {
        // Lang.sys कमांड वाले prompt पर दूसरा "हमेशा हिंदी में जवाब" नियम नहीं जोड़ता
        val sys = Lang.sys(Solo.SYSTEM, Lang.HINDI)
        assertEquals(Solo.SYSTEM, sys)
        assertTrue(Solo.SYSTEM.contains("ONLY commands"))
        assertFalse(sys.contains("always REPLY in Hindi"))
    }

    @Test fun emptyContentIsNotTheWordNull() {
        assertEquals("", CoderAi.contentText(null))
        assertEquals("", CoderAi.contentText(JSONObject.NULL))
        assertEquals("", CoderAi.contentText("null"))
        assertEquals("READ: a", CoderAi.contentText("READ: a"))
        assertEquals("READ: a\nCHECK", CoderAi.contentText(JSONArray().put(JSONObject().put("type", "text").put("text", "READ: a\n")).put(JSONObject().put("type", "text").put("text", "CHECK"))))
        // खाली जवाब = अगला मॉडल / API (कोडर तक "" नहीं)
        val ai = src("CoderAi.kt")
        assertTrue(ai.contains("if (sb.isBlank()) throw AiException(EMPTY"))
        assertTrue(ai.contains("if (text.isEmpty()) throw AiException(EMPTY"))
        assertTrue(ai.contains("if (e.code == EMPTY)"))
        val team = src("SevenTeam.kt")
        assertTrue(team.contains("Solo.noAction(reply, formatErrs.size, task)"))
        assertTrue(team.contains("Solo.missNote(reply)"))
    }
}
