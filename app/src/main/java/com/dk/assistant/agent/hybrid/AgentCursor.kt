package com.dk.assistant.agent.hybrid

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.view.animation.PathInterpolator
import com.dk.assistant.DKLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * 19 दिसंबर 2026 (मालिक: MASTER PROMPT, मॉड्यूल 4): एजेंट का तैरता माउस-cursor.
 * सिर्फ़ तब दिखता है जब हाइब्रिड एजेंट काम कर रहा हो; खत्म / रद्द होते ही छिप जाता है.
 * FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE - असली उँगली या DK का gesture कभी नहीं रोकता.
 * DK की Accessibility सेवा से = TYPE_ACCESSIBILITY_OVERLAY (कोई अलग इजाज़त नहीं); नहीं तो SYSTEM_ALERT_WINDOW वाला TYPE_APPLICATION_OVERLAY.
 */
class AgentCursor(private val ctx: Context, private val sizeDp: Int = 28) {
    private val main = Handler(Looper.getMainLooper())
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var view: SkyCursorView? = null
    private var lp: WindowManager.LayoutParams? = null
    private var anim: ValueAnimator? = null
    private var curX = 0
    private var curY = 0
    private var sw = 1080

    private fun type(): Int? = when {
        ctx is AccessibilityService -> WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && Settings.canDrawOverlays(ctx) -> WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else -> null
    }

    @SuppressLint("RtlHardcoded")
    suspend fun show() = withContext(Dispatchers.Main) {
        if (view != null) return@withContext
        val t = type() ?: run { DKLog.d("एजेंट cursor: overlay की इजाज़त नहीं"); return@withContext }
        val dm = ctx.resources.displayMetrics
        // 1 जनवरी 2027: Skydive जैसा - नीले बादल का sticker + नेवी तीर + टैप-अंगूठी + कदम का बुलबुला ([SkyCursorView])
        val iv = SkyCursorView(ctx, sizeDp * dm.density * 0.8f)
        sw = dm.widthPixels
        // पिछली बार जहाँ छिपा था वहीं से (हर बार बीच स्क्रीन से कूदकर नहीं)
        curX = if (lastX >= 0) lastX else dm.widthPixels / 2; curY = if (lastY >= 0) lastY else dm.heightPixels / 2
        val p = WindowManager.LayoutParams(
            iv.wantW(), iv.wantH(), t,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = curX - iv.tipX; y = curY - iv.pad
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        iv.flip = flipFor(curX, sw, iv.rightNeed())
        try { wm.addView(iv, p); view = iv; lp = p } catch (e: Exception) { DKLog.d("एजेंट cursor नहीं दिखा: ${e.javaClass.simpleName}") }
    }

    /**
     * cursor को (x, y) तक ले जाओ, पहुँचने पर लौटो - उसके बाद ही टैप. Skydive जैसा: दूरी के हिसाब से log समय
     * ([HybridCore.CURSOR_MS] छोटी दूरी पर, लंबी पर थोड़ा ज़्यादा), धीमा-तेज़-धीमा, हल्का मोड़ (सीधी लकीर नहीं).
     */
    suspend fun moveTo(x: Int, y: Int, ms: Long = HybridCore.CURSOR_MS) {
        if (view == null) return
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val v = view; val p = lp
                if (v == null || p == null) { cont.resume(Unit); return@suspendCancellableCoroutine }
                anim?.cancel()
                val sx = curX; val sy = curY
                val dist = kotlin.math.hypot((x - sx).toDouble(), (y - sy).toDouble())
                val bend = (dist * 0.12).coerceAtMost(90.0)
                // बीच में लंब दिशा में हल्का मोड़
                val nx = if (dist > 1) -(y - sy) / dist else 0.0; val ny = if (dist > 1) (x - sx) / dist else 0.0
                v.flip = flipFor(x, sw, v.rightNeed())
                v.motion(true, (x - sx).toFloat())
                val a = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = travelMs(dist, ms)
                    interpolator = PathInterpolator(0.3f, 0f, 0.2f, 1f)
                    addUpdateListener { va ->
                        val f = va.animatedValue as Float
                        val arc = kotlin.math.sin(Math.PI * f) * bend
                        p.x = (sx + (x - sx) * f + nx * arc).toInt() - v.tipX; p.y = (sy + (y - sy) * f + ny * arc).toInt() - v.pad
                        try { wm.updateViewLayout(v, p) } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
                    }
                    addListener(object : android.animation.AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: android.animation.Animator) {
                            curX = x; curY = y; lastX = x; lastY = y
                            v.motion(false)
                            if (cont.isActive) cont.resume(Unit)
                        }
                    })
                }
                anim = a
                cont.invokeOnCancellation { main.post { a.cancel() } }
                a.start()
            }
        }
    }

    /** टैप हुआ = सिरे पर नीली अंगूठी (Skydive का click ripple) */
    fun pulse() { main.post { view?.pulse() } }

    /** अभी का काम तीर के बगल में छोटी पट्टी में ("Add to cart पर टैप"); खाली = पट्टी नहीं */
    fun label(t: String) { main.post { view?.let { v -> v.label(t); v.flip = flipFor(curX, sw, v.rightNeed()) } } }

    /** तुरंत छिपाओ (काम पूरा / रद्द / गलती) - किसी भी thread से */
    fun hide() {
        main.post {
            anim?.cancel(); anim = null
            view?.let { try { wm.removeViewImmediate(it) } catch (e: Exception) { com.dk.assistant.Quiet.note(e) } }
            view = null; lp = null
        }
    }

    companion object {
        /** आख़िरी जगह (अगला cursor यहीं से शुरू) */
        @Volatile var lastX = -1
        @Volatile var lastY = -1

        /** बुलबुला बाएँ? दाएँ जगह कम हो और बाएँ ज़्यादा = हाँ (स्क्रीन से बाहर न कटे). pure */
        fun flipFor(x: Int, screenW: Int, need: Int): Boolean = screenW - x < need && x > screenW - x

        /** Skydive जैसा log समय: पास = [base], दूर = थोड़ा ज़्यादा (ज़्यादा से ज़्यादा 2.2x). pure */
        fun travelMs(dist: Double, base: Long): Long =
            (base * (0.6 + 0.35 * kotlin.math.ln(1.0 + dist / 60.0))).toLong().coerceIn(base / 2, base * 22 / 10)
    }
}
