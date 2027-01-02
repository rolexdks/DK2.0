package com.dk.assistant.typewriter

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import com.dk.assistant.DKLog
import com.dk.assistant.DictationChunks
import com.dk.assistant.Quiet
import com.dk.assistant.QuietMic
import com.dk.assistant.stt.SherpaStt

/**
 * 9 दिसंबर 2026 (मालिक: "👻 दबाओ, बोलो, भूत खुद टाइप करे"): भूत की बोली-पहचान.
 * - हिंदी / मराठी / Hinglish + फ़ोन में DK का Sherpa-ONNX (IndicConformer) मॉडल तैयार = बिना इंटरनेट, फ़ोन पर ही.
 * - नहीं तो (या अंग्रेज़ी / बाकी भाषाएँ) = DK वाला Android SpeechRecognizer ([TwVoice]).
 * [Cb.partial] = बोलते समय (पट्टी में दिखे), [Cb.final] = पक्का (सेवा इसे अक्षर-अक्षर टाइप करती है).
 */
class TwGhostVoice(private val c: Context, private val cb: TwVoice.Cb) {
    private val h = Handler(Looper.getMainLooper())
    private var phone: TwVoice? = null
    @Volatile private var active = false
    private var thread: Thread? = null
    var engine = ""
        private set

    /** 2 जनवरी 2027: DK आवाज़ (tinyasr) से सुन रहा */
    @Volatile private var tiny = false

    val running: Boolean get() = active || tiny || phone?.isRunning == true

    fun start(lang: TwLang) {
        if (running) return
        // 2 जनवरी 2027 (मालिक: "कीबोर्ड का घोस्ट वाला माइक भी DK आवाज़ से, Google पर अपने-आप नहीं"):
        // भाषा = DK आवाज़ की चुनी (👻 लंबा दबाकर एक टैप में बदलती है), कीबोर्ड की लिपि वाली भाषा नहीं
        if (com.dk.assistant.speech.DkSpeech.usable(c)) { startTiny(); return }
        val sherpa = lang in SHERPA_LANGS && runCatching { SherpaStt.ready(c) }.getOrDefault(false)
        if (sherpa) {
            engine = "Sherpa-ONNX (ऑफ़लाइन)"
            active = true
            QuietMic.on(c)
            thread = Thread({ loop() }, "dk-tw-ghost").also { it.start() }
        } else {
            engine = "Android बोली-पहचान"
            phone = TwVoice(c, cb, continuous = true).also { it.start(lang.speech) }
        }
    }

    private fun startTiny() {
        val l = com.dk.assistant.speech.DkSpeechPrefs.lang(c)
        engine = "${com.dk.assistant.speech.DkSpeechRules.NAME} · ${l.title}"
        tiny = true
        com.dk.assistant.speech.DkSpeech.start(c, l, object : com.dk.assistant.speech.DkSpeech.Listener {
            @Volatile var failed: String? = null
            override fun ready() { h.post { cb.ready() } }
            override fun note(t: String) { h.post { cb.partial(t) } }
            override fun level(v: Float) { h.post { cb.level(v) } }
            override fun partial(t: String) { if (t.isNotBlank()) h.post { cb.partial(t) } }
            override fun commit(t: String) { if (t.isNotBlank()) h.post { cb.final(t) } }
            override fun error(msg: String) { failed = msg }
            override fun stopped() {
                tiny = false
                val f = failed
                h.post {
                    f?.let { cb.error("$it — 👻 दबाकर ${com.dk.assistant.speech.DkSpeechRules.RETRY}", true) }
                    cb.stopped()
                }
            }
        })
    }

    fun stop() {
        if (tiny) com.dk.assistant.speech.DkSpeech.stop()
        phone?.stop()
        phone = null
        if (active) active = false
    }

    @SuppressLint("MissingPermission") // सेवा पहले इजाज़त जाँचती है
    private fun loop() {
        val s = SherpaStt.Stream.open(c)
        if (s == null) { h.post { fallbackToPhone() }; return }
        val read = DictationChunks.RATE / 10
        val min = AudioRecord.getMinBufferSize(DictationChunks.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = try {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, DictationChunks.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, read * 20))
        } catch (e: Exception) { DKLog.d("भूत माइक: ${e.message}"); null }
        if (r == null || r.state != AudioRecord.STATE_INITIALIZED) {
            try { r?.release() } catch (e: Exception) { Quiet.note(e) }
            s.close(); h.post { fallbackToPhone() }; return
        }
        val frame = ShortArray(read)
        var last = ""
        h.post { cb.ready() }
        try {
            r.startRecording()
            while (active) {
                val n = r.read(frame, 0, frame.size)
                if (n <= 0) continue
                val lv = (DictationChunks.rms(frame, n) / 6000.0).coerceIn(0.0, 1.0).toFloat()
                h.post { cb.level(lv) }
                val t = s.feed(FloatArray(n) { frame[it] / 32768f })
                if (s.endpoint()) {
                    val fin = s.text().ifBlank { t }
                    s.reset()
                    last = ""
                    if (fin.isNotBlank()) h.post { cb.final(fin) }
                } else if (t != last) {
                    last = t
                    if (t.isNotBlank()) h.post { cb.partial(t) }
                }
            }
            // रोका: आख़िरी शब्द भी
            val t = s.feed(FloatArray(DictationChunks.RATE * SherpaStt.TAIL_MS / 1000))
            s.endpoint()
            val fin = s.text().ifBlank { t }
            if (fin.isNotBlank()) h.post { cb.final(fin) }
        } catch (e: Throwable) {
            DKLog.d("भूत (${SherpaStt.NAME}): ${e.javaClass.simpleName}")
        } finally {
            try { r.stop() } catch (e: Exception) { Quiet.note(e) }
            try { r.release() } catch (e: Exception) { Quiet.note(e) }
            s.close()
            QuietMic.off(c)
            active = false
            h.post { cb.stopped() }
        }
    }

    private fun fallbackToPhone() {
        if (!active) return
        active = false
        QuietMic.off(c)
        engine = "Android बोली-पहचान"
        phone = TwVoice(c, cb, continuous = true).also { it.start(TwLang.HI.speech) }
    }

    companion object {
        val SHERPA_LANGS = setOf(TwLang.HI, TwLang.MR, TwLang.HINGLISH)
    }
}
