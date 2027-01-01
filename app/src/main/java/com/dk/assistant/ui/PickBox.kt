package com.dk.assistant.ui

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import com.dk.assistant.Quiet
import com.dk.assistant.R
import com.dk.assistant.UiLang
import java.util.WeakHashMap

/**
 * 26 दिसंबर 2026 (मालिक: "सेटिंग में जहाँ भी सूची में से कुछ चुनना होता है, वहाँ यही डिब्बा").
 *
 * 27 दिसंबर 2026 (मालिक: "भाग के नाम पर दबाते ही विकल्प उसी कार्ड के अंदर सीधे खुलें; बीच में कोई अलग चुनने वाली
 * पट्टी, खोज का खाना या ऊपर तैरता डिब्बा न हो; एक बार में 4, बाकी उसी जगह के अंदर सरकें; चुने पर नीला + ✓, खुलते
 * समय वह सामने; दबाते ही लागू + सहेजा; एक भाग में कई सूचियाँ = हर एक का अपना नाम; सुनने/नमूने का बटन हर विकल्प के साथ"):
 * अब कोई PopupWindow नहीं. [show] = दबाई गई चीज़ (नाम वाला खाना / बटन) के ठीक नीचे, उसी कार्ड के अंदर धँसी पट्टी
 * खुलती है (दोबारा दबाओ = बंद). [list] = कार्ड में हमेशा खुली सूची (जैसे Themes). रंग / गोलाई / उभार-धँसाव
 * [ClayTheme] से - हर थीम के साथ बदलते हैं. हिसाब [PickRules] में.
 */
object PickBox {
    class Item(
        val label: CharSequence,
        val sub: CharSequence? = null,
        val checked: Boolean = false,
        val enabled: Boolean = true,
        /** सिर्फ़ शीर्षक पंक्ति (दबती नहीं) - इसके नीचे के विकल्प = अलग नाम वाली सूची */
        val header: Boolean = false,
        /** विकल्प के साथ छोटा बटन (जैसे "▶" सुनो / झलक) - दबाने पर सिर्फ़ यही काम, चुनाव नहीं */
        val action: Pair<String, () -> Unit>? = null,
        /** बाईं ओर छोटी झलक (जैसे थीम के रंग) */
        val icon: android.graphics.drawable.Drawable? = null
    )

    private class Open(val anchor: View, val panel: View, var picked: Boolean = false)
    private var cur: Open? = null

    fun dismiss() {
        val o = cur ?: return
        cur = null
        try { (o.panel.parent as? ViewGroup)?.removeView(o.panel) } catch (e: Exception) { Quiet.note(e) }
        arrowOf(o.anchor, false)
    }

    private val later by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

    /** detach के दौरान नहीं - अगली बारी में, और तभी जब सूची अब भी किसी डिब्बे में हो */
    private fun dropLater(o: Open) {
        try { (o.panel.parent as? ViewGroup)?.removeView(o.panel) } catch (e: Exception) { Quiet.note(e) }
        try { arrowOf(o.anchor, false) } catch (e: Exception) { Quiet.note(e) }
    }

    val showing: Boolean get() = cur?.panel?.isAttachedToWindow == true

    private fun dp(v: View, x: Float) = (x * v.resources.displayMetrics.density + 0.5f).toInt()
    private fun dp(c: android.content.Context, x: Float) = (x * c.resources.displayMetrics.density + 0.5f).toInt()

    /** सीधी सूची: labels में से एक चुनो (checked = अभी चुना हुआ, -1 = कोई नहीं) */
    fun single(anchor: View, labels: List<CharSequence>, checked: Int, onPick: (Int) -> Unit) =
        show(anchor, { labels.mapIndexed { i, l -> Item(l, checked = i == checked) } }) { onPick(it) }

    /**
     * [anchor] के नीचे, उसी कार्ड में सूची खोलो (वही चीज़ दोबारा दबाई और कुछ चुना नहीं = बंद).
     * [items] हर चुनाव के बाद दोबारा पूछा जाता है (✓ ताज़ा रहे). [onPick] को [items] का क्रमांक मिलता है.
     * [multi] पुराने बुलाने वालों के लिए है - अब सूची चुनने के बाद भी खुली रहती है (नीला ✓ दिखे), नाम दबाओ = बंद.
     */
    @Suppress("UNUSED_PARAMETER")
    fun show(anchor: View, items: () -> List<Item>, multi: Boolean = false, onPick: (Int) -> Unit) {
        val o = cur
        if (o != null && o.anchor === anchor && o.panel.isAttachedToWindow && !o.picked) { dismiss(); return }
        dismiss()
        if (anchor.windowToken == null) return
        // कार्ड के अंदर की खड़ी कतार ढूँढो (बटन किसी आड़ी पंक्ति में हो तो उस पंक्ति के नीचे)
        var child: View = anchor
        var host = anchor.parent as? ViewGroup
        while (host != null && !(host is LinearLayout && host.orientation == LinearLayout.VERTICAL)) {
            child = host; host = host.parent as? ViewGroup
        }
        val box = host ?: return
        lateinit var open: Open
        val panel = build(anchor.context, items, { open.picked = true }, onPick)
        panel.setTag(R.id.pick_inline, anchor)
        val at = box.indexOfChild(child)
        val lp = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(anchor, 8f); bottomMargin = dp(anchor, 4f) }
        try { box.addView(panel, at + 1, lp) } catch (e: Exception) { Quiet.note(e); return }
        open = Open(anchor, panel)
        cur = open
        arrowOf(anchor, true)
        val detach = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                anchor.removeOnAttachStateChangeListener(this)
                // 1 जनवरी 2027 (issue #777 क्रैश): पन्ना बंद होते समय Android बच्चों को एक-एक कर हटा रहा होता है -
                // उसी बीच सूची removeView = ViewGroup.dispatchDetachedFromWindow में NullPointerException. अभी नहीं, बाद में हटाओ.
                if (cur === open) { cur = null; later.post { dropLater(open) } }
            }
        }
        anchor.addOnAttachStateChangeListener(detach)
        // खुली सूची पूरी दिखे (नीचे कटे नहीं) - पन्ना उतना ही सरके
        panel.post { try { panel.requestRectangleOnScreen(android.graphics.Rect(0, 0, panel.width, panel.height), false) } catch (e: Exception) { Quiet.note(e) } }
    }

    /** कार्ड में हमेशा खुली सूची (नाम दबाने पर कार्ड खुला = सूची सीधे सामने). लौटाया view कार्ड में जोड़ो. */
    fun list(c: android.content.Context, items: () -> List<Item>, onPick: (Int) -> Unit): View =
        build(c, items, {}, onPick)

    /** खुला/बंद तीर: नाम वाले खाने पर ऊपर/नीचे */
    private fun arrowOf(anchor: View, open: Boolean) {
        val f = anchor as? TextView ?: return
        if (f.getTag(R.id.pick_box_field) != true) return
        f.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, if (open) android.R.drawable.arrow_up_float else android.R.drawable.arrow_down_float, 0)
        f.isActivated = open
    }

    /** धँसी पट्टी: हर सूची (नाम हो तो नाम वाली पंक्ति) + अंदर सरकने वाली 4 पंक्तियाँ */
    private fun build(c: android.content.Context, items: () -> List<Item>, markPicked: () -> Unit, onPick: (Int) -> Unit): LinearLayout {
        val panel = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(c, 6f); setPadding(p, p, p, p)
            background = Clay.inset(c, 18f, 3f)   // ऐप वाला धँसा खाना - थीम के साथ बदलता
            setTag(R.id.plain_look_skip, true)
        }
        var list = items()
        val groups = PickRules.groups(list.map { it.header })
        var openG = PickRules.openGroup(groups, list.map { it.checked })
        val lists = ArrayList<ListView>()
        val heads = ArrayList<TextView?>()
        val adapters = ArrayList<BaseAdapter>()
        fun refresh() { list = items(); adapters.forEach { it.notifyDataSetChanged() }; heads.forEachIndexed { gi, h -> h?.let { headText(it, list, groups[gi], gi == openG) } } }
        groups.forEachIndexed { gi, g ->
            val many = groups.size > 1
            val head: TextView? = if (g.first >= 0) TextView(c).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (many) 14f else 12.5f)
                setTextColor(if (many) ClayTheme.t.text else ClayTheme.t.accent); setTypeface(typeface, Typeface.BOLD)
                val ph = dp(c, 12f); setPadding(ph, dp(c, 8f), ph, dp(c, 6f))
                UiLang.keep(this)
                if (many) {
                    background = Clay.chip(c, 14f, 3f)   // सूची का नाम = उभरा, दबाने पर खुले (कोई नीला भराव नहीं)
                    minHeight = dp(c, 44f); gravity = Gravity.CENTER_VERTICAL
                    isClickable = true; isFocusable = true
                }
            } else null
            heads.add(head)
            val rowH = dp(c, if (g.second.any { !list[it].sub.isNullOrBlank() }) 60f else 50f)
            val ad = object : BaseAdapter() {
                override fun getCount() = g.second.size
                override fun getItem(position: Int) = list[g.second[position]]
                override fun getItemId(position: Int) = g.second[position].toLong()
                override fun isEnabled(position: Int) = getItem(position).enabled
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View = row(parent, getItem(position), rowH)
            }
            adapters.add(ad)
            val lv = ListView(c).apply {
                adapter = ad; divider = null; dividerHeight = 0
                isVerticalScrollBarEnabled = true; overScrollMode = View.OVER_SCROLL_NEVER
                selector = ColorDrawable(ClayTheme.t.press)
                isNestedScrollingEnabled = true
                // अंदर सरके तो बाहर का पन्ना न हिले (उँगली सूची पर = सिर्फ़ सूची)
                setOnTouchListener { v, e ->
                    if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN && (v.canScrollVertically(1) || v.canScrollVertically(-1)))
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    false
                }
                visibility = if (!many || gi == openG) View.VISIBLE else View.GONE
                setOnItemClickListener { _, _, pos, _ ->
                    val idx = g.second.getOrNull(pos) ?: return@setOnItemClickListener
                    val item = list[idx]
                    if (item.header || !item.enabled) return@setOnItemClickListener
                    markPicked()
                    try { onPick(idx) } catch (e: Exception) { Quiet.note(e) }
                    if (panelAlive(this)) refresh()
                }
                setOnItemLongClickListener { _, _, pos, _ ->
                    val it = g.second.getOrNull(pos)?.let { i -> list[i] } ?: return@setOnItemLongClickListener false
                    Toast.makeText(c, if (it.sub.isNullOrBlank()) it.label else "${it.label}\n${it.sub}", Toast.LENGTH_LONG).show()
                    true
                }
            }
            lists.add(lv)
            head?.let { h ->
                headText(h, list, g, gi == openG)
                panel.addView(h, LinearLayout.LayoutParams(-1, -2).apply { if (gi > 0) topMargin = dp(c, 8f) })
                if (many) h.setOnClickListener {
                    openG = if (openG == gi && lv.visibility == View.VISIBLE) -1 else gi
                    lists.forEachIndexed { j, l -> l.visibility = if (j == openG) View.VISIBLE else View.GONE }
                    heads.forEachIndexed { j, x -> x?.let { headText(it, list, groups[j], j == openG) } }
                    if (openG == gi) front(lv, g, list, rowH)
                }
            }
            panel.addView(lv, LinearLayout.LayoutParams(-1, rowH * PickRules.visibleRows(g.second.size)).apply { topMargin = dp(c, 4f) })
            fitRows(lv, ad, PickRules.visibleRows(g.second.size))
            front(lv, g, list, rowH)
        }
        return panel
    }

    private fun panelAlive(v: View) = v.isAttachedToWindow

    /**
     * 27 दिसंबर 2026 (मालिक: "लिखावट बाहर न निकले - बड़े अक्षर-आकार पर भी"): सूची की ऊँचाई = पहली [rows] पंक्तियों की असली
     * ऊँचाई (लंबा नाम / बड़ा font = पंक्ति ऊँची). बाकी पहले जैसे उसी जगह अंदर सरकें.
     */
    private fun fitRows(lv: ListView, ad: BaseAdapter, rows: Int) {
        lv.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) {
                val w = r - l; if (w <= 0 || lv.getTag(R.id.pick_fit) == w) return
                lv.setTag(R.id.pick_fit, w)
                val spec = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY)
                var h = 0
                for (i in 0 until minOf(rows, ad.count)) {
                    val row = ad.getView(i, null, lv)
                    row.measure(spec, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                    h += row.measuredHeight
                }
                if (h > 0 && lv.layoutParams.height != h) lv.post { lv.layoutParams = lv.layoutParams.apply { height = h } }
            }
        })
    }

    /** चुना हुआ सामने (ऊपर एक पंक्ति छोड़कर) */
    @Suppress("UNUSED_PARAMETER")
    private fun front(lv: ListView, g: Pair<Int, List<Int>>, list: List<Item>, rowH: Int) {
        val at = PickRules.scrollTo(g.second.map { list[it].checked })
        lv.setSelection(at)
        lv.post { try { lv.setSelectionFromTop(at, 0) } catch (e: Exception) { Quiet.note(e) } }
    }

    /** "नाम  •  अभी चुना  ▾/▴" (कई सूचियाँ) या सिर्फ़ नाम */
    private fun headText(h: TextView, list: List<Item>, g: Pair<Int, List<Int>>, open: Boolean) {
        val name = list.getOrNull(g.first)?.label ?: return
        val many = h.isClickable
        val on = g.second.firstOrNull { list[it].checked }?.let { list[it].label }
        h.text = if (!many) name else buildString {
            append(if (open) "▴  " else "▾  "); append(name)
            if (on != null) { append("  •  "); append(on) }
        }
    }

    private fun row(parent: ViewGroup, it: Item, rowH: Int): View {
        val c = parent.context
        val k = ClayTheme.t
        val blue = PickRules.blue(k.light)
        val r = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            // 27 दिसंबर 2026 (मालिक: "चुने पर नीली परत / किनारा हटाओ, लिखावट बाहर न निकले"): हर पंक्ति एक जैसी (कोई भराव / किनारा नहीं),
            // ऊँचाई लिखावट के हिसाब से (कम-से-कम [rowH])
            layoutParams = AbsListView.LayoutParams(-1, -2)
            minimumHeight = rowH
            val p = dp(parent, 14f); setPadding(p, dp(parent, 8f), dp(parent, 10f), dp(parent, 8f))
            alpha = if (it.enabled) 1f else 0.45f
            setTag(R.id.plain_look_skip, true)
        }
        it.icon?.let { ic ->
            r.addView(android.widget.ImageView(c).apply { setImageDrawable(ic); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO },
                LinearLayout.LayoutParams(dp(parent, 36f), dp(parent, 36f)).apply { marginEnd = dp(parent, 12f) })
        }
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(c).apply {
            text = it.label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            setTextColor(k.text)
            UiLang.keep(this)
        })
        if (!it.sub.isNullOrBlank()) col.addView(TextView(c).apply {
            text = it.sub; setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); setTextColor(k.sub)
            setPadding(0, dp(parent, 2f), 0, 0)
            UiLang.keep(this)
        })
        r.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        it.action?.let { (t, run) ->
            r.addView(TextView(c).apply {
                text = t; setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); setTextColor(k.text); gravity = Gravity.CENTER
                background = Clay.chip(c, 16f, 3f)
                val ph = dp(parent, 10f); setPadding(ph, 0, ph, 0)
                minWidth = dp(parent, 44f)
                isClickable = true; isFocusable = true; isFocusableInTouchMode = false
                contentDescription = "$t ${it.label}"
                UiLang.keep(this)
                setOnClickListener { try { run() } catch (e: Exception) { Quiet.note(e) } }
            }, LinearLayout.LayoutParams(-2, dp(parent, 36f)).apply { marginStart = dp(parent, 8f) })
            r.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }
        // दाईं ओर धँसा चौकोर खाना: ✓ (नीला) सिर्फ़ चुने पर, बाकी खाली
        r.addView(Clay.tickView(c, it.checked, blue), Clay.tickLp(c))
        r.contentDescription = it.label.toString() + (if (it.checked) ", " + UiLang.s("चुना हुआ") else "")
        return r
    }

    // ------------------------------------------------------------------ सूची का नाम वाला खाना (बंद रूप)
    /**
     * उभरा खाना: ऊपर सूची का नाम ([title], हो तो), नीचे अभी चुना हुआ + दाईं ओर तीर (बंद ▾ / खुला ▴).
     * दबाओ = [onClick] (आम तौर पर [show] - उसी कार्ड में सूची खुले).
     */
    fun field(anchorCtx: android.content.Context, title: CharSequence? = null, onClick: (View) -> Unit): TextView = PickField(anchorCtx).apply {
        val k = ClayTheme.t
        val d = resources.displayMetrics.density
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); setTextColor(k.text)
        // 27 दिसंबर 2026 (मालिक: "DKAI orb के नीचे का नाम कट जाता है"): पूरा नाम अगली पंक्ति में, जितनी पंक्ति लगें
        maxLines = Int.MAX_VALUE; ellipsize = null
        setLineSpacing((2 * d), 1f)
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        minHeight = (52 * d).toInt()
        val p = (16 * d).toInt(); setPadding(p, (10 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
        // 27 दिसंबर 2026 (मालिक: "orb वाला डिब्बा पूरा नीला चमकता है, ऊपर की लिखावट पढ़ी नहीं जाती"): सूची खुलने पर (activated)
        // पहले accent से भर जाता था - अब बाकी कार्ड जैसा ही, खुलना सिर्फ़ तीर ▴ से दिखे
        background = Clay.chip(anchorCtx, 18f, 4f)
        setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, android.R.drawable.arrow_down_float, 0)
        compoundDrawableTintList = ColorStateList.valueOf(k.sub)
        compoundDrawablePadding = (8 * d).toInt()
        isClickable = true; isFocusable = true
        setTag(R.id.pick_box_field, true)
        if (!title.isNullOrBlank()) putTitle(title.toString())
        UiLang.keep(this)
        setOnClickListener { v -> onClick(v) }
        // ऊपर अलग से लिखा छोटा नाम (label) हो = वही इस खाने का नाम बने (मालिक: "हर सूची का अपना नाम, उसी पर दबाओ")
        if (title.isNullOrBlank()) addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.removeOnAttachStateChangeListener(this)
                if (titleOf(this@apply) != null) return
                val lbl = labelAbove(this@apply) ?: return
                putTitle(lbl.text.toString().trim()); lbl.visibility = View.GONE
            }
            override fun onViewDetachedFromWindow(v: View) = Unit
        })
    }

    /** नाम वाला खाना: [title] हो तो हर लिखे मान के ऊपर नाम (छोटे accent अक्षर) अपने-आप */
    private class PickField(c: android.content.Context) : androidx.appcompat.widget.AppCompatTextView(c) {
        var head: String? = null
        fun putTitle(t: String) { head = t; val v = text?.toString().orEmpty(); setText(v.substringAfter(t + "\n", v)) }
        override fun setText(text: CharSequence?, type: TextView.BufferType?) {
            val t = head
            if (t.isNullOrBlank() || text == null || text.startsWith(t + "\n")) { super.setText(text, type); return }
            val sb = android.text.SpannableStringBuilder(t)
            sb.setSpan(android.text.style.RelativeSizeSpan(0.82f), 0, sb.length, 0)
            sb.setSpan(android.text.style.StyleSpan(Typeface.BOLD), 0, sb.length, 0)
            sb.setSpan(android.text.style.ForegroundColorSpan(ClayTheme.t.accent), 0, sb.length, 0)
            sb.append("\n").append(text)
            super.setText(sb, TextView.BufferType.SPANNABLE)
        }
    }

    private fun titleOf(f: TextView): String? = (f as? PickField)?.head
    

    /** नाम वाले खाने में अभी चुना हुआ लिखो (नाम हो तो अपने-आप ऊपर) */
    fun setValue(f: TextView, value: CharSequence) {
        val t = titleOf(f)
        val want = if (t.isNullOrBlank()) value.toString() else t + "\n" + value
        if (f.text.toString() != want) f.text = value
    }

    /** चीज़ के ठीक ऊपर का छोटा, न दबने वाला नाम (एक पंक्ति) */
    private fun labelAbove(v: View): TextView? {
        val p = v.parent as? ViewGroup ?: return null
        val prev = p.getChildAt(p.indexOfChild(v) - 1) as? TextView ?: return null
        if (prev is android.widget.Button || prev is android.widget.EditText || prev is android.widget.CompoundButton) return null
        if (prev.isClickable || prev.getTag(R.id.pick_box_field) == true || prev.visibility != View.VISIBLE) return null
        val t = prev.text?.toString()?.trim().orEmpty()
        return prev.takeIf { t.isNotEmpty() && t.length <= PickRules.TITLE_MAX && '\n' !in t }
    }

    // ------------------------------------------------------------------ पुराने RadioGroup को कार्ड-सूची में बदलो
    private class Adopted(val field: TextView, val want: WeakHashMap<RadioButton, Boolean>) {
        var panel: View? = null
    }
    private val adopted = WeakHashMap<RadioGroup, Adopted>()

    /**
     * [root] के नीचे के हर RadioGroup (अभी के और बाद में जुड़ने वाले) को कार्ड के अंदर खुलने वाली सूची में बदलो.
     * RadioButton रहते हैं (छुपे), उनका listener / id / सहेजना वही - चुनाव = उसी बटन का दबना.
     * [afterPick] = चुनाव के बाद अपने-आप सहेजना (जैसे SettingsActivity.save(false)).
     */
    fun adoptRadios(root: View, afterPick: (() -> Unit)? = null) {
        val pass = Runnable { try { scan(root, afterPick) } catch (e: Exception) { Quiet.note(e) } }
        var queued = false
        val tick = Runnable { queued = false; pass.run() }
        root.viewTreeObserver.addOnGlobalLayoutListener { if (!queued) { queued = true; root.post(tick) } }
        root.post(pass)
    }

    /** एक बार, अभी (जैसे dialog का view) */
    fun adoptNow(root: View, afterPick: (() -> Unit)? = null) {
        try { scan(root, afterPick) } catch (e: Exception) { Quiet.note(e) }
    }

    private fun scan(v: View, afterPick: (() -> Unit)?) {
        if (v is RadioGroup) { adopt(v, afterPick); return }
        if (v is ViewGroup) for (i in 0 until v.childCount) scan(v.getChildAt(i), afterPick)
    }

    private fun radiosOf(g: RadioGroup) = (0 until g.childCount).mapNotNull { g.getChildAt(it) as? RadioButton }

    /** इस RadioGroup वाले कार्ड में यही अकेली सूची है? तो कार्ड खुलते ही सूची सीधे खुली मिले */
    private fun onlyListInCard(g: RadioGroup): Boolean {
        var p: View? = g.parent as? View
        while (p != null && p.getTag(R.id.pick_inline) != CARD_BODY) p = p.parent as? View
        val body = p as? ViewGroup ?: return false
        var lists = 0
        fun walk(v: View) {
            if (v is RadioGroup) { lists += if (radiosOf(v).size >= 2) 1 else 0; return }
            if (v is TextView && v.getTag(R.id.pick_box_field) == true) { lists++; return }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(body)
        return lists == 1
    }

    /** [CollapsibleSection] का body इसी निशान से पहचाना जाता है */
    const val CARD_BODY = "pick_card_body"

    private fun adopt(g: RadioGroup, afterPick: (() -> Unit)?) {
        val rbs = radiosOf(g)
        var a = adopted[g]
        if (a != null && a.field.parent !== g) { adopted.remove(g); a = null }   // removeAllViews से खाना हटा = फिर से बनाओ
        if (a == null) {
            if (rbs.size < 2) return
            val want = WeakHashMap<RadioButton, Boolean>()
            val lbl = labelAbove(g)
            lateinit var made: Adopted
            val f = field(g.context, lbl?.text) { toggle(g, made, afterPick) }
            lbl?.visibility = View.GONE
            made = Adopted(f, want)
            g.background = null
            g.orientation = LinearLayout.VERTICAL   // आड़ी (segmented) सूची भी - सूची नाम के नीचे खुले
            g.addView(f, 0, RadioGroup.LayoutParams(-1, -2))
            adopted[g] = made
            a = made
            for (rb in rbs) { a.want[rb] = rb.visibility == View.VISIBLE; rb.visibility = View.GONE }
            if (onlyListInCard(g)) g.post { if (a.panel == null && g.isAttachedToWindow) toggle(g, made, afterPick) }
        }
        // कोड ने कोई बटन दिखाया/नया जोड़ा = सूची में रहे, पर खुद छुपा रहे
        for (rb in rbs) {
            if (rb.visibility != View.GONE) { a.want[rb] = rb.visibility == View.VISIBLE; rb.visibility = View.GONE }
            else if (!a.want.containsKey(rb)) a.want[rb] = false
        }
        label(g, a)
        a.field.isEnabled = g.isEnabled
        a.field.alpha = if (g.isEnabled) 1f else 0.5f
    }

    private fun visibleRadios(g: RadioGroup, a: Adopted) = radiosOf(g).filter { a.want[it] == true }

    private fun label(g: RadioGroup, a: Adopted) {
        val on = radiosOf(g).firstOrNull { it.isChecked }
        setValue(a.field, on?.text?.toString()?.replace('\n', ' ') ?: UiLang.s("चुनें"))
    }

    /** नाम दबाया: सूची खुली हो तो बंद, नहीं तो ठीक नीचे (RadioGroup के अंदर) खुले - ताज़ा ✓ के साथ */
    private fun toggle(g: RadioGroup, a: Adopted, afterPick: (() -> Unit)?) {
        a.panel?.let { p -> (p.parent as? ViewGroup)?.removeView(p); a.panel = null; arrowOf(a.field, false); return }
        val rbs = visibleRadios(g, a)
        if (rbs.isEmpty()) return
        val panel = list(g.context, {
            rbs.map { rb ->
                val t = rb.text?.toString().orEmpty()
                val cut = t.indexOf('\n')
                if (cut > 0) Item(t.substring(0, cut), t.substring(cut + 1).replace('\n', ' '), rb.isChecked, rb.isEnabled && g.isEnabled)
                else Item(t, null, rb.isChecked, rb.isEnabled && g.isEnabled)
            }
        }) { i ->
            val rb = rbs[i]
            rb.performClick()   // जैसे उँगली से दबा: toggle + उसका listener
            label(g, a)
            afterPick?.invoke()
        }
        val at = g.indexOfChild(a.field)
        g.addView(panel, at + 1, RadioGroup.LayoutParams(-1, -2).apply { topMargin = dp(g, 8f) })
        a.panel = panel
        arrowOf(a.field, true)
    }
}
