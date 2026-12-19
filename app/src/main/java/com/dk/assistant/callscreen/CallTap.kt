package com.dk.assistant.callscreen

import android.content.Context
import android.os.Build
import com.dk.assistant.DKLog
import com.dk.assistant.Quiet
import com.dk.assistant.SecureGrant
import com.dk.assistant.SecureGrantRules
import com.dk.assistant.Speaker
import com.dk.assistant.stt.SherpaStt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * 20 दिसंबर 2026 (मालिक: "DK की आवाज़ सीधे कॉलर के फ़ोन में, मेरे स्पीकर पर नहीं"): कॉल का सीधा रास्ता (Shizuku + [CallTapMain]).
 * जड़ और तरीका [CallTapCore] में.
 */
object CallTap {
    private const val PREFS = "dk_call_screen"
    private const val K_HW = "tap_hw"          // 1 = फ़ोन रास्ता देता है, 0 = नहीं, नहीं लिखा = जाँचा नहीं
    private const val K_PROBE = "tap_probe"
    const val K_SPEAKER = "speaker_mode"       // पुराना स्पीकर वाला तरीका (सीधा रास्ता न हो तब) - शुरू में बंद

    private fun sp(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun shz(c: Context): CallTapCore.SecureShz = when (try { SecureGrant.state(c) } catch (_: Throwable) { SecureGrantRules.Shz.NOT_INSTALLED }) {
        SecureGrantRules.Shz.NOT_INSTALLED -> CallTapCore.SecureShz.NOT_INSTALLED
        SecureGrantRules.Shz.NOT_RUNNING -> CallTapCore.SecureShz.NOT_RUNNING
        SecureGrantRules.Shz.OLD -> CallTapCore.SecureShz.OLD
        SecureGrantRules.Shz.NO_PERMISSION -> CallTapCore.SecureShz.NO_PERMISSION
        SecureGrantRules.Shz.READY -> CallTapCore.SecureShz.READY
    }

    private fun hw(c: Context): Boolean? = sp(c).getInt(K_HW, -1).let { if (it < 0) null else it == 1 }

    fun ready(c: Context): CallTapCore.Ready =
        CallTapCore.ready(Build.VERSION.SDK_INT, shz(c), hw(c), try { SherpaStt.ready(c) } catch (_: Throwable) { false })

    fun lastProbe(c: Context): String = sp(c).getString(K_PROBE, "").orEmpty()

    /** पुराना स्पीकर वाला तरीका चुना है? (शुरू में बंद - वह ज़्यादातर फ़ोन पर कॉलर तक आवाज़ नहीं पहुँचाता) */
    fun speakerMode(c: Context): Boolean = sp(c).getBoolean(K_SPEAKER, false)
    fun setSpeakerMode(c: Context, on: Boolean) = sp(c).edit().putBoolean(K_SPEAKER, on).apply()

    /** DK कॉल उठाए? सीधा रास्ता तैयार, या मालिक ने स्पीकर वाला तरीका चुना */
    fun canScreen(c: Context): Boolean = ready(c) == CallTapCore.Ready.READY || speakerMode(c)

    private fun newProcess(cmd: String): Process {
        val m = Shizuku::class.java.getDeclaredMethod("newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
        m.isAccessible = true
        return m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
    }

    /** फ़ोन जाँचो (कॉल की ज़रूरत नहीं): रास्ता है? background thread पर बुलाएँ. लौटता है = मालिक के लिए पंक्ति */
    fun probe(c: Context): String {
        if (Build.VERSION.SDK_INT < CallTapCore.MIN_SDK) return CallTapCore.hint(CallTapCore.Ready.OLD_ANDROID)
        val s = shz(c)
        if (s != CallTapCore.SecureShz.READY) return CallTapCore.hint(CallTapCore.ready(Build.VERSION.SDK_INT, s, null, true))
        val out = StringBuilder()
        val err = StringBuilder()
        try {
            val p = newProcess(CallTapCore.command(c.applicationInfo.sourceDir, "probe"))
            val t1 = Thread { try { out.append(p.inputStream.bufferedReader().readText()) } catch (e: Exception) { Quiet.note(e) } }.apply { isDaemon = true; start() }
            val t2 = Thread { try { err.append(p.errorStream.bufferedReader().readText()) } catch (e: Exception) { Quiet.note(e) } }.apply { isDaemon = true; start() }
            if (!p.waitFor(10, TimeUnit.SECONDS)) p.destroy()
            t1.join(1000); t2.join(1000)
        } catch (e: Throwable) { err.append(e.message ?: e.javaClass.simpleName) }
        val can = CallTapCore.parseProbe(out.toString())
        DKLog.d("कॉल-ब्रिज जाँच: ${out.toString().replace('\n', ' ').take(120)} ${err.toString().replace('\n', ' ').take(160)}")
        val e = sp(c).edit()
        if (can != null) e.putInt(K_HW, if (can) 1 else 0)
        val txt = when (can) {
            true -> "जाँच पूरी: यह फ़ोन कॉल में सीधे आवाज़ का रास्ता देता है।"
            false -> CallTapCore.hint(CallTapCore.Ready.HW_NO)
            null -> "जाँच नहीं हो पाई: " + err.toString().lines().firstOrNull { it.isNotBlank() }.orEmpty().take(140)
        }
        e.putString(K_PROBE, txt).apply()
        return txt
    }

    /** कॉल उठ चुकी है: सीधा रास्ता खोलो. null = नहीं खुला (कारण log में) */
    suspend fun start(c: Context): Session? = withContext(Dispatchers.IO) {
        if (ready(c) != CallTapCore.Ready.READY) return@withContext null
        val p = try { newProcess(CallTapCore.command(c.applicationInfo.sourceDir, "tap")) } catch (e: Throwable) {
            DKLog.d("कॉल-ब्रिज: Shizuku से नहीं चला - ${e.message}"); return@withContext null
        }
        val s = Session(c.applicationContext, p)
        if (s.waitOk(CallTapCore.START_WAIT_MS)) s else { DKLog.d("कॉल-ब्रिज: नहीं खुला - ${s.error ?: "जवाब नहीं"}"); s.close(); null }
    }

    // ------------------------------------------------------------ DK की आवाज़ -> कॉल वाली PCM (फ़ोन पर बजती नहीं)

    /** फ़ोन पर चलने वाली DK की आवाज़ (Supertonic) - बिना इंटरनेट */
    private fun offlinePcm(c: Context, text: String): ByteArray? = try {
        if (!com.dk.assistant.voice.st3.OfflineVoice.ready(c)) null else {
            val clean = com.dk.assistant.voice.st3.St3Text.onlyTags(com.dk.assistant.voice.st3.St3Numbers.speak(
                com.dk.assistant.voice.engine.HinglishText.toSpeakable(com.dk.assistant.voice.engine.ExprTags.toSt3(text))))
            if (clean.isBlank()) null else {
                val o = ByteArrayOutputStream()
                com.dk.assistant.voice.st3.St3Engine.synthBlocking(c, clean, com.dk.assistant.voice.st3.St3Store.talkVoice(c)) { w ->
                    o.write(com.dk.assistant.voice.st3.St3Synth.pcm16(com.dk.assistant.voice.st3.St3Synth.to24k(com.dk.assistant.voice.st3.St3Loud.speech(w))))
                }
                o.toByteArray().takeIf { it.size > 200 }
            }
        }
    } catch (e: Throwable) { DKLog.d("कॉल: ऑफ़लाइन आवाज़ नहीं बनी - ${e.message?.take(80)}"); null }

    /** एक छोटा वाक्य: सहेजी Gemini आवाज़ (तुरंत) -> फ़ोन वाली ऑफ़लाइन आवाज़ -> नई Gemini आवाज़ */
    suspend fun pcm(c: Context, speaker: Speaker, part: String): ByteArray? {
        speaker.callWav(part, allowNet = false)?.let { return CallTapCore.toCall(it) }
        withContext(Dispatchers.Default) { offlinePcm(c, part) }?.let { return it }
        return speaker.callWav(part, allowNet = true)?.let { CallTapCore.toCall(it) }
    }

    /** ये बातें पहले से बनाकर रखो (घंटी बजते ही) - उठाते ही DK तुरंत बोले */
    suspend fun warm(speaker: Speaker, lines: List<String>) {
        for (l in lines) for (p in CallTapCore.parts(l)) try { speaker.callWav(p, allowNet = true) } catch (e: Exception) { Quiet.note(e) }
    }

    // ------------------------------------------------------------ एक कॉल का रास्ता

    class Session internal constructor(private val c: Context, private val p: Process) {
        @Volatile var error: String? = null
            private set
        @Volatile private var ok = false
        @Volatile var alive = true
            private set
        @Volatile private var speaking = false
        private val up: OutputStream = p.outputStream
        private val frames = LinkedBlockingQueue<ByteArray>(1500)
        private val heard = Channel<String>(Channel.UNLIMITED)

        init {
            Thread({
                try {
                    p.errorStream.bufferedReader().forEachLine { l ->
                        when {
                            l.startsWith("OK") -> ok = true
                            l.startsWith("ERR") -> error = l.removePrefix("ERR").trim()
                        }
                        DKLog.d("कॉल-ब्रिज: ${l.take(140)}")
                    }
                } catch (e: Exception) { Quiet.note(e) }
                alive = false
            }, "dk-tap-err").apply { isDaemon = true; start() }
            Thread({
                val buf = ByteArray(CallTapCore.DOWN_FRAME_BYTES)
                try {
                    val inp = p.inputStream
                    while (true) {
                        val n = inp.read(buf)
                        if (n < 0) break
                        if (n > 0 && !frames.offer(buf.copyOf(n))) { frames.poll(); frames.offer(buf.copyOf(n)) }
                    }
                } catch (e: Exception) { Quiet.note(e) }
                alive = false
            }, "dk-tap-down").apply { isDaemon = true; start() }
            Thread({ listen() }, "dk-tap-stt").apply { isDaemon = true; start() }
        }

        internal suspend fun waitOk(ms: Long): Boolean = withTimeoutOrNull(ms) {
            while (!ok && alive && error == null) delay(50)
            ok
        } == true

        /** कॉलर की आवाज़ -> text (फ़ोन पर ही, Sherpa-ONNX). DK बोल रहा हो तब नहीं (अपनी बात न सुने) */
        private fun listen() {
            val s = SherpaStt.Stream.open(c)
            if (s == null) { DKLog.d("कॉल-ब्रिज: ${SherpaStt.NAME} नहीं खुला - कॉलर की बात नहीं समझ पाऊँगा"); return }
            try {
                while (alive) {
                    val f = frames.poll(200, TimeUnit.MILLISECONDS) ?: continue
                    if (speaking) { s.reset(); continue }
                    s.feed(CallTapCore.floats(f))
                    if (s.endpoint()) {
                        val t = s.text().trim()
                        if (t.isNotBlank()) { DKLog.d("कॉल: कॉलर ने कहा \"${t.take(60)}\""); heard.trySend(t) }
                        s.reset()
                    }
                }
            } catch (e: Throwable) { DKLog.d("कॉल-ब्रिज सुनना: ${e.javaClass.simpleName} ${e.message?.take(60)}") }
            finally { s.close() }
        }

        /** DK की बात सीधे कॉल में (फ़ोन पर नहीं बजती). बोलना पूरा होने तक रुकता है */
        suspend fun say(speaker: Speaker, text: String) {
            if (!alive || text.isBlank()) return
            speaking = true
            try {
                for (part in CallTapCore.parts(text)) {
                    if (!alive) break
                    val pcm = CallTap.pcm(c, speaker, part)
                    if (pcm == null) { DKLog.d("कॉल: \"${part.take(30)}\" की आवाज़ नहीं बनी (इंटरनेट / key / ऑफ़लाइन आवाज़ नहीं)"); continue }
                    val t0 = System.currentTimeMillis()
                    withContext(Dispatchers.IO) { try { up.write(pcm); up.flush() } catch (e: Exception) { Quiet.note(e); alive = false } }
                    val left = CallTapCore.playMs(pcm.size) - (System.currentTimeMillis() - t0)
                    if (left > 0) delay(left)
                    delay(150)
                }
                delay(250)
            } finally {
                frames.clear(); speaking = false
            }
        }

        /** कॉलर की अगली बात ([ms] तक). null = कुछ नहीं कहा */
        suspend fun hear(ms: Long): String? = withTimeoutOrNull(ms) { heard.receiveCatching().getOrNull() }?.let { CallScreenCore.clean(it) }?.takeIf { it.isNotBlank() }

        /** रास्ता बंद: फ़ोन की आवाज़ वापस (कॉल चालू हो तो मालिक के कान पर) */
        fun close() {
            if (!alive && !p.isAliveSafe()) return
            try { up.close() } catch (e: Exception) { Quiet.note(e) }
            try { if (!p.waitFor(2, TimeUnit.SECONDS)) p.destroy() } catch (e: Exception) { Quiet.note(e) }
            alive = false
            heard.close()
        }

        private fun Process.isAliveSafe(): Boolean = try { isAlive } catch (_: Throwable) { false }
    }
}
