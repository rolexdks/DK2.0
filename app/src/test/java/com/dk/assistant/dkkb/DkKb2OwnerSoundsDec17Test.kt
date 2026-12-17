package com.dk.assistant.dkkb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 17 दिसंबर 2026 (मालिक की अपनी recording): अक्षर / Space / Enter / ⌫ की नई आवाज़ें लगी हैं और साफ़ सुनाई देती हैं */
class DkKb2OwnerSoundsDec17Test {
    private val raw get() = listOf(File("src/main/res/raw"), File("app/src/main/res/raw")).first { it.isDirectory }

    private fun pcm(n: String): Pair<Int, ShortArray> {
        val b = ByteBuffer.wrap(File(raw, "$n.wav").readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val tag = { k: Int -> String(ByteArray(k).also { b.get(it) }, Charsets.US_ASCII) }
        tag(4); b.int; tag(4)
        var rate = 0; var data = ShortArray(0)
        while (b.remaining() >= 8) {
            val id = tag(4); val size = b.int; val start = b.position()
            if (id == "fmt ") { b.short; b.short; rate = b.int }
            if (id == "data") data = ShortArray(size / 2) { b.short }
            b.position(start + size + (size and 1))
        }
        return rate to data
    }

    @Test fun ownerSoundsAreLoudEnoughAndFast() {
        for (n in listOf("typewriter_key", "typewriter_key_2", "typewriter_key_3", "typewriter_key_4", "typewriter_space",
                "typewriter_enter", "typewriter_return_bell", "typewriter_backspace", "typewriter_backspace_repeat")) {
            val (rate, x) = pcm(n)
            assertEquals("$n: 48 kHz", 48000, rate)
            val rms = Math.sqrt(x.sumOf { it.toDouble() * it } / x.size)
            assertTrue("$n: साफ़ सुनाई दे (rms $rms)", rms > 1200)
            assertTrue("$n: छोटी, तुरंत ख़त्म", x.size * 1000 / rate <= 320)
        }
        assertTrue("सर्च / Enter पर टन साफ़", DkKbSound.BELL_VOLUME >= 0.3f)
    }
}
