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
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import com.dk.assistant.DKLog
import com.dk.assistant.R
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
    private var view: ImageView? = null
    private var lp: WindowManager.LayoutParams? = null
    private var anim: ValueAnimator? = null
    private var curX = 0
    private var curY = 0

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
        val size = (sizeDp * dm.density).toInt()
        curX = dm.widthPixels / 2; curY = dm.heightPixels / 2
        val p = WindowManager.LayoutParams(
            size, size, t,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = curX; y = curY
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        val iv = ImageView(ctx).apply { setImageResource(R.drawable.dk_agent_cursor); elevation = 12f }
        try { wm.addView(iv, p); view = iv; lp = p } catch (e: Exception) { DKLog.d("एजेंट cursor नहीं दिखा: ${e.javaClass.simpleName}") }
    }

    /** cursor को (x, y) तक धीरे से ले जाओ (300-400ms), पहुँचने पर लौटो - उसके बाद ही टैप */
    suspend fun moveTo(x: Int, y: Int, ms: Long = HybridCore.CURSOR_MS) {
        if (view == null) return
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val v = view; val p = lp
                if (v == null || p == null) { cont.resume(Unit); return@suspendCancellableCoroutine }
                anim?.cancel()
                val sx = curX; val sy = curY
                val a = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = ms
                    interpolator = DecelerateInterpolator()
                    addUpdateListener { va ->
                        val f = va.animatedValue as Float
                        p.x = (sx + (x - sx) * f).toInt(); p.y = (sy + (y - sy) * f).toInt()
                        try { wm.updateViewLayout(v, p) } catch (ignored: Exception) { }
                    }
                    addListener(object : android.animation.AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: android.animation.Animator) {
                            curX = x; curY = y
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

    /** तुरंत छिपाओ (काम पूरा / रद्द / गलती) - किसी भी thread से */
    fun hide() {
        main.post {
            anim?.cancel(); anim = null
            view?.let { try { wm.removeViewImmediate(it) } catch (ignored: Exception) { } }
            view = null; lp = null
        }
    }
}
