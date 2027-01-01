package com.dk.assistant.agent.hybrid

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 1 जनवरी 2027 (मालिक: "कर्सर नॉर्मल दिख रहा है - OpenAI Skydive जैसा, सेम टू सेम"): Skydive का pointer =
 * आसमानी-नीले, लहरदार (scalloped) बादल का sticker, मोटा सफ़ेद किनारा, नीचे हल्की छाया, बीच में गहरा नेवी तीर.
 * - रुका हो (AI सोच रहा / पेज लोड) = बादल हल्का साँस लेता है और तीर ज़रा हिलता है (Skydive का "सोच रहा हूँ" wiggle)
 * - चल रहा हो = चलने की दिशा में हल्का झुकाव ([motion])
 * - टैप = सिरे से फैलती नीली अंगूठी ([pulse])
 * - बगल में शीशे जैसा बुलबुला ([label]) - अभी का पूरा कदम, 2 लाइन तक ("Blinkit खोल रहा हूँ", "'biryani' लिख रहा हूँ")
 * तीर का सिरा (hotspot) = view के ([tipX], [pad]) पर - window को (x - tipX, y - pad) पर रखो.
 */
@SuppressLint("ViewConstructor")
class SkyCursorView(ctx: Context, private val arrowPx: Float) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    /** बादल का आधा-व्यास (तीर से बड़ा - sticker जैसा) */
    private val cloudR = arrowPx * 0.92f
    /** बादल का केंद्र सिरे से इतना दाएँ-नीचे (तीर का सिरा बादल के ऊपर-बाएँ हिस्से में) */
    private val cOff = arrowPx * 0.5f
    val pad: Int = (cloudR + arrowPx * 0.55f).toInt()
    private val bubbleMaxW = 220 * d
    /** सिरे से बाएँ / दाएँ बुलबुले की जगह (सिरा = (tipX, pad)) */
    private val side: Int = (pad + cOff + cloudR + bubbleMaxW + 12 * d).toInt()
    val tipX: Int get() = side
    /** true = बुलबुला बादल के बाएँ (स्क्रीन के दाएँ किनारे पर) */
    var flip = false
        set(v) { if (field != v) { field = v; invalidate() } }

    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(90, 10, 40, 90); style = Paint.Style.FILL
        maskFilter = BlurMaskFilter(arrowPx * 0.22f, BlurMaskFilter.Blur.NORMAL)
    }
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(110, 120, 200, 255); style = Paint.Style.FILL
        maskFilter = BlurMaskFilter(arrowPx * 0.35f, BlurMaskFilter.Blur.NORMAL)
    }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = arrowPx * 0.2f
        strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
    }
    private val cloudFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val shine = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val arrowFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL_AND_STROKE; color = Color.rgb(12, 30, 70); strokeWidth = arrowPx * 0.08f
        strokeJoin = Paint.Join.ROUND; pathEffect = android.graphics.CornerPathEffect(arrowPx * 0.12f)
    }
    private val arrowEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.WHITE; strokeWidth = arrowPx * 0.2f; strokeJoin = Paint.Join.ROUND
        pathEffect = android.graphics.CornerPathEffect(arrowPx * 0.12f)
    }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.rgb(70, 170, 255) }
    private val bubble = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(238, 255, 255, 255) }
    private val bubbleShadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(70, 10, 30, 70); maskFilter = BlurMaskFilter(6 * d, BlurMaskFilter.Blur.NORMAL)
    }
    private val bubbleEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f * d; color = Color.argb(150, 120, 190, 255) }
    private val txt = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(18, 32, 60); textSize = 13f * d; isFakeBoldText = true }

    private val cloud = Path()
    private val arrow = Path()
    private var ripple = -1f     // 0..1 = अंगूठी फैल रही है; -1 = नहीं
    private var rippleAnim: ValueAnimator? = null
    private var idleAnim: ValueAnimator? = null
    private var phase = 0f       // 0..1 साँस / wiggle का चक्र
    private var moving = false
    private var tilt = 0f        // चलते समय झुकाव (डिग्री)
    private var text = ""
    private var layout: StaticLayout? = null

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)   // BlurMaskFilter के लिए
        val tx = side.toFloat(); val ty = pad.toFloat()
        val cx = tx + cOff; val cy = ty + cOff
        // लहरदार बादल: बीच का गोला + किनारे पर 9 छोटे गोले (union) = Skydive जैसा scalloped sticker
        cloud.addCircle(cx, cy, cloudR * 0.8f, Path.Direction.CW)
        val n = 9
        for (i in 0 until n) {
            val a = 2 * PI * i / n - PI / 2
            val bump = Path().apply { addCircle(cx + (cloudR * 0.72f * cos(a)).toFloat(), cy + (cloudR * 0.72f * sin(a)).toFloat(), cloudR * 0.3f, Path.Direction.CW) }
            cloud.op(bump, Path.Op.UNION)
        }
        cloudFill.shader = LinearGradient(cx, cy - cloudR, cx, cy + cloudR, Color.rgb(150, 215, 255), Color.rgb(58, 158, 246), Shader.TileMode.CLAMP)
        shine.shader = RadialGradient(cx - cloudR * 0.3f, cy - cloudR * 0.4f, cloudR * 0.7f,
            Color.argb(150, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP)
        // 1 जनवरी 2027 (मालिक: "बबल के अंदर का कर्सर पतला / छोटा है - जितना बबल उतना बड़ा, मोटा, चौड़ा; पीछे की डंडी नहीं, सिर्फ़ ऊपर का तीर"):
        // डंडी वाला माउस-तीर नहीं - मोटा, चौड़ा नुकीला तीर-सिरा (chevron) जो लगभग पूरे बादल को भरता है. सिरा = hotspot
        val s = arrowPx * 1.12f
        arrow.moveTo(tx, ty)
        arrow.lineTo(tx + s * 0.30f, ty + s * 0.98f)
        arrow.lineTo(tx + s * 0.50f, ty + s * 0.50f)
        arrow.lineTo(tx + s * 0.98f, ty + s * 0.30f)
        arrow.close()
    }

    /** सिरे से दाएँ बुलबुले के लिए कितनी जगह चाहिए (px) */
    fun rightNeed(): Int = (cOff + cloudR + 8 * d + (layout?.width ?: 0) + 24 * d + 8 * d).toInt()

    /** window की चौड़ाई / ऊँचाई (बादल + अंगूठी + बुलबुला) */
    fun wantW(): Int = side * 2
    fun wantH(): Int = (pad + cOff + cloudR + 64 * d).toInt() + pad

    /** बुलबुले में अभी का कदम (खाली = बुलबुला नहीं). 2 लाइन तक, बाकी "…" */
    fun label(t: String) {
        val clean = t.trim().trimEnd('।', '.').take(80)
        if (clean == text) return
        text = clean
        layout = if (clean.isBlank()) null else {
            val w = txt.measureText(clean).coerceAtMost(bubbleMaxW - 24 * d).toInt().coerceAtLeast(1)
            StaticLayout.Builder.obtain(clean, 0, clean.length, txt, w)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).build()
        }
        invalidate()
    }

    /** चल रहा है? dx/dy = चलने की दिशा (झुकाव के लिए) */
    fun motion(on: Boolean, dx: Float = 0f) {
        moving = on
        tilt = if (on) (dx / (kotlin.math.abs(dx) + 200f) * 14f) else 0f
        invalidate()
    }

    /** टैप हुआ - सिरे से नीली अंगूठी फैलकर मिटती है */
    fun pulse() {
        rippleAnim?.cancel()
        rippleAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 520; interpolator = DecelerateInterpolator()
            addUpdateListener { ripple = it.animatedValue as Float; invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) { ripple = -1f; invalidate() }
            })
            start()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        idleAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1_800; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            addUpdateListener { phase = it.animatedValue as Float; if (!moving) invalidate() }
            start()
        }
    }

    override fun onDetachedFromWindow() { rippleAnim?.cancel(); idleAnim?.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(c: Canvas) {
        val tx = side.toFloat(); val ty = pad.toFloat()
        val cx = tx + cOff; val cy = ty + cOff
        val wave = sin(2 * PI * phase).toFloat()
        // रुका = साँस (बादल 1 ± 3%) + तीर का हल्का wiggle (± 6°); चलता = दिशा में झुकाव
        val breathe = if (moving) 1f else 1f + 0.03f * wave
        val rot = if (moving) tilt else 6f * sin(4 * PI * phase).toFloat() * (0.5f + 0.5f * wave)

        if (ripple >= 0f) {
            ring.strokeWidth = (1f - ripple) * 4f * d + 1f
            ring.alpha = ((1f - ripple) * 230).toInt()
            c.drawCircle(tx, ty, arrowPx * 0.25f + ripple * pad, ring)
        }
        c.save()
        c.scale(breathe, breathe, cx, cy)
        c.save(); c.translate(0f, arrowPx * 0.12f); c.drawPath(cloud, shadow); c.restore()
        c.drawPath(cloud, halo)
        c.drawPath(cloud, rim)
        c.drawPath(cloud, cloudFill)
        c.drawPath(cloud, shine)
        c.restore()
        c.save()
        c.rotate(rot, tx, ty)
        c.drawPath(arrow, arrowEdge)
        c.drawPath(arrow, arrowFill)
        c.restore()

        val lay = layout ?: return
        val padX = 12 * d; val padY = 8 * d
        val w = lay.width + padX * 2; val h = lay.height + padY * 2
        val l = if (flip) cx - cloudR - 8 * d - w else cx + cloudR + 8 * d
        val t = cy - h / 2 + cloudR * 0.2f
        val r = RectF(l, t, l + w, t + h)
        val rad = 14 * d
        c.drawRoundRect(RectF(r.left, r.top + 2 * d, r.right, r.bottom + 2 * d), rad, rad, bubbleShadow)
        c.drawRoundRect(r, rad, rad, bubble)
        c.drawRoundRect(r, rad, rad, bubbleEdge)
        c.save(); c.translate(l + padX, t + padY); lay.draw(c); c.restore()
    }
}
