package com.dk.assistant.dkkb

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.dk.assistant.R
import com.dk.assistant.dk2kb.Dk2Prefs

/**
 * 12 दिसंबर 2026 (मालिक: "⚙ को दबाकर रखेगा तो कीबोर्ड के अंदर की सारी चीज़ें खुल जाएँ - अक्षर का साइज़ बढ़ाना-घटाना वगैरह"):
 * DK कीबोर्ड 2 के अंदर की सेटिंग - ऊपर की पट्टी के नीचे, बटनों की जगह पर. अलग window / activity नहीं.
 * हर बदलाव तुरंत लगता है और [Dk2Prefs] में सहेजा जाता है.
 * बटन असली raster PNG (key_round_normal / key_pill_normal) + typewriter_serif - कोई Canvas आकृति नहीं.
 */
@SuppressLint("ViewConstructor")
class DkSettingsPanel(context: Context, private val serif: Typeface?, private val cb: Cb) : ScrollView(context) {
    interface Cb {
        fun changed()
        fun fullSettings()
        fun close()
    }

    private val dp = resources.displayMetrics.density
    private fun px(v: Float) = (v * dp).toInt()
    private val box = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(px(14f), px(6f), px(14f), px(12f))
    }

    /** पैनल के सब नाम - Match Dark Mode में हल्के रंग */
    private val labels = ArrayList<TextView>()
    val letterValue = value()
    val heightValue = value()
    /** 13 दिसंबर 2026: सिर्फ़ बटन का साइज़ (85-115%) - आख़िरी पंक्ति */
    val keysValue = value()
    /** 30 दिसंबर 2026 (मालिक: "Keyboard Size slider 100%–197%, खींचते समय चौड़ाई-ऊँचाई साथ बदलें"): असली slider */
    val sizeValue = value()
    private var syncing = false
    val sizeSlider = android.widget.SeekBar(context).apply {
        contentDescription = context.getString(R.string.dkkb_panel_size)
        max = DkKbLayout.SIZE_MAX - DkKbLayout.SIZE_MIN
        setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: android.widget.SeekBar, v: Int, fromUser: Boolean) {
                if (syncing || Dk2Prefs.size(context) == DkKbLayout.SIZE_MIN + v) return
                Dk2Prefs.setInt(context, Dk2Prefs.SIZE, DkKbLayout.SIZE_MIN + v)
                done()
            }
            override fun onStartTrackingTouch(sb: android.widget.SeekBar) = Unit
            override fun onStopTrackingTouch(sb: android.widget.SeekBar) = Unit
        })
    }
    val soundToggle = pill { toggle(Dk2Prefs.SOUND, Dk2Prefs.sound(context)) }
    val vibrateToggle = pill { toggle(Dk2Prefs.VIBRATE, Dk2Prefs.vibrate(context)) }
    /** 17 दिसंबर 2026 (मालिक: "वाइब्रेशन बढ़ाने का भी ऑप्शन, जितना बढ़ाना है उतना"): कंपन 10-100%, आवाज़ 10-100% */
    val vibeValue = value()
    val volumeValue = value()
    /** 17 दिसंबर 2026 (मालिक: "QWERTYUIOP प्रेस एंड होल्ड करके रखता है तो नंबर आता है"): लंबा दबाओ = अंक / चिह्न */
    val longPressToggle = pill { toggle(Dk2Prefs.LONG_PRESS, Dk2Prefs.longPress(context)) }
    val doubleSpaceToggle = pill { toggle(Dk2Prefs.DOUBLE_SPACE, Dk2Prefs.doubleSpace(context)) }
    /** 12 दिसंबर 2026: नया स्क्रीनशॉट कीबोर्ड पर (गैलरी की इजाज़त माँगता है) */
    val shotsToggle = pill { toggleShots() }
    /** 14 दिसंबर 2026: बटन की थीम - Cream / Darkmatter Edition */
    val capCream = pill(context.getString(R.string.dkkb_cap_cream)) { Dk2Prefs.setKeycap(context, Dk2Prefs.CAP_CREAM); done() }
    val capDark = pill(context.getString(R.string.dkkb_cap_darkmatter)) { Dk2Prefs.setKeycap(context, Dk2Prefs.CAP_DARKMATTER); done() }
    /** 14 दिसंबर 2026: Match Dark Mode - असली Switch */
    val matchDark = android.widget.Switch(context).apply {
        contentDescription = context.getString(R.string.dkkb_panel_match_dark)
        setOnCheckedChangeListener { _, on -> if (on != Dk2Prefs.matchDark(context)) { Dk2Prefs.setBool(context, Dk2Prefs.MATCH_DARK, on); done() } }
    }
    /** 29 दिसंबर 2026: silent / vibrate पर भी आवाज़ */
    val silentToggle = pill { toggle(Dk2Prefs.SOUND_SILENT, Dk2Prefs.soundInSilent(context)) }
    /** 29 दिसंबर 2026: Letters / Return / 123 / Delete - हर एक की Softest / Softer / Soft / Default (टैप = अगला) */
    val softPills = Dk2Prefs.SOFT_KEYS.map { k -> pill { Dk2Prefs.setInt(context, k, (Dk2Prefs.soft(context, k) + 1) % (Dk2Prefs.SOFT_DEFAULT + 1)); done() } }
    val speeds = Dk2Prefs.GHOST_SPEEDS.mapIndexed { i, cps ->
        pill(context.getString(SPEED_NAMES[i])) { Dk2Prefs.setInt(context, Dk2Prefs.GHOST_SPEED, cps); done() }
    }

    init {
        setBackgroundColor(DKTypewriterKeyboardView.TOOLBAR_BG)
        isFillViewport = true
        isClickable = true
        addView(box, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        box.addView(row(label(context.getString(R.string.dkkb_panel_title), 17f, bold = true), round("✕", R.string.dkkb_panel_close) { cb.close() }))
        box.addView(row(label(context.getString(R.string.dkkb_panel_letter)),
            round("−", R.string.dkkb_panel_less) { step(Dk2Prefs.LETTER, Dk2Prefs.letter(context), -Dk2Prefs.LETTER_STEP, Dk2Prefs.LETTER_MIN, Dk2Prefs.LETTER_MAX) },
            letterValue,
            round("+", R.string.dkkb_panel_more) { step(Dk2Prefs.LETTER, Dk2Prefs.letter(context), Dk2Prefs.LETTER_STEP, Dk2Prefs.LETTER_MIN, Dk2Prefs.LETTER_MAX) }))
        box.addView(row(label(context.getString(R.string.dkkb_panel_height)),
            round("−", R.string.dkkb_panel_less) { step(Dk2Prefs.HEIGHT, Dk2Prefs.height(context), -Dk2Prefs.HEIGHT_STEP, Dk2Prefs.HEIGHT_MIN, Dk2Prefs.HEIGHT_MAX) },
            heightValue,
            round("+", R.string.dkkb_panel_more) { step(Dk2Prefs.HEIGHT, Dk2Prefs.height(context), Dk2Prefs.HEIGHT_STEP, Dk2Prefs.HEIGHT_MIN, Dk2Prefs.HEIGHT_MAX) }))
        box.addView(row(label(context.getString(R.string.dkkb_panel_sound)), soundToggle))
        box.addView(row(label(context.getString(R.string.dkkb_panel_vibrate)), vibrateToggle))
        box.addView(row(label(context.getString(R.string.dkkb_panel_ghost)), *speeds.toTypedArray()))
        box.addView(row(pill(context.getString(R.string.dkkb_panel_reset), wide = true) { reset() },
            pill(context.getString(R.string.dkkb_panel_full), wide = true) { cb.fullSettings() }))
        // 30 दिसंबर 2026: Size slider "पहले जैसा" के बाद - पुरानी पंक्तियों का क्रम वही
        box.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = px(ROW_DP)
            addView(label(context.getString(R.string.dkkb_panel_size)))
            addView(sizeSlider, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(sizeValue)
        })
        box.addView(row(label(context.getString(R.string.dkkb_panel_volume)),
            round("−", R.string.dkkb_panel_less) { step(Dk2Prefs.VOLUME, Dk2Prefs.volume(context), -Dk2Prefs.VOLUME_STEP, Dk2Prefs.VOLUME_MIN, Dk2Prefs.VOLUME_MAX) },
            volumeValue,
            round("+", R.string.dkkb_panel_more) { step(Dk2Prefs.VOLUME, Dk2Prefs.volume(context), Dk2Prefs.VOLUME_STEP, Dk2Prefs.VOLUME_MIN, Dk2Prefs.VOLUME_MAX) }))
        box.addView(row(label(context.getString(R.string.dkkb_panel_silent)), silentToggle))
        for ((i, t) in softPills.withIndex()) box.addView(row(label(context.getString(SOFT_LABELS[i])), t))
        box.addView(row(label(context.getString(R.string.dkkb_panel_vibe)),
            round("−", R.string.dkkb_panel_less) { step(Dk2Prefs.VIBE, Dk2Prefs.vibe(context), -Dk2Prefs.VIBE_STEP, Dk2Prefs.VIBE_MIN, Dk2Prefs.VIBE_MAX) },
            vibeValue,
            round("+", R.string.dkkb_panel_more) { step(Dk2Prefs.VIBE, Dk2Prefs.vibe(context), Dk2Prefs.VIBE_STEP, Dk2Prefs.VIBE_MIN, Dk2Prefs.VIBE_MAX) }))
        box.addView(row(label(context.getString(R.string.dkkb_panel_long_press)), longPressToggle))
        box.addView(row(label(context.getString(R.string.dkkb_panel_double_space)), doubleSpaceToggle))
        box.addView(row(label(context.getString(R.string.dkkb_panel_shots)), shotsToggle))
        box.addView(row(label(context.getString(R.string.dkkb_panel_keys)),
            round("−", R.string.dkkb_panel_less) { step(Dk2Prefs.KEYS, Dk2Prefs.keys(context), -Dk2Prefs.KEYS_STEP, Dk2Prefs.KEYS_MIN, Dk2Prefs.KEYS_MAX) },
            keysValue,
            round("+", R.string.dkkb_panel_more) { step(Dk2Prefs.KEYS, Dk2Prefs.keys(context), Dk2Prefs.KEYS_STEP, Dk2Prefs.KEYS_MIN, Dk2Prefs.KEYS_MAX) }))
        box.addView(row(label(context.getString(R.string.dkkb_panel_keycap)), capCream, capDark))
        box.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = px(ROW_DP)
            addView(label(context.getString(R.string.dkkb_panel_match_dark)), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(matchDark)
        })
        refresh()
    }

    /** सहेजी सेटिंग फिर से पढ़कर दिखाना */
    fun refresh() {
        letterValue.text = context.getString(R.string.dkkb_panel_pct, Dk2Prefs.letter(context))
        heightValue.text = context.getString(R.string.dkkb_panel_pct, Dk2Prefs.height(context))
        keysValue.text = context.getString(R.string.dkkb_panel_pct, Dk2Prefs.keys(context))
        Dk2Prefs.size(context).let { sizeValue.text = context.getString(R.string.dkkb_panel_pct, it); if (sizeSlider.progress != it - DkKbLayout.SIZE_MIN) { syncing = true; sizeSlider.progress = it - DkKbLayout.SIZE_MIN; syncing = false } }
        onOff(soundToggle, Dk2Prefs.sound(context))
        onOff(vibrateToggle, Dk2Prefs.vibrate(context))
        vibeValue.text = context.getString(R.string.dkkb_panel_pct, Dk2Prefs.vibe(context))
        volumeValue.text = context.getString(R.string.dkkb_panel_pct, Dk2Prefs.volume(context))
        onOff(silentToggle, Dk2Prefs.soundInSilent(context))
        for ((i, t) in softPills.withIndex()) t.text = context.getString(SOFT_NAMES[Dk2Prefs.soft(context, Dk2Prefs.SOFT_KEYS[i])])
        onOff(longPressToggle, Dk2Prefs.longPress(context))
        onOff(doubleSpaceToggle, Dk2Prefs.doubleSpace(context))
        onOff(shotsToggle, DkClipboard.shotsOn(context) && com.dk.assistant.typewriter.TwClipStore.hasShotPermission(context))
        val dm = Dk2Prefs.darkmatter(context)
        for ((t, on) in listOf(capCream to !dm, capDark to dm)) {
            t.typeface = if (on) Typeface.create(serif, Typeface.BOLD) else serif
            t.alpha = if (on) 1f else OFF_ALPHA
        }
        capCream.text = context.getString(R.string.dkkb_cap_cream) + if (!dm) " ✓" else ""
        capDark.text = context.getString(R.string.dkkb_cap_darkmatter) + if (dm) " ✓" else ""
        val dark = Dk2Prefs.matchDark(context)
        if (matchDark.isChecked != dark) matchDark.isChecked = dark
        // गहरा = पैनल भी गहरा, लिखा हल्का
        setBackgroundColor(if (dark) DKTypewriterKeyboardView.TOOLBAR_BG_DARK else DKTypewriterKeyboardView.TOOLBAR_BG)
        labels.forEach { it.setTextColor(if (dark) TypewriterKeyView.INK_LIGHT else TypewriterKeyView.INK) }
        val cur = Dk2Prefs.ghostSpeed(context)
        speeds.forEachIndexed { i, t ->
            val on = Dk2Prefs.GHOST_SPEEDS[i] == cur
            t.typeface = if (on) Typeface.create(serif, Typeface.BOLD) else serif
            t.text = context.getString(SPEED_NAMES[i]) + if (on) " ✓" else ""
        }
    }

    private fun step(k: String, cur: Int, by: Int, min: Int, max: Int) {
        Dk2Prefs.setInt(context, k, (cur + by).coerceIn(min, max))
        done()
    }

    private fun toggle(k: String, cur: Boolean) {
        Dk2Prefs.setBool(context, k, !cur)
        done()
    }

    private fun toggleShots() {
        val TS = com.dk.assistant.typewriter.TwClipStore
        val on = DkClipboard.shotsOn(context) && TS.hasShotPermission(context)
        com.dk.assistant.typewriter.TwPrefs.set(context, com.dk.assistant.typewriter.TwPrefs.SHOTS, !on)
        if (!on && !TS.hasShotPermission(context)) runCatching {
            android.widget.Toast.makeText(context, R.string.dkkb_shots_perm, android.widget.Toast.LENGTH_SHORT).show()
            context.startActivity(android.content.Intent(context, com.dk.assistant.typewriter.TwPermActivity::class.java)
                .putExtra(com.dk.assistant.typewriter.TwPermActivity.EXTRA_PERM, TS.shotPermission())
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        done()
    }

    private fun reset() {
        Dk2Prefs.p(context).edit()
            .remove(Dk2Prefs.LETTER).remove(Dk2Prefs.HEIGHT).remove(Dk2Prefs.SOUND).remove(Dk2Prefs.VIBRATE).remove(Dk2Prefs.GHOST_SPEED).remove(Dk2Prefs.KEYS)
            .remove(Dk2Prefs.KEYCAP).remove(Dk2Prefs.MATCH_DARK)
            .remove(Dk2Prefs.VIBE).remove(Dk2Prefs.VOLUME).remove(Dk2Prefs.LONG_PRESS).remove(Dk2Prefs.DOUBLE_SPACE)
            .remove(Dk2Prefs.SOUND_SILENT).remove(Dk2Prefs.SIZE).apply { Dk2Prefs.SOFT_KEYS.forEach { remove(it) } }
            .apply()
        done()
    }

    private fun done() { refresh(); cb.changed() }

    private fun onOff(t: TextView, on: Boolean) {
        t.text = context.getString(if (on) R.string.dkkb_panel_on else R.string.dkkb_panel_off)
        t.typeface = if (on) Typeface.create(serif, Typeface.BOLD) else serif
        t.alpha = if (on) 1f else OFF_ALPHA
    }

    private fun label(s: String, sp: Float = 15f, bold: Boolean = false) = text(s, sp, bold).also { labels += it }

    private fun text(s: String, sp: Float = 15f, bold: Boolean = false) = TextView(context).apply {
        text = s
        setTextColor(TypewriterKeyView.INK)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        typeface = if (bold) Typeface.create(serif, Typeface.BOLD) else serif
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun value() = label("", 15f, bold = true).apply { gravity = Gravity.CENTER; minWidth = px(58f) }

    /** गोल असली बटन (key_round_normal.png) */
    private fun round(s: String, desc: Int, onTap: () -> Unit) = text(s, 19f).apply {
        gravity = Gravity.CENTER
        setBackgroundResource(R.drawable.key_round_normal)
        contentDescription = context.getString(desc)
        isClickable = true
        setOnClickListener { onTap() }
        layoutParams = LinearLayout.LayoutParams(px(ROUND_DP), px(ROUND_DP)).apply { leftMargin = px(4f) }
    }

    /** लंबा असली बटन (key_pill_normal.png) */
    private fun pill(s: String = "", wide: Boolean = false, onTap: () -> Unit) = text(s, 14f).apply {
        gravity = Gravity.CENTER
        setBackgroundResource(R.drawable.key_pill_normal)
        isClickable = true
        setOnClickListener { onTap() }
        setPadding(px(10f), 0, px(10f), 0)
        layoutParams = if (wide) LinearLayout.LayoutParams(0, px(PILL_H_DP), 1f).apply { leftMargin = px(4f); rightMargin = px(4f) }
        else LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(PILL_H_DP)).apply { leftMargin = px(4f) }
        minWidth = px(PILL_MIN_W_DP)
    }

    /** एक पंक्ति: पहला नाम बाएँ फैलकर, बाकी बटन दाएँ */
    private fun row(first: TextView, vararg rest: TextView) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = px(ROW_DP)
        val wide = (first.layoutParams as? LinearLayout.LayoutParams)?.weight == 1f
        addView(first, if (wide) first.layoutParams else LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        rest.forEach { addView(it) }
    }

    companion object {
        private const val ROUND_DP = 40f
        private const val PILL_H_DP = 38f
        private const val PILL_MIN_W_DP = 66f
        private const val ROW_DP = 48f
        private const val OFF_ALPHA = 0.55f
        val SOFT_LABELS = intArrayOf(R.string.dkkb_panel_soft_letters, R.string.dkkb_panel_soft_return, R.string.dkkb_panel_soft_num, R.string.dkkb_panel_soft_delete)
        val SOFT_NAMES = intArrayOf(R.string.dkkb_soft_0, R.string.dkkb_soft_1, R.string.dkkb_soft_2, R.string.dkkb_soft_3)
        val SPEED_NAMES = intArrayOf(R.string.dkkb_panel_slow, R.string.dkkb_panel_normal, R.string.dkkb_panel_fast)
    }
}
