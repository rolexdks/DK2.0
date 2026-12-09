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

    // ---------------- बनावट (गोल बटन, छूने का खाना)
    private fun geo(wDp: Float, hDp: Float, dp: Float = 3f, num: Boolean = false, split: Boolean = false, scale: Float = 0.8f) =
        TwGeometry(wDp * dp, hDp * dp, dp, TwLayouts.rows(TwLang.EN, TwPage.LETTERS, false, num, split), scale, split)

    @Test fun keycapsAreRoundAndInsideBody() {
        val g = geo(411f, 271f)
        g.keys.filter { it.key.round }.forEach { k ->
            assertEquals(k.cap.w, k.cap.h, 0.01f)
            assertTrue(k.cap.l >= 0 && k.cap.r <= g.w && k.cap.t >= g.strip.b && k.cap.b <= g.h)
        }
        // बटन आपस में नहीं चढ़ते
        g.keys.groupBy { it.row }.values.forEach { r -> r.zipWithNext().forEach { (a, b) -> assertTrue(a.cap.r <= b.cap.l + 0.01f) } }
        // पट्टी सबसे ऊपर, कंघी / छड़ पट्टी और बटनों के बीच
        assertTrue(g.strip.b <= g.rodY && g.rodY < g.keys.minOf { it.cap.t })
        assertTrue(g.railY > g.keys.filter { it.row == 2 }.maxOf { it.cap.b })
    }

    @Test fun hitFindsTheRightKey() {
        val g = geo(411f, 271f)
        g.keys.forEach { k -> assertEquals(k.key, g.hit(k.cap.cx, k.cap.cy)?.key) }
        assertNull(g.hit(g.w / 2, g.strip.t + 1))
        // पंक्ति के किनारे से बाहर भी पास वाला बटन
        assertEquals("q", g.hit(1f, g.keys.first { it.key.label == "q" }.cap.cy)?.key?.label)
        val s = geo(800f, 300f, split = true)
        assertNull(s.hit(s.w / 2, s.keys.first { it.row == 1 }.cap.cy))
    }

    @Test fun minimumSizeKeepsKeysTappable() {
        for ((w, h) in listOf(411f to 891f, 360f to 740f, 800f to 1280f, 1280f to 800f)) {
            for (rows in listOf(4, 5)) {
                val l = TwSize.limits(w, h, rows)
                val g = geo(w * l.minWFrac, l.minH, num = rows == 5)
                assertTrue("$w x $h $rows: पंक्ति ${g.rowPitch / g.dp}", g.rowPitch / g.dp >= TwSize.MIN_ROW_DP - 0.5f)
                assertTrue("$w x $h $rows: चौड़ाई ${g.pitch / g.dp}", g.pitch / g.dp >= TwSize.MIN_KEY_W_DP - 0.5f)
                // पूरी चौड़ाई पर: 10 बटन जितने चौड़े हो सकें (360dp फ़ोन = ~33dp, 411dp = ~38dp, Gboard जितना); ऊँचाई 38dp+
                val full = geo(w, l.minH, num = rows == 5)
                assertTrue(full.pitch / full.dp >= w * 0.93f / 10f - 0.5f && full.rowPitch / full.dp >= TwSize.MIN_ROW_DP - 0.5f)
            }
        }
    }

    // ---------------- Resize
    @Test fun sizeLimitsAndClamp() {
        val l = TwSize.limits(411f, 891f, 4)
        assertEquals(891f * 0.6f, l.maxH, 0.01f)
        assertTrue(l.minH < l.maxH)
        val big = TwSize(5000f, 3f, 9f, 900f).clamp(l)
        assertEquals(l.maxH, big.heightDp, 0.01f); assertEquals(1f, big.widthFrac); assertEquals(1f, big.offsetX); assertEquals(0f, big.bottomDp)
        val small = TwSize(10f, 0.01f, -9f, -5f).clamp(l)
        assertEquals(l.minH, small.heightDp, 0.01f); assertEquals(l.minWFrac, small.widthFrac); assertEquals(-1f, small.offsetX); assertEquals(0f, small.bottomDp)
        // ऊँचाई + नीचे की जगह कभी 60% से ऊपर नहीं
        val up = TwSize(l.minH, 1f, 0f, 2000f).clamp(l)
        assertTrue(up.heightDp + up.bottomDp <= l.maxH + 0.01f)
        // landscape फ़ोन: min कभी max से बड़ा नहीं
        val land = TwSize.limits(891f, 411f, 5)
        assertTrue(land.minH <= land.maxH)
    }

    @Test fun sizeSaveParsePositionAndProfiles() {
        val s = TwSize(260f, 0.8f, -0.5f, 24f)
        assertEquals(s, TwSize.parse(s.save()))
        assertNull(TwSize.parse("abc")); assertNull(TwSize.parse(null)); assertNull(TwSize.parse("1;2"))
        assertEquals(0f, TwSize(200f, 1f).leftPx(1000f))
        assertEquals(100f, TwSize(200f, 0.8f, 0f).leftPx(1000f))
        assertEquals(0f, TwSize(200f, 0.8f, -1f).leftPx(1000f))
        assertEquals(200f, TwSize(200f, 0.8f, 1f).leftPx(1000f))
        val p = setOf(TwSize.profile(false, false), TwSize.profile(false, true), TwSize.profile(true, false), TwSize.profile(true, true))
        assertEquals(4, p.size)
        for ((w, h, t, ld) in listOf(Quad(411f, 891f, false, false), Quad(891f, 411f, false, true), Quad(800f, 1280f, true, false), Quad(1280f, 800f, true, true))) {
            val l = TwSize.limits(w, h, 4)
            val d = TwSize.default(w, h, t, ld, 4)
            assertEquals("$w x $h", d, d.clamp(l))
        }
    }

    private data class Quad(val w: Float, val h: Float, val t: Boolean, val l: Boolean)

    // ---------------- ऊपर की एक पट्टी
    @Test fun singleStripZonesInPictureOrder() {
        val s = TwStrip(TwRect(0f, 0f, 1000f, 100f))
        val order = listOf(s.keyboard, s.language, s.center, s.clear, s.settings, s.ghost)
        order.zipWithNext().forEach { (a, b) -> assertTrue(a.r <= b.l + 0.01f) }
        assertEquals(TwZone.KEYBOARD, s.zone(s.keyboard.cx, 50f))
        assertEquals(TwZone.LANGUAGE, s.zone(s.language.cx, 50f))
        assertEquals(TwZone.CENTER, s.zone(s.center.cx, 50f))
        assertEquals(TwZone.CLEAR, s.zone(s.clear.cx, 50f))
        assertEquals(TwZone.SETTINGS, s.zone(s.settings.cx, 50f))
        assertEquals(TwZone.GHOST, s.zone(s.ghost.cx, 50f))
        assertNull(s.zone(500f, 300f))
        assertEquals(0, s.slotAt(s.center.l + 1)); assertEquals(2, s.slotAt(s.center.r - 1))
        assertTrue(s.center.w > s.rect.w * 0.3f)   // 3 सुझाव इसी पट्टी में
    }

    // ---------------- swipe
    @Test fun swipeMatchesWords() {
        val words = listOf("hello", "help", "the", "this", "keyboard", "world")
        assertEquals("hello", TwSwipe.match("hgfdertyuiklo", words).first())
        assertEquals("the", TwSwipe.match("trghe", words).first())
        assertTrue(TwSwipe.match("", words).isEmpty())
    }

    // ---------------- थीम
    @Test fun themesReadable() {
        for (id in TwTheme.IDS.filter { it != TwTheme.CUSTOM }) {
            val t = TwTheme.preset(id)
            assertTrue("$id पट्टी", TwTheme.contrast(t.stripInk, t.strip) >= 4.5 && TwTheme.contrast(t.dark().stripInk, t.dark().strip) >= 4.5)
            assertTrue("$id अक्षर", TwTheme.contrast(t.ink, t.cap) >= 7.0)
            assertTrue("$id dark", TwTheme.contrast(t.dark().ink, t.dark().cap) >= 7.0)
        }
        val c = TwTheme.custom(0xFF102030.toInt(), 0xFF000000.toInt(), 0xFFC0C0C0.toInt())
        assertTrue(TwTheme.contrast(c.ink, c.cap) >= 7.0)
        assertEquals(0xFF112233.toInt(), TwTheme.color("#112233"))
        assertNull(TwTheme.color("blue"))
        assertEquals("#112233", TwTheme.hex(0xFF112233.toInt()))
    }

    // ---------------- आवाज़ फ़ाइलें
    @Test fun soundFilesAreSmall() {
        val dir = listOf(File("src/main/res/raw"), File("app/src/main/res/raw")).first { it.exists() }
        for (n in listOf("tw_clack_1", "tw_clack_2", "tw_clack_3", "tw_space", "tw_return", "tw_back", "tw_soft")) {
            val f = File(dir, "$n.ogg")
            assertTrue("$n नहीं", f.exists())
            assertTrue("$n बहुत बड़ी", f.length() in 500..120_000)
        }
    }

    @Test fun noOldKeyboardLeft() {
        val main = listOf(File("src/main"), File("app/src/main")).first { it.exists() }
        assertFalse(File(main, "java/com/dk/assistant/keyboard").exists())
        assertFalse(File(main, "res/xml/dk_ime.xml").exists())
    }
}
