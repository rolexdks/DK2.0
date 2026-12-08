package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 8 दिसंबर 2026 (मालिक का Edge Glow काम, branch feature/dk-edge-glow-orb-and-1208-0737 - 24 commit, फिर भी fail):
 * 1. पुराना test ठीक वही पुराना व्यवहार माँगता था जो user ने बदलने को कहा (notifAllowed(false, true) == false), पर
 *    "पुराने assertion मत बदलो" की छूट सिर्फ़ "हटाओ/remove" पर थी - एजेंट code को दोनों उलटे नियमों पर पास कराने में घूमता रहा.
 * 2. test फ़ाइल का नाम CI log में आते ही वह main से "हूबहू वापस" आ जाती - एजेंट का test सुधार हर राउंड मिट जाता.
 * 3. रिपोर्ट में एजेंट ने "यूनिट टेस्ट पूरी तरह पास" लिखा जबकि असली जाँच fail थी.
 */
class CoderTestConflictDec08Test {
    private val testPath = "app/src/test/java/com/dk/assistant/fx/EdgeGlowV2Test.kt"
    private val rulesPath = "app/src/main/java/com/dk/assistant/fx/EdgeGlowRules.kt"

    private val oldTest = """
        class EdgeGlowV2Test {
            @Test fun notificationGlowNeedsBothSwitches() {
                assertTrue(EdgeGlowRules.notifAllowed(true, true))
                assertFalse(EdgeGlowRules.notifAllowed(false, true))
            }

            @Test fun stylesAndPowerSave() {
                assertEquals("rainbow", EdgeGlowRules.validStyle(null))
            }
        }
    """.trimIndent()

    private val oldRules = """
        object EdgeGlowRules {
            fun notifAllowed(glowOn: Boolean, notifOn: Boolean): Boolean = glowOn && notifOn
            fun validStyle(s: String?): String = s ?: "rainbow"
        }
    """.trimIndent()

    private val newRules = """
        object EdgeGlowRules {
            fun notifAllowed(notifOn: Boolean): Boolean = notifOn
            fun validStyle(s: String?): String = s ?: "rainbow"
        }
    """.trimIndent()

    private val task = "Edge Glow को दो अलग-अलग हिस्सों में बाँटो. Notification Glow तभी चलती है जब Edge Glow स्विच ON हो। ऐसा नहीं होना चाहिए।"

    @Test fun behaviourChangeTaskIsRecognised() {
        assertFalse("यह 'हटाओ' वाला काम नहीं", SafePr.removesOldFeature(task))
        assertTrue(SafePr.changesBehaviour(task))
        assertTrue(SafePr.changesBehaviour("make notification glow independent of edge glow"))
        assertTrue(SafePr.changesBehaviour("पुराना test भी नए व्यवहार के हिसाब से बदलो"))
        assertFalse(SafePr.changesBehaviour("सेटिंग्स में डार्क मोड जोड़ो"))
    }

    @Test fun assertsOfChangedCodeMayFollowTheRequestedBehaviour() {
        val newTest = oldTest
            .replace("assertTrue(EdgeGlowRules.notifAllowed(true, true))", "assertTrue(EdgeGlowRules.notifAllowed(true))")
            .replace("assertFalse(EdgeGlowRules.notifAllowed(false, true))", "assertFalse(EdgeGlowRules.notifAllowed(false))")
        val staged = mapOf(testPath to newTest, rulesPath to newRules)
        val orig = mapOf(testPath to oldTest, rulesPath to oldRules)
        // पहले: व्यवहार बदलने वाले काम पर भी रोक (एजेंट यहीं अटका)
        assertEquals(1, SafePr.oldAssertsChanged(staged, orig, allowed = false).size)
        // अब: user ने यही व्यवहार बदलने को कहा + test इसी काम में बदला code जाँचता है = छूट, और रिपोर्ट के लिए दर्ज
        assertTrue(SafePr.oldAssertsChanged(staged, orig, allowed = false, behaviour = true).isEmpty())
        assertEquals(2, SafePr.intendedAssertChanges(staged, orig, behaviour = true).size)
    }

    @Test fun unrelatedOldAssertsStayProtected() {
        // जिस code को काम ने छुआ नहीं (validStyle), उसका पुराना assertion बदलना = अब भी रोक
        val newTest = oldTest.replace("assertEquals(\"rainbow\", EdgeGlowRules.validStyle(null))", "assertEquals(\"ocean\", EdgeGlowRules.validStyle(null))")
        val staged = mapOf(testPath to newTest, rulesPath to newRules)
        val orig = mapOf(testPath to oldTest, rulesPath to oldRules)
        val bad = SafePr.oldAssertsChanged(staged, orig, allowed = false, behaviour = true)
        assertEquals(1, bad.size)
        assertTrue(bad[0].contains("validStyle"))
        // main code बदला ही नहीं = व्यवहार वाले काम पर भी कोई छूट नहीं
        val noCode = mapOf(testPath to newTest.replace("notifAllowed(true, true)", "notifAllowed(true)"))
        assertEquals(1, SafePr.oldAssertsChanged(noCode, mapOf(testPath to oldTest), allowed = false, behaviour = true).size)
    }

    @Test fun failingTestFileIsNotRevertedJustForBeingNamedInTheLog() {
        val log = "com.dk.assistant.fx.EdgeGlowV2Test > pulsePriorityAndNoRepeatsForBursts FAILED\n    java.lang.AssertionError at EdgeGlowV2Test.kt:156"
        val big = (1..200).joinToString("\n") { "    @Test fun t$it() { assertTrue(true) }" }
        val ch = listOf(CodeGuard.Change(testPath, "modified", 0, 150, 200))
        assertTrue(ch[0].damaged)
        assertTrue("test fail = test की जड़ नहीं, main से वापस नहीं", CodeGuard.damage(log, ch) { big }.isEmpty())
        // main code की आधी हुई फ़ाइल का नाम log में = पहले जैसा वापस
        val main = listOf(CodeGuard.Change(rulesPath, "modified", 0, 150, 200))
        assertEquals(1, CodeGuard.damage("e: EdgeGlowRules.kt:3 something broke", main) { big }.size)
    }

    @Test fun reportWarnsWhenAgentClaimsPassButCheckFailed() {
        val coder = "कैसे जाँचा: CHECK कमांड चलाकर सभी सिंटैक्स जाँच ली है। यूनिट टेस्ट पूरी तरह पास हो चुके हैं।"
        assertTrue(MergeBrief.claimsPass(coder))
        assertFalse(MergeBrief.claimsPass("यूनिट टेस्ट पास नहीं हुए"))
        val t = MergeBrief.text("❌ काम नहीं हुआ", task, listOf("a.kt" to "x"), "", "", false, "", true, coder = coder)
        assertTrue(t.contains("एजेंट की यह बात सही नहीं"))
        val ok = MergeBrief.text("✅", task, listOf("a.kt" to "x"), "", "", true, "https://pr", true, coder = coder)
        assertFalse(ok.contains("एजेंट की यह बात सही नहीं"))
    }
}
