package com.dk.assistant.dk2kb

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.dk.assistant.DKState
import com.dk.assistant.DictationChunks
import com.dk.assistant.Quiet
import com.dk.assistant.QuietMic
import com.dk.assistant.stt.SherpaStt

/**
 * 11 दिसंबर 2026: DK कीबोर्ड 2 के घोस्ट की बोली-पहचान (DK कीबोर्ड 1 की TwVoice / TwGhostVoice पढ़कर बनी अलग कॉपी -
 * उन्हें बदला नहीं). हिंदी / मराठी + फ़ोन में DK का Sherpa मॉडल = ऑफ़लाइन; नहीं तो Android SpeechRecognizer.
 * [Cb.partial] = बोलते-बोलते (हर शब्द तुरंत खाने में), [Cb.final] = वाक्य पक्का, [Cb.level] = आवाज़ 0..1 (लहर के लिए).
 */
class Dk2Voice(private val c: Context, private val cb: Cb) {
    interface Cb {
        fun level(v: Float)
        fun partial(t: String)
        fun final(t: String)
        fun error(msg: String)
        fun stopped()
    }

    private val h = Handler(Looper.getMainLooper())
    private var sr: SpeechRecognizer? = null
    private var phone = false
    @Volatile private var sherpa = false
    private var mutedByUs = false
    private var empty = 0
    private var lang = "en-IN"

    val running: Boolean get() = phone || sherpa

    fun start(l: K2Lang) {
        if (running) return
        lang = l.speech
        val offline = l != K2Lang.EN && runCatching { SherpaStt.ready(c) }.getOrDefault(false)
        if (offline) {
            sherpa = true
            QuietMic.on(c)
            Thread({ loop() }, "dk2-ghost").start()
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(c)) { cb.error("बोली पहचानने वाला इंजन नहीं मिला"); cb.stopped(); return }
        phone = true
        empty = 0
        if (!DKState.micMuted) { DKState.setMicMuted(true); mutedByUs = true; h.postDelayed({ listen() }, 500) } else listen()
    }

    fun stop() {
        if (sherpa) { sherpa = false; return }
        if (!phone) return
        phone = false
        runCatching { sr?.stopListening() }
        finish()
    }

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, c.packageName)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
    }

    private fun listen() {
        if (!phone) return
        sr?.destroy()
        val r = runCatching { SpeechRecognizer.createSpeechRecognizer(c) }.getOrNull() ?: run { cb.error("माइक शुरू नहीं हुआ"); phone = false; finish(); return }
        sr = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) { cb.level(((rmsdB + 2f) / 12f).coerceIn(0f, 1f)) }
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() { cb.level(0f) }
            override fun onError(error: Int) {
                if (!phone) return
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                        if (++empty >= 3) { cb.error("कुछ सुनाई नहीं दिया - माइक बंद"); stop() } else again()
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> { cb.error("माइक की इजाज़त नहीं है"); stop() }
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> { cb.error("इंटरनेट नहीं - बोली-पहचान रुकी"); stop() }
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> { cb.error("माइक कोई दूसरा ऐप चला रहा है"); stop() }
                    else -> again()
                }
            }
            override fun onResults(results: Bundle?) {
                val t = first(results)
                if (t.isNotBlank()) { empty = 0; cb.final(t) }
                again()
            }
            override fun onPartialResults(partialResults: Bundle?) { first(partialResults).takeIf { it.isNotBlank() }?.let { cb.partial(it) } }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        runCatching { r.startListening(intent()) }.onFailure { cb.error("माइक शुरू नहीं हुआ"); phone = false; finish() }
    }

    private fun first(b: Bundle?): String = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

    private fun again() { if (phone) h.postDelayed({ listen() }, 120) }

    private fun finish() {
        h.removeCallbacksAndMessages(null)
        val r = sr
        sr = null
        runCatching { r?.cancel() }
        runCatching { r?.destroy() }
        if (mutedByUs) { DKState.setMicMuted(false); mutedByUs = false }
        cb.stopped()
    }

    @SuppressLint("MissingPermission") // इजाज़त पहले जाँची जाती है
    private fun loop() {
        val s = SherpaStt.Stream.open(c)
        if (s == null) { h.post { fallback() }; return }
        val read = DictationChunks.RATE / 10
        val min = AudioRecord.getMinBufferSize(DictationChunks.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = runCatching { AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, DictationChunks.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, read * 20)) }.getOrNull()
        if (r == null || r.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { r?.release() }
            s.close(); h.post { fallback() }; return
        }
        val frame = ShortArray(read)
        var last = ""
        try {
            r.startRecording()
            while (sherpa) {
                val n = r.read(frame, 0, frame.size)
                if (n <= 0) continue
                val lv = (DictationChunks.rms(frame, n) / 6000.0).coerceIn(0.0, 1.0).toFloat()
                h.post { cb.level(lv) }
                val t = s.feed(FloatArray(n) { frame[it] / 32768f })
                if (s.endpoint()) {
                    val fin = s.text().ifBlank { t }
                    s.reset(); last = ""
                    if (fin.isNotBlank()) h.post { cb.final(fin) }
                } else if (t != last) {
                    last = t
                    if (t.isNotBlank()) h.post { cb.partial(t) }
                }
            }
            val t = s.feed(FloatArray(DictationChunks.RATE * SherpaStt.TAIL_MS / 1000))
            s.endpoint()
            val fin = s.text().ifBlank { t }
            if (fin.isNotBlank()) h.post { cb.final(fin) }
        } catch (e: Throwable) {
            Quiet.note(e)
        } finally {
            try { r.stop() } catch (e: Exception) { Quiet.note(e) }
            try { r.release() } catch (e: Exception) { Quiet.note(e) }
            s.close()
            QuietMic.off(c)
            sherpa = false
            h.post { cb.stopped() }
        }
    }

    private fun fallback() {
        if (!sherpa) return
        sherpa = false
        QuietMic.off(c)
        phone = true
        empty = 0
        listen()
    }
}
