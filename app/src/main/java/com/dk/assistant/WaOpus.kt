package com.dk.assistant

import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import com.dk.assistant.agent.social.WaVoiceFormat
import java.io.File

/**
 * 8 दिसंबर 2026: PCM (16-bit मोनो) -> OGG Opus (WhatsApp का वॉइस नोट वाला रूप) - Android का अपना MediaCodec (Opus encoder)
 * + MediaMuxer (MUXER_OUTPUT_OGG). दोनों Android 10 (API 29) से फ़ोन में ही हैं: कोई भारी library (FFmpeg ~15-30 MB) नहीं,
 * APK का आकार वही. Android 8-9 या encoder न मिले / फ़ाइल ग़लत बने = exception -> [WaVoiceNote] पुराना M4A भेजता है.
 */
object WaOpus {
    private const val MIME = MediaFormat.MIMETYPE_AUDIO_OPUS

    fun available(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && try {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(MediaFormat.createAudioFormat(MIME, 24_000, 1)) != null
    } catch (e: Exception) { Quiet.note(e); false }

    /** [pcmIn] (दर [rate]) -> [out] (.ogg). Android 10 से कम = exception. गड़बड़ = exception (अधूरी फ़ाइल मिटा दी जाती है) */
    fun encode(pcmIn: ByteArray, rate: Int, out: File) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) throw IllegalStateException("Android ${Build.VERSION.SDK_INT} पर OGG Opus नहीं (10+ चाहिए)")
        encodeQ(pcmIn, rate, out)
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private fun encodeQ(pcmIn: ByteArray, rate: Int, out: File) {
        val r = WaVoiceFormat.opusRate(rate)
        val pcm = WaVoiceFormat.resample(pcmIn, rate, r)
        val fmt = MediaFormat.createAudioFormat(MIME, r, WaVoiceFormat.CHANNELS).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, WaVoiceFormat.BIT_RATE)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }
        out.parentFile?.mkdirs(); out.delete()
        val codec = MediaCodec.createEncoderByType(MIME)
        val mux = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG)
        var track = -1; var started = false; var ok = false
        try {
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); codec.start()
            val info = MediaCodec.BufferInfo()
            var pos = 0; var inDone = false; var done = false; var guard = 0
            fun pts(bytes: Int) = bytes / 2L * 1_000_000L / r
            while (!done && guard++ < 2_000_000) {
                if (!inDone) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buf = codec.getInputBuffer(i)!!; buf.clear()
                        val n = minOf(buf.remaining(), pcm.size - pos) and 1.inv()
                        if (n <= 0) { codec.queueInputBuffer(i, 0, 0, pts(pos), MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                        else { buf.put(pcm, pos, n); codec.queueInputBuffer(i, 0, n, pts(pos), 0); pos += n }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = mux.addTrack(codec.outputFormat); mux.start(); started = true }
                else if (o >= 0) {
                    val ob = codec.getOutputBuffer(o)!!
                    // OpusHead / pre-skip वाले config टुकड़े format (csd-0..2) से muxer ख़ुद लिखता है
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (info.size > 0 && started) { ob.position(info.offset); ob.limit(info.offset + info.size); mux.writeSampleData(track, ob, info) }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) done = true
                }
            }
            if (!done || !started) throw IllegalStateException("Opus पूरा नहीं बना")
            ok = true
        } finally {
            try { codec.stop() } catch (e: Exception) { Quiet.note(e) }; try { codec.release() } catch (e: Exception) { Quiet.note(e) }
            try { if (started) mux.stop() } catch (e: Exception) { Quiet.note(e); ok = false }; try { mux.release() } catch (e: Exception) { Quiet.note(e) }
            if (!ok) out.delete()
        }
        // अपनी जाँच: सच में "OggS ... OpusHead" बना? नहीं = पुराना रास्ता
        val head = out.inputStream().use { s -> ByteArray(256).let { b -> val n = s.read(b); if (n <= 0) ByteArray(0) else b.copyOf(n) } }
        if (out.length() < 200 || !WaVoiceFormat.looksOggOpus(head)) { out.delete(); throw IllegalStateException("बनी फ़ाइल OGG Opus नहीं") }
    }
}
