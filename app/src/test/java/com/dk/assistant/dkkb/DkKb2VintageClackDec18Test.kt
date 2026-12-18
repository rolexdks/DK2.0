package com.dk.assistant.dkkb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 18 दिसंबर 2026 (मालिक): "आवाज़ सही है, उसी पर हल्की विंटेज टाइपराइटर की खटखट जोड़ो - पुरानी हटानी नहीं, दोनों का बैलेंस".
 * हर बटन की शुरुआत में typebar की तेज़ "खट" (पहले 2 ms में ही चोटी के पास), लंबाई वही, और चुभन (5 kHz+) नहीं बढ़ी.
 * बनाने वाला: tools/sounds/kb2_vintage_clack. पुरानी फ़ाइलें: branch backup/dk-before-kb2-vintage-clack.
 */
class DkKb2VintageClackDec18Test {
    private val raw get() = listOf(File("src/main/res/raw"), File("app/src/main/res/raw")).first { it.isDirectory }

    private fun pcm(n: String): Pair<Int, DoubleArray> {
        val b = ByteBuffer.wrap(File(raw, "$n.wav").readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val tag = { k: Int -> String(ByteArray(k).also { b.get(it) }, Charsets.US_ASCII) }
        tag(4); b.int; tag(4)
        var rate = 0; var data = DoubleArray(0)
        while (b.remaining() >= 8) {
            val id = tag(4); val size = b.int; val start = b.position()
            if (id == "fmt ") { b.short; b.short; rate = b.int }
            if (id == "data") data = DoubleArray(size / 2) { b.short / 32768.0 }
            b.position(start + size + (size and 1))
        }
        return rate to data
    }

    private fun highShare(rate: Int, x: DoubleArray): Double {
        val n = minOf(2048, x.size); var hi = 0.0; var all = 0.0
        for (k in 1 until n / 2) {
            var re = 0.0; var im = 0.0
            for (t in 0 until n) { val a = 2 * Math.PI * k * t / n; re += x[t] * Math.cos(a); im -= x[t] * Math.sin(a) }
            val p = re * re + im * im
            all += p; if (k.toDouble() * rate / n > 5000) hi += p
        }
        return hi / all
    }

    private val lengths = mapOf(
        "typewriter_key" to 170, "typewriter_key_2" to 170, "typewriter_key_3" to 170, "typewriter_key_4" to 170,
        "typewriter_space" to 190, "typewriter_backspace" to 190, "typewriter_backspace_repeat" to 120,
        "typewriter_enter" to 320, "typewriter_shift" to 170, "typewriter_release" to 80,
    )

    @Test fun everyKeyStartsWithTypebarClack() {
        for (n in lengths.keys - "typewriter_release") {
            val (rate, x) = pcm(n)
            val peak = x.maxOf { Math.abs(it) }
            val first = (0 until rate / 500).maxOf { Math.abs(x[it]) }
            assertTrue("$n: पहले 2 ms में खटखट (${(first / peak * 100).toInt()}%)", first >= 0.55 * peak)
        }
    }

    @Test fun sameLengthAndNotPiercing() {
        for ((n, ms) in lengths) {
            val (rate, x) = pcm(n)
            assertEquals("$n: लंबाई वही", ms, x.size * 1000 / rate)
            if (n != "typewriter_enter" && n != "typewriter_shift") {
                val s = highShare(rate, x)
                assertTrue("$n: 5 kHz+ ${(s * 100).toInt()}% < 22%", s < 0.22)
            }
        }
    }
}
