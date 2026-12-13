package com.dk.assistant.dkkb

import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** 12 दिसंबर 2026: DK Photo कीबोर्ड का नक्शा spec जैसा (weights, 5% हाशिया, डंडियों पर पंक्तियाँ) */
class DkKbLayoutTest {
    private val rows = DkKbLayout.rows(DkPage.LETTERS)

    @Test fun rowsMatchSpec() {
        assertEquals("qwertyuiop", rows[0].keys.joinToString("") { it.label })
        assertTrue(rows[0].keys.all { it.weight == 1f && it.art == DkArt.ROUND })
        assertEquals("asdfghjkl", rows[1].keys.joinToString("") { it.label })
        assertEquals(0.05f, rows[1].sideMargin, 0f)
        val r3 = rows[2].keys
        assertEquals(DkAction.SHIFT, r3.first().action); assertEquals(1.5f, r3.first().weight, 0f); assertEquals(DkArt.PILL, r3.first().art)
        assertEquals("zxcvbnm", r3.subList(1, 8).joinToString("") { it.label })
        assertEquals(DkAction.DELETE, r3.last().action); assertEquals(1.5f, r3.last().weight, 0f); assertEquals(DkArt.RED, r3.last().art)
        val r4 = rows[3].keys
        // 13 दिसंबर 2026 (मालिक: typewriter spec "123, Emoji, Space, Period (.), Enter"): Space 4.8 → 3.8 + गोल "." 1.0 (कुल 9.4 वही)
        assertEquals(listOf(1.4f, 1.0f, 3.8f, 1.0f, 2.2f), r4.map { it.weight })
        assertEquals(listOf(DkAction.PAGE_NUM, DkAction.PAGE_EMOJI, DkAction.SPACE, DkAction.CHAR, DkAction.ENTER), r4.map { it.action })
        assertEquals(DkArt.SPACE, r4[2].art)
        assertEquals(".", r4[3].label); assertEquals(DkArt.ROUND, r4[3].art)
    }

    @Test fun everyPageHasFourRowsAndBackspace() {
        for (p in DkPage.values()) {
            val r = DkKbLayout.rows(p)
            assertEquals(4, r.size)
            assertTrue(p.name, r[2].keys.last().action == DkAction.DELETE)
            assertTrue(p.name, r[3].keys.any { it.action == DkAction.SPACE } && r[3].keys.any { it.action == DkAction.ENTER })
        }
    }

    @Test fun cellsSitOnChassisStems() {
        val w = 1448f; val h = 840f
        val cells = DkKbLayout.cells(rows, w, 0f, h)
        // फ़ोटो में नापी गई डंडियों की टोपियाँ (x): Row1, Row2
        val stems1 = listOf(121, 254, 391, 520, 655, 788, 923, 1059, 1192, 1327)
        val stems2 = listOf(188, 321, 459, 591, 723, 859, 991, 1129, 1265)
        cells.filter { it.row == 0 }.zip(stems1).forEach { (c, x) -> assertEquals(c.key.label, x.toFloat(), c.artCx, 6f) }
        cells.filter { it.row == 1 }.zip(stems2).forEach { (c, x) -> assertEquals(c.key.label, x.toFloat(), c.artCx, 6f) }
        val ys = listOf(384 - 170, 530 - 170, 686 - 170, 842 - 170)
        for (r in 0..3) assertEquals(ys[r].toFloat(), cells.first { it.row == r }.cy, 2f)
    }

    @Test fun cellsTileEachRowWithoutGaps() {
        val w = 1080f
        val cells = DkKbLayout.cells(rows, w, 120f, 626f)
        for (r in 0..3) {
            val rc = cells.filter { it.row == r }
            assertEquals(0f, rc.first().left, 0.01f); assertEquals(w, rc.last().right, 0.01f)
            rc.zipWithNext().forEach { (a, b) -> assertEquals(a.right, b.left, 0.01f) }
        }
        val r4 = cells.filter { it.row == 3 }
        assertEquals(3.8f / 1.4f, r4[2].artW / r4[0].artW, 0.01f)
        assertTrue(DkKbLayout.keyDiameter(w, 626f) < (w * (1 - 2 * DkKbLayout.SIDE_PAD) / 10f))
    }

    @Test fun shiftDoubleTapIsCapsLock() {
        val off = DKTypewriterKeyboardView.Shift.OFF
        val once = DKTypewriterKeyboardView.Shift.ONCE
        val lock = DKTypewriterKeyboardView.Shift.LOCK
        assertEquals(once, DkShift.next(off, 5_000))
        assertEquals(lock, DkShift.next(once, 200))
        assertEquals(off, DkShift.next(once, 900))
        assertEquals(off, DkShift.next(lock, 100))
    }

    @Test fun enterFollowsImeOptions() {
        fun info(o: Int) = EditorInfo().apply { imeOptions = o }
        assertEquals(EditorInfo.IME_ACTION_SEARCH, DkEnter.action(info(EditorInfo.IME_ACTION_SEARCH)))
        assertEquals(EditorInfo.IME_ACTION_SEND, DkEnter.action(info(EditorInfo.IME_ACTION_SEND)))
        assertEquals(EditorInfo.IME_ACTION_DONE, DkEnter.action(info(EditorInfo.IME_ACTION_DONE)))
        assertNull(DkEnter.action(info(EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION)))
        assertNull(DkEnter.action(info(EditorInfo.IME_ACTION_UNSPECIFIED)))
        assertNull(DkEnter.action(null))
    }

    @Test fun letterPitchStaysInRange() {
        val r = Random(7)
        repeat(500) { val p = DkKbSound.pitch(r); assertTrue(p in 0.95f..1.05f) }
    }
}
