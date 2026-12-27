package com.dk.assistant.games

import android.content.Context
import android.speech.tts.TextToSpeech
import com.dk.assistant.Prefs
import com.dk.assistant.Quiet
import java.util.Locale

/**
 * 27 दिसंबर 2026 (मालिक: "DK हर चाल देखे, सोचकर खेले और हिंदी में बोलकर बताए. आवाज़ बंद करने का बटन हो").
 * फ़ोन का अपना TTS (बिना इंटरनेट भी), हिंदी. [on] = Prefs में सहेजा (बटन से बंद/चालू).
 */
class GameVoice(c: Context) {
    companion object {
        const val PREF = "game_voice_on"
        fun on(c: Context) = Prefs.bool(c, PREF, true)
        fun set(c: Context, v: Boolean) = Prefs.edit(c) { putBoolean(PREF, v) }
    }

    private val app = c.applicationContext
    private var ready = false
    private var tts: TextToSpeech? = null

    init {
        tts = try {
            TextToSpeech(app) { st ->
                ready = st == TextToSpeech.SUCCESS
                if (ready) try { tts?.language = Locale("hi", "IN") } catch (e: Exception) { Quiet.note(e) }
            }
        } catch (e: Exception) { Quiet.note(e); null }
    }

    fun say(text: String) {
        if (!on(app) || !ready || text.isBlank()) return
        try { tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "dk_game") } catch (e: Exception) { Quiet.note(e) }
    }

    fun stop() { try { tts?.stop() } catch (e: Exception) { Quiet.note(e) } }

    fun shutdown() { try { tts?.stop(); tts?.shutdown() } catch (e: Exception) { Quiet.note(e) }; tts = null }
}
