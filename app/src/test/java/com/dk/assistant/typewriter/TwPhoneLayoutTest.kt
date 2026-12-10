package com.dk.assistant.typewriter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 12 दिसंबर 2026 (मालिक: "नंबर कीबोर्ड तस्वीर जैसा - पूरी चौड़ाई, बाएँ 3×4 पैड, दाएँ लंबी चाबियाँ"):
 * नंबर कीबोर्ड की बनावट की जाँच - 4 पंक्तियाँ, हर पंक्ति 10 खाने चौड़ी (बीच में नहीं सिमटती).
 */
class TwPhoneLayoutTest {
    private val rows = TwLayouts.phone()

    @Test fun fourRows() = assertEquals(4, rows.size)

    @Test fun everyRowFillsFullWidth() {
        for ((i, r) in rows.withIndex()) {
            val w = r.sumOf { it.width.toDouble() }
            assertTrue("पंक्ति ${i + 1} की चौड़ाई $w (10 होनी चाहिए)", w > 9.9 && w < 10.1)
        }
    }

    @Test fun numberPadLeft() {
        assertEquals(listOf("1", "2", "3"), rows[0].take(3).map { it.text })
        assertEquals(listOf("4", "5", "6"), rows[1].take(3).map { it.text })
        assertEquals(listOf("7", "8", "9"), rows[2].take(3).map { it.text })
        assertEquals(listOf("*", "0", "#"), rows[3].take(3).map { it.text })
    }

    @Test fun rightSideKeys() {
        assertEquals(listOf("-", "+", ",", "."), rows[0].drop(3).map { it.text })
        assertEquals(TwKind.SPACE, rows[1].last().kind)
        assertEquals(TwKind.DELETE, rows[2].last().kind)
        assertEquals(TwKind.LETTERS, rows[3][3].kind)
        assertEquals(TwKind.ENTER, rows[3][4].kind)
    }

    @Test fun lettersPageHasNoDigitRow() {
        val letters = TwLayouts.rows(TwLang.EN, TwPage.LETTERS, false, false)
        assertEquals("q", letters[0][0].text)
        assertEquals(4, letters.size)
    }
}