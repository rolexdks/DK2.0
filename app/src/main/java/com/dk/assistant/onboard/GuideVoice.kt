package com.dk.assistant.onboard

import android.content.Context
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import com.dk.assistant.DKLog
import com.dk.assistant.backend.BackendConfig
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 29 नवंबर 2026 (मालिक): "स्पीकर टैप करे तो बोलकर बताए - आवाज़ DK के बैकएंड से, एकदम नेचुरल".
 * - आवाज़ = बैकएंड GET /guide/voice?id=… (सर्वर पर Gemini TTS, 30 दिन cache). बिना लॉगिन चलता है (पहला कदम लॉगिन से पहले).
 * - फ़ोन में भी एक बार की फ़ाइल (cacheDir/guide) - दोबारा सुनने पर नेट / सर्वर नहीं.
 * - बैकएंड न मिले (नेट नहीं / build में पता नहीं) = फ़ोन की अपनी आवाज़ (TextToSpeech), ताकि बताना रुके नहीं.
 */
object GuideVoice {
    private val http by lazy {
        com.dk.assistant.NetFix.builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS).build()
    }
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var player: MediaPlayer? = null
    @Volatile private var tts: android.speech.tts.TextToSpeech? = null
    /** हर play का अपना नंबर - पुराना (देर से आया) जवाब नए पेज पर न बजे */
    @Volatile private var turn = 0

    fun url(id: String): String = BackendConfig.url + "/guide/voice?id=" + id + "&v=" + GuideText.V

    fun file(c: Context, id: String): File = File(File(c.cacheDir, "guide"), "v${GuideText.V}_$id.wav")

    /** [onState] true = बोल रहा है, false = रुका / खत्म (main thread पर) */
    fun play(c: Context, id: String, onState: (Boolean) -> Unit) {
        stop()
        val my = ++turn
        val app = c.applicationContext
        onState(true)
        Thread {
            val f = file(app, id)
            val ok = f.length() > 44 || (BackendConfig.url.isNotBlank() && download(id, f))
            main.post {
                if (my != turn) return@post
                if (ok && start(f, my, onState)) return@post
                speakLocal(app, GuideText.ALL[id].orEmpty(), my, onState)
            }
        }.apply { isDaemon = true; name = "dk-guide-voice" }.start()
    }

    private fun download(id: String, f: File): Boolean = try {
        http.newCall(Request.Builder().url(url(id)).get().build()).execute().use { r ->
            val b = r.body?.bytes()
            if (!r.isSuccessful || b == null || b.size <= 44) { DKLog.d("गाइड की आवाज़: सर्वर ${r.code}"); false }
            else {
                f.parentFile?.mkdirs()
                val tmp = File(f.parentFile, f.name + ".tmp")
                tmp.writeBytes(b)
                tmp.renameTo(f) || run { f.writeBytes(b); tmp.delete(); true }
            }
        }
    } catch (e: Exception) { DKLog.caught("GuideVoice.download", e); false }

    private fun finishIfMine(my: Int, onState: (Boolean) -> Unit) {
        if (my != turn) return
        release()
        onState(false)
    }

    private fun start(f: File, my: Int, onState: (Boolean) -> Unit): Boolean = try {
        val mp = MediaPlayer()
        mp.setDataSource(f.absolutePath)
        mp.setOnCompletionListener { finishIfMine(my, onState) }
        mp.setOnErrorListener { _, _, _ -> finishIfMine(my, onState); true }
        mp.prepare(); mp.start()
        player = mp
        true
    } catch (e: Exception) { DKLog.caught("GuideVoice.start", e); f.delete(); false }

    private fun speakLocal(c: Context, text: String, my: Int, onState: (Boolean) -> Unit) {
        if (text.isBlank()) { onState(false); return }
        try {
            var engine: android.speech.tts.TextToSpeech? = null
            engine = android.speech.tts.TextToSpeech(c) { st ->
                val e = engine ?: run { main.post { if (my == turn) onState(false) }; return@TextToSpeech }
                if (st != android.speech.tts.TextToSpeech.SUCCESS || my != turn) { main.post { if (my == turn) onState(false) }; return@TextToSpeech }
                e.language = java.util.Locale("hi", "IN")
                e.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                    override fun onStart(u: String?) = Unit
                    override fun onDone(u: String?) { main.post { if (my == turn) onState(false) } }
                    @Deprecated("Deprecated in Java")
                    override fun onError(u: String?) { main.post { if (my == turn) onState(false) } }
                })
                e.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "dk_guide")
            }
            tts = engine
        } catch (e: Exception) { DKLog.caught("GuideVoice.speakLocal", e); onState(false) }
    }

    private fun release() {
        try { player?.release() } catch (e: Exception) { DKLog.caught("GuideVoice.release", e) }
        player = null
    }

    /** पेज बदला / स्क्रीन बंद = तुरंत चुप */
    fun stop() {
        turn++
        try { player?.stop() } catch (e: Exception) { DKLog.caught("GuideVoice.stop", e) }
        release()
        try { tts?.stop(); tts?.shutdown() } catch (e: Exception) { DKLog.caught("GuideVoice.tts", e) }
        tts = null
    }
}
