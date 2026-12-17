package com.dk.assistant.typewriter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 9 दिसंबर 2026 (मालिक: DK Typewriter Keyboard): Android के बिना जाँचने लायक नए हिस्से */
class TwKeyboardTest {
    // ---------------- लेआउट (तस्वीर जैसा)
    @Test fun englishMatchesReferencePicture() {
        val r = TwLayouts.rows(TwLang.EN, TwPage.LETTERS, false)
        assertEquals(4, r.size)   // 3 अक्षर-पंक्तियाँ + नीचे की पंक्ति (एक ही पट्टी अलग से ऊपर)
        assertEquals("q w e r t y u i o p", r[0].joinToString(" ") { it.label })
        assertEquals("a s d f g h j k l", r[1].joinToString(" ") { it.label })
        assertEquals(TwKind.SHIFT, r[2].first().kind)
        assertEquals(TwKind.DELETE, r[2].last().kind)
        assertEquals("z x c v b n m", r[2].drop(1).dropLast(1).joinToString(" ") { it.label })
        assertEquals(listOf(TwKind.SYMBOLS, TwKind.EMOJI, TwKind.SPACE, TwKind.ENTER), r[3].map { it.kind })
        assertEquals("123", r[3][0].label)
        assertTrue(r[0].all { it.round } && r[1].all { it.round })
        assertTrue(r[3].first { it.kind == TwKind.SPACE }.width > 4f)
        val letters = r.flatten().filter { it.letter }.map { it.label }
        ('a'..'z').forEach { assertTrue("$it नहीं", it.toString() in letters) }
        val up = TwLayouts.rows(TwLang.EN, TwPage.LETTERS, true).flatten().filter { it.letter }.map { it.label }
        assertTrue("Q" in up && "M" in up)
    }

    @Test fun everyLanguageAndPageHasSpecialKeys() {
        for (l in TwLang.values()) for (p in listOf(TwPage.LETTERS, TwPage.SYMBOLS, TwPage.SYMBOLS2)) for (num in listOf(false, true)) for (sp in listOf(false, true)) {
            val k = TwLayouts.rows(l, p, false, num, sp).flatten()
            assertTrue("$l $p ⌫", k.any { it.kind == TwKind.DELETE })
            assertTrue("$l $p ↵", k.any { it.kind == TwKind.ENTER })
            assertTrue("$l $p space", k.any { it.kind == TwKind.SPACE })
            assertTrue("$l $p खाली बटन", k.all { it.label.isNotEmpty() })
        }
        val ph = TwLayouts.rows(TwLang.EN, TwPage.PHONE, false).flatten().map { it.label }
        (0..9).forEach { assertTrue("$it" in ph) }
    }

    @Test fun indicLayouts() {
        val all = (TwLayouts.rows(TwLang.HI, TwPage.LETTERS, false) + TwLayouts.rows(TwLang.HI, TwPage.LETTERS, true)).flatten().map { it.label }
        listOf("अ", "आ", "इ", "ए", "क", "ख", "म", "र", "स", "ह", "ा", "ि", "ी", "े", "ं", "्").forEach { assertTrue("$it नहीं", it in all) }
        val mr = (TwLayouts.rows(TwLang.MR, TwPage.LETTERS, false) + TwLayouts.rows(TwLang.MR, TwPage.LETTERS, true)).flatten().map { it.label }
        assertTrue("ळ" in mr)
        for (l in listOf(TwLang.GU, TwLang.BN, TwLang.PA)) {
            val k = TwLayouts.rows(l, TwPage.LETTERS, false).flatten().filter { it.letter }
            assertTrue("$l बहुत कम", k.size > 20)
            assertTrue("$l देवनागरी बची", k.none { it.label.any { c -> c.code in 0x0900..0x097F } })
        }
        // Hinglish = अंग्रेज़ी बटन
        assertEquals(TwLayouts.rows(TwLang.EN, TwPage.LETTERS, false), TwLayouts.rows(TwLang.HINGLISH, TwPage.LETTERS, false))
    }

    @Test fun numberRowAndLongPress() {
        val r = TwLayouts.rows(TwLang.EN, TwPage.LETTERS, false, numberRow = true)
        assertEquals(5, r.size)
        assertEquals("1 2 3 4 5 6 7 8 9 0", r[0].joinToString(" ") { it.label })
        val e = TwLayouts.english(false).flatten().first { it.label == "e" }
        assertTrue("3" in e.alts && "é" in e.alts)
        assertTrue("₹" in TwLayouts.english(false).flatten().first { it.label == "r" }.alts)
        assertEquals(TwLayouts.PUNCT, TwLayouts.bottom(TwLang.EN, TwPage.LETTERS).first { it.kind == TwKind.EMOJI }.alts)
    }

    @Test fun ghostFindsKeyForEveryLetter() {
        val r = TwLayouts.rows(TwLang.EN, TwPage.LETTERS, false)
        "the quick brown fox jumps over the lazy dog".forEach { c -> assertNotNull("$c", TwLayouts.find(r, c.toString())) }
        assertEquals(TwKind.SPACE, TwLayouts.find(r, " ")?.kind)
        assertEquals(TwKind.ENTER, TwLayouts.find(r, "\n")?.kind)
        assertEquals("a", TwLayouts.find(r, "A")?.label)
        assertNull(TwLayouts.find(r, "😀"))
    }

    // ---------------- भाषा
    @Test fun languageCycleAndSubtype() {
        assertEquals(TwLang.HI, TwLang.next(TwLang.EN, TwLang.DEFAULT_ON))
        assertEquals(TwLang.EN, TwLang.next(TwLang.HINGLISH, TwLang.DEFAULT_ON))
        assertEquals(listOf(TwLang.EN, TwLang.HI), TwLang.parse("en,hi,xx"))
        assertEquals(TwLang.DEFAULT_ON, TwLang.parse(""))
        assertEquals(TwLang.parse(TwLang.join(TwLang.values().toList())), TwLang.values().toList())
        assertEquals(TwLang.HINGLISH, TwLang.fromSubtype("dk=hinglish,AsciiCapable", "hi-Latn"))
        assertEquals(TwLang.MR, TwLang.fromSubtype("dk=mr", "mr-IN"))
    }

}
