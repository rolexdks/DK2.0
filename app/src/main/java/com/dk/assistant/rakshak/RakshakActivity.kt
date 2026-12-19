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
        // 19 दिसंबर 2026 (मालिक, सुधार 2: "लॉक होकर पूरी काली स्क्रीन, बस सीक्रेट पिन डालने का ऑप्शन"): पिन का खाना अब हमेशा दिखता है
        // (काली स्क्रीन के बीच, हल्का स्लेटी) - और कुछ नहीं. सही पिन = सायरन, लोकेशन, स्क्रीन सब बंद, फ़ोन इस्तेमाल करो.
        // संदेश + लौटाने वाली कॉल का बटन पहले जैसे छिपे हैं (3 सेकंड दबाए रखो).
        val pinBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setBackgroundColor(0xFF000000.toInt()) }
        val pin = EditText(this).apply {
            hint = "सीक्रेट PIN"; inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            setTextColor(0xFFBDBDBD.toInt()); setHintTextColor(0x55FFFFFF); gravity = Gravity.CENTER; textSize = 22f
            filters = arrayOf(android.text.InputFilter.LengthFilter(RakshakRules.PIN_MAX))
        }
        pinBox.addView(pin, LinearLayout.LayoutParams((220 * d).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT))
        val st = tv("", 14f).also { status = it }
        val tryPin = {
            if (Rakshak.stop(this@RakshakActivity, pin.text.toString())) finish()
            else { pin.setText(""); st.text = "गलत PIN" }
        }
        pin.setOnEditorActionListener { _, _, _ -> tryPin(); true }
        // काली स्क्रीन रोशनी सबसे कम; पिन के खाने को छुआ = थोड़ी रोशनी (अंक दिखें), 30 सेकंड बाद फिर सबसे कम
        val dim = Runnable { window.attributes = window.attributes.apply { screenBrightness = 0.01f } }
        pin.setOnTouchListener { v, e ->
            if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
                window.attributes = window.attributes.apply { screenBrightness = 0.35f }
                v.removeCallbacks(dim); v.postDelayed(dim, ProtectorRules.PANEL_MS)
            }
            false
        }
        pinBox.addView(Button(this).apply {
            text = "खोलें"; textSize = 16f; setTextColor(0xFFBDBDBD.toInt()); setBackgroundColor(0xFF161616.toInt())
            setOnClickListener { tryPin() }
        }, LinearLayout.LayoutParams((160 * d).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (12 * d).toInt() })
        pinBox.addView(st)
        black.addView(root, android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.MATCH_PARENT))
        black.addView(pinBox, android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.WRAP_CONTENT, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        val hide = Runnable { root.visibility = android.view.View.GONE; pinBox.visibility = android.view.View.VISIBLE; pin.setText(""); st.text = "" }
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
