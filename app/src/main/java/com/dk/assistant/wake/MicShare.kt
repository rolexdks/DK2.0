package com.dk.assistant.wake

import android.content.Context
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import com.dk.assistant.DKLog

/**
 * 16 दिसंबर 2026: वेक वर्ड और दूसरे ऐप एक ही माइक पर - नियम [MicShareRules] में, यहाँ सिर्फ़ Android से जानकारी.
 * वेक वर्ड ([WakeWord.listen]) हर ~240 ms [yieldWhy] पूछता है; जवाब मिला = अपना माइक तुरंत बंद.
 * यह फ़ाइल कभी volume / audio focus / audio mode को हाथ नहीं लगाती - सिर्फ़ पढ़ती है.
 */
object MicShare {
    @Volatile private var sessions: List<Int> = emptyList()
    @Volatile private var silencedSessions: Set<Int> = emptySet()
    @Volatile private var watching = false
    @Volatile var tapAt = 0L; private set
    @Volatile private var busyAt = 0L
    @Volatile private var lastWhy: MicShareRules.Why? = null
    /** अभी माइक दूसरे के लिए छोड़ा हुआ है? (बाहर वाला loop थोड़ा ज़्यादा रुके) */
    @Volatile var yielding = false; private set

    private val cb = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) { take(configs) }
    }

    private fun take(configs: List<AudioRecordingConfiguration>?) {
        val list = configs ?: emptyList()
        sessions = list.map { it.clientAudioSessionId }
        silencedSessions = if (Build.VERSION.SDK_INT >= 29) list.filter { it.isClientSilenced }.map { it.clientAudioSessionId }.toSet() else emptySet()
    }

    private fun am(c: Context) = c.applicationContext.getSystemService(AudioManager::class.java)

    /** recording की ख़बर सुनना (एक बार) - हर बार binder call नहीं */
    fun watch(c: Context) {
        if (watching) return
        val a = am(c) ?: return
        try {
            a.registerAudioRecordingCallback(cb, Handler(Looper.getMainLooper()))
            take(a.activeRecordingConfigurations)
            watching = true
        } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }

    /** ताज़ा सूची (callback देर से आए तो भी) */
    private fun refresh(c: Context) { try { take(am(c)?.activeRecordingConfigurations) } catch (e: Exception) { com.dk.assistant.Quiet.note(e) } }

    /**
     * वेक वर्ड का माइक अभी छोड़ें? null = नहीं. [ours] = हमारा AudioRecord session (-1 = अभी माइक खुला नहीं).
     */
    fun yieldWhy(c: Context, ours: Int, now: Long = System.currentTimeMillis()): MicShareRules.Why? {
        watch(c)
        if (!watching) refresh(c)
        val mode = try { am(c)?.mode ?: 0 } catch (_: Exception) { 0 }
        val w = MicShareRules.reason(now, MicShareRules.others(sessions, ours), ours >= 0 && ours in silencedSessions, mode, tapAt, busyAt)
        if (MicShareRules.countsAsBusy(w)) busyAt = now
        yielding = w != null
        if (w != lastWhy) {
            lastWhy = w
            DKLog.d(if (w != null) "वेक वर्ड: माइक छोड़ा - ${w.hi}" else "वेक वर्ड: माइक फिर खाली - सुनना वापस")
        }
        return w
    }

    /** Accessibility event: दूसरे ऐप में माइक / वॉइस / रिकॉर्ड वाला बटन दबाया = उससे पहले ही हमारा माइक खाली */
    fun onEvent(c: Context, e: AccessibilityEvent) {
        val t = e.eventType
        if (t != AccessibilityEvent.TYPE_VIEW_CLICKED && t != AccessibilityEvent.TYPE_VIEW_LONG_CLICKED) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == c.packageName) return
        if (!WakeWord.on(c)) return
        val id = try { e.source?.viewIdResourceName?.substringAfter(":id/") } catch (_: Exception) { null }
        val txt = e.text?.joinToString(" ")?.take(120)
        if (!MicShareRules.micButton(e.contentDescription?.toString(), txt, id)) return
        tapAt = System.currentTimeMillis()
        DKLog.d("वेक वर्ड: $pkg में माइक वाला बटन दबाया - माइक उस ऐप के लिए खाली")
    }
}
