package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 9 दिसंबर 2026 (मालिक): आख़िरी रील के ऊपर के 10-12 कमेंट का रिप्लाई, एक-एक करके */
class IgReplyTest {

    private val owner = "डीके मेरा इंस्टाग्राम खोलो और मेरा जो लास्ट रील है, उसमें जो कमेंट आया है, उसके ऊपर से लेके 10 या 12 कमेंट का रिप्लाई दे दो इधर से, खुद देख के"

    @Test fun ownerSentenceGivesTenOneByOne() {
        assertEquals(10, IgReply.count(owner))
        val items = TaskQueueExtras.expandAll(owner)
        assertEquals(10, items.size)
        assertTrue(items.all { it.domain == IgReply.DOMAIN })
        assertEquals((1..10).map { it.toString() }, items.map { it.message })
        assertTrue(TaskQueueExtras.onlyExtra(owner))
    }

    @Test fun numbersAndDefault() {
        assertEquals(12, IgReply.count("इंस्टाग्राम की लास्ट रील के 12 कमेंट का रिप्लाई दो"))
        assertEquals(12, IgReply.count("इंस्टाग्राम पर मेरी रील के ऊपर के बारह कमेंट का जवाब दे दो"))
        assertEquals(IgReply.DEFAULT_N, IgReply.count("इंस्टा की लास्ट रील के कमेंट का रिप्लाई एक-एक करके कर दो"))
        assertEquals(IgReply.MAX_N, IgReply.count("इंस्टाग्राम की रील के 30 कमेंट का रिप्लाई दो"))
    }

    @Test fun notAReplyOrder() {
        assertNull(IgReply.count("इंस्टाग्राम की रील के कमेंट पढ़कर बताओ"))
        assertNull(IgReply.count("इंस्टाग्राम खोलो"))
        assertNull(IgReply.count("इंस्टाग्राम की रील के कमेंट का रिप्लाई मत करो"))
        assertNull(IgReply.count("राहुल को रिप्लाई कर दो कि कमेंट देख लिया"))
    }

    @Test fun commentsScreenStaysBetweenReplies() {
        val a = IgReply.items(2)
        assertTrue(IgReply.keepScreen(a[0], a[1], true))
        assertFalse(IgReply.keepScreen(a[0], a[1], false))
        assertFalse(IgReply.keepScreen(TaskQueue.Item("बैटरी बताओ", "battery"), a[0], true))
    }

    @Test fun agentNoteAllowsOnlyThisReply() {
        val n = IgReply.note(3, listOf("ravi_01"))
        assertTrue(n.contains("number 3") && n.contains("@ravi_01"))
        assertFalse(n.contains("do not like, follow, comment"))
        assertTrue(n.contains("Do not like, follow, delete"))
        assertEquals("ravi_01", IgReply.who("@ravi_01 के कमेंट \"मस्त\" का रिप्लाई दिया: \"धन्यवाद\""))
    }

    private fun r(k: Int, ok: Boolean, d: String) = TaskQueue.Result(IgReply.items(k).last(), ok, if (ok) "" else "पूरा नहीं हुआ", d)

    @Test fun shortSummaryAndDetailsOnAsk() {
        val res = listOf(r(1, true, "@a_1 के कमेंट \"वाह\" का रिप्लाई दिया: \"धन्यवाद\""), r(2, true, "छोड़ दिया"), r(3, false, ""))
        assertEquals("Instagram की आख़िरी रील पर 3 में से 1 कमेंट का रिप्लाई दिया।", IgReply.summaryLine(res))
        val s = TaskQueueExtras.report(res, "राज")
        assertTrue(s, s.startsWith("राज,") && s.contains("3 में से 1"))
        val d = TaskQueueExtras.details(res)
        assertTrue(d, d.contains("कमेंट 1: @a_1") && d.contains("कमेंट 3: नहीं हो पाया"))
        assertTrue(TaskQueueExtras.summaryNote(s, d).contains("only if the user later asks"))
        assertFalse(IgReply.noMore(res))
        assertTrue(IgReply.noMore(res + r(4, true, "कमेंट नंबर 4 नहीं है")))
    }
}
