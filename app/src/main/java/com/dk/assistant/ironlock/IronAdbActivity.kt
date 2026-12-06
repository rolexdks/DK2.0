package com.dk.assistant.ironlock

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.dk.assistant.Quiet

/**
 * 6 दिसंबर 2026 (मालिक): "मज़बूत लॉक (ADB सेटअप)" - हिंदी में कदम-दर-कदम, हर कमांड के साथ "कॉपी".
 * DK Device Owner बन जाए तो आयरन लॉक Lock Task Mode में ([IronAdmin]) - Safe Mode और बाकी रास्ते कम.
 */
class IronAdbActivity : AppCompatActivity() {
    private val d by lazy { resources.displayMetrics.density }
    private lateinit var box: LinearLayout
    private lateinit var state: TextView

    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val k = com.dk.assistant.ui.ClayTheme.t
        box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = (18 * d).toInt(); setPadding(p, p, p, p) }
        setContentView(ScrollView(this).apply { setBackgroundColor(k.bg); addView(box) })
        box.addView(tv("मज़बूत लॉक (ADB सेटअप)", 22f, k.text, true))
        state = tv("", 14f, k.accent, true).apply { setPadding(0, (8 * d).toInt(), 0, (8 * d).toInt()) }
        box.addView(state)
        note("यह एक बार का सेटअप है - इसके लिए कंप्यूटर (Windows / Mac / Linux) और USB केबल चाहिए, या उसी Wi-Fi पर Wireless debugging। " +
            "सेटअप न करें तो भी आयरन लॉक साधारण तरीके (पूरी स्क्रीन की परत) से चलता है।")
        step("1. Developer Options चालू करें", "फ़ोन की Settings → About phone (फ़ोन के बारे में) → Build number पर 7 बार टैप करें। \"You are now a developer\" आएगा।")
        btn("Developer Options खोलें") { open(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS) }
        step("2. USB debugging चालू करें", "Settings → System → Developer options → USB debugging चालू करें। फ़ोन को केबल से कंप्यूटर में लगाएँ और \"Allow USB debugging\" पर OK दबाएँ।")
        step("या: Wireless debugging (Android 11+)", "Developer options → Wireless debugging चालू करें → \"Pair device with pairing code\"। वहाँ दिखा IP:पोर्ट और कोड कंप्यूटर पर नीचे की कमांड में डालें।")
        cmd("adb pair 192.168.1.5:37000")
        cmd("adb connect 192.168.1.5:41000")
        step("3. कंप्यूटर पर ADB", "Google का \"SDK Platform Tools\" डाउनलोड करें, फ़ोल्डर खोलें, वहीं Command Prompt / Terminal खोलें। फ़ोन जुड़ा है या नहीं:")
        cmd("adb devices")
        step("4. ज़रूरी: अकाउंट हटाएँ", "Android Device Owner तभी देता है जब फ़ोन में कोई अकाउंट न हो। Settings → Accounts (पासवर्ड और अकाउंट) में Google, WhatsApp, Samsung वगैरह के अकाउंट कुछ देर के लिए हटाएँ (कमांड के बाद वापस जोड़ सकते हैं)। " +
            "फ़ोन में दूसरा यूज़र / वर्क प्रोफ़ाइल हो तो भी नहीं होगा।")
        step("5. DK को Device Owner बनाएँ", "यह कमांड चलाएँ। \"Success: Device owner set\" आए तो सेटअप पूरा - अब अकाउंट वापस जोड़ लें।")
        cmd(IronAdmin.ADB_CMD)
        step("जाँचें", "ऊपर \"मज़बूत लॉक: चालू\" दिखेगा। अब लॉक में होम / रीसेंट / Safe Mode से नहीं निकल सकते - सिर्फ़ कॉल, अलार्म, 112, इमरजेंसी उपयोग और सीक्रेट पिन।")
        step("हटाना हो तो", "लॉक न लगा हो तब नीचे का बटन दबाएँ - DK Device Owner नहीं रहेगा (ऐप अनइंस्टॉल करने से पहले भी यही करें)।")
        btn("Device Owner हटाएँ") {
            when {
                IronLock.locked(this) -> toast("लॉक लगा है - अभी नहीं हटेगा")
                IronAdmin.release(this) -> { toast("Device Owner हटा दिया"); refresh() }
                else -> toast("DK अभी Device Owner नहीं है")
            }
        }
        refresh()
    }

    override fun onResume() { super.onResume(); refresh() }

    private fun refresh() {
        if (!::state.isInitialized) return
        state.text = if (IronAdmin.isOwner(this)) "✓ मज़बूत लॉक: चालू (DK Device Owner है)" else "✗ मज़बूत लॉक: बंद (साधारण लॉक चलेगा)"
    }

    private fun tv(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun note(t: String) = box.addView(tv(t, 14f, com.dk.assistant.ui.ClayTheme.t.sub).apply { setPadding(0, (4 * d).toInt(), 0, (8 * d).toInt()) })

    private fun step(title: String, body: String) {
        val k = com.dk.assistant.ui.ClayTheme.t
        box.addView(tv(title, 17f, k.text, true).apply { setPadding(0, (16 * d).toInt(), 0, (4 * d).toInt()) })
        box.addView(tv(body, 14f, k.sub))
    }

    private fun cmd(c: String) {
        val k = com.dk.assistant.ui.ClayTheme.t
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = com.dk.assistant.ui.Clay.inset(this@IronAdbActivity, 14f, 3f)
            val p = (10 * d).toInt(); setPadding(p, p, p, p)
        }
        row.addView(tv(c, 13f, k.text).apply { typeface = Typeface.MONOSPACE; setTextIsSelectable(true) }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(Button(this).apply {
            text = "कॉपी"; isAllCaps = false; textSize = 13f
            setOnClickListener {
                (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("adb", c))
                toast("कॉपी हो गया")
            }
        }, LinearLayout.LayoutParams(-2, -2))
        box.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (8 * d).toInt() })
    }

    private fun btn(t: String, click: () -> Unit) = box.addView(Button(this).apply { text = t; isAllCaps = false; setOnClickListener { click() } },
        LinearLayout.LayoutParams(-1, -2).apply { topMargin = (8 * d).toInt() })

    private fun open(action: String) { try { startActivity(Intent(action)) } catch (e: Exception) { Quiet.note(e); toast("यह स्क्रीन नहीं खुली - फ़ोन की Settings से खोलें") } }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
}
