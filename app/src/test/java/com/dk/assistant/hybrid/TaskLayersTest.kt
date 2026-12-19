package com.dk.assistant.hybrid

import com.dk.assistant.TaskQueue
import com.dk.assistant.agent.hybrid.LayeredTasks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 19 दिसंबर 2026 (मालिक): कई काम -> 4 परतें (सिस्टम, पीछे वाला ऐप, सामने वाला ऐप, गाना आख़िर में) */
class TaskLayersTest {
    private fun l(text: String, domain: String, kind: TaskQueue.Kind = TaskQueue.Kind.NORMAL) = TaskQueue.layer(TaskQueue.Item(text, domain, kind))

    @Test fun layersOfSingleTasks() {
        assertEquals(1, l("बैटरी कितनी है बताओ", "battery"))
        assertEquals(1, l("अलार्म लगाओ 6 बजे का", "alarm"))
        assertEquals(1, l("वाईफाई बंद करो", "wifi"))
        assertEquals(2, l("नासिक का नेविगेशन लगाओ", "maps"))
        assertEquals(2, l("राहुल को व्हाट्सऐप करो कि मैं आ रहा हूँ", "whatsapp", TaskQueue.Kind.WHATSAPP_SEND))
        assertEquals(2, l("मम्मी को मैसेज भेजो", "sms"))
        assertEquals(3, l("Flipkart खोलो और जूते सर्च करो", "app:flipkart"))
        assertEquals(3, l("कैमरा खोलो", "camera"))
        assertEquals(4, l("यूट्यूब पर अरिजीत का गाना चलाओ", "youtube"))
        assertEquals(3, l("यूट्यूब के सब्सक्राइबर बताओ", "youtube"))
    }

    @Test fun mixedRequest_sortedByLayer_mediaLast() {
        val raw = "यूट्यूब पर अरिजीत का गाना चलाओ, फिर कैमरा खोलो, फिर राहुल को व्हाट्सऐप करो कि मैं आ रहा हूँ, फिर बैटरी कितनी है बताओ, फिर नासिक का नेविगेशन लगाओ"
        val plan = LayeredTasks.plan(raw)
        assertNotNull(plan)
        val layers = plan!!.map { TaskQueue.layer(it) }
        assertEquals(layers.sorted(), layers)
        assertEquals("battery", plan.first().domain)
        assertEquals("youtube", plan.last().domain)
        assertEquals(TaskQueue.split(raw).toSet(), plan.toSet())   // कोई काम छूटा / जुड़ा नहीं
    }

    @Test fun backgroundSendBeforeForegroundApp() {
        val items = listOf(
            TaskQueue.Item("इंस्टाग्राम पर followers चेक करो", "instagram"),
            TaskQueue.Item("राहुल को व्हाट्सऐप करो कि मैं आ रहा हूँ", "whatsapp", TaskQueue.Kind.WHATSAPP_SEND),
        )
        assertEquals(listOf("whatsapp", "instagram"), TaskQueue.plan(items, "").map { it.domain })
    }

    @Test fun singleTaskOrChat_notQueued() {
        assertNull(LayeredTasks.plan("टॉर्च जलाओ"))
        assertNull(LayeredTasks.plan("आज मौसम कैसा है"))
        assertTrue(LayeredTasks.startLine(3).contains("3 काम"))
    }
}
