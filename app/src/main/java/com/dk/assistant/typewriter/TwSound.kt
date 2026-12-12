package com.dk.assistant.typewriter

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.view.View
import com.dk.assistant.R
import kotlin.random.Random

/**
 * 9 दिसंबर 2026 (मालिक: "असली पुराने टाइपराइटर की खट-खट"): SoundPool (कम देरी) में छोटी ogg फ़ाइलें (कुल ~45KB):
 * अक्षर = 3 अलग "clack" (बारी-बारी, थोड़ा सुर बदलकर - मशीन जैसा, एक जैसा नहीं), स्पेस = भारी clack,
 * ↵ = "ding + carriage return", ⌫ = हल्का clack. Style: typewriter / soft / none. आवाज़ = Settings का volume.
 * कंपन: [TwHaptic] (9 दिसंबर 2026: पुराना सिर्फ़-Vibrator वाला रास्ता कई फ़ोनों पर चुप रहता था - कारण वहीं लिखे हैं).
 */
class TwSound(private val c: Context) {
    enum class Kind { LETTER, SPACE, ENTER, DELETE, DING }

    private val pool: SoundPool = SoundPool.Builder().setMaxStreams(6)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    private val clacks = IntArray(3)
    private var space = 0
    private var enter = 0
    private var back = 0
    private var soft = 0
    private var ding = 0
    val haptics = TwHaptic(c)
    private var last = -1

    var style: String = TwPrefs.STYLE_TYPEWRITER
    var volume: Float = 0.7f
    var enabled = true

    init {
        runCatching {
            clacks[0] = pool.load(c, R.raw.tw_clack_1, 1)
            clacks[1] = pool.load(c, R.raw.tw_clack_2, 1)
            clacks[2] = pool.load(c, R.raw.tw_clack_3, 1)
            space = pool.load(c, R.raw.tw_space, 1)
            enter = pool.load(c, R.raw.tw_return, 1)
            back = pool.load(c, R.raw.tw_back, 1)
            soft = pool.load(c, R.raw.tw_soft, 1)
            ding = pool.load(c, R.raw.tw_ding, 1)  // 9 दिसंबर 2026: नई क्लिपबोर्ड / स्क्रीनशॉट चिप की छोटी "टन"
        }
    }

    fun load(ctx: Context) {
        enabled = TwPrefs.on(ctx, TwPrefs.SOUND)
        style = TwPrefs.str(ctx, TwPrefs.SOUND_STYLE)
        volume = TwPrefs.int(ctx, TwPrefs.VOLUME) / 100f
        haptics.load(ctx)
    }

    fun play(k: Kind, force: Boolean = false) {
        if ((!enabled && !force) || style == TwPrefs.STYLE_NONE || volume <= 0f) return
        val v = volume.coerceIn(0f, 1f)
        if (k == Kind.DING) { pool.play(ding, v * 0.6f, v * 0.6f, 1, 0, 1f); return }
        if (style == TwPrefs.STYLE_SOFT) {
            pool.play(soft, v * 0.8f, v * 0.8f, 1, 0, if (k == Kind.SPACE) 0.85f else 1f + Random.nextFloat() * 0.06f)
            return
        }
        when (k) {
            Kind.LETTER -> {
                var i = Random.nextInt(3)
                if (i == last) i = (i + 1) % 3
                last = i
                pool.play(clacks[i], v, v, 1, 0, 0.95f + Random.nextFloat() * 0.10f) // spec: 0.95..1.05
            }
            Kind.SPACE -> pool.play(space, v, v, 1, 0, 0.98f + Random.nextFloat() * 0.04f)
            Kind.ENTER -> pool.play(enter, v, v, 2, 0, 1f)
            Kind.DELETE -> pool.play(back, v * 0.85f, v * 0.85f, 1, 0, 1f)
            Kind.DING -> Unit
        }
    }

    /** हर दबाने पर छोटा तेज़ झटका. [v] = कीबोर्ड का view (सिस्टम वाला haptic रास्ता) */
    fun haptic(v: View? = null) = haptics.tap(v)

    fun release() = runCatching { pool.release() }
}
