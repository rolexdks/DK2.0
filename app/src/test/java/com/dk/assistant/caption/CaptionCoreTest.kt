package com.dk.assistant.caption

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 31 दिसंबर 2026 (मालिक का वीडियो): DK से बाहर बोलते ही ऊपर 4 लाइन वाली खिड़की में बात लिखती जाए, ज़्यादा हो तो ऊपर स्क्रॉल,
 * DK के कदम भी उसी में, पात्र के पास bubble, और ✓ "हो गया" सिर्फ़ असली जाँच के बाद.
 */
class CaptionCoreTest {
    private fun src(p: String) = listOf("src/main/java/com/dk/assistant/$p", "app/src/main/java/com/dk/assistant/$p").map(::File).first { it.exists() }.readText()

    @Test fun userWordsGrowInOneLine() {
        val f = CaptionCore.Feed()
        f.user("Ek kam karo…", 1)
        f.user("Ek kam karo Mera Aadhar card…", 2)
        f.user("Ek kam karo Mera Aadhar card download kar do aur PAN card bhi", 3)
        assertEquals(1, f.items.size)
        assertEquals("Ek kam karo Mera Aadhar card download kar do aur PAN card bhi", f.items[0].text)
        assertEquals(3L, f.changedAt)
    }

    @Test fun dkStepsAppendBelowAndStreamGrows() {
        val f = CaptionCore.Feed()
        f.user("आधार डाउनलोड करो", 1)
        f.dk("Chrome खोल रहा हूँ", 2)
        f.dk("Chrome खोल रहा हूँ", 3)              // वही कदम दोबारा नहीं
        f.dk("फ़ॉर्म भर रहा", 4)
        f.dk("फ़ॉर्म भर रहा हूँ", 5)                // बहती बात = वही लाइन
        assertEquals(listOf("आधार डाउनलोड करो", "Chrome खोल रहा हूँ", "फ़ॉर्म भर रहा हूँ"), f.items.map { it.text })
        assertEquals("फ़ॉर्म भर रहा हूँ", f.bubble())
    }

    @Test fun newTurnClearsWindow() {
        val f = CaptionCore.Feed()
        f.user("पहला काम", 1); f.dk("हो गया", 2)
        f.user("अब दूसरा…", 3)
        assertEquals(listOf("अब दूसरा"), f.items.map { it.text })
    }

    @Test fun finalTranscriptFixesWithoutNewTurn() {
        val f = CaptionCore.Feed()
        f.user("adhar card…", 1); f.dk("ठीक है", 2)
        f.fixUser("Aadhaar card", 3)
        assertEquals(listOf("Aadhaar card", "ठीक है"), f.items.map { it.text })
    }

    @Test fun bubbleIsShort() {
        val b = CaptionCore.shortLine("मैं अभी आपके आधार कार्ड की वेबसाइट Chrome में खोल रहा हूँ। फिर फ़ॉर्म भरूँगा")
        assertTrue(b, b.length <= CaptionCore.BUBBLE_MAX + 1)
        assertTrue(b.endsWith("…"))
        assertEquals("Chrome खोल रहा हूँ", CaptionCore.shortLine("Chrome खोल रहा हूँ।"))
    }

    @Test fun windowOnlyOutsideDkAndWhileTalking() {
        assertTrue(CaptionCore.wanted(true, false, true, true, 99_999))
        assertTrue(CaptionCore.wanted(true, false, true, false, 1_000))
        assertFalse(CaptionCore.wanted(true, false, true, false, CaptionCore.HOLD_MS + 1))
        assertFalse("DK ऐप खुला = नहीं", CaptionCore.wanted(true, true, true, true, 0))
        assertFalse(CaptionCore.wanted(false, false, true, true, 0))
        assertFalse(CaptionCore.wanted(true, false, false, true, 0))
    }

    @Test fun cardOnlyFromRealResult() {
        val r = CaptionCore.Result(true, "मैंने आपके आधार कार्ड और पैन कार्ड दोनों को डाउनलोड कर दिया है।", 1_000)
        assertTrue(CaptionCore.showCard(r, 500, 2_000))
        assertFalse("मालिक फिर बोला", CaptionCore.showCard(r, 1_500, 2_000))
        assertFalse(CaptionCore.showCard(r, 500, 1_000 + CaptionCore.DONE_MS + 1))
        assertFalse(CaptionCore.showCard(null, 0, 0))
        assertEquals("काम पूरा नहीं हो पाया।", CaptionCore.cardText(CaptionCore.Result(false, "", 1)))
    }

    @Test fun honestWiring() {
        val ar = src("AgentRunner.kt")
        // ✓ सिर्फ़ स्क्रीन-सबूत / बिना फेल कदम वाले रास्ते पर; नाकामी = हमेशा ⚠
        assertTrue(ar.contains("if (ok) { say(sayText); com.dk.assistant.caption.CaptionBus.finish(true, sayText); return }"))
        assertTrue(ar.contains("if (!failed) { say(sayText); com.dk.assistant.caption.CaptionBus.finish(true, sayText); return }"))
        assertTrue(ar.contains("com.dk.assistant.caption.CaptionBus.finish(false, text)"))
        assertTrue(ar.contains("CaptionBus.finish(!failedEnd"))
        val st = src("DKState.kt")
        assertTrue(st.contains("CaptionBus.user(t)") && st.contains("CaptionBus.fixUser(t)") && st.contains("CaptionBus.talk("))
        val lc = src("caption/LiveCaption.kt")
        assertTrue("नई लाइन तक नीचे स्क्रॉल", lc.contains("fullScroll(View.FOCUS_DOWN)"))
        assertTrue("4 लाइन की ऊँचाई", lc.contains("tv.lineHeight * CaptionCore.MAX_LINES"))
        assertTrue(src("DKAccessibilityService.kt").contains("LiveCaption.start(this)"))
    }
}
