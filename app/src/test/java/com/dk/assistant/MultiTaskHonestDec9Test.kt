package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 9 दिसंबर 2026 (मालिक: "6-7 काम एक साथ दिए तो सब नहीं करता और बोलता है कर दिया") */
class MultiTaskHonestDec9Test {
    private fun d(t: String) = TaskQueueExtras.expandAll(t).map { it.domain }

    @Test fun sevenTasks_sevenItems_noGluing() {
        val t = "टॉर्च जलाओ, सुबह 6 बजे का अलार्म लगाओ, राहुल को मैसेज करो कि मैं आ रहा हूँ, कैलकुलेटर खोलो, नासिक का मौसम बताओ, ईमेल भेजो अमित को, और आखिर में अरिजीत का गाना चलाओ"
        val items = TaskQueueExtras.expandAll(t)
        assertEquals(7, items.size)
        assertEquals(listOf("torch", "alarm", "whatsapp", "app:कैलकुलेटर", "weather", "email", "youtube"), items.map { it.domain })
        assertEquals("कैलकुलेटर खोलो", items[3].text)   // पहले \"कैलकुलेटर खोलो, नासिक का मौसम बताओ, ईमेल भेजो अमित को\" = एक काम
        assertEquals(7, MultiGate.userItems(t).size)
    }

    @Test fun sixTasks_notesAndNewsSeparate() {
        val l = d("वाईफाई बंद करो, ब्राइटनेस कम करो, मम्मी को कॉल करो, नोट्स में दूध लिखो, पुणे का रास्ता दिखाओ, क्रोम में आज की न्यूज़ खोजो")
        assertEquals(listOf("wifi", "brightness", "call", "notes", "maps", "news"), l)
    }

    @Test fun sevenTasks_googleAndInstall() {
        val l = d("Google Tasks में दूध लाना जोड़ो, अमेज़न पर फोन सर्च करो, प्ले स्टोर से ज़ोमैटो इंस्टॉल करो, गूगल शीट बनाओ, ब्लूटूथ चालू करो, हॉटस्पॉट बंद करो, वॉल्यूम बढ़ाओ")
        assertEquals(7, l.size)
        assertTrue("gtasks" in l && "install" in l && "gdocs" in l)
    }

    @Test fun unknownStandaloneCommand_ownItem() {
        val items = TaskQueue.split("टॉर्च जलाओ, ट्रेन का टिकट बुक करो, वॉल्यूम बढ़ाओ")
        assertEquals(3, items.size)
        assertEquals("other", items[1].domain)
    }

    @Test fun continuationsStillOneTask() {
        assertEquals(1, TaskQueue.split("YouTube खोलो, फिर अरिजीत का गाना सर्च करो").size)
        assertEquals(1, TaskQueue.split("Instagram खोलो और लास्ट रील की insight बताओ").size)
        // ऐप खोलने के बाद उसी ऐप का क़दम
        assertEquals(1, TaskQueue.split("Chrome खोलो, फिर आज का भाव सर्च करो").size)
        // \"उसे / वो\" = पिछले से जुड़ा
        assertFalse(TaskQueue.standalone("उसे राहुल को भेज दो", "gallery", "फोटो खोलो"))
        // WhatsApp संदेश के अंदर का हुक्म संदेश ही है
        assertFalse(TaskQueue.standalone("खाना लेकर जल्दी आ जाओ", "whatsapp", "राहुल को मैसेज करो कि"))
        // छोटा क़दम (\"सर्च करो\") अलग काम नहीं
        assertFalse(TaskQueue.standalone("सर्च करो", "torch", "टॉर्च"))
        assertTrue(TaskQueue.standalone("ट्रेन का टिकट बुक करो", "torch", "टॉर्च जलाओ"))
    }

    @Test fun missedTask_notSwallowedAsDuplicate() {
        val q = listOf("टॉर्च जलाओ", "कैलकुलेटर खोलो", "अरिजीत का गाना चलाओ")
        assertTrue(MultiGate.covered("टॉर्च जला दो", q))
        assertTrue(MultiGate.covered("अरिजीत का गाना चलाओ", q))
        assertFalse(MultiGate.covered("नासिक का मौसम बताओ", q))
        assertFalse(MultiGate.covered("अमित को ईमेल भेजो", q))
    }

    @Test fun queueTexts_coverDoneRunningAndWaiting() {
        val q = TaskRunQueue(runOne = { "DONE" }, prepare = { _, _, _ -> }, ask = { null })
        q.add(listOf(TaskQueue.Item("टॉर्च जलाओ", "torch"), TaskQueue.Item("मौसम बताओ", "weather")))
        assertEquals(listOf("टॉर्च जलाओ", "मौसम बताओ"), q.texts())
    }

    @Test fun failedTask_neverReportedAsDone() {
        val r = listOf(TaskQueue.Result(TaskQueue.Item("टॉर्च जलाओ", "torch"), true), TaskQueue.Result(TaskQueue.Item("ईमेल भेजो अमित को", "email"), false, "ईमेल नहीं भेज पाया"))
        val s = TaskQueue.report(r, "राज")
        assertFalse(s.contains("सब पूरा कर दिया"))
        assertTrue(s.contains("2 में से 1"))
        assertTrue(s.contains("नहीं हो पाया"))
    }
}
