package com.dk.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Path
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import com.dk.assistant.mascot.BuddyBrain
import com.dk.assistant.mascot.BuddyBus
import com.dk.assistant.mascot.BuddyView
import com.dk.assistant.mascot.MascotFiles
import com.dk.assistant.mascot.MascotNative
import kotlin.math.abs
import kotlin.math.roundToInt

/** तैरने वाले पात्र की पसंद + आकार की सीमा (JVM test) */
object FloatChar {
    const val ORB = "orb"
    const val CHANDU = "chandu"
    val ALL = listOf(ORB, CHANDU)
    fun label(id: String): String = when (id) {
        CHANDU -> "DK चंदू (3D, रोएँदार)"
        else -> "ORB (पहले वाला गोला)"
    }
    fun clean(id: String?): String = if (id in ALL) id!! else ORB

    /** पात्र की चौड़ाई (dp) - Settings slider और pinch दोनों */
    const val DEFAULT_DP = 150
    const val MIN_DP = 90
    const val MAX_DP = 280
    fun clampDp(dp: Int) = dp.coerceIn(MIN_DP, MAX_DP)
    /** खिड़की की ऊँचाई = चौड़ाई x यह (ऊपर Zzz / ? की जगह) */
    const val ASPECT = 1.3f
    /** किनारे के पीछे से झाँकते समय खिड़की का कितना हिस्सा स्क्रीन से बाहर */
    const val PEEK_OUT = 0.42f

    /**
     * उँगली पात्र पर है या उसके आसपास की ख़ाली (पारदर्शी) जगह पर? [fx], [fy] = खिड़की में 0..1.
     * पात्र = बीच का अंडाकार (सिर + शरीर); बाहर = छूना नीचे वाले ऐप / होम स्क्रीन तक पहुँचे.
     */
    fun onBody(fx: Float, fy: Float): Boolean {
        val dx = (fx - 0.5f) / 0.36f
        val dy = (fy - 0.56f) / 0.42f
        return dx * dx + dy * dy <= 1f
    }

    /** पात्र दिखे? चुना गया + तैयार + स्क्रीन चालू + DK ऐप सामने नहीं + (होम स्क्रीन पर या बात चल रही) */
    fun wanted(chosen: Boolean, ready: Boolean, screenOn: Boolean, inApp: Boolean, popup: Boolean, onHome: Boolean, talking: Boolean): Boolean =
        chosen && ready && screenOn && !inApp && !popup && (onHome || talking)

    /**
     * 31 दिसंबर 2026 (मालिक: "DK चालू रहे या बंद, चंदू हमेशा स्क्रीन पर दिखता है - वैसा नहीं; जब DK लाइव चालू रहे तभी दिखे"):
     * चंदू सिर्फ़ DK लाइव के दौरान (होम हो या कोई भी ऐप), DK ऐप सामने / popup / स्क्रीन बंद = नहीं. तैरने वाला ORB अपनी सेटिंग से पहले जैसा.
     */
    fun wantedLive(chosen: Boolean, ready: Boolean, screenOn: Boolean, inApp: Boolean, popup: Boolean, live: Boolean): Boolean =
        chosen && ready && screenOn && !inApp && !popup && live

    /** उँगली आगे-पीछे (कम से कम 3 बार दिशा बदली) पर कुल खिसकी कम = सहलाना, खींचना नहीं */
    fun isPetting(reversals: Int, netPx: Float, widthPx: Int): Boolean = reversals >= 3 && netPx < widthPx * 0.30f
}

/**
 * 26 दिसंबर 2026 (मालिक: "तैरने वाला विकल्प चालू करते ही पात्र चुनने की सूची, पात्र चुनते ही होम स्क्रीन पर,
 * उँगली से कहीं भी खींचूँ, आकार बदलूँ, बंद करने पर हटे; बाहर की जगह छूने पर फ़ोन सामान्य; बैटरी कम, स्क्रीन बंद = रुके"):
 *
 * Accessibility overlay, खिड़की सिर्फ़ पात्र जितनी (पारदर्शी, सफ़ेद डिब्बा नहीं). पात्र चलता है = खिड़की स्क्रीन पर
 * खिसकती है; किनारे पर झाँकना = खिड़की आधी स्क्रीन से बाहर. पात्र के आसपास की ख़ाली जगह छुई = वही छूना
 * (टैप / स्वाइप) [AccessibilityService.dispatchGesture] से नीचे वाले ऐप तक (उस पल खिड़की FLAG_NOT_TOUCHABLE).
 * स्क्रीन बंद / होम से बाहर = हरकत रुकी (GPU शून्य); 60 सेकंड बाहर = खिड़की ही हटी (मेमोरी भी ख़ाली).
 */
class FloatBuddy(private val svc: AccessibilityService) {
    companion object {
        /** 31 दिसंबर 2026: DK लाइव के दौरान चंदू (लैपटॉप के साथ) - Settings से बंद */
        const val LIVE_PREF = "live_buddy_on"
    }
    private val wm = svc.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density = svc.resources.displayMetrics.density
    private val main = Handler(Looper.getMainLooper())
    private var root: FrameLayout? = null
    private var view: BuddyView? = null
    private var lp: WindowManager.LayoutParams? = null
    private var curDp = FloatChar.DEFAULT_DP.toFloat()
    /** 3D नहीं चला (GPU / .so) - इस सेवा-काल में ORB पर लौटो */
    @Volatile var broken = false; private set
    private var onHome = true
    private var screenOn = true
    private var hiddenAt = 0L
    private var dragging = false
    private var passing = false
    private var sounds: SoundPool? = null
    private var giggleId = 0
    private var lastMode = Mode.IDLE

    private fun px(dp: Float) = (dp * density).roundToInt()

    /** 31 दिसंबर 2026: पात्र की जगह [com.dk.assistant.caption.LiveCaption] को (उसके पास bubble, ऊपर बात-खिड़की) */
    private fun mark() {
        val p = lp
        if (p == null || root?.visibility != View.VISIBLE) { com.dk.assistant.caption.FloatAnchor.hide(); return }
        com.dk.assistant.caption.FloatAnchor.set(p.x, p.y, p.width, p.height, true)
    }
    private val launcher: String? by lazy {
        try {
            svc.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
        } catch (e: Exception) { Quiet.note(e); null }
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent?) {
            screenOn = i?.action != Intent.ACTION_SCREEN_OFF
            sync()
        }
    }
    private val onState: () -> Unit = { main.post { stateChanged() } }
    private val ticker = Runnable { tick() }
    /** DK का अपना टैप चंदू के नीचे गिरे = उस पल चंदू आर-पार ([com.dk.assistant.caption.GesturePass]) */
    private val passHook: (Boolean) -> Unit = { on -> if (root?.visibility == View.VISIBLE) setTouchable(!on) }

    init {
        try {
            val f = IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT) }
            if (android.os.Build.VERSION.SDK_INT >= 33) svc.registerReceiver(screen, f, Context.RECEIVER_NOT_EXPORTED) else svc.registerReceiver(screen, f)
        } catch (e: Exception) { Quiet.note(e) }
        screenOn = try { (svc.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive } catch (_: Exception) { true }
        DKState.listen(onState)
        BuddyBus.onStar = { main.post { view?.brain?.star() } }
        com.dk.assistant.caption.GesturePass.add(passHook)
    }

    /** चंदू चुना है और (फ़ाइलें तैयार) - तब FloatOrb नहीं दिखता */
    fun chosen(): Boolean = (Prefs.bool(svc, LIVE_PREF, true) || Prefs.floatOrbOn(svc) && Prefs.floatChar(svc) == FloatChar.CHANDU) && !broken
    /** ORB की जगह चंदू तभी जब चंदू सच में दिख रहा (DK लाइव) - बाकी समय ORB अपनी सेटिंग से */
    fun replacesOrb(): Boolean = chosen() && DKState.live && MascotNative.ready(svc, MascotFiles.CHANDU)
    private var wasLive = false

    fun release() {
        DKState.unlisten(onState)
        com.dk.assistant.caption.GesturePass.remove(passHook)
        BuddyBus.onStar = null
        main.removeCallbacks(ticker)
        try { svc.unregisterReceiver(screen) } catch (e: Exception) { Quiet.note(e) }
        remove()
        sounds?.release(); sounds = null
    }

    /** सामने वाला ऐप बदला (TYPE_WINDOW_STATE_CHANGED) */
    fun onWindow(pkg: String?) {
        if (pkg.isNullOrBlank() || pkg == svc.packageName || pkg == "com.android.systemui") return
        val home = pkg == launcher
        if (home != onHome) { onHome = home; sync() }
    }


    private fun stateChanged() {
        val m = DKState.shownMode()
        if (m == Mode.SPEAKING && lastMode != Mode.SPEAKING) {
            view?.brain?.setEmotion(BuddyBrain.emotionOf(DKState.liveReply.ifBlank { DKState.lastReply }))
        }
        lastMode = m
        sync()
    }

    /** Prefs + होम / स्क्रीन / बात के हिसाब से दिखाओ / रोको / हटाओ (सब यहीं से) */
    fun sync() {
        if (!chosen()) { remove(); return }
        val ready = MascotNative.ready(svc, MascotFiles.CHANDU)
        if (!ready) {
            MascotNative.fetch(svc, MascotFiles.CHANDU) { ok -> if (ok) sync() }
            return
        }
        val want = FloatChar.wantedLive(true, true, screenOn, AppVisible.visible, OrbRules.popupShowing, DKState.live)
        if (DKState.live != wasLive) { wasLive = DKState.live; main.post { (svc as? DKAccessibilityService)?.refreshOrb() } }
        if (want) {
            if (root == null) show()
            root?.visibility = View.VISIBLE
            setTouchable(!com.dk.assistant.caption.GesturePass.passing)
            view?.resume()
            hiddenAt = 0L
            val d = Prefs.floatBuddyDp(svc).toFloat()
            if (abs(d - curDp) >= 1f) applySize(d, save = false)
            mark()
        } else if (root != null) {
            view?.pause()
            root?.visibility = View.INVISIBLE
            mark()
            setTouchable(false)
            if (hiddenAt == 0L) hiddenAt = SystemClock.uptimeMillis()
        }
        main.removeCallbacks(ticker)
        if (root != null) main.postDelayed(ticker, 4_000L)
    }

    /** होम से बाहर देर तक = खिड़की हटाओ; कीबोर्ड / नोटिफ़िकेशन के बाद होम पर लौटे तो फिर से पहचानो */
    private fun tick() {
        if (root == null) return
        if (hiddenAt != 0L && SystemClock.uptimeMillis() - hiddenAt > 60_000L) { remove(); return }
        if (screenOn && !onHome) try {
            val p = svc.rootInActiveWindow?.packageName?.toString()
            if (p != null && p == launcher) { onHome = true; sync(); return }
        } catch (e: Exception) { Quiet.note(e) }
        main.postDelayed(ticker, 4_000L)
    }

    private fun winW() = px(curDp)
    private fun winH() = (px(curDp) * FloatChar.ASPECT).roundToInt()

    @SuppressLint("ClickableViewAccessibility")
    private fun show() {
        curDp = Prefs.floatBuddyDp(svc).toFloat()
        val dm = svc.resources.displayMetrics
        val w = winW(); val h = winH()
        val p = WindowManager.LayoutParams(
            w, h,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val fy = Prefs.floatBuddyFy(svc)
            y = if (fy >= 0f) (fy * dm.heightPixels - h / 2f).roundToInt() else (dm.heightPixels * 0.58f - h / 2f).roundToInt()
            y = y.coerceIn(0, (dm.heightPixels - h).coerceAtLeast(0))
            x = (dm.widthPixels - w) / 2
        }
        val v = BuddyView(svc, MascotNative.glb(svc, MascotFiles.CHANDU)).apply {
            contentDescription = "DK चंदू - छुओ तो हँसे, खींचो तो खिसके"
            level = {
                when {
                    DKState.mode == Mode.SPEAKING -> com.dk.assistant.voice.engine.VoiceLevel.mouth() ?: 0.25f
                    else -> 0f
                }
            }
            call = {
                when (DKState.shownMode()) {
                    Mode.SPEAKING -> BuddyBrain.CALL_SPEAK
                    Mode.THINKING, Mode.WORKING -> BuddyBrain.CALL_THINK
                    else -> if (DKState.live) BuddyBrain.CALL_LISTEN else BuddyBrain.CALL_NONE
                }
            }
            onFail = { why -> broken = true; DKLog.d("DK चंदू: ORB पर लौटा - $why"); remove(); (svc as? DKAccessibilityService)?.refreshOrb() }
            afterFrame = { followBrain() }
        }
        val fx = Prefs.floatBuddyFx(svc)
        if (fx >= 0f) v.brain.placeAt(fx)
        val box = FrameLayout(svc)
        box.addView(v, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        // 31 दिसंबर 2026 (मालिक): चंदू के हाथ में लैपटॉप - काम = उस पर कदम, नतीजा = नोटपैड ([com.dk.assistant.caption.LaptopView])
        box.addView(com.dk.assistant.caption.LaptopView(svc).apply { isClickable = false; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO },
            laptopLp(w, h))
        attachTouch(box, p)
        try { wm.addView(box, p) } catch (e: Exception) { DKLog.d("चंदू नहीं लगा: ${e.javaClass.simpleName}"); return }
        root = box; view = v; lp = p
        mark()
        loadSound()
        followBrain()
    }

    fun remove() {
        val r = root ?: return
        root = null; view = null; lp = null
        com.dk.assistant.caption.FloatAnchor.hide()
        main.removeCallbacks(ticker)
        try { wm.removeView(r) } catch (e: Exception) { Quiet.note(e) }
    }

    private fun setTouchable(on: Boolean) {
        val r = root ?: return; val p = lp ?: return
        val f = if (on) p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv() else p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        if (f == p.flags) return
        p.flags = f
        try { wm.updateViewLayout(r, p) } catch (e: Exception) { Quiet.note(e) }
    }

    /** दिमाग़ की x / झाँकना -> खिड़की की जगह (हर frame, बदला हो तभी) + हँसी की आवाज़ */
    private fun followBrain() {
        val v = view ?: return
        val r = root ?: return; val p = lp ?: return
        if (v.brain.takeGiggle()) playGiggle()
        if (dragging) return
        val dm = svc.resources.displayMetrics
        val w = p.width
        val span = (dm.widthPixels - w).coerceAtLeast(0)
        val b = v.brain
        val nx = (b.x * span + b.peekSide * b.peekK * w * FloatChar.PEEK_OUT).roundToInt()
        if (abs(nx - p.x) >= 1) {
            p.x = nx
            try { wm.updateViewLayout(r, p) } catch (e: Exception) { Quiet.note(e) }
            mark()
        }
    }

    private fun laptopLp(w: Int, h: Int) = FrameLayout.LayoutParams((w * 0.62f).roundToInt(), (w * 0.46f).roundToInt(),
        Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = (h * 0.085f).roundToInt() }

    private fun applySize(dp: Float, save: Boolean) {
        val r = root ?: return; val p = lp ?: return
        val nd = dp.coerceIn(FloatChar.MIN_DP.toFloat(), FloatChar.MAX_DP.toFloat())
        val cx = p.x + p.width / 2; val cy = p.y + p.height / 2
        curDp = nd
        p.width = winW(); p.height = winH(); p.x = cx - p.width / 2; p.y = cy - p.height / 2
        for (i in 0 until r.childCount) (r.getChildAt(i) as? com.dk.assistant.caption.LaptopView)?.let { lv ->
            lv.layoutParams = laptopLp(p.width, p.height)
        }
        try { wm.updateViewLayout(r, p) } catch (e: Exception) { Quiet.note(e) }
        mark()
        if (save) Prefs.setFloatBuddyDp(svc, nd.roundToInt())
    }

    private fun savePos() {
        val p = lp ?: return
        val dm = svc.resources.displayMetrics
        if (dm.widthPixels <= 0 || dm.heightPixels <= 0) return
        val span = (dm.widthPixels - p.width).coerceAtLeast(1)
        val fx = (p.x.toFloat() / span).coerceIn(0f, 1f)
        Prefs.setFloatBuddyPos(svc, fx, (p.y + p.height / 2f) / dm.heightPixels)
        view?.brain?.placeAt(fx)
    }

    // ------------------------------------------------------------------ आवाज़
    private fun loadSound() {
        if (sounds != null) return
        try {
            val sp = SoundPool.Builder().setMaxStreams(1).setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
            giggleId = sp.load(svc, R.raw.dk_giggle, 1)
            sounds = sp
        } catch (e: Exception) { Quiet.note(e) }
    }

    private fun playGiggle() {
        // DK बोल रहा हो तो नहीं (आवाज़ें न टकराएँ)
        if (DKState.mode == Mode.SPEAKING) return
        try { sounds?.play(giggleId, 0.7f, 0.7f, 1, 0, 1f) } catch (e: Exception) { Quiet.note(e) }
    }

    // ------------------------------------------------------------------ छूना
    @SuppressLint("ClickableViewAccessibility")
    private fun attachTouch(v: View, p: WindowManager.LayoutParams) {
        var downX = 0f; var downY = 0f; var downAt = 0L
        var startX = 0; var startY = 0
        var moved = false; var scaling = false
        var lastDx = 0f; var dirSign = 0; var reversals = 0
        val pass = ArrayList<FloatArray>()
        val scale = ScaleGestureDetector(svc, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(d: ScaleGestureDetector): Boolean { scaling = true; return true }
            override fun onScale(d: ScaleGestureDetector): Boolean { applySize(curDp * d.scaleFactor, save = false); return true }
            override fun onScaleEnd(d: ScaleGestureDetector) { Prefs.setFloatBuddyDp(svc, curDp.roundToInt()) }
        })
        v.setOnTouchListener { _, ev ->
            if (passing) {
                // ख़ाली जगह वाला छूना इकट्ठा, उँगली उठते ही नीचे वाले ऐप को
                pass += floatArrayOf(ev.rawX, ev.rawY, (SystemClock.uptimeMillis() - downAt).toFloat())
                if (ev.actionMasked == MotionEvent.ACTION_UP) { passing = false; forward(ArrayList(pass)) }
                if (ev.actionMasked == MotionEvent.ACTION_CANCEL) passing = false
                return@setOnTouchListener true
            }
            scale.onTouchEvent(ev)
            val b = view?.brain
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downAt = SystemClock.uptimeMillis()
                    if (!FloatChar.onBody(ev.x / v.width.coerceAtLeast(1), ev.y / v.height.coerceAtLeast(1))) {
                        passing = true; pass.clear(); pass += floatArrayOf(ev.rawX, ev.rawY, 0f)
                        return@setOnTouchListener true
                    }
                    downX = ev.rawX; downY = ev.rawY; moved = false; scaling = false
                    startX = p.x; startY = p.y
                    lastDx = 0f; dirSign = 0; reversals = 0
                }
                MotionEvent.ACTION_POINTER_DOWN -> scaling = true
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX
                    val step = dx - lastDx
                    if (abs(step) > 6f) {
                        val s = if (step > 0) 1 else -1
                        if (dirSign != 0 && s != dirSign) reversals++
                        dirSign = s; lastDx = dx
                    }
                    if (abs(dx) > 12 || abs(ev.rawY - downY) > 12) moved = true
                    if (moved && !scaling) {
                        val net = abs(dx) + abs(ev.rawY - downY)
                        if (FloatChar.isPetting(reversals, net, p.width)) {
                            if (dragging) { dragging = false; moveTo(startX, startY) }
                            b?.pet()
                        } else {
                            if (!dragging) { dragging = true; b?.hold(true) }
                            moveTo(startX + dx.roundToInt(), startY + (ev.rawY - downY).roundToInt())
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) { dragging = false; b?.hold(false); savePos() }
                    else if (ev.actionMasked == MotionEvent.ACTION_UP && !moved && !scaling) b?.tap()
                }
            }
            true
        }
    }

    private fun moveTo(x: Int, y: Int) {
        val r = root ?: return; val p = lp ?: return
        val dm = svc.resources.displayMetrics
        val (nx, ny) = OrbRules.clampPos(x, y, p.width, p.height, dm.widthPixels, dm.heightPixels)
        p.x = nx; p.y = ny
        try { wm.updateViewLayout(r, p) } catch (e: Exception) { Quiet.note(e) }
        mark()
    }

    /** पात्र के बाहर का छूना: खिड़की कुछ पल आर-पार, वही टैप / स्वाइप नीचे वाले ऐप को */
    private fun forward(pts: List<FloatArray>) {
        if (pts.isEmpty()) return
        setTouchable(false)
        val back = Runnable { if (root != null && root?.visibility == View.VISIBLE) setTouchable(true) }
        // खिड़की का आर-पार होना WindowManager तक पहुँचे, फिर छूना भेजो (वरना छूना फिर इसी खिड़की पर)
        main.postDelayed({
            try {
                val path = Path().apply {
                    moveTo(pts[0][0].coerceAtLeast(0f), pts[0][1].coerceAtLeast(0f))
                    for (i in 1 until pts.size) lineTo(pts[i][0].coerceAtLeast(0f), pts[i][1].coerceAtLeast(0f))
                }
                val dur = pts.last()[2].toLong().coerceIn(40L, 3_000L)
                val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0L, dur)).build()
                val ok = svc.dispatchGesture(g, object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(d: GestureDescription?) { main.postDelayed(back, 60) }
                    override fun onCancelled(d: GestureDescription?) { main.postDelayed(back, 60) }
                }, main)
                if (!ok) main.post(back)
            } catch (e: Exception) {
                Quiet.note(e); main.post(back)
            }
        }, 48L)
    }
}
