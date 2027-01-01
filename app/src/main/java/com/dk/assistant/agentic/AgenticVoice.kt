package com.dk.assistant.agentic

import android.content.Context
import com.dk.assistant.DKLog
import com.dk.assistant.PhoneVoice
import com.dk.assistant.Quiet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * 1 जनवरी 2027 (मालिक: "डीके एजेंटिक मोड चालू होने के बाद डीके लाइव नहीं बोलेगा, उस टाइम फोन का ऑफलाइन टीटीएस / फोन का टीटीएस
 * बोलेगा - ऐप ओपन कर रहा हूँ, ओपन हो गया, टैप कर रहा हूँ, लिख रहा हूँ... बाकी बातें नहीं").
 *
 * जड़: एजेंटिक काम में हर कदम DK लाइव (Gemini) को text में जाता था ([com.dk.assistant.AgentRunner.stepSink]) और वह अपनी
 * मर्ज़ी से बात बढ़ाता था ("और कुछ?", इधर-उधर की बातें). अब एजेंटिक मोड + Live में फ़ोन का काम चले तो:
 *  - DK लाइव की आवाज़ बंद ([muteLive]) - उस काम के जवाब वाली बारी तक (मालिक फिर बोले तो खुलती है),
 *  - हर असली कदम और आख़िरी नतीजा यहीं से फ़ोन की आवाज़ में ([PhoneVoice.say] = पहले ऑफ़लाइन आवाज़, फिर Android TTS),
 *  - फ़ोन की आवाज़ बजते समय Live के mic में खामोशी ([deafNow]) - अपनी ही आवाज़ नया हुक्म न बने.
 * पुरानी लाइन बाद में नहीं बोली जाती: बोलते समय आई नई लाइनों में से सिर्फ़ सबसे नई (CONFLATED).
 */
object AgenticVoice {
    /** true = DK लाइव की आवाज़ नहीं बजेगी (फ़ोन की आवाज़ बोल रही है) */
    @Volatile var muteLive = false
        private set
    @Volatile private var speaking = false
    @Volatile private var quietUntil = 0L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var ch: Channel<String>? = null

    /** एजेंटिक फ़ोन-काम शुरू: Live चुप, आवाज़ फ़ोन की */
    fun begin() { muteLive = true; DKLog.d("एजेंटिक आवाज़: DK लाइव चुप, कदम फ़ोन की आवाज़ में") }

    /** मालिक ने फिर बोला (और कोई काम नहीं चल रहा) = Live की आवाज़ वापस */
    fun release(why: String) {
        if (!muteLive) return
        muteLive = false
        DKLog.d("एजेंटिक आवाज़: DK लाइव की आवाज़ वापस ($why)")
    }

    /** फ़ोन की आवाज़ बज रही है (या अभी-अभी रुकी) = Live के mic में खामोशी भेजो */
    fun deafNow(now: Long = System.currentTimeMillis()): Boolean = speaking || now < quietUntil

    /** एक छोटी कदम-लाइन / नतीजा फ़ोन की आवाज़ में (रुके बिना; बोलते समय आई पुरानी लाइन छूट जाती है) */
    fun say(c: Context, line: String) {
        val t = AgenticCore.spokenLine(line)
        if (t.isBlank()) return
        val app = c.applicationContext
        val q = ch ?: synchronized(this) {
            ch ?: Channel<String>(Channel.CONFLATED).also { nc ->
                ch = nc
                scope.launch {
                    for (s in nc) {
                        speaking = true
                        try { PhoneVoice.say(app, s) } catch (e: Exception) { Quiet.note(e) }
                        finally { speaking = false; quietUntil = System.currentTimeMillis() + TAIL_MS }
                    }
                }
            }
        }
        q.trySend(t)
    }

    /** सब रोको: फ़ोन की आवाज़ भी बंद */
    fun stop() {
        try { ch?.close() } catch (e: Exception) { Quiet.note(e) }
        ch = null
        try { PhoneVoice.stop() } catch (e: Exception) { Quiet.note(e) }
        speaking = false
    }

    /** फ़ोन की आवाज़ रुकने के बाद इतनी देर mic में खामोशी (कमरे की गूँज) */
    const val TAIL_MS = 450L
}
