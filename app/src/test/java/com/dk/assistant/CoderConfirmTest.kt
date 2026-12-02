package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 14 नवंबर 2026 (मालिक): कोडिंग एजेंट पहले समझे, बताए, हाँ के बाद काम; PR जाँच समझ से पहले नहीं */
class CoderConfirmTest {
    /**
     * 2 दिसंबर 2026 (मालिक ने नियम बदला: "अनुमति नहीं माँगना… सिर्फ़ PR मर्ज करने की मंज़ूरी मुझसे माँगे, और कहीं नहीं").
     * पुराना नियम (14 नवंबर: हर काम से पहले हाँ) मालिक ने खुद हटाया - साफ़ काम बिना रुके, सवाल हो तो सिर्फ़ सवाल.
     */
    @Test fun startsWithoutAsking_onlyQuestionsWait() {
        assertTrue(CoderConfirm.autoStart(solo = true, needsAnswer = false))
        assertTrue(CoderConfirm.autoStart(solo = false, needsAnswer = false))
        assertFalse(CoderConfirm.autoStart(solo = true, needsAnswer = true))
    }

    /** "लागू करो?" / समझ वाला popup नहीं, push से पहले पूछना नहीं - सिर्फ़ merge की मंज़ूरी बची */
    @Test fun noApprovalPopups_exceptMerge() {
        val src = listOf(File("src/main/java/com/dk/assistant/CodingActivity.kt"), File("app/src/main/java/com/dk/assistant/CodingActivity.kt"))
            .first { it.exists() }.readText()
        val render = src.substringAfter("    private fun render() {").substringBefore("\n    private fun ")
        assertFalse(render.contains("popUnderstanding()"))
        assertFalse(src.contains("GitHub पर push करें?"))
        assertTrue(src.contains("fun confirmMerge("))
    }

    @Test fun repoDoctorKeywordsDoNotHijackSevenAgent() {
        // नवंबर 2026: पुराना शब्द-पकड़ रास्ता हटा - रिपो डॉक्टर "रिपो की हालत" जैसे शब्दों से काम कभी नहीं छीनता
        val src = java.io.File("src/main/java/com/dk/assistant/RepoDoctorRunner.kt").readText()
        val intercept = src.substringAfter("fun intercept(").substringBefore("\n    }\n")
        assertFalse(intercept.contains("RepoDoctor.isStatusAsk("))
    }

    @Test fun understandingChoicesHaveYesChangeCancel() {
        val ch = FollowUp.forUnderstanding(emptyList(), emptyList())
        assertTrue(ch.first().label.contains("हाँ"))
        assertTrue(ch.any { it.act == FollowUp.Act.TYPE })
        assertTrue(ch.any { it.text == "रद्द" })
    }

    @Test fun popupMessage() {
        val m = CoderConfirm.message("होम पर नया बटन जोड़ना है", "", listOf("बटन", "रंग"), emptyList())
        assertTrue(m.startsWith("होम पर नया बटन"))
        assertTrue(m.contains("1. बटन") && m.contains("2. रंग"))
        assertTrue(m.contains("हाँ"))
        val q = CoderConfirm.message("", "brief", emptyList(), listOf("कौन सी स्क्रीन?"))
        assertTrue(q.startsWith("brief") && q.contains("कौन सी स्क्रीन?"))
        assertEquals("❓ काम से पहले एक बात साफ़ कीजिए", CoderConfirm.title(true))
    }

    @Test fun cloneNameParsing() {
        assertEquals("rolexdkscreation-max" to "DK2.0", RepoCloneCore.parse("https://github.com/rolexdkscreation-max/DK2.0"))
        assertEquals("a" to "b", RepoCloneCore.parse("a/b"))
        assertEquals("a" to "b", RepoCloneCore.parse("github.com/a/b.git"))
        assertEquals("a" to "b", RepoCloneCore.parse("git@github.com:a/b.git"))
        assertEquals("a" to "b", RepoCloneCore.parse("https://github.com/a/b/tree/main/src"))
        assertEquals(null, RepoCloneCore.parse("only"))
        assertEquals(null, RepoCloneCore.parse("../x"))
        assertEquals(null, RepoCloneCore.parse("a b/c"))
        assertEquals("DK2.0-rolexdkscreation-max", RepoCloneCore.folder("rolexdkscreation-max", "DK2.0"))
    }

    @Test fun cloneSummary() {
        val d = File(System.getProperty("java.io.tmpdir"), "rc_" + System.nanoTime()).apply { mkdirs() }
        try {
            File(d, "app/src").mkdirs()
            File(d, "app/src/A.kt").writeText("fun a() {}")
            File(d, "app/src/B.kt").writeText("fun b() {}")
            File(d, "README.md").writeText("# hi")
            File(d, ".dkai").mkdirs(); File(d, ".dkai/config.json").writeText("{}")
            val s = RepoCloneCore.summary(d)
            assertEquals(3, s.files)
            assertEquals("Kotlin" to 2, s.langs.first())
            assertEquals(listOf("app/", "README.md"), s.tops)
            val r = RepoCloneCore.report("a/b", s, d.path)
            assertTrue(r.contains("3 फ़ाइलें") && r.contains("Kotlin 2"))
            assertTrue(RepoCloneCore.checkTask("a/b", s).contains("कोई बदलाव नहीं"))
        } finally { d.deleteRecursively() }
    }
}
