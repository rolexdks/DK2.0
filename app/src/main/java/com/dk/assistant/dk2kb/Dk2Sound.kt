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
 * 11-12 दिसंबर 2026 (मालिक: "पुराने सरकारी दफ़्तर के टाइपराइटर जैसी खट, एंटर-स्पेस पर भारी, एंटर पर घंटी"): आवाज़ कोड से बनती है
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
        const val VERSION = 2
        val NAMES = listOf("clack0", "clack1", "clack2", "space", "enter", "back")

        /** 2-pole band-pass (biquad, RBJ) - noise से धातु / लकड़ी का रंग */
        private class Band(f: Float, q: Float) {
            private val w = 2 * PI.toFloat() * f / RATE
            private val al = sin(w) / (2 * q)
            private val a0 = 1 + al
            private val b0 = al / a0
            private val b2 = -al / a0
            private val a1 = -2 * kotlin.math.cos(w) / a0
            private val a2 = (1 - al) / a0
            private var x1 = 0f; private var x2 = 0f; private var y1 = 0f; private var y2 = 0f
            fun run(x: Float): Float {
                val y = b0 * x + b2 * x2 - a1 * y1 - a2 * y2
                x2 = x1; x1 = x; y2 = y1; y1 = y
                return y
            }
        }

        /**
         * PCM 16-bit mono. 12 दिसंबर 2026 (मालिक: "पुराने सरकारी दफ़्तर वाले बड़े टाइपराइटर जैसी आवाज़, जिससे इस्तीफ़ा / नौकरी के कागज़ टाइप होते थे"):
         * अक्षर = टाइप-बार का प्लेटन (रबर रोलर) पर तीखा "खट" (2-5 kHz चटक) + लोहे के ढाँचे की छोटी गूँज + ~28ms बाद carriage की "टिक" (escapement);
         * स्पेस = भारी "धप" + टिक; एंटर = carriage वापसी की "ज़र्र्र्" (ratchet की लगातार टिक) + घंटी "टिंग"; ⌫ = हल्का खट.
         * JVM test इसी से जाँचता है कि आवाज़ छोटी, तेज़ शुरुआत और भारी वाली ज़्यादा भारी है.
         */
        fun synth(name: String): ShortArray {
            val rnd = Random(name.hashCode())
            val ms = when (name) { "enter" -> 720; "space" -> 200; "back" -> 90; else -> 120 }
            val n = RATE * ms / 1000
            val out = FloatArray(n)
            val tone = 1f + (rnd.nextFloat() - 0.5f) * 0.08f
            fun noise() = rnd.nextFloat() * 2 - 1

            /** एक टक्कर: [at] ms पर, [bright] = चटक (Hz), [body] = ढाँचे की गूँज (Hz), [gain] */
            fun hit(atMs: Float, bright: Float, body: Float, gain: Float, decay: Float, thud: Float) {
                val at = (RATE * atMs / 1000).toInt()
                val bp = Band(bright * tone, 1.4f)
                val bp2 = Band(bright * 1.9f * tone, 2.2f)
                val bb = Band(body * tone, 5f)
                for (i in at until n) {
                    val t = (i - at).toFloat() / RATE
                    val nz = noise()
                    var v = bp.run(nz) * exp(-t / (decay * 0.0045f)) * 1.6f
                    v += bp2.run(nz) * exp(-t / (decay * 0.0025f)) * 1.0f
                    v += bb.run(nz) * exp(-t / (decay * 0.012f)) * 2.2f
                    // रबर प्लेटन / मेज़ की धप
                    v += sin(2 * PI.toFloat() * (thud * (1f + 0.6f * exp(-t / 0.008f))) * t) * exp(-t / (0.010f + thud / 9000f)) * (thud / 260f)
                    out[i] += v * gain
                }
            }

            when (name) {
                "space" -> {
                    hit(0f, 1500f, 240f, 0.85f, 2.4f, 95f)
                    hit(6f, 900f, 180f, 0.6f, 2.8f, 70f)
                    hit(18f, 1100f, 150f, 0.45f, 2.6f, 60f) // लंबी पट्टी का दूसरा सिरा
                    hit(0f, 500f, 110f, 1.6f, 6f, 80f) // भारी लकड़ी-लोहे की गूँज
                    hit(10f, 700f, 130f, 0.8f, 5f, 70f)
                    hit(40f, 3800f, 900f, 0.35f, 0.6f, 0f)
                }
                "enter" -> {
                    hit(0f, 1800f, 260f, 0.9f, 1.2f, 110f)
                    // carriage वापसी: ratchet की तेज़ टिक-टिक (धीरे-धीरे तेज़ फिर रुकी)
                    var at = 40f
                    var gap = 11f
                    var k = 0
                    while (at < 360f) {
                        hit(at, 3300f + rnd.nextFloat() * 500f, 700f, 0.30f + 0.08f * rnd.nextFloat(), 0.45f, 0f)
                        at += gap; gap = (gap * 0.97f).coerceAtLeast(7f); k++
                    }
                    hit(at + 4f, 1200f, 220f, 0.9f, 1.4f, 90f) // किनारे पर ठक
                    // घंटी: 2.1 kHz + ऊपरी स्वर, लंबी गूँज
                    val b0 = (RATE * (at + 10f) / 1000).toInt()
                    for (i in b0 until n) {
                        val t = (i - b0).toFloat() / RATE
                        val e = exp(-t / 0.16f)
                        out[i] += (sin(2 * PI.toFloat() * 2093f * t) * 0.55f + sin(2 * PI.toFloat() * 5320f * t) * 0.22f * exp(-t / 0.05f) +
                            sin(2 * PI.toFloat() * 3140f * t) * 0.15f) * e * 0.9f
                    }
                }
                "back" -> {
                    hit(0f, 2400f, 420f, 0.7f, 0.8f, 150f)
                    hit(22f, 3600f, 800f, 0.25f, 0.5f, 0f)
                }
                else -> {
                    // अक्षर: तीन थोड़े अलग रंग (बारी-बारी), ताकि मशीन जैसी लगे, रिकॉर्डिंग जैसी दोहराव नहीं
                    val v = name.last().digitToIntOrNull() ?: 0
                    hit(0f, 2600f + v * 380f, 330f + v * 40f, 1f, 0.7f, 0f)
                    hit(1f, 1400f, 190f + v * 20f, 0.45f, 0.8f, 0f) // रबर प्लेटन की दबी धप
                    hit(3f, 4200f + v * 200f, 650f, 0.35f, 0.5f, 0f) // बार का दोबारा हल्का उछलना
                    hit(28f + v * 3f, 3900f, 950f, 0.28f, 0.45f, 0f) // escapement की टिक
                }
            }
            val peak = out.maxOf { kotlin.math.abs(it) }.coerceAtLeast(1e-6f)
            val g = (if (name == "back") 0.72f else 0.95f) / peak
            // आख़िर में 6ms fade (क्लिक नहीं)
            val fade = RATE * 6 / 1000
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
