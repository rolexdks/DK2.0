package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 4 दिसंबर 2026: मालिक का लंबा prompt (चरण / परीक्षा) = हर हिस्सा अलग काम; पूरा काम नोट में (300 पर कटता नहीं) */
class TaskSplitStepsTest {
    @Test fun stepHeadingsBecomeItems() {
        val t = "ज़रूरी: कुछ भी hardcode मत करना।\n\nचरण 1 — पहले कारण ढूँढो\nचरण 2 — खोज-शब्द सही करो\n- सिर्फ़ चीज़ का नाम\nचरण 3: दाम कार्ड से\nपरीक्षा 1: तीन चीज़ें कार्ट में\n"
        val items = TaskSplit.split(t)
        assertEquals(5, items.size)
        assertTrue(items[0].text.startsWith("चरण 1"))
        assertTrue(items.any { it.text.startsWith("परीक्षा 1") })
    }

    @Test fun oneLineSpokenSteps() {
        val t = "यह काम करो चरण 1: कारण ढूँढो और रिपोर्ट दो चरण 2: खोज-शब्द ठीक करो चरण 3: दाम कार्ड से पढ़ो"
        assertEquals(3, TaskSplit.split(t).size)
    }

    @Test fun plainTextNotSplit() {
        assertTrue(TaskSplit.split("tests चलाओ और build करो").isEmpty())
    }

    @Test fun longTaskKeptInNote() {
        val long = "महत्वपूर्ण: " + "क".repeat(1200) + " समस्या 3 आख़िरी बात"
        val n = WorkNote(long, status = "चल रहा")
        assertTrue(n.forPrompt(emptyMap()).contains("समस्या 3 आख़िरी बात"))
    }
}
