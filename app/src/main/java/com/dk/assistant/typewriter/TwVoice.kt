package com.dk.assistant.typewriter

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.dk.assistant.DKState

/**
 * बोलकर लिखना = फ़ोन का अपना Android SpeechRecognizer (Google / फ़ोन कंपनी की बोली-पहचान). कोई नकली माइक नहीं.
 * - बोलते-बोलते अधूरा टेक्स्ट ([Cb.partial]), रुकने पर पक्का ([Cb.final]) - फिर अपने-आप आगे सुनता रहता है जब तक "रोको" न दबाएँ.
 * - DK का अपना माइक (हॉटवर्ड / लाइव) इतनी देर चुप ([DKState.setMicMuted]), बाद में पहले जैसा.
 * - ऑफ़लाइन: सिर्फ़ तब जब फ़ोन का इंजन ऑफ़लाइन भाषा-पैक रखता हो (हम दावा नहीं करते - Android खुद तय करता है).
 */
/**
 * 14 दिसंबर 2026 (मालिक: "👻 जब तक यूज़र खुद बंद न करे, लिखता ही रहे"): [continuous] = true (👻 वाला) -
 * चुप रहने पर कभी अपने-आप बंद नहीं; थोड़ी देर की गड़बड़ी (इंटरनेट धीमा, सर्वर, माइक व्यस्त, आवाज़) = थोड़ा रुककर फिर सुनो
 * ([MAX_RETRIES] लगातार तक). सिर्फ़ इजाज़त / भाषा न होना जैसी पक्की गड़बड़ी पर बंद. false = पहले जैसा (2 बार चुप = बंद).
 */
class TwVoice(private val c: Context, private val cb: Cb, private val continuous: Boolean = false) {
    interface Cb {
        fun ready()
        fun level(rms: Float)
        fun partial(t: String)
        fun final(t: String)
        fun error(msg: String, fatal: Boolean)
        fun stopped()
    }

    private val h = Handler(Looper.getMainLooper())
    private var sr: SpeechRecognizer? = null
    private var running = false
    private var lang = "hi-IN"
    private var wasMuted = false
    private var mutedByUs = false
    private var emptyRuns = 0
    private var retries = 0

    val isRunning: Boolean get() = running

    fun available(): Boolean = SpeechRecognizer.isRecognitionAvailable(c)

    fun start(language: String) {
        if (running) return
        if (!available()) {
            cb.error("इस फ़ोन में बोली पहचानने वाला इंजन नहीं है (Google ऐप / Speech Services चालू करें)", true)
            return
        }
        lang = language
        running = true
        emptyRuns = 0
        wasMuted = DKState.micMuted
        if (!wasMuted) {
            DKState.setMicMuted(true)
            mutedByUs = true
            h.postDelayed({ if (running) listen() }, DK_MIC_FREE_MS)
        } else {
            listen()
        }
    }

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, c.packageName)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
    }

    private fun listen() {
        if (!running) return
        sr?.destroy()
        val r = runCatching { SpeechRecognizer.createSpeechRecognizer(c) }.getOrNull()
        if (r == null) {
            cb.error("बोली-पहचान शुरू नहीं हो सकी", true)
            finish()
            return
        }
        sr = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { cb.ready() }
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) { cb.level(((rmsdB + 2f) / 12f).coerceIn(0f, 1f)) }
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onError(error: Int) { onErr(error) }
            override fun onResults(results: Bundle?) {
                val t = first(results)
                if (t.isNotBlank()) {
                    emptyRuns = 0
                    retries = 0
                    cb.final(t)
                }
                again()
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val t = first(partialResults)
                if (t.isNotBlank()) { retries = 0; cb.partial(t) }
            }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        runCatching { r.startListening(intent()) }.onFailure {
            cb.error("माइक शुरू नहीं हुआ", true)
            finish()
        }
    }

    private fun first(b: Bundle?): String = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

    /** एक वाक्य पूरा = फिर सुनो (लगातार लिखना) */
    private fun again() {
        if (running) h.postDelayed({ listen() }, 150)
    }

    /** लगातार 👻: थोड़ी देर की गड़बड़ी = रुककर फिर सुनो; true = संभाल लिया */
    private fun retry(e: Int): Boolean {
        if (!continuous) return false
        when (e) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> { emptyRuns = 0; again(); return true }
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, ERROR_LANGUAGE_NOT_SUPPORTED, ERROR_LANGUAGE_UNAVAILABLE -> return false
        }
        if (++retries > MAX_RETRIES) return false
        val wait = minOf(RETRY_MAX_MS, RETRY_MS * retries)
        h.postDelayed({ listen() }, wait)
        return true
    }

    private fun onErr(e: Int) {
        if (!running) return
        if (retry(e)) return
        when (e) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                // चुप रहे = थोड़ी देर और सुनो, फिर अपने-आप बंद
                emptyRuns++
                if (emptyRuns >= MAX_SILENT_RUNS) {
                    cb.error("कुछ सुनाई नहीं दिया - माइक बंद", false)
                    stop()
                } else {
                    again()
                }
            }
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> { cb.error("माइक की इजाज़त नहीं है", true); stop() }
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, ERROR_SERVER_DISCONNECTED ->
                { cb.error("इंटरनेट नहीं / धीमा - इस भाषा का ऑफ़लाइन पैक फ़ोन में नहीं है", true); stop() }
            SpeechRecognizer.ERROR_SERVER -> { cb.error("बोली-पहचान सर्वर से जवाब नहीं आया", true); stop() }
            ERROR_LANGUAGE_NOT_SUPPORTED, ERROR_LANGUAGE_UNAVAILABLE -> { cb.error("यह भाषा फ़ोन के बोली-इंजन में नहीं है", true); stop() }
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> { cb.error("माइक कोई दूसरा ऐप इस्तेमाल कर रहा है", true); stop() }
            SpeechRecognizer.ERROR_AUDIO -> { cb.error("माइक से आवाज़ नहीं मिली", true); stop() }
            else -> again()
        }
    }

    /** रोको: जो पक्का आ चुका वह रहे; अधूरा (partial) सेवा खुद पक्का कर देती है */
    fun stop() {
        if (!running) return
        running = false
        runCatching { sr?.stopListening() }
        finish()
    }

    private fun finish() {
        running = false
        h.removeCallbacksAndMessages(null)
        val r = sr
        sr = null
        runCatching { r?.cancel() }
        runCatching { r?.destroy() }
        if (mutedByUs) {
            DKState.setMicMuted(false)
            mutedByUs = false
        }
        cb.stopped()
    }

    companion object {
        const val DK_MIC_FREE_MS = 600L
        const val MAX_SILENT_RUNS = 2
        const val MAX_RETRIES = 6
        const val RETRY_MS = 400L
        const val RETRY_MAX_MS = 2000L
        // API 31 / 33 वाले अंक (minSdk 26 पर नाम सीधे नहीं ले सकते)
        const val ERROR_SERVER_DISCONNECTED = 11
        const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
        const val ERROR_LANGUAGE_UNAVAILABLE = 13
    }
}
