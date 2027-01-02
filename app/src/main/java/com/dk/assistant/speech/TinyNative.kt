package com.dk.assistant.speech

/**
 * 2 जनवरी 2027 (मालिक: "Sherpa-ONNX हटाकर tinyasr"): libdkasr.so (app/src/main/tinyasr/dkasr.c) का पुल.
 * tinyasr एक object पर thread-safe नहीं - इन्हें सिर्फ़ [DkSpeech] का एक worker thread बुलाता है.
 * .so सिर्फ़ arm64 फ़ोनों में है; बाकी पर [ok] = false.
 */
object TinyNative {
    val ok: Boolean by lazy { runCatching { System.loadLibrary("dkasr"); true }.getOrDefault(false) }

    /** tinyasr_version(); .so नहीं = 0 */
    fun versionOrZero(): Int = if (ok) runCatching { version() }.getOrDefault(0) else 0

    external fun version(): Int
    external fun lastError(): String
    external fun load(model: String, vad: String): Long
    external fun langs(models: Long): String
    external fun start(models: Long, lang: String): Long
    external fun push(session: Long, pcm: FloatArray, n: Int): ByteArray
    /** आख़िरी events देकर session मुक्त */
    external fun finish(session: Long): ByteArray
    /** पूरी रिकॉर्डिंग (tinyasr_file): टुकड़ों की एक JSON array; null = शुरू नहीं हुआ ([lastError]) */
    external fun file(models: Long, lang: String, pcm: FloatArray, n: Int): ByteArray?
    external fun free(models: Long)
}
