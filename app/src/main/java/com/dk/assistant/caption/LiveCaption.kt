package com.dk.assistant.caption

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.dk.assistant.AppVisible
import com.dk.assistant.ChatActivity
import com.dk.assistant.DKAccessibilityService
import com.dk.assistant.DKLog
import com.dk.assistant.DKState
import com.dk.assistant.Mode
import com.dk.assistant.Prefs
import com.dk.assistant.Quiet
import com.dk.assistant.UiLang
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 31 दिसंबर 2026 (मालिक का वीडियो): DK ऐप से बाहर (होम / Chrome / WhatsApp…) -
 *  1. ऊपर छोटी काँच जैसी खिड़की: बाईं ओर लाल आवाज़-पट्टियाँ, मालिक की बात बोलते-बोलते लिखी जाए, DK के कदम / जवाब भी उसी में.
 *     4 लाइन तक खिड़की बढ़े, फिर उसी में ऊपर की ओर स्क्रॉल (सबसे नई लाइन हमेशा दिखे, ऊपर हल्का फेड).
 *  2. तैरते पात्र के पास छोटा bubble: अभी का कदम ("Chrome खोल रहा हूँ", "फ़ॉर्म भर रहा हूँ").
 *  3. काम का सच्चा नतीजा ([CaptionCore.result], सिर्फ़ AgentRunner की जाँच से): ✓ "हो गया" या ⚠ कारण + "चैट खोलें" + ✕,
 *     DK लाइव चालू हो तो "अगली बात बोलिए, या 'बस'".
 * DK ऐप सामने = कुछ नहीं (ऐप के अंदर अपना UI). Accessibility overlay - सिर्फ़ ये डिब्बे, बाकी स्क्रीन आर-पार.
 */
@SuppressLint("StaticFieldLeak")
object LiveCaption {
    const val PREF = "live_caption_on"
    fun on(c: Context) = Prefs.bool(c, PREF, true)

    private const val W_DP = 340f
    private const val TEXT_SP = 14.5f
    private const val INK = 0xFF1F2430.toInt()
    private const val INK_SOFT = 0xFF5B6170.toInt()
    // 31 दिसंबर 2026 (मालिक: "पीछे का थोड़ा ट्रांसपेरेंट, ताकि पीछे की चीज़ें दिखें")
    private const val GLASS = 0xB8F4F4F7.toInt()

    private val main = Handler(Looper.getMainLooper())
    private var svc: DKAccessibilityService? = null
    private var wm: WindowManager? = null

    // ऊपर वाली खिड़की
    private var cap: LinearLayout? = null
    private var capLp: WindowManager.LayoutParams? = null
    private var scroll: ScrollView? = null
    private var body: TextView? = null
    private var waves: Waves? = null
    private var cardBox: LinearLayout? = null
    private var talkRow: View? = null
    private var shownSig = ""
    private var cardSig = ""

    // पात्र के पास bubble
    private var bub: TextView? = null
    private var bubLp: WindowManager.LayoutParams? = null

    private val ticker = Runnable { tick() }
    private val onState: () -> Unit = { poke() }

    fun start(s: DKAccessibilityService) {
        svc = s; wm = s.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        DKState.listen(onState)
        CaptionBus.onChange = { poke() }
        GesturePass.add(pass)
        poke()
    }

    fun stop() {
        DKState.unlisten(onState)
        CaptionBus.onChange = null
        GesturePass.remove(pass)
        main.removeCallbacks(ticker)
        main.post { removeAll() }
        svc = null
    }

    fun poke() { main.removeCallbacks(ticker); main.postDelayed(ticker, 60L) }

    private fun px(c: Context, dp: Float) = (dp * c.resources.displayMetrics.density).roundToInt()

    private fun active(): Boolean {
        val m = DKState.shownMode()
        // DK लाइव में LISTENING हमेशा रहता है - तब खिड़की तभी टिके जब मालिक सच में बोल रहा हो (mic की आवाज़)
        // 2 जनवरी 2027 (मालिक: "जब बात नहीं हो रही, बॉक्स न दिखे"): सिर्फ़ mic की आवाज़ = ताज़ा बात हो तभी ([CaptionCore.activeNow])
        return CaptionCore.activeNow(m == Mode.WORKING || m == Mode.THINKING || m == Mode.SPEAKING,
            m == Mode.LISTENING && DKState.level > 0.08f, System.currentTimeMillis() - CaptionBus.changedAt())
    }

    // ------------------------------------------------------------ 2 जनवरी 2027: शब्दों जितना आकार, धीरे-धीरे
    private var sizeAnim: android.animation.ValueAnimator? = null
    private var maxW = 0

    /** पट्टियाँ + किनारे (लेख के अलावा की चौड़ाई) */
    private fun chromeW(c: Context) = px(c, 12f) + px(c, 14f) + px(c, 20f) + px(c, 10f)

    /** लेख की सबसे ज़्यादा चौड़ाई = हिंदी के [CaptionCore.FIT_WORDS] शब्द ([CaptionCore.FIT_SAMPLE]) */
    private fun maxTextW(tv: TextView): Float = tv.paint.measureText(CaptionCore.FIT_SAMPLE) * 1.08f

    /** लेख के हिसाब से खिड़की की चौड़ाई: छोटी बात = छोटी, 4 शब्द तक बढ़े, फिर नीचे की लाइन */
    private fun fitW(c: Context, tv: TextView, text: CharSequence): Int {
        val lines = text.toString().split('\n').map { tv.paint.measureText(it) }
        val w = CaptionCore.fitWidth(lines, tv.paint.measureText("नमस्ते"), maxTextW(tv)).roundToInt() + chromeW(c) + px(c, 2f)
        return minOf(w, maxW.takeIf { it > 0 } ?: w)
    }

    /** नए आकार तक धीरे-धीरे ([CaptionCore.GROW_MS]) - चौड़ाई भी, ऊँचाई भी (3 लाइन के बाद अंदर स्क्रॉल) */
    private fun resize(c: Context, w: Int) {
        val r = cap ?: return; val p = capLp ?: return
        r.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val h = r.measuredHeight
        val w0 = p.width; val h0 = if (p.height > 0) p.height else (r.height.takeIf { it > 0 } ?: h)
        if (kotlin.math.abs(w - w0) < 2 && kotlin.math.abs(h - h0) < 2) return
        sizeAnim?.cancel()
        sizeAnim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = CaptionCore.GROW_MS; interpolator = DecelerateInterpolator()
            addUpdateListener { a ->
                val f = a.animatedValue as Float
                val lp = capLp ?: return@addUpdateListener
                if (cap !== r) return@addUpdateListener
                lp.width = w0 + ((w - w0) * f).roundToInt(); lp.height = h0 + ((h - h0) * f).roundToInt()
                try { wm?.updateViewLayout(r, lp) } catch (e: Exception) { Quiet.note(e) }
                follow(c)
            }
            start()
        }
    }

    // ------------------------------------------------------------ हर टिक
    private fun tick() {
        main.removeCallbacks(ticker)
        val s = svc ?: return
        val now = System.currentTimeMillis()
        val inApp = AppVisible.visible
        val r = CaptionCore.result
        val card = CaptionCore.showCard(r, DKState.lastUserAt, now)
        val items = CaptionBus.items()
        val want = on(s) && !inApp && (card || CaptionCore.wanted(true, false, items.isNotEmpty(), active(), now - CaptionBus.changedAt()))
        if (!want) {
            hideCap(); hideBubble()
            if (inApp && (items.isNotEmpty() || r != null)) CaptionBus.clear()        // ऐप में = वहीं दिखता है; बाहर आने पर पुरानी बात न उछले
            main.postDelayed(ticker, 700L)
            return
        }
        showCap(s)
        if (card && r != null) renderCard(s, r) else renderText(s, CaptionCore.focus(items))
        // 31 दिसंबर 2026 (मालिक: "दो अलग पट्टियाँ नहीं, एक ही"): अलग bubble नहीं - कदम इसी पट्टी में (और चंदू के लैपटॉप पर)
        hideBubble()
        if (!card) follow(s)
        main.postDelayed(ticker, 250L)
    }

    // ------------------------------------------------------------ ऊपर वाली खिड़की
    @SuppressLint("ClickableViewAccessibility")
    private fun showCap(s: DKAccessibilityService) {
        val w = wm ?: return
        val old = cap
        if (old != null) {
            // छिपते-छिपते फिर बात आई = वहीं वापस
            if (old.tag != "in") { old.tag = "in"; old.animate().cancel(); old.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(200).start() }
            return
        }
        val dm = s.resources.displayMetrics
        // 31 दिसंबर 2026 (मालिक: "पूरा स्क्रीन में नहीं आ रहा"): किनारों से 12dp अंदर, कभी बाहर नहीं
        val width = minOf(px(s, W_DP), dm.widthPixels - px(s, 24f), if (FloatAnchor.shown) (dm.widthPixels * 0.78f).roundToInt() else Int.MAX_VALUE)
        maxW = width   // कार्ड (बटन वाला) इतना; बात वाली पट्टी शब्दों जितनी ([fitW])
        val root = LinearLayout(s).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(s, 12f), px(s, 10f), px(s, 14f), px(s, 10f))
            background = GradientDrawable().apply { setColor(GLASS); cornerRadius = px(s, 18f).toFloat(); setStroke(px(s, 1f), 0x22000000) }
            elevation = px(s, 8f).toFloat()
        }
        // बात वाली पंक्ति: पट्टियाँ + स्क्रॉल होने वाला लेख
        val row = LinearLayout(s).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP }
        val wv = Waves(s)
        row.addView(wv, LinearLayout.LayoutParams(px(s, 20f), px(s, 18f)).apply { topMargin = px(s, 2f); marginEnd = px(s, 10f) })
        val tv = TextView(s).apply {
            setTextColor(INK); setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_SP); setLineSpacing(0f, 1.12f)
            includeFontPadding = false
        }
        val sc = object : ScrollView(s) {
            // 4 लाइन से ऊँची न हो - बाकी अंदर स्क्रॉल
            override fun onMeasure(wSpec: Int, hSpec: Int) {
                val maxH = tv.lineHeight * CaptionCore.MAX_LINES + paddingTop + paddingBottom
                super.onMeasure(wSpec, View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST))
            }
        }.apply {
            isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(px(s, 14f))
            addView(tv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        row.addView(sc, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(row)
        // नतीजे वाला कार्ड (छिपा)
        val cb = LinearLayout(s).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        root.addView(cb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // 2 जनवरी 2027 (मालिक: "पहले छोटा आए"): शुरू में एक शब्द जितनी, फिर [resize]
        val p = WindowManager.LayoutParams(
            minOf(width, tv.paint.measureText("नमस्ते").roundToInt() + chromeW(s)), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (dm.widthPixels - width) / 2
            y = capY(s)
            // कार्ड (बटन वाला) न हो तो पट्टी छूने लायक नहीं - नीचे वाला ऐप / DK का टैप सीधे पहुँचे
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        root.alpha = 0f; root.translationY = px(s, 6f).toFloat(); root.scaleX = 0.88f; root.scaleY = 0.88f; root.tag = "in"
        try { w.addView(root, p) } catch (e: Exception) { DKLog.d("बात वाली खिड़की नहीं लगी: ${e.javaClass.simpleName}"); return }
        cap = root; capLp = p; scroll = sc; body = tv; waves = wv; cardBox = cb; talkRow = row; shownSig = ""; cardSig = ""
        root.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(240).setInterpolator(DecelerateInterpolator()).start()
    }

    /** पात्र दिख रहा = उसके ठीक ऊपर; नहीं = स्क्रीन के ऊपरी हिस्से में (status bar से नीचे) */
    private fun capY(c: Context): Int {
        val dm = c.resources.displayMetrics
        val top = px(c, 64f)
        if (!FloatAnchor.shown) return (dm.heightPixels * 0.2f).roundToInt().coerceAtLeast(top)
        val above = FloatAnchor.y - px(c, 112f)
        return above.coerceIn(top, (dm.heightPixels * 0.55f).roundToInt())
    }

    private fun renderText(s: Context, items: List<CaptionCore.Item>) {
        val tv = body ?: return
        cardBox?.visibility = View.GONE
        talkRow?.visibility = View.VISIBLE
        cardSig = ""
        waves?.listening = DKState.shownMode() == Mode.LISTENING || DKState.level > 0.08f
        val sig = items.joinToString("\n") { it.kind.name + it.text }
        if (sig == shownSig) return
        shownSig = sig
        val sb = SpannableStringBuilder()
        for ((i, it) in items.withIndex()) {
            if (i > 0) sb.append('\n')
            val st = sb.length
            if (it.kind == CaptionCore.Kind.DK) {
                sb.append("• ").append(it.text)
                sb.setSpan(ForegroundColorSpan(INK_SOFT), st, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            } else {
                sb.append(it.text)
                sb.setSpan(StyleSpan(Typeface.NORMAL), st, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        tv.text = sb
        resize(s, fitW(s, tv, sb))
        // नई लाइन = नीचे तक खिसको (पुरानी ऊपर निकल जाएँ) - layout होने के बाद
        scroll?.let { sc -> sc.post { sc.fullScroll(View.FOCUS_DOWN); follow(s) } }
    }

    /**
     * 31 दिसंबर 2026 (मालिक: "चंदू के साइड में एक पट्टी"): चंदू दिख रहा = उसके सिर के पास ([StripPlace]); नहीं = ऊपर बीच में.
     * हमेशा स्क्रीन के अंदर. कार्ड (बटन) हो तभी छूने लायक.
     */
    private fun follow(c: Context, touch: Boolean = false) {
        val r = cap ?: return; val p = capLp ?: return
        val dm = c.resources.displayMetrics
        val h = p.height.takeIf { it > 0 } ?: r.height.takeIf { it > 0 } ?: r.measuredHeight
        val (nx, ny) = if (FloatAnchor.shown && h > 0)
            StripPlace.place(FloatAnchor.x, FloatAnchor.y, FloatAnchor.w, FloatAnchor.h, dm.widthPixels, dm.heightPixels, p.width, h, px(c, 40f))
        else ((dm.widthPixels - p.width) / 2) to capY(c)
        val f = if (touch) p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv() else p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        val ff = if (GesturePass.passing) f or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else f
        if (kotlin.math.abs(ny - p.y) < px(c, 4f) && kotlin.math.abs(nx - p.x) < px(c, 4f) && ff == p.flags) return
        p.x = nx; p.y = ny; p.flags = ff
        try { wm?.updateViewLayout(r, p) } catch (e: Exception) { Quiet.note(e) }
    }

    /** DK का अपना टैप (gesture) = उस पल पट्टी आर-पार ([GesturePass]) */
    private val pass: (Boolean) -> Unit = { on ->
        val r = cap; val p = capLp
        if (r != null && p != null) {
            val f = if (on) p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            else if (cardBox?.visibility == View.VISIBLE) p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv() else p.flags
            if (f != p.flags) { p.flags = f; try { wm?.updateViewLayout(r, p) } catch (e: Exception) { Quiet.note(e) } }
        }
    }

    private fun renderCard(s: DKAccessibilityService, r: CaptionCore.Result) {
        val cb = cardBox ?: return
        talkRow?.visibility = View.GONE
        cb.visibility = View.VISIBLE
        val live = DKState.live
        val sig = "${r.ok}|${r.text}|${r.at}|$live"
        if (sig == cardSig) return
        cardSig = sig; shownSig = ""
        cb.removeAllViews()
        cap?.post { follow(s, touch = true) }
        val head = LinearLayout(s).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val mark = TextView(s).apply {
            text = if (r.ok) "✓" else "!"; gravity = Gravity.CENTER; setTextColor(0xFFFFFFFF.toInt()); textSize = 13f; setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (r.ok) 0xFF22C55E.toInt() else 0xFFF59E0B.toInt()) }
        }
        head.addView(mark, LinearLayout.LayoutParams(px(s, 22f), px(s, 22f)))
        head.addView(TextView(s).apply {
            text = CaptionCore.cardText(r); setTextColor(INK); setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_SP); maxLines = 4
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(s, 10f) })
        cb.addView(head)
        val btns = LinearLayout(s).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        btns.addView(TextView(s).apply {
            text = UiLang.s("चैट खोलें"); gravity = Gravity.CENTER; setTextColor(0xFFC2410C.toInt()); textSize = 13f; setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable().apply { setColor(0xFFFDE2D3.toInt()); cornerRadius = px(s, 14f).toFloat() }
            setOnClickListener { openChat(s) }
        }, LinearLayout.LayoutParams(0, px(s, 34f), 1f))
        btns.addView(TextView(s).apply {
            text = "✕"; gravity = Gravity.CENTER; setTextColor(INK_SOFT); textSize = 14f
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFFE5E7EB.toInt()) }
            contentDescription = UiLang.s("बंद करें")
            setOnClickListener { CaptionBus.clear(); poke() }
        }, LinearLayout.LayoutParams(px(s, 34f), px(s, 34f)).apply { marginStart = px(s, 10f) })
        cb.addView(btns, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(s, 10f) })
        if (live) cb.addView(TextView(s).apply {
            text = UiLang.s("🎤 अगली बात बोलिए, या \"बस\""); gravity = Gravity.CENTER; setTextColor(INK_SOFT); textSize = 11.5f
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(s, 8f) })
        if (maxW > 0) resize(s, maxW)   // कार्ड = पूरी चौड़ाई (बटन)
        mark.scaleX = 0.4f; mark.scaleY = 0.4f
        mark.animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(OvershootInterpolator(2.2f)).start()
    }

    private fun openChat(s: DKAccessibilityService) {
        try { s.startActivity(Intent(s, ChatActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { Quiet.note(e) }
        CaptionBus.clear()
    }

    private fun hideCap() {
        val c = cap ?: return
        if (c.tag == "out") return
        c.tag = "out"
        c.animate().cancel()
        c.animate().alpha(0f).translationY(px(c.context, 6f).toFloat()).scaleX(0.9f).scaleY(0.9f).setDuration(260)
            .setInterpolator(android.view.animation.AccelerateInterpolator()).withEndAction { if (c.tag == "out") removeCap() }.start()
    }

    private fun removeCap() {
        sizeAnim?.cancel(); sizeAnim = null
        cap?.let { r -> try { wm?.removeView(r) } catch (e: Exception) { Quiet.note(e) } }
        cap = null; capLp = null; scroll = null; body = null; waves = null; cardBox = null; talkRow = null; shownSig = ""; cardSig = ""
    }

    private fun hideBubble() {
        bub?.let { b -> try { wm?.removeView(b) } catch (e: Exception) { Quiet.note(e) } }
        bub = null; bubLp = null
    }

    private fun removeAll() { removeCap(); hideBubble() }

    /** बाईं ओर की लाल आवाज़-पट्टियाँ: मालिक बोल रहा = mic की आवाज़ के साथ उछलें; नहीं = धीमी साँस */
    private class Waves(c: Context) : View(c) {
        var listening = false
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE5484D.toInt() }
        private val r = RectF()
        override fun onDraw(cv: Canvas) {
            val n = 4
            val gap = width / (n * 2f)
            val bw = gap
            val t = SystemClock.uptimeMillis() / 140.0
            val lvl = if (listening) (0.35f + DKState.level * 1.4f).coerceAtMost(1f) else 0.3f
            for (i in 0 until n) {
                val k = (0.45 + 0.55 * kotlin.math.abs(sin(t + i * 1.3))).toFloat() * lvl
                val h = (height * k).coerceAtLeast(height * 0.22f)
                val x = i * (bw + gap) + gap / 2
                r.set(x, (height - h) / 2f, x + bw, (height + h) / 2f)
                cv.drawRoundRect(r, bw / 2, bw / 2, paint)
            }
            if (isAttachedToWindow) postInvalidateDelayed(50L)
        }
    }
}
