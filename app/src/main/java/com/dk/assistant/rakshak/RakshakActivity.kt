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
 * 18 दिसंबर 2026: [Rakshak] की स्क्रीन - लॉक स्क्रीन के ऊपर लाल चेतावनी "यह फ़ोन आपका नहीं है" + सीक्रेट PIN का खाना.
 * back / volume / छूने से बंद नहीं; volume बटन यहीं रुक जाते हैं (आवाज़ कम नहीं). सिर्फ़ सही PIN = बंद.
 */
class RakshakActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }
    private var status: TextView? = null

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Rakshak.active) { finish(); return }
        current = WeakReference(this)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_FULLSCREEN)
        val d = resources.displayMetrics.density
        val owner = Prefs.userName(this).trim()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setBackgroundColor(0xFFB00020.toInt())
            setPadding((24 * d).toInt(), (24 * d).toInt(), (24 * d).toInt(), (24 * d).toInt())
        }
        fun tv(t: String, sz: Float, bold: Boolean = false) = TextView(this).apply {
            text = t; textSize = sz; setTextColor(0xFFFFFFFF.toInt()); gravity = Gravity.CENTER
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, (6 * d).toInt(), 0, (6 * d).toInt())
        }
        val trusted = Rakshak.trusted(this)
        root.addView(tv("⚠ यह फ़ोन आपका नहीं है", 30f, true))
        root.addView(tv(ProtectorRules.screen(owner, trusted), 21f))
        root.addView(tv("This phone is not yours. Please return it to its owner" + (trusted.firstOrNull()?.let { " - call $it" } ?: "") + ". Thank you.", 14f))
        // 18 दिसंबर 2026 (DK प्रोटेक्टर): लौटाने के लिए भरोसेमंद नंबर पर कॉल का बटन (लॉक स्क्रीन पर भी - कॉल की स्क्रीन लॉक के ऊपर आती है)
        trusted.firstOrNull()?.let { num ->
            root.addView(Button(this).apply {
                text = "📞 $num पर कॉल करें"; textSize = 20f
                setOnClickListener { call(num) }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (14 * d).toInt() })
        }
        val pin = EditText(this).apply {
            hint = "सीक्रेट PIN"; inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            setTextColor(0xFFFFFFFF.toInt()); setHintTextColor(0x99FFFFFF.toInt()); gravity = Gravity.CENTER; textSize = 22f
        }
        root.addView(pin, LinearLayout.LayoutParams((240 * d).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (18 * d).toInt() })
        val st = tv("", 14f).also { status = it }
        root.addView(Button(this).apply {
            text = "बंद करें (सिर्फ़ मालिक)"
            setOnClickListener {
                if (Rakshak.stop(this@RakshakActivity, pin.text.toString())) finish()
                else { pin.setText(""); st.text = "गलत PIN" }
            }
        })
        root.addView(st)
        setContentView(root)
    }

    /** भरोसेमंद नंबर पर कॉल: CALL_PHONE हो तो सीधे (कॉल की स्क्रीन लॉक के ऊपर), नहीं तो डायलर में नंबर भरा */
    private fun call(num: String) {
        val uri = android.net.Uri.parse("tel:" + num.filter { it.isDigit() || it == '+' })
        val direct = androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.CALL_PHONE) == android.content.pm.PackageManager.PERMISSION_GRANTED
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
        fun show(c: Context) {
            // WhatsApp भेजते समय (फ़ोन खोलना → भेजना → लॉक) यह स्क्रीन ऊपर न आए - काम बीच में न रुके; भेजते ही फिर आती है
            if (!Rakshak.active || Rakshak.sending) return
            if (Rakshak.inCall(c)) return          // लौटाने वाली कॉल चल रही - कॉल की स्क्रीन ऊपर रहे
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
