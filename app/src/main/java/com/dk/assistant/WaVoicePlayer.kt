package com.dk.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * 7 दिसंबर 2026 (मालिक: "जो वॉइस मैसेज भेजा उसे प्ले करके सुनाओ"): DK की भेजी वॉइस मैसेज फ़ाइल सीधे फ़ोन के स्पीकर पर
 * (Android का अपना MediaPlayer - कोई भारी library नहीं, WhatsApp खोलना नहीं).
 * चलते समय Live की माइक रुकी ([hold] true) ताकि मैसेज की आवाज़ DK को "मालिक की बात" न लगे; ख़त्म / गड़बड़ = फिर सुनना ([hold] false).
 */
object WaVoicePlayer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    @Volatile private var mp: MediaPlayer? = null
    @Volatile private var release: (() -> Unit)? = null

    fun playing(): Boolean = mp != null

    /** चलता हुआ बंद (माइक फिर चालू) */
    fun stop() { release?.invoke() }

    /**
     * फ़ाइल तैयार (prepare) हुई = true और पीछे चलना शुरू: पहले [beforeStart] (DK "ठीक है, सुनाता हूँ" बोल ले), फिर माइक रोको, फिर चलाओ.
     * false = फ़ाइल चल ही नहीं सकती (कुछ नहीं बदला).
     */
    fun play(c: Context, f: File, hold: (Boolean) -> Unit, beforeStart: suspend () -> Unit = {}): Boolean {
        stop()
        val p = try {
            MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                setDataSource(f.absolutePath)
                prepare()
            }
        } catch (e: Exception) { Quiet.note(e); return false }
        var done = false
        val end: () -> Unit = {
            synchronized(this) {
                if (!done) {
                    done = true
                    try { p.stop() } catch (e: Exception) { Quiet.note(e) }
                    try { p.release() } catch (e: Exception) { Quiet.note(e) }
                    if (mp === p) { mp = null; release = null }
                    try { hold(false) } catch (e: Exception) { Quiet.note(e) }
                    DKLog.d("वॉइस मैसेज सुनाना: ख़त्म - DK फिर सुन रहा है")
                }
            }
        }
        mp = p; release = end
        p.setOnCompletionListener { end() }
        p.setOnErrorListener { _, _, _ -> end(); true }
        scope.launch {
            try { beforeStart() } catch (e: Exception) { Quiet.note(e) }
            if (done) return@launch
            try {
                loudEnough(c)
                hold(true)
                p.start()
            } catch (e: Exception) { Quiet.note(e); end() }
        }
        return true
    }

    /** आवाज़ बिल्कुल धीमी (0-30%) हो तो मैसेज सुनाई दे इतनी (40%) - ज़्यादा कभी नहीं बढ़ाते */
    private fun loudEnough(c: Context) = try {
        val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val want = (max * 0.4).toInt().coerceAtLeast(1)
        if (am.getStreamVolume(AudioManager.STREAM_MUSIC) < (max * 0.3).toInt().coerceAtLeast(1)) am.setStreamVolume(AudioManager.STREAM_MUSIC, want, 0)
        Unit
    } catch (e: Exception) { Quiet.note(e) }
}
