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
    /**
     * 17 दिसंबर 2026 (मालिक: "साउंड यूनिक नहीं लगता, पुराने ज़माने के टाइपराइटर जैसा नहीं"): जड़ - पुरानी "की" आवाज़ सिर्फ़
     * ~10ms की पतली ऊँची टिक थी (आवाज़ का बीच ~8 kHz, शुरू में 20ms चुप्पी; ⌫ में 80ms चुप्पी = देर से बजती) और हर बार वही.
     * अब हर अक्षर की आवाज़ में तीन हिस्से: उँगली से बटन की भारी "ठक" → typebar की रोलर पर "खट" + धातु की हल्की खनक →
     * कैरिज के एक खाना आगे खिसकने की छोटी "टिक". 4 अलग नमूने, हर बार कोई एक (और थोड़ा अलग सुर) - असली मशीन जैसी.
     */
    private val keyIds = intArrayOf(
        ids.getValue(Kind.KEY),
        pool.load(context, R.raw.typewriter_key_2, 1),
        pool.load(context, R.raw.typewriter_key_3, 1),
        pool.load(context, R.raw.typewriter_key_4, 1),
    )
    private val repeatId = pool.load(context, R.raw.typewriter_backspace_repeat, 1)
    private var lastKey = -1

    fun play(kind: Kind) {
        // फ़ोन साइलेंट / वाइब्रेट पर = कोई आवाज़ नहीं
        if (audio != null && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        val rate = if (kind == Kind.KEY) pitch() else 1f
        val id = if (kind == Kind.KEY) keyIds[nextKey(lastKey).also { lastKey = it }] else ids.getValue(kind)
        pool.play(id, VOLUME, VOLUME, 1, 0, rate)
    }

    /** ⌫ दबाए रखा: हर हटे अक्षर पर छोटी खटक (थोड़ा धीमी, थोड़ा अलग सुर - मशीनगन जैसी एक-सी नहीं) */
    fun playRepeat() {
        if (audio != null && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        pool.play(repeatId, VOLUME * REPEAT_VOLUME, VOLUME * REPEAT_VOLUME, 1, 0, pitch())
    }

    fun release() = pool.release()

    companion object {
        /** 14 दिसंबर 2026 (मालिक: "SoundPool maxStreams >= 8, तेज़ टाइपिंग में आवाज़ें आपस में कटें नहीं"): 6 → 8 */
        const val MAX_STREAMS = 8
        private const val VOLUME = 0.85f
        const val PITCH_MIN = 0.95f
        const val PITCH_MAX = 1.05f
        fun pitch(r: Random = Random.Default) = PITCH_MIN + r.nextFloat() * (PITCH_MAX - PITCH_MIN)
        /** अक्षर की आवाज़ के नमूने */
        const val KEY_VARIANTS = 4
        const val REPEAT_VOLUME = 0.8f
        /** अगला नमूना - पिछले वाला दोबारा नहीं (लगातार दो एक-सी आवाज़ नहीं) */
        fun nextKey(last: Int, r: Random = Random.Default): Int {
            if (last !in 0 until KEY_VARIANTS) return r.nextInt(KEY_VARIANTS)
            val n = r.nextInt(KEY_VARIANTS - 1)
            return if (n >= last) n + 1 else n
        }
    }
}
