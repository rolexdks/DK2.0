package com.dk.assistant.connect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 22 दिसंबर 2026 (issue #739 / #741): Live शुरू होते समय कोई खाता नहीं जुड़ा था = connector_task ही नहीं था,
 * बीच में Gmail जोड़ा तब भी मेल नहीं गया. अब tool हमेशा; असली हाल ConnectorRunner हर बार देखता है.
 */
class ConnectorLiveMidDec22Test {
    private fun src(f: String) = listOf(File("src/main/java/com/dk/assistant/$f"), File("app/src/main/java/com/dk/assistant/$f")).first { it.exists() }.readText()

    @Test fun noneConnected_stillGivesTool() {
        assertNull("पुराना नियम वैसा: describe खाली पर null", ToolText.describe(emptyList()))
        assertTrue(src("connect/ConnectorTool.kt").contains("} catch (_: Exception) { null } ?: ToolText.NONE_YET"))
        val o = ConnectorTool.declarationFor(ToolText.NONE_YET)
        assertEquals("connector_task", o.getString("name"))
        assertEquals(ToolText.NONE_YET, o.getString("description"))
    }

    @Test fun noneYet_honestAndRealActions() {
        val t = ToolText.NONE_YET
        assertTrue("खुद जोड़ने का नाटक नहीं", t.contains("never say you are connecting"))
        assertTrue(t.contains("सेटिंग्स → कनेक्टर"))
        assertTrue(t.contains("confirmed=true") && t.contains("Say done ONLY"))
        // उदाहरण वाले नाम असली Gmail actions हों
        val real = Catalog.GMAIL.tools.map { it.name }.toSet()
        listOf("search", "read", "draft", "send").forEach { assertTrue(it, it in real && t.contains("$it(")) }
        assertTrue(t.contains("send(to,subject,body)[ASK FIRST]"))
        assertTrue(Catalog.GMAIL.tools.first { it.name == "send" }.risky)
    }

    @Test fun connectedList_mentionsLaterAccounts() {
        val d = ToolText.describe(listOf(Catalog.DRIVE)).orEmpty()
        assertTrue(d.contains(ToolText.LATER.trim()))
        assertTrue(d.contains("drive:"))
    }
}
