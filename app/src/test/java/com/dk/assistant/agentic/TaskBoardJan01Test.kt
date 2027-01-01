package com.dk.assistant.agentic

import com.dk.assistant.QueueSave
import com.dk.assistant.TaskChain
import com.dk.assistant.TaskQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 1 जनवरी 2027 (मालिक, चरण 2): काम की सूची की हालत, भेजा संदेश दोबारा नहीं, अकेला लंबा काम सहेजना */
class TaskBoardJan01Test {
    private fun src(n: String): String = listOf("src/main/java/com/dk/assistant/$n", "app/src/main/java/com/dk/assistant/$n")
        .map { File(it) }.first { it.exists() }.readText()

    @Test fun fiveStatuses() {
        val oks = listOf(true, false)
        assertEquals(TaskBoard.Status.DONE, TaskBoard.statusOf(0, oks, stopped = false, asking = false))
        assertEquals(TaskBoard.Status.FAILED, TaskBoard.statusOf(1, oks, stopped = false, asking = false))
        assertEquals(TaskBoard.Status.RUNNING, TaskBoard.statusOf(2, oks, stopped = false, asking = false))
        assertEquals(TaskBoard.Status.WAITING_USER, TaskBoard.statusOf(2, oks, stopped = false, asking = true))
        assertEquals(TaskBoard.Status.PENDING, TaskBoard.statusOf(3, oks, stopped = false, asking = false))
        assertEquals("रुकी सूची = बचा काम चालू नहीं", TaskBoard.Status.PENDING, TaskBoard.statusOf(2, oks, stopped = true, asking = false))
        assertEquals(listOf("बाकी", "चालू", "पूरा", "विफल", "उपयोगकर्ता का इंतज़ार"), TaskBoard.Status.values().map { it.hi })
    }

    @Test fun linesKeepOldMarksAndAddStatus() {
        val texts = listOf("अलार्म", "मैसेज", "रास्ता", "गाना")
        val oks = listOf(true, false)
        val l = TaskBoard.withStatus(TaskChain.listLines(texts, oks, false, 1), oks, false, false)
        assertEquals("✅ 1. अलार्म — पूरा", l[0])
        assertEquals("❌ 2. मैसेज — विफल", l[1])
        assertEquals("⏳ 3. रास्ता — चालू", l[2])
        assertEquals("○ 4. गाना — बाकी", l[3])
        assertEquals("1 पूरा, 1 विफल, 2 बाकी", TaskBoard.counts(4, oks))
        assertEquals("2 पूरा", TaskBoard.counts(2, listOf(true, true)))
    }

    @Test fun sendKinds() {
        assertTrue(TaskBoard.sends(TaskQueue.Item("राहुल को hi भेजो", "whatsapp", TaskQueue.Kind.WHATSAPP_SEND, "राहुल", "hi")))
        assertTrue(TaskBoard.sends(TaskQueue.Item("माँ को SMS करो", "sms")))
        assertTrue(TaskBoard.sends(TaskQueue.Item("पुरानी फोटो मिटाओ", "gallery", TaskQueue.Kind.DELETE)))
        assertFalse(TaskBoard.sends(TaskQueue.Item("सुबह 6 बजे का अलार्म लगाओ", "alarm")))
        assertFalse(TaskBoard.sends(TaskQueue.Item("नासिक का रास्ता दिखाओ", "maps")))
        assertTrue("पहले से भेजा = सफल गिना, दोबारा नहीं", TaskQueue.outcome(TaskBoard.ALREADY_SENT).ok)
    }

    @Test fun sentItemNotResumedTwice() {
        val now = 1_000_000L
        val items = listOf(TaskQueue.Item("राहुल को hi भेजो", "whatsapp"), TaskQueue.Item("गाना चलाओ", "music"))
        val s = QueueSave.encode(items, now, sent = listOf("राहुल को hi भेजो"))
        assertEquals(setOf("राहुल को hi भेजो"), QueueSave.sentIn(s))
        assertEquals(listOf("गाना चलाओ"), QueueSave.decode(s, now + 1000))
        assertEquals(listOf("गाना चलाओ") to 1, QueueSave.autoLeft(s, now + 60_000))
        // सिर्फ़ भेजा हुआ काम बचा था = कुछ दोबारा नहीं चलता
        val only = QueueSave.encode(items.take(1), now, sent = listOf("राहुल को hi भेजो"))
        assertEquals(null, QueueSave.autoLeft(only, now + 60_000))
        // पुरानी फ़ाइल (sent नहीं) = पहले जैसा
        val old = QueueSave.encode(items, now)
        assertEquals(listOf("राहुल को hi भेजो", "गाना चलाओ"), QueueSave.decode(old, now))
        assertTrue(QueueSave.sentIn("गड़बड़").isEmpty())
    }

    @Test fun wiredIntoAppCode() {
        val q = src("GeminiLiveQueue.kt")
        assertTrue(q.contains("if (QueueSave.wasSent(item.text)) return wl(com.dk.assistant.agentic.TaskBoard.ALREADY_SENT)"))
        assertTrue(q.contains("QueueSave.markSent(svc)"))
        assertTrue("अकेला एजेंटिक काम = सहेजो + foreground", q.contains("if (!queued && agentic) com.dk.assistant.agentic.LongTask.keep(svc, req, job)"))
        val a = src("AgentRunner.kt")
        assertTrue(a.contains("AutoSafety.irreversible(a, seen, svc.currentPackage())) QueueSave.markSent(svc)"))
        val lt = src("agentic/LongTask.kt")
        assertTrue(lt.contains("WorkKeep.begin(svc)") && lt.contains("WorkKeep.end()") && lt.contains("QueueSave.saveOne(svc, req)"))
        assertTrue(src("TaskChainUi.kt").contains("TaskBoard.withStatus("))
        val qs = src("QueueSave.kt")
        assertTrue("फ़ाइल बनी रहे तो भेजा निशान भी उसी पल लिखा जाए", qs.contains("f(c).writeText(o.toString())"))
    }
}
