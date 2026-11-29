package com.dk.assistant

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.dk.assistant.dkai.core.CoreQuality
import com.dk.assistant.dkai.core.CoreSettings
import com.dk.assistant.dkai.core.CoreState
import com.dk.assistant.dkai.core.DKCoreView

/**
 * 29 नवंबर 2026 (मालिक: "DK AI - 3D Particle Core ... सेटिंग के अंदर ओर्ब एंड फेस में भी, और जहाँ बाकी orb हैं वहाँ भी"):
 * Settings › ओर्ब और चेहरा ([secOrb] के बाद) और Settings › दिखावट ("DKAI का orb" के नीचे) - दोनों जगह यही एक कार्ड.
 *
 *  - होम पर Core चालू / बंद (DKAI का orb = "DK Core" + होम कैरेक्टर = ORB)
 *  - चलती झलक: टैप = अगली हालत (सभी 9 देखने के लिए), "असली हालत" = DK की असली हालत से
 *  - क्वालिटी (अपने-आप = GPU देखकर / कम / मध्यम / ऊँची / सबसे ऊँची), FPS के हिसाब से अपने-आप कम-ज़्यादा
 *  - कणों की संख्या, आकार, घूमने और छल्लों की रफ़्तार, चमक, रोशनी, हलचल का ज़ोर
 */
internal fun SettingsActivity.secCore() {
    card("DK Core (3D कण)", "हज़ारों असली 3D कणों का चमकता Core — GPU से, बिना इंटरनेट") { box -> coreCard(box) }
}

/** झलक में बारी-बारी: सभी 9 हालत (MEMORY = सेव और खोज दोनों) */
internal val CORE_PREVIEW_ORDER = listOf(
    CoreState.IDLE, CoreState.ACTIVE, CoreState.LISTENING, CoreState.THINKING, CoreState.PROCESSING,
    CoreState.SPEAKING, CoreState.MEMORY_SAVING, CoreState.MEMORY_RETRIEVING, CoreState.SECURE, CoreState.CALM,
)

/** हालत का हिंदी नाम (झलक के नीचे) */
internal fun coreStateName(s: CoreState?): String = when (s) {
    null -> "असली हालत (DK जो कर रहा है)"
    CoreState.IDLE -> "IDLE — सामान्य"
    CoreState.ACTIVE -> "ACTIVE — जागा हुआ"
    CoreState.LISTENING -> "LISTENING — सुन रहा (माइक की असली आवाज़ से)"
    CoreState.THINKING -> "THINKING — सोच रहा"
    CoreState.PROCESSING -> "PROCESSING — काम कर रहा"
    CoreState.SPEAKING -> "SPEAKING — बोल रहा (DK की असली आवाज़ से)"
    CoreState.MEMORY_SAVING -> "MEMORY — याद सेव (कण बाहर की ओर)"
    CoreState.MEMORY_RETRIEVING -> "MEMORY — याद खोज (कण अंदर की ओर)"
    CoreState.SECURE -> "SECURE — सुरक्षा जाँच"
    CoreState.CALM -> "CALM — शांत"
}

internal fun SettingsActivity.coreCard(box: LinearLayout) {
    val px = { v: Float -> (v * dp).toInt() }
    val orbs = com.dk.assistant.dkai.DkaiOrbs
    val avatars = com.dk.assistant.dkai.HomeAvatars
    fun coreOn(): Boolean = orbs.get(this) == orbs.CORE && avatars.chosenId(this) == null
    switch(box, "होम पर DK Core दिखाओ (बीच वाले ORB की जगह)", coreOn()).setOnCheckedChangeListener { _, on ->
        if (on) { orbs.set(this, orbs.CORE); avatars.chooseOrb(this) } else orbs.set(this, orbs.FLUID)
        UiLang.toast(this, if (on) "होम पर अब DK Core" else "होम पर फिर से Fluid orb", android.widget.Toast.LENGTH_SHORT).show()
    }
    // चलती झलक (असली GPU Core - वही जो होम पर)
    val live = DKCoreView(this).apply { forced = CoreState.IDLE; contentDescription = UiLang.s("DK Core की झलक — टैप करके अगली हालत") }
    val stateTxt = TextView(this).apply {
        textSize = 13f; setTextColor(com.dk.assistant.ui.ClayTheme.t.text); gravity = Gravity.CENTER
        setPadding(0, px(6f), 0, 0); text = UiLang.s(coreStateName(live.forced))
    }
    val statTxt = TextView(this).apply { textSize = 11f; setTextColor(com.dk.assistant.ui.ClayTheme.t.gray); gravity = Gravity.CENTER }
    live.onFail = { why -> statTxt.text = UiLang.s("इस फ़ोन पर GPU वाला Core नहीं चला ($why) — होम पर 2D कणों वाला orb दिखेगा") }
    live.setOnClickListener {
        val i = CORE_PREVIEW_ORDER.indexOf(live.forced)
        live.forced = CORE_PREVIEW_ORDER[(i + 1) % CORE_PREVIEW_ORDER.size]
        stateTxt.text = UiLang.s(coreStateName(live.forced))
    }
    box.addView(live, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(240f)))
    box.addView(stateTxt, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    box.addView(statTxt, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    // GPU / FPS जानकारी हर सेकंड (सिर्फ़ जब कार्ड दिख रहा)
    val tick = object : Runnable {
        override fun run() {
            if (!live.isAttachedToWindow) return
            if (live.stats.isNotBlank()) statTxt.text = live.stats
            live.postDelayed(this, 1000)
        }
    }
    live.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) { live.removeCallbacks(tick); live.post(tick) }
        override fun onViewDetachedFromWindow(v: View) { live.removeCallbacks(tick) }
    })
    row(box,
        button("अगली हालत") { live.performClick() },
        button("असली हालत") { live.forced = null; stateTxt.text = UiLang.s(coreStateName(null)) })
    hint(box, "झलक पर टैप = अगली हालत (सभी 9)। सुनना / बोलना वाली हालत में Core सिर्फ़ असली आवाज़ से हिलता है — झलक में आवाज़ नहीं, इसलिए वहाँ शांत दिखेगा।")

    // क्वालिटी
    label(box, "क्वालिटी")
    val qs = listOf(CoreQuality.AUTO to "अपने-आप (फ़ोन का GPU देखकर)") + CoreQuality.entries.map { it.key to it.label }
    val cur = CoreSettings.load(this)
    val g = radios(box, qs, cur.quality, 7700)
    g.setOnCheckedChangeListener { _, id -> qs.getOrNull(id - 7700)?.let { CoreSettings.setQuality(this, it.first) } }
    switch(box, "धीमा चले तो अपने-आप कम कण (60 FPS बनाए रखें)", cur.adaptive).setOnCheckedChangeListener { _, on -> CoreSettings.setAdaptive(this, on) }

    // slider
    val values = mapOf(
        CoreSettings.P_COUNT to cur.count, CoreSettings.P_SIZE to cur.size, CoreSettings.P_ROT to cur.rot, CoreSettings.P_RING to cur.ring,
        CoreSettings.P_GLOW to cur.glow, CoreSettings.P_BRIGHT to cur.bright, CoreSettings.P_INTENSITY to cur.intensity,
    )
    val bars = ArrayList<Pair<CoreSettings.Slider, SeekBar>>()
    for (s in CoreSettings.SLIDERS) {
        val lab = TextView(this).apply {
            textSize = 13f; setTextColor(com.dk.assistant.ui.ClayTheme.t.sub); setPadding(px(4f), px(10f), 0, px(4f))
        }
        fun show(v: Int) { lab.text = UiLang.s(s.title) + ": $v%" + (if (v == 100) " (" + UiLang.s("शुरुआती") + ")" else "") }
        val v0 = values[s.pref] ?: 100
        show(v0); box.addView(lab)
        val sb = SeekBar(this).apply {
            max = s.max - s.min; progress = v0 - s.min; minimumHeight = px(48f)
            contentDescription = UiLang.s(s.title)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: SeekBar?, p: Int, fromUser: Boolean) { show(p + s.min) }
                override fun onStartTrackingTouch(b: SeekBar?) = Unit
                override fun onStopTrackingTouch(b: SeekBar?) { CoreSettings.setInt(this@coreCard, s.pref, progress + s.min) }
            })
        }
        bars.add(s to sb)
        box.addView(sb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(48f)))
    }
    row(box, button("सब शुरुआती पर") {
        CoreSettings.reset(this)
        for ((s, sb) in bars) sb.progress = 100 - s.min
        (g.getChildAt(0) as? android.widget.RadioButton)?.isChecked = true
        UiLang.toast(this, "DK Core की सेटिंग शुरुआती पर", android.widget.Toast.LENGTH_SHORT).show()
    })
    hint(box, "सब कुछ फ़ोन के GPU पर (OpenGL ES 3.0) — कोई इंटरनेट, तस्वीर या वीडियो नहीं। ऐप पीछे जाए या स्क्रीन बंद = Core रुक जाता है (बैटरी नहीं खाता)। " +
        "पुराने फ़ोन पर GLES 3 न हो तो होम पर 2D कणों वाला orb।")
}
