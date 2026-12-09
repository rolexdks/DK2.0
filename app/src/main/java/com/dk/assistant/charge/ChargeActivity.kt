package com.dk.assistant.charge

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Color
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
 * - स्क्रीन चुने हुए समय (default 30 s) तक जगी; फिर फ़ोन का अपना टाइमआउट. स्क्रीन बंद हुई = यह स्क्रीन ख़त्म,
 *   अगली बार सिर्फ़ नया चार्जर लगने पर (कोई बार-बार जगाना / Always-On नहीं).
 * - चार्जर हटा = तुरंत बंद, इंजन और सारे receiver बंद.
 * - ऊपर: DK लोगो, घड़ी, तारीख, तापमान/सेहत. बीच: एनिमेशन, %, चार्जिंग की हालत, DK नाम.
 *   नीचे (हर एक सिर्फ़ एक बार): पावर, करंट, वोल्टेज, पूरा चार्ज होने का समय.
 */
class ChargeActivity : Activity() {
    private lateinit var particles: ChargeParticleView
    private lateinit var root: FrameLayout
    private var tPct: TextView? = null
    private var tStatus: TextView? = null
    private var tInfo: TextView? = null
    private var tW: TextView? = null
    private var tA: TextView? = null
    private var tV: TextView? = null
    private var tEta: TextView? = null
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
        ui.postDelayed(releaseScreen, ChargePrefs.showSec(this) * 1000L)
        particles = ChargeParticleView(this)
        build()
        immersive()
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                // फ़ोन लॉक / स्क्रीन बंद = यह स्क्रीन ख़त्म, फिर अपने-आप नहीं खुलती
                if (System.currentTimeMillis() - createdAt > 1_000) finish()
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
        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(24), dp(20), dp(16)) }

        // ऊपर: DK लोगो + घड़ी + तारीख + तापमान / सेहत
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(ImageView(this).apply { setImageResource(R.drawable.ic_dk) }, LinearLayout.LayoutParams(dp(30), dp(30)))
        top.addView(txt(14f, Color.WHITE, true, Gravity.START).apply { text = "  DK"; letterSpacing = 0.15f },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        tInfo = txt(12f, 0xB3FFFFFF.toInt(), g = Gravity.END).also { top.addView(it) }
        col.addView(top)
        col.addView(TextClock(this).apply {
            format12Hour = "h:mm"; format24Hour = "HH:mm"
            textSize = if (land) 40f else 60f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(TextClock(this).apply {
            format12Hour = "EEEE, d MMMM"; format24Hour = "EEEE, d MMMM"
            textSize = 15f; setTextColor(0xCCFFFFFF.toInt()); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // बीच: एनिमेशन (+ कुछ थीमों में बीच में DK लोगो), %, हालत, DK नाम
        val stage = FrameLayout(this)
        stage.addView(particles, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        if (theme.centerLogo) stage.addView(ImageView(this).apply { setImageResource(R.drawable.ic_dk); alpha = 0.92f },
            FrameLayout.LayoutParams(dp(52), dp(52), Gravity.CENTER))
        col.addView(stage, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        tPct = txt(if (land) 34f else 48f, Color.WHITE, true).also { col.addView(it) }
        tStatus = txt(15f, accent).also { col.addView(it) }
        col.addView(txt(11f, 0x80FFFFFF.toInt()).apply { text = "DK • ${theme.title}"; letterSpacing = 0.12f })

        // नीचे: पावर / करंट / वोल्टेज (हर एक एक ही बार) + बचा समय
        val stats = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(14), 0, dp(6)) }
        tW = cell(stats, UiLang.s("चार्जिंग पावर"))
        tA = cell(stats, UiLang.s("करंट"))
        tV = cell(stats, UiLang.s("वोल्टेज"))
        col.addView(stats)
        tEta = txt(15f, Color.WHITE, true).also { col.addView(it) }
        col.addView(txt(10f, 0x66FFFFFF.toInt()).apply { text = UiLang.s("माप बैटरी की तरफ़ के हैं (BatteryManager), चार्जर की अधिकतम क्षमता नहीं") })
        col.addView(txt(12f, 0x99FFFFFF.toInt()).apply { text = "︿\n" + UiLang.s("ऊपर स्वाइप करें"); setPadding(0, dp(8), 0, 0) })

        root.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)
        particles.setTheme(theme)
        saver = pm?.isPowerSaveMode == true
        particles.configure(ChargePrefs.level(this), saver)
    }

    private fun cell(row: LinearLayout, label: String): TextView {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        box.addView(txt(11f, 0x99FFFFFF.toInt()).apply { text = label })
        val v = txt(18f, Color.WHITE, true).apply { text = ChargeData.NA }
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
        set(tStatus, UiLang.s(ChargeData.status(st, pct, plugged)) + if (plugName.isNotEmpty()) " • $plugName" else "")
        set(tInfo, ChargeData.fmtC(ChargeData.celsius(i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE))) +
            " • " + UiLang.s("सेहत") + ": " + UiLang.s(ChargeData.health(i.getIntExtra(BatteryManager.EXTRA_HEALTH, 1))))
        set(tW, ChargeData.fmtW(ChargeData.watts(vShow, a)))
        set(tA, ChargeData.fmtA(a))
        set(tV, ChargeData.fmtV(vShow))
        set(tEta, etaText(pct, st, plugged))
        particles.setLevel(if (pct < 0) -1f else pct / 100f)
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

        fun closeAll() {
            val a = current?.get() ?: return
            a.runOnUiThread { if (!a.isFinishing && !a.preview) a.finish() }
        }
    }
}
