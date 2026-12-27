package com.dk.assistant

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.dk.assistant.ui.ClayDrawable
import com.dk.assistant.ui.ClayTheme

/** हिस्से का नाम (दिखावट और Theme पेज दोनों में) */
internal const val THEMES_TITLE = "Themes"

/**
 * 23 नवंबर 2026 (मालिक: Soft 3D Clay UI): Settings › Theme पेज.
 * 8 उभरे कार्ड - बाईं ओर रंग-स्विच की छोटी झलक, थीम का नाम, एक पंक्ति विवरण, दाईं ओर गोल खाना.
 * चुनते ही पूरा ऐप उसी थीम में (यह स्क्रीन तुरंत, पीछे वाली लौटते ही) और चुनाव याद रहता है ([ClayTheme.save]).
 */
internal fun SettingsActivity.secTheme() {
    // 27 नवंबर 2026 (मालिक): थीम की सूची भी बाकी हिस्सों जैसा कार्ड - ऊपर "Themes" + तीर, शुरू में बंद, टैप पर खुले.
    // अंदर का काम वैसा ही (चुनना, सेव, पूरा ऐप नई थीम में) - बस कार्ड अब container की जगह इस हिस्से के box में.
    card(THEMES_TITLE, null) { container ->
        // 27 दिसंबर 2026 (मालिक: "विकल्प उसी कार्ड के अंदर, एक बार में 4, बाकी उसी जगह सरकें, चुने पर नीला + ✓,
        // खुलते समय वह सामने, दबाते ही लागू + सहेजा"): थीम-कार्ड अब कार्ड के अंदर की धँसी पट्टी में, 4 दिखें, बाकी सरकें.
        val k = ClayTheme.t
        val blue = com.dk.assistant.ui.PickRules.blue(k.light)
        val rowH = (84 * dp).toInt(); val gap = (10 * dp).toInt()
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = (6 * dp).toInt(); setPadding(p, p, p, p) }
        val cards = ArrayList<Pair<ClayTheme.Theme, LinearLayout>>()
        val ticks = ArrayList<TextView>()
        // 27 दिसंबर 2026 (मालिक: "चुने पर नीली काँच जैसी परत, नीला किनारा, चमक पूरी तरह हटाओ; दाईं ओर धँसा चौकोर डिब्बा,
        // ✓ सिर्फ़ चुने में"): कार्ड पर अब कोई परत / किनारा नहीं - सिर्फ़ धँसे डिब्बे का ✓ बदलता है.
        fun mark(card: LinearLayout, tick: TextView, sel: Boolean) {
            tick.text = if (sel) "✓" else ""
            card.contentDescription = (card.tag as? String ?: "") + if (sel) ", " + UiLang.s("चुना हुआ") else ""
        }
        for (th in ClayTheme.PICK) {   // 16 दिसंबर 2026: Liquid Orange सबसे ऊपर
            val on = th.id == ClayTheme.current.id
            val title = TextView(this).apply { text = th.name; textSize = 17f; setTypeface(typeface, Typeface.BOLD); setTextColor(k.text) }
            // विवरण पूरा (कोई maxLines नहीं) - कार्ड की ऊँचाई लिखावट के हिसाब से बढ़े ("day" / "at night" बाहर न निकलें)
            val desc = TextView(this).apply { text = th.desc; textSize = 12.5f; setPadding(0, (3 * dp).toInt(), 0, 0); setTextColor(k.gray) }
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = com.dk.assistant.ui.Clay.card(this@secTheme, selectable = true)   // भराव [ClayDrawable.SELECT_FLOOD] से बंद: चुना / न चुना = एक जैसा
                val p = (16 * dp).toInt(); setPadding(p, (14 * dp).toInt(), p, (14 * dp).toInt())
                minimumHeight = rowH
                isClickable = true; isFocusable = true
                tag = th.name + ", " + th.desc
                contentDescription = th.name + ", " + th.desc
            }
            card.addView(ImageView(this).apply {
                setImageDrawable(ThemeSwatch(th)); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams((52 * dp).toInt(), (52 * dp).toInt()).apply { marginEnd = (14 * dp).toInt() })
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(title); col.addView(desc)
            card.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val tick = TextView(this).apply {
                // बड़े अक्षर-आकार पर भी ✓ डिब्बे के अंदर रहे (dp में)
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 17f); setTypeface(typeface, Typeface.BOLD); setTextColor(blue); gravity = Gravity.CENTER
                includeFontPadding = false
                background = com.dk.assistant.ui.ClayCheckDrawable((com.dk.assistant.ui.ClayCheckDrawable.SIZE_DP * dp).toInt(), false)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val ts = (com.dk.assistant.ui.ClayCheckDrawable.SIZE_DP * dp).toInt()
            card.addView(tick, LinearLayout.LayoutParams(ts, ts).apply { marginStart = (10 * dp).toInt() })
            mark(card, tick, on)
            card.setOnClickListener {
                if (th.id == ClayTheme.current.id) return@setOnClickListener
                // नीला ✓ तुरंत, फिर पूरी स्क्रीन नई थीम में (चुनाव सहेजा)
                cards.forEachIndexed { i, (t2, c2) -> mark(c2, ticks[i], t2.id == th.id) }
                ClayTheme.save(this, th)
                com.dk.assistant.ui.NeonRefresh.bars(this)
                card.postDelayed({ recreate() }, ClayDrawable.FILL_MS + 40)
            }
            cards.add(th to card); ticks.add(tick)
            list.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { if (cards.size > 1) topMargin = gap })
        }
        val pad = (12 * dp).toInt()
        val scroll = android.widget.ScrollView(this).apply {
            isVerticalScrollBarEnabled = true; overScrollMode = View.OVER_SCROLL_NEVER; isFillViewport = false
            background = com.dk.assistant.ui.Clay.inset(this@secTheme, 22f, 3f)
            addView(list)
            setOnTouchListener { v, e ->
                if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) v.parent?.requestDisallowInterceptTouchEvent(true)
                false
            }
        }
        val shown = com.dk.assistant.ui.PickRules.visibleRows(cards.size)
        container.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, shown * rowH + (shown - 1) * gap + pad).apply {
            topMargin = (10 * dp).toInt()
        })
        // खुलते समय चुनी थीम सामने (कार्ड खुलने के बाद ही ऊँचाई मिलती है)
        val sel = cards.indexOfFirst { it.first.id == ClayTheme.current.id }
        scroll.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) {
                if (b - t <= 0 || cards.isEmpty() || cards[0].second.height <= 0) return
                v.removeOnLayoutChangeListener(this)
                // पट्टी की ऊँचाई = पहले [shown] कार्डों की असली ऊँचाई (लिखावट / बड़े font के हिसाब से)
                val want = cards[shown - 1].second.bottom + pad - list.paddingBottom
                val at = (sel - 1).coerceAtLeast(0)
                v.post {
                    if (want > 0 && scroll.layoutParams.height != want) scroll.layoutParams = scroll.layoutParams.apply { height = want }
                    scroll.post { scroll.scrollTo(0, cards[at].second.top - list.paddingTop) }
                }
            }
        })
        hint(container, "थीम चुनते ही पूरा DK उसी रंग में बदल जाता है और ऐप दोबारा खोलने पर भी वही रहती है।")
    }
}

/** थीम की झलक: गोल-कोने वाला खाना (पृष्ठभूमि) + अंदर कार्ड का रंग + accent का गोला */
private class ThemeSwatch(private val th: ClayTheme.Theme) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    override fun draw(c: Canvas) {
        val b = bounds; if (b.isEmpty) return
        val w = b.width().toFloat(); val h = b.height().toFloat()
        r.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        p.color = th.bg; c.drawRoundRect(r, w * 0.3f, w * 0.3f, p)
        r.set(b.left + w * 0.14f, b.top + h * 0.14f, b.left + w * 0.62f, b.bottom - h * 0.14f)
        p.color = th.surface; c.drawRoundRect(r, w * 0.16f, w * 0.16f, p)
        p.color = th.accent; c.drawCircle(b.left + w * 0.74f, b.exactCenterY(), w * 0.16f, p)
    }
    override fun setAlpha(alpha: Int) { p.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { p.colorFilter = cf }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
