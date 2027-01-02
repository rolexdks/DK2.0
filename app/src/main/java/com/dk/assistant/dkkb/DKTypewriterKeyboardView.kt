package com.dk.assistant.dkkb

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.dk.assistant.R

/**
 * 12 दिसंबर 2026 (मालिक: "reference photo 1:1, असली raster assets"): DK Photo टाइपराइटर कीबोर्ड.
 * परतें (नीचे से ऊपर):
 *  L1 bg_typewriter_chassis.webp - असली धातु की डंडियाँ, ऊपर खांचे, Space के नीचे स्प्रिंग (फ़ोटो)
 *  L2 ऊपर की पट्टी 46dp - off-white, नीचे #D8D8D8 रेखा. बाएँ ic_kb_theme + "English ⌄", बीच "DKAI" + ic_squiggle_line
 *     (लहर हर बटन पर हिलती), दाएँ सब-मिटाओ | ⚙ | 👻 (KB1 जैसा).
 *     12 दिसंबर 2026 (मालिक: "KB2 में भी KB1 जैसा ऊपर DKAI, ⚙, सब-मिटाओ; 👻 दबाते ही बोलो = टाइप"):
 *     पुराना दाएँ ic_dk_ai (ऐप खोलता था) हटा - उसकी जगह 👻 = आवाज़ से टाइपिंग ([Listener.onGhost]).
 *     टाइप करते ही बाएँ "English" और बीच "DKAI" धीरे से छिपते, वहीं लिखा हुआ दिखता ([showTyped]); खाना खाली = तुरंत वापस.
 *     12 दिसंबर 2026 (बाद में, मालिक: "लिखते समय सेटिंग भी साइड हो, सिर्फ़ भूत रहे"): टाइपिंग में ⚙ और सब-मिटाओ भी छिपते,
 *     सिर्फ़ 👻 रहता है. 👻 सुनते समय हिलता-डुलता (असली PNG पर animation, कोई लिखा संदेश नहीं). ⚙ लंबा दबाओ = [Listener.onSettingsPanel].
 *     12 दिसंबर 2026 (तीसरा बदलाव, मालिक: "लिखते समय वहाँ लिखा हुआ नहीं, सही शब्द का सुझाव आए; बाकी सब हटे, सब-मिटाओ और 👻 रहें"):
 *     टाइपिंग में पट्टी पर 3 शब्द-सुझाव ([sugViews] - सही किया शब्द + आगे पूरा होने वाले / अगला शब्द), छूते ही वह शब्द खाने में.
 *     छिपते सिर्फ़ English, DKAI, ⚙; सब-मिटाओ और 👻 रहते हैं. लिखा हुआ ([typed]) सिर्फ़ 👻 के सुनते समय / सब-मिटाओ की पुष्टि में.
 *  L3 TypewriterKeyView बटन (key_*.png + typewriter_serif) - हर पंक्ति ठीक अपनी डंडियों की टोपियों पर
 *  L4 13 दिसंबर 2026 (मालिक: "नीचे का माइक और भाषा वाला बटन हटा देना"): नीचे की 38dp पट्टी (🌐 + 🎤) पूरी हटी.
 *     भाषा अब ऊपर "English ⌄" से ([Listener.onTheme] = भाषा का पन्ना, लंबा दबाओ = फ़ोन के कीबोर्ड), आवाज़ = ऊपर 👻.
 *     कीबोर्ड की ऊँचाई = ऊपर की पट्टी + chassis, chassis फ़ोटो नीचे स्क्रीन के किनारे तक.
 *  बटन का साइज़ ([keyPct] 85-115%): सिर्फ़ बटन (व्यास / दूरी) छोटे-बड़े, chassis फ़ोटो और कीबोर्ड की ऊँचाई / चौड़ाई वही.
 */
@SuppressLint("ViewConstructor")
class DKTypewriterKeyboardView(context: Context, private val listener: Listener) : ViewGroup(context), TypewriterKeyView.Listener {
    interface Listener {
        fun onKey(key: DkKey, shown: String) {}
        fun onKeyDown(key: DkKey) {}
        /** ⌫ दबाए रखा: हर दोहराव पर (आवाज़) */
        fun onKeyRepeat(key: DkKey) {}
        /** "English ⌄" लंबा दबाना = फ़ोन के कीबोर्ड चुनना */
        fun onGlobeLong() {}
        fun onAi() {}
        fun onTheme() {}
        /** 👻 = आवाज़ से टाइपिंग चालू / बंद */
        fun onGhost() {}
        /** 2 जनवरी 2027: 👻 लंबा दबाना = DK आवाज़ की भाषा एक टैप में बदलो */
        fun onGhostLong() {}
        /** ⚙ = कीबोर्ड की सेटिंग */
        fun onSettings() {}
        /** ⚙ लंबा दबाया = कीबोर्ड के अंदर पूरी सेटिंग (अक्षर का साइज़ आदि) */
        fun onSettingsPanel() {}
        /** सब-मिटाओ = खाने का सारा लिखा एक साथ */
        fun onClearAll() {}
        /** 22 दिसंबर 2026: 📋 = कॉपी की हुई सब चीज़ें (बटन हटकर सूची) */
        fun onClipPanel() {}
        /** ऊपर की पट्टी का सुझाव छुआ */
        fun onSuggestion(word: String) {}
        /** सुझाव लंबा दबाया = अपने शब्दकोश से हटाना */
        fun onSuggestionLong(word: String) {}
        /** 📋 क्लिपबोर्ड / स्क्रीनशॉट चिप छुई = चिपकाओ */
        fun onClip() {}
        /** चिप लंबा दबाया = हटाओ */
        fun onClipLong() {}
        /** 17 दिसंबर 2026: उँगली उठी (रॉड छूटने की हल्की खटक) */
        fun onKeyUp(key: DkKey) {}
        /** Space पर उँगली खिसकाई: cursor इतने खाने (+ दाएँ / - बाएँ) */
        fun onCursor(delta: Int) {}
        /** ⌫ से बाएँ खिसकाया: पीछे के इतने शब्द चुने (अभी मिटे नहीं) */
        fun onDeleteWords(words: Int) {}
        /** ⌫ वाला खिसकाना ख़त्म: [commit] = चुने शब्द मिटाओ, false = वापस */
        fun onDeleteWordsEnd(commit: Boolean) {}
        /** लंबा दबाने के विकल्प खुले (हल्की टिक) */
        fun onLongOpen() {}
    }

    enum class Shift { OFF, ONCE, LOCK }

    private val dp = resources.displayMetrics.density
    private fun dp(v: Float) = v * dp

    private val noScale = BitmapFactory.Options().apply { inScaled = false }
    private fun bmp(id: Int): Bitmap = BitmapFactory.decodeResource(resources, id, noScale)

    /**
     * 30 दिसंबर 2026 (मालिक: "Background ≈ #DFE0E5"): chassis फ़ोटो की प्लेट (217,218,227) वीडियो (223,224,231) से थोड़ी
     * गहरी थी. एक बार load पर पूरी फ़ोटो उतनी उजली - दबने पर जो टुकड़े इसी फ़ोटो से भरे जाते हैं वे भी वैसे ही, कोई जोड़ नहीं.
     */
    private fun plate(b: Bitmap): Bitmap {
        val m = if (b.isMutable) b else b.copy(Bitmap.Config.ARGB_8888, true).also { b.recycle() }
        val px = IntArray(m.width * m.height)
        m.getPixels(px, 0, m.width, 0, 0, m.width, m.height)
        for (i in px.indices) {
            val c = px[i]
            val r = minOf(255, ((c shr 16) and 0xFF) + PLATE_LIFT_R)
            val g = minOf(255, ((c shr 8) and 0xFF) + PLATE_LIFT_G)
            val bl = minOf(255, (c and 0xFF) + PLATE_LIFT_B)
            px[i] = (c and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or bl
        }
        m.setPixels(px, 0, m.width, 0, 0, m.width, m.height)
        return m
    }

    /**
     * 14 दिसंबर 2026 (मालिक: "रॉड दबाने पर नीचे आए, सिर्फ़ वायर - खाना नहीं; दबाए रखो तो नीचे ही रहे; ऊपर खाना खाली दिखे"):
     * chassis फ़ोटो अब दो परतों में (offline, असली फ़ोटो से ही काटकर):
     *  [base] = 17 typebar डंडियों के बिना chassis (खांचे वहीं, अंदर खाली काला) + Space के नीचे के स्प्रिंग के बिना
     *  [rods] = सिर्फ़ वे डंडियाँ / स्प्रिंग (RGBA). आराम में दोनों मिलकर बिल्कुल पुरानी फ़ोटो.
     * Match Dark Mode = वही दो परतें गहरे रंग में (धातु चमकदार, डंडियाँ साफ़ दिखें).
     */
    private var base: Bitmap = plate(bmp(R.drawable.tw_chassis_base))
    private var rods: Bitmap = bmp(R.drawable.tw_chassis_rods)
    /**
     * 14 दिसंबर 2026 (मालिक: "धातु पीछे की सफ़ेद प्लेट से जुड़ी नहीं, उसके ऊपर रखी है; कटा-फटा नहीं, पूरी फ़िनिशिंग"):
     * अब तीन परतें - [base] = सिर्फ़ सादी प्लेट + 17 खांचे (कोई धातु नहीं), [rods] = 17 पूरी typebar + Space की छड़
     * (अपनी परछाईं के साथ, पारदर्शी), [top] = बाकी सारी धातु (टोपियाँ, जोड़, लीवर) जो typebar के ऊपर रखी है.
     * दबाने पर सिर्फ़ डंडी (और उसकी परछाईं) नीचे खिसकती है, प्लेट कभी नहीं खिंचती; टोपियाँ ऊपर ही रहती हैं.
     */
    private var top: Bitmap = bmp(R.drawable.tw_chassis_top)
    /** 17 दिसंबर 2026: [top] की कड़ियाँ (हर बटन की टोपी + उससे जुड़े लीवर / जोड़) - दबाने पर पूरी कड़ी नीचे */
    internal var links = DkRodLinks(top, rods, base)
        private set
    /** chassis फ़ोटो के नीचे का रंग - नीचे की पट्टी भी वैसी ही, कोई जोड़ न दिखे */
    private var baseColor = base.getPixel(base.width / 2, base.height - 2)
    /** फ़ोटो की आख़िरी पंक्ति, बाएँ-दाएँ धुँधली (डंडियों की परछाईं के धब्बे नहीं) - 1px ऊँची पट्टी */
    private var baseStrip: Bitmap = strip(base)

    private fun strip(src: Bitmap): Bitmap {
        val w = src.width
        val row = IntArray(w)
        src.getPixels(row, 0, w, 0, src.height - 1, w, 1)
        val out = IntArray(w)
        for (x in 0 until w) {
            var r = 0; var g = 0; var b = 0; var n = 0
            for (i in maxOf(0, x - EDGE_BLUR)..minOf(w - 1, x + EDGE_BLUR)) {
                r += Color.red(row[i]); g += Color.green(row[i]); b += Color.blue(row[i]); n++
            }
            out[x] = Color.rgb(r / n, g / n, b / n)
        }
        return Bitmap.createBitmap(out, w, 1, Bitmap.Config.ARGB_8888)
    }
    private val art = DkKeyArt(resources)
    val serif: Typeface? = runCatching { ResourcesCompat.getFont(context, R.font.typewriter_serif) }.getOrNull()

    private val icShift = bmp(R.drawable.ic_shift)
    private val icBack = bmp(R.drawable.ic_backspace)
    // 30 दिसंबर 2026 (मालिक: वीडियो जैसा): Return पर पतली एक रेखा वाला ↩ (ऊपर दाएँ से नीचे, फिर बाएँ तीर) - मोटा खोखला नहीं
    private val icEnter = enterIcon()
    private fun enterIcon(): Bitmap {
        val w = 120; val h = 96
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 7f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val path = android.graphics.Path().apply {
            moveTo(104f, 10f); lineTo(104f, 58f); lineTo(16f, 58f)
            moveTo(40f, 34f); lineTo(16f, 58f); lineTo(40f, 82f)
        }
        Canvas(b).drawPath(path, p)
        return b
    }
    private val icEmoji = bmp(R.drawable.ic_emoji)

    val toolbarH = dp(TOOLBAR_DP).toInt()
    var chassisH = 0
        private set

    var page = DkPage.LETTERS
        set(v) { if (field != v) { field = v; rebuildKeys() } }
    var shift = Shift.OFF
        set(v) {
            if (field == v) return
            val wasShifted = field != Shift.OFF
            val wasLocked = field == Shift.LOCK
            field = v
            // 30 दिसंबर 2026 (मालिक, Part 3: "Shift चालू हो तो दबा और स्लेटी रहे"): ⇧ चालू (एक बार / ताला) = वीडियो वाली
            // ⇧ की typebar ([LOCK_BARS]) नीचे टिकी. पहले सिर्फ़ ताले पर.
            if (wasShifted != (v != Shift.OFF)) moveLock(if (v != Shift.OFF) 1f else 0f)
            if (wasLocked != (v == Shift.LOCK)) invalidate()
            // हिंदी वगैरह: ⇧ = दूसरे बटन (स्वर + बाकी व्यंजन), सिर्फ़ बड़े अक्षर नहीं
            if (lang.indic && page == DkPage.LETTERS && wasShifted != (v != Shift.OFF)) rebuildKeys() else refreshLabels()
        }
    /** 12 दिसंबर 2026 (मालिक: "KB2 में भाषा बदल पाए"): कीबोर्ड की भाषा - बटन + ऊपर "English ⌄" का नाम */
    var lang: com.dk.assistant.typewriter.TwLang = com.dk.assistant.typewriter.TwLang.EN
        set(v) { if (field != v) { field = v; langLabel.text = v.title + " ⌄"; themeBox.contentDescription = v.title; rebuildKeys() } }
    /** Enter पर लिखा काम (Search / Send / Done / Go / Next) - null = ↵ आइकन */
    var enterText: String? = null
        set(v) { field = v; refreshLabels() }

    val keys = ArrayList<TypewriterKeyView>()

    /** 17 दिसंबर 2026 (मालिक: "QWERTYUIOP प्रेस एंड होल्ड = 1, 2, 3"): लंबा दबाना चालू (⚙ पैनल) - बटन के कोने में संकेत भी */
    var longPress = true
        set(v) { if (field != v) { field = v; refreshLabels() } }

    /**
     * 14 दिसंबर 2026 (मालिक: "दो परत वाली थीम"): परत 1 = बटन की टोपी ([darkmatter] = काले गोल बटन, हल्के अक्षर; ⌫ लाल ही,
     * chassis cream ही). परत 2 = [darkMode] (Match Dark Mode): पूरा chassis + ऊपर की सुझाव-पट्टी गहरे, डंडियाँ / ⌫ साफ़ दिखें.
     */
    var darkmatter = false
        set(v) { if (field != v) { field = v; art.darkmatter = v; refreshLabels(); keys.forEach { it.ink = keyInk(); it.invalidate() } } }
    var darkMode = false
        set(v) {
            if (field == v) return
            field = v
            base.recycle(); rods.recycle(); top.recycle(); baseStrip.recycle()
            base = if (v) bmp(R.drawable.tw_chassis_base_dark) else plate(bmp(R.drawable.tw_chassis_base))
            rods = bmp(if (v) R.drawable.tw_chassis_rods_dark else R.drawable.tw_chassis_rods)
            top = bmp(if (v) R.drawable.tw_chassis_top_dark else R.drawable.tw_chassis_top)
            links.recycle(); links = DkRodLinks(top, rods, base); clearChains()
            baseColor = base.getPixel(base.width / 2, base.height - 2)
            baseStrip = strip(base)
            bg?.recycle(); bg = null
            applyBarColors()
            invalidate()
        }

    /** बटन के अक्षर का रंग (Darkmatter = हल्का) */
    private fun keyInk() = if (darkmatter) TypewriterKeyView.INK_LIGHT else TypewriterKeyView.INK
    /** ऊपर की पट्टी का लिखा (गहरी पट्टी = हल्का) */
    val barInk: Int get() = if (darkMode) TypewriterKeyView.INK_LIGHT else TypewriterKeyView.INK
    val barBg: Int get() = if (darkMode) TOOLBAR_BG_DARK else TOOLBAR_BG
    private val barDivider: Int get() = if (darkMode) DIVIDER_DARK else DIVIDER

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val chassisDst = RectF()
    private val chassisSrc = Rect()

    // ---- L2 ऊपर की पट्टी ----
    /** "English ⌄" - अभी की भाषा का नाम */
    val langLabel = TextView(context).apply {
        text = context.getString(R.string.dkkb_lang_en)
        setTextColor(TypewriterKeyView.INK)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        typeface = serif
        setPadding(dp(8f).toInt(), 0, 0, 0)
    }
    private val themeBox = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(ImageView(context).apply { setImageResource(R.drawable.ic_kb_theme); scaleType = ImageView.ScaleType.FIT_CENTER },
            LinearLayout.LayoutParams(dp(26f).toInt(), dp(26f).toInt()))
        addView(langLabel)
        setOnClickListener { listener.onTheme() }
        setOnLongClickListener { listener.onGlobeLong(); true }
        contentDescription = context.getString(R.string.dkkb_lang_en)
    }
    /** बीच की लहर (KB1 वाली ic_squiggle_line) - हर बटन पर हिलती */
    val coil = ImageView(context).apply {
        setImageResource(R.drawable.ic_squiggle_line)
        scaleType = ImageView.ScaleType.FIT_CENTER
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    /** बीच "DKAI" (typewriter_serif bold) + लहर */
    val brand = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        addView(TextView(context).apply {
            text = BRAND
            setTextColor(TypewriterKeyView.INK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = runCatching { ResourcesCompat.getFont(context, R.font.typewriter_serif_bold) }.getOrNull() ?: serif
            includeFontPadding = false
        })
        addView(coil, LinearLayout.LayoutParams(dp(SQUIGGLE_W_DP).toInt(), dp(SQUIGGLE_H_DP).toInt()).apply { leftMargin = dp(6f).toInt() })
        contentDescription = context.getString(R.string.dkkb_ai)
    }
    /** टाइप करते समय: अभी की पंक्ति का लिखा (बाएँ से, लंबा हो तो शुरू कटे) */
    val typed = TextView(context).apply {
        setTextColor(TypewriterKeyView.INK)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        typeface = serif
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.START
        visibility = INVISIBLE
        alpha = 0f
    }
    /** टाइपिंग में: 3 शब्द-सुझाव (बाएँ से, सबसे अच्छा पहला - गाढ़ा) */
    val sugViews: List<TextView> = List(SUG_SLOTS) { i ->
        TextView(context).apply {
            setTextColor(TypewriterKeyView.INK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            // 14 दिसंबर 2026: बायाँ = "लिखा हुआ" (सादा), बीच = सबसे अच्छा अनुमान (गाढ़ा)
            typeface = if (i == 1) Typeface.create(serif, Typeface.BOLD) else serif
            gravity = Gravity.CENTER
            maxLines = 1
            // 22 दिसंबर 2026 (मालिक: "सुझाव आधा दिखता है, पूरा दिखे"): "…" नहीं - लंबा शब्द = अक्षर छोटे ([fitSug])
            ellipsize = null
            setHorizontallyScrolling(false)
            isClickable = true
            addOnLayoutChangeListener { v, l, _, r, _, ol, _, or, _ -> if (r - l != or - ol) fitSug(v as TextView) }
            setOnClickListener {
                if (i == 0 && clipShown) listener.onClip()
                else text?.toString()?.takeIf { it.isNotEmpty() }?.let { w -> listener.onSuggestion(w) }
            }
            setOnLongClickListener {
                if (i == 0 && clipShown) listener.onClipLong()
                else text?.toString()?.takeIf { it.isNotEmpty() }?.let { w -> listener.onSuggestionLong(w) }
                true
            }
        }
    }
    /** 22 दिसंबर 2026 (मालिक: "हिंदी के 3-4 सुझाव हों"): Hinglish में चौथा खाना (बाकी समय छिपा - English में 3 बराबर खाने वैसे ही) */
    val sugMore = TextView(context).apply {
        setTextColor(TypewriterKeyView.INK)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        typeface = serif
        gravity = Gravity.CENTER
        maxLines = 1
        ellipsize = null
        isClickable = true
        visibility = GONE
        addOnLayoutChangeListener { v, l, _, r, _, ol, _, or, _ -> if (r - l != or - ol) fitSug(v as TextView) }
        setOnClickListener { text?.toString()?.takeIf { it.isNotEmpty() }?.let { w -> listener.onSuggestion(w) } }
        setOnLongClickListener { text?.toString()?.takeIf { it.isNotEmpty() }?.let { w -> listener.onSuggestionLong(w) }; true }
    }
    private var sugMoreDivider: android.view.View? = null

    /** लिखा खाने में पूरा समाए: [DkKbFit.sugSp] (16sp से 9sp तक छोटा) */
    private fun fitSug(v: TextView) {
        val avail = (v.width - v.paddingLeft - v.paddingRight - v.compoundDrawablePadding - (v.compoundDrawables[0]?.bounds?.width() ?: 0)).toFloat()
        val t = v.text?.toString().orEmpty()
        if (t.isEmpty() || avail <= 0f) { v.setTextSize(TypedValue.COMPLEX_UNIT_SP, DkKbFit.SUG_MAX_SP); return }
        val p = android.text.TextPaint(v.paint).apply { textSize = DkKbFit.SUG_MAX_SP * resources.displayMetrics.scaledDensity }
        val sp = DkKbFit.sugSp(p.measureText(t), avail)
        if (kotlin.math.abs(v.textSize - sp * resources.displayMetrics.scaledDensity) > 0.5f) v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    }
    private val sugDividers = ArrayList<android.view.View>()
    /** सुझावों की पट्टी (बीच में पतली खड़ी रेखाएँ = असली View, Canvas नहीं) */
    val sugBar = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        sugViews.forEachIndexed { i, t ->
            if (i > 0) addView(android.view.View(context).apply { setBackgroundColor(DIVIDER) }.also { sugDividers += it }, LinearLayout.LayoutParams(dp(1f).toInt(), dp(22f).toInt()))
            addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        addView(android.view.View(context).apply { setBackgroundColor(DIVIDER); visibility = GONE }.also { sugDividers += it; sugMoreDivider = it }, LinearLayout.LayoutParams(dp(1f).toInt(), dp(22f).toInt()))
        addView(sugMore, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        visibility = INVISIBLE
        alpha = 0f
    }
    /** अभी दिख रहे सुझाव (test) - क्लिप चिप नहीं गिनी जाती */
    val suggestions: List<String> get() = (sugViews.drop(if (clipShown) 1 else 0) + listOfNotNull(sugMore.takeIf { it.visibility == VISIBLE }))
        .map { it.text.toString() }.filter { it.isNotEmpty() }

    /** पहले खाने में 📋 चिप: [label] = छोटा लिखा, [thumb] = इमेज / स्क्रीनशॉट का छोटा चित्र */
    data class Clip(val label: String, val thumb: Bitmap? = null)

    /** अभी पहले खाने में क्लिप चिप है? */
    var clipShown = false
        private set

    private fun barIcon(res: Int, desc: Int, onTap: () -> Unit) = ImageView(context).apply {
        setImageResource(res); scaleType = ImageView.ScaleType.FIT_CENTER
        val p = dp(ICON_PAD_DP).toInt(); setPadding(p, p, p, p)
        contentDescription = context.getString(desc)
        setOnClickListener { onTap() }
    }
    val clearAll = barIcon(R.drawable.ic_kb1_clear_all, R.string.dkkb_clear_all) { listener.onClearAll() }
    val settings = barIcon(R.drawable.ic_kb1_settings, R.string.dkkb_settings) { listener.onSettings() }.apply {
        setOnLongClickListener { listener.onSettingsPanel(); true }
    }
    val ghost = barIcon(R.drawable.ic_kb1_ghost, R.string.dkkb_ghost) { listener.onGhost() }.apply {
        setOnLongClickListener { listener.onGhostLong(); true }
    }
    /** 22 दिसंबर 2026: 📋 = कॉपी की हुई चीज़ें (सब-मिटाओ के बाएँ, टाइपिंग में भी दिखता है) */
    val clipList = barIcon(R.drawable.ic_kb2_clipboard, R.string.dkkb_cliplist) { listener.onClipPanel() }

    /** Match Dark Mode: पट्टी का लिखा / रेखाएँ / काले आइकन हल्के (आइकन PNG वही, सिर्फ़ tint) */
    private fun applyBarColors() {
        val ink = barInk
        langLabel.setTextColor(ink)
        (brand.getChildAt(0) as? TextView)?.setTextColor(ink)
        typed.setTextColor(ink)
        sugViews.forEach { it.setTextColor(ink) }
        sugDividers.forEach { it.setBackgroundColor(barDivider) }
        val tint = if (darkMode) android.content.res.ColorStateList.valueOf(TypewriterKeyView.INK_LIGHT) else null
        sugMore.setTextColor(ink)
        for (v in listOf(clearAll, settings, ghost, clipList, coil)) v.imageTintList = tint
    }

    private val coilRot = SpringAnimation(coil, DynamicAnimation.ROTATION, 0f).apply {
        spring = SpringForce(0f).apply { stiffness = SpringForce.STIFFNESS_MEDIUM; dampingRatio = SpringForce.DAMPING_RATIO_HIGH_BOUNCY }
    }
    private val coilScale = SpringAnimation(coil, DynamicAnimation.SCALE_X, 1f).apply {
        spring = SpringForce(1f).apply { stiffness = SpringForce.STIFFNESS_MEDIUM; dampingRatio = SpringForce.DAMPING_RATIO_HIGH_BOUNCY }
    }
    private var wobbleSign = 1f

    init {
        setWillNotDraw(false)
        addView(themeBox); addView(brand); addView(typed); addView(sugBar); addView(clearAll); addView(settings); addView(ghost); addView(clipList)
    }

    /** अभी पट्टी में लिखा दिख रहा है? (बाएँ / बीच छिपे) */
    var typingShown = false
        private set

    /** टाइपिंग में छिपने वाले: बाएँ "English", बीच "DKAI", ⚙ (सब-मिटाओ और 👻 कभी नहीं) */
    val hideWhileTyping: List<android.view.View> get() = listOf(themeBox, brand, settings)

    /**
     * टाइपिंग की पट्टी. [t] खाली = सब (English, DKAI, ⚙) तुरंत वापस (बिना animation).
     * [sug] != null = लिखा नहीं, शब्द-सुझाव दिखें ([sugBar]); null = [t] लिखा दिखे (👻 का बोला / सब-मिटाओ की पुष्टि).
     * कुछ लिखा = English / DKAI / ⚙ धीरे से ग़ायब (FADE_MS) - सब-मिटाओ और 👻 रहते हैं.
     */
    fun showTyped(t: String, sug: List<String>? = null, clip: Clip? = null) {
        // 22 दिसंबर 2026: खाली ईमेल-खाने में भी सेव ईमेल ([sug]) दिखें
        if (t.isEmpty() && clip == null && sug.isNullOrEmpty()) {
            typed.animate().cancel(); sugBar.animate().cancel()
            typed.text = ""; typed.alpha = 0f; typed.visibility = INVISIBLE
            setSuggestions(emptyList(), null); sugBar.alpha = 0f; sugBar.visibility = INVISIBLE
            for (v in hideWhileTyping) { v.animate().cancel(); v.alpha = 1f; v.visibility = VISIBLE; v.isEnabled = true }
            if (typingShown) { typingShown = false; requestLayout() }
            return
        }
        val showOn: android.view.View; val showOff: android.view.View
        if (sug != null || clip != null) { setSuggestions(sug.orEmpty(), clip); typed.text = ""; showOn = sugBar; showOff = typed }
        else { typed.text = t; showOn = typed; showOff = sugBar }
        showOff.animate().cancel(); showOff.alpha = 0f; showOff.visibility = INVISIBLE
        if (showOn.visibility != VISIBLE) {
            showOn.visibility = VISIBLE
            if (typingShown) showOn.alpha = 1f else showOn.animate().alpha(1f).setDuration(FADE_MS).start()
        }
        if (typingShown) return
        typingShown = true
        requestLayout()
        for (v in hideWhileTyping) {
            v.isEnabled = false
            v.animate().alpha(0f).setDuration(FADE_MS).withEndAction { if (typingShown) v.visibility = INVISIBLE }.start()
        }
    }

    private fun setSuggestions(list: List<String>, clip: Clip?) {
        clipShown = clip != null
        val words = if (clip != null) list.take(SUG_SLOTS - 1) else list
        sugViews.forEachIndexed { i, v ->
            if (i == 0 && clip != null) {
                v.text = CLIP_MARK + clip.label
                v.contentDescription = context.getString(R.string.dkkb_clip_paste, clip.label)
                v.isEnabled = true
                val d = clip.thumb?.let { b ->
                    android.graphics.drawable.BitmapDrawable(resources, b).apply { val s = dp(CLIP_THUMB_DP).toInt(); setBounds(0, 0, s * b.width / maxOf(1, b.height), s) }
                }
                v.setCompoundDrawables(d, null, null, null)
                v.compoundDrawablePadding = dp(4f).toInt()
                return@forEachIndexed
            }
            if (i == 0) v.setCompoundDrawables(null, null, null, null)
            val w = words.getOrNull(if (clip != null) i - 1 else i).orEmpty()
            v.text = w
            v.contentDescription = w
            v.isEnabled = w.isNotEmpty()
        }
        // 22 दिसंबर 2026: Hinglish = चौथा खाना; लंबा (ईमेल) = ज़्यादा चौड़ा खाना ([DkKbFit.sugWeight]) + अक्षर छोटे ([fitSug])
        val extra = words.getOrNull(if (clip != null) SUG_SLOTS - 1 else SUG_SLOTS).orEmpty()
        sugMore.text = extra; sugMore.contentDescription = extra
        val more = if (extra.isNotEmpty()) VISIBLE else GONE
        if (sugMore.visibility != more) { sugMore.visibility = more; sugMoreDivider?.visibility = more }
        for (v in sugViews + sugMore) {
            val lp = v.layoutParams as? LinearLayout.LayoutParams ?: continue
            val wt = if (v === sugViews[0] && clip != null) 1f else DkKbFit.sugWeight(v.text?.toString().orEmpty())
            if (lp.weight != wt) { lp.weight = wt; v.layoutParams = lp }
            fitSug(v)
        }
    }

    /**
     * 👻 सुनते समय का हिलना-डुलना: ऊपर-नीचे तैरना + दाएँ-बाएँ झूलना (असली PNG पर, लगातार ~60 fps).
     * अपना छोटा loop (ObjectAnimator नहीं) - फ़ोन में "animation बंद" हो तब भी भूत हिलता दिखे कि सुन रहा है.
     */
    private var ghostStart = 0L
    private var ghostLoop = false
    private val ghostAnim = object : Runnable {
        override fun run() {
            if (!ghostOn) { ghostLoop = false; return }
            val t = (android.os.SystemClock.uptimeMillis() - ghostStart).toDouble()
            ghost.translationY = -dp(GHOST_FLOAT_DP) * kotlin.math.sin(2 * Math.PI * t / GHOST_FLOAT_MS).toFloat()
            ghost.rotation = GHOST_SWAY * kotlin.math.sin(2 * Math.PI * t / GHOST_SWAY_MS).toFloat()
            ghost.postDelayed(this, GHOST_FRAME_MS)
        }
    }

    /** 👻 सुन रहा है: हल्की लाल छन्नी + हिलना-डुलना; बंद = अपनी जगह, सामान्य */
    var ghostOn = false
        set(v) {
            if (field == v) return
            field = v
            ghost.removeCallbacks(ghostAnim)
            if (v) {
                ghost.setColorFilter(GHOST_ON, android.graphics.PorterDuff.Mode.SRC_ATOP)
                ghostStart = android.os.SystemClock.uptimeMillis()
                ghostLoop = true
                ghost.post(ghostAnim)
            } else {
                ghostLoop = false
                ghost.clearColorFilter()
                ghost.translationY = 0f; ghost.rotation = 0f; ghost.scaleX = 1f; ghost.scaleY = 1f
            }
        }

    /** अभी 👻 हिल रहा है? (test) */
    val ghostAnimating: Boolean get() = ghostOn && ghostLoop

    /** बोलने की ज़ोर (rms) पर भूत थोड़ा फूले */
    fun ghostLevel(rms: Float) {
        if (!ghostOn) return
        val s = 1f + (rms.coerceIn(0f, 10f) / 10f) * 0.18f
        ghost.scaleX = s; ghost.scaleY = s
    }

    /** ⚙ पैनल की सेटिंग: अक्षर का साइज़ (%), कीबोर्ड की ऊँचाई (%), कंपन */
    var letterPct = 100
        set(v) { field = v; keys.forEach { it.textScale = v / 100f } }
    var heightPct = 100
        set(v) { if (field != v) { field = v; requestLayout() } }
    /** 13 दिसंबर 2026: बटन का साइज़ 85-115% - सिर्फ़ बटन, chassis / कीबोर्ड की ऊँचाई नहीं बदलती */
    var keyPct = 100
        set(v) { val c = v.coerceIn(DkKbLayout.KEYS_MIN, DkKbLayout.KEYS_MAX); if (field != c) { field = c; rebuildKeys() } }

    /**
     * 30 दिसंबर 2026 (मालिक: "Keyboard Size slider 100%-197%... पूरा कीबोर्ड एक ही scale से; ऊपर की पट्टी हमेशा पूरी
     * चौड़ाई"): chassis + रॉड + बटन + परछाईं एक ही block, स्क्रीन के बीच में. 197 = वीडियो जैसा (फ़ोन पर शुरू से),
     * 100 = लगभग आधी चौड़ाई. ऊँचाई उसी अनुपात में - बटन कभी पिचके नहीं.
     */
    var sizePct = DkKbLayout.SIZE_MAX
        set(v) { val c = v.coerceIn(DkKbLayout.SIZE_MIN, DkKbLayout.SIZE_MAX); if (field != c) { field = c; bg?.recycle(); bg = null; requestLayout() } }

    /** chassis block की चौड़ाई / पूरी चौड़ाई (चौड़े रूप में 1) */
    val fit get() = if (wide) 1f else DkKbLayout.fit(sizePct)
    /** chassis block की चौड़ाई (px) */
    val chassisW get() = width * fit
    /** chassis block का बायाँ किनारा (px) */
    val chassisX get() = (width - chassisW) / 2f
    var vibrate = true
        set(v) { field = v; keys.forEach { it.isHapticFeedbackEnabled = v } }

    /**
     * भूत ने अक्षर टाइप किया: वही बटन सच में दबे (उँगली जैसा - नीचे जाना, आवाज़, कंपन, लहर) और [GHOST_TAP_MS] बाद
     * स्प्रिंग से वापस. बटन का काम दोबारा नहीं होता (अक्षर सेवा पहले ही लिख चुकी). true = बटन मिला.
     */
    fun ghostTap(ch: String): Boolean {
        val k = ghostKey(ch) ?: return false
        k.press()
        k.postDelayed({ k.release(fire = false) }, GHOST_TAP_MS)
        return true
    }

    fun ghostKey(ch: String): TypewriterKeyView? =
        keys.firstOrNull { it.key.action == DkAction.CHAR && it.key.label.equals(ch, ignoreCase = true) }
            ?: when (ch) {
                " " -> keys.firstOrNull { it.key.action == DkAction.SPACE }
                "\n" -> keys.firstOrNull { it.key.action == DkAction.ENTER }
                else -> null
            }

    /** हर बटन पर ऊपर का स्प्रिंग थोड़ा दबकर-हिलकर वापस (घोस्ट मोड वाली कुंडली) */
    fun wobbleCoil() {
        wobbleSign = -wobbleSign
        coilRot.setStartVelocity(wobbleSign * COIL_SPIN).start()
        coilScale.setStartVelocity(-COIL_SQUEEZE).start()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val screenH = resources.displayMetrics.heightPixels
        val nowWide = isWideScreen()
        if (nowWide != wide) { wide = nowWide; bg?.recycle(); bg = null; if (width > 0) post { rebuildKeys() } }
        chassisH = if (wide) (DkKbLayout.wideChassisH(w.toFloat(), screenH * MAX_CHASSIS_OF_SCREEN) * heightPct / 100f).toInt()
        else (minOf(w * DkKbLayout.fit(sizePct) * DkKbLayout.CHASSIS_ASPECT, screenH * MAX_CHASSIS_OF_SCREEN) * heightPct / 100f).toInt()
        val h = toolbarH + chassisH
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            c.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(toolbarH, MeasureSpec.AT_MOST))
        }
        setMeasuredDimension(w, h)
    }

    /**
     * 15 दिसंबर 2026 (मालिक: "सिर्फ़ Landscape और Tablet ठीक करो, Phone Portrait 100% वैसा ही"):
     * true = फ़ोन लेटा या टैबलेट -> रॉड वाली chassis फ़ोटो नहीं (खिंचकर बिगड़ती थी), सिर्फ़ उसी प्लेट का सादा रंग
     * ([baseColor]); बाएँ QWERTY, दाएँ नंबर-पैड ([DkKbLayout.wideCells]). false = पुराना रास्ता, एक लाइन भी अलग नहीं.
     */
    var wide = false
        private set

    /** test: फ़ोन लेटा / टैबलेट ज़बरदस्ती (null = स्क्रीन से) */
    internal var forceWide: Boolean? = null
        set(v) { field = v; requestLayout() }

    private fun isWideScreen(): Boolean {
        forceWide?.let { return it }
        val c = resources.configuration
        return DkKbLayout.wide(c.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE, c.smallestScreenWidthDp)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildKeys()
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val side = dp(12f).toInt()
        val tb = toolbarH
        themeBox.measure(MeasureSpec.makeMeasureSpec(w / 2, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(tb, MeasureSpec.EXACTLY))
        themeBox.layout(side, 0, side + themeBox.measuredWidth, tb)
        // दाएँ से: 👻 | ⚙ | सब-मिटाओ (हर एक पट्टी जितना ऊँचा, थोड़ा कम चौड़ा)
        // 22 दिसंबर 2026: 4 बटन (📋 जुड़ा) - बीच का "DKAI" बीच में ही रहे: जगह कम हो तो बटन थोड़े पतले (ICON_MIN_W तक)
        brand.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(tb, MeasureSpec.EXACTLY))
        val room = (w - side - (w + brand.measuredWidth) / 2 - dp(6f).toInt()) / 4
        val iw = room.coerceIn((tb * ICON_MIN_W).toInt(), (tb * ICON_W).toInt())
        val pad = minOf(dp(ICON_PAD_DP).toInt(), (iw * 0.27f).toInt())
        for (v in listOf(ghost, settings, clearAll, clipList)) if (v.paddingLeft != pad) v.setPadding(pad, pad, pad, pad)
        ghost.layout(w - side - iw, 0, w - side, tb)
        settings.layout(w - side - 2 * iw, 0, w - side - iw, tb)
        // 14 दिसंबर 2026 (मालिक: "सब हटें तो कट वाला निशान 👻 के पास हो जाए, बहुत दूर हो जाता है"):
        // टाइपिंग में ⚙ छिपता है = सब-मिटाओ खिसककर ठीक 👻 के बगल में (हल्का slide), खाली = वापस अपनी जगह
        val clearSlot = if (typingShown) 2 else 3
        val oldLeft = clearAll.left
        clearAll.layout(w - side - clearSlot * iw, 0, w - side - (clearSlot - 1) * iw, tb)
        if (oldLeft != 0 && oldLeft != clearAll.left && isAttachedToWindow) {
            clearAll.animate().cancel()
            clearAll.translationX = (oldLeft - clearAll.left).toFloat()
            clearAll.animate().translationX(0f).setDuration(FADE_MS).start()
        }
        val oldClip = clipList.left
        clipList.layout(w - side - (clearSlot + 1) * iw, 0, w - side - clearSlot * iw, tb)
        if (oldClip != 0 && oldClip != clipList.left && isAttachedToWindow) {
            clipList.animate().cancel()
            clipList.translationX = (oldClip - clipList.left).toFloat()
            clipList.animate().translationX(0f).setDuration(FADE_MS).start()
        }
        brand.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(tb, MeasureSpec.EXACTLY))
        val bw = brand.measuredWidth
        // बीच में; बाएँ / दाएँ बटनों से टकराए तो उनके बीच की खाली जगह के बीच
        var bl = (w - bw) / 2
        val minL = side + themeBox.measuredWidth + dp(6f).toInt(); val maxR = w - side - 4 * iw - dp(6f).toInt()
        if (bl < minL || bl + bw > maxR) bl = (minL + maxR - bw) / 2
        brand.layout(bl, 0, bl + bw, tb)
        // टाइपिंग में सिर्फ़ ⚙ छिपता है - लिखा / सुझाव सब-मिटाओ तक
        val tr = w - side - (clearSlot + 1) * iw - dp(4f).toInt()
        for (v in listOf(typed, sugBar)) {
            v.measure(MeasureSpec.makeMeasureSpec(maxOf(0, tr - side), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(tb, MeasureSpec.EXACTLY))
            v.layout(side, 0, tr, tb)
        }
        for (k in keys) {
            val c = k.cell
            k.measure(MeasureSpec.makeMeasureSpec(c.w.toInt(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(c.h.toInt(), MeasureSpec.EXACTLY))
            k.layout(c.left.toInt(), c.top.toInt(), c.right.toInt(), c.bottom.toInt())
        }
    }

    /**
     * 12 दिसंबर 2026 (मालिक: "लैग न करे"): पूरा पीछे का हिस्सा (chassis फ़ोटो + नीचे की पट्टी + मुलायम जोड़ + ऊपर की पट्टी)
     * एक बार इसी नाप की एक तस्वीर में - हर बटन दबने पर सिर्फ़ एक सीधा blit, बड़ी फ़ोटो दोबारा scale नहीं होती.
     */
    private var bg: Bitmap? = null

    private fun buildBackground(w: Int, h: Int): Bitmap? {
        if (w <= 0 || h <= 0) return null
        val b = runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
        paintBackground(Canvas(b), w.toFloat(), h.toFloat())
        return b
    }

    private fun paintBackground(canvas: Canvas, w: Float, h: Float) {
        canvas.drawColor(baseColor)
        if (wide) {
            // लेटा / टैबलेट: रॉड-फ़ोटो नहीं, सिर्फ़ प्लेट का वही सादा रंग; ऊपर की पट्टी वैसी ही
            paint.color = barBg
            canvas.drawRect(0f, 0f, w, toolbarH.toFloat(), paint)
            paint.color = barDivider
            canvas.drawRect(0f, toolbarH - dp(1f), w, toolbarH.toFloat(), paint)
            return
        }
        // L1: chassis (डंडियों के बिना) + डंडियाँ आराम की जगह पर = असली फ़ोटो जैसा
        chassisSrc.set(0, 0, base.width, base.height)
        chassisDst.set(chassisX, toolbarH.toFloat(), chassisX + chassisW, (toolbarH + chassisH).toFloat())
        canvas.drawBitmap(base, chassisSrc, chassisDst, paint)
        canvas.drawBitmap(rods, chassisSrc, chassisDst, paint)
        canvas.drawBitmap(top, chassisSrc, chassisDst, paint)
        // (नीचे की पट्टी हटी - chassis फ़ोटो ही नीचे के किनारे तक; h से नीचे कुछ बचा तो baseColor)
        if (h > toolbarH + chassisH) {
            chassisDst.set(0f, (toolbarH + chassisH).toFloat(), w, h)
            canvas.drawBitmap(baseStrip, null, chassisDst, paint)
        }
        // L2: off-white (गहरे में गहरी) पट्टी + रेखा
        paint.color = barBg
        canvas.drawRect(0f, 0f, w, toolbarH.toFloat(), paint)
        paint.color = barDivider
        canvas.drawRect(0f, toolbarH - dp(1f), w, toolbarH.toFloat(), paint)
    }

    // ---- 17 दिसंबर 2026: लंबा दबाने के विकल्प - बटन के ठीक ऊपर एक पट्टी (Gboard जैसी), उँगली खिसकाकर चुनो, छोड़ो = लिखो
    /** खुले विकल्प (खाली = बंद) */
    var popup: List<String> = emptyList()
        private set
    /** चुना हुआ विकल्प */
    var popupSel = 0
        private set
    private var popupKey: TypewriterKeyView? = null
    val popupRect = RectF()
    private var popupCell = 0f
    private val popupBox = android.graphics.drawable.GradientDrawable()
    private val popupSelBox = android.graphics.drawable.GradientDrawable()
    private val popupText = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val popupTmp = RectF()
    private val screenXY = IntArray(2)

    /** इस बटन के लंबा-दबाने वाले विकल्प (पन्ना / भाषा / पंक्ति में जगह के हिसाब से) */
    fun longOptions(v: TypewriterKeyView): List<String> {
        if (!longPress) return emptyList()
        val col = keys.filter { it.cell.row == v.cell.row }.indexOf(v)
        return DkKbLayout.longPress(v.key, page, lang, v.cell.row, col, shift != Shift.OFF)
    }

    override fun onLongPress(v: TypewriterKeyView): Boolean {
        val opts = longOptions(v)
        if (opts.isEmpty()) return false
        popup = opts; popupSel = 0; popupKey = v
        val body = v.bodyRect()
        popupCell = v.diameter * POPUP_CELL
        val h = v.diameter * POPUP_H
        val w = popupCell * opts.size + dp(POPUP_PAD_DP) * 2
        val cx = v.left + body.centerX()
        val l = (cx - popupCell / 2f - dp(POPUP_PAD_DP)).coerceIn(dp(2f), maxOf(dp(2f), width - w - dp(2f)))
        val t = (v.top + v.translationY + body.top - h - dp(POPUP_GAP_DP)).coerceAtLeast(0f)
        popupRect.set(l, t, l + w, t + h)
        listener.onLongOpen()
        invalidate()
        return true
    }

    override fun onLongMove(v: TypewriterKeyView, x: Float) {
        if (popup.isEmpty()) return
        getLocationOnScreen(screenXY)
        val i = ((x - screenXY[0] - popupRect.left - dp(POPUP_PAD_DP)) / popupCell).toInt().coerceIn(0, popup.size - 1)
        if (i != popupSel) { popupSel = i; invalidate() }
    }

    override fun onLongUp(v: TypewriterKeyView, commit: Boolean) {
        val opts = popup
        val sel = popupSel
        closePopup()
        if (commit && sel in opts.indices) listener.onKey(DkKey(opts[sel]), opts[sel])
    }

    private fun closePopup() {
        if (popup.isEmpty() && popupKey == null) return
        popup = emptyList(); popupKey = null; popupSel = 0
        invalidate()
    }

    /** test / preview: विकल्प चुनना (उँगली खिसकाए बिना) */
    internal fun selectPopupForShot(i: Int) { if (i in popup.indices) { popupSel = i; invalidate() } }

    private fun drawPopup(canvas: Canvas) {
        val k = popupKey ?: return
        if (popup.isEmpty()) return
        val r = dp(POPUP_RADIUS_DP)
        // पट्टी = GradientDrawable (बटन के चित्र नहीं, सिर्फ़ एक सादा डिब्बा)
        popupBox.cornerRadius = r
        popupBox.setColor(if (darkMode) TOOLBAR_BG_DARK else TOOLBAR_BG)
        popupBox.setStroke(dp(1f).toInt().coerceAtLeast(1), POPUP_EDGE)
        popupBox.setBounds(popupRect.left.toInt(), popupRect.top.toInt(), popupRect.right.toInt(), popupRect.bottom.toInt())
        popupBox.draw(canvas)
        popupText.typeface = serif
        popupText.textSize = k.diameter * POPUP_TEXT
        val fm = popupText.fontMetrics
        val ink = if (darkMode) TypewriterKeyView.INK_LIGHT else TypewriterKeyView.INK
        for ((i, o) in popup.withIndex()) {
            val l = popupRect.left + dp(POPUP_PAD_DP) + i * popupCell
            popupTmp.set(l + dp(2f), popupRect.top + dp(4f), l + popupCell - dp(2f), popupRect.bottom - dp(4f))
            if (i == popupSel) {
                popupSelBox.cornerRadius = r * 0.8f
                popupSelBox.setColor(POPUP_SEL)
                popupSelBox.setBounds(popupTmp.left.toInt(), popupTmp.top.toInt(), popupTmp.right.toInt(), popupTmp.bottom.toInt())
                popupSelBox.draw(canvas)
            }
            popupText.color = if (i == popupSel) Color.WHITE else ink
            canvas.drawText(o, popupTmp.centerX(), popupTmp.centerY() - (fm.ascent + fm.descent) / 2f, popupText)
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        drawPopup(canvas)
    }

    // ---- 17 दिसंबर 2026: Space पर खिसकाकर cursor, ⌫ से बाएँ खिसकाकर पूरे शब्द (Gboard: gesture cursor / gesture delete)
    private var cursorAt = 0
    override fun onSlide(v: TypewriterKeyView, total: Int) {
        if (v.key.action == DkAction.SPACE) {
            val d = total - cursorAt
            cursorAt = total
            if (d != 0) listener.onCursor(d)
        } else listener.onDeleteWords(total)
    }

    override fun onSlideEnd(v: TypewriterKeyView, commit: Boolean) {
        if (v.key.action == DkAction.SPACE) cursorAt = 0 else listener.onDeleteWordsEnd(commit)
    }

    override fun onKeyUp(v: TypewriterKeyView) = listener.onKeyUp(v.key)

    override fun onDraw(canvas: Canvas) {
        var b = bg
        if (b == null || b.width != width || b.height != height) { b?.recycle(); b = buildBackground(width, height); bg = b }
        if (b != null) canvas.drawBitmap(b, 0f, 0f, null) else paintBackground(canvas, width.toFloat(), height.toFloat())
        drawMovingRods(canvas)
        drawPressShadows(canvas)
    }

    // ---- 14 दिसंबर 2026 (मालिक: "रॉड नीचे आए, सिर्फ़ वायर; दबाए रखो तो नीचे ही रहे; ऊपर का खाना वहीं, खाली दिखे") ----
    // हर बटन = 17 typebar में से एक (बाएँ से दाएँ उसी हिसाब से). डंडी की दूरी = उसी बटन का नीचे जाना (translationY) -
    // एक ही animation, इसलिए बटन और डंडी हर frame साथ: तेज़ नीचे, दबाए रखो = नीचे टिकी, छोड़ो = स्प्रिंग से उछलकर ऊपर.
    // Space = नीचे के दोनों स्प्रिंग-ब्रैकेट साथ नीचे. सिर्फ़ bitmap blit (GPU), कोई नई allocation नहीं.
    private val rodSrc = Rect()
    private val rodDst = RectF()
    private val rodOff = FloatArray(BAR_X.size)

    /** इस बटन की typebar (0..16); Space = -1 (नीचे के स्प्रिंग) */
    fun barFor(k: TypewriterKeyView): Int {
        if (k.key.action == DkAction.SPACE) return SPRING_BAR
        if (width <= 0) return 0
        // 29 दिसंबर 2026: वीडियो जैसी typebar ([barsFor]) - पहली
        if (chassisH > 0 && !wide) videoBars(k.key, k.cell.row, charIndex(k))?.let { return it[0] }
        // 17 दिसंबर 2026 (मालिक: "जो रोड E के साथ ऊपर कनेक्ट है, वही नीचे आना चाहिए"): बटन की अपनी रॉड के ठीक ऊपर से
        // गुज़रती typebar में से बटन के सबसे पास वाली एक - बाकी पड़ोसी typebar अपनी जगह
        if (chassisH > 0 && !wide) {
            val mine = chainsFor(k)
            if (mine.isNotEmpty()) {
                val cx = keyChassis(k)[0]
                var best = -1; var bd = Float.MAX_VALUE
                for (i in BAR_X.indices) {
                    // 17 दिसंबर 2026: रॉड सचमुच typebar तक ऊपर पहुँचे (z / x / c की रॉड s / d / f के नीचे से शुरू होती है -
                    // पहले उसी x पर होने भर से z भी s की typebar खींचता था, एक typebar = दो अक्षर)
                    if (mine.none { links.chains[it].t <= BAR_BOTTOM && BAR_X[i] in links.chains[it].l..links.chains[it].r }) continue
                    val d = kotlin.math.abs(BAR_X[i] - cx)
                    if (d < bd) { bd = d; best = i }
                }
                if (best >= 0) return best
            }
            // 17 दिसंबर 2026 (मालिक: "हर एक बटन का काम ऊपर एक ही जो रॉड है, उसका वही रखना चाहिए, ना कि अलग-अलग"): जड़ -
            // किनारे के बटन (q, w, a, o, p, l, ⌫, Enter...) की अपनी रॉड के ऊपर कोई typebar नहीं, फिर भी उन्हें सबसे पास की
            // (किसी दूसरे खाने की) typebar दे दी जाती थी - q दबाओ तो s वाली रॉड हिलती. अब ऐसे बटन की सिर्फ़ अपनी रॉड.
            return NO_BAR
        }
        val f = ((k.cell.artCx / width - KEY_X0) / (KEY_X1 - KEY_X0)).coerceIn(0f, 1f)
        return Math.round(f * (BAR_X.size - 1))
    }

    /**
     * 17 दिसंबर 2026 (मालिक: "स्पेस दबाता हूँ तो नीचे तो आता है लेकिन आधा... ऊपर का खांचा नीचे नहीं आता"): जड़ - Space पर
     * सिर्फ़ नीचे की छड़ + उससे जुड़ी कड़ियाँ हिलती थीं, उन कड़ियों के ऊपर खांचे तक जाती typebar अपनी जगह रह जाती थी (रॉड आधी
     * कटी दिखती थी). अब छड़ से जुड़ी हर कड़ी के ऊपर की typebar भी Space जितनी नीचे - खांचे से छड़ तक पूरी रॉड एक साथ.
     */
    private var spaceCache: IntArray? = null
    private var spaceBarCache: List<Int>? = null
    private fun clearChains() { keyChains.clear(); spaceCache = null; spaceBarCache = null }

    internal fun spaceBars(): List<Int> {
        if (width <= 0 || chassisH <= 0 || wide) return emptyList()
        chainsFor(keys.firstOrNull() ?: return emptyList())
        spaceBarCache?.let { return it }
        val rods = spaceChains().map { links.chains[it] }
        return BAR_X.indices.filter { i -> rods.any { BAR_X[i] in it.l..it.r } }.also { spaceBarCache = it }
    }

    /**
     * 17 दिसंबर 2026 (मालिक: "स्पेस वाले को दो रॉड से कनेक्ट करके रखो, स्पेस दबाए तो दो ही रॉड ऊपर का नीचे आए... ऊपर का सिर्फ
     * दो ही रॉड बचता है, बाकी सब नीचे आता है"): जड़ - Space पर छड़ से जुड़ी हर कड़ी (x, r, c, v, b, u, n... 22 कड़ियाँ) और
     * उनकी 15 typebar नीचे आती थीं. अब Space सिर्फ़ अपनी दो लंबी डंडियाँ ([DkRodLinks.Chain.spaceRod]) - खांचे से छड़ तक.
     */
    internal fun spaceChains(): IntArray {
        if (width <= 0 || chassisH <= 0 || wide) return IntArray(0)
        chainsFor(keys.firstOrNull() ?: return IntArray(0))
        spaceCache?.let { return it }
        return links.chains.indices.filter { links.chains[it].spaceRod }.toIntArray().also { spaceCache = it }
    }

    /**
     * 17 दिसंबर 2026 (मालिक: "Shift/Caps Lock: the 2 leftmost steel rods plunge 15%-20% and STAY LOCKED, toggled OFF =
     * spring back to 0%"): Caps Lock का ताला (0 = खुला, 1 = दोनों रॉड नीचे टिकीं). नीचे 45ms, ऊपर 90ms - बटन जैसा.
     */
    var lockLevel = 0f
        private set
    private val lockAnim = android.animation.ValueAnimator().apply {
        addUpdateListener { lockLevel = it.animatedValue as Float; invalidate() }
    }

    private fun moveLock(to: Float) {
        lockAnim.cancel()
        if (!isAttachedToWindow || android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) { lockLevel = to; invalidate(); return }
        val down = to > lockLevel
        lockAnim.setFloatValues(lockLevel, to)
        lockAnim.duration = if (down) TypewriterKeyView.ROD_DOWN_MS else TypewriterKeyView.ROD_UP_MS
        lockAnim.interpolator = if (down) TypewriterKeyView.ROD_DOWN_EASE else TypewriterKeyView.ROD_UP_EASE
        lockAnim.start()
    }

    /** preview / test: ताला बिना animation के */
    internal fun lockForShot(on: Boolean) { lockAnim.cancel(); lockLevel = if (on) 1f else 0f; invalidate() }

    /**
     * पूरी दबी रॉड इतनी नीचे (px). 17 दिसंबर 2026 (मालिक, दूसरी बार: "रॉड होल में से बाहर निकल गया... गैप से बाहर नहीं
     * आना चाहिए, गैप के एंड तक रहना चाहिए... जितना पहले आता था उतना ही"): जड़ - ऊँचाई का 17.5% (59 chassis px) रखा था,
     * पर ऊपर का खांचा सिर्फ़ [SLOT_TOP]..[SLOT_BOTTOM] है और रॉड का हुक [ROD_HOOK_TOP] पर - हुक 39 → 98 = खांचे से बाहर,
     * ऊपर पूरा खांचा खाली. अब पहले जितना ([ROD_DROP_PX], 7dp के बराबर) - हुक खांचे के अंदर ही रहता है.
     */
    fun rodTravel(): Float = if (chassisH <= 0) 0f else ROD_DROP_PX * chassisH / base.height.toFloat()

    /**
     * 29 दिसंबर 2026 (मालिक: "वीडियो में देखो कौन सा बटन टिपता है तो कौन सा रॉड नीचे आता है... सेम टू सेम"): वीडियो की
     * frame-by-frame जाँच - ऊपर के 17 खांचों में बटन की typebar उल्टी तरफ़ (बायाँ बटन = दाईं typebar): q16 w14 e12 ... p0.
     * Shift / ⌫ / Return / '.' कई typebar साथ खींचते हैं, और दो बटन एक typebar बाँट सकते हैं - बिल्कुल वीडियो जैसा.
     * Space = नीचे के स्प्रिंग + अपनी दो डंडियाँ ([spaceBars]). 123 / ABC / सिम्बल पन्ने = उसी पंक्ति-खाने के अक्षर की typebar.
     */
    fun barsFor(k: TypewriterKeyView): IntArray {
        if (k.key.action == DkAction.SPACE) return spaceBars().toIntArray()
        if (wide || chassisH <= 0) return barFor(k).let { if (it >= 0) intArrayOf(it) else IntArray(0) }
        videoBars(k.key, k.cell.row, charIndex(k))?.let { return it }
        return barFor(k).let { if (it >= 0) intArrayOf(it) else IntArray(0) }
    }

    /** पंक्ति में यह कौन सा अक्षर-बटन है (सिर्फ़ CHAR गिने जाते हैं) */
    private fun charIndex(k: TypewriterKeyView): Int {
        var i = 0
        for (o in keys) {
            if (o.cell.row != k.cell.row || o.key.action != DkAction.CHAR) continue
            if (o === k) return i
            i++
        }
        return -1
    }

    /** typebar [i] अभी कितनी नीचे (px) - test / preview */
    fun barOffset(i: Int): Float {
        var f = if (i in LOCK_BARS) lockLevel else 0f
        for (k in keys) if (i in barsFor(k)) f = maxOf(f, k.rod)
        return f * rodTravel()
    }

    private fun drawMovingRods(canvas: Canvas) {
        if (chassisH <= 0 || width <= 0 || wide) return
        java.util.Arrays.fill(rodOff, 0f)
        val travel = rodTravel()
        var spring = 0f
        for (k in keys) {
            val t = k.translationY
            val r = k.rod * travel
            if (t <= 0.01f && r <= 0.01f) continue
            val i = barFor(k)
            if (i == SPRING_BAR) {
                spring = maxOf(spring, t)
                for (j in spaceBars()) rodOff[j] = maxOf(rodOff[j], r)
                continue
            }
            // 29 दिसंबर 2026: वीडियो जैसी typebar ([barsFor]) - दूरी [rodTravel] (खांचे के अंदर), अपने animator पर
            for (j in barsFor(k)) rodOff[j] = maxOf(rodOff[j], r)
        }
        // Caps Lock: सबसे बाएँ की दो typebar नीचे टिकी रहें, बाकी अक्षर अपनी-अपनी रॉड से पहले जैसे
        for (i in LOCK_BARS) rodOff[i] = maxOf(rodOff[i], lockLevel * travel)
        val sx = chassisW / base.width.toFloat()
        val sy = chassisH / base.height.toFloat()
        // 30 दिसंबर 2026: chassis block बीच में ([chassisX]) - नीचे का सब chassis के अपने नाप में
        canvas.save()
        canvas.translate(chassisX, 0f)
        for (i in BAR_X.indices) {
            val o = rodOff[i]
            if (o <= 0.01f) continue
            moveRect(canvas, colLeft(i), colRight(i), o, sx, sy)
        }
        if (spring > 0.01f) for (r in SPRING_X) moveShaft(canvas, r[0], r[1], spring, sx, sy)
        drawChains(canvas, spring, sx, sy)
        canvas.restore()
    }

    // ---- 17 दिसंबर 2026 (मालिक: "KB2 में रॉड का काम शुरू करो, जुड़ी पूरी कड़ी साथ नीचे आए") ----
    // पहले सिर्फ़ typebar नीचे आती थी, ऊपर की धातु (टोपी, लीवर, जोड़) कभी नहीं हिलती थी. अब बटन दबाओ = उसकी टोपी की
    // पूरी कड़ी नीचे: बटन के पास पूरी [TypewriterKeyView.translationY], दूर के जोड़ों पर थोड़ी कम (वहाँ खिंचाव = लगे कि
    // जोड़ से खिसक रही है). Space = नीचे की छड़ से जुड़ी सब कड़ियाँ साथ नीचे खिंचती हैं. प्लेट कभी नहीं खिंचती.
    private val keyChains = HashMap<TypewriterKeyView, IntArray>()
    private var keyChainsW = 0
    private val holeSrc = Rect()
    private val holeDst = RectF()
    private val maskPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val tintPaint = Paint()
    private val meshPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    /** बटन की टोपी किन कड़ियों की (index [links].chains में) - test / preview भी */
    internal fun chainsFor(k: TypewriterKeyView): IntArray {
        if (width <= 0 || chassisH <= 0 || wide) return IntArray(0)
        if (keyChainsW != width * 31 + chassisH * 7 + sizePct) { clearChains(); keyChainsW = width * 31 + chassisH * 7 + sizePct }
        if (keyChains.isEmpty()) assignChains()
        return keyChains[k] ?: IntArray(0)
    }

    /** chassis px में बटन का बीच (x, y) */
    internal fun keyChassis(k: TypewriterKeyView): FloatArray {
        val sx = chassisW / base.width.toFloat(); val sy = chassisH / base.height.toFloat()
        return floatArrayOf((k.cell.artCx - chassisX) / sx, (k.cell.cy - toolbarH) / sy)
    }

    private fun assignChains() {
        val sx = chassisW / base.width.toFloat()
        for (k in keys) {
            if (k.key.action == DkAction.SPACE) { keyChains[k] = IntArray(0); continue }
            val (cx, cy) = keyChassis(k).let { it[0] to it[1] }
            val hw = if (k.key.art == DkArt.ROUND) KEY_WIN else maxOf(KEY_WIN, (k.cell.artW - k.gap) / 2f / sx * WIDE_WIN)
            var c = links.chainsUnder(cx, cy, hw, KEY_WIN).filter { !links.chains[it].spaceRod }.toIntArray()
            // 17 दिसंबर 2026 (मालिक: "हर एक रॉड से एक-एक अक्षर ही कनेक्ट रहे"): जड़ - टोपी के खाने में झाँकती पड़ोस की
            // कड़ी (E के नीचे S-D के बीच का रोलर-गुच्छा) भी E की मान ली जाती थी, E दबाओ तो गुच्छा + दो पराई रॉड नीचे.
            // अब टोपी के बीच वाली कड़ी ही बटन की (वहाँ धातु न हो तो पहले जैसा)
            val mid = links.ownerAt(cx.toInt(), cy.toInt())
            if (mid in c) c = intArrayOf(mid)
            // ठीक नीचे टोपी नहीं ('.', फ़ोन का 0, हिंदी की लंबी पंक्ति) = सबसे पास की कड़ी - हर बटन पर कड़ी का असर
            if (c.isEmpty()) links.nearestChain(cx, cy).let { if (it >= 0) c = intArrayOf(it) }
            keyChains[k] = c
        }
        // 17 दिसंबर 2026: बिना टोपी का टुकड़ा (रोलर-गुच्छा, धुरी, लंबी लटकन) अब किसी बटन का नहीं - पहले "ठीक ऊपर वाले"
        // बटन को दे दिया जाता था (E = 2 कड़ी, O = 3, Enter = 3), दबाने पर पराई रॉड भी खिसकती और उसकी जगह प्लेट झलकती.
        // ये असली मशीन की तरह धुरी हैं - अपनी जगह; बटन की रॉड जोड़ पर इनके पीछे घुसती है ([coverJoint])
    }

    /**
     * इस बटन की कड़ी के नीचे से गुज़रती typebar (BAR_X कड़ी के खाने में) और वे कितनी नीचे आएँ (0..1) -
     * कड़ी हटे तो उसके नीचे की डंडी कटी न दिखे, साथ खिसके.
     */
    internal fun linkedBars(k: TypewriterKeyView): List<Pair<Int, Float>> {
        // 17 दिसंबर 2026 (मालिक: "E दबाता हूँ तो चार रोड एक साथ नीचे आता है"): जड़ - यहाँ कड़ी के खाने से गुज़रती हर typebar
        // (3-4) साथ खींची जाती थी. अब हर बटन सिर्फ़ अपनी एक typebar ([barFor]) - पड़ोसी कोई नहीं. Space = [spaceBars].
        if (k.key.action == DkAction.SPACE) return spaceBars().map { it to 1f }
        return emptyList()
    }

    /** कड़ी [i] की पंक्ति [row] अभी कितनी नीचे (px) - test / preview */
    internal fun chainOffset(i: Int, row: Int): Float = links.chains[i].off[row]

    /**
     * 17 दिसंबर 2026 (मालिक: "पूरा रॉड आना चाहिए नीचे, जितना भी दब रहा है उतना"): कड़ी का हर हिस्सा बटन जितना ही नीचे -
     * ऊपर की टोपी से नीचे के आख़िरी सिरे तक, और उसके नीचे Space-छड़ वाले हिस्से में लटकी डंडी / स्प्रिंग / रोलर भी.
     */
    private fun drawChains(canvas: Canvas, spring: Float, sx: Float, sy: Float) {
        val chains = links.chains
        for (c in chains) java.util.Arrays.fill(c.off, 0f)
        var any = false
        for (k in keys) {
            val t = k.translationY
            if (t <= 0.01f) continue
            val list = if (k.key.action == DkAction.SPACE) spaceChains().toList() else chainsFor(k).toList()
            for (i in list) {
                val c = chains[i]
                if (t > c.off[0]) java.util.Arrays.fill(c.off, t)
                any = true
            }
        }
        if (!any) return
        for (c in chains) if (c.off[0] > 0.01f) fillHole(canvas, c, spring, sx, sy)
        // Space दबा हो तो छड़ वाला पूरा हिस्सा पहले ही नीचे ([moveShaft]) - टुकड़े उसी के साथ
        if (spring <= 0.01f) drawPieces(canvas, sx, sy)
        for (j in links.joints) stretchJoint(canvas, j, sx, sy)
        for (c in chains) {
            if (c.off[0] <= 0.01f) continue
            for (r in 0..c.rows) {
                val y = toolbarH + rowY(c, r) * sy + c.off[r]
                val j = r * 4
                c.verts[j] = c.l * sx; c.verts[j + 1] = y
                c.verts[j + 2] = c.r * sx; c.verts[j + 3] = y
            }
            canvas.drawBitmapMesh(c.art, 1, c.rows, c.verts, 0, null, 0, meshPaint)
        }
        // 30 दिसंबर 2026: Space-रॉड नीचे गई - उस पर बैठी (न दबी) टोपियाँ फिर आगे, रॉड उनके पीछे से
        for (c in chains) {
            val cov = c.cover ?: continue
            if (c.off[0] <= 0.01f) continue
            if (chains.any { o -> o !== c && !o.spaceRod && o.off[0] > 0.01f && o.l < c.r && o.r > c.l && o.t < c.b && o.b > c.t }) continue
            holeDst.set(c.l * sx, toolbarH + c.t * sy, c.r * sx, toolbarH + c.b * sy)
            holeSrc.set(0, 0, cov.width, cov.height)
            canvas.drawBitmap(cov, holeSrc, holeDst, meshPaint)
        }
        for (j in links.joints) coverJoint(canvas, j, sx, sy)
    }

    private val jointSrc = android.graphics.Rect()
    private val jointDst = RectF()

    /**
     * 17 दिसंबर 2026 (मालिक: "कोई भी बटन दबाने पे रॉड कटना नहीं चाहिए"): जड़ - नीचे वाली कड़ी (z की टोपी) दबकर नीचे गई,
     * ऊपर की रॉड (s की) अपनी जगह - दोनों के बीच प्लेट दिखती थी, रॉड आधे पर कटी लगती. अब ऊपर की रॉड का आख़िरी हिस्सा
     * उतना ही लंबा खिंचता है (रॉड टोपी के पीछे घुसी ही रहती है), कोई दरार नहीं.
     */
    private fun stretchJoint(canvas: Canvas, j: DkRodLinks.Joint, sx: Float, sy: Float) {
        val up = links.chains[j.upper]; val lo = links.chains[j.lower]
        val d = lo.off[0] - up.off[0]
        if (d <= 0.01f) return
        val s1 = j.y0 - DkRodLinks.GROW
        val s0 = s1 - JOINT_STRIP
        if (s0 < up.t) return
        jointSrc.set(j.l - DkRodLinks.GROW - up.l, s0 - up.t, j.r + DkRodLinks.GROW - up.l, s1 - up.t)
        jointDst.set((j.l - DkRodLinks.GROW) * sx, toolbarH + s0 * sy + up.off[0],
            (j.r + DkRodLinks.GROW) * sx, toolbarH + j.y1 * sy + lo.off[0])
        canvas.drawBitmap(up.art, jointSrc, jointDst, paint)
    }

    /**
     * उल्टा: ऊपर की रॉड (s) दबकर नीचे गई, नीचे की टोपी (z) अपनी जगह - रॉड का सिरा टोपी के ऊपर चढ़ा दिखता था.
     * अब टोपी फिर ऊपर से - रॉड उसके पीछे घुसती है, जैसे असली जोड़ में.
     */
    private fun coverJoint(canvas: Canvas, j: DkRodLinks.Joint, sx: Float, sy: Float) {
        val up = links.chains[j.upper]; val lo = links.chains[j.lower]
        val d = up.off[0] - lo.off[0]
        if (d <= 0.01f || lo.off[0] > 0.01f) return
        val t = j.y0 + DkRodLinks.GROW
        val b = minOf(lo.b, j.y1 + DkRodLinks.GROW + (d / sy).toInt() + 2)
        if (b <= t) return
        // पूरी तस्वीर उसी जगह (आराम वाली ही px-मैपिंग) - सिर्फ़ जोड़ वाली पट्टी में, ताकि बाकी एक पिक्सेल न बदले
        canvas.save()
        val l = maxOf(lo.l, j.l - DkRodLinks.GROW * 2); val r = minOf(lo.r, j.r + DkRodLinks.GROW * 2)
        canvas.clipRect(l * sx, toolbarH + t * sy, r * sx, toolbarH + b * sy)
        blit(canvas, top, l, t, r, b, 0f, sx, sy)
        canvas.restore()
    }

    /** कड़ी के नीचे लटके टुकड़े: पुरानी जगह प्लेट + आड़ी छड़, टुकड़ा कड़ी जितना नीचे, आड़ी छड़ फिर ऊपर (टुकड़ा उसके पीछे से) */
    private val pieceSrc = android.graphics.Rect()
    private val pieceDst = RectF()

    private fun drawPieces(canvas: Canvas, sx: Float, sy: Float) {
        val bottom = (toolbarH + chassisH).toFloat()
        for (p in links.pieces) {
            val o = links.chains[p.chain].off[0]
            if (o <= 0.01f) continue
            holeDst.set(p.l * sx, toolbarH + p.t * sy, p.r * sx, toolbarH + p.b * sy)
            canvas.save()
            canvas.clipRect(holeDst.left, holeDst.top, holeDst.right, minOf(holeDst.bottom + o, bottom))
            canvas.drawBitmap(p.hole, null, holeDst, paint)
            holeDst.offset(0f, o)
            canvas.drawBitmap(p.art, null, holeDst, paint)
            // छड़ के नीचे लटका टुकड़ा: ऊपर का सिरा छड़ से जुड़ा दिखे (बीच में खाली जगह नहीं) - ऊपरी पट्टी खिंचती है
            val top = DkRodLinks.BAR_Y1 + 2
            if (p.t in DkRodLinks.BAR_Y0..top + 4) {
                val sy0 = top - p.t
                pieceSrc.set(0, sy0, p.art.width, minOf(p.art.height, sy0 + PIECE_STRIP))
                pieceDst.set(p.l * sx, toolbarH + top * sy, p.r * sx, toolbarH + (top + PIECE_STRIP) * sy + o)
                canvas.drawBitmap(p.art, pieceSrc, pieceDst, paint)
            }
            blit(canvas, rods, p.l, DkRodLinks.BAR_Y0 - 1, p.r, DkRodLinks.BAR_Y1 + 2, 0f, sx, sy)
            canvas.restore()
        }
    }

    private fun rowY(c: DkRodLinks.Chain, r: Int) = c.t + (c.b - c.t) * r / c.rows.toFloat()

    /** कड़ी की पुरानी जगह: सादी प्लेट + typebar (दबी typebar अपनी दूरी पर) - सिर्फ़ कड़ी के आकार में */
    private fun fillHole(canvas: Canvas, c: DkRodLinks.Chain, spring: Float, sx: Float, sy: Float) {
        holeDst.set(c.l * sx, toolbarH + c.t * sy, c.r * sx, toolbarH + c.b * sy)
        val save = canvas.saveLayer(holeDst, null)
        canvas.save()
        for (i in BAR_X.indices) if (rodOff[i] > 0.01f && colRight(i) > c.l && colLeft(i) < c.r) {
            canvas.clipOutRect(colLeft(i) * sx, toolbarH + BAR_TOP * sy, colRight(i) * sx, toolbarH + BAR_BOTTOM * sy + rodOff[i])
        }
        if (spring > 0.01f) for (r in SPRING_X) canvas.clipOutRect(r[0] * sx, toolbarH + SPRING_TOP * sy, r[1] * sx, (toolbarH + chassisH).toFloat())
        blit(canvas, base, c.l, c.t, c.r, c.b, 0f, sx, sy)
        blit(canvas, rods, c.l, c.t, c.r, c.b, 0f, sx, sy)
        canvas.restore()
        for (i in BAR_X.indices) {
            val o = rodOff[i]
            if (o <= 0.01f || colRight(i) <= c.l || colLeft(i) >= c.r) continue
            canvas.save()
            canvas.clipRect(colLeft(i) * sx, toolbarH + BAR_TOP * sy, colRight(i) * sx, toolbarH + BAR_BOTTOM * sy + o)
            blit(canvas, base, c.l, c.t, c.r, c.b, 0f, sx, sy)
            blit(canvas, rods, colLeft(i), BAR_TOP, colRight(i), BAR_BOTTOM, o, sx, sy)
            canvas.restore()
        }
        if (c.tint != 0) { tintPaint.color = c.tint; canvas.drawRect(holeDst, tintPaint) }
        holeSrc.set(0, 0, c.mask.width, c.mask.height)
        canvas.drawBitmap(c.mask, holeSrc, holeDst, maskPaint)
        canvas.restoreToCount(save)
    }

    /** typebar [i] का खाना (chassis px): पड़ोसी डंडियों के बीचों-बीच तक, किनारे वाली [BAR_EDGE] तक */
    private fun colLeft(i: Int) = if (i == 0) BAR_X[0] - BAR_EDGE else (BAR_X[i - 1] + BAR_X[i]) / 2
    private fun colRight(i: Int) = if (i == BAR_X.size - 1) BAR_X[i] + BAR_EDGE else (BAR_X[i] + BAR_X[i + 1]) / 2

    /**
     * typebar का खाना दोबारा: सादी प्लेट (खाली खांचा) -> वही डंडी [o] px नीचे -> ऊपर की धातु अपनी जगह.
     * प्लेट का कोई हिस्सा नहीं खिसकता, सिर्फ़ डंडी अपनी परछाईं समेत.
     */
    private fun moveRect(canvas: Canvas, l: Int, r: Int, o: Float, sx: Float, sy: Float) {
        val y0 = toolbarH + BAR_TOP * sy
        val y1 = minOf(toolbarH + BAR_BOTTOM * sy + o, (toolbarH + chassisH).toFloat())
        val extra = BAR_BOTTOM + (o / sy).toInt() + 2
        canvas.save()
        canvas.clipRect(l * sx, y0, r * sx, y1)
        blit(canvas, base, l, BAR_TOP, r, extra, 0f, sx, sy)
        blit(canvas, rods, l, BAR_TOP, r, BAR_BOTTOM, o, sx, sy)
        blit(canvas, top, l, BAR_TOP, r, extra, 0f, sx, sy)
        canvas.restore()
    }

    private fun blit(canvas: Canvas, b: Bitmap, l: Int, t: Int, r: Int, bt: Int, o: Float, sx: Float, sy: Float) {
        val bb = minOf(bt, b.height)
        rodSrc.set(l, t, r, bb)
        rodDst.set(l * sx, toolbarH + t * sy + o, r * sx, toolbarH + bb * sy + o)
        canvas.drawBitmap(b, rodSrc, rodDst, paint)
    }

    /** Space: ऊपर के स्प्रिंग [o] px खिंचते (कोई कटी दरार नहीं), छड़ + रोलर पूरे [o] px नीचे; ऊपर की धातु अपनी जगह */
    private fun moveShaft(canvas: Canvas, l: Int, r: Int, o: Float, sx: Float, sy: Float) {
        canvas.save()
        canvas.clipRect(l * sx, toolbarH + SPRING_TOP * sy, r * sx, (toolbarH + chassisH).toFloat())
        blit(canvas, base, l, SPRING_TOP, r, base.height, 0f, sx, sy)
        rodSrc.set(l, SPRING_TOP, r, SPRING_MID)
        // 17 दिसंबर 2026: अब Space के साथ सिर्फ़ उसकी दो डंडियाँ नीचे, बाकी अक्षरों की रॉड अपनी जगह - इसलिए छड़ के ऊपर का
        // जोड़ (स्प्रिंग / लटकन) ऊपर से टिका रहकर [o] px खिंचता है: ऊपर की रॉड और नीचे की छड़ के बीच कोई दरार नहीं
        rodDst.set(l * sx, toolbarH + SPRING_TOP * sy, r * sx, toolbarH + SPRING_MID * sy + o)
        canvas.drawBitmap(rods, rodSrc, rodDst, paint)
        blit(canvas, rods, l, SPRING_MID, r, SPRING_BOTTOM, o, sx, sy)
        blit(canvas, top, l, SPRING_TOP, r, top.height, 0f, sx, sy)
        canvas.restore()
    }

    // दबे बटन के नीचे की परछाईं: बटन जितना नीचे, परछाईं उतनी सिकुड़ी और गहरी (बटन के PNG की अपनी परछाईं के ऊपर से)
    private val shadowBmp: Bitmap = bmp(R.drawable.key_press_shadow)
    private val shadowPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val keyBody = RectF()

    private fun drawPressShadows(canvas: Canvas) {
        for (k in keys) {
            if (k.visibility != android.view.View.VISIBLE) continue
            val t = k.translationY
            if (t <= 0.01f) continue
            val f = (t / k.pressTravel()).coerceIn(0f, 1f)
            k.bodyRect(keyBody)
            keyBody.offset(k.left.toFloat(), k.top.toFloat() + t)
            val w = keyBody.width() * (1f - SHADOW_SHRINK * f)
            val h = keyBody.height() * SHADOW_H
            val cx = keyBody.centerX(); val by = keyBody.bottom - h * 0.35f
            rodDst.set(cx - w / 2f, by - h / 2f, cx + w / 2f, by + h / 2f)
            shadowPaint.alpha = (SHADOW_ALPHA * f).toInt()
            canvas.drawBitmap(shadowBmp, null, rodDst, shadowPaint)
        }
    }

    /** सब बटन छोड़ो (window छिपी / हटी) */
    fun releaseAll() { keys.forEach { it.reset() }; closePopup() }

    private fun rebuildKeys() {
        clearChains()
        closePopup()
        if (width == 0) return
        keys.forEach { removeView(it) }
        keys.clear()
        if (wide) { rebuildWide(); return }
        val wf = chassisW
        val ch = chassisH.toFloat()
        val dia = DkKbLayout.keyDiameter(wf, ch, keyPct)
        val unit = wf * (1 - 2 * DkKbLayout.SIDE_PAD) / 10f
        val rows = DkKbLayout.rows(page, lang, shift != Shift.OFF)
        for (cell in DkKbLayout.shift(DkKbLayout.cells(rows, wf, toolbarH.toFloat(), ch), chassisX, wf, width.toFloat())) {
            val v = TypewriterKeyView(context, cell, art, serif, this)
            v.textScale = letterPct / 100f
            v.isHapticFeedbackEnabled = vibrate
            // 10 से ज़्यादा खानों वाली पंक्ति (हिंदी की ⇧ पंक्ति) में बटन थोड़े छोटे - एक-दूसरे पर न चढ़ें
            val rowUnit = cell.artW / cell.key.weight
            val d = minOf(dia, rowUnit * minOf(0.94f * keyPct / 100f, DkKbLayout.MAX_OF_UNIT))
            v.diameter = d
            v.gap = minOf(unit, rowUnit) - d
            keys += v
            addView(v)
        }
        refreshLabels()
        requestLayout()
    }

    /** चौड़ा रूप: वही [TypewriterKeyView] बटन, बस जगह [DkKbLayout.wideCells] से */
    private fun rebuildWide() {
        val rows = DkKbLayout.rows(page, lang, shift != Shift.OFF)
        val g = DkKbLayout.wideCells(rows, if (DkKbLayout.widePad(page)) DkKbLayout.numPad() else null,
            width.toFloat(), toolbarH.toFloat(), chassisH.toFloat())
        val dia = DkKbLayout.wideDiameter(g.unit, g.pitch, keyPct)
        for (cell in g.cells) {
            val v = TypewriterKeyView(context, cell, art, serif, this)
            v.textScale = letterPct / 100f
            v.isHapticFeedbackEnabled = vibrate
            val rowUnit = cell.artW / cell.key.weight
            val d = minOf(dia, rowUnit * minOf(0.94f * keyPct / 100f, DkKbLayout.MAX_OF_UNIT))
            v.diameter = d
            v.gap = minOf(g.unit, rowUnit) - d
            keys += v
            addView(v)
        }
        refreshLabels()
        requestLayout()
    }

    private fun refreshLabels() {
        val capInk = if (darkmatter) TypewriterKeyView.INK_LIGHT else null
        for (v in keys) {
            val k = v.key
            v.iconTint = capInk
            v.icon = null
            v.ink = keyInk()
            when (k.action) {
                DkAction.SHIFT -> {
                    v.icon = icShift
                    v.iconTint = when (shift) { Shift.OFF -> capInk; Shift.ONCE -> if (darkmatter) SHIFT_ON_DM else TypewriterKeyView.INK; Shift.LOCK -> CAPS_RED }
                    v.locked = shift == Shift.LOCK
                    v.held = shift != Shift.OFF
                    v.contentDescription = context.getString(R.string.dkkb_shift)
                }
                DkAction.DELETE -> { v.icon = icBack; v.iconTint = if (darkmatter) Color.WHITE else DELETE_INK; v.contentDescription = context.getString(R.string.dkkb_delete) }
                DkAction.ENTER -> {
                    val t = enterText
                    if (t == null) { v.icon = icEnter; v.iconTint = capInk ?: TypewriterKeyView.INK } else v.label = t
                    v.contentDescription = t ?: context.getString(R.string.dkkb_enter)
                }
                DkAction.PAGE_EMOJI -> { v.icon = icEmoji; v.contentDescription = context.getString(R.string.dkkb_emoji) }
                DkAction.SPACE -> { v.label = ""; v.contentDescription = context.getString(R.string.dkkb_space) }
                DkAction.CHAR -> { v.label = shown(k); v.contentDescription = v.label; v.hint = longOptions(v).firstOrNull() }
                else -> { v.label = k.label; v.contentDescription = k.label }
            }
        }
    }

    /** बटन पर जो दिखे वही लिखा जाए: Shift / Caps = बड़े अक्षर */
    fun shown(k: DkKey) = if (shift != Shift.OFF && page == DkPage.LETTERS && lang.latin) k.label.uppercase() else k.label

    override fun onKeyDown(v: TypewriterKeyView) {
        // 17 दिसंबर 2026 (मालिक: "जैसे ही टैप किया तो साउंड उसी टाइम बजना चाहिए, तुरंत"): पहले आवाज़ / कंपन, फिर स्प्रिंग हिलाना
        listener.onKeyDown(v.key)
        wobbleCoil()
    }

    override fun onKeyFire(v: TypewriterKeyView) = listener.onKey(v.key, shown(v.key))
    override fun onKeyRepeat(v: TypewriterKeyView) = listener.onKeyRepeat(v.key)

    /** preview / test: एक बटन दबा हुआ दिखाना */
    fun pressForShot(label: String, on: Boolean = true) {
        keys.firstOrNull { it.key.label == label }?.showPressedForShot(on)
    }

    companion object {
        const val TOOLBAR_DP = 46f
        /** लंबा दबाने की पट्टी: एक खाना = बटन के व्यास का, ऊँचाई, अक्षर; किनारा, गोलाई, बटन से दूरी (dp) */
        const val POPUP_CELL = 0.92f
        const val POPUP_H = 1.05f
        const val POPUP_TEXT = 0.42f
        const val POPUP_PAD_DP = 4f
        const val POPUP_RADIUS_DP = 10f
        const val POPUP_GAP_DP = 6f
        private const val POPUP_SEL = 0xFF262320.toInt()
        private const val POPUP_EDGE = 0xFF8A7F6E.toInt()
        /** 17 typebar डंडियों के बीच (chassis फ़ोटो के px, 1240 चौड़ी) - tw_chassis_base / tw_chassis_rods में यही काटी गईं */
        val BAR_X = intArrayOf(267, 311, 355, 398, 443, 487, 532, 573, 616, 656, 699, 743, 787, 832, 875, 918, 963)
        const val BAR_HALF = 18
        /** पहली / आख़िरी typebar के खाने का बाहरी किनारा (हुक + परछाईं समेत) */
        const val BAR_EDGE = 30
        /** डंडी वाला हिस्सा: खांचे के ऊपर से पहली-दूसरी पंक्ति की टोपियों के नीचे तक */
        const val BAR_TOP = 14
        const val BAR_BOTTOM = 352
        /** दबी रॉड कितने chassis px नीचे - पहले जितनी (7dp), हुक खांचे के अंदर ([rodTravel]) */
        // 30 दिसंबर 2026 (मालिक: वीडियो जैसा): वीडियो में हर डंडी 197% पर ठीक 6px (720px चौड़ाई) नीचे, बिना झुके - 11 पर 6.9px था
        const val ROD_DROP_PX = 9.5f
        /** वीडियो के ⌫ पर गहरा लाल-भूरा पतला निशान (सफ़ेद नहीं) */
        const val DELETE_INK = 0xFF4C1217.toInt()
        /** प्लेट को #DFE0E5 तक: (217,218,227) + इतना */
        const val PLATE_LIFT_R = 6
        const val PLATE_LIFT_G = 6
        const val PLATE_LIFT_B = 2

        /** वीडियो (29 दिसंबर 2026) से: अक्षर → typebar (0 = सबसे बाईं). उल्टा क्रम, जैसा वीडियो में */
        private val VIDEO_ROWS = arrayOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
        private val VIDEO_ROW_BARS = arrayOf(
            intArrayOf(16, 14, 12, 10, 9, 7, 5, 4, 2, 0),
            // 30 दिसंबर 2026 (मालिक: वीडियो जैसा): वीडियो में A दबाने पर typebar 15 नीचे जाती है (16 नहीं)
            intArrayOf(15, 14, 12, 10, 8, 6, 4, 2, 1),
            intArrayOf(14, 12, 10, 8, 6, 4, 2),
        )

        /** वीडियो की typebar; null = वीडियो में नहीं दिखा (पुराना तरीका) */
        internal fun videoBars(key: DkKey, row: Int, col: Int): IntArray? {
            when (key.action) {
                DkAction.SHIFT -> return intArrayOf(15, 16)
                DkAction.DELETE -> return intArrayOf(0, 1)
                DkAction.ENTER -> return intArrayOf(0, 1, 2)
                DkAction.PAGE_NUM, DkAction.PAGE_ABC, DkAction.PAGE_SYM2 -> return intArrayOf(13)
                DkAction.PAGE_EMOJI -> return intArrayOf(12)
                DkAction.SPACE -> return null
                DkAction.CHAR -> {}
            }
            if (key.label == ".") return intArrayOf(4, 13)
            val c = key.label.lowercase()
            for (r in VIDEO_ROWS.indices) {
                val i = VIDEO_ROWS[r].indexOf(c)
                if (c.length == 1 && i >= 0) return intArrayOf(VIDEO_ROW_BARS[r][i])
            }
            // अंक / सिम्बल / दूसरी भाषा: उसी पंक्ति-खाने का अक्षर
            val bars = VIDEO_ROW_BARS.getOrNull(row) ?: return null
            if (col < 0) return null
            return intArrayOf(bars[col.coerceAtMost(bars.size - 1)])
        }
        /** ऊपर का खांचा (chassis px, हर typebar पर) और आराम में रॉड के हुक का ऊपरी सिरा */
        const val SLOT_TOP = 25
        const val SLOT_BOTTOM = 87
        const val ROD_HOOK_TOP = 39
        /** Caps Lock में नीचे टिकने वाली सबसे बाएँ की दो typebar */
        /** 30 दिसंबर 2026: वीडियो में ⇧ की typebar 15 और 16 ([videoBars]) - पहले सबसे बाएँ की 0, 1 */
        val LOCK_BARS = intArrayOf(15, 16)
        /**
         * 14 दिसंबर 2026 (मालिक: "फ़ोटो वाला गहरा gunmetal ढाँचा"): Space के नीचे अब एक लंबी आड़ी छड़ (shaft) +
         * दो खड़े स्प्रिंग + दो रोलर. पूरा हिस्सा (chassis px) एक साथ: [SPRING_TOP]..[SPRING_MID] (छड़ के ऊपर के स्प्रिंग)
         * खिंचते हैं, [SPRING_MID]..[SPRING_BOTTOM] (छड़ + रोलर + ब्रैकेट) Space के साथ नीचे.
         */
        val SPRING_X = arrayOf(intArrayOf(362, 884))
        const val SPRING_TOP = 500
        const val SPRING_MID = 554
        const val SPRING_BOTTOM = 712
        const val SPRING_BAR = -1
        /** 17 दिसंबर 2026: जिस बटन की अपनी रॉड के ऊपर कोई typebar नहीं (किनारे वाले) - कोई typebar नहीं हिलती */
        const val NO_BAR = -2
        /** जोड़ पर ऊपर की रॉड का कितना हिस्सा (chassis px) खिंचकर दरार भरता है */
        const val JOINT_STRIP = 6
        /** बटन के बीच से इतने chassis px तक उसकी टोपी ढूँढो */
        const val KEY_WIN = 25f
        /** लटके टुकड़े की ऊपरी पट्टी (px) जो छड़ तक खिंचती है */
        const val PIECE_STRIP = 3
        /** चौड़े बटन (Shift / ⌫ / Enter / 123): चौड़ाई का इतना हिस्सा */
        const val WIDE_WIN = 0.8f
        /** बटन की पंक्ति कहाँ से कहाँ तक (चौड़ाई का हिस्सा) - इसी पर बाएँ-दाएँ typebar चुनी जाती है */
        private const val KEY_X0 = 0.07f
        private const val KEY_X1 = 0.93f
        private const val SHADOW_SHRINK = 0.12f
        private const val SHADOW_H = 0.30f
        private const val SHADOW_ALPHA = 150
        const val TOOLBAR_BG = 0xFFF7F5F0.toInt()
        const val DIVIDER = 0xFFD8D8D8.toInt()
        /** Match Dark Mode की पट्टी / रेखा */
        const val TOOLBAR_BG_DARK = 0xFF1E1E21.toInt()
        const val DIVIDER_DARK = 0xFF3A3A40.toInt()
        private const val EDGE_BLUR = 90
        private const val CAPS_RED = 0xFF8B1A1A.toInt()
        /** Darkmatter पर ⇧ एक बार = हल्का सुनहरा */
        private const val SHIFT_ON_DM = 0xFFE8C07A.toInt()
        const val BRAND = "DKAI"
        private const val SQUIGGLE_W_DP = 40f
        private const val SQUIGGLE_H_DP = 18f
        /** पट्टी के बटन की चौड़ाई = ऊँचाई × */
        const val ICON_W = 0.9f
        /** 22 दिसंबर 2026: सबसे पतला बटन (4 बटन + बीच में DKAI) */
        const val ICON_MIN_W = 0.7f
        private const val ICON_PAD_DP = 11f
        const val FADE_MS = 160L
        const val SUG_SLOTS = 3
        const val CLIP_MARK = "📋 "
        private const val CLIP_THUMB_DP = 26f
        const val GHOST_TAP_MS = 90L
        private const val GHOST_FLOAT_DP = 3.5f
        private const val GHOST_FLOAT_MS = 1100L
        private const val GHOST_SWAY = 9f
        private const val GHOST_SWAY_MS = 1500L
        private const val GHOST_FRAME_MS = 16L
        private const val GHOST_ON = 0x66C0392B
        private const val COIL_SPIN = 140f
        private const val COIL_SQUEEZE = 2.2f
        /** लैंडस्केप / टैबलेट पर chassis स्क्रीन के 42% से ऊँचा नहीं */
        private const val MAX_CHASSIS_OF_SCREEN = 0.42f
    }
}

/** View को अपनी जगह से हटाए बिना ढूँढना (test) */
internal fun DKTypewriterKeyboardView.keyView(label: String): TypewriterKeyView? = keys.firstOrNull { it.key.label == label }

/** test: ऊपर \"English ⌄\" वाला डिब्बा / नीचे 🌐 */
internal fun DKTypewriterKeyboardView.themeBox(): android.view.View = langLabel.parent as android.view.View
