package com.dk.assistant

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.dk.assistant.speech.DkSpeech
import com.dk.assistant.speech.DkSpeechPrefs
import com.dk.assistant.speech.DkSpeechRules
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 2 जनवरी 2027 (मालिक: "सब माइक DK आवाज़ (tinyasr) से; पक्के शब्द जोड़ो, अधूरे बदलते रहो, पहले का लिखा मत मिटाओ;
 * Google पर अपने-आप वापस नहीं"): टाइप वाला माइक [DkSpeech] से. बोलते-बोलते शब्द; गलती = [onEnd] में साफ़ संदेश
 * ([DkSpeechRules.RETRY] बुलाने वाला दिखाता है). [onNote] = मॉडल उतरने का % / MB.
 */
class TinyDictation(
    private val ctx: Context,
    private val onText: (String) -> Unit,
    private val onLevel: (Float) -> Unit,
    private val onEnd: (String?) -> Unit,
    private val onNote: ((String) -> Unit)? = null,
) : Dictation {
    private val h = Handler(Looper.getMainLooper())
    @Volatile private var active = false
    @Volatile private var committed = ""
    @Volatile private var seg = ""
    @Volatile private var failed: String? = null
    private var done = CountDownLatch(0)

    override val text: String get() = DictationRules.join(committed, seg)

    private val l = object : DkSpeech.Listener {
        override fun note(t: String) { h.post { if (active) onNote?.invoke(t) } }
        override fun ready() { h.post { if (active) onNote?.invoke("") } }
        override fun level(v: Float) { h.post { if (active) onLevel(v) } }
        override fun partial(t: String) {
            if (t != seg) { seg = t; push() }
        }
        override fun commit(t: String) { committed = DictationRules.join(committed, t); seg = ""; push() }
        override fun error(msg: String) { failed = msg }
        override fun stopped() {
            done.countDown()
            val why = failed
            h.post {
                onLevel(0f)
                // अपने-आप रुका (गलती) = बताओ; यूज़र ने रोका = stop() पहले ही active=false कर चुका
                if (active) { active = false; onEnd(why) }
            }
        }
    }

    private fun push() { val now = text; h.post { if (active) onText(now) } }

    override fun start() {
        if (active) return
        active = true
        failed = null
        done = CountDownLatch(1)
        DkSpeech.start(ctx, DkSpeechPrefs.lang(ctx), l)
    }

    /** रोको, आख़िरी शब्द आने तक थोड़ा रुको (ज़्यादा से ज़्यादा [DkSpeechRules.STOP_WAIT_MS]) */
    override fun stop(): String {
        val was = active
        active = false
        DkSpeech.stop()
        if (was) try { done.await(DkSpeechRules.STOP_WAIT_MS, TimeUnit.MILLISECONDS) } catch (e: InterruptedException) { Quiet.note(e) }
        onLevel(0f)
        return text
    }

    override fun cancel() { active = false; DkSpeech.stop(); onLevel(0f) }

    companion object {
        /** DK आवाज़ चालू + यह फ़ोन चला सके = यही (Google नहीं) */
        fun usable(c: Context): Boolean = DkSpeech.usable(c)
    }
}
