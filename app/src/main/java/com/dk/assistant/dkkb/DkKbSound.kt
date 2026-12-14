package com.dk.assistant.dkkb

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import com.dk.assistant.R
import kotlin.random.Random

/**
 * 12 दिसंबर 2026: असली टाइपराइटर (Hermes Precisa 305) की रिकॉर्डिंग - BigSoundBank, Joseph Sardin, CC0.
 * SoundPool = तुरंत, बिना देर. अक्षरों पर हर बार थोड़ा अलग सुर (0.95–1.05) ताकि मशीन जैसी एक-सी आवाज़ न लगे.
 */
class DkKbSound(context: Context) {
    enum class Kind { KEY, SPACE, BACKSPACE, RETURN }

    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val pool = SoundPool.Builder()
        .setMaxStreams(MAX_STREAMS)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        ).build()
    private val ids = mapOf(
        Kind.KEY to pool.load(context, R.raw.typewriter_key, 1),
        Kind.SPACE to pool.load(context, R.raw.typewriter_space, 1),
        Kind.BACKSPACE to pool.load(context, R.raw.typewriter_backspace, 1),
        Kind.RETURN to pool.load(context, R.raw.typewriter_return_bell, 1),
    )

    fun play(kind: Kind) {
        // फ़ोन साइलेंट / वाइब्रेट पर = कोई आवाज़ नहीं
        if (audio != null && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        val rate = if (kind == Kind.KEY) pitch() else 1f
        pool.play(ids.getValue(kind), VOLUME, VOLUME, 1, 0, rate)
    }

    fun release() = pool.release()

    companion object {
        /** 14 दिसंबर 2026 (मालिक: "SoundPool maxStreams >= 8, तेज़ टाइपिंग में आवाज़ें आपस में कटें नहीं"): 6 → 8 */
        const val MAX_STREAMS = 8
        private const val VOLUME = 0.85f
        const val PITCH_MIN = 0.95f
        const val PITCH_MAX = 1.05f
        fun pitch(r: Random = Random.Default) = PITCH_MIN + r.nextFloat() * (PITCH_MAX - PITCH_MIN)
    }
}
