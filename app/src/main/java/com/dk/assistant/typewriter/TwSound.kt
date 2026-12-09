package com.dk.assistant.typewriter

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import com.dk.assistant.R
import kotlin.random.Random

/**
 * 9 दिसंबर 2026 (मालिक: "असली पुराने टाइपराइटर की खट-खट"): SoundPool (कम देरी) में छोटी ogg फ़ाइलें (कुल ~45KB):
 * अक्षर = 3 अलग "clack" (बारी-बारी, थोड़ा सुर बदलकर - मशीन जैसा, एक जैसा नहीं), स्पेस = भारी clack,
 * ↵ = "ding + carriage return", ⌫ = हल्का clack. Style: typewriter / soft / none. आवाज़ = Settings का volume.
 * कंपन: Vibrator की ताक़त (0 = बंद) - हल्का "टिक".
 */
class TwSound(private val c: Context) {
    enum class Kind { LETTER, SPACE, ENTER, DELETE }

    private val pool: SoundPool = SoundPool.Builder().setMaxStreams(6)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    private val clacks = IntArray(3)
    private var space = 0
    private var enter = 0
    private var back = 0
    private var soft = 0
    private val vib: Vibrator? = runCatching { c.getSystemService(Vibrator::class.java) }.getOrNull()
    private var last = -1

    var style: String = TwPrefs.STYLE_TYPEWRITER
    var volume: Float = 0.7f
    var enabled = true
    /** 0..1 */
    var vibration: Float = 0.35f

    init {
        runCatching {
            clacks[0] = pool.load(c, R.raw.tw_clack_1, 1)
            clacks[1] = pool.load(c, R.raw.tw_clack_2, 1)
            clacks[2] = pool.load(c, R.raw.tw_clack_3, 1)
            space = pool.load(c, R.raw.tw_space, 1)
            enter = pool.load(c, R.raw.tw_return, 1)
            back = pool.load(c, R.raw.tw_back, 1)
            soft = pool.load(c, R.raw.tw_soft, 1)
        }
    }

    fun load(ctx: Context) {
        enabled = TwPrefs.on(ctx, TwPrefs.SOUND)
        style = TwPrefs.str(ctx, TwPrefs.SOUND_STYLE)
        volume = TwPrefs.int(ctx, TwPrefs.VOLUME) / 100f
        vibration = TwPrefs.int(ctx, TwPrefs.VIBRATION) / 100f
    }

    fun play(k: Kind, force: Boolean = false) {
        if ((!enabled && !force) || style == TwPrefs.STYLE_NONE || volume <= 0f) return
        val v = volume.coerceIn(0f, 1f)
        if (style == TwPrefs.STYLE_SOFT) {
            pool.play(soft, v * 0.8f, v * 0.8f, 1, 0, if (k == Kind.SPACE) 0.85f else 1f + Random.nextFloat() * 0.06f)
            return
        }
        when (k) {
            Kind.LETTER -> {
                var i = Random.nextInt(3)
                if (i == last) i = (i + 1) % 3
                last = i
                pool.play(clacks[i], v, v, 1, 0, 0.96f + Random.nextFloat() * 0.08f)
            }
            Kind.SPACE -> pool.play(space, v, v, 1, 0, 0.98f + Random.nextFloat() * 0.04f)
            Kind.ENTER -> pool.play(enter, v, v, 2, 0, 1f)
            Kind.DELETE -> pool.play(back, v * 0.85f, v * 0.85f, 1, 0, 1f)
        }
    }

    fun haptic() {
        val s = vibration
        val vb = vib ?: return
        if (s <= 0.01f || !vb.hasVibrator()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= 26) vb.vibrate(VibrationEffect.createOneShot(12L + (s * 10).toLong(), (30 + s * 225).toInt().coerceIn(1, 255)))
            else @Suppress("DEPRECATION") vb.vibrate(15L)
        }
    }

    fun release() = runCatching { pool.release() }
}
