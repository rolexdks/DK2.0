package com.dk.assistant.agent.social

import java.io.ByteArrayOutputStream
import java.io.OutputStream

/**
 * 8 दिसंबर 2026 (मालिक: "DK का वॉइस मैसेज भेजने वाले के फ़ोन पर चलता है, पाने वाले के फ़ोन पर 'something is wrong with the audio file'").
 *
 * जड़: Android का MediaMuxer (MUXER_OUTPUT_OGG -> AOSP OggWriter.cpp) हर Opus packet पर granule = 48000 x उस packet का
 * शुरुआती समय लिखता है (अंत का नहीं), pre-skip नहीं जोड़ता, और आख़िरी page पर EOS नहीं लगाता. पहले audio page का granule 0 होता है
 * जबकि उसमें 960 samples हैं = "negative granule" - RFC 7845 के हिसाब से ग़लत स्ट्रीम. नरम player (Android का अपना / ffmpeg) चला
 * लेता है, सख़्त libopusfile वाला player फ़ाइल खोलता ही नहीं ("Failed to open").
 *
 * इलाज: MediaCodec से सिर्फ़ कच्चे Opus packets लो, OGG का डिब्बा ख़ुद RFC 7845 के हिसाब से लिखो (यह फ़ाइल) - JVM पर test होती है.
 */
object OggOpus {
    const val GRANULE_RATE = 48_000
    /** libopus का आम lookahead (48 kHz पर) - encoder ने न बताया तो यही */
    const val DEFAULT_PRE_SKIP = 312

    // ------------------------------------------------------------------ Opus packet की लंबाई (RFC 6716 §3.1, TOC byte)

    /** एक Opus packet में कितने samples (48 kHz पर). ख़ाली / ग़लत packet = 0 */
    fun samples48(p: ByteArray): Int {
        if (p.isEmpty()) return 0
        val toc = p[0].toInt() and 0xff
        val cfg = toc shr 3
        val frame = when {
            cfg < 12 -> intArrayOf(480, 960, 1920, 2880)[cfg % 4]   // SILK 10/20/40/60 ms
            cfg < 16 -> intArrayOf(480, 960)[cfg % 2]               // Hybrid 10/20 ms
            else -> intArrayOf(120, 240, 480, 960)[cfg % 4]         // CELT 2.5/5/10/20 ms
        }
        val n = when (toc and 3) { 0 -> 1; 1, 2 -> 2; else -> if (p.size < 2) 0 else p[1].toInt() and 0x3f }
        return frame * n
    }

    // ------------------------------------------------------------------ हैडर

    /** RFC 7845 §5.1 OpusHead: version 1, मोनो/स्टीरियो, pre-skip, असली input दर, gain 0, mapping 0 */
    fun opusHead(channels: Int, preSkip: Int, inputRate: Int): ByteArray {
        val b = ByteArray(19)
        "OpusHead".toByteArray(Charsets.ISO_8859_1).copyInto(b)
        b[8] = 1; b[9] = channels.toByte()
        le16(b, 10, preSkip); le32(b, 12, inputRate)
        // 16..17 = output gain 0, 18 = channel mapping family 0
        return b
    }

    /** RFC 7845 §5.2 OpusTags (vendor + 0 comments) */
    fun opusTags(vendor: String = "DK"): ByteArray {
        val v = vendor.toByteArray(Charsets.UTF_8)
        val b = ByteArray(8 + 4 + v.size + 4)
        "OpusTags".toByteArray(Charsets.ISO_8859_1).copyInto(b)
        le32(b, 8, v.size); v.copyInto(b, 12); le32(b, 12 + v.size, 0)
        return b
    }

    /**
     * Android encoder का codec-config (csd-0 या CODEC_CONFIG buffer; कभी "AOPUSHDR" markers के साथ) - अंदर के OpusHead से pre-skip.
     * न मिले = null.
     */
    fun preSkipFrom(csd: ByteArray?): Int? {
        if (csd == null || csd.size < 19) return null
        val i = indexOf(csd, "OpusHead".toByteArray(Charsets.ISO_8859_1))
        if (i < 0 || i + 12 > csd.size) return null
        val v = (csd[i + 10].toInt() and 0xff) or ((csd[i + 11].toInt() and 0xff) shl 8)
        return v.takeIf { it in 0..10_000 }
    }

    /** codec-config buffer है (सैंपल नहीं)? - "OpusHead" / "AOPUSHDR" / "OpusTags" से शुरू */
    fun isConfig(p: ByteArray): Boolean {
        if (p.size < 8) return false
        val s = String(p, 0, 8, Charsets.ISO_8859_1)
        return s == "OpusHead" || s == "AOPUSHDR" || s == "OpusTags"
    }

    // ------------------------------------------------------------------ लिखने वाला

    /**
     * RFC 7845 वाला OGG Opus: page 0 = सिर्फ़ OpusHead (BOS), page 1 = सिर्फ़ OpusTags, फिर audio pages - हर page का granule =
     * उस page के आख़िरी packet के *अंत* तक के कुल samples (48 kHz, pre-skip सहित); आख़िरी page पर EOS और granule = pre-skip + असली
     * लंबाई (encoder की आख़िरी गद्दी काटने को).
     */
    class Writer(private val out: OutputStream, private val channels: Int, private val preSkip: Int, inputRate: Int,
                 private val serial: Int = 0x444b5650, private val packetsPerPage: Int = 50) {
        private var seq = 0
        private var granule = 0L
        private val pending = ArrayList<ByteArray>()
        var packets = 0; private set
        private var finished = false

        init {
            page(HEADER_BOS, 0L, listOf(opusHead(channels, preSkip, inputRate)))
            page(0, 0L, listOf(opusTags()))
        }

        fun write(packet: ByteArray) {
            check(!finished) { "OGG पहले ही बंद" }
            if (packet.isEmpty() || isConfig(packet)) return
            // पहले पुराना page बंद, फिर नया packet - ताकि आख़िर में हमेशा कम से कम एक packet EOS page में रहे (गद्दी काटने को)
            if (pending.size >= packetsPerPage || segmentsOf(pending) + packet.size / 255 + 1 > 255) flushPage(false, null)
            pending.add(packet); packets++
        }

        /** [pcmSamples48] = असली आवाज़ के samples (48 kHz) - आख़िरी granule = pre-skip + यह (encoder की गद्दी कटे) */
        fun finish(pcmSamples48: Long) {
            if (finished) return
            check(packets > 0) { "एक भी Opus packet नहीं" }
            flushPage(true, pcmSamples48)
            out.flush(); finished = true
        }

        private fun flushPage(eos: Boolean, pcmSamples48: Long?) {
            if (pending.isEmpty() && !eos) return
            for (p in pending) granule += samples48(p)
            var g = granule
            if (eos && pcmSamples48 != null) {
                val want = preSkip + pcmSamples48
                // सिर्फ़ आख़िर की गद्दी काटो; पिछले page से पीछे कभी नहीं (RFC 7845 §4.5)
                if (want in (lastGranule + 1)..granule) g = want
            }
            page(if (eos) HEADER_EOS else 0, g, pending.toList())
            lastGranule = g
            pending.clear()
        }
        private var lastGranule = 0L

        private fun page(type: Int, gp: Long, pk: List<ByteArray>) {
            out.write(OggOpus.page(type, gp, serial, seq++, pk))
        }
    }

    const val HEADER_BOS = 0x02
    const val HEADER_EOS = 0x04

    private fun segmentsOf(pk: List<ByteArray>): Int = pk.sumOf { it.size / 255 + 1 }

    /** एक OGG page (हैडर + lacing + CRC) */
    fun page(type: Int, gp: Long, serial: Int, seq: Int, pk: List<ByteArray>): ByteArray {
        val lacing = ByteArrayOutputStream(); val body = ByteArrayOutputStream()
        for (p in pk) {
            repeat(p.size / 255) { lacing.write(255) }
            lacing.write(p.size % 255); body.write(p)
        }
        val lac = lacing.toByteArray()
        require(lac.size <= 255) { "एक page में 255 से ज़्यादा segments" }
        val h = ByteArray(27 + lac.size)
        "OggS".toByteArray(Charsets.ISO_8859_1).copyInto(h)
        h[4] = 0; h[5] = type.toByte()
        for (i in 0 until 8) h[6 + i] = (gp ushr (8 * i)).toByte()
        le32(h, 14, serial); le32(h, 18, seq)
        h[26] = lac.size.toByte(); lac.copyInto(h, 27)
        val all = h + body.toByteArray()
        le32(all, 22, crc(all))
        return all
    }

    // ------------------------------------------------------------------ जाँच (भेजने से पहले पूरी फ़ाइल)

    data class Info(val pages: Int, val audioPackets: Int, val preSkip: Int, val inputRate: Int, val channels: Int, val durationMs: Long)

    /**
     * पूरी फ़ाइल की सख़्त जाँच (libopusfile जैसी): हर page का "OggS" + CRC, पहला page = BOS + सिर्फ़ OpusHead, दूसरा = OpusTags,
     * granule कभी पीछे नहीं, पहले audio page का granule >= उसके samples (negative नहीं), आख़िरी page पर EOS.
     * ठीक = Info, ग़लत = IllegalStateException (कारण के साथ).
     */
    fun validate(b: ByteArray): Info {
        var i = 0; var n = 0; var seqWant = 0; var lastGp = -1L; var serial0: Int? = null
        var head: ByteArray? = null; var tags = false; var audio = 0; var samplesSoFar = 0L; var firstAudioChecked = false
        var eosSeen = false; var cur = ByteArrayOutputStream()
        check(b.size >= 4 && String(b, 0, 4, Charsets.ISO_8859_1) == "OggS") { "फ़ाइल 'OggS' से शुरू नहीं होती" }
        while (i < b.size) {
            check(!eosSeen) { "EOS के बाद भी page" }
            check(i + 27 <= b.size && String(b, i, 4, Charsets.ISO_8859_1) == "OggS") { "page $n पर 'OggS' नहीं (byte $i)" }
            val type = b[i + 5].toInt() and 0xff
            var gp = 0L; for (k in 7 downTo 0) gp = (gp shl 8) or (b[i + 6 + k].toLong() and 0xff)
            val serial = u32(b, i + 14); val seq = u32(b, i + 18); val crcIn = u32(b, i + 22)
            val ns = b[i + 26].toInt() and 0xff
            check(i + 27 + ns <= b.size) { "page $n का lacing अधूरा" }
            var bodyLen = 0; for (k in 0 until ns) bodyLen += b[i + 27 + k].toInt() and 0xff
            val end = i + 27 + ns + bodyLen
            check(end <= b.size) { "page $n अधूरा (फ़ाइल कटी हुई)" }
            val pg = b.copyOfRange(i, end); le32(pg, 22, 0)
            check(crc(pg) == crcIn) { "page $n का CRC ग़लत" }
            if (serial0 == null) serial0 = serial else check(serial == serial0) { "page $n का serial अलग" }
            check(seq == seqWant) { "page $n का क्रम ग़लत ($seq)" }; seqWant++
            check((n == 0) == (type and HEADER_BOS != 0)) { "BOS सिर्फ़ पहले page पर होना चाहिए" }
            // packets
            val pkts = ArrayList<ByteArray>(); var p = i + 27 + ns
            for (k in 0 until ns) {
                val s = b[i + 27 + k].toInt() and 0xff
                cur.write(b, p, s); p += s
                if (s < 255) { pkts.add(cur.toByteArray()); cur = ByteArrayOutputStream() }
            }
            when (n) {
                0 -> {
                    check(pkts.size == 1 && pkts[0].size >= 19 && String(pkts[0], 0, 8, Charsets.ISO_8859_1) == "OpusHead") { "पहला page सिर्फ़ OpusHead नहीं" }
                    check(gp == 0L) { "OpusHead page का granule 0 नहीं" }
                    head = pkts[0]
                }
                1 -> {
                    check(pkts.size == 1 && pkts[0].size >= 16 && String(pkts[0], 0, 8, Charsets.ISO_8859_1) == "OpusTags") { "दूसरा page सिर्फ़ OpusTags नहीं" }
                    check(gp == 0L) { "OpusTags page का granule 0 नहीं" }
                    tags = true
                }
                else -> {
                    for (pk in pkts) { val s = samples48(pk); check(s > 0) { "page $n में ग़लत Opus packet" }; samplesSoFar += s; audio++ }
                    if (gp != -1L) {
                        check(gp >= lastGp) { "page $n का granule पीछे गया ($gp < $lastGp)" }
                        val last = type and HEADER_EOS != 0
                        if (!firstAudioChecked) {
                            // पहले audio page का granule उसके samples से कम = शुरुआत negative (Android MediaMuxer वाली गड़बड़)
                            check(last || gp >= samplesSoFar) { "पहले audio page का granule ($gp) उसके samples ($samplesSoFar) से कम - negative granule" }
                            firstAudioChecked = true
                        }
                        check(last || gp == samplesSoFar) { "page $n का granule ($gp) packets के अंत ($samplesSoFar) से मेल नहीं खाता" }
                        check(!last || gp in (lastGp.coerceAtLeast(0))..samplesSoFar) { "आख़िरी granule ग़लत" }
                        lastGp = gp
                    }
                }
            }
            if (type and HEADER_EOS != 0) eosSeen = true
            i = end; n++
        }
        val h = head ?: error("OpusHead नहीं")
        check(tags) { "OpusTags नहीं" }
        check(audio > 0) { "कोई आवाज़ का packet नहीं" }
        check(eosSeen) { "आख़िरी page पर EOS नहीं" }
        check(h[8].toInt() == 1) { "OpusHead version 1 नहीं" }
        val ch = h[9].toInt() and 0xff
        val pre = (h[10].toInt() and 0xff) or ((h[11].toInt() and 0xff) shl 8)
        check(ch in 1..2 && h[18].toInt() == 0) { "channels / mapping ग़लत" }
        check(lastGp > pre) { "granule pre-skip से छोटा - आवाज़ ही नहीं" }
        return Info(n, audio, pre, u32(h, 12), ch, (lastGp - pre) * 1000 / GRANULE_RATE)
    }

    // ------------------------------------------------------------------ छोटे औज़ार

    private val CRC = IntArray(256).also { t ->
        for (i in 0 until 256) { var r = i shl 24; repeat(8) { r = if (r and Int.MIN_VALUE != 0) (r shl 1) xor 0x04C11DB7 else r shl 1 }; t[i] = r }
    }

    /** OGG का CRC-32 (poly 0x04C11DB7, init 0, बिना reflect) */
    fun crc(b: ByteArray): Int { var c = 0; for (x in b) c = (c shl 8) xor CRC[((c ushr 24) xor (x.toInt() and 0xff)) and 0xff]; return c }

    private fun le16(b: ByteArray, o: Int, v: Int) { b[o] = v.toByte(); b[o + 1] = (v shr 8).toByte() }
    private fun le32(b: ByteArray, o: Int, v: Int) { for (k in 0 until 4) b[o + k] = (v shr (8 * k)).toByte() }
    private fun u32(b: ByteArray, o: Int): Int = (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8) or ((b[o + 2].toInt() and 0xff) shl 16) or ((b[o + 3].toInt() and 0xff) shl 24)
    private fun indexOf(h: ByteArray, n: ByteArray): Int {
        outer@ for (i in 0..h.size - n.size) { for (k in n.indices) if (h[i + k] != n[k]) continue@outer; return i }
        return -1
    }
}
