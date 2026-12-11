package com.dk.assistant.dk2kb

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * 11 दिसंबर 2026 (मालिक: "पुराने सरकारी दफ़्तर के टाइपराइटर जैसी खट, एंटर-स्पेस पर भारी"): आवाज़ कोड से बनती है
 * (APK में कोई ऑडियो फ़ाइल नहीं): पहली बार cache में छोटी WAV लिखी जाती है, फिर SoundPool (कम देरी).
 * खट = धातु की टन (1.8-4 kHz, तेज़ घटती) + छोटा झटका (noise) + नीचे की धप; थोड़ी देर बाद हल्की दूसरी खट (टाइप-बार प्लेटन से टकराकर).
 */
class Dk2Sound(c: Context) {
    enum class Kind { LETTER, SPACE, ENTER, DELETE }

    private val pool: SoundPool = SoundPool.Builder().setMaxStreams(8)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    private val ids = HashMap<String, Int>()
    private var last = -1
    var enabled = true

    init {
        runCatching {
            val dir = File(c.cacheDir, "dk2kb").apply { mkdirs() }
            for (name in NAMES) {
                val f = File(dir, "$name-v$VERSION.wav")
                if (!f.exists() || f.length() < 100) writeWav(f, synth(name))
                ids[name] = pool.load(f.path, 1)
            }
        }
    }

    fun play(k: Kind) {
        if (!enabled) return
        val (name, vol) = when (k) {
            Kind.LETTER -> {
                var i = Random.nextInt(3)
                if (i == last) i = (i + 1) % 3
                last = i
                "clack$i" to 0.9f
            }
            Kind.SPACE -> "space" to 1f
            Kind.ENTER -> "enter" to 1f
            Kind.DELETE -> "back" to 0.75f
        }
        val id = ids[name] ?: return
        runCatching { pool.play(id, vol, vol, 1, 0, 0.97f + Random.nextFloat() * 0.06f) }
    }

    fun release() { runCatching { pool.release() } }

    companion object {
        const val RATE = 22_050
        const val VERSION = 1
        val NAMES = listOf("clack0", "clack1", "clack2", "space", "enter", "back")

        /** PCM 16-bit mono. JVM test इसी से जाँचता है कि आवाज़ छोटी, तेज़ शुरुआत और भारी वाली लंबी है */
        fun synth(name: String): ShortArray {
            val heavy = name == "space" || name == "enter"
            val seed = name.hashCode()
            val rnd = Random(seed)
            val ms = if (heavy) 150 else if (name == "back") 70 else 85
            val n = RATE * ms / 1000
            val out = FloatArray(n)
            val metal = if (heavy) floatArrayOf(1180f, 1730f, 2610f) else floatArrayOf(1850f, 2720f, 4050f)
            val detune = 1f + (rnd.nextFloat() - 0.5f) * 0.06f
            val thudHz = if (heavy) 105f else 170f
            fun strike(at: Int, gain: Float) {
                for (i in at until n) {
                    val t = (i - at).toFloat() / RATE
                    var v = 0f
                    // झटका: 1-2 ms का noise
                    v += (rnd.nextFloat() * 2 - 1) * exp(-t / 0.0011f) * 0.9f
                    // धातु की टन
                    for ((j, f) in metal.withIndex()) v += sin(2 * PI.toFloat() * f * detune * t) * exp(-t / (0.006f + j * 0.002f)) * (0.55f - j * 0.12f)
                    // नीचे की धप (लकड़ी / ढाँचा)
                    v += sin(2 * PI.toFloat() * thudHz * t) * exp(-t / (if (heavy) 0.030f else 0.012f)) * (if (heavy) 0.95f else 0.5f)
                    out[i] += v * gain
                }
            }
            strike(0, 1f)
            strike(RATE * (if (heavy) 14 else 9) / 1000, if (heavy) 0.45f else 0.32f)
            if (name == "enter") strike(RATE * 70 / 1000, 0.35f) // carriage की दूसरी भारी खट
            val peak = out.maxOf { kotlin.math.abs(it) }.coerceAtLeast(1e-6f)
            val g = (if (name == "back") 0.7f else 0.92f) / peak
            // आख़िर में 5ms fade (क्लिक नहीं)
            val fade = RATE * 5 / 1000
            return ShortArray(n) { i ->
                val f = if (i > n - fade) (n - i).toFloat() / fade else 1f
                (out[i] * g * f * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
            }
        }

        fun writeWav(f: File, pcm: ShortArray) {
            RandomAccessFile(f, "rw").use { r ->
                r.setLength(0)
                val data = pcm.size * 2
                fun i32(v: Int) { r.write(v and 0xff); r.write(v shr 8 and 0xff); r.write(v shr 16 and 0xff); r.write(v shr 24 and 0xff) }
                fun i16(v: Int) { r.write(v and 0xff); r.write(v shr 8 and 0xff) }
                r.writeBytes("RIFF"); i32(36 + data); r.writeBytes("WAVE")
                r.writeBytes("fmt "); i32(16); i16(1); i16(1); i32(RATE); i32(RATE * 2); i16(2); i16(16)
                r.writeBytes("data"); i32(data)
                val b = ByteArray(data)
                pcm.forEachIndexed { i, s -> b[i * 2] = (s.toInt() and 0xff).toByte(); b[i * 2 + 1] = (s.toInt() shr 8 and 0xff).toByte() }
                r.write(b)
            }
        }
    }
}
