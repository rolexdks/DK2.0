package com.dk.assistant

import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import com.dk.assistant.agent.social.OggOpus
import com.dk.assistant.agent.social.WaVoiceFormat
import java.io.File
import java.io.FileOutputStream

/**
 * 8 दिसंबर 2026: PCM (16-bit मोनो) -> OGG Opus (WhatsApp का वॉइस नोट वाला रूप). Android 10 (API 29) से फ़ोन का अपना Opus encoder.
 *
 * 8 दिसंबर 2026 (शाम, मालिक: "पाने वाले के फ़ोन पर 'something is wrong with the audio file'"): पहले डिब्बा MediaMuxer
 * (MUXER_OUTPUT_OGG) बनाता था - वह granule ग़लत लिखता है (हर packet के *शुरू* का समय, पहला page 0, EOS नहीं), सख़्त player फ़ाइल
 * नहीं खोलते. अब MediaCodec से सिर्फ़ कच्चे Opus packets, OGG डिब्बा [OggOpus.Writer] (RFC 7845) - मोनो, 48000 Hz, 32 kbps.
 * फ़ाइल पूरी लिखकर flush + sync + close, फिर [OggOpus.validate] (पूरी फ़ाइल) और फ़ोन के अपने decoder से चलाकर जाँच; कुछ भी ग़लत
 * = exception -> [WaVoiceNote] पुराना M4A भेजता है.
 */
object WaOpus {
    private const val MIME = MediaFormat.MIMETYPE_AUDIO_OPUS

    fun available(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && try {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(MediaFormat.createAudioFormat(MIME, WaVoiceFormat.OPUS_RATE, 1)) != null
    } catch (e: Exception) { Quiet.note(e); false }

    /** [pcmIn] (दर [rate]) -> [out] (.ogg). Android 10 से कम / गड़बड़ = exception (अधूरी फ़ाइल मिटा दी जाती है). लौटाए: जाँच का नतीजा */
    fun encode(pcmIn: ByteArray, rate: Int, out: File): OggOpus.Info {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) throw IllegalStateException("Android ${Build.VERSION.SDK_INT} पर OGG Opus नहीं (10+ चाहिए)")
        return try { encodeQ(pcmIn, rate, out) } catch (e: Throwable) { out.delete(); throw e }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private fun encodeQ(pcmIn: ByteArray, rate: Int, out: File): OggOpus.Info {
        val r = WaVoiceFormat.OPUS_RATE
        val pcm = WaVoiceFormat.resample(pcmIn, rate, r)
        require(pcm.size >= WaVoiceFormat.FRAME_BYTES) { "आवाज़ बहुत छोटी" }
        val packets = encodePackets(pcm, r)
        val pcmSamples48 = pcm.size / 2L * OggOpus.GRANULE_RATE / r
        out.parentFile?.mkdirs(); out.delete()
        // पूरा लिखो -> flush -> डिस्क पर sync -> close; उसके बाद ही आगे (share)
        FileOutputStream(out).use { fos ->
            val w = OggOpus.Writer(fos.buffered(), WaVoiceFormat.CHANNELS, packets.first, r)
            packets.second.forEach { w.write(it) }
            w.finish(pcmSamples48)
            fos.flush(); fos.fd.sync()
        }
        if (out.length() < WaVoiceFormat.MIN_OGG_BYTES) throw IllegalStateException("बनी फ़ाइल बहुत छोटी (${out.length()} bytes)")
        val bytes = out.readBytes()
        if (!WaVoiceFormat.looksOggOpus(bytes.copyOf(minOf(bytes.size, 256)))) throw IllegalStateException("बनी फ़ाइल OGG Opus नहीं")
        val info = OggOpus.validate(bytes)          // सख़्त जाँच: CRC, हैडर pages, granule, EOS
        selfPlay(out)                               // फ़ोन के अपने player / decoder से सच में चलती है?
        return info
    }

    /** PCM -> (pre-skip, कच्चे Opus packets). हर output buffer = एक Opus packet; codec-config अलग */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private fun encodePackets(pcm: ByteArray, r: Int): Pair<Int, List<ByteArray>> {
        val fmt = MediaFormat.createAudioFormat(MIME, r, WaVoiceFormat.CHANNELS).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, WaVoiceFormat.BIT_RATE)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, WaVoiceFormat.FRAME_BYTES * 4)
        }
        val codec = MediaCodec.createEncoderByType(MIME)
        val list = ArrayList<ByteArray>()
        var preSkip: Int? = null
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
                        // ठीक 20 ms के टुकड़े (960 samples @ 48 kHz)
                        val n = minOf(buf.remaining() / WaVoiceFormat.FRAME_BYTES * WaVoiceFormat.FRAME_BYTES, WaVoiceFormat.FRAME_BYTES * 2, pcm.size - pos) and 1.inv()
                        if (n <= 0) { codec.queueInputBuffer(i, 0, 0, pts(pos), MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                        else { buf.put(pcm, pos, n); codec.queueInputBuffer(i, 0, n, pts(pos), 0); pos += n }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = codec.outputFormat
                    preSkip = preSkip ?: OggOpus.preSkipFrom(f.getByteBuffer("csd-0")?.let { bb -> ByteArray(bb.remaining()).also { bb.duplicate().get(it) } })
                } else if (o >= 0) {
                    val ob = codec.getOutputBuffer(o)!!
                    val bytes = ByteArray(info.size).also { if (info.size > 0) { ob.position(info.offset); ob.limit(info.offset + info.size); ob.get(it) } }
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0 || OggOpus.isConfig(bytes)) {
                        preSkip = preSkip ?: OggOpus.preSkipFrom(bytes)
                    } else if (bytes.isNotEmpty()) list.add(bytes)
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) done = true
                }
            }
            if (!done || list.isEmpty()) throw IllegalStateException("Opus पूरा नहीं बना")
        } finally {
            try { codec.stop() } catch (e: Exception) { Quiet.note(e) }; try { codec.release() } catch (e: Exception) { Quiet.note(e) }
        }
        val ps = preSkip ?: OggOpus.DEFAULT_PRE_SKIP.also { DKLog.d("वॉइस मैसेज: encoder ने pre-skip नहीं बताया - $it") }
        return ps to list
    }

    /**
     * भेजने से पहले फ़ोन के अपने player (MediaExtractor + Opus decoder) में चलाकर देखो: track audio/opus हो और सच में PCM निकले.
     * न चले = exception.
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private fun selfPlay(f: File) {
        val ex = MediaExtractor()
        var dec: MediaCodec? = null
        try {
            ex.setDataSource(f.path)
            val t = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == MIME }
                ?: throw IllegalStateException("फ़ोन के player को Opus track नहीं मिला")
            ex.selectTrack(t)
            val fmt = ex.getTrackFormat(t)
            val d = MediaCodec.createDecoderByType(MIME).also { dec = it }
            d.configure(fmt, null, null, 0); d.start()
            val info = MediaCodec.BufferInfo()
            var pcmBytes = 0L; var inDone = false; var guard = 0
            while (guard++ < 200_000) {
                if (!inDone) {
                    val i = d.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val n = ex.readSampleData(d.getInputBuffer(i)!!, 0)
                        if (n < 0) { d.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                        else { d.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val o = d.dequeueOutputBuffer(info, 10_000)
                if (o >= 0) {
                    pcmBytes += info.size; d.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            // कम से कम आधा सेकंड की आवाज़ निकले
            if (pcmBytes < WaVoiceFormat.OPUS_RATE) throw IllegalStateException("फ़ोन के player में आवाज़ नहीं निकली ($pcmBytes bytes)")
            DKLog.d("वॉइस मैसेज: फ़ोन के अपने player में चली (${pcmBytes / 2 * 1000 / WaVoiceFormat.OPUS_RATE} ms)")
        } finally {
            try { dec?.stop() } catch (e: Exception) { Quiet.note(e) }; try { dec?.release() } catch (e: Exception) { Quiet.note(e) }
            try { ex.release() } catch (e: Exception) { Quiet.note(e) }
        }
    }
}
