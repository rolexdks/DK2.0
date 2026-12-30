package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 30 दिसंबर 2026 (मालिक: "दोबारा जाँचो के बाद दोबारा लिखो भी सही नहीं कर पाता ... कोई चीज़ repeated नहीं होनी चाहिए,
 * suspense / twist / emotion छूटा न हो").
 */
class StoryRecheckDec30Test {
    private val a = StoryOptions()

    @Test fun repeatedPhraseAcrossPartsCaught() {
        val p1 = "नरेशन: राघव की आँखों में आँसू भर आए।\nसीता: चलो घर चलें।"
        val p2 = "नरेशन: फिर राघव की आँखों में आँसू भर आए।\nमोहन: अब क्या होगा?"
        val p3 = "राघव (रोते हुए): माँ की आँखों में आँसू भर आए थे।\nसीता: हाँ।"
        val r = StoryRepeat.phrases(listOf(p1, p2, p3))
        assertTrue(r.any { it.phrase.contains("आँसू") && it.count >= 3 })
        assertEquals(3, r.first { it.phrase.contains("आँसू") }.fixPart)
        // 2 बार चल जाता है
        assertTrue(StoryRepeat.phrases(listOf(p1, p2)).isEmpty())
        // पूरी कहानी की जाँच = लाल, आख़िरी जगह (भाग 3)
        val f = StoryVeteran.findings(listOf(p1, p2, p3), a, 1, null)
        assertTrue(f.any { it.bad && it.part == 3 && it.text.startsWith("दोहराव:") })
        // भाग 3 की अपनी जाँच भी पकड़े (पहले के भाग मिलाकर)
        assertTrue(StoryVeteran.partFindings(p3, 3, 3, 30, a, null, listOf(p1, p2)).any { it.bad && it.text.startsWith("दोहराव:") })
        assertTrue(StoryRepeat.avoidNote(listOf(p1, p2, p3)).contains("do NOT write them again"))
        assertEquals("", StoryRepeat.avoidNote(listOf(p1)))
    }

    @Test fun rewriteSeesWholeStoryAndFeedback() {
        val parts = listOf("राघव: पहला भाग का सुराग।", "सीता: दूसरा।", "मोहन: तीसरा।", "गीता: चौथा भाग का अंत।")
        val req = StoryRecheck.rewriteRequest(a, null, parts, 3, listOf("ट्विस्ट का सुराग नहीं"), 4, "it had 700 words")
        assertTrue(req.contains("पहला भाग का सुराग"))                 // पहले के सारे भाग, सिर्फ़ ठीक पिछला नहीं
        assertTrue(req.contains("[भाग 1-2"))
        assertTrue(req.contains("YOUR LAST TRY WAS REJECTED because it had 700 words"))
        assertTrue(req.contains("missing suspense, twist clue, emotion"))
        assertTrue(req.contains("Rewrite ONLY part 3 of 4"))
        assertFalse(StoryRecheck.rewriteRequest(a, null, parts, 3, listOf("x"), 4).contains("REJECTED"))
        val last = StoryRecheck.rewriteRequest(a, null, parts, 1, listOf("x"), 4)
        assertTrue(last.contains("चौथा भाग"))                         // बाद के भागों की शुरुआत भी
    }

    @Test fun rejectTellsWhy() {
        val p1 = (1..100).joinToString(" ") { "शब्द" }
        val parts = listOf(p1, p1)
        assertNull(StoryAudit.reject(parts, 1, p1 + " और", 150, moral = false))
        assertNotNull(StoryAudit.reject(parts, 1, "छोटा", 150, moral = false)!!.let { if (it.contains("cut short")) it else null })
        val long = (1..700).joinToString(" ") { "शब्द" }
        assertTrue(StoryAudit.reject(parts, 1, long, 150, moral = false)!!.contains("more than"))
        assertEquals("सुधरा भाग 600 शब्द से लंबा था", StoryRecheck.whyHindi("it had 700 words - more than 600"))
        assertTrue(StoryRecheck.whyHindi("the answer was cut off").contains("कट"))
        assertEquals(StoryAudit.acceptable(parts, 1, long, 150, false), StoryAudit.reject(parts, 1, long, 150, false) == null)
    }

    @Test fun previousMatchedById() {
        val sent = listOf("भाग 2: विलेन को सज़ा नहीं", "भाग 2: भावना नहीं")
        val raw = """{"previous":[{"id":1,"problem":"खलनायक का अंत अधूरा","fixed":true},{"id":2,"problem":"","fixed":false}],"problems":[],"no_problem":true,"weakest":""}"""
        val r = StoryAudit.parse(raw, 3)
        val prev = StoryRecheck.byId(r.previous, sent)
        assertEquals(listOf(sent[0] to true, sent[1] to false), prev)
        // बिना id = पुराना ढंग
        assertEquals(listOf("x" to true), StoryRecheck.byId(listOf("x" to true), sent))
        assertEquals(listOf("y" to true), StoryRecheck.byId(listOf("#9 y" to true), sent))
        // नए शब्दों वाली पुरानी बात पर झूठा ✓ नहीं: id से ठीक उसी पर ✗
        val items = listOf(StoryRecheck.Item(2, "विलेन को सज़ा नहीं"), StoryRecheck.Item(2, "भावना नहीं"))
        val m = StoryRecheck.merge(items, emptyList(), prev, setOf(2))
        assertTrue(m[0].fixed); assertFalse(m[1].fixed)
        assertTrue(StoryAudit.previous(sent).contains("P2. भाग 2: भावना नहीं") && StoryAudit.previous(sent).contains("NEVER list one of these again"))
        assertTrue(StoryAudit.SYSTEM.contains("\"id\""))
    }

    @Test fun loopWiring() {
        val dir = listOf("src/main/java/com/dk/assistant", "app/src/main/java/com/dk/assistant").map { File(it) }.first { it.exists() }
        val s = File(dir, "StoryAudit.kt").readText()
        assertTrue(s.contains("fixedOn[which] == parts"))              // बासी सुधरा भाग नहीं
        assertTrue(s.contains("res.cut"))                             // कटा जवाब नहीं लगता
        assertTrue(s.contains("StoryRecheck.FIX_TEMP") && s.contains("StoryRecheck.AUDIT_TEMP"))
        assertTrue(s.contains("सुधार नहीं लगा"))                       // यूज़र को वजह दिखे
        assertTrue(StoryRecheck.FIX_TEMP < 0.9 && StoryRecheck.AUDIT_TEMP < StoryRecheck.FIX_TEMP)
        assertEquals(3, StoryRecheck.FIX_TRIES)
    }
}
