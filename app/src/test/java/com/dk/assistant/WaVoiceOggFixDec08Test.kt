package com.dk.assistant

import com.dk.assistant.agent.social.OggOpus
import com.dk.assistant.agent.social.WaVoiceFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * 8 दिसंबर 2026 (शाम, मालिक): "वॉइस मैसेज भेजने वाले के फ़ोन में चलता है, पाने वाले के फ़ोन में 'something is wrong with the audio file'".
 * जड़ = Android MediaMuxer का OGG (granule हर packet के शुरू का, पहला audio page 0 = negative, EOS नहीं). अब अपना RFC 7845 writer.
 * यहाँ असली Opus packets (libopus से बने, 2 सेकंड, 48 kHz मोनो) test resource से.
 */
class WaVoiceOggFixDec08Test {
    private fun src(rel: String): String = listOf(File("src/main/java/com/dk/assistant/$rel"), File("app/src/main/java/com/dk/assistant/$rel")).first { it.exists() }.readText()

    private fun realPackets(): List<ByteArray> {
        val b = javaClass.classLoader!!.getResourceAsStream("opus_packets_2s.bin")!!.readBytes()
        val out = ArrayList<ByteArray>(); var i = 0
        while (i < b.size) { val n = ((b[i].toInt() and 0xff) shl 8) or (b[i + 1].toInt() and 0xff); out.add(b.copyOfRange(i + 2, i + 2 + n)); i += 2 + n }
        return out
    }

    private fun build(packets: List<ByteArray>, pcm48: Long, perPage: Int = 50): ByteArray {
        val bo = ByteArrayOutputStream()
        val w = OggOpus.Writer(bo, 1, 312, 48_000, packetsPerPage = perPage)
        packets.forEach { w.write(it) }
        w.finish(pcm48)
        return bo.toByteArray()
    }

    @Test fun writerMakesValidOggOpus() {
        val pk = realPackets()
        assertEquals(101, pk.size)
        assertTrue(pk.all { OggOpus.samples48(it) == 960 })
        val b = build(pk, 96_000)
        assertEquals("OggS", String(b, 0, 4, Charsets.ISO_8859_1))                       // पहले 4 बाइट
        assertEquals("OpusHead", String(b, 28, 8, Charsets.ISO_8859_1))                  // पहले page का पहला packet
        assertTrue(WaVoiceFormat.looksOggOpus(b.copyOf(256)))
        val info = OggOpus.validate(b)
        assertEquals(312, info.preSkip); assertEquals(48_000, info.inputRate); assertEquals(1, info.channels)
        assertEquals(101, info.audioPackets)
        assertEquals(2_000, info.durationMs)                                             // गद्दी कटकर ठीक 2 सेकंड
        assertEquals(5, info.pages)                                                      // head + tags + 3 audio (50+50+1)
        // बाहर के सख़्त player (opusdec / libopusfile) से भी जाँचने को फ़ाइल
        File("build/tmp").apply { mkdirs() }.resolve("dk_wa_voice_fixed.ogg").writeBytes(b)
    }

    @Test fun granulesAreEndOfPacket_firstPageNotNegative_lastHasEos() {
        val b = build(realPackets(), 96_000, perPage = 10)
        // page 2 (पहला audio) = 10 packets x 960 = 9600, शुरू का समय (0) नहीं
        var i = 0; val gps = ArrayList<Long>(); val types = ArrayList<Int>()
        while (i < b.size) {
            var gp = 0L; for (k in 7 downTo 0) gp = (gp shl 8) or (b[i + 6 + k].toLong() and 0xff)
            gps.add(gp); types.add(b[i + 5].toInt())
            val ns = b[i + 26].toInt() and 0xff; var len = 0; for (k in 0 until ns) len += b[i + 27 + k].toInt() and 0xff
            i += 27 + ns + len
        }
        assertEquals(0L, gps[0]); assertEquals(0L, gps[1]); assertEquals(9_600L, gps[2])
        assertEquals(96_312L, gps.last())                                                // pre-skip + 2 s
        assertEquals(OggOpus.HEADER_BOS, types[0]); assertEquals(OggOpus.HEADER_EOS, types.last())
        assertTrue(types.subList(1, types.size - 1).all { it == 0 })
    }

    @Test fun oldAndroidMuxerStyleIsRejected() {
        // AOSP OggWriter जैसा: हर packet अलग page, granule = packet का *शुरुआती* समय, EOS नहीं
        val pk = realPackets()
        val bo = ByteArrayOutputStream()
        bo.write(OggOpus.page(OggOpus.HEADER_BOS, 0, 7, 0, listOf(OggOpus.opusHead(1, 312, 24_000))))
        bo.write(OggOpus.page(0, 0, 7, 1, listOf(OggOpus.opusTags())))
        var t = 0L
        pk.forEachIndexed { k, p -> bo.write(OggOpus.page(0, t, 7, 2 + k, listOf(p))); t += 960 }
        try { OggOpus.validate(bo.toByteArray()); fail("पुराना (ग़लत) रूप पास नहीं होना चाहिए") } catch (e: IllegalStateException) {
            assertTrue(e.message!!, e.message!!.contains("negative granule"))
        }
        File("build/tmp").apply { mkdirs() }.resolve("dk_wa_voice_old_android.ogg").writeBytes(bo.toByteArray())
    }

    @Test fun brokenFilesAreRejected() {
        val good = build(realPackets(), 96_000)
        fun bad(b: ByteArray, why: String) = try { OggOpus.validate(b); fail(why) } catch (_: IllegalStateException) { }
        bad(good.copyOf(good.size - 50), "कटी हुई फ़ाइल")
        bad(good.copyOf().also { it[200] = (it[200] + 1).toByte() }, "CRC ग़लत")
        bad(("ftypM4A " + "\u0000".repeat(400)).toByteArray(Charsets.ISO_8859_1), "M4A का नाम .ogg")
        bad(ByteArray(0), "ख़ाली फ़ाइल")
        // EOS के बिना
        val bo = ByteArrayOutputStream()
        bo.write(OggOpus.page(OggOpus.HEADER_BOS, 0, 7, 0, listOf(OggOpus.opusHead(1, 312, 48_000))))
        bo.write(OggOpus.page(0, 0, 7, 1, listOf(OggOpus.opusTags())))
        bo.write(OggOpus.page(0, 960L * 101, 7, 2, realPackets()))
        bad(bo.toByteArray(), "EOS नहीं")
    }

    @Test fun headerAndPacketHelpers() {
        val h = OggOpus.opusHead(1, 312, 48_000)
        assertEquals(19, h.size); assertEquals(1, h[8].toInt()); assertEquals(1, h[9].toInt())
        assertEquals(312, OggOpus.preSkipFrom(h))
        // Android C2 encoder का "AOPUSHDR" markers वाला codec-config
        val marked = "AOPUSHDR".toByteArray() + byteArrayOf(19, 0, 0, 0, 0, 0, 0, 0) + OggOpus.opusHead(1, 120, 48_000) + "AOPUSDLY".toByteArray()
        assertEquals(120, OggOpus.preSkipFrom(marked))
        assertTrue(OggOpus.isConfig(marked)); assertTrue(OggOpus.isConfig(h)); assertFalse(OggOpus.isConfig(byteArrayOf(0xF8.toByte(), 1, 2, 3, 4, 5, 6, 7, 8)))
        assertNull(OggOpus.preSkipFrom(ByteArray(30)))
        // TOC: CELT 20 ms = 960, SILK 60 ms = 2880, 2 फ़्रेम (code 1), code 3 के साथ 3 फ़्रेम
        assertEquals(960, OggOpus.samples48(byteArrayOf(0xF8.toByte())))
        assertEquals(2880, OggOpus.samples48(byteArrayOf((3 shl 3).toByte())))
        assertEquals(1920, OggOpus.samples48(byteArrayOf((0xF8 or 1).toByte())))
        assertEquals(2880, OggOpus.samples48(byteArrayOf((0xF8 or 3).toByte(), 3)))
        assertEquals(0, OggOpus.samples48(ByteArray(0)))
        // OGG CRC का जाना-माना मान: "OggS" वाला ख़ाली page भी अपनी जाँच पास करे
        val p = OggOpus.page(OggOpus.HEADER_BOS, 0, 1, 0, listOf(h))
        assertEquals(27 + 1 + 19, p.size)
    }

    @Test fun formatAndWiring() {
        assertEquals(48_000, WaVoiceFormat.OPUS_RATE)
        assertEquals(48_000, WaVoiceFormat.opusRate(24_000)); assertEquals(48_000, WaVoiceFormat.opusRate(16_000))
        assertEquals(32_000, WaVoiceFormat.BIT_RATE); assertEquals(1, WaVoiceFormat.CHANNELS)
        assertEquals(1920, WaVoiceFormat.FRAME_BYTES)
        val o = src("WaOpus.kt")
        assertFalse("MediaMuxer अब नहीं", o.contains("MediaMuxer("))
        assertTrue(o.contains("OggOpus.Writer(") && o.contains("w.finish(pcmSamples48)"))
        assertTrue(o.contains("fos.flush(); fos.fd.sync()"))                                    // पूरा लिखकर बंद
        val afterClose = o.indexOf("OggOpus.validate(bytes)")
        assertTrue(afterClose > o.indexOf("fos.fd.sync()"))                                     // जाँच बंद करने के बाद
        assertTrue(o.indexOf("selfPlay(out)") > afterClose)                                     // फ़ोन के player में चलाकर
        assertTrue(o.contains("WaVoiceFormat.MIN_OGG_BYTES"))                                   // 0 / बहुत छोटी नहीं
        assertTrue(o.contains("BUFFER_FLAG_CODEC_CONFIG") && o.contains("OggOpus.preSkipFrom"))
        // share: content:// (FileProvider) + पढ़ने की इजाज़त + "audio/ogg; codecs=opus"
        assertTrue(src("agent/android/FileFinder.kt").contains("FileProvider.getUriForFile(c, c.packageName + \".files\", f)"))
        assertTrue(src("agent/android/SocialAgent.kt").contains("FLAG_GRANT_READ_URI_PERMISSION"))
        assertEquals("audio/ogg; codecs=opus", WaVoiceFormat.mimeFor("ogg"))
    }
}
