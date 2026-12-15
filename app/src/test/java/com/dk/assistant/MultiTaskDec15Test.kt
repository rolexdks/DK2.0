package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 15 दिसंबर 2026: 4-5 काम एक साथ - Hinglish बँटवारा, लंबे काम का समय, काम के बीच "स्क्रीन देखूँ?" नहीं, पारदर्शी खिसकने वाला पॉपअप */
class MultiTaskDec15Test {
    private fun src(name: String) = listOf(File("src/main/java/com/dk/assistant/$name"), File("app/src/main/java/com/dk/assistant/$name")).first { it.exists() }.readText()

    @Test fun hinglishFiveTasksSplitClean() {
        val items = TaskQueue.split("youtube kholo arijit ke gaane chalao phir alarm 5 baje ka lagao phir battery batao uske baad torch on karo")
        assertEquals(listOf("youtube", "alarm", "battery", "torch"), items.map { it.domain })
        assertFalse("'phir' काम के नाम में न चिपके", items.any { it.text.lowercase().startsWith("phir") || it.text.lowercase().startsWith("uske") })
        // जो तुरंत हो सकता है (बिना ऐप) पहले, गाना आख़िर में
        assertEquals("youtube", TaskQueue.plan(items).last().domain)
    }

    @Test fun hindiFiveTasksStillSplit() {
        val items = TaskQueue.split("टॉर्च जलाओ, वाईफाई बंद करो, 5 मिनट का टाइमर लगाओ, मम्मी को कॉल करो, इंस्टाग्राम खोलो")
        assertEquals(5, items.size)
    }

    @Test fun longTasksGetTimeInQueue() {
        assertEquals(300_000L, TaskQueue.queueWaitMs("क्रोम में amazon.in खोलो और लॉगिन करो"))
        assertTrue(TaskQueue.queueWaitMs("टॉर्च जलाओ") >= 90_000L)
        assertTrue(src("GeminiLiveQueue.kt").contains("TaskQueue.queueWaitMs(req)"))
    }

    @Test fun noScreenAskDuringOwnWork() {
        assertTrue(PrivacyGate.workLook(PrivacyGate.Kind.SCREEN, working = true))
        assertTrue(PrivacyGate.workLook(PrivacyGate.Kind.CHAT, working = true))
        assertFalse(PrivacyGate.workLook(PrivacyGate.Kind.SCREEN, working = false))
        assertFalse("गैलरी पहले जैसी", PrivacyGate.workLook(PrivacyGate.Kind.GALLERY, working = true))
        assertTrue(src("PrivacyGate.kt").contains("if (workLook(k, workNow()))"))
        assertTrue(src("tools/ToolAgent.kt").contains("PrivacyGate.workLook(pk, true)"))
        val b = src("BrainManager.kt")
        assertTrue(b.contains("NEVER ask \"which screen should I look at"))
    }

    @Test fun popupSeeThroughAndDraggable() {
        val a = (TaskPad.BG ushr 24) and 0xFF
        assertTrue("थोड़ा पारदर्शी", a in 0x80..0xC0)
        val p = src("TaskPad.kt")
        assertTrue(p.contains("class DragBox"))
        assertTrue(p.contains("dragBy(card, p)"))
    }
}
