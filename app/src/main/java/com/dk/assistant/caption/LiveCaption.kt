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
    private const val GLASS = 0xEFF4F4F7.toInt()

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
        poke()
    }

    fun stop() {
        DKState.unlisten(onState)
        CaptionBus.onChange = null
        main.removeCallbacks(ticker)
        main.post { removeAll() }
        svc = null
    }

    fun poke() { main.removeCallbacks(ticker); main.postDelayed(ticker, 60L) }

    private fun px(c: Context, dp: Float) = (dp * c.resources.displayMetrics.density).roundToInt()

    private fun active(): Boolean {
        val m = DKState.shownMode()
        // DK लाइव में LISTENING हमेशा रहता है - तब खिड़की तभी टिके जब मालिक सच में बोल रहा हो (mic की आवाज़)
        return m == Mode.WORKING || m == Mode.THINKING || m == Mode.SPEAKING || (m == Mode.LISTENING && DKState.level > 0.08f)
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
        if (card && r != null) renderCard(s, r) else renderText(s, items)
        renderBubble(s, if (card) "" else CaptionBus.bubble())
        main.postDelayed(ticker, 250L)
    }

    // ------------------------------------------------------------ ऊपर वाली खिड़की
    @SuppressLint("ClickableViewAccessibility")
    private fun showCap(s: DKAccessibilityService) {
        val w = wm ?: return
        val old = cap
        if (old != null) {
            // छिपते-छिपते फिर बात आई = वहीं वापस
            if (old.tag != "in") { old.tag = "in"; old.animate().cancel(); old.animate().alpha(1f).translationY(0f).setDuration(180).start() }
            return
        }
        val dm = s.resources.displayMetrics
        val width = minOf(px(s, W_DP), (dm.widthPixels * 0.9f).roundToInt())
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

        val p = WindowManager.LayoutParams(
            width, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = capY(s)
        }
        root.alpha = 0f; root.translationY = -px(s, 10f).toFloat(); root.tag = "in"
        try { w.addView(root, p) } catch (e: Exception) { DKLog.d("बात वाली खिड़की नहीं लगी: ${e.javaClass.simpleName}"); return }
        cap = root; capLp = p; scroll = sc; body = tv; waves = wv; cardBox = cb; talkRow = row; shownSig = ""; cardSig = ""
        root.animate().alpha(1f).translationY(0f).setDuration(220).setInterpolator(DecelerateInterpolator()).start()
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
        // नई लाइन = नीचे तक खिसको (पुरानी ऊपर निकल जाएँ) - layout होने के बाद
        scroll?.let { sc -> sc.post { sc.fullScroll(View.FOCUS_DOWN) } }
        follow(s)
    }

    /** पात्र खिसका = खिड़की भी उसके ऊपर */
    private fun follow(c: Context) {
        val r = cap ?: return; val p = capLp ?: return
        val ny = capY(c)
        if (kotlin.math.abs(ny - p.y) < px(c, 6f)) return
        p.y = ny
        try { wm?.updateViewLayout(r, p) } catch (e: Exception) { Quiet.note(e) }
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
        mark.scaleX = 0.4f; mark.scaleY = 0.4f
        mark.animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(OvershootInterpolator(2.2f)).start()
        follow(s)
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
        c.animate().alpha(0f).translationY(-px(c.context, 8f).toFloat()).setDuration(200).withEndAction { if (c.tag == "out") removeCap() }.start()
    }

    private fun removeCap() {
        cap?.let { r -> try { wm?.removeView(r) } catch (e: Exception) { Quiet.note(e) } }
        cap = null; capLp = null; scroll = null; body = null; waves = null; cardBox = null; talkRow = null; shownSig = ""; cardSig = ""
    }

    // ------------------------------------------------------------ पात्र के पास bubble
    private fun renderBubble(s: DKAccessibilityService, text: String) {
        if (text.isBlank() || !FloatAnchor.shown || DKState.shownMode() == Mode.LISTENING && DKState.level > 0.08f) { hideBubble(); return }
        val w = wm ?: return
        val dm = s.resources.displayMetrics
        val tv = bub ?: TextView(s).apply {
            setTextColor(INK); textSize = 12f; maxLines = 1; setPadding(px(s, 10f), px(s, 5f), px(s, 10f), px(s, 5f))
            background = GradientDrawable().apply { setColor(0xF7FFFFFF.toInt()); cornerRadius = px(s, 12f).toFloat(); setStroke(px(s, 1f), 0x1F000000) }
            elevation = px(s, 4f).toFloat()
        }.also { nv ->
            val p = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.START }
            try { w.addView(nv, p) } catch (e: Exception) { Quiet.note(e); return }
            bub = nv; bubLp = p
            nv.alpha = 0f; nv.animate().alpha(1f).setDuration(160).start()
        }
        if (tv.text.toString() != text) tv.text = text
        val p = bubLp ?: return
        tv.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val bw = tv.measuredWidth
        // पात्र के बाएँ-ऊपर (दाईं ओर हो तो), बाईं ओर हो तो दाएँ-ऊपर
        val leftSide = FloatAnchor.x + FloatAnchor.w / 2 > dm.widthPixels / 2
        val nx = (if (leftSide) FloatAnchor.x - bw + FloatAnchor.w / 4 else FloatAnchor.x + FloatAnchor.w * 3 / 4).coerceIn(0, (dm.widthPixels - bw).coerceAtLeast(0))
        val ny = (FloatAnchor.y + FloatAnchor.h / 8).coerceAtLeast(0)
        if (nx != p.x || ny != p.y) { p.x = nx; p.y = ny; try { w.updateViewLayout(tv, p) } catch (e: Exception) { Quiet.note(e) } }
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
