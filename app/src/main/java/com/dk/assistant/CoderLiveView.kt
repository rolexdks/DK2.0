package com.dk.assistant

import android.animation.ValueAnimator
import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.WeakHashMap

/**
 * 2 दिसंबर 2026 (मालिक: "रोशनी का बहाव - कोई भी काम चलते समय उस पंक्ति के ऊपर से बहुत हल्की रोशनी की पट्टी बाएँ से
 * दाएँ जाए और लौटे। यह InfiniteTransition और ग्रेडिएंट ब्रश से हो").
 *
 * यह ऐप Jetpack Compose पर नहीं, Android View पर बना है (Compose जोड़ने से APK 1 MB से ज़्यादा बढ़ता - ApkSizeRuleTest).
 * इसलिए वही चीज़ View के बराबर तरीके से: InfiniteTransition = अनंत [ValueAnimator] (REVERSE = जाए और लौटे),
 * ग्रेडिएंट ब्रश = [LinearGradient] shader (पारदर्शी → बहुत हल्का सफ़ेद → पारदर्शी). पंक्ति के ऊपर overlay में, पाठ को छुए बिना.
 * काम रुका ([off]) या पंक्ति स्क्रीन से हटी = animation तुरंत बंद (बैटरी/CPU नहीं खाता).
 */
class LiveGlow private constructor(private val v: View) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val m = Matrix()
    private var shaderW = 0
    private var pos = 0f
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = SWEEP_MS; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
        interpolator = AccelerateDecelerateInterpolator()
        addUpdateListener { pos = it.animatedValue as Float; invalidateSelf() }
    }
    private val detach = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(x: View) { if (on) anim.start() }
        override fun onViewDetachedFromWindow(x: View) { anim.cancel() }
    }
    private val layout = View.OnLayoutChangeListener { x, _, _, _, _, _, _, _, _ -> setBounds(0, 0, x.width, x.height) }
    private var on = false

    override fun draw(c: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        val w = (b.width() * BAND).toInt().coerceAtLeast(1)
        if (w != shaderW) {
            shaderW = w
            paint.shader = LinearGradient(0f, 0f, w.toFloat(), 0f, intArrayOf(0, COLOR, 0), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        }
        m.setTranslate(-w + (b.width() + w) * pos, 0f)
        paint.shader?.setLocalMatrix(m)
        c.drawRect(b, paint)
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { paint.colorFilter = cf }
    @Deprecated("Drawable API") override fun getOpacity() = PixelFormat.TRANSLUCENT

    private fun start() {
        if (on) return
        on = true
        setBounds(0, 0, v.width, v.height)
        v.overlay.add(this)
        v.addOnLayoutChangeListener(layout)
        v.addOnAttachStateChangeListener(detach)
        if (v.isAttachedToWindow) anim.start()
    }

    private fun stop() {
        if (!on) return
        on = false
        anim.cancel()
        v.overlay.remove(this)
        v.removeOnLayoutChangeListener(layout)
        v.removeOnAttachStateChangeListener(detach)
    }

    companion object {
        /** रोशनी कितनी हल्की: सफ़ेद, ~11% (चुभने वाली नहीं) */
        const val COLOR = 0x1CFFFFFF
        /** पट्टी की चौड़ाई = पंक्ति की 35% */
        const val BAND = 0.35f
        /** एक तरफ़ जाने का समय */
        const val SWEEP_MS = 1500L
        private val all = WeakHashMap<View, LiveGlow>()

        /** इस पंक्ति पर रोशनी चालू/बंद */
        fun set(v: View, glowing: Boolean) {
            if (glowing) all.getOrPut(v) { LiveGlow(v) }.start() else all.remove(v)?.stop()
        }
    }
}

/** "सोच" का बॉक्स: ऊपर हल्का फेड (नीचे नहीं), बिना scrollbar */
class ThinkBox(ctx: Context) : ScrollView(ctx) {
    init {
        isVerticalFadingEdgeEnabled = true
        setFadingEdgeLength((26 * resources.displayMetrics.density).toInt())
        isVerticalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
    }
    override fun getBottomFadingEdgeStrength() = 0f
    /** हमेशा पूरा फेड (बॉक्स हमेशा नीचे तक स्क्रॉल रहता है, ऊपर का पुराना हिस्सा धुंधला) */
    override fun getTopFadingEdgeStrength() = if (canScrollVertically(-1)) 1f else 0f
}

/**
 * 2 दिसंबर 2026 (मालिक): कोड एजेंट की चैट में काम का लाइव दृश्य - काम के बीच, चैट में उसी जगह:
 *  1) पूरे हुए पुराने कदम एक लाइन में "✓ N कदम पूरे हुए" (टैप = खुले), बीच में एजेंट की छोटी हिंदी लाइनें
 *  2) "सोच रहा है…" + तय ऊँचाई (120dp) का बॉक्स, अपने-आप नीचे स्क्रॉल, ऊपर फेड; काम खत्म = सिकुड़कर गायब
 *  3) औज़ार की लाइन: GitHub आइकन + "GitHub… listWorkflowRuns", टैप = विवरण, पूरा होने पर "पूरा हुआ"
 *  4) "फ़ाइल बदली: नाम.kt" + "प्रीव्यू" बटन - कोड पैनल सिर्फ़ प्रीव्यू दबाने पर ([onPreview]), अपने-आप कभी नहीं
 *  8) चलती पंक्ति पर बहुत हल्की रोशनी ([LiveGlow])
 *
 * तेज़ी/memory: [CoderLive] खुद सीमित है; यहाँ सिर्फ़ आख़िरी [WINDOW] पंक्तियाँ बनी रहती हैं (id से दोबारा इस्तेमाल - हर नई
 * लाइन पर पूरी सूची दोबारा नहीं बनती). पुराने कदमों की सूची सिर्फ़ टैप करने पर बनती है. स्क्रीन अपडेट हर ~120ms में एक बार.
 */
class CoderLiveView(ctx: Context, private val onPreview: (CoderLive.Event) -> Unit) : LinearLayout(ctx) {
    private val dp = resources.displayMetrics.density
    private val ui = Handler(Looper.getMainLooper())
    private val doneRow = TextView(ctx)
    private val doneList = LinearLayout(ctx).apply { orientation = VERTICAL; visibility = GONE }
    private val recent = LinearLayout(ctx).apply { orientation = VERTICAL }
    private val thinkHead = TextView(ctx)
    private val thinkBox = ThinkBox(ctx)
    private val thinkText = TextView(ctx)
    private val rows = LinkedHashMap<Long, View>()
    private var expanded = false
    private var frozen = false
    private var seen = -1L
    private var queued = false
    // सोच का पाठ: धीरे-धीरे टाइप होता दिखे (जवाब पूरा एक साथ आता है)
    private var thinkTarget = ""
    private var thinkShown = 0
    private val boxH = (THINK_DP * dp).toInt()

    private val pull = Runnable { queued = false; refresh() }
    private val listener: () -> Unit = { if (!queued) { queued = true; ui.postDelayed(pull, UPDATE_MS) } }
    private val typeStep = object : Runnable {
        override fun run() {
            if (thinkShown >= thinkTarget.length) return
            thinkShown = (thinkShown + ((thinkTarget.length - thinkShown) / 24).coerceIn(6, 160)).coerceAtMost(thinkTarget.length)
            thinkText.text = thinkTarget.substring(0, thinkShown)
            thinkBox.post { thinkBox.scrollTo(0, (thinkText.height - thinkBox.height).coerceAtLeast(0)) }
            ui.postDelayed(this, 16)
        }
    }

    init {
        orientation = VERTICAL
        setBackgroundResource(R.drawable.glass_card)
        val p = (12 * dp).toInt(); setPadding(p, (9 * dp).toInt(), p, (9 * dp).toInt())
        contentDescription = "काम का लाइव दृश्य"
        doneRow.apply {
            textSize = 13f; setTextColor(0xCCFFFFFF.toInt()); setTypeface(typeface, Typeface.BOLD); visibility = GONE
            setPadding(0, (2 * dp).toInt(), 0, (4 * dp).toInt()); isClickable = true; isFocusable = true
            setOnClickListener { expanded = !expanded; fillDone() }
        }
        addView(doneRow); addView(doneList); addView(recent)
        thinkHead.apply {
            text = "सोच रहा है…"; textSize = 13f; setTextColor(0xE6FFFFFF.toInt()); visibility = GONE
            setPadding(0, (6 * dp).toInt(), 0, (4 * dp).toInt())
        }
        addView(thinkHead, LayoutParams(-1, -2))
        thinkText.apply {
            textSize = 11.5f; typeface = Typeface.MONOSPACE; setTextColor(0xB8FFFFFF.toInt()); setLineSpacing(0f, 1.1f)
            val q = (8 * dp).toInt(); setPadding(q, q, q, q)
        }
        thinkBox.addView(thinkText)
        thinkBox.background = GradientDrawable().apply { cornerRadius = 10 * dp; setColor(0x26000000) }
        thinkBox.visibility = GONE
        addView(thinkBox, LayoutParams(-1, boxH))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!frozen) { CoderLive.listener = listener; refresh() }
    }

    override fun onDetachedFromWindow() {
        if (CoderLive.listener === listener) CoderLive.listener = null
        ui.removeCallbacks(pull); ui.removeCallbacks(typeStep)
        rows.values.forEach { LiveGlow.set(it, false) }
        super.onDetachedFromWindow()
    }

    /** काम खत्म: आख़िरी हाल दिखाकर रुक जाओ - सब कदम सिमटे, सोच का बॉक्स सिकुड़कर गायब, रोशनी बंद */
    fun freeze() {
        if (frozen) return
        refresh()
        frozen = true
        if (CoderLive.listener === listener) CoderLive.listener = null
        ui.removeCallbacks(pull)
        rows.values.forEach { LiveGlow.set(it, false) }
        LiveGlow.set(thinkHead, false)
        // सिर्फ़ फ़ाइल वाली पंक्तियाँ बचें (प्रीव्यू बाद में भी खुले), बाकी "N कदम पूरे हुए" में
        val keep = rows.filterValues { (it.tag as? CoderLive.Event)?.kind == CoderLive.Kind.FILE }.keys.toList().takeLast(4).toSet()
        val gone = rows.keys.filter { it !in keep }
        val goneEvents = gone.mapNotNull { rows[it]?.tag as? CoderLive.Event }
        gone.forEach { id -> rows.remove(id)?.let { recent.removeView(it) } }
        allDone = (allDone + goneEvents).distinctBy { it.id }.sortedBy { it.id }
        fillDone()
        collapseThink()
    }

    private var allDone: List<CoderLive.Event> = emptyList()
    private var doneShown = -1L

    private fun refresh() {
        if (frozen) return
        val v = CoderLive.view()
        if (CoderLive.version == seen && v.active) return
        seen = CoderLive.version
        // सारी घटनाएँ समय के क्रम में → आख़िरी WINDOW दिखें, बाकी सिमटें
        val all = v.all
        val win = all.takeLast(WINDOW)
        val winIds = win.map { it.id }.toSet()
        rows.keys.filter { it !in winIds }.forEach { id -> rows.remove(id)?.let { LiveGlow.set(it, false); recent.removeView(it) } }
        allDone = all.filter { it.id !in winIds }
        val newest = win.lastOrNull()?.id
        win.forEach { e ->
            val row = rows[e.id] ?: makeRow(e).also { rows[e.id] = it; recent.addView(it) }
            updateRow(row, e)
            val glowing = v.active && (e.state == CoderLive.State.RUNNING || (e.id == newest && e.kind != CoderLive.Kind.TOOL))
            LiveGlow.set(row, glowing)
        }
        fillDone()
        // 6 दिसंबर 2026 (मालिक: "सोच नहीं रहा तब भी thinking"): ऊपर की लाइन सिर्फ़ असली हालत से ([CoderLive.phaseLabel]) -
        // जवाब का इंतज़ार / Thinking (असली reasoning पर) / Reading X / Editing X / Running X. कुछ नहीं चल रहा = छिपी.
        // चमक (shimmer) वही [LiveGlow], सिर्फ़ चलती हालत पर. बॉक्स में AI के लौटे पाठ (पहले की तरह).
        val thinkOn = v.active && v.think.isNotEmpty()
        // 21 दिसंबर 2026 (मालिक): काम चलते समय लाइन कभी खाली नहीं (Reading file / Writing / Creating new file / Removing /
        // Thinking / Checking PR / Working) = चमक लगातार; काम खत्म (active false) = लाइन और चमक दोनों बंद
        val now = if (v.active) CoderLive.screenLabel(v.phase, CoderLive.phaseVerb, v.phaseOf, CoderLive.phaseLabel(v.phase, v.phaseOf)) else ""
        thinkHead.visibility = if (now.isNotEmpty() || thinkOn) VISIBLE else GONE
        thinkHead.text = now.ifEmpty { "AI का पाठ" }
        LiveGlow.set(thinkHead, now.isNotEmpty())
        if (thinkOn) {
            if (thinkBox.visibility != VISIBLE) { thinkBox.visibility = VISIBLE; thinkBox.alpha = 1f; thinkBox.layoutParams = thinkBox.layoutParams.apply { height = boxH } }
            if (v.think != thinkTarget) {
                // नया पाठ पुराने का आगे का हिस्सा = वहीं से आगे टाइप; नहीं तो नए सिरे से (आख़िरी हिस्सा)
                thinkShown = if (v.think.startsWith(thinkTarget)) thinkShown.coerceAtMost(v.think.length) else (v.think.length - 600).coerceAtLeast(0)
                thinkTarget = v.think
                ui.removeCallbacks(typeStep); ui.post(typeStep)
            }
        }
    }

    private fun fillDone() {
        val n = allDone.size
        doneRow.visibility = if (n > 0) VISIBLE else GONE
        doneRow.text = "✓ $n कदम पूरे हुए  " + if (expanded) "▴" else "▾"
        doneRow.contentDescription = "$n कदम पूरे हुए, " + if (expanded) "बंद करने के लिए टैप करें" else "देखने के लिए टैप करें"
        if (!expanded) { doneList.visibility = GONE; doneList.removeAllViews(); doneShown = -1L; return }
        // खुली सूची: सिर्फ़ तब दोबारा जब नया कदम सिमटा (हर अपडेट पर नहीं)
        val key = (allDone.lastOrNull()?.id ?: 0L) * 1000 + allDone.size
        if (key == doneShown) return
        doneShown = key
        doneList.removeAllViews()
        allDone.takeLast(DONE_SHOWN).forEach { e -> doneList.addView(makeRow(e).also { updateRow(it, e); typed(it, e); it.alpha = 0.75f }) }
        doneList.visibility = VISIBLE
    }

    private fun collapseThink() {
        ui.removeCallbacks(typeStep)
        thinkHead.visibility = GONE
        if (thinkBox.visibility != VISIBLE) return
        val start = thinkBox.height.coerceAtLeast(1)
        ValueAnimator.ofInt(start, 0).apply {
            duration = COLLAPSE_MS; interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                val h = it.animatedValue as Int
                thinkBox.layoutParams = thinkBox.layoutParams.apply { height = h }
                thinkBox.alpha = h / start.toFloat()
                if (h == 0) thinkBox.visibility = GONE
            }
        }.start()
    }

    // ------------------------------------------------------------------ पंक्तियाँ
    private fun makeRow(e: CoderLive.Event): View {
        val box = LinearLayout(context).apply { orientation = VERTICAL; tag = e; setPadding(0, (3 * dp).toInt(), 0, (3 * dp).toInt()) }
        val line = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        box.addView(line, LayoutParams(-1, -2))
        when (e.kind) {
            CoderLive.Kind.TOOL -> {
                line.addView(ImageView(context).apply {
                    setImageResource(R.drawable.ic_cn_github); setColorFilter(0xFFFFFFFF.toInt()); contentDescription = "GitHub"
                }, LayoutParams((15 * dp).toInt(), (15 * dp).toInt()).apply { marginEnd = (7 * dp).toInt() })
                line.addView(text(13f, 0xE6FFFFFF.toInt()), LayoutParams(0, -2, 1f))
                val detail = text(11.5f, 0x99FFFFFF.toInt()).apply {
                    typeface = Typeface.MONOSPACE; visibility = GONE; setPadding((22 * dp).toInt(), (2 * dp).toInt(), 0, 0)
                    isSingleLine = false; maxLines = 6
                }
                box.addView(detail)
                box.isClickable = true; box.isFocusable = true
                box.setOnClickListener { detail.visibility = if (detail.visibility == VISIBLE) GONE else VISIBLE }
            }
            // 4 दिसंबर 2026: "नई बनेगी" = फ़ाइल अभी है ही नहीं - प्रीव्यू बटन नहीं (सिर्फ़ शांत लाइन)
            CoderLive.Kind.FILE -> if (e.title == CoderLive.HOW_NEW) line.addView(text(13f, CALM), LayoutParams(0, -2, 1f)) else {
                line.addView(text(13f, 0xE6FFFFFF.toInt()), LayoutParams(0, -2, 1f))
                line.addView(TextView(context).apply {
                    text = "प्रीव्यू"; textSize = 12f; setTextColor(FutureViews.CYAN); setTypeface(typeface, Typeface.BOLD)
                    val ph = (10 * dp).toInt(); setPadding(ph, (4 * dp).toInt(), ph, (4 * dp).toInt())
                    background = GradientDrawable().apply { cornerRadius = 12 * dp; setStroke((1 * dp).toInt().coerceAtLeast(1), 0x6600E5FF) }
                    isClickable = true; isFocusable = true; contentDescription = "प्रीव्यू: " + e.detail.substringAfterLast('/')
                    setOnClickListener { onPreview(e) }
                }, LayoutParams(-2, -2).apply { marginStart = (8 * dp).toInt() })
            }
            else -> line.addView(text(13f, 0xCCFFFFFF.toInt()), LayoutParams(0, -2, 1f))
        }
        return box
    }

    /** 6 दिसंबर 2026: पूरे हुए कदमों की सूची में हर कदम का प्रकार (पढ़ा / बदला / चलाया / खोजा) */
    private fun typed(row: View, e: CoderLive.Event) {
        val line = (row as LinearLayout).getChildAt(0) as LinearLayout
        (0 until line.childCount).map { line.getChildAt(it) }.filterIsInstance<TextView>().firstOrNull()?.text = CoderLive.typedLabel(e)
    }

    private fun updateRow(row: View, e: CoderLive.Event) {
        val box = row as LinearLayout
        val line = box.getChildAt(0) as LinearLayout
        val t = (0 until line.childCount).map { line.getChildAt(it) }.filterIsInstance<TextView>().first()
        t.text = CoderLive.label(e)
        // 4 दिसंबर 2026: "फ़ाइल नहीं मिली, नई बनेगी" = शांत नीला-धूसर (गलती नहीं); लाल सिर्फ़ असली असफलता पर
        t.setTextColor(when {
            CoderLive.calm(e) -> CALM
            e.state == CoderLive.State.FAILED -> FAIL
            e.kind == CoderLive.Kind.TOOL || e.kind == CoderLive.Kind.FILE -> 0xE6FFFFFF.toInt()
            else -> 0xCCFFFFFF.toInt()
        })
        if (e.kind == CoderLive.Kind.TOOL) (box.getChildAt(1) as? TextView)?.text = e.detail.ifBlank { e.title }
    }

    private fun text(size: Float, color: Int) = TextView(context).apply {
        textSize = size; setTextColor(color); maxLines = 2; ellipsize = TextUtils.TruncateAt.END; UiLang.keep(this)
    }

    companion object {
        const val WINDOW = 6
        /** शांत रंग: मौजूद नहीं / नई बनेगी */
        const val CALM = 0xFF9DB4C8.toInt()
        /** असली असफलता: हल्का लाल */
        const val FAIL = 0xFFFF8A80.toInt()
        const val DONE_SHOWN = 80
        const val THINK_DP = 120
        const val UPDATE_MS = 120L
        const val COLLAPSE_MS = 320L

    }
}

/** 2 दिसंबर 2026: कोड / स्क्रीनशॉट फ़ोन के Download/DK में (Android 10+ बिना इजाज़त; पुराना = ऐप का Download फ़ोल्डर) */
object LiveSave {
    fun toDownloads(c: Context, name: String, mime: String, data: ByteArray): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val cv = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/DK")
            }
            val uri = c.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv) ?: throw IllegalStateException("फ़ाइल नहीं बनी")
            c.contentResolver.openOutputStream(uri)?.use { it.write(data) } ?: throw IllegalStateException("फ़ाइल नहीं खुली")
            return "Download/DK/$name"
        }
        val dir = c.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: c.filesDir
        val f = java.io.File(dir, name); f.writeBytes(data)
        return f.path
    }
}
