package com.dk.assistant.charge

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import com.dk.assistant.DKLog
import com.dk.assistant.Quiet
import com.dk.assistant.R
import com.dk.assistant.UiLang
import java.lang.ref.WeakReference

/**
 * 9 दिसंबर 2026: DK चार्जिंग एनिमेशन की पूरी-स्क्रीन.
 *
 * - लॉक स्क्रीन के ऊपर दिखती है (showWhenLocked) पर लॉक कभी नहीं हटाती - ऊपर स्वाइप = यह स्क्रीन बंद,
 *   नीचे Android की अपनी लॉक स्क्रीन (PIN / फ़िंगरप्रिंट वैसे ही).
 * - 9 दिसंबर 2026 (मालिक: "जब तक चार्जिंग लगी, तब तक दिखती रहे; पावर बटन से फ़ोन बंद = एनिमेशन बंद,
 *   पावर बटन दबाते ही फिर दिखे"): default = चार्जर लगे रहने तक स्क्रीन जगी (या चुना हुआ समय).
 *   स्क्रीन बंद = इंजन पूरी तरह रुका (onStop) पर यह स्क्रीन ख़त्म नहीं होती - पावर बटन दबाते ही लॉक के ऊपर फिर दिखती है.
 *   ऊपर स्वाइप करके हटा दी हो तो भी अगली बार स्क्रीन जागने पर (चार्जिंग चालू हो तो) ChargeWatch फिर खोलता है.
 * - चार्जर हटा = तुरंत बंद, इंजन और सारे receiver बंद.
 * - रूप (मालिक की 10 तस्वीरें): ऊपर घड़ी + तापमान, बीच में दृश्य और उसके अंदर DK लोगो, %, हालत;
 *   फिर ⚡ और चमकता डिब्बा (हर एक सिर्फ़ एक बार): पावर, करंट, वोल्टेज, पूरा चार्ज होने का समय; नीचे "DK • पंक्ति".
 *   चार्जर (नीचे) से करंट की धार डिब्बे के किनारों से होकर ⚡ से बैटरी (%) के अंदर जाकर गायब.
 */
class ChargeActivity : Activity() {
    private lateinit var particles: ChargeSceneView
    private var stageV: FrameLayout? = null
    private var textCol: LinearLayout? = null
    private var boltV: View? = null
    private var boxV: LinearLayout? = null
    private lateinit var root: FrameLayout
    private var tPct: TextView? = null
    private var tStatus: TextView? = null
    private var tInfo: TextView? = null
    private var tW: TextView? = null
    private var tA: TextView? = null
    private var tV: TextView? = null
    private var tEta: TextView? = null
    private var tSpeed: TextView? = null
    private var tCh: TextView? = null
    private val ui = Handler(Looper.getMainLooper())
    private val battFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
    private var preview = false
    private var theme: ChargeTheme = ChargeThemes.byId(ChargeThemes.DEFAULT_ID)
    private var bm: BatteryManager? = null
    private var pm: PowerManager? = null
    private var saver = false
    private var createdAt = 0L
    private var downY = 0f
    private var downT = 0L
    private var dragging = false
    private var screenRx: BroadcastReceiver? = null

    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = WeakReference(this)
        createdAt = System.currentTimeMillis()
        preview = intent.getBooleanExtra(X_PREVIEW, false)
        theme = ChargeThemes.byId(intent.getStringExtra(X_THEME) ?: ChargePrefs.theme(this))
        bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val sec = ChargePrefs.showSec(this)
        if (sec > 0) ui.postDelayed(releaseScreen, sec * 1000L)   // 0 = चार्जर लगे रहने तक जगी
        particles = ChargeSceneView(this)
        build()
        immersive()
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                // स्क्रीन बंद = एनिमेशन पूरी तरह रुकी; चार्जिंग चालू हो तो स्क्रीन बनी रहती है ताकि पावर बटन दबाते ही फिर दिखे.
                // स्क्रीन दोबारा अपने-आप न जगे: turnScreenOn अब बंद.
                if (System.currentTimeMillis() - createdAt <= 1_000) return
                particles.stop()
                if (Build.VERSION.SDK_INT >= 27) setTurnScreenOn(false) else window.clearFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
                if (preview || !ChargeWatch.isPlugged(this@ChargeActivity)) finish()
            }
        }
        try {
            val f = IntentFilter(Intent.ACTION_SCREEN_OFF)
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(r, f)
            screenRx = r
        } catch (e: Exception) { DKLog.caught("ChargeActivity.screenRx", e) }
    }

    /** तय समय बाद स्क्रीन जगाए रखना बंद - आगे फ़ोन का अपना टाइमआउट */
    private val releaseScreen = Runnable { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }

    private val tick = object : Runnable {
        override fun run() { refresh(); ui.postDelayed(this, 1_000) }
    }

    override fun onStart() {
        super.onStart()
        refresh()
        particles.start()
        ui.removeCallbacks(tick); ui.postDelayed(tick, 1_000)
    }

    override fun onStop() {
        particles.stop()            // स्क्रीन बंद / छिपी = इंजन पूरी तरह रुका
        ui.removeCallbacks(tick)
        super.onStop()
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        particles.stop()
        screenRx?.let { try { unregisterReceiver(it) } catch (e: Exception) { Quiet.note(e) } }
        screenRx = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (current?.get() === this) current = null
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        build(); immersive(); refresh()        // घुमाने पर फिर से बनाओ (activity नई नहीं बनती)
    }

    @Suppress("DEPRECATION")
    private fun immersive() {
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
    }

    // ------------------------------------------------------------------ बनावट
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun txt(size: Float, color: Int, bold: Boolean = false, g: Int = Gravity.CENTER) = TextView(this).apply {
        textSize = size; setTextColor(color); gravity = g
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun build() {
        (particles.parent as? ViewGroup)?.removeView(particles)
        val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val accent = theme.palette[0]
        val look = ChargeLooks.of(theme.id)
        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        // सबसे नीचे: पूरा दृश्य + करंट की धार (एक ही View)
        root.addView(particles, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(18), dp(20), dp(8)) }

        // ऊपर: घड़ी (बाएँ) + तापमान / सेहत / चार्जर (दाएँ)
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(TextClock(this).apply {
            format12Hour = "h:mm a"; format24Hour = "HH:mm"
            textSize = 15f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        tInfo = txt(11.5f, 0xB3FFFFFF.toInt(), g = Gravity.END).also { top.addView(it) }
        col.addView(top)

        // बीच: दृश्य - उसके अंदर DK लोगो, %, हालत (थीम के हिसाब से थोड़ा नीचे)
        val stage = FrameLayout(this)
        val tc = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        tc.addView(ImageView(this).apply { setImageResource(R.drawable.ic_dk); alpha = 0.95f }, LinearLayout.LayoutParams(dp(if (land) 34 else 46), dp(if (land) 34 else 46)))
        // 9 दिसंबर 2026 (मालिक: "40% की जगह सिर्फ़ 4, Charging आधा"): पहले ये TextView बिना LayoutParams जुड़ते थे =
        // LinearLayout का default MATCH_PARENT, और डिब्बा WRAP_CONTENT = चौड़ाई सिर्फ़ DK लोगो जितनी (138px) -> अक्षर कटते.
        // अब हर लाइन WRAP_CONTENT + एक ही लाइन, और डिब्बा पूरी चौड़ाई का (बीच में).
        fun line(v: TextView) = v.also { it.maxLines = 1; it.ellipsize = android.text.TextUtils.TruncateAt.END; tc.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)) }
        tPct = line(txt(if (land) 32f else 46f, Color.WHITE, true).also { it.setShadowLayer(dp(10).toFloat(), 0f, 0f, accent) })
        tStatus = line(txt(14f, lightAccent(accent)))
        tSpeed = line(txt(13f, Color.WHITE, true).also { it.visibility = View.GONE; it.setPadding(0, dp(4), 0, 0) })
        stage.addView(tc, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        col.addView(stage, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        stageV = stage; textCol = tc

        // ⚡ (दृश्य View में बनता है - यहाँ सिर्फ़ उसकी जगह)
        val bolt = View(this)
        col.addView(bolt, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(if (land) 30 else 44)))
        boltV = bolt

        // चमकता डिब्बा: पावर / करंट / वोल्टेज (हर एक एक ही बार) + बचा समय
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply { cornerRadius = dp(BOX_CORNER_DP).toFloat(); setColor(0xCC05060F.toInt()) }
        }
        val stats = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tW = cell(stats, UiLang.s("चार्जिंग पावर"))
        tA = cell(stats, UiLang.s("करंट"))
        tV = cell(stats, UiLang.s("वोल्टेज"))
        tCh = cell(stats, UiLang.s("चार्जर"))
        box.addView(stats)
        tEta = txt(15f, Color.WHITE, true).also { it.setPadding(0, dp(6), 0, 0); box.addView(it) }
        col.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(10); rightMargin = dp(10) })
        boxV = box
        col.addView(txt(9.5f, 0x66FFFFFF.toInt()).apply { text = UiLang.s("चार्जर = फ़ोन और चार्जर की तय की हुई पावर (Android). बाकी माप बैटरी से लिए गए हैं।"); setPadding(0, dp(6), 0, 0) })
        col.addView(pill(txt(11f, 0x99FFFFFF.toInt()).apply { text = "DK • ${look.tagline}"; letterSpacing = 0.12f }),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(8) })
        col.addView(pill(txt(11f, 0x99FFFFFF.toInt()).apply { text = "︿  " + UiLang.s("ऊपर स्वाइप करें") }),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(4) })

        root.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)
        particles.setTheme(theme)
        saver = pm?.isPowerSaveMode == true
        particles.configure(ChargePrefs.level(this), saver)
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> root.post { place() } }
    }

    /** काला गोल पीछा - करंट की धार लिखे शब्दों के पीछे से गुज़रे, ऊपर से नहीं */
    private fun pill(v: TextView): TextView = v.apply {
        setPadding(dp(10), dp(2), dp(10), dp(2))
        background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(Color.BLACK) }
    }

    private fun lightAccent(c: Int) = Color.rgb((Color.red(c) + 255) / 2, (Color.green(c) + 255) / 2, (Color.blue(c) + 255) / 2)

    /** लेआउट के बाद: % वाला हिस्सा थीम के हिसाब से सरकाओ, और दृश्य View को असली जगहें बताओ (धार का रास्ता) */
    private fun place() {
        val st = stageV ?: return; val tc = textCol ?: return; val bx = boxV ?: return; val bo = boltV ?: return
        if (st.width == 0 || st.height == 0) return
        val base = IntArray(2); particles.getLocationInWindow(base)
        fun rectOf(v: View): RectF {
            val l = IntArray(2); v.getLocationInWindow(l)
            val x = (l[0] - base[0]).toFloat(); val y = (l[1] - base[1]).toFloat()
            return RectF(x, y, x + v.width, y + v.height)
        }
        val sr = rectOf(st)
        val r = ChargeSceneView.radius(sr.width(), sr.height())
        val dy = ChargeLooks.of(theme.id).textDy * r
        val maxDy = (sr.height() - tc.height) / 2f
        tc.translationY = dy.coerceIn(-maxDy.coerceAtLeast(0f), maxDy.coerceAtLeast(0f))
        val br = rectOf(bo)
        particles.setGeometry(sr, rectOf(bx), dp(BOX_CORNER_DP).toFloat(), PointF(br.centerX(), br.centerY()),
            PointF(sr.centerX(), sr.centerY() + tc.translationY))
    }

    private fun cell(row: LinearLayout, label: String): TextView {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        box.addView(txt(10.5f, 0x99FFFFFF.toInt()).apply { text = label })
        val v = txt(17f, Color.WHITE, true).apply { text = ChargeData.NA }
        box.addView(v)
        row.addView(box, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return v
    }

    private fun set(t: TextView?, s: String) { if (t != null && t.text.toString() != s) t.text = s }

    // ------------------------------------------------------------------ असली आँकड़े (हर 1 सेकंड)
    private fun refresh() {
        val i = (try { registerReceiver(null, battFilter) } catch (e: Exception) { Quiet.note(e); null }) ?: return
        ChargeWatch.feed(i)
        val pct = ChargeData.pct(i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), i.getIntExtra(BatteryManager.EXTRA_SCALE, -1))
        val plugCode = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val plugged = plugCode != 0
        val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        if (!plugged && !preview) { finish(); return }   // चार्जर हटा = बंद

        val v = ChargeData.volts(i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1))
        val now = try { bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) } catch (e: Exception) { Quiet.note(e); null }
        val a = if (plugged) ChargeData.amps(now) else null
        val vShow = if (plugged) v else null
        set(tPct, if (pct < 0) ChargeData.NA else "$pct%")
        val plugName = ChargeData.plug(plugCode)
        set(tStatus, UiLang.s(ChargeData.status(st, pct, plugged)))
        set(tInfo, ChargeData.fmtC(ChargeData.celsius(i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE))) +
            " • " + UiLang.s("सेहत") + ": " + UiLang.s(ChargeData.health(i.getIntExtra(BatteryManager.EXTRA_HEALTH, 1))) +
            if (plugName.isNotEmpty()) " • $plugName" else "")
        set(tW, ChargeData.fmtW(ChargeData.watts(vShow, a)))
        set(tA, ChargeData.fmtA(a))
        set(tV, ChargeData.fmtV(vShow))
        set(tEta, etaText(pct, st, plugged))
        // चार्जर के असली वॉट (फ़ोन बताए तो) + तेज़ / धीमी
        val chW = if (plugged) ChargeData.chargerWatts(i.getIntExtra(ChargeData.X_MAX_CURRENT, -1), i.getIntExtra(ChargeData.X_MAX_VOLTAGE, -1)) else null
        set(tCh, ChargeData.fmtCharger(chW))
        val sp = if (plugged && pct in 0..99) ChargeData.speed(chW, ChargeData.watts(vShow, a)) else null
        tSpeed?.let {
            val want = if (sp == null) View.GONE else View.VISIBLE
            if (it.visibility != want) it.visibility = want
            it.setTextColor(if (sp == ChargeData.Speed.SLOW) 0xFFFFB74D.toInt() else 0xFF7CFFB2.toInt())
        }
        if (sp != null) set(tSpeed, "⚡ " + UiLang.s(sp.label) + if (chW != null) " • " + ChargeData.fmtCharger(chW) else "")
        particles.setLevel(if (pct < 0) -1f else pct / 100f)
        particles.setAmps(a)
        val s = pm?.isPowerSaveMode == true
        if (s != saver) { saver = s; particles.configure(ChargePrefs.level(this), saver) }
    }

    private fun etaText(pct: Int, st: Int, plugged: Boolean): String {
        if (!plugged) return UiLang.s("चार्जर नहीं लगा")
        if (st == BatteryManager.BATTERY_STATUS_FULL || pct >= 100) return UiLang.s("बैटरी पूरी चार्ज है")
        val now = System.currentTimeMillis()
        var min = synchronized(ChargeWatch.eta) { ChargeWatch.eta.minutesLeft(now) }
        if (min == null && Build.VERSION.SDK_INT >= 28) {
            val ms = try { bm?.computeChargeTimeRemaining() ?: -1L } catch (e: Exception) { Quiet.note(e); -1L }
            if (ms > 0) min = maxOf(1L, ms / 60_000L)   // Android का अपना अनुमान (हमारा डेटा अभी कम है)
        }
        return if (min == null) UiLang.s("पूरा चार्ज") + ": Calculating..." else UiLang.s("पूरा चार्ज") + " ~" + ChargeEta.fmt(min) + " " + UiLang.s("में")
    }

    // ------------------------------------------------------------------ ऊपर स्वाइप = बंद (लॉक स्क्रीन वैसी ही)
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val h = root.height.coerceAtLeast(1)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downY = ev.rawY; downT = ev.eventTime; dragging = true }
            MotionEvent.ACTION_MOVE -> if (dragging) {
                val dy = (ev.rawY - downY).coerceAtMost(0f)
                root.translationY = dy * 0.7f; root.alpha = 1f + dy / h
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
                dragging = false
                val dy = downY - ev.rawY
                val fast = dy > dp(60) && ev.eventTime - downT < 250
                if (ev.actionMasked == MotionEvent.ACTION_UP && (dy > h * 0.22f || fast)) {
                    root.animate().translationY(-h.toFloat()).alpha(0f).setDuration(180).withEndAction { finish() }.start()
                } else root.animate().translationY(0f).alpha(1f).setDuration(160).start()
            }
        }
        return true
    }

    override fun finish() {
        super.finish()
        overridePendingTransition(0, android.R.anim.fade_out)
    }

    companion object {
        private const val X_PREVIEW = "preview"
        private const val X_THEME = "theme"
        private const val BOX_CORNER_DP = 18
        @Volatile private var current: WeakReference<ChargeActivity>? = null

        fun intent(c: Context, theme: String?, preview: Boolean = false): Intent =
            Intent(c, ChargeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                .putExtra(X_PREVIEW, preview).also { if (theme != null) it.putExtra(X_THEME, theme) }

        fun open(c: Context) {
            try { c.startActivity(intent(c, null)) } catch (e: Exception) { DKLog.d("चार्जिंग स्क्रीन नहीं खुली (${e.message})") }
        }

        /** Settings से प्रीव्यू: चार्जर न लगा हो तब भी दिखे */
        fun preview(c: Context, theme: String) {
            try { c.startActivity(intent(c, theme, true)) } catch (e: Exception) { DKLog.d("प्रीव्यू नहीं खुला (${e.message})") }
        }

        /** यह स्क्रीन अभी बनी हुई है (छिपी / स्क्रीन बंद में भी) - तब ChargeWatch नई नहीं खोलता */
        fun alive(): Boolean = current?.get()?.let { !it.isFinishing && !it.isDestroyed } == true

        fun closeAll() {
            val a = current?.get() ?: return
            a.runOnUiThread { if (!a.isFinishing && !a.preview) a.finish() }
        }
    }
}
