package com.dk.assistant

import android.content.Context
import com.dk.assistant.speech.DkSpeech
import com.dk.assistant.stt.SherpaStt
import com.dk.assistant.talk.TalkPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Bola hua audio -> text (bina beep wale mode ke liye).
 * 21 नवंबर 2026 (मालिक: "Whisper turbo, Google व Groq Whisper की जगह फ़ोन पर Sherpa-ONNX, बिना इंटरनेट / key"):
 * अब सिर्फ़ फ़ोन पर [SherpaStt] (कोई key / सर्वर नहीं). मॉडल न हो / न चले = [available] false -> बुलाने वाला
 * Android/Google की पहचान पर (पहले जैसा).
 * 2 जनवरी 2027 (मालिक: "Sherpa-ONNX की जगह tinyasr, डिफ़ॉल्ट; Google पर अपने-आप नहीं"): पहले DK आवाज़ ([DkSpeech]).
 * सुनने का तरीका "DK आवाज़ (tinyasr)" ([LISTEN_TINY]) चुना हो तो सिर्फ़ वही - मॉडल न हो तो पहली बार उतारती है.
 */
object Transcriber {
    /** SettingsVoice "सुनना (माइक)" का नया विकल्प - Gemini Live ("auto", डिफ़ॉल्ट) वैसा ही */
    const val LISTEN_TINY = "tinyasr"

    /** सिर्फ़ DK आवाज़ से सुनो (Google / Sherpa-ONNX नहीं) */
    fun tinyOnly(c: Context): Boolean = Prefs.listenEngine(c) == LISTEN_TINY && DkSpeech.usable(c)

    /** अभी कौन लिखेगा: DK आवाज़ (तैयार या सिर्फ़ वही चुनी) */
    fun tiny(c: Context): Boolean = tinyOnly(c) || DkSpeech.usable(c) && DkSpeech.ready(c)

    /** Sherpa-ONNX चुना है, मॉडल उतरा है और यह फ़ोन चला सकता है - या DK आवाज़ */
    fun available(c: Context) = tiny(c) || TalkPrefs.stt(c) == TalkPrefs.STT_SHERPA && SherpaStt.ready(c)

    /** Pichhli baar sunne me galti (null = sab theek / bas chup tha). DK isse bolkar batata hai. */
    @Volatile var lastError: String? = null
        private set
    /** पिछली गलती DK आवाज़ की थी (तब Google पर अपने-आप नहीं) */
    @Volatile var lastWasTiny = false
        private set

    suspend fun transcribe(c: Context, pcm: ByteArray): String? {
        val audioMs = pcm.size * 1000L / (Ear.RATE * 2)
        if (tiny(c)) {
            lastWasTiny = true
            if (audioMs < 250) { lastError = null; return null }
            val r = withContext(Dispatchers.IO) {
                DkSpeech.transcribe(c, pcm, waitMs = com.dk.assistant.stt.SttRouter.timeoutMs(audioMs))
            }
            lastError = r.exceptionOrNull()?.message
            return r.getOrNull()?.trim()?.takeIf { it.isNotBlank() }
        }
        lastWasTiny = false
        val r = SherpaStt.transcribe(c, pcm, com.dk.assistant.stt.SttRouter.timeoutMs(audioMs))
        lastError = when (r) {
            is SherpaStt.Res.Text -> null
            is SherpaStt.Res.Slow -> "${SherpaStt.NAME} बहुत धीमा"
            is SherpaStt.Res.Fail -> r.why.takeIf { it != "आवाज़ बहुत छोटी" }
        }
        return (r as? SherpaStt.Res.Text)?.text?.trim()?.takeIf { it.isNotBlank() }
    }
}
