package com.dk.assistant.dkkb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 15 दिसंबर 2026 (मालिक: "सिर्फ़ Landscape और Tablet ठीक करो: रॉड छिपें, बाएँ QWERTY + दाएँ नंबर-पैड, पूरी चौड़ाई साफ़;
 * Phone Portrait 100% वैसा ही"): चौड़े रूप का हिसाब (JVM).
 */
class DkKbWideDec15Test {
    private val letters = DkKbLayout.rows(DkPage.LETTERS)

    @Test fun onlyLandscapeOrTabletIsWide() {
        assertFalse("फ़ोन खड़ा = पुराना", DkKbLayout.wide(landscape = false, smallestWidthDp = 411))
        assertTrue("फ़ोन लेटा", DkKbLayout.wide(landscape = true, smallestWidthDp = 393))
        // 15 दिसंबर 2026 (मालिक): टैबलेट सीधा = पहले वाला धातु वाला कीबोर्ड, घुमाने पर ही चौड़ा
        assertFalse("टैबलेट खड़ा = पुराना धातु वाला", DkKbLayout.wide(landscape = false, smallestWidthDp = 800))
        assertTrue("टैबलेट लेटा", DkKbLayout.wide(landscape = true, smallestWidthDp = 800))
    }

    @Test fun numPadHasAllDigitsWithSameKeyArt() {
        val pad = DkKbLayout.numPad()
        assertEquals(4, pad.size)
        val digits = pad.flatMap { r -> r.keys.filter { it.label.length == 1 && it.label[0].isDigit() }.map { it.label } }
        assertEquals(("0123456789").map { it.toString() }.toSet(), digits.toSet())
        // वही बटन-तस्वीरें (कोई नया रूप नहीं)
        assertTrue(pad.flatMap { it.keys }.all { it.art in DkArt.values() })
        assertTrue(pad.flatMap { it.keys }.filter { it.label[0].isDigit() }.all { it.art == DkArt.ROUND })
        assertTrue(DkKbLayout.widePad(DkPage.LETTERS))
        // 15 दिसंबर 2026 (मालिक: "दो-दो जगह नहीं"): 123 / #+= पर अंक पहले से - वहाँ नंबर-पैड नहीं
        assertFalse(DkKbLayout.widePad(DkPage.NUM) || DkKbLayout.widePad(DkPage.SYM2))
        assertFalse(DkKbLayout.widePad(DkPage.PHONE))
        // लंबी (⌫ / ⏎) तस्वीर वाले बटन गोल खाने से चौड़े, ताकि निशान न कटे
        assertTrue(pad.flatMap { it.keys }.filter { it.art != DkArt.ROUND }.all { it.weight > 1f })
    }

    /** 15 दिसंबर 2026 (मालिक): चौड़े रूप में ⌫ / ⏎ / Space / "." एक ही जगह - दो-दो नहीं */
    @Test fun wideHasEachActionOnce() {
        for (page in listOf(DkPage.LETTERS, DkPage.NUM, DkPage.SYM2)) {
            val pad = if (DkKbLayout.widePad(page)) DkKbLayout.numPad() else emptyList()
            val all = DkKbLayout.rows(page).flatMap { it.keys } + pad.flatMap { it.keys }
            for (a in listOf(DkAction.DELETE, DkAction.ENTER, DkAction.SPACE)) assertEquals("$page $a", 1, all.count { it.action == a })
            val labels = all.filter { it.action == DkAction.CHAR }.map { it.label }
            assertEquals("$page: कोई अक्षर दो बार नहीं", labels.size, labels.toSet().size)
        }
    }

    private fun check(widthDp: Float, screenHdp: Float, tag: String) {
        val maxH = screenHdp * 0.42f
        val ch = DkKbLayout.wideChassisH(widthDp, maxH)
        assertTrue("$tag ऊँचाई सीमा में", ch <= maxH + 0.01f && ch > 100f)
        val g = DkKbLayout.wideCells(letters, DkKbLayout.numPad(), widthDp, 46f, ch)
        // गोल बटनों के बीच बड़ी खाली जगह नहीं: खाना पंक्ति-अंतर से ज़्यादा से ज़्यादा 1.25 गुना
        assertTrue("$tag तंग अनुपात ${g.unit}/${g.pitch}", g.unit <= g.pitch * DkKbLayout.WIDE_MAX_RATIO + 0.01f)
        val padLeft = g.padLeft!!
        val left = g.cells.filter { it.artRight <= padLeft + 0.01f }
        val right = g.cells.filter { it.artLeft >= padLeft - 0.01f }
        assertEquals("$tag हर बटन एक हिस्से में", g.cells.size, left.size + right.size)
        assertEquals(DkKbLayout.numPad().sumOf { it.keys.size }, right.size)
        // संतुलित: बाएँ और दाएँ किनारे का हाशिया बराबर
        val lm = left.minOf { it.artLeft }; val rm = widthDp - right.maxOf { it.artRight }
        assertEquals("$tag बाएँ-दाएँ हाशिया", lm, rm, 1f)
        // बीच की दरार कम से कम एक खाने जितनी नहीं से ज़्यादा? - कम से कम 0.8 खाना, और दोनों हिस्से टकराते नहीं
        assertTrue("$tag दरार", padLeft - left.maxOf { it.artRight } >= DkKbLayout.WIDE_GAP_U * g.unit - 0.01f)
        // छूने की जगह: पूरी चौड़ाई, कोई बटन बाहर नहीं, पंक्तियाँ chassis के अंदर
        assertEquals(0f, g.cells.minOf { it.left }, 0.01f)
        assertEquals(widthDp, g.cells.maxOf { it.right }, 0.01f)
        assertTrue(g.cells.all { it.top >= 46f - 0.01f && it.bottom <= 46f + ch + 0.01f })
        // एक पंक्ति में बटन एक-दूसरे पर नहीं चढ़ते
        for (r in 0..3) {
            val row = g.cells.filter { it.row == r }.sortedBy { it.artLeft }
            row.zipWithNext().forEach { (a, b) -> assertTrue("$tag पंक्ति $r", a.artRight <= b.artLeft + 0.01f) }
        }
        val d = DkKbLayout.wideDiameter(g.unit, g.pitch, 100)
        assertTrue("$tag व्यास", d <= g.unit * DkKbLayout.MAX_OF_UNIT && d <= g.pitch * DkKbLayout.MAX_OF_PITCH && d > g.pitch * 0.7f)
    }

    @Test fun phoneLandscapeFitsCleanly() = check(851f, 393f, "फ़ोन लेटा")
    @Test fun smallPhoneLandscapeFitsCleanly() = check(740f, 360f, "छोटा फ़ोन लेटा")
    @Test fun tabletPortraitFitsCleanly() = check(800f, 1280f, "टैबलेट खड़ा")
    @Test fun tabletLandscapeFitsCleanly() = check(1280f, 800f, "टैबलेट लेटा")

    @Test fun pagesWithoutPadUseFullWidth() {
        val g = DkKbLayout.wideCells(DkKbLayout.rows(DkPage.PHONE), null, 851f, 46f, 160f)
        assertNull(g.padLeft)
        assertEquals(0f, g.cells.minOf { it.left }, 0.01f)
        assertEquals(851f, g.cells.maxOf { it.right }, 0.01f)
    }

    @Test fun portraitPathUntouched() {
        // पुराना हिसाब वैसा ही (फ़ोटो की टोपियों पर पंक्तियाँ)
        val cells = DkKbLayout.cells(letters, 1080f, 0f, 1080f * DkKbLayout.CHASSIS_ASPECT)
        assertEquals(letters.sumOf { it.keys.size }, cells.size)
        assertEquals(1080f * DkKbLayout.CHASSIS_ASPECT * DkKbLayout.ROW_Y[0], cells.first().cy, 0.5f)
    }
}
