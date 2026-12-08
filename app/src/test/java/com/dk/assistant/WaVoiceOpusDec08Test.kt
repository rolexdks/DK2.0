package com.dk.assistant

import com.dk.assistant.agent.social.WaVoiceFormat
import com.dk.assistant.agent.social.WaVoicePlayRules
import com.dk.assistant.agent.social.WaVoicePlayRules.Note
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 8 दिसंबर 2026 (मालिक): DK का WhatsApp वॉइस मैसेज "ऑडियो फ़ाइल" (हेडफ़ोन + ca5… नाम) नहीं, माइक + वेवफ़ॉर्म वाला वॉइस नोट -
 * OGG Opus, "audio/ogg; codecs=opus", FileProvider + पढ़ने की इजाज़त, न बने / न खुले = पुराना M4A.
 */
class WaVoiceOpusDec08Test {
    private fun src(rel: String): String = listOf(File("src/main/java/com/dk/assistant/$rel"), File("app/src/main/java/com/dk/assistant/$rel")).first { it.exists() }.readText()

    @Test fun formatIsWhatsappVoiceNote() {
        assertEquals("audio/ogg; codecs=opus", WaVoiceFormat.OGG_OPUS_MIME)
        assertEquals(WaVoiceFormat.OGG_OPUS_MIME, WaVoiceFormat.mimeFor("ogg"))
        assertEquals(WaVoiceFormat.OGG_OPUS_MIME, WaVoiceFormat.mimeFor("OPUS"))
        assertEquals("audio/mp4", WaVoiceFormat.mimeFor("m4a"))      // पुराना रास्ता वैसा ही
        assertEquals("audio/wav", WaVoiceFormat.mimeFor("wav"))
        assertEquals(1, WaVoiceFormat.CHANNELS)
        assertTrue(WaVoiceFormat.BIT_RATE in 16_000..32_000)
        // 8 दिसंबर 2026 (शाम, मालिक): हमेशा 48000 Hz
        assertEquals(48_000, WaVoiceFormat.opusRate(24_000))
        assertEquals(48_000, WaVoiceFormat.opusRate(16_000))
        assertEquals(48_000, WaVoiceFormat.opusRate(44_100))
        assertEquals("voice_1765190000000", WaVoiceFormat.base(1765190000000L))
        assertFalse(WaVoiceFormat.canOgg(28)); assertTrue(WaVoiceFormat.canOgg(29))
    }

    @Test fun shareTriesOpusThenPlainOgg() {
        assertEquals(listOf("audio/ogg; codecs=opus", "audio/ogg"), WaVoiceFormat.shareTypes(WaVoiceFormat.OGG_OPUS_MIME))
        assertEquals(listOf("audio/mp4"), WaVoiceFormat.shareTypes("audio/mp4"))
        assertTrue(WaVoiceFormat.isOggOpus("audio/ogg;codecs=opus"))
        assertFalse(WaVoiceFormat.isOggOpus("audio/mp4"))
    }

    @Test fun resampleKeepsLengthAndValues() {
        val one = byteArrayOf(0x10, 0x20, 0x10, 0x20)
        assertArrayEquals(one, WaVoiceFormat.resample(one, 24_000, 24_000))
        val n = 22_050
        val pcm = ByteArray(n * 2) { i -> if (i % 2 == 0) 0x00 else 0x10 }     // हर सैंपल 0x1000
        val out = WaVoiceFormat.resample(pcm, 22_050, 24_000)
        assertEquals(24_000 * 2, out.size)
        for (k in 0 until out.size / 2) assertEquals(0x1000, (out[k * 2].toInt() and 0xff) or (out[k * 2 + 1].toInt() shl 8))
        assertEquals(0, WaVoiceFormat.resample(ByteArray(0), 22_050, 24_000).size)
    }

    @Test fun checksOggOpusHeader() {
        val good = ("OggS" + "\u0000".repeat(24) + "OpusHead" + "\u0001\u0001").toByteArray(Charsets.ISO_8859_1)
        assertTrue(WaVoiceFormat.looksOggOpus(good))
        assertFalse(WaVoiceFormat.looksOggOpus(("ftypM4A " + "\u0000".repeat(40)).toByteArray(Charsets.ISO_8859_1)))
        assertFalse(WaVoiceFormat.looksOggOpus(("OggS" + "\u0000".repeat(40) + "Vorbis").toByteArray(Charsets.ISO_8859_1)))
        assertFalse(WaVoiceFormat.looksOggOpus(ByteArray(3)))
    }

    @Test fun wiredWithFallbackAndIntroUnchanged() {
        val v = src("WaVoiceNote.kt")
        assertTrue(v.contains("ogg(wav, d) ?: DkaiCastTts.shareable(wav, d)"))       // OGG न बने = पुराना M4A
        assertTrue(v.contains("WaVoiceFormat.base(stamp) + \".wav\""))
        assertTrue(v.contains("OGG Opus नहीं बना"))                                   // लॉग में कारण
        assertTrue(v.contains("WaVoiceRules.greetScript(owner, msg, hour, args.optString(\"greet\"))"))   // परिचय वैसा ही
        assertTrue(v.contains("remember(svc, WaVoicePlayRules.Note(f.absolutePath, contact"))               // सुनाने को रास्ता सेव
        val o = src("WaOpus.kt")
        assertTrue(o.contains("OggOpus.Writer(") && o.contains("MIMETYPE_AUDIO_OPUS"))   // 8 दिसंबर 2026 (शाम): MediaMuxer नहीं
        assertTrue(o.contains("WaVoiceFormat.looksOggOpus("))
        assertTrue(src("agent/android/FileFinder.kt").contains("WaVoiceFormat.mimeFor(f.extension)"))
        val s = src("agent/android/SocialAgent.kt")
        assertTrue(s.contains("WaVoiceFormat.isOggOpus(o.mime)) shareVoiceNote(svc, base, pkg, o)"))
        assertTrue(s.contains("WaVoiceFormat.shareTypes(o.mime)"))
        assertTrue(s.contains("WaVoiceNote.m4aFallback(svc, o.uri)"))
        assertTrue(s.contains("FLAG_GRANT_READ_URI_PERMISSION") && s.contains("\"com.whatsapp.w4b\"") && s.contains("putExtra(\"jid\", o.jid)"))
    }

    @Test fun sentOggStaysPlayable() {
        // भेजी गई .ogg सूची में = कभी नहीं मिटती; साथ की .wav (M4A fallback के लिए) भी बची
        val l = listOf(Note("/data/c/voice_notes/voice_5.ogg", "राहुल", 5L, "मैं DK हूँ"))
        val old = 0L; val now = 48 * 3600_000L
        val files = listOf("voice_5.ogg" to old, "voice_5.wav" to old, "voice_9.ogg" to old)
        assertEquals(listOf("voice_9.ogg"), WaVoicePlayRules.toDelete(files, l, now))
    }
}
