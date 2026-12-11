package com.dk.assistant.dk2kb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 11 दिसंबर 2026: DK कीबोर्ड 2 - लेआउट, घोस्ट की चाबी, कुंडली लहर, आवाज़, assets (JVM) */
class Dk2LogicTest {
    private val geo = K2Geo(1080f, 3f, 0.92f, Dk2Layout.rows(K2Lang.EN, K2Page.LETTERS, false))

    @Test fun englishRowsAsSpec() {
        val r = Dk2Layout.rows(K2Lang.EN, K2Page.LETTERS, false)
        assertEquals("qwertyuiop", r[0].joinToString("") { it.label })
        assertEquals("asdfghjkl", r[1].joinToString("") { it.label })
        assertEquals(K2Kind.SHIFT, r[2].first().kind)
        assertEquals(K2Kind.DELETE, r[2].last().kind)
        assertEquals("zxcvbnm", r[2].filter { it.kind == K2Kind.LETTER }.joinToString("") { it.label })
        assertEquals(listOf(K2Kind.NUM, K2Kind.EMOJI, K2Kind.SPACE, K2Kind.ENTER), r[3].map { it.kind })
        // स्पेसबार लगभग आधी चौड़ाई
        val space = geo.find(K2Kind.SPACE)!!
        assertTrue("space ${space.w / geo.kbW}", space.w / geo.kbW in 0.42f..0.60f)
        // सिर्फ़ ⌫ लाल - एक ही DELETE
        assertEquals(1, geo.cells.count { it.key.kind == K2Kind.DELETE })
    }

    @Test fun hindiAndMarathiSameSizeAsEnglish() {
        val en = K2Geo(1080f, 3f, 0.92f, Dk2Layout.rows(K2Lang.EN, K2Page.LETTERS, false))
        for (l in listOf(K2Lang.HI, K2Lang.MR)) for (sh in listOf(false, true)) {
            val g = K2Geo(1080f, 3f, 0.92f, Dk2Layout.rows(l, K2Page.LETTERS, sh))
            val a = en.cells.first { it.key.kind == K2Kind.LETTER }
            val b = g.cells.first { it.key.kind == K2Kind.LETTER }
            assertEquals("$l चाबी का आकार", a.w, b.w, 0.5f)
            assertEquals(a.h, b.h, 0.5f)
        }
    }

    @Test fun numberPadHasPadAndRightColumn() {
        val r = Dk2Layout.rows(K2Lang.EN, K2Page.NUMBERS, false)
        val labels = r.flatten().map { it.label }
        for (d in "0123456789") assertTrue("$d", labels.contains(d.toString()))
        for (p in listOf("-", "+", ",", ".")) assertTrue(p, labels.contains(p))
        val kinds = r.flatten().map { it.kind }
        for (k in listOf(K2Kind.ABC, K2Kind.SPACE, K2Kind.DELETE, K2Kind.ENTER)) assertTrue("$k", kinds.contains(k))
        val g = K2Geo(1080f, 3f, 0.92f, r)
        assertTrue("पूरी चौड़ाई", g.cells.maxOf { it.cx + it.w / 2 } - g.cells.minOf { it.cx - it.w / 2 } > g.kbW * 0.85f)
    }

    @Test fun ghostPressesRightKeys() {
        assertEquals("h", Dk2Ghost.pressFor("h", geo)!!.cell.key.label)
        assertEquals(K2Kind.SPACE, Dk2Ghost.pressFor(" ", geo)!!.cell.key.kind)
        assertEquals(K2Kind.ENTER, Dk2Ghost.pressFor("\n", geo)!!.cell.key.kind)
        val k = Dk2Ghost.pressFor("क", geo)!!
        assertEquals("k", k.cell.key.label); assertTrue(k.depth < 1f)
        assertEquals(K2Kind.SPACE, Dk2Ghost.pressFor("7", geo)!!.cell.key.kind)
        val hi = K2Geo(1080f, 3f, 0.92f, Dk2Layout.rows(K2Lang.HI, K2Page.LETTERS, false))
        val first = hi.cells.first { it.key.kind == K2Kind.LETTER }
        assertEquals(1f, Dk2Ghost.pressFor(first.key.text, hi)!!.depth)
        assertEquals("lo wor", Dk2Ghost.added("hel", "hello wor").substring(2))
        assertEquals(listOf("न", "म", "स", "्", "त", "े"), Dk2Ghost.chars("नमस्ते"))
    }

    @Test fun coilReactsToLevelAndReveal() {
        val quiet = Dk2Coil.points(0f, 1000f, 50f, 30f, 0f, 0f, 1f, 40f)
        val loud = Dk2Coil.points(0f, 1000f, 50f, 30f, 1f, 0f, 1f, 40f)
        fun span(a: FloatArray) = (1 until a.size step 2).map { a[it] }.let { it.max() - it.min() }
        assertTrue(span(loud) > span(quiet) * 2)
        assertEquals(0, Dk2Coil.points(0f, 1000f, 50f, 30f, 1f, 0f, 0f, 40f).size)
        val half = Dk2Coil.points(0f, 1000f, 50f, 30f, 1f, 0f, 0.5f, 40f)
        assertTrue("बाएँ से दाएँ फैलती", (0 until half.size step 2).maxOf { half[it] } <= 510f)
    }

    @Test fun soundsSynthesizedHeavierForEnterSpace() {
        val letter = Dk2Sound.synth("clack0")
        val enter = Dk2Sound.synth("enter")
        val space = Dk2Sound.synth("space")
        fun energy(a: ShortArray) = a.sumOf { (it.toDouble() * it) }
        assertTrue(letter.isNotEmpty())
        assertTrue("enter भारी", energy(enter) > energy(letter))
        assertTrue("space भारी", energy(space) > energy(letter))
        assertTrue("छोटा: ${letter.size}", letter.size < 22050 / 4)
    }

    @Test fun assetsSmallWebp() {
        val dir = File("src/main/assets/kb2")
        val webp = dir.listFiles()!!.filter { it.extension == "webp" }
        assertEquals(setOf("body", "ring", "red", "typebar", "mech", "spring"), webp.map { it.nameWithoutExtension }.toSet())
        assertTrue("कुल ${webp.sumOf { it.length() }}", webp.sumOf { it.length() } < 150_000)
        assertNotNull(File(dir, "words_hi_mr.txt").takeIf { it.isFile })
    }
}
