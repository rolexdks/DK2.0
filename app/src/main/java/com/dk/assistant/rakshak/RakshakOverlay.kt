package com.dk.assistant.rakshak

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.dk.assistant.DKAccessibilityService
import com.dk.assistant.DKLog
import com.dk.assistant.Prefs
import com.dk.assistant.Quiet

/**
 * 19 दिसंबर 2026 (मालिक: "बीच वाला / बैक बटन दबाओ, ऊपर से notification खींचो तो काली स्क्रीन थोड़ी देर हट जाती है - ऐसा न हो;
 * पावर बटन से खोलें तो फ़ोन का वॉलपेपर / अपना लॉक नहीं, काली स्क्रीन ही ऊपर; एक बार ग़लत पिन = फिर लॉक; सही सीक्रेट पिन के
 * बाद ही फ़ोन का अपना लॉक").
 *
 * जड़: [RakshakActivity] एक आम Activity है - होम / रीसेंट दबाते ही Android उसे पीछे भेज देता है और ऊपर वापस लाने में
 * (background से Activity खोलने की रोक) कुछ सेकंड लगते हैं; notification का पर्दा भी Activity के ऊपर आता है.
 *
 * अब: DK Accessibility की पूरी स्क्रीन वाली परत (TYPE_ACCESSIBILITY_OVERLAY, जैसे [com.dk.assistant.ironlock.IronOverlay]) -
 * हर ऐप, होम, रीसेंट, notification के पर्दे और फ़ोन की लॉक स्क्रीन के भी ऊपर. होम / रीसेंट से हटती ही नहीं, बैक / आवाज़ के
 * बटन यहीं रुकते हैं. Android का कीबोर्ड इस परत के नीचे दब जाता है, इसलिए अपना नंबर-पैड. Accessibility बंद हो = पुरानी
 * [RakshakActivity] (पहले जैसी).
 *  - WhatsApp भेजते समय ([Rakshak.sending]) परत काली ही रहती है पर छूना आर-पार ([passThrough]) - DK का काम चलता रहे.
 *  - कॉल ([hideForCall]) = परत हटे, कॉल उठाओ / बात करो; कॉल की स्क्रीन से हटे / कॉल ख़त्म = फिर परत.
 */
internal object RakshakOverlay {
    private val main = Handler(Looper.getMainLooper())
    private var root: FrameLayout? = null
    private var lp: WindowManager.LayoutParams? = null
    private var fails = 0
    private const val MAX_FAILS = 3
    @Volatile var showing = false
        private set

    /** परत दिखा सकते हैं? (DK Accessibility चल रही + बार-बार जुड़ने में नाकाम नहीं) */
    fun ready(): Boolean = DKAccessibilityService.instance != null && fails < MAX_FAILS

    /** @return true = परत दिख रही / दिखेगी ([RakshakActivity] की ज़रूरत नहीं) */
    fun show(c: Context): Boolean {
        if (!ready()) return false
        main.post { try { attach() } catch (e: Exception) { fails++; DKLog.d("रक्षक परत: ${e.message?.take(100)}") } }
        return true
    }

    /** WhatsApp भेजते समय: काली रहे पर छूना / फ़ोकस आर-पार */
    fun passThrough(on: Boolean) { main.post { root?.let { setPass(it, on) } } }

    /** कॉल: परत हटे (कॉल की स्क्रीन दिखे) - [show] से फिर */
    fun hideForCall() { main.post { root?.let { it.visibility = View.GONE; setPass(it, true) } } }

    /** सही पिन / STOP = परत पूरी हटे */
    fun close() {
        main.post {
            val r = root ?: return@post
            root = null; lp = null; showing = false
            try { (r.context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(r) } catch (e: Exception) { Quiet.note(e) }
        }
    }

    private fun setPass(r: View, on: Boolean) {
        val p = lp ?: return
        val f = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        p.flags = if (on) p.flags or f else p.flags and f.inv()
        try { (r.context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).updateViewLayout(r, p) } catch (e: Exception) { Quiet.note(e) }
        if (!on) r.requestFocus()
    }

    private fun attach() {
        if (!Rakshak.active) return
        root?.let { r ->
            if (r.visibility != View.VISIBLE || (lp?.flags ?: 0) and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0) {
                r.visibility = View.VISIBLE; setPass(r, Rakshak.sending)
            }
            return
        }
        val svc = DKAccessibilityService.instance ?: return
        val r = build(svc)
        @Suppress("DEPRECATION")
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or WindowManager.LayoutParams.FLAG_FULLSCREEN,
            PixelFormat.OPAQUE
        ).apply {
            screenBrightness = 0.01f
            if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        (svc.getSystemService(Context.WINDOW_SERVICE) as WindowManager).addView(r, p)
        root = r; lp = p; showing = true; fails = 0
        if (Rakshak.sending) setPass(r, true) else r.requestFocus()
        Rakshak.note(svc.applicationContext, "काली स्क्रीन (परत) - होम / बैक / रीसेंट / notification से नहीं हटती")
    }

    private fun bright(v: Float) {
        val r = root ?: return
        val p = lp ?: return
        p.screenBrightness = v
        try { (r.context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).updateViewLayout(r, p) } catch (e: Exception) { Quiet.note(e) }
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility", "SetTextI18n")
    private fun build(c: Context): FrameLayout {
        val app = c.applicationContext
        val d = c.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        fun rounded(fill: Int, stroke: Int, r: Int) = GradientDrawable().apply { setColor(fill); cornerRadius = r * d; setStroke(maxOf(1, dp(1)), stroke) }
        val gold = 0xFFD4B06A.toInt()
        val grey = 0xFF3A3A46.toInt()

        // बैक / आवाज़ / मेन्यू / रीसेंट के बटन यहीं रुकें (होम Android ख़ुद संभालता है - परत फिर भी ऊपर रहती है)
        val black = object : FrameLayout(c) {
            override fun dispatchKeyEvent(e: KeyEvent): Boolean = when (e.keyCode) {
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_MUTE,
                KeyEvent.KEYCODE_MUTE, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_APP_SWITCH, KeyEvent.KEYCODE_SEARCH -> true
                else -> super.dispatchKeyEvent(e)
            }
        }.apply { setBackgroundColor(0xFF000000.toInt()); isFocusable = true; isFocusableInTouchMode = true }

        val card = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF1C1C22.toInt(), 0xFF0D0D10.toInt()))
                .apply { cornerRadius = 24 * d; setStroke(maxOf(1, dp(1)), 0xFF2E2E38.toInt()) }
            setPadding(dp(22), dp(20), dp(22), dp(18))
        }
        card.addView(TextView(c).apply {
            text = "सीक्रेट पिन"; textSize = 15f; setTextColor(gold); gravity = Gravity.CENTER; letterSpacing = 0.08f
            setTypeface(typeface, Typeface.BOLD)
        })
        val pinLen = Rakshak.pinLen(app)
        val max = if (pinLen in RakshakRules.PIN_MIN..RakshakRules.PIN_MAX) pinLen else RakshakRules.PIN_MAX
        val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val cells = (0 until ProtectorRules.cells(pinLen)).map {
            TextView(c).apply { gravity = Gravity.CENTER; textSize = 30f; setTextColor(gold); background = rounded(0xFF121216.toInt(), grey, 12) }
                .also { cell -> row.addView(cell, LinearLayout.LayoutParams(dp(46), dp(54)).apply { setMargins(dp(5), 0, dp(5), 0) }) }
        }
        card.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) })
        val st = TextView(c).apply { textSize = 13f; gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0) }
        card.addView(st)
        var typed = ""
        val open = TextView(c).apply {
            text = "खोलें"; textSize = 16f; gravity = Gravity.CENTER; setTextColor(0xFF15120A.toInt()); setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xFFE2C27F.toInt(), 0xFFB08A45.toInt())).apply { cornerRadius = 14 * d }
            visibility = View.GONE
        }
        card.addView(open, LinearLayout.LayoutParams(dp(200), dp(46)).apply { topMargin = dp(12) })

        // मालिक के लिए छिपा: काली जगह 3 सेकंड दबाओ = संदेश + लौटाने वाली कॉल (पहले जैसा)
        val extra = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; visibility = View.GONE }
        val trusted = Rakshak.trusted(app)
        extra.addView(TextView(c).apply {
            text = ProtectorRules.screen(Prefs.userName(app), trusted); textSize = 14f; setTextColor(0xFF9E9E9E.toInt()); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(dp(250), LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
        trusted.firstOrNull()?.let { num ->
            extra.addView(TextView(c).apply {
                text = "$num पर कॉल करें"; textSize = 15f; gravity = Gravity.CENTER; setTextColor(gold); background = rounded(0xFF16161B.toInt(), 0xFF2A2A33.toInt(), 12)
                setOnClickListener { call(app, num) }
            }, LinearLayout.LayoutParams(dp(220), dp(44)).apply { topMargin = dp(10) })
        }
        card.addView(extra)

        // अपना नंबर-पैड (खाना छूने पर खुले)
        val pad = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; visibility = View.GONE }
        card.addView(pad, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) })

        fun draw() {
            cells.forEachIndexed { k, cell ->
                cell.text = if (k < typed.length) "•" else ""
                cell.background = rounded(0xFF121216.toInt(), if (k < typed.length || (k == typed.length && pad.visibility == View.VISIBLE)) gold else grey, 12)
            }
        }
        val dim = Runnable {
            pad.visibility = View.GONE; extra.visibility = View.GONE; open.visibility = View.GONE
            typed = ""; st.text = ""; draw(); bright(0.01f)
        }
        fun awake() { bright(0.35f); black.removeCallbacks(dim); black.postDelayed(dim, ProtectorRules.PANEL_MS) }

        val tick = object : Runnable {
            override fun run() {
                val now = System.currentTimeMillis()
                val lk = Rakshak.screenLock(app)
                if (ProtectorRules.screenLocked(lk, now)) {
                    row.visibility = View.GONE; pad.visibility = View.GONE; open.visibility = View.GONE
                    st.setTextColor(0xFF8A8A94.toInt()); st.text = "बहुत बार ग़लत PIN\n" + ProtectorRules.screenLeft(lk, now) + " बाद फिर कोशिश करें"
                    black.removeCallbacks(this); black.postDelayed(this, 1_000)
                } else if (row.visibility != View.VISIBLE) { row.visibility = View.VISIBLE; st.text = ""; draw() }
            }
        }
        // एक बार ग़लत = गिनती (3 = 10 / 20 मिनट रोक) + खाना हिले + फ़ोन फिर लॉक (स्क्रीन बंद); पावर से खोलो = फिर यही काली परत
        fun wrong() {
            val lk = Rakshak.screenWrong(app)
            typed = ""; draw(); open.visibility = View.GONE
            st.setTextColor(0xFFE57373.toInt())
            st.text = if (ProtectorRules.screenLocked(lk, System.currentTimeMillis())) "" else "गलत PIN • ${ProtectorRules.SCREEN_MAX_WRONG - lk.wrong} कोशिश बाकी"
            row.animate().translationX(dp(10).toFloat()).setDuration(50).withEndAction {
                row.animate().translationX(-dp(10).toFloat()).setDuration(70).withEndAction { row.animate().translationX(0f).setDuration(50) }
            }
            tick.run()
            black.postDelayed({ dim.run(); Rakshak.lockNow(app) }, 1_200)
        }
        fun check() {
            val now = typed
            open.visibility = View.GONE
            if (now.length < RakshakRules.PIN_MIN) return
            Thread {
                val ok = Rakshak.pinOk(app, now)
                main.post {
                    if (typed != now) return@post
                    if (ok) {
                        Rakshak.learnPinLen(app, now.length)
                        open.visibility = View.VISIBLE; st.setTextColor(gold); st.text = "PIN सही"
                    } else if (ProtectorRules.judgeNow(now.length, pinLen)) wrong()
                }
            }.start()
        }
        ProtectorRules.KEYS.chunked(3).forEach { keys ->
            val line = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            keys.forEach { k ->
                line.addView(TextView(c).apply {
                    text = k; textSize = if (k == ProtectorRules.KEY_DEL) 18f else 22f; gravity = Gravity.CENTER; setTextColor(0xFFE6E6EA.toInt())
                    if (k.isNotEmpty()) {
                        background = rounded(0xFF16161B.toInt(), 0xFF2A2A33.toInt(), 14)
                        setOnClickListener {
                            awake(); if (st.currentTextColor != gold) st.text = ""
                            typed = ProtectorRules.press(typed, k, max); draw(); check()
                        }
                    }
                }, LinearLayout.LayoutParams(dp(66), dp(52)).apply { setMargins(dp(5), dp(4), dp(5), dp(4)) })
            }
            pad.addView(line)
        }
        open.setOnClickListener { if (Rakshak.stop(app, typed)) close() else { typed = ""; draw(); open.visibility = View.GONE } }
        card.setOnClickListener {
            awake()
            if (row.visibility == View.VISIBLE && pad.visibility != View.VISIBLE) { pad.visibility = View.VISIBLE; draw() }
        }
        val reveal = Runnable { awake(); extra.visibility = View.VISIBLE }
        black.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> black.postDelayed(reveal, ProtectorRules.HOLD_MS)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> black.removeCallbacks(reveal)
            }
            true
        }
        black.addView(card, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        draw(); tick.run()
        return black
    }

    /** लौटाने वाली कॉल (परत से) - कॉल शुरू होते ही [Rakshak] परत हटाता है */
    private fun call(c: Context, num: String) {
        val uri = android.net.Uri.parse("tel:" + num.filter { it.isDigit() || it == '+' })
        val direct = androidx.core.content.ContextCompat.checkSelfPermission(c, android.Manifest.permission.CALL_PHONE) == android.content.pm.PackageManager.PERMISSION_GRANTED
        Rakshak.callTapped()
        try { c.startActivity(Intent(if (direct) Intent.ACTION_CALL else Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Exception) { Quiet.note(e) }
        if (!direct) hideForCall()
        Rakshak.note(c, "परत से लौटाने वाली कॉल का बटन दबा")
    }
}
