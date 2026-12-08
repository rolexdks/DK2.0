package com.dk.assistant.agent.social

/**
 * 8 दिसंबर 2026 (मालिक: "DK का वॉइस मैसेज WhatsApp में 'ऑडियो फ़ाइल' (हेडफ़ोन + ca5… नाम) बनकर जाता है - माइक, वेवफ़ॉर्म, फ़ोटो वाला
 * सामान्य वॉइस नोट दिखे").
 * जड़: अब तक AAC .m4a ("audio/mp4") जाता था - WhatsApp इसे फ़ाइल मानता है. WhatsApp का अपना वॉइस नोट = OGG कंटेनर + Opus, मोनो.
 * 8 दिसंबर 2026 (शाम): डिब्बा अब [OggOpus.Writer] (MediaMuxer नहीं - उसका granule ग़लत था).
 * यहाँ सिर्फ़ नियम (JVM पर test हो सकें); बनाना [com.dk.assistant.WaOpus] में, भेजना SocialAgent.open में.
 */
object WaVoiceFormat {
    /** WhatsApp वॉइस नोट का MIME (मालिक ने यही माँगा) */
    const val OGG_OPUS_MIME = "audio/ogg; codecs=opus"
    /** कुछ फ़ोन पर ऊपर वाला (";" वाला) Intent से न खुले - तब बिना codecs वाला */
    const val OGG_MIME = "audio/ogg"
    const val M4A_MIME = "audio/mp4"
    const val WAV_MIME = "audio/wav"

    /** Opus: मोनो, 32 kbps (WhatsApp ख़ुद ~16-32 kbps), 20 ms के फ़्रेम */
    const val CHANNELS = 1
    const val BIT_RATE = 32_000
    /** 8 दिसंबर 2026 (शाम, मालिक): हमेशा 48000 Hz (Opus की असली दर; granule भी 48 kHz पर) */
    const val OPUS_RATE = 48_000
    /** 20 ms = 960 samples x 2 bytes (48 kHz मोनो) */
    const val FRAME_BYTES = 1920
    /** इससे छोटी .ogg = कुछ ग़लत (हैडर ही ~100 bytes) */
    const val MIN_OGG_BYTES = 1000L
    /** MediaMuxer का OGG + Opus encoder: Android 10 (API 29) से */
    const val MIN_SDK = 29

    fun canOgg(sdk: Int): Boolean = sdk >= MIN_SDK

    /** सरल नाम: voice_<समय> (.wav / .ogg / .m4a एक ही नाम से) */
    fun base(stamp: Long): String = "voice_$stamp"

    /** Opus की दर: हमेशा 48000 (Gemini TTS 24000 -> 48000 पर resample) */
    @Suppress("UNUSED_PARAMETER")
    fun opusRate(rate: Int): Int = OPUS_RATE

    fun mimeFor(ext: String): String = when (ext.lowercase()) {
        "ogg", "opus" -> OGG_OPUS_MIME
        "wav" -> WAV_MIME
        else -> M4A_MIME
    }

    fun isOggOpus(mime: String): Boolean = mime.lowercase().replace(" ", "").startsWith("audio/ogg")

    /** Share Intent में किस क्रम से MIME आज़माएँ (पहला न खुले = अगला) */
    fun shareTypes(mime: String): List<String> = if (isOggOpus(mime)) listOf(OGG_OPUS_MIME, OGG_MIME) else listOf(mime)

    /** 16-bit मोनो PCM (little-endian) की दर बदलो - सीधी रेखा (linear) वाला, बोली के लिए काफ़ी */
    fun resample(pcm: ByteArray, from: Int, to: Int): ByteArray {
        if (from == to || from <= 0 || to <= 0) return pcm
        val n = pcm.size / 2
        if (n == 0) return ByteArray(0)
        fun s(i: Int): Int { val j = i.coerceIn(0, n - 1) * 2; return (pcm[j].toInt() and 0xff) or (pcm[j + 1].toInt() shl 8) }
        val m = (n.toLong() * to / from).toInt().coerceAtLeast(1)
        val out = ByteArray(m * 2)
        for (k in 0 until m) {
            val x = k.toDouble() * from / to
            val i = x.toInt(); val f = x - i
            val v = (s(i) * (1 - f) + s(i + 1) * f).toInt().coerceIn(-32768, 32767)
            out[k * 2] = v.toByte(); out[k * 2 + 1] = (v shr 8).toByte()
        }
        return out
    }

    /** बनी फ़ाइल सच में OGG Opus है? ("OggS" से शुरू + "OpusHead" अंदर) - नहीं = पुराना M4A */
    fun looksOggOpus(head: ByteArray): Boolean {
        if (head.size < 36 || String(head, 0, 4, Charsets.ISO_8859_1) != "OggS") return false
        return String(head, Charsets.ISO_8859_1).contains("OpusHead")
    }
}
