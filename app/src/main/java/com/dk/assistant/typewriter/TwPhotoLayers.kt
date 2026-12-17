package com.dk.assistant.typewriter

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.FloatPropertyCompat
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.dk.assistant.R
import com.dk.assistant.dkkb.DkArt
import com.dk.assistant.dkkb.DkKeyArt

/**
 * 12 दिसंबर 2026 (मालिक: "DK कीबोर्ड 1 = reference फ़ोटो 1:1, असली raster assets, हर बटन की अपनी हिलती रॉड"):
 * [TwKeyboardView] के ठीक पीछे बैठी 4 परतें (नीचे से ऊपर). सब असली PNG / WebP - कोई Canvas / shape / vector ड्रॉइंग नहीं,
 * सिर्फ़ तस्वीरें सही जगह खींची जाती हैं:
 *
 * 12 दिसंबर 2026 (दूसरा बदलाव, मालिक: "बाहर का मोटा 3D फ्रेम / चाँदी की ट्रे नहीं - Gboard जैसा flat, किनारे से किनारे; सिर्फ़
 * एक ही पट्टी; रॉड लटकते तार नहीं, सीधी कड़ी रॉड जो housing के खाँचों में से निकलें; दबने पर बटन + रॉड साथ 4dp"):
 *  L1 [cavity]   bg_mechanical_cavity.webp - गहरा धँसा अंदरूनी तल (पट्टी के नीचे से कीबोर्ड के नीचे तक, x = 0..w; कोई रॉड / बटन नहीं)
 *  L2 [rods]     [MechanicalRodOverlay] - हर बटन की अपनी rod_lever_vertical.png, Space के नीचे 2 rod_spacebar_bottom_bracket.png
 *  L3 [housing]  axle_housing.webp (धुरी) + हर रॉड पर rod_slot_guide.png - रॉड का ऊपरी सिरा इन्हीं के पीछे गायब
 *  L4 [bar]      bar_toolbar.webp - इकलौती off-white पट्टी (आइकन / अक्षर / सुझाव [TwKeyboardView] ऊपर लिखता है)
 *  L5 [keyLayer] [TwPhotoKeyView] - key_*_normal / _pressed.png + Libre Baskerville अक्षर
 *
 * छूना, सुझाव, swipe, resize वगैरह सब पहले जैसा [TwKeyboardView] (सबसे ऊपर, पारदर्शी) करता है और [press] बुलाता है.
 * [links] = बटन -> उसकी रॉड(ें): दबाने पर सिर्फ़ उसी बटन की रॉड हिलती है.
 *
 * 17 दिसंबर 2026 (मालिक: "बटन से जुड़ी हर रॉड साथ खिसके, जहाँ जुड़ी है वहाँ भी खिसकना दिखे"):
 *  - [links] में उस बटन की हर रॉड + bracket + collar: सब एक साथ, उसी 30ms में, बटन जितना ([ROD_DP] = 6dp) नीचे.
 *  - L2b [collars] हर रॉड पर rod_collar.png, खाँचा-गाइड के मुँह पर आधा अंदर - दबने पर खाँचे से बाहर सरकता दिखता है.
 *  - [slotLinks] खाँचा-गाइड खुद [SLOT_DP] खिसककर थोड़ा गहरा होता है (जोड़ पर ज़ोर), छोड़ने पर spring से वापस.
 * हिलना सिर्फ़ translation / scale (RenderNode) + रॉड की hardware layer का ColorFilter = हर frame redraw नहीं, 60fps.
 */
@SuppressLint("ViewConstructor")
class TwPhotoLayers(context: Context) : ViewGroup(context) {
    private val dp = resources.displayMetrics.density
    private val noScale = BitmapFactory.Options().apply { inScaled = false }
    private fun bmp(id: Int): Bitmap = BitmapFactory.decodeResource(resources, id, noScale)

    val keyArt = DkKeyArt(resources)
    private val rodBmp = bmp(R.drawable.rod_lever_vertical)
    private val slotBmp = bmp(R.drawable.rod_slot_guide)
    private val bracketBmp = bmp(R.drawable.rod_spacebar_bottom_bracket)
    private val collarBmp = bmp(R.drawable.rod_collar)
    val icShift = bmp(R.drawable.ic_shift)
    val icBack = bmp(R.drawable.ic_backspace)
    val icEnter = bmp(R.drawable.ic_enter)
    val icEmoji = bmp(R.drawable.ic_emoji)
    private val cavityBmp = bmp(R.drawable.bg_mechanical_cavity)
    /** नीचे navigation bar की पट्टी इसी (फ़ोटो के नीचे वाले किनारे के) रंग में */
    val baseColor: Int = cavityBmp.getPixel(cavityBmp.width / 2, cavityBmp.height - 4)

    private val cavity = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_XY; setImageBitmap(cavityBmp) }
    val rods = MechanicalRodOverlay(context)
    /** रॉडों के ऊपर, housing / खाँचों के नीचे: collar खाँचे के अंदर छिपता-निकलता दिखे */
    private val collars = MechanicalRodOverlay(context)
    private val housingLayer = Abs(context)
    private val housing = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_XY; setImageBitmap(bmp(R.drawable.axle_housing)) }
    private val slotViews = ArrayList<TwRodView>()
    private val collarViews = ArrayList<TwRodView>()
    private val bars = Abs(context)
    private val toolbar = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_XY; setImageBitmap(bmp(R.drawable.bar_toolbar)) }
    private val keyLayer = Abs(context)

    private val keyViews = ArrayList<TwPhotoKeyView>()
    private val rodViews = ArrayList<TwRodView>()
    /** बटन (geometry index) -> उसकी अपनी रॉड / bracket views */
    val links = HashMap<Int, List<TwRodView>>()
    /** बटन -> उसकी रॉडों के खाँचा-गाइड (जोड़) */
    val slotLinks = HashMap<Int, List<TwRodView>>()

    var typeface: Typeface? = null
        set(v) { field = v; keyViews.forEach { it.typeface = v } }

    init {
        clipChildren = false
        addView(cavity)
        addView(rods)
        addView(collars)
        housingLayer.addView(housing)
        addView(housingLayer)
        bars.addView(toolbar)
        addView(bars)
        addView(keyLayer)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c === cavity) continue
            c.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c === cavity) Abs.apply(c) else c.layout(0, 0, r - l, b - t)
        }
    }

    private var lastSig = ""

    /** [v] की अभी की geometry पर हर परत की जगह. हर geometry / layout बदलने पर [TwKeyboardView] बुलाता है */
    fun sync(v: TwKeyboardView, g: TwGeometry) {
        val ox = v.left + v.kb.left
        val oy = v.top + v.kb.top
        Abs.place(cavity, ox + g.well.l, oy + g.well.t, ox + g.well.r, oy + g.well.b)
        Abs.place(toolbar, ox + g.strip.l, oy + g.strip.t, ox + g.strip.r, oy + g.strip.b)
        Abs.place(housing, ox + g.housing.l, oy + g.housing.t, ox + g.housing.r, oy + g.housing.b)
        // बटन
        val sig = g.keys.joinToString("|") { it.key.kind.name + it.key.width }
        if (sig != lastSig || keyViews.size != g.keys.size) {
            keyViews.forEach { it.reset() }
            keyLayer.removeAllViews(); keyViews.clear()
            g.keys.forEach { _ -> TwPhotoKeyView(context, keyArt).also { it.typeface = typeface; keyViews.add(it); keyLayer.addView(it) } }
            lastSig = sig
        }
        g.keys.forEachIndexed { i, k ->
            val kv = keyViews[i]
            kv.bind(k.key, artOf(k), iconOf(k.key))
            val m = k.cap.h * TwPhotoKeyView.SHADOW_PAD
            Abs.place(kv, ox + k.cap.l - m, oy + k.cap.t - m, ox + k.cap.r + m, oy + k.cap.b + m)
        }
        refreshLabels(v)
        // रॉड
        val specs = TwRodMap.build(g)
        while (rodViews.size < specs.size) TwRodView(context).also { rodViews.add(it); rods.addView(it) }
        while (rodViews.size > specs.size) rodViews.removeAt(rodViews.size - 1).also { it.reset(); rods.removeView(it) }
        specs.forEachIndexed { i, s ->
            val rv = rodViews[i]
            if (s.kind == TwRodKind.LEVER) {
                rv.bind(rodBmp, s.kind, s.key, ROD_BAR_CX, 0f)
                // PNG में पट्टी पूरे चित्र की चौड़ाई का [ROD_BAR_W] - दिखती पट्टी [s.w] रहे इतना चौड़ा view
                val vw = s.w / ROD_BAR_W
                val l = s.cx - vw * ROD_BAR_CX
                Abs.place(rv, ox + l, oy + s.top, ox + l + vw, oy + s.bottom)
            } else {
                rv.bind(bracketBmp, s.kind, s.key, 0.5f, 0f)
                Abs.place(rv, ox + s.cx - s.w / 2f, oy + s.top, ox + s.cx + s.w / 2f, oy + s.bottom)
            }
        }
        // हर रॉड के ऊपर उसका खाँचा-गाइड (housing के नीचे वाले किनारे पर)
        val levers = specs.filter { it.kind == TwRodKind.LEVER }
        while (slotViews.size < levers.size) TwRodView(context).also { slotViews.add(it); housingLayer.addView(it) }
        while (slotViews.size > levers.size) slotViews.removeAt(slotViews.size - 1).also { it.reset(); housingLayer.removeView(it) }
        // हर रॉड पर उसका collar (खाँचे के मुँह पर)
        while (collarViews.size < levers.size) TwRodView(context).also { collarViews.add(it); collars.addView(it) }
        while (collarViews.size > levers.size) collarViews.removeAt(collarViews.size - 1).also { it.reset(); collars.removeView(it) }
        val slotOf = HashMap<Int, ArrayList<TwRodView>>()
        val collarOf = HashMap<Int, ArrayList<TwRodView>>()
        levers.forEachIndexed { i, s ->
            val r = TwRodMap.slotRect(g, s.cx)
            slotViews[i].bind(slotBmp, TwRodKind.BRACKET, s.key, 0.5f, 0f)
            Abs.place(slotViews[i], ox + r.l, oy + r.t, ox + r.r, oy + r.b)
            val cr = TwRodMap.collarRect(g, s.cx)
            collarViews[i].bind(collarBmp, TwRodKind.BRACKET, s.key, 0.5f, 0f)
            Abs.place(collarViews[i], ox + cr.l, oy + cr.t, ox + cr.r, oy + cr.b)
            slotOf.getOrPut(s.key) { ArrayList() }.add(slotViews[i])
            collarOf.getOrPut(s.key) { ArrayList() }.add(collarViews[i])
        }
        links.clear(); slotLinks.clear()
        TwRodMap.byKey(specs).forEach { (k, idx) -> links[k] = idx.map { rodViews[it] } + collarOf[k].orEmpty() }
        slotOf.forEach { (k, v) -> slotLinks[k] = v }
    }

    /** Shift / Caps / भाषा बदलने पर सिर्फ़ अक्षर नए */
    fun refreshLabels(v: TwKeyboardView) {
        keyViews.forEach { kv ->
            val k = kv.key ?: return@forEach
            kv.label = v.art.displayLabel(k, v)
            kv.latched = k.kind == TwKind.SHIFT && v.shift > 0
            kv.lock = k.kind == TwKind.SHIFT && v.shift > 1
        }
    }

    /** बटन [i] दबा / छूटा: बटन + उससे जुड़ी हर रॉड / bracket / collar साथ-साथ, और उनके खाँचे (जोड़) हल्के से */
    fun press(i: Int, down: Boolean) {
        val kv = keyViews.getOrNull(i) ?: return
        val space = kv.key?.kind == TwKind.SPACE
        if (down) kv.press() else kv.release()
        links[i]?.forEach { r -> if (down) r.press(if (space) SPACE_DP * dp else ROD_DP * dp) else r.release() }
        slotLinks[i]?.forEach { r -> if (down) r.press(SLOT_DP * dp) else r.release() }
    }

    fun resetAll() {
        keyViews.forEach { it.reset() }
        rodViews.forEach { it.reset() }
        collarViews.forEach { it.reset() }
        slotViews.forEach { it.reset() }
    }

    private fun artOf(k: TwKeyGeo): DkArt = when {
        k.key.kind == TwKind.SPACE -> DkArt.SPACE
        k.key.kind == TwKind.DELETE -> DkArt.RED
        k.round -> DkArt.ROUND
        else -> DkArt.PILL
    }

    private fun iconOf(k: TwKey): Bitmap? = when (k.kind) {
        TwKind.SHIFT -> icShift
        TwKind.DELETE -> icBack
        TwKind.ENTER -> icEnter
        TwKind.EMOJI -> icEmoji
        else -> null
    }

    companion object {
        /** rod_lever_vertical.png (42 px) में गोल छड़ का बीच (चौड़ाई का हिस्सा) और मोटाई - tools/kb1_photo/README.md */
        const val ROD_BAR_CX = 0.5f
        const val ROD_BAR_W = 0.73f
        /** spec (17 दिसंबर 2026): दबने पर बटन और उससे जुड़ी हर रॉड (Space = रॉड + bracket) + collar साथ-साथ 6dp नीचे */
        const val ROD_DP = 6f
        const val SPACE_DP = 6f
        /** खाँचा-गाइड (जोड़) बस इतना खिसकता है - रॉड उसमें से सरकती दिखे */
        const val SLOT_DP = 1f
    }
}

/** बच्चों को उनकी तय px जगह पर रखने वाला सबसे सरल ViewGroup (layout pass का इंतज़ार किए बिना तुरंत) */
class Abs(context: Context) : ViewGroup(context) {
    init { clipChildren = false }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) apply(getChildAt(i))
    }

    companion object {
        fun place(v: View, l: Float, t: Float, r: Float, b: Float) {
            val rc = (v.getTag(R.id.tw_photo_rect) as? Rect) ?: Rect().also { v.setTag(R.id.tw_photo_rect, it) }
            rc.set(Math.round(l), Math.round(t), Math.round(r), Math.round(b))
            apply(v)
        }

        fun apply(v: View) {
            val rc = v.getTag(R.id.tw_photo_rect) as? Rect ?: return
            val w = rc.width().coerceAtLeast(0); val h = rc.height().coerceAtLeast(0)
            if (v.measuredWidth != w || v.measuredHeight != h) {
                v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
            }
            v.layout(rc.left, rc.top, rc.right, rc.bottom)
        }
    }
}

/** L3: सारी रॉड इसी में (बटनों के पीछे, cavity के आगे) */
class MechanicalRodOverlay(context: Context) : ViewGroup(context) {
    init { clipChildren = false }
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) Abs.apply(getChildAt(i))
    }
}

/** spring से वापस आने वाली चमक (0 = सामान्य, 1 = 18% गहरी) */
private object Dark : FloatPropertyCompat<TwRodView>("dark") {
    override fun getValue(v: TwRodView): Float = v.dark
    override fun setValue(v: TwRodView, value: Float) { v.dark = value }
}

private fun bouncy(rest: Float) = SpringForce(rest).apply {
    stiffness = SpringForce.STIFFNESS_HIGH
    dampingRatio = SpringForce.DAMPING_RATIO_MEDIUM_BOUNCY
}

private fun canSpring(v: View) = v.isAttachedToWindow && Looper.myLooper() == Looper.getMainLooper()

/**
 * एक असली धातु की रॉड / bracket (PNG). कड़ी सीधी छड़ - दबने पर बटन के साथ 4dp नीचे (खिंचती / सिकुड़ती नहीं), 18% गहरी
 * (hardware layer का ColorFilter - दोबारा खींचना नहीं). छोड़ने पर SpringAnimation (STIFFNESS_HIGH, MEDIUM_BOUNCY).
 */
class TwRodView(context: Context) : View(context) {
    private var bmp: Bitmap? = null
    var kind = TwRodKind.LEVER
        private set
    var key = -1
        private set
    private var hookPx = 0f
    private val p = Paint(Paint.FILTER_BITMAP_FLAG)
    private val layerPaint = Paint()
    private val cm = ColorMatrix()
    private val src = Rect()
    private val dst = RectF()

    var down = false
        private set

    var dark = 0f
        set(v) {
            field = v
            val s = 1f - DARKEN * v.coerceIn(0f, 1.2f)
            cm.setScale(s, s, s, 1f)
            layerPaint.colorFilter = ColorMatrixColorFilter(cm)
            setLayerPaint(layerPaint)
        }

    private val springY = SpringAnimation(this, DynamicAnimation.TRANSLATION_Y).apply { spring = bouncy(0f) }
    private val springSY = SpringAnimation(this, DynamicAnimation.SCALE_Y).apply { spring = bouncy(1f) }
    private val springDark = SpringAnimation(this, Dark).apply { spring = bouncy(0f) }

    init {
        setLayerType(LAYER_TYPE_HARDWARE, layerPaint)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun bind(b: Bitmap, k: TwRodKind, keyIndex: Int, @Suppress("UNUSED_PARAMETER") barCx: Float, hook: Float) {
        if (bmp !== b || kind != k) { bmp = b; kind = k; invalidate() }
        key = keyIndex
        hookPx = hook
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        // धुरी पर टिका: ऊपर से (pivotY = 0) छोटा होता है
        pivotX = width / 2f
        pivotY = 0f
    }

    override fun onDraw(c: Canvas) {
        val b = bmp ?: return
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        if (kind == TwRodKind.BRACKET || hookPx <= 0f) {
            dst.set(0f, 0f, w, h); c.drawBitmap(b, null, dst, p); return
        }
        // हुक अपने असली अनुपात में, नीचे की सीधी पट्टी लंबाई के हिसाब से
        val sc = w / b.width
        val hookDst = (hookPx * sc).coerceAtMost(h * 0.6f)
        val hookSrc = (hookDst / sc).toInt().coerceIn(1, b.height - 2)
        src.set(0, 0, b.width, hookSrc); dst.set(0f, 0f, w, hookDst); c.drawBitmap(b, src, dst, p)
        src.set(0, hookSrc, b.width, b.height); dst.set(0f, hookDst, w, h); c.drawBitmap(b, src, dst, p)
    }

    fun press(travel: Float) {
        if (down) return
        down = true
        springY.cancel(); springSY.cancel(); springDark.cancel()
        animate().cancel()
        val sy = if (kind == TwRodKind.LEVER) PRESS_SCALE_Y else 1f
        val from = dark
        animate().translationY(travel).scaleY(sy).setDuration(PRESS_MS)
            .setUpdateListener { a -> dark = from + (1f - from) * a.animatedFraction }
            .start()
    }

    fun release() {
        if (!down) return
        down = false
        animate().setUpdateListener(null)
        animate().cancel()
        if (canSpring(this)) runCatching { springY.start(); springSY.start(); springDark.start() }.onFailure { settle() }
        else settle()
    }

    private fun settle() {
        springY.cancel(); springSY.cancel(); springDark.cancel()
        translationY = 0f; scaleY = 1f; dark = 0f
    }

    fun reset() {
        down = false
        animate().setUpdateListener(null)
        animate().cancel()
        settle()
    }

    companion object {
        const val DARKEN = 0.18f
        /** कड़ी रॉड: लंबाई नहीं बदलती */
        const val PRESS_SCALE_Y = 1f
        const val PRESS_MS = 30L
    }
}

/**
 * L4: एक असली टाइपराइटर बटन (key_*_normal / _pressed.png, [DkKeyArt]) + serif अक्षर #24211E.
 * दबना: _pressed PNG (गहरी परछाईं), 30ms में 6dp (17 दिसंबर 2026 से; पहले 4dp) नीचे / अंदर (0.96) - उसकी रॉड के साथ-साथ. छोड़ना: SpringAnimation (STIFFNESS_HIGH, MEDIUM_BOUNCY) से 0 / 1.
 */
class TwPhotoKeyView(context: Context, private val art: DkKeyArt) : View(context) {
    private val dp = resources.displayMetrics.density
    var key: TwKey? = null
        private set
    private var kind = DkArt.ROUND
    private var icon: Bitmap? = null
    var typeface: Typeface? = null
        set(v) { field = v; invalidate() }
    var label = ""
        set(v) { if (field != v) { field = v; invalidate() } }
    /** Shift चालू = बटन दबा हुआ ही रहता है (असली टाइपराइटर का shift-lock जैसा) */
    var latched = false
        set(v) { if (field != v) { field = v; invalidate() } }
    var lock = false
        set(v) { if (field != v) { field = v; paintIcon.colorFilter = null; invalidate() } }
    var down = false
        private set

    private val paintArt = Paint(Paint.FILTER_BITMAP_FLAG)
    private val paintIcon = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val paintText = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val body = RectF()
    private val iconDst = RectF()
    private val tints = HashMap<Int, PorterDuffColorFilter>()

    private val springY = SpringAnimation(this, DynamicAnimation.TRANSLATION_Y).apply { spring = bouncy(0f) }
    private val springSX = SpringAnimation(this, DynamicAnimation.SCALE_X).apply { spring = bouncy(1f) }
    private val springSY = SpringAnimation(this, DynamicAnimation.SCALE_Y).apply { spring = bouncy(1f) }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    fun bind(k: TwKey, a: DkArt, ic: Bitmap?) {
        if (key != k || kind != a || icon !== ic) { key = k; kind = a; icon = ic; invalidate() }
    }

    override fun onDraw(c: Canvas) {
        val k = key ?: return
        val m = height / (1f + 2f * SHADOW_PAD) * SHADOW_PAD
        body.set(m, m, width - m, height - m)
        art.draw(c, kind, down || latched, body, paintArt)
        val bh = body.height()
        val ic = icon
        if (ic != null) {
            val s = bh * when (kind) { DkArt.ROUND -> ICON_ROUND; DkArt.RED -> ICON_RED; else -> ICON_PILL }
            val ratio = ic.width.toFloat() / ic.height
            iconDst.set(body.centerX() - s * ratio / 2f, body.centerY() - s / 2f, body.centerX() + s * ratio / 2f, body.centerY() + s / 2f)
            val tint = when {
                kind == DkArt.RED -> WHITE
                lock -> LOCK_RED
                else -> INK
            }
            paintIcon.colorFilter = tints.getOrPut(tint) { PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN) }
            c.drawBitmap(ic, null, iconDst, paintIcon)
            return
        }
        if (label.isBlank() || k.kind == TwKind.SPACE) return
        paintText.typeface = typeface
        paintText.color = if (kind == DkArt.RED) WHITE else INK
        paintText.textSize = bh * when {
            kind != DkArt.ROUND -> 0.40f
            label.length > 2 -> 0.30f
            label.length > 1 -> 0.36f
            else -> 0.52f
        }
        val maxW = body.width() * 0.8f
        while (paintText.measureText(label) > maxW && paintText.textSize > 6f) paintText.textSize *= 0.92f
        val fm = paintText.fontMetrics
        c.drawText(label, body.centerX(), body.centerY() - (fm.ascent + fm.descent) / 2f, paintText)
    }

    fun press() {
        if (down) return
        down = true
        springY.cancel(); springSX.cancel(); springSY.cancel()
        animate().cancel()
        animate().translationY(PRESS_DP * dp).scaleX(PRESS_SCALE).scaleY(PRESS_SCALE).setDuration(PRESS_MS).start()
        invalidate()
    }

    fun release() {
        if (!down) return
        down = false
        animate().cancel()
        if (canSpring(this)) runCatching { springY.start(); springSX.start(); springSY.start() }.onFailure { settle() }
        else settle()
        invalidate()
    }

    private fun settle() {
        springY.cancel(); springSX.cancel(); springSY.cancel()
        translationY = 0f; scaleX = 1f; scaleY = 1f
    }

    fun reset() {
        down = false
        animate().cancel()
        settle()
        invalidate()
    }

    companion object {
        const val INK = 0xFF24211E.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val LOCK_RED = 0xFF9E1B1B.toInt()
        /** view = बटन + चारों ओर परछाईं की जगह (ऊँचाई का हिस्सा) */
        const val SHADOW_PAD = 0.12f
        const val PRESS_DP = 6f
        const val PRESS_SCALE = 0.96f
        const val PRESS_MS = 30L
        private const val ICON_ROUND = 0.48f
        private const val ICON_PILL = 0.5f
        private const val ICON_RED = 0.46f
    }
}
