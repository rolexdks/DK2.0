package com.dk.assistant

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * 15 दिसंबर 2026 (मालिक: "होम स्क्रीन / किसी और ऐप पर काम बोलूँ तो तुरंत छोटा सा पॉपअप - DK का लोगो, नोटबुक जैसे काम लिखे जाएँ,
 * हर काम के आगे गोल निशान, हो गया = ✓, 4 लाइन तक, ज़्यादा = अंदर स्क्रोल, नीचे Stop बटन जो सच में रोके; DK ऐप खुला = नहीं").
 *
 * Accessibility overlay (TYPE_ACCESSIBILITY_OVERLAY, DKIsland जैसा) - सिर्फ़ यह छोटा डिब्बा छूने लायक, बाकी स्क्रीन आर-पार.
 * नियम / नोटबुक [TaskPadCore] में (JVM test). Stop = [StopAll.now] (हर चलता काम एक साथ).
 */
@SuppressLint("StaticFieldLeak")
object TaskPad {
    const val PREF = "task_pad_on"
    private const val ROW_DP = 46f
    private const val W_DP = 260f
    /** 15 दिसंबर 2026 (मालिक: "थोड़ा ट्रांसपेरेंट, पीछे की स्क्रीन भी दिखे"): ~62% गहरा काँच */
    const val BG = 0x9E121218.toInt()
    private const val PX = "task_pad_x"
    private const val PY = "task_pad_y"

    private val main = Handler(Looper.getMainLooper())
    private var svc: DKAccessibilityService? = null
    private var wm: WindowManager? = null
    private var root: LinearLayout? = null
    private var lp: WindowManager.LayoutParams? = null
    private var list: LinearLayout? = null
    private var scroll: ScrollView? = null
    private var head: TextView? = null
    private var stopBtn: TextView? = null
    private var hiding = false
    private val views = LinkedHashMap<String, View>()
    private val marks = HashMap<String, TaskPadCore.State>()
    private val book = TaskPadCore.Book()

    private val ticker = Runnable { tick() }
    private val onTask = TaskStatus.Listener { _, _ -> poke() }
    private val onState: () -> Unit = { poke() }

    /** 31 दिसंबर 2026 (मालिक: "काम करते समय छोटा विंडो, जिसमें स्टॉप का ऑप्शन आता है - वह स्क्रीन पर नहीं आना चाहिए"):
     *  डिफ़ॉल्ट अब बंद. रोकना = "DK रुको / सब काम रोक दो" बोलकर (वही [StopAll.now]) */
    fun on(c: Context) = Prefs.bool(c, PREF, false)

    fun start(s: DKAccessibilityService) {
        svc = s; wm = s.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        TaskStatus.listen(onTask); DKState.listen(onState)
        poke()
    }

    fun stop() {
        TaskStatus.unlisten(onTask); DKState.unlisten(onState)
        main.removeCallbacks(ticker)
        main.post { remove() }
        svc = null
    }

    fun poke() {
        main.removeCallbacks(ticker)
        main.postDelayed(ticker, 120L)
    }

    private fun px(c: Context, dp: Float) = (dp * c.resources.displayMetrics.density).roundToInt()

    // ------------------------------------------------------------ असली चलते काम
    private fun sources(s: DKAccessibilityService, now: Long): List<TaskPadCore.Src> {
        val out = ArrayList<TaskPadCore.Src>()
        // "ये करो, फिर वो करो" वाली कतार: हर काम अलग पंक्ति
        try {
            // 15 दिसंबर 2026: क्रैश के बाद अपने-आप आगे चली सूची (DK लाइव बंद) भी दिखे
            val q = if (DKState.live || QueueSave.live) s.gemLive.taskQueue else null
            if (q != null) {
                val job = TaskStatus.get(TaskQueue.STATUS_KEY)
                val texts = q.texts()
                val res = q.results.toList()
                out += TaskPadCore.queueRows("q:${job?.started ?: 0L}", texts, res.map { it.ok }, job?.last.orEmpty(), q.stopped, res.map { it.why })
            }
        } catch (e: Exception) { Quiet.note(e) }
        // DK कंप्यूटर / कोडिंग / स्टूडियो / सोशल रिव्यू… (असली कदम के साथ)
        TaskStatus.all()
            .filter { it.key != TaskQueue.STATUS_KEY && (it.active || now - it.ended <= TaskPadCore.KEEP_MS) }
            .filter { it.key != com.dk.assistant.studio.StudioLink.KEY || com.dk.assistant.studio.StudioSession.busy || !it.active }
            .forEach { j -> out += TaskPadCore.Src("ts:${j.key}:${j.started}", j.task.ifBlank { j.who }, j.last, TaskPadCore.of(j.state), j.started) }
        // YouTube / Instagram / WhatsApp पोस्ट (SocialAgent)
        try {
            val sa = com.dk.assistant.agent.android.SocialAgent
            sa.lastReport?.takeIf { sa.startedAt > 0 }?.let { r ->
                val t = IslandCore.fromSocial(r.taskId, r.platform.label, r.action.name, r.status.name, r.message, r.step, r.totalSteps, sa.startedAt, sa.endedAt)
                val st = when { t.active -> TaskPadCore.State.RUNNING; t.ok -> TaskPadCore.State.DONE; else -> TaskPadCore.State.FAILED }
                out += TaskPadCore.Src("social:${t.id}", t.task, t.last, st, t.started)
            }
        } catch (e: Exception) { Quiet.note(e) }
        // सीधा फ़ोन वाला काम ("इंस्टाग्राम खोलो") - DK लाइव से या बिना
        WorkAwake.agentNow()?.let { a ->
            out += TaskPadCore.Src("agent:${a.since}", a.goal.trimEnd('…').ifBlank { "फ़ोन पर काम" }, a.step, TaskPadCore.State.RUNNING, a.since)
        }
        return out
    }

    // ------------------------------------------------------------ हर टिक
    private fun tick() {
        main.removeCallbacks(ticker)
        val s = svc ?: return
        val now = System.currentTimeMillis()
        val rows = book.sync(try { sources(s, now) } catch (e: Exception) { Quiet.note(e); emptyList() }, now, StopAll.stoppedAt)
        if (!TaskPadCore.wanted(on(s), AppVisible.visible, rows)) {
            if (AppVisible.visible || !on(s)) book.clear()     // DK ऐप खुला = वहीं दिखता है; बाहर आने पर पुरानी पंक्तियाँ न उछलें
            hide()
            main.postDelayed(ticker, 1_000L)
            return
        }
        if (root == null || hiding) show(s)
        render(s, rows)
        main.postDelayed(ticker, 500L)
    }

    // ------------------------------------------------------------ डिब्बा
    private fun show(s: DKAccessibilityService) {
        val w = wm ?: return
        root?.let { r ->
            // छिपते-छिपते फिर काम आया = वहीं वापस
            hiding = false; r.animate().cancel(); r.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180).start(); return
        }
        val card = build(s)
        val p = WindowManager.LayoutParams(
            px(s, W_DP), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            // 15 दिसंबर 2026: जहाँ आख़िरी बार खिसकाया था, वहीं
            x = Prefs.long(s, PX, px(s, 12f).toLong()).toInt(); y = Prefs.long(s, PY, px(s, 110f).toLong()).toInt()
        }
        dragBy(card, p)
        card.alpha = 0f; card.scaleX = 0.85f; card.scaleY = 0.85f
        try { w.addView(card, p) } catch (e: Exception) { DKLog.d("काम पॉपअप नहीं लगा: ${e.javaClass.simpleName}"); return }
        root = card; lp = p; hiding = false
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(DecelerateInterpolator()).start()
    }

    /** डिब्बा बनाओ (स्क्रीन पर लगाना [show] में; JVM screenshot test भी यही) */
    internal fun build(c: Context): DragBox {
        views.clear(); marks.clear()
        val card = DragBox(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(c, 12f), px(c, 10f), px(c, 12f), px(c, 10f))
            background = GradientDrawable().apply { setColor(BG); cornerRadius = px(c, 20f).toFloat(); setStroke(px(c, 1f), 0x40FFFFFF) }
            elevation = px(c, 10f).toFloat()
        }
        // ऊपर: DK का लोगो + "DK • 1/3 काम"
        val top = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(ImageView(c).apply { setImageResource(R.drawable.ic_dk); contentDescription = "DK" }, LinearLayout.LayoutParams(px(c, 24f), px(c, 24f)))
        val h = TextView(c).apply { setTextColor(0xFFFFFFFF.toInt()); textSize = 13f; setTypeface(typeface, Typeface.BOLD); text = "DK" }
        top.addView(h, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(c, 8f) })
        card.addView(top)
        // बीच: नोटबुक (4 लाइन, बाकी अंदर स्क्रोल)
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        val sc = ScrollView(c).apply { isVerticalScrollBarEnabled = true; isFillViewport = false; overScrollMode = View.OVER_SCROLL_NEVER; addView(col) }
        card.addView(sc, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(c, ROW_DP)).apply { topMargin = px(c, 6f) })
        // नीचे: Stop
        val stopV = TextView(c).apply {
            text = UiLang.s("■  रोको"); textSize = 13f; gravity = Gravity.CENTER; setTextColor(0xFFFFFFFF.toInt()); setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable().apply { setColor(0xFFDC2626.toInt()); cornerRadius = px(c, 14f).toFloat() }
            contentDescription = UiLang.s("सारे काम रोको")
            setOnClickListener { stopNow() }
        }
        card.addView(stopV, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(c, 36f)).apply { topMargin = px(c, 8f) })
        list = col; scroll = sc; head = h; stopBtn = stopV
        return card
    }

    /** test / नमूना: इन पंक्तियों के साथ बना डिब्बा */
    internal fun preview(c: Context, rows: List<TaskPadCore.Row>): View = build(c).also {
        render(c, rows)
        views.values.forEach { v -> v.animate().cancel(); v.alpha = 1f; v.translationY = 0f; dotOf(v).let { d -> d.animate().cancel(); d.alpha = 1f; d.scaleX = 1f; d.scaleY = 1f; d.tag = null } }
    }

    /** 15 दिसंबर 2026 (मालिक: "हाथ से छूकर स्क्रीन पर कहीं भी ले जा सकें"): पूरा डिब्बा कहीं से भी पकड़कर खिसकाओ */
    private fun dragBy(card: DragBox, p: WindowManager.LayoutParams) {
        var ox = 0; var oy = 0
        card.onDrag = { phase, dx, dy ->
            when (phase) {
                0 -> { ox = p.x; oy = p.y }
                1 -> {
                    p.x = (ox - dx).roundToInt().coerceAtLeast(0); p.y = (oy + dy).roundToInt().coerceAtLeast(0)
                    root?.let { r -> try { wm?.updateViewLayout(r, p) } catch (e: Exception) { Quiet.note(e) } }
                }
                else -> svc?.let { c -> Prefs.edit(c) { putLong(PX, p.x.toLong()); putLong(PY, p.y.toLong()) } }
            }
        }
    }

    /**
     * पूरा डिब्बा खिसकाने लायक: उँगली थोड़ी चली = खिसकाना (बटन का टैप / अंदर स्क्रोल पहले जैसा).
     * 4 से ज़्यादा काम हों और उँगली नोटबुक के अंदर ऊपर-नीचे चले = अंदर स्क्रोल, खिसकाना नहीं.
     */
    class DragBox(c: Context) : LinearLayout(c) {
        /** phase 0 = शुरू, 1 = चल रहा (dx, dy = कुल खिसका), 2 = छोड़ा */
        var onDrag: ((Int, Float, Float) -> Unit)? = null
        private val slop = android.view.ViewConfiguration.get(c).scaledTouchSlop
        private var sx = 0f
        private var sy = 0f
        private var dragging = false
        private var inScroll = false

        private fun scrollHit(ev: MotionEvent): Boolean {
            for (i in 0 until childCount) {
                val v = getChildAt(i)
                if (v is ScrollView && v.canScrollVertically(1) || v is ScrollView && v.canScrollVertically(-1)) {
                    if (ev.x >= v.left && ev.x <= v.right && ev.y >= v.top && ev.y <= v.bottom) return true
                }
            }
            return false
        }

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sx = ev.rawX; sy = ev.rawY; dragging = false; inScroll = scrollHit(ev) }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - sx
                    val dy = ev.rawY - sy
                    val far = dx * dx + dy * dy > slop * slop
                    val vertical = Math.abs(dy) > Math.abs(dx)
                    if (!dragging && far && !(inScroll && vertical)) { dragging = true; onDrag?.invoke(0, 0f, 0f) }
                }
            }
            return dragging
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sx = ev.rawX; sy = ev.rawY; dragging = true; onDrag?.invoke(0, 0f, 0f) }
                MotionEvent.ACTION_MOVE -> if (dragging) onDrag?.invoke(1, ev.rawX - sx, ev.rawY - sy)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) onDrag?.invoke(2, 0f, 0f)
                    dragging = false
                }
            }
            return true
        }
    }

    private fun stopNow() {
        val s = svc
        DKLog.d("काम पॉपअप: Stop दबाया")
        try { StopAll.now(s, "पॉपअप का Stop बटन") } catch (e: Exception) { Quiet.note(e) }
        svc?.let { render(it, book.stopAll(System.currentTimeMillis())) }
        poke()
    }

    private fun circle(c: Context, st: TaskPadCore.State, v: TextView) {
        val done = st == TaskPadCore.State.DONE
        val color = when (st) {
            TaskPadCore.State.DONE -> 0xFF22C55E.toInt()
            TaskPadCore.State.FAILED -> 0xFFF59E0B.toInt()
            TaskPadCore.State.CANCELLED -> 0xFFEF4444.toInt()
            TaskPadCore.State.PENDING -> 0x88FFFFFF.toInt()
            else -> 0xFF60A5FA.toInt()
        }
        v.text = if (st.active) "" else st.mark
        v.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            if (st.active) setColor(0x00000000) else setColor(color)
            setStroke(px(c, 2f), color)
        }
        if (st == TaskPadCore.State.RUNNING || st == TaskPadCore.State.WAITING) {
            if (v.animation == null && v.tag != "pulse") {
                v.tag = "pulse"
                v.animate().alpha(0.35f).setDuration(600).withEndAction { pulse(v) }.start()
            }
        } else {
            v.tag = null; v.animate().cancel(); v.alpha = 1f
            if (done || st == TaskPadCore.State.CANCELLED || st == TaskPadCore.State.FAILED) {
                v.scaleX = 0.4f; v.scaleY = 0.4f
                v.animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(OvershootInterpolator(2.2f)).start()
            }
        }
    }

    private fun pulse(v: View) {
        if (v.tag != "pulse") { v.alpha = 1f; return }
        v.animate().alpha(if (v.alpha < 0.6f) 1f else 0.35f).setDuration(600).withEndAction { pulse(v) }.start()
    }

    /** पंक्ति के हिस्से: 0 = गोल निशान, 1 = (नाम, कदम) */
    private fun dotOf(row: View): TextView = (row as ViewGroup).getChildAt(0) as TextView
    private fun textOf(row: View, i: Int): TextView = ((row as ViewGroup).getChildAt(1) as ViewGroup).getChildAt(i) as TextView

    private fun rowView(c: Context): View {
        val r = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val dot = TextView(c).apply { gravity = Gravity.CENTER; textSize = 11f; setTextColor(0xFF0B0B10.toInt()); setTypeface(typeface, Typeface.BOLD) }
        r.addView(dot, LinearLayout.LayoutParams(px(c, 20f), px(c, 20f)))
        val txt = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        txt.addView(TextView(c).apply { textSize = 13f; setTextColor(0xFFFFFFFF.toInt()); maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        txt.addView(TextView(c).apply { textSize = 11f; setTextColor(0xFFA1A1AA.toInt()); maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        r.addView(txt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(c, 10f) })
        r.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(c, ROW_DP))
        return r
    }

    private fun render(s: Context, rows: List<TaskPadCore.Row>) {
        val col = list ?: return
        head?.text = UiLang.s(TaskPadCore.header(rows))
        stopBtn?.let { b -> val can = TaskPadCore.canStop(rows); b.isEnabled = can; b.alpha = if (can) 1f else 0.45f }
        val ids = rows.map { it.id }.toSet()
        // हो चुका काम = धीरे से बाईं ओर निकलकर हटे
        views.entries.filter { it.key !in ids }.toList().forEach { (id, v) ->
            views.remove(id); marks.remove(id)
            v.animate().alpha(0f).translationX(-px(s, 40f).toFloat()).setDuration(260).withEndAction { col.removeView(v) }.start()
        }
        var newest: View? = null
        for (r in rows) {
            val v = views[r.id] ?: rowView(s).also { nv ->
                views[r.id] = nv; col.addView(nv)
                // नया काम = नीचे से धीरे से आए
                nv.alpha = 0f; nv.translationY = px(s, 18f).toFloat()
                nv.animate().alpha(1f).translationY(0f).setDuration(280).setInterpolator(DecelerateInterpolator()).start()
                newest = nv
            }
            textOf(v, 0).text = r.title
            // असली कदम जैसा का तैसा (अनुवाद से न बिगड़े); सिर्फ़ तय हालत ("हो गया") UiLang से
            textOf(v, 1).text = TaskPadCore.statusLine(r).let { t -> TaskPadCore.badgeLine(r, if (t == r.state.hi) UiLang.s(t) else t) }
            if (marks[r.id] != r.state) { marks[r.id] = r.state; circle(s, r.state, dotOf(v)) }
        }
        // 4 लाइन तक डिब्बा बढ़े, फिर अंदर स्क्रोल
        scroll?.let { sc ->
            val h = px(s, ROW_DP) * TaskPadCore.lines(rows)
            if (sc.layoutParams.height != h) { sc.layoutParams = sc.layoutParams.apply { height = h } }
            val focus = rows.firstOrNull { it.state.active }?.let { views[it.id] } ?: newest
            focus?.let { f -> sc.post { sc.smoothScrollTo(0, (f.top - px(s, ROW_DP)).coerceAtLeast(0)) } }
        }
    }

    private fun hide() {
        val r = root ?: return
        if (hiding) return
        hiding = true
        r.animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setDuration(220).withEndAction { if (hiding) remove() }.start()
    }

    private fun remove() {
        root?.let { r -> try { wm?.removeView(r) } catch (e: Exception) { Quiet.note(e) } }
        root = null; lp = null; list = null; scroll = null; head = null; stopBtn = null; hiding = false
        views.clear(); marks.clear()
    }
}
