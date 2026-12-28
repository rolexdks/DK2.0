package com.dk.assistant.games

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.dk.assistant.Quiet
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * 27 दिसंबर 2026 (मालिक: "पासा लुढ़कने की आवाज़; साँप पर उतरने और सीढ़ी चढ़ने की आवाज़; जीत पर जश्न का संगीत").
 * कोई audio फ़ाइल नहीं (APK हल्का) - आवाज़ें यहीं बनती हैं (PCM 16-bit mono), [AudioTrack] से खेल की आवाज़ में.
 */
object GameSfx {
    private const val RATE = 22_050
    enum class Kind { ROLL, STEP, LADDER, SNAKE, CAPTURE, HOME, WIN }

    private val cache = HashMap<Kind, ShortArray>()
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()

    fun play(k: Kind) {
        worker.execute {
            try {
                val pcm = synchronized(cache) { cache.getOrPut(k) { make(k) } }
                val t = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2).build()
                t.write(pcm, 0, pcm.size); t.play()
                Thread.sleep(pcm.size * 1000L / RATE + 80)
                t.release()
            } catch (e: Exception) { Quiet.note(e) }
        }
    }

    /** Pure: आवाज़ के नमूने (JUnit से लंबाई / हद जाँची) */
    internal fun make(k: Kind): ShortArray = when (k) {
        Kind.ROLL -> roll()
        Kind.STEP -> tone(listOf(1046.0 to 0.035), 0.35)
        Kind.LADDER -> tone(listOf(523.3 to 0.09, 659.3 to 0.09, 784.0 to 0.09, 1046.5 to 0.18), 0.4)
        Kind.SNAKE -> slide(880.0, 180.0, 0.75)
        Kind.CAPTURE -> tone(listOf(330.0 to 0.08, 196.0 to 0.16), 0.5)
        Kind.HOME -> tone(listOf(784.0 to 0.08, 1046.5 to 0.08, 1318.5 to 0.2), 0.4)
        Kind.WIN -> fanfare()
    }

    const val ROLL_SEC = 1.0

    private fun buf(sec: Double) = DoubleArray((RATE * sec).toInt())

    private fun out(d: DoubleArray, gain: Double): ShortArray {
        val peak = d.maxOf { kotlin.math.abs(it) }.coerceAtLeast(1e-6)
        return ShortArray(d.size) { (d[it] / peak * gain * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort() }
    }

    /** लकड़ी के पट पर पासा: कई छोटे खट-खट, बीच का अंतर बढ़ता, आवाज़ घटती */
    private fun roll(): ShortArray {
        val r = Random(7)
        // 28 दिसंबर 2026: पासा ~1 सेकंड घूमता है ([DiceBox.ROLL_MS]) - आवाज़ भी उतनी ही
        val d = buf(ROLL_SEC)
        var t = 0.0; var gap = 0.045; var amp = 1.0
        while (t < ROLL_SEC - 0.08) {
            val st = (t * RATE).toInt()
            val len = (RATE * 0.022).toInt()
            val f = 1800.0 + r.nextDouble() * 1600
            for (i in 0 until len) {
                val idx = st + i; if (idx >= d.size) break
                val e = exp(-i / (RATE * 0.004))
                d[idx] += amp * e * (0.6 * (r.nextDouble() * 2 - 1) + 0.5 * sin(2 * PI * f * i / RATE) + 0.4 * sin(2 * PI * 180 * i / RATE))
            }
            t += gap * (0.7 + r.nextDouble() * 0.6); gap *= 1.15; amp *= 0.88
        }
        return out(d, 0.55)
    }

    private fun tone(notes: List<Pair<Double, Double>>, gain: Double): ShortArray {
        val d = buf(notes.sumOf { it.second } + 0.05)
        var at = 0
        for ((f, sec) in notes) {
            val len = (RATE * sec).toInt()
            for (i in 0 until len) {
                if (at + i >= d.size) break
                val env = minOf(1.0, i / (RATE * 0.004)) * exp(-i / (RATE * sec * 0.45))
                d[at + i] += env * (sin(2 * PI * f * i / RATE) + 0.3 * sin(4 * PI * f * i / RATE))
            }
            at += len
        }
        return out(d, gain)
    }

    /** साँप: ऊपर से नीचे फिसलती सीटी + हल्की फुफकार */
    private fun slide(f0: Double, f1: Double, sec: Double): ShortArray {
        val r = Random(3)
        val d = buf(sec)
        var ph = 0.0
        for (i in d.indices) {
            val x = i.toDouble() / d.size
            val f = f0 * Math.pow(f1 / f0, x)
            ph += 2 * PI * f / RATE
            val env = minOf(1.0, i / (RATE * 0.01)) * (1 - x)
            d[i] = env * (sin(ph) * (0.8 + 0.2 * sin(2 * PI * 9 * i / RATE)) + 0.18 * (r.nextDouble() * 2 - 1))
        }
        return out(d, 0.45)
    }

    /** जीत: छोटी धुन (C-E-G-C ... ) + ऊपर हल्के पटाखों की चटक */
    private fun fanfare(): ShortArray {
        val notes = listOf(523.3 to 0.14, 659.3 to 0.14, 784.0 to 0.14, 1046.5 to 0.3, 784.0 to 0.14, 1046.5 to 0.5,
            880.0 to 0.14, 987.8 to 0.14, 1046.5 to 0.7)
        val d = buf(notes.sumOf { it.second } + 0.4)
        var at = 0
        for ((f, sec) in notes) {
            val len = (RATE * sec).toInt()
            for (i in 0 until (len * 1.4).toInt()) {
                if (at + i >= d.size) break
                val env = minOf(1.0, i / (RATE * 0.006)) * exp(-i / (RATE * sec * 0.7))
                d[at + i] += env * (sin(2 * PI * f * i / RATE) + 0.45 * sin(2 * PI * f * 1.5 * i / RATE) + 0.25 * sin(4 * PI * f * i / RATE))
            }
            at += len
        }
        val r = Random(5)
        repeat(10) {
            val st = r.nextInt(d.size - RATE / 10)
            for (i in 0 until RATE / 12) d[st + i] += 0.5 * exp(-i / (RATE * 0.012)) * (r.nextDouble() * 2 - 1)
        }
        return out(d, 0.6)
    }
}
