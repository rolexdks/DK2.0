package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 7 दिसंबर 2026 (मालिक: टिकाऊपन, चरण 6) */
class SpeedSaveTest {
    @Test fun queueSaveRoundTrip() {
        val now = 1_000_000_000L
        val s = QueueSave.encode(listOf(TaskQueue.Item("अलार्म लगाओ", "alarm"), TaskQueue.Item("राहुल को कॉल करो", "call")), now)
        assertEquals(listOf("अलार्म लगाओ", "राहुल को कॉल करो"), QueueSave.decode(s, now + 1000))
        assertTrue("6 घंटे से पुराना = नहीं पूछते", QueueSave.decode(s, now + QueueSave.MAX_AGE_MS + 1).isEmpty())
        assertTrue(QueueSave.decode("गड़बड़", now).isEmpty())
        assertEquals("अलार्म लगाओ, फिर राहुल को कॉल करो", QueueSave.resumeText(listOf("अलार्म लगाओ", "राहुल को कॉल करो")))
    }

    @Test fun queueReportsLeftItems() {
        val seen = mutableListOf<Int>()
        val q = TaskRunQueue(runOne = { "DONE: ok" }, prepare = { _, _, _ -> }, ask = { null }, onLeft = { seen += it.size })
        q.add(listOf(TaskQueue.Item("टॉर्च जलाओ", "torch"), TaskQueue.Item("वॉल्यूम बढ़ाओ", "volume")))
        kotlinx.coroutines.runBlocking { q.runAll() }
        assertEquals(2, seen.first())
        assertEquals("पूरा होने पर कुछ बाक़ी नहीं", 0, seen.last())
    }

    @Test fun keepAliveWarning() {
        assertNull(Setup.keepAliveWarning(battery = true, secure = true))
        val w = Setup.keepAliveWarning(battery = false, secure = false)
        assertNotNull(w); assertTrue(w!!.contains("बैटरी") && w.contains("WRITE_SECURE_SETTINGS"))
        assertFalse(Setup.keepAliveWarning(battery = true, secure = false)!!.contains("बैटरी की रोक"))
    }

    @Test fun ytIdCacheKeys() {
        assertEquals(YtIdCache.key("Arijit Singh!"), YtIdCache.key("  arijit   singh "))
        assertTrue(YtIdCache.validId("dQw4w9WgXcQ"))
        assertFalse(YtIdCache.validId("short"))
        assertFalse(YtIdCache.validId(null))
    }
}
