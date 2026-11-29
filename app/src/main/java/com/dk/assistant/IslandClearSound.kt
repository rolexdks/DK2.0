package com.dk.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer

/**
 * 29 नवंबर 2026 (मालिक): island में "सब साफ़ करें" (✕) दबाते ही "जैसे सब मिटाते हैं" वैसी अलग आवाज़ -
 * [R.raw.dk_clear] = हवा जैसा "श्श्शूऊ" झोंका + आख़िर में हल्की "टिंक" (DK की अपनी बनाई, tools/sounds/clear_sound.py).
 * notification / सिस्टम आवाज़ों वाली धारा (USAGE_ASSISTANCE_SONIFICATION) पर - फ़ोन silent हो तो Android इसे भी चुप रखता है.
 */
object IslandClearSound {
    fun play(c: Context) {
        try {
            val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            val mp = MediaPlayer.create(c.applicationContext, R.raw.dk_clear, attrs, 0) ?: return
            mp.setOnCompletionListener { it.release() }
            mp.setOnErrorListener { p, _, _ -> p.release(); true }
            mp.start()
        } catch (e: Exception) { DKLog.caught("IslandClearSound.play", e) }
    }
}
