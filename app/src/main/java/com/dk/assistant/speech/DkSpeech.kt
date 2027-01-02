package com.dk.assistant.speech

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.dk.assistant.DKLog
import com.dk.assistant.NetProbe
import com.dk.assistant.Quiet
import com.dk.assistant.QuietMic
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

/**
 * 2 जनवरी 2027 (मालिक: "Sherpa-ONNX हटाकर tinyasr; चैट, DK Computer, कोडिंग, स्टोरी, कीबोर्ड - सब एक ही क्लास से"):
 * DK की साझा आवाज़-पहचान. फ़ोन पर ही (tinyasr, बिना इंटरनेट, बिना key), Google की पहचान पर कभी अपने-आप नहीं जाती -
 * गलती = [Listener.error] (बुलाने वाला साफ़ संदेश + "फिर कोशिश करें" दिखाए).
 *
 * - tinyasr thread-safe नहीं: load / session / push / finish सब इसी एक worker thread पर.
 * - एक समय में एक ही माइक: नया [start] पुराने को रोक देता है (पुराने को उसके आख़िरी शब्द + stopped मिलते हैं).
 * - Listener के callbacks worker thread पर आते हैं - UI वाला खुद main thread पर भेजे.
 * - स्क्रीन बंद = रुको.
 */
object DkSpeech {
    interface Listener {
        /** माइक खुला, बोलिए */
        fun ready() {}
        /** मॉडल उतर रहा / तैयार हो रहा (% और MB) */
        fun note(t: String) {}
        fun level(v: Float) {}
        /** अभी के अधूरे शब्द (पिछला अधूरा बदलो) */
        fun partial(t: String) {}
        /** पक्के शब्द (जोड़ो) */
        fun commit(t: String) {}
        /** वाक्य पूरा: p = eou (> 0.5), -1 = चुप्पी से (इस मॉडल में eou head न हो) */
        fun sentenceEnd(p: Float) {}
        /** नहीं चला - साफ़ संदेश (बुलाने वाला "फिर कोशिश करें" दिखाए) */
        fun error(msg: String) {}
        fun stopped() {}
    }

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "dk-speech").apply { priority = Thread.MAX_PRIORITY } }
    @Volatile private var gen = 0
    private val jobs = java.util.concurrent.atomic.AtomicInteger(0)
    /** अभी माइक / पहचान चल रही है */
    val running: Boolean get() = jobs.get() > 0
    private var models = 0L
    private var loaded = ""
    private var screenHooked = false

    /** DK आवाज़ चालू है और यह फ़ोन चला सकता है (मॉडल उतरा हो या नहीं - नहीं तो [start] उतारता है) */
    fun usable(c: Context): Boolean = DkSpeechPrefs.on(c) && TinyNative.ok

    fun ready(c: Context, lang: DkSpeechLang = DkSpeechPrefs.lang(c)): Boolean = TinyNative.ok && TinyModels.installed(c, lang) != null

    /**
     * माइक चालू. [ignore] = true हो तब की आवाज़ अनदेखी (जैसे DK खुद बोल रहा हो) - पहचान को हल्की चुप्पी जाती है.
     */
    fun start(c: Context, lang: DkSpeechLang, l: Listener, ignore: (() -> Boolean)? = null) {
        val app = c.applicationContext
        hookScreen(app)
        val g = ++gen
        jobs.incrementAndGet()
        worker.execute { job(app, g, lang, l, ignore) }
    }

    /** रोको - आख़िरी शब्द [Listener.commit] से, फिर [Listener.stopped] */
    fun stop() { gen++ }

    private fun live(g: Int) = gen == g

    @SuppressLint("MissingPermission")   // बुलाने वाला पहले माइक की इजाज़त जाँचता है
    private fun job(c: Context, g: Int, lang: DkSpeechLang, l: Listener, ignore: (() -> Boolean)?) {
        var mic: AudioRecord? = null
        var session = 0L
        var quiet = false
        try {
            if (!live(g)) return
            if (!TinyNative.ok) { l.error(DkSpeechRules.NO_LIB); return }
            val h = models(c, lang, l) ?: return
            if (!live(g)) return
            session = TinyNative.start(h, lang.code)
            if (session == 0L) { l.error("${DkSpeechRules.NO_LANG} (${TinyNative.lastError().take(80)})"); return }
            val min = AudioRecord.getMinBufferSize(DkSpeechRules.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            mic = runCatching {
                AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, DkSpeechRules.RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, maxOf(min, DkSpeechRules.READ * 2 * 20))   // 2 s: पहचान धीमी पड़े तो भी आवाज़ न खोए
            }.getOrNull()
            if (mic == null || mic.state != AudioRecord.STATE_INITIALIZED) { l.error(DkSpeechRules.NO_MIC); return }
            QuietMic.on(c); quiet = true
            mic.startRecording()
            if (mic.recordingState != AudioRecord.RECORDSTATE_RECORDING) { l.error(DkSpeechRules.NO_MIC); return }
            l.ready()
            val buf = ShortArray(DkSpeechRules.READ)
            val f = FloatArray(DkSpeechRules.READ)
            var seed = 7
            while (live(g)) {
                val n = mic.read(buf, 0, buf.size)
                if (n < 0) { l.error(DkSpeechRules.NO_MIC); break }
                if (n == 0) continue
                var s = 0.0
                for (i in 0 until n) { val v = buf[i].toFloat(); s += v * v; f[i] = v / 32768f }
                l.level((sqrt(s / n) / 6000.0).coerceIn(0.0, 1.0).toFloat())
                if (ignore?.invoke() == true) java.util.Arrays.fill(f, 0, n, 0f)   // DK बोल रहा: उसकी आवाज़ नहीं लिखनी
                DkSpeechRules.dither(f, n, seed++)
                deliver(TinyNative.push(session, f, n), l)
            }
            val s0 = session; session = 0L
            deliver(TinyNative.finish(s0), l)
        } catch (t: Throwable) {
            DKLog.d("DK आवाज़: ${t.javaClass.simpleName} ${t.message?.take(80)}")
            l.error("${DkSpeechRules.NAME} रुक गई (${t.javaClass.simpleName})")
        } finally {
            runCatching { mic?.stop() }; runCatching { mic?.release() }
            if (session != 0L) runCatching { TinyNative.finish(session) }
            if (quiet) QuietMic.off(c)
            jobs.decrementAndGet()
            l.stopped()
        }
    }

    private fun deliver(raw: ByteArray?, l: Listener) {
        val evs = TinyEvents.parse(raw?.toString(Charsets.UTF_8))
        if (evs.isEmpty()) return
        var committed = false
        var lastPartial: String? = null
        var eou = -2f
        for (e in evs) when (e) {
            is TinyEvents.Ev.Commit -> if (e.text.isNotBlank()) { l.commit(e.text); committed = true }
            is TinyEvents.Ev.Partial -> { lastPartial = e.text; l.partial(e.text) }
            is TinyEvents.Ev.Eou -> if (e.p > TinyEvents.EOU_P) eou = e.p
            is TinyEvents.Ev.Replace -> Unit   // tinypar नहीं लगाते
        }
        if (eou > TinyEvents.EOU_P) l.sentenceEnd(eou)
        else if (committed && lastPartial.isNullOrBlank()) l.sentenceEnd(-1f)
    }

    /** मॉडल तैयार (worker पर): नहीं = उतारो; load न हो = फ़ाइल हटाकर एक बार फिर उतारो */
    private fun models(c: Context, lang: DkSpeechLang, l: Listener): Long? {
        var pair = TinyModels.installed(c, lang)
        if (pair == null) {
            if (!NetProbe.online(c)) { l.error(DkSpeechRules.NO_NET); return null }
            pair = TinyModels.ensure(c, lang) { what, d, t -> l.note(DkSpeechRules.progress(what, d, t)) }
            if (pair == null) { l.error(TinyModels.why.ifBlank { DkSpeechRules.NO_NET }); return null }
        }
        if (loaded == pair.model.path && models != 0L) return models
        if (models != 0L) { TinyNative.free(models); models = 0L; loaded = "" }
        l.note("${DkSpeechRules.NAME} तैयार हो रही है…")
        var h = TinyNative.load(pair.model.path, pair.vad.path)
        if (h == 0L) {
            DKLog.d("DK आवाज़: load नहीं (${TinyNative.lastError().take(120)}) - फ़ाइल हटाकर दोबारा")
            TinyModels.drop(pair.model); TinyModels.drop(pair.vad)
            if (!NetProbe.online(c)) { l.error(DkSpeechRules.NO_NET); return null }
            val again = TinyModels.ensure(c, lang) { what, d, t -> l.note(DkSpeechRules.progress(what, d, t)) }
            if (again == null) { l.error(TinyModels.why.ifBlank { DkSpeechRules.BAD_MODEL }); return null }
            h = TinyNative.load(again.model.path, again.vad.path)
            if (h == 0L) { TinyModels.drop(again.model); l.error(DkSpeechRules.BAD_MODEL); return null }
            pair = again
        }
        models = h; loaded = pair.model.path
        return h
    }

    /**
     * रिकॉर्ड की हुई आवाज़ (16 kHz, 16-bit PCM) एक बार में (tinyasr_file, live से ज़्यादा सटीक). बिना माइक वाले रास्ते
     * (DK लाइव का "बिना बीप" कान) के लिए. ब्लॉक करता है; माइक पहले से इसी worker पर चल रहा हो तो [waitMs] के बाद null.
     */
    fun transcribe(c: Context, pcm: ByteArray, lang: DkSpeechLang = DkSpeechPrefs.lang(c), waitMs: Long = 15_000L): Result<String> {
        if (!TinyNative.ok) return Result.failure(IllegalStateException(DkSpeechRules.NO_LIB))
        val app = c.applicationContext
        val fut = worker.submit<Result<String>> {
            var err = ""
            val sink = object : Listener { override fun error(msg: String) { err = msg } }
            val h = models(app, lang, sink) ?: return@submit Result.failure(IllegalStateException(err.ifBlank { DkSpeechRules.NO_NET }))
            val n = pcm.size / 2
            val f = FloatArray(n)
            for (i in 0 until n) f[i] = ((pcm[2 * i].toInt() and 0xFF) or (pcm[2 * i + 1].toInt() shl 8)).toShort() / 32768f
            DkSpeechRules.dither(f, n, 11)
            val raw = TinyNative.file(h, lang.code, f, n)
                ?: return@submit Result.failure(IllegalStateException("${DkSpeechRules.NO_LANG} (${TinyNative.lastError().take(80)})"))
            Result.success(TinyEvents.fileText(raw.toString(Charsets.UTF_8)))
        }
        return try { fut.get(waitMs, TimeUnit.MILLISECONDS) } catch (e: Exception) {
            fut.cancel(false)
            Result.failure(IllegalStateException("${DkSpeechRules.NAME} बहुत धीमी (${e.javaClass.simpleName})"))
        }
    }

    /** Settings: सिर्फ़ मॉडल उतारो (worker पर, माइक नहीं) */
    fun download(c: Context, lang: DkSpeechLang, l: Listener) {
        val app = c.applicationContext
        worker.execute {
            val p = TinyModels.ensure(app, lang) { what, d, t -> l.note(DkSpeechRules.progress(what, d, t)) }
            if (p == null) l.error(TinyModels.why.ifBlank { DkSpeechRules.NO_NET }) else l.ready()
            l.stopped()
        }
    }

    private fun hookScreen(app: Context) {
        if (screenHooked) return
        screenHooked = true
        try {
            androidx.core.content.ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, i: Intent?) { if (running) { DKLog.d("DK आवाज़: स्क्रीन बंद - माइक बंद"); stop() } }
            }, IntentFilter(Intent.ACTION_SCREEN_OFF), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        } catch (e: Exception) { Quiet.note(e) }
    }
}
