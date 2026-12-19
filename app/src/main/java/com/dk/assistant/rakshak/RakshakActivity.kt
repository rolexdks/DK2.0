package com.dk.assistant.rakshak

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.dk.assistant.Prefs
import com.dk.assistant.Quiet
import java.lang.ref.WeakReference

/**
 * 18 दिसंबर 2026: [Rakshak] की स्क्रीन - लॉक स्क्रीन के ऊपर. 19 दिसंबर 2026: पूरी काली (कुछ नहीं दिखता); 3 सेकंड दबाए रखने पर
 * सीक्रेट PIN का खाना + लौटाने वाली कॉल.
 * back / volume / छूने से बंद नहीं; volume बटन यहीं रुक जाते हैं (आवाज़ कम नहीं). सिर्फ़ सही PIN = बंद.
 */
class RakshakActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }
    private var status: TextView? = null

    @Suppress("DEPRECATION")
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Rakshak.active) { finish(); return }
        current = WeakReference(this)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_FULLSCREEN)
        // 19 दिसंबर 2026 (मालिक: "लॉक के बाद बस काली स्क्रीन - कुछ न दिखे, लॉक खोलने का ऑप्शन न आए, बस बजता रहे"):
        // पूरी स्क्रीन काली (लॉक स्क्रीन के ऊपर, ऊपर-नीचे की पट्टियाँ छिपी, रोशनी सबसे कम). मालिक के लिए छिपा रास्ता: स्क्रीन को
        // 3 सेकंड दबाए रखो = पिन का खाना + लौटाने वाली कॉल 30 सेकंड के लिए; फिर काली. या किसी फ़ोन से "STOP DK <पिन>".
        window.attributes = window.attributes.apply { screenBrightness = 0.01f }
        window.decorView.systemUiVisibility = (android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
        val d = resources.displayMetrics.density
        val owner = Prefs.userName(this).trim()
        val black = android.widget.FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setBackgroundColor(0xFF000000.toInt())
            setPadding((24 * d).toInt(), (24 * d).toInt(), (24 * d).toInt(), (24 * d).toInt())
            visibility = android.view.View.GONE
        }
        fun tv(t: String, sz: Float, bold: Boolean = false) = TextView(this).apply {
            text = t; textSize = sz; setTextColor(0xFF9E9E9E.toInt()); gravity = Gravity.CENTER
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, (6 * d).toInt(), 0, (6 * d).toInt())
        }
        val trusted = Rakshak.trusted(this)
        root.addView(tv(ProtectorRules.screen(owner, trusted), 18f))
        // 18 दिसंबर 2026 (DK प्रोटेक्टर): लौटाने के लिए भरोसेमंद नंबर पर कॉल का बटन (लॉक स्क्रीन पर भी - कॉल की स्क्रीन लॉक के ऊपर आती है)
        trusted.firstOrNull()?.let { num ->
            root.addView(Button(this).apply {
                text = "📞 $num पर कॉल करें"; textSize = 18f
                setOnClickListener { call(num) }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (14 * d).toInt() })
        }
        // 19 दिसंबर 2026 (मालिक, सुधार 2: "लॉक होकर पूरी काली स्क्रीन, बस सीक्रेट पिन डालने का ऑप्शन"): पिन का खाना हमेशा दिखता है -
        // और कुछ नहीं. सुधार 3 ("छोटा प्रीमियम खाना, ऊपर सीक्रेट पिन, चार खाने; सही पिन हो तभी खोलें का बटन; 3 बार ग़लत = 10 / 20
        // मिनट पिन का खाना ही नहीं"). संदेश + लौटाने वाली कॉल का बटन पहले जैसे छिपे हैं (3 सेकंड दबाए रखो).
        fun dp(v: Int) = (v * d).toInt()
        fun round(fill: Int, stroke: Int, r: Int) = android.graphics.drawable.GradientDrawable().apply {
            setColor(fill); cornerRadius = r * d; setStroke(maxOf(1, dp(1)), stroke)
        }
        val gold = 0xFFD4B06A.toInt()
        val pinBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xFF1C1C22.toInt(), 0xFF0D0D10.toInt())).apply { cornerRadius = 24 * d; setStroke(maxOf(1, dp(1)), 0xFF2E2E38.toInt()) }
            setPadding(dp(22), dp(20), dp(22), dp(18))
            elevation = 12 * d
        }
        val title = TextView(this).apply {
            text = "सीक्रेट पिन"; textSize = 15f; setTextColor(gold); gravity = Gravity.CENTER; letterSpacing = 0.08f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        pinBox.addView(title)
        val pinLen = Rakshak.pinLen(this)
        val n = ProtectorRules.cells(pinLen)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val cells = (0 until n).map {
            TextView(this).apply {
                gravity = Gravity.CENTER; textSize = 24f; setTextColor(gold)
                background = round(0xFF121216.toInt(), 0xFF3A3A46.toInt(), 12)
            }.also { cell -> row.addView(cell, LinearLayout.LayoutParams(dp(46), dp(54)).apply { setMargins(dp(5), 0, dp(5), 0) }) }
        }
        pinBox.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) })
        // असली अंक इस छिपे खाने में (कीबोर्ड यहीं लिखता है); ऊपर के खानों में सिर्फ़ बिंदु
        val pin = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(android.text.InputFilter.LengthFilter(if (pinLen in RakshakRules.PIN_MIN..RakshakRules.PIN_MAX) pinLen else RakshakRules.PIN_MAX))
            alpha = 0f; isCursorVisible = false; background = null
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        }
        pinBox.addView(pin, LinearLayout.LayoutParams(dp(1), dp(1)))
        val st = tv("", 13f).also { status = it }
        val open = TextView(this).apply {
            text = "खोलें"; textSize = 16f; gravity = Gravity.CENTER; setTextColor(0xFF15120A.toInt())
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xFFE2C27F.toInt(), 0xFFB08A45.toInt())).apply { cornerRadius = 14 * d }
            visibility = android.view.View.GONE
            setOnClickListener { if (Rakshak.stop(this@RakshakActivity, pin.text.toString())) finish() }
        }
        pinBox.addView(open, LinearLayout.LayoutParams(dp(200), dp(46)).apply { topMargin = dp(16) })
        pinBox.addView(st)
        val ui = android.os.Handler(mainLooper)
        fun draw() {
            val t = pin.text?.length ?: 0
            cells.forEachIndexed { k, cell ->
                cell.text = if (k < t) "•" else ""
                cell.background = round(0xFF121216.toInt(), if (k < t || (k == t && pin.hasFocus())) gold else 0xFF3A3A46.toInt(), 12)
            }
        }
        // 3 बार ग़लत = पिन के खाने छिपें, सिर्फ़ "इतने मिनट बाद" (गिनती हर सेकंड); समय पूरा = खाने फिर
        val tick = object : Runnable {
            override fun run() {
                val now = System.currentTimeMillis()
                val lk = Rakshak.screenLock(this@RakshakActivity)
                if (ProtectorRules.screenLocked(lk, now)) {
                    row.visibility = android.view.View.GONE; open.visibility = android.view.View.GONE; pin.isEnabled = false
                    st.setTextColor(0xFF8A8A94.toInt()); st.text = "बहुत बार ग़लत PIN\n" + ProtectorRules.screenLeft(lk, now) + " बाद फिर कोशिश करें"
                    ui.postDelayed(this, 1_000)
                } else if (!pin.isEnabled) {
                    row.visibility = android.view.View.VISIBLE; pin.isEnabled = true; st.text = ""; draw()
                }
            }
        }
        // काली स्क्रीन रोशनी सबसे कम; खाना छुआ = थोड़ी रोशनी, 30 सेकंड बाद फिर सबसे कम
        val dim = Runnable { window.attributes = window.attributes.apply { screenBrightness = 0.01f } }
        fun touched() {
            window.attributes = window.attributes.apply { screenBrightness = 0.35f }
            pinBox.removeCallbacks(dim); pinBox.postDelayed(dim, ProtectorRules.PANEL_MS)
        }
        pinBox.setOnClickListener {
            touched()
            if (!pin.isEnabled) return@setOnClickListener
            pin.requestFocus()
            (getSystemService(INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)?.showSoftInput(pin, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
            draw()
        }
        val wrong = {
            val lk = Rakshak.screenWrong(this@RakshakActivity)
            pin.setText("")
            st.setTextColor(0xFFE57373.toInt())
            st.text = if (ProtectorRules.screenLocked(lk, System.currentTimeMillis())) "" else "गलत PIN • ${ProtectorRules.SCREEN_MAX_WRONG - lk.wrong} कोशिश बाकी"
            row.animate().translationX(dp(10).toFloat()).setDuration(50).withEndAction {
                row.animate().translationX(-dp(10).toFloat()).setDuration(70).withEndAction { row.animate().translationX(0f).setDuration(50) }
            }
            ui.removeCallbacks(tick); tick.run()
            ui.postDelayed({ Rakshak.lockNow(this@RakshakActivity) }, 1_200)       // एक बार ग़लत = फिर लॉक
        }
        // सही पिन (पूरे अंक) = तभी "खोलें" का बटन; ग़लत = बटन नहीं, गिनती. जाँच (PBKDF2) पीछे के thread पर - टाइपिंग न अटके
        pin.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(x: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(x: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(e: android.text.Editable?) {
                val typed = e?.toString().orEmpty()
                open.visibility = android.view.View.GONE
                if (typed.isNotEmpty()) st.text = ""
                draw()
                if (typed.length < RakshakRules.PIN_MIN) return
                Thread {
                    val ok = Rakshak.pinOk(this@RakshakActivity, typed)
                    runOnUiThread {
                        if (pin.text?.toString() != typed) return@runOnUiThread
                        if (ok) {
                            Rakshak.learnPinLen(this@RakshakActivity, typed.length)
                            open.visibility = android.view.View.VISIBLE
                            st.setTextColor(gold); st.text = "PIN सही"
                        } else if (ProtectorRules.judgeNow(typed.length, pinLen)) wrong()
                    }
                }.start()
            }
        })
        pin.setOnEditorActionListener { _, _, _ ->
            val typed = pin.text?.toString().orEmpty()
            if (open.visibility == android.view.View.VISIBLE) open.performClick()
            else if (typed.length >= RakshakRules.PIN_MIN) Thread {
                val ok = Rakshak.pinOk(this@RakshakActivity, typed)
                runOnUiThread { if (!ok && pin.text?.toString() == typed) wrong() }
            }.start()
            true
        }
        pin.setOnFocusChangeListener { _, _ -> draw() }
        draw(); tick.run()
        black.addView(root, android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.MATCH_PARENT))
        black.addView(pinBox, android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.WRAP_CONTENT, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        val hide = Runnable { root.visibility = android.view.View.GONE; pinBox.visibility = android.view.View.VISIBLE; pin.setText(""); tick.run() }
        val reveal = Runnable {
            root.visibility = android.view.View.VISIBLE; pinBox.visibility = android.view.View.GONE
            black.removeCallbacks(hide); black.postDelayed(hide, ProtectorRules.PANEL_MS)
        }
        black.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> if (root.visibility != android.view.View.VISIBLE) black.postDelayed(reveal, ProtectorRules.HOLD_MS)
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> black.removeCallbacks(reveal)
            }
            true
        }
        setContentView(black)
    }

    /** भरोसेमंद नंबर पर कॉल: CALL_PHONE हो तो सीधे (कॉल की स्क्रीन लॉक के ऊपर), नहीं तो डायलर में नंबर भरा */
    private fun call(num: String) {
        val uri = android.net.Uri.parse("tel:" + num.filter { it.isDigit() || it == '+' })
        val direct = androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.CALL_PHONE) == android.content.pm.PackageManager.PERMISSION_GRANTED
        Rakshak.callTapped()
        try { startActivity(Intent(if (direct) Intent.ACTION_CALL else Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Exception) { Quiet.note(e); try { startActivity(Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e2: Exception) { Quiet.note(e2) } }
        Rakshak.note(this, "स्क्रीन से लौटाने वाली कॉल का बटन दबा")
    }

    /** volume / camera / back बटन यहीं रुकें (PIN के बिना आवाज़ कम नहीं) */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_MUTE -> Rakshak.active
        else -> super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_MUTE -> Rakshak.active
        else -> super.onKeyUp(keyCode, event)
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() { if (!Rakshak.active) super.onBackPressed() }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Rakshak.active) window.decorView.postDelayed({ show(this) }, 400)       // home दबाया = फिर ऊपर
    }

    override fun onDestroy() {
        if (current?.get() === this) current = null
        super.onDestroy()
    }

    companion object {
        @Volatile private var current: WeakReference<RakshakActivity>? = null

        @Suppress("DEPRECATION")
        fun show(c: Context, overCall: Boolean = false) {
            // WhatsApp भेजते समय (फ़ोन खोलना → भेजना → लॉक) यह स्क्रीन ऊपर न आए - काम बीच में न रुके; भेजते ही फिर आती है
            if (!Rakshak.active || Rakshak.sending) return
            // कॉल चल रही - कॉल की स्क्रीन ऊपर रहे; पर कॉल की स्क्रीन से हटे ([overCall], [Rakshak.guardCall]) = फिर काली स्क्रीन
            if (!overCall && Rakshak.inCall(c)) return
            // 19 दिसंबर 2026: DK Accessibility चालू = पूरी स्क्रीन वाली परत ([RakshakOverlay]) - होम / बैक / रीसेंट / notification से
            // नहीं हटती, लॉक स्क्रीन के ऊपर भी; स्क्रीन बंद हो तो ज़बरदस्ती नहीं जलाती (पावर से खोलो = यही परत). बंद हो = यह Activity
            if (RakshakOverlay.show(c)) { closeAll(); return }
            val pm = c.getSystemService(android.os.PowerManager::class.java)
            try {
                if (pm != null && !pm.isInteractive)
                    pm.newWakeLock(android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK or android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP, "dk:rakshak-screen").acquire(3_000)
            } catch (e: Exception) { Quiet.note(e) }
            val a = current?.get()
            try {
                c.startActivity(Intent(c, RakshakActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                        if (a != null && !a.isFinishing) Intent.FLAG_ACTIVITY_REORDER_TO_FRONT else 0))
            } catch (e: Exception) { com.dk.assistant.DKLog.d("रक्षक: स्क्रीन नहीं खुली (${e.message})") }
        }

        fun closeAll() {
            val a = current?.get() ?: return
            a.runOnUiThread { if (!a.isFinishing) a.finish() }
        }
    }
}
