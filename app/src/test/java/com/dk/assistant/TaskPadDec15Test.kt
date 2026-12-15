package com.dk.assistant

import com.dk.assistant.TaskPadCore.State
import com.dk.assistant.TaskPadCore.Src
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 15 दिसंबर 2026: छोटा काम-नोटबुक पॉपअप + काम चलते समय छोटा "रुको" = सच में रुके */
class TaskPadDec15Test {
    private fun src(name: String) = listOf(File("src/main/java/com/dk/assistant/$name"), File("app/src/main/java/com/dk/assistant/$name")).first { it.exists() }.readText()

    @Test fun newTaskIsWrittenWithCircle() {
        val b = TaskPadCore.Book()
        val r = b.sync(listOf(Src("a", "इंस्टाग्राम खोलो", "ऐप खोल रहा हूँ", State.RUNNING)), 1_000)
        assertEquals(1, r.size)
        assertEquals("इंस्टाग्राम खोलो", r[0].title)
        assertEquals(State.RUNNING, r[0].state)
        assertEquals("ऐप खोल रहा हूँ", TaskPadCore.statusLine(r[0]))
        assertTrue(TaskPadCore.canStop(r))
    }

    @Test fun finishedTaskGetsTickThenLeaves() {
        val b = TaskPadCore.Book()
        b.sync(listOf(Src("a", "अलार्म लगाओ", "", State.RUNNING)), 1_000)
        val done = b.sync(emptyList(), 2_000)
        assertEquals(State.DONE, done[0].state)
        assertEquals("✓", done[0].state.mark)
        assertEquals("हो गया", TaskPadCore.statusLine(done[0]))
        assertFalse(TaskPadCore.canStop(done))
        assertEquals(1, b.sync(emptyList(), 2_000 + TaskPadCore.KEEP_MS).size)
        assertTrue(b.sync(emptyList(), 2_001 + TaskPadCore.KEEP_MS).isEmpty())
    }

    @Test fun secondTaskAddedBelow() {
        val b = TaskPadCore.Book()
        b.sync(listOf(Src("a", "पहला", "", State.RUNNING)), 1_000)
        val r = b.sync(listOf(Src("a", "पहला", "", State.DONE), Src("b", "दूसरा", "", State.RUNNING)), 1_500)
        assertEquals(listOf("a", "b"), r.map { it.id })
        assertEquals(State.DONE, r[0].state)
        assertEquals("DK • 1/2 काम", TaskPadCore.header(r))
    }

    @Test fun alreadyEndedTaskIsNotAdded() {
        assertTrue(TaskPadCore.Book().sync(listOf(Src("x", "पुराना", "", State.DONE)), 1_000).isEmpty())
    }

    @Test fun stopMarksEverythingCancelled() {
        val b = TaskPadCore.Book()
        b.sync(listOf(Src("a", "एक", "", State.RUNNING), Src("b", "दो", "", State.PENDING)), 1_000)
        val r = b.stopAll(1_200)
        assertTrue(r.all { it.state == State.CANCELLED })
        assertEquals("✕", r[0].state.mark)
        // "सब रोको" के बाद गायब काम = ✕ (✓ नहीं)
        val b2 = TaskPadCore.Book()
        b2.sync(listOf(Src("a", "एक", "", State.RUNNING, at = 1_000)), 1_000)
        assertEquals(State.CANCELLED, b2.sync(emptyList(), 1_500, stoppedAt = 1_400)[0].state)
    }

    @Test fun fourLinesThenScroll() {
        assertEquals(4, TaskPadCore.VISIBLE_LINES)
        val b = TaskPadCore.Book()
        val r = b.sync((1..7).map { Src("t$it", "काम $it", "", State.PENDING) }, 1_000)
        assertEquals(7, r.size)
        assertEquals(4, TaskPadCore.lines(r))
        assertEquals(1, TaskPadCore.lines(r.take(1)))
    }

    @Test fun queueEachSpokenTaskIsARow() {
        val q = TaskPadCore.queueRows("q", listOf("अलार्म", "व्हाट्सऐप", "गाना"), listOf(true), "2/3 व्हाट्सऐप", stopped = false)
        assertEquals(listOf(State.DONE, State.RUNNING, State.PENDING), q.map { it.state })
        assertEquals("2/3 व्हाट्सऐप", q[1].status)
        val s = TaskPadCore.queueRows("q", listOf("अलार्म", "व्हाट्सऐप"), listOf(false), "", stopped = true)
        assertEquals(listOf(State.FAILED, State.CANCELLED), s.map { it.state })
    }

    @Test fun hiddenWhenDkAppOpen() {
        val rows = TaskPadCore.Book().sync(listOf(Src("a", "काम", "", State.RUNNING)), 1)
        assertTrue(TaskPadCore.wanted(true, inApp = false, rows = rows))
        assertFalse(TaskPadCore.wanted(true, inApp = true, rows = rows))
        assertFalse(TaskPadCore.wanted(false, inApp = false, rows = rows))
        assertFalse(TaskPadCore.wanted(true, inApp = false, rows = emptyList()))
    }

    @Test fun shortStopWorksOnlyWhileBusy() {
        assertTrue(StopAll.quick("रुको", busy = true))
        assertTrue(StopAll.quick("stop", busy = true))
        assertTrue(StopAll.quick("बस करो डीके", busy = true))
        assertFalse(StopAll.quick("रुको", busy = false))
        assertFalse(StopAll.quick("टॉर्च बंद करो", busy = true))
        // पुराना "सब काम रोक दो" पहले जैसा
        assertTrue(StopAll.quick("सब काम रोक दो", busy = false))
    }

    @Test fun wired() {
        val svc = src("DKAccessibilityService.kt")
        assertTrue(svc.contains("TaskPad.start(this)"))
        assertTrue(svc.contains("TaskPad.stop()"))
        val pad = src("TaskPad.kt")
        assertTrue("Stop बटन = असली StopAll", pad.contains("StopAll.now(s, \"पॉपअप का Stop बटन\")"))
        assertTrue("DK ऐप खुला = नहीं", pad.contains("AppVisible.visible"))
        assertTrue(pad.contains("R.drawable.ic_dk"))
        assertTrue(pad.contains("TYPE_ACCESSIBILITY_OVERLAY"))
        assertTrue(src("GeminiLiveCaption.kt").contains("StopAll.quick(t, StopAll.busy(svc))"))
        assertTrue(src("AgentRunner.kt").contains("StopAll.quick(command, StopAll.busy(svc))"))
        assertTrue(src("GeminiLiveQueue.kt").contains("StopAll.quick(req,"))
    }
}
