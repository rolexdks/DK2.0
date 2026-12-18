package com.dk.assistant

import android.os.Handler
import android.os.Looper
import android.widget.SeekBar

/**
 * 18 दिसंबर 2026 (मालिक): DK लाइव → "बोलना खत्म पहचान" - धैर्य का स्लाइडर ([LiveEndTune]), धीमे नेट पर पहले से बनी लाइन
 * ([NetSlowAck]) का स्विच, और लाइव टेस्ट ([LiveTurnProbe]) - रुकने से जवाब तक कितने ms.
 */
internal fun SettingsActivity.secLiveTurn() {
    card("बोलना खत्म पहचान + लाइव टेस्ट", "आप रुकते ही DK कितनी जल्दी समझे कि बात पूरी हुई — और जवाब कितनी देर में आया, यहीं देखें") { box ->
        LiveEndTune.load(this)
        val lbl = status(box)
        fun show(v: Int) { lbl.text = UiLang.s("रुकने के बाद इंतज़ार: " + LiveEndTune.label(v)) }
        show(LiveEndTune.patienceMs)
        val steps = (LiveEndTune.MAX_MS - LiveEndTune.MIN_MS) / LiveEndTune.STEP_MS
        val sb = SeekBar(this).apply {
            max = steps; progress = (LiveEndTune.patienceMs - LiveEndTune.MIN_MS) / LiveEndTune.STEP_MS
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = LiveEndTune.MIN_MS + p * LiveEndTune.STEP_MS
                    show(v); if (fromUser) LiveEndTune.save(this@secLiveTurn, v)
                }
                override fun onStartTrackingTouch(s: SeekBar?) = Unit
                override fun onStopTrackingTouch(s: SeekBar?) = Unit
            })
        }
        box.addView(sb)
        hint(box, "कम = जवाब जल्दी, पर रुक-रुक कर बोलें तो बीच में कट सकता है. ज़्यादा = साँस लेने / सोचने पर नहीं कटेगा. \"और / तो / कि…\" पर रुकने पर DK अपने-आप ज़्यादा रुकता है; साफ़ पूरे वाक्य पर कम. सुझाया गया: 350 ms.")
        row(box, button("350 ms (सुझाया)") { LiveEndTune.save(this, LiveEndTune.DEFAULT_MS); sb.progress = (LiveEndTune.DEFAULT_MS - LiveEndTune.MIN_MS) / LiveEndTune.STEP_MS; show(LiveEndTune.DEFAULT_MS) })
        switch(box, "जवाब देर से आए तो पहले \"ठीक है, देखता हूँ…\" / \"इंटरनेट थोड़ा धीमा है…\" बोले", Prefs.bool(this, NetSlowAck.KEY, true))
            .setOnCheckedChangeListener { _, on -> Prefs.edit(this) { putBoolean(NetSlowAck.KEY, on) } }
        hint(box, "${NetSlowAck.FIRST_MS / 1000.0} सेकंड तक Gemini की आवाज़ न आए तो पहली लाइन, ${NetSlowAck.SECOND_MS / 1000} सेकंड पर दूसरी. जवाब आते ही वह तुरंत बजता है.")

        label(box, "लाइव टेस्ट — DK Live चालू करें, कुछ बोलें, फिर रुकें")
        val live = status(box)
        row(box, button("साफ़ करें") { LiveTurnProbe.clear() })
        val h = Handler(Looper.getMainLooper())
        val tick = object : Runnable {
            override fun run() {
                if (!live.isAttachedToWindow) return
                live.text = UiLang.s(LiveTurnProbe.text(System.currentTimeMillis()))
                h.postDelayed(this, 300)
            }
        }
        live.addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: android.view.View) { h.removeCallbacks(tick); h.post(tick) }
            override fun onViewDetachedFromWindow(v: android.view.View) { h.removeCallbacks(tick) }
        })
        live.text = UiLang.s(LiveTurnProbe.text(System.currentTimeMillis()))
    }
}

