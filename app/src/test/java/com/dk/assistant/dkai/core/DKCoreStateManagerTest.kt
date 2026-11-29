package com.dk.assistant.dkai.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 29 नवंबर 2026 (मालिक: 3D Particle Core): Core की हालत - सिर्फ़ असली घटनाओं से, prio, लौटना, रद्द होना */
class DKCoreStateManagerTest {
    private val m = DKCoreStateManager

    @Before fun clean() = m.reset()
    @After fun after() = m.reset()

    @Test fun statusMapsToCoreState() {
        assertEquals(CoreState.SPEAKING, m.fromStatus("SPEAKING"))
        assertEquals(CoreState.LISTENING, m.fromStatus("LISTENING"))
        assertEquals(CoreState.THINKING, m.fromStatus("THINKING"))
        assertEquals(CoreState.PROCESSING, m.fromStatus("PROCESSING"))
        assertEquals(CoreState.PROCESSING, m.fromStatus("RESEARCHING"))
        assertEquals(CoreState.ACTIVE, m.fromStatus("CONNECTING"))
        assertEquals(CoreState.CALM, m.fromStatus("MUTED"))
        for (s in listOf("READY", "SETUP", "OFFLINE", null, "बेकार")) assertEquals(s.toString(), CoreState.IDLE, m.fromStatus(s))
    }

    @Test fun everyHomeStatusIsMapped() {
        // DkaiCore.Status की हर हालत का Core में कुछ न कुछ (नई हालत जुड़े तो यहाँ भी सोचें)
        for (s in com.dk.assistant.dkai.DkaiCore.Status.entries) m.fromStatus(s.name)
        assertEquals(CoreState.SPEAKING, m.fromStatus(com.dk.assistant.dkai.DkaiCore.Status.SPEAKING.name))
    }

    @Test fun defaultIsIdle() = assertEquals(CoreState.IDLE, m.current(0))

    @Test fun baseFollowsRealStatus() {
        m.setBase(CoreState.LISTENING); assertEquals(CoreState.LISTENING, m.current(10))
        m.setBase(CoreState.SPEAKING); assertEquals(CoreState.SPEAKING, m.current(20))
        m.setBase(CoreState.IDLE); assertEquals(CoreState.IDLE, m.current(30))
    }

    @Test fun temporaryStateReturnsToPrevious() {
        m.setBase(CoreState.LISTENING)
        val t = m.begin(CoreState.MEMORY_SAVING, 1_000)
        assertEquals(CoreState.MEMORY_SAVING, m.current(1_010))
        m.end(t, 1_020)
        // कम से कम MIN_SHOW_MS दिखे (आँख को दिखने के लिए), फिर अपने-आप पिछली (सुनने वाली) हालत
        assertEquals(CoreState.MEMORY_SAVING, m.current(1_000 + DKCoreStateManager.MIN_SHOW_MS - 1))
        assertEquals(CoreState.LISTENING, m.current(1_000 + DKCoreStateManager.MIN_SHOW_MS))
    }

    @Test fun longWorkStaysUntilRealEnd() {
        val t = m.begin(CoreState.MEMORY_RETRIEVING, 0)
        assertEquals("काम चल रहा = हालत बनी रहे (कोई टाइमर नहीं)", CoreState.MEMORY_RETRIEVING, m.current(5_000))
        m.end(t, 6_000)
        assertEquals(CoreState.IDLE, m.current(6_001))
    }

    @Test fun lostEndNeverSticksForever() {
        m.begin(CoreState.MEMORY_SAVING, 0)
        assertEquals(CoreState.IDLE, m.current(DKCoreStateManager.MAX_HOLD_MS))
    }

    @Test fun priorityOrder() {
        m.setBase(CoreState.SPEAKING)
        val mem = m.begin(CoreState.MEMORY_SAVING, 0)
        assertEquals("बोलते समय याद सेव = बोलना ही दिखे", CoreState.SPEAKING, m.current(10))
        val sec = m.begin(CoreState.SECURE, 10)
        assertEquals("सुरक्षा जाँच सबसे ऊपर", CoreState.SECURE, m.current(20))
        m.end(sec, 2_000)
        m.setBase(CoreState.THINKING)
        assertEquals("ऊपर वाली ख़त्म = नीचे रुकी हुई (याद सेव) लौटे", CoreState.MEMORY_SAVING, m.current(2_001))
        m.end(mem, 2_002)
        assertEquals(CoreState.THINKING, m.current(2_003))
        val order = CoreState.entries.sortedBy { it.prio }.map { it.prio }
        assertEquals("हर prio अलग", order.size, order.toSet().size)
        assertTrue(CoreState.LISTENING.prio > CoreState.PROCESSING.prio)
        assertTrue(CoreState.PROCESSING.prio > CoreState.THINKING.prio)
        assertTrue(CoreState.IDLE.prio < CoreState.CALM.prio)
    }

    @Test fun secureSuccessOnlyWhenRealCheckSaysOk() {
        val t = m.begin(CoreState.SECURE, 0)
        assertFalse("जाँच चल रही = अभी 'सफल' नहीं", m.secureOk(100))
        m.end(t, 200, ok = false)
        assertFalse("फ़ेल / रद्द = कभी 'सफल' नहीं", m.secureOk(300))
        val t2 = m.begin(CoreState.SECURE, 1_000)
        m.end(t2, 1_500, ok = true)
        assertTrue(m.secureOk(1_600))
        assertFalse(m.secureOk(1_500 + DKCoreStateManager.SECURE_OK_SHOW_MS + 1))
    }

    @Test fun duringMarksRealWorkAndRethrows() {
        val r = m.during(CoreState.MEMORY_SAVING) { 42 }
        assertEquals(42, r)
        var thrown = false
        try { m.during(CoreState.SECURE) { error("गड़बड़") } } catch (e: IllegalStateException) { thrown = true }
        assertTrue(thrown)
        assertFalse("गड़बड़ वाली जाँच 'सफल' नहीं", m.secureOk(System.currentTimeMillis()))
    }

    @Test fun manySimultaneousEventsDoNotCrash() {
        val toks = (0 until 10).map { m.begin(CoreState.MEMORY_SAVING, it.toLong()) }
        toks.forEach { m.end(it, 100) }
        m.end(999_999, 100)       // अनजान token = कुछ नहीं
        assertEquals(CoreState.IDLE, m.current(100 + DKCoreStateManager.MIN_SHOW_MS + 10))
    }
}
