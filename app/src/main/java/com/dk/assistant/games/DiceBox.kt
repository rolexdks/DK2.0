package com.dk.assistant.games

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.dk.assistant.ui.NeonTheme
import kotlin.math.sin

/**
 * 27 दिसंबर 2026 (मालिक: "हर खिलाड़ी के कोने के पास उसके रंग का चौकोर, उभरा डिब्बा, उस पर नाम. अंदर असली जैसा बिंदियों वाला
 * पासा. छूने पर डिब्बा दबे, पासा 3D में घूमे, लुढ़कने की आवाज़, फिर अंक पर रुके. सिर्फ़ जिसकी बारी हो उसका डिब्बा चमके
 * और दबे").
 */
@SuppressLint("ViewConstructor")
class DiceBox(c: Context, val color: Int, private val onTap: () -> Unit) : View(c) {
    private val dp = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); isFakeBoldText = true }

    var name: String = ""
        set(v) { field = v; contentDescription = v; invalidate() }
    /** "पहला" / "दूसरा"… (खेल ख़त्म होने पर) */
    var place: String? = null
        set(v) { field = v; invalidate() }
    /** इसकी बारी (चमके) */
    var active = false
        set(v) { if (field != v) { field = v; pulse(v); invalidate() } }
    /** इंसान की बारी और फेंकना बाकी = छू सकते हैं */
    var tappable = false
    var value = 1
        private set
    // 28 दिसंबर 2026 (मालिक: "आया हुआ अंक ऊपरी सतह पर, वह सतह सीधी स्क्रीन की तरफ़, पासे का लगभग 85%"): रुकने की मुद्रा
    // [GameArt.REST_X] / [GameArt.REST_Y] (पहले -22° / 28° = आधा पासा किनारों पर, किनारों पर भी बिंदियाँ)
    private var ax = GameArt.REST_X; private var ay = GameArt.REST_Y; private var az = 0f
    private var press = 0f
    private var glow = 0f
    private var rolling: ValueAnimator? = null
    private var pulseAnim: ValueAnimator? = null

    init { setLayerType(LAYER_TYPE_SOFTWARE, null); isClickable = true; isFocusable = true }

    private fun pulse(on: Boolean) {
        pulseAnim?.cancel(); pulseAnim = null
        if (!on) { glow = 0f; return }
        pulseAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1400; repeatCount = ValueAnimator.INFINITE
            addUpdateListener { glow = 0.55f + 0.45f * sin(it.animatedFraction * Math.PI * 2).toFloat().let { s -> (s + 1) / 2 }; invalidate() }
            start()
        }
    }

    /**
     * पासा घुमाओ और [to] पर रोको (अंक पहले से [GameDice] से तय - वही संदेश, वही चाल). [done] = रुकने पर.
     * 28 दिसंबर 2026 (मालिक: "टैप पर पासा पूरा 3D घूमे, लगभग 1 सेकंड, आवाज़ के साथ"): तीनों धुरी पर पूरे चक्कर, [ROLL_MS],
     * आख़िर में ठीक [to] वाली सतह सामने. अगली बारी तक यही अंक ([value]) दिखता रहता है.
     */
    fun roll(to: Int, done: () -> Unit) {
        rolling?.cancel()
        GameSfx.play(GameSfx.Kind.ROLL)
        val sx = 720f + (Math.random() * 360).toFloat(); val sy = 540f + (Math.random() * 360).toFloat()
        val sz = (360f + (Math.random() * 180).toFloat()) * (if (Math.random() < 0.5) -1f else 1f)
        value = to.coerceIn(1, 6)
        rolling = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ROLL_MS; interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener {
                val f = it.animatedValue as Float
                ax = GameArt.REST_X + sx * (1 - f); ay = GameArt.REST_Y + sy * (1 - f); az = sz * (1 - f)
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) { rest(); done() }
            })
            start()
        }
        animPress(1f); postDelayed({ animPress(0f) }, 160)
    }

    /** रुकी मुद्रा: [value] सामने ([GameArt.frontShare] ≈ 85%), किनारे सिर्फ़ पतली गहराई */
    private fun rest() { ax = GameArt.REST_X; ay = GameArt.REST_Y; az = 0f; invalidate() }

    /** जाँच / झलक के लिए: बिना घुमाए सीधे [v] पर (रुकी मुद्रा) */
    fun show(v: Int) { rolling?.cancel(); value = v.coerceIn(1, 6); rest() }

    private fun animPress(to: Float) {
        ValueAnimator.ofFloat(press, to).apply { duration = 120; addUpdateListener { press = it.animatedValue as Float; invalidate() }; start() }
    }

    override fun onDetachedFromWindow() { rolling?.cancel(); pulseAnim?.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val pad = 6 * dp
        val lift = 5 * dp * (1f - press)
        val box = RectF(pad, pad, w - pad, h - pad - 5 * dp)
        box.offset(0f, 5 * dp - lift)
        val rad = box.width() * 0.2f
        val dim = !active && place == null
        // चमक (सिर्फ़ बारी वाले की)
        if (glow > 0.01f) {
            glowP.maskFilter = BlurMaskFilter(7 * dp, BlurMaskFilter.Blur.NORMAL)
            glowP.color = NeonTheme.alpha(GameArt.lighter(color, 0.2f), (0xE0 * glow).toInt())
            cv.drawRoundRect(RectF(box.left - 3 * dp, box.top - 3 * dp, box.right + 3 * dp, box.bottom + 3 * dp), rad * 1.2f, rad * 1.2f, glowP)
        }
        // उभार की छाया (नीचे)
        p.shader = null; p.color = GameArt.darker(color, 0.45f)
        cv.drawRoundRect(RectF(box.left, box.top + lift, box.right, box.bottom + lift), rad, rad, p)
        // ऊपर का चेहरा
        val top = if (press > 0f) GameArt.darker(color, 0.12f * press) else color
        p.shader = LinearGradient(0f, box.top, 0f, box.bottom, GameArt.lighter(top, 0.28f), GameArt.darker(top, 0.08f), Shader.TileMode.CLAMP)
        cv.drawRoundRect(box, rad, rad, p)
        p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * dp; p.color = NeonTheme.alpha(0xFFFFFFFF.toInt(), 0x66)
        cv.drawRoundRect(RectF(box.left + dp, box.top + dp, box.right - dp, box.bottom - dp), rad, rad, p)
        p.style = Paint.Style.FILL
        // नाम (+ स्थान) नीचे - पूरा, ज़रूरत हो तो दो पंक्ति / छोटे अक्षर
        val label = if (place != null) "$place • $name" else name
        val tw = (box.width() - 10 * dp).toInt().coerceAtLeast(1)
        var size = (box.width() * 0.15f).coerceIn(10 * dp, 15 * dp)
        var lay: StaticLayout
        while (true) {
            tp.textSize = size
            lay = StaticLayout.Builder.obtain(label, 0, label.length, tp, tw).setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(2)
                .setEllipsize(android.text.TextUtils.TruncateAt.END).setIncludePad(false).build()
            // शब्द बीच से न टूटे: सबसे लंबा शब्द एक पंक्ति में समाए
            val wordFits = label.split(' ').all { tp.measureText(it) <= tw }
            if ((wordFits && lay.lineCount <= 2 && lay.getEllipsisCount(lay.lineCount - 1) == 0) || size <= 8 * dp) break
            size -= dp
        }
        val textH = lay.height.toFloat()
        // पासा (ऊपर का हिस्सा)
        val area = box.height() - textH - 14 * dp
        val ds = (minOf(box.width() * 0.5f, area * 0.62f)).coerceAtLeast(12 * dp)
        GameArt.dice(cv, box.centerX(), box.top + 6 * dp + area / 2, ds, value, ax, ay, az)
        cv.save(); cv.translate(box.left + 5 * dp, box.bottom - textH - 7 * dp)
        tp.setShadowLayer(2 * dp, 0f, dp, 0x66000000)
        lay.draw(cv); cv.restore()
        if (dim) { p.color = NeonTheme.alpha(0xFF000000.toInt(), 0x30); cv.drawRoundRect(box, rad, rad, p) }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!tappable || rolling?.isRunning == true) return true
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> animPress(1f)
            MotionEvent.ACTION_CANCEL -> animPress(0f)
            MotionEvent.ACTION_UP -> { animPress(0f); performClick() }
        }
        return true
    }

    companion object {
        /** घूमने का समय (मालिक: "लगभग 1 सेकंड") - आवाज़ [GameSfx] भी उतनी ही */
        const val ROLL_MS = 1000L
    }

    override fun performClick(): Boolean {
        super.performClick()
        if (tappable) { tappable = false; onTap() }
        return true
    }
}
