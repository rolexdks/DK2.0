package com.dk.assistant

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * 12 दिसंबर 2026 (मालिक, चार किरदार): बदलते समय छोटी आवाज़ - ULTRON = सायरन, VENOM = गुर्राहट, JARVIS = घंटी, DK = बूट.
 * कोई भारी audio फ़ाइल APK में नहीं (APK छोटा रहे) - आवाज़ code से बनती है ([samples] pure, JVM test), [play] Android AudioTrack.
 * Settings → आवाज़ → JARVIS कार्ड → "किरदार बदलने की आवाज़" से बंद.
 */
object PersonaSfx {
    const val RATE = 22050

    /** PCM16 mono, ~0.6-0.9 सेकंड, धीमा शुरू-अंत (क्लिक नहीं) */
    fun samples(p: PersonaType, rate: Int = RATE): ShortArray {
        val sec = when (p) { PersonaType.ULTRON -> 0.9; PersonaType.VENOM -> 0.8; PersonaType.JARVIS -> 0.7; PersonaType.DK -> 0.6; PersonaType.FRIDAY -> 0.55 }
        val n = (rate * sec).toInt()
        val out = ShortArray(n)
        var phase = 0.0
        var seed = 7L
        for (i in 0 until n) {
            val t = i.toDouble() / rate
            val x = i.toDouble() / n
            val env = minOf(1.0, x * 20) * minOf(1.0, (1 - x) * 8)
            val v = when (p) {
                // ऊपर-नीचे जाता सायरन (दो बार)
                PersonaType.ULTRON -> { val f = 700 + 350 * sin(2 * PI * 2.2 * t); phase += 2 * PI * f / rate; 0.45 * sin(phase) + 0.15 * sin(phase * 2) }
                // गहरी गुर्राहट: नीची आवाज़ + खुरदुरा शोर
                PersonaType.VENOM -> {
                    phase += 2 * PI * (70 + 20 * sin(2 * PI * 6 * t)) / rate
                    seed = (seed * 1103515245 + 12345) and 0x7fffffff
                    val noise = (seed % 2000) / 1000.0 - 1.0
                    0.5 * sin(phase) * (0.6 + 0.4 * sin(2 * PI * 23 * t)) + 0.12 * noise
                }
                // दो साफ़ घंटी के सुर
                PersonaType.JARVIS -> {
                    val (f, s) = if (t < 0.25) 880.0 to t else 1320.0 to t - 0.25
                    0.45 * sin(2 * PI * f * t) * exp(-s * 6)
                }
                // ऊपर चढ़ता बूट बीप
                PersonaType.DK -> { phase += 2 * PI * (400 + 900 * x) / rate; 0.4 * sin(phase) }
                // 13 दिसंबर 2026: FRIDAY = तीन तेज़ डिजिटल टिक (ऊँचे सुर)
                PersonaType.FRIDAY -> { val f = if ((x * 6).toInt() % 2 == 0) 1500.0 else 1900.0; phase += 2 * PI * f / rate; 0.35 * sin(phase) * (0.5 + 0.5 * sin(2 * PI * 9 * t)) }
            }
            out[i] = (v * env * 32767 * 0.6).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    fun play(p: PersonaType) {
        Thread {
            var tr: android.media.AudioTrack? = null
            try {
                val pcm = samples(p)
                tr = android.media.AudioTrack.Builder()
                    .setAudioAttributes(android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(android.media.AudioFormat.Builder().setSampleRate(RATE)
                        .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(android.media.AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(pcm.size * 2).build()
                tr.write(pcm, 0, pcm.size)
                tr.play()
                Thread.sleep(pcm.size * 1000L / RATE + 80)
            } catch (e: Exception) {
                Quiet.note(e)
            } finally {
                try { tr?.release() } catch (e: Exception) { Quiet.note(e) }
            }
        }.start()
    }
}
