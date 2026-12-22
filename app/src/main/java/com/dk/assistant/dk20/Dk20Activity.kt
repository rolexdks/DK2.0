package com.dk.assistant.dk20

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.dk.assistant.dk20.Dk20Core.Eye
import com.dk.assistant.dk20.Dk20Core.St

/** DK 2.0 का स्विच + टूर देखा या नहीं (अपनी अलग फ़ाइल - पुराने DK की कोई सेटिंग नहीं छूती) */
object Dk20 {
    private fun sp(c: Context) = c.getSharedPreferences("dk20", Context.MODE_PRIVATE)
    fun on(c: Context) = sp(c).getBoolean("on", false)
    fun set(c: Context, v: Boolean) = sp(c).edit().putBoolean("on", v).apply()
    fun tourSeen(c: Context) = sp(c).getBoolean("tour_seen", false)
    fun setTourSeen(c: Context) = sp(c).edit().putBoolean("tour_seen", true).apply()

    /** फ़ोन की असली हालत - कुछ भी अंदाज़े से नहीं */
    fun facts(c: Context): Dk20Core.Facts = try {
        Dk20Core.Facts(
            key = com.dk.assistant.Prefs.hasAnyKey(c),
            a11y = com.dk.assistant.Setup.accessibilityOn(c),
            overlay = Settings.canDrawOverlays(c),
            mic = c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
            wake = com.dk.assistant.plus.FeatureFlags.on(c, com.dk.assistant.plus.FeatureFlags.AUTO_WAKE_WORD),
            floatOrb = com.dk.assistant.Prefs.floatOrbOn(c),
            hybrid = com.dk.assistant.plus.FeatureFlags.on(c, com.dk.assistant.plus.FeatureFlags.HYBRID_AGENT),
            connected = com.dk.assistant.connect.ConnectorStore.connected(c).size,
            mcp = com.dk.assistant.connect.ConnectorStore.mcpServers(c).size,
            telegram = com.dk.assistant.plus.FeatureFlags.on(c, com.dk.assistant.plus.FeatureFlags.TELEGRAM),
        )
    } catch (e: Exception) { com.dk.assistant.Quiet.note(e); Dk20Core.Facts() }

    /** Settings के स्विच से: चालू = तुरंत सिखाने वाला टूर */
    fun toggle(c: Context, v: Boolean) { set(c, v); if (v) open(c, tour = true) }

    fun open(c: Context, tour: Boolean = false) = try {
        c.startActivity(Intent(c, Dk20Activity::class.java).putExtra(Dk20Activity.EXTRA_TOUR, tour).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) { com.dk.assistant.DKLog.caught("Dk20.open", e) }
}

/**
 * 22 दिसंबर 2026 (मालिक): DK 2.0 का अपना पन्ना.
 * 1. टूर (टॉगल चालू करते ही): हर हिस्सा एक पन्ने पर - क्या करता है, कैसे चलाएँ, बोलकर क्या कहें, अभी की असली हालत, "अभी सेट करें".
 * 2. Hub: DK Eye, सच्ची तैयारी, हर हिस्से का स्टेटस (फ़ोन की हालत से), कनेक्टर जाँच, आज की ब्रीफ़िंग, लाल STOP.
 * हल्का: सादे View, कोई library नहीं.
 */
class Dk20Activity : AppCompatActivity() {
    private val k get() = com.dk.assistant.ui.ClayTheme.t
    private val dp get() = resources.displayMetrics.density
    private lateinit var eye: DkEyeView
    private lateinit var body: LinearLayout
    private var tour = false
    private var page = 0
    private var demo = 0

    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(com.dk.assistant.UiFit.tablet(newBase)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tour = intent.getBooleanExtra(EXTRA_TOUR, false)
        page = savedInstanceState?.getInt("page", 0) ?: 0
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(k.bg) }
        eye = DkEyeView(this).apply { setOnClickListener { demoEye() } }
        root.addView(eye, LinearLayout.LayoutParams(-1, (150 * dp).toInt()).apply { topMargin = (12 * dp).toInt() })
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = (16 * dp).toInt(); setPadding(p, 0, p, (24 * dp).toInt()) }
        root.addView(ScrollView(this).apply { addView(body) }, LinearLayout.LayoutParams(-1, 0, 1f))
        // spec §11/§21: हमेशा दिखने वाला STOP (बिना नेट भी)
        root.addView(Button(this).apply {
            text = "■  STOP - DK का हर चलता काम रोको"; isAllCaps = false; textSize = 15f; setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0xFFDC2626.toInt()); contentDescription = "इमरजेंसी स्टॉप"
            setOnClickListener {
                val n = com.dk.assistant.StopAll.now(com.dk.assistant.DKAccessibilityService.instance, "DK 2.0 STOP")
                eye.state = Eye.WARNING
                toast(if (n > 0) "$n काम रोक दिए" else "अभी कोई काम नहीं चल रहा था")
            }
        }, LinearLayout.LayoutParams(-1, (56 * dp).toInt()))
        setContentView(root)
        // spec §18 शुरुआत: बंद आँख -> खुलना -> तैयार (टैप = छोड़ो, असली देरी नहीं)
        eye.state = Eye.DORMANT
        eye.postDelayed({ if (!isFinishing) render() }, 350)
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putInt("page", page) }

    override fun onResume() { super.onResume(); if (::body.isInitialized && body.childCount > 0) render() }

    private fun render() { if (tour) renderTour() else renderHub() }

    // ------------------------------------------------------------ टूर
    private fun renderTour() {
        body.removeAllViews()
        val n = Dk20Core.tourSize()
        page = page.coerceIn(0, n - 1)
        val f = Dk20.facts(this)
        small("${page + 1} / $n")
        when (page) {
            0 -> {
                eye.state = Eye.STANDARD
                title("DK 2.0 में स्वागत है")
                para("यह छोटा टूर दिखाएगा कि DK 2.0 में कौन-सा हिस्सा क्या काम करता है, उसे कैसे चलाना है और बोलकर क्या कहना है.")
                para("दिमाग़ वही पुराना DK का है - आपकी बातें, सेटिंग, याददाश्त सब वैसे ही. DK 2.0 सिर्फ़ यह नया पन्ना, DK Eye और हर हिस्से की सच्ची जाँच जोड़ता है.")
                para("हर पन्ने पर लिखा होगा कि वह हिस्सा अभी आपके फ़ोन पर तैयार है, सेट करना बाकी है, या अभी बना ही नहीं. जो नहीं बना, उसे बना हुआ नहीं बताया जाएगा.")
                para("ऊपर की आँख को दबाएँ - वह DK की हर हालत दिखाएगी.")
            }
            n - 1 -> {
                eye.state = Eye.SUCCESS
                title("बस इतना ही")
                val (r, all) = Dk20Core.readiness(f)
                para("आपके फ़ोन पर अभी $all में से $r हिस्से तैयार हैं. बाकी के \"सेट करें\" बटन DK 2.0 के पन्ने पर हैं.")
                para("यह टूर कभी भी दोबारा: Settings → DK 2.0 → \"टूर फिर से देखें\".")
                para("किसी भी समय नीचे का लाल STOP या \"रुको\" बोलना = DK का हर चलता काम बंद.")
            }
            else -> moduleDetail(Dk20Core.MODULES[page - 1], f, inTour = true)
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        if (page > 0) row.addView(btn("‹ पीछे") { page--; renderTour() }, weight())
        if (page < n - 1) row.addView(btn("छोड़ो") { finishTour() }, weight())
        row.addView(btn(if (page < n - 1) "आगे ›" else "हो गया ✓") { if (page < n - 1) { page++; eye.blink(); renderTour() } else finishTour() }, weight())
        body.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (18 * dp).toInt() })
    }

    private fun finishTour() { Dk20.setTourSeen(this); tour = false; page = 0; renderHub() }

    // ------------------------------------------------------------ Hub
    private fun renderHub() {
        body.removeAllViews()
        val f = Dk20.facts(this)
        val on = Dk20.on(this)
        eye.state = if (!on) Eye.DORMANT else if (Dk20Core.MODULES.any { Dk20Core.status(it.id, f) == St.SETUP }) Eye.STANDARD else Eye.SUCCESS
        title("DK 2.0")
        small("Autonomous Personal Intelligence • Version 2.0-M • दिमाग़ वही पुराना DK का")
        body.addView(SwitchCompat(this).apply {
            text = "DK 2.0 चालू"; isChecked = on; textSize = 16f; setTextColor(k.text)
            setOnCheckedChangeListener { _, v ->
                Dk20.set(this@Dk20Activity, v)
                if (v && !Dk20.tourSeen(this@Dk20Activity)) { tour = true; page = 0 }
                render()
            }
        }, LinearLayout.LayoutParams(-1, (52 * dp).toInt()))
        if (!on) {
            para("बंद है. चालू करते ही एक छोटा टूर दिखेगा कि हर हिस्सा क्या करता है और कैसे चलता है. बंद रहने पर भी पुराना DK पहले जैसा चलता है.")
            return
        }
        val (r, n) = Dk20Core.readiness(f)
        para("आपके फ़ोन पर $n में से $r हिस्से तैयार. नीचे हर हिस्से को दबाकर पूरी जानकारी और \"सेट करें\".")
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(btn("टूर फिर से देखें") { tour = true; page = 0; renderTour() }, weight())
        row.addView(btn("आज की ब्रीफ़िंग") { briefing() }, weight())
        body.addView(row)
        body.addView(btn("कनेक्टर सच में चल रहे हैं? जाँचो") { probeConnectors() })
        Dk20Core.MODULES.forEach { m -> moduleCard(m, f) }
    }

    private fun moduleCard(m: Dk20Core.Module, f: Dk20Core.Facts) {
        val st = Dk20Core.status(m.id, f)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = com.dk.assistant.ui.Clay.card(this@Dk20Activity)
            val p = (14 * dp).toInt(); setPadding(p, p, p, p); isClickable = true
        }
        box.addView(TextView(this).apply { text = "${st.mark}  ${m.name}"; textSize = 16f; setTypeface(typeface, Typeface.BOLD); setTextColor(stColor(st)) })
        box.addView(TextView(this).apply { text = m.short; textSize = 13f; setTextColor(k.text) })
        box.addView(TextView(this).apply { text = "${st.label} • ${Dk20Core.why(m.id, f)}"; textSize = 12f; setTextColor(k.gray) })
        val more = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        box.addView(more)
        box.setOnClickListener {
            if (more.visibility == View.VISIBLE) { more.visibility = View.GONE; return@setOnClickListener }
            more.removeAllViews(); eye.state = m.eye
            val hold = body; body = more; moduleDetail(m, f, inTour = false); body = hold
            more.visibility = View.VISIBLE
        }
        body.addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (12 * dp).toInt() })
    }

    /** एक हिस्से का पूरा विवरण (टूर का पन्ना भी यही) */
    private fun moduleDetail(m: Dk20Core.Module, f: Dk20Core.Facts, inTour: Boolean) {
        val st = Dk20Core.status(m.id, f)
        if (inTour) { eye.state = m.eye; title(m.name); para(m.short) }
        body.addView(TextView(this).apply { text = "${st.mark}  ${st.label} • ${Dk20Core.why(m.id, f)}"; textSize = 13f; setTextColor(stColor(st)); setPadding(0, (8 * dp).toInt(), 0, 0) })
        head("यह क्या करता है"); para(m.what)
        if (m.how.isNotEmpty()) { head("कैसे चलाएँ"); m.how.forEachIndexed { i, s -> para("${i + 1}. $s") } }
        if (m.say.isNotEmpty()) { head("बोलकर आज़माएँ"); m.say.forEach { para("• $it") } }
        if (m.open.isNotBlank() && st != St.LATER) body.addView(btn(if (st == St.READY) "खोलो" else "अभी सेट करें") { go(m.open) })
    }

    private fun go(target: String) {
        try {
            val i = when {
                target.startsWith("section:") -> Intent(this, com.dk.assistant.SettingsActivity::class.java).putExtra("section", target.substringAfter(':'))
                target == "act:connectors" -> Intent(this, com.dk.assistant.connect.ConnectorsActivity::class.java)
                target == "act:memory" -> Intent(this, com.dk.assistant.MemoryActivity::class.java)
                target == "a11y" -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                target == "overlay" -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:$packageName"))
                else -> null
            } ?: return
            startActivity(i)
        } catch (e: Exception) { toast("नहीं खुला: ${e.message?.take(80)}") }
    }

    private fun briefing() {
        val hhmm = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date())
        val bat = try { (getSystemService(BATTERY_SERVICE) as BatteryManager).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) } catch (_: Exception) { null }
        val t = Dk20Core.briefing(Dk20.facts(this), hhmm, bat)
        eye.blink()
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle("आज की ब्रीफ़िंग").setMessage(t).setPositiveButton("OK", null).show()
    }

    private fun probeConnectors() {
        val list = com.dk.assistant.connect.ConnectorStore.connected(this)
        if (list.isEmpty()) { toast("कोई खाता नहीं जुड़ा - पहले कनेक्टर में जोड़ें"); return }
        eye.state = Eye.ADVANCED
        toast("जाँच रहा हूँ…")
        Thread {
            val out = list.joinToString("\n\n") { d ->
                d.title + ": " + try { com.dk.assistant.connect.ConnectorRunner.probe(this, d).take(300) } catch (e: Exception) { "FAILED: ${e.message?.take(120)}" }
            }
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                eye.state = if (out.contains("FAILED")) Eye.WARNING else Eye.SUCCESS
                androidx.appcompat.app.AlertDialog.Builder(this).setTitle("कनेक्टर जाँच").setMessage(out).setPositiveButton("OK", null).show()
            }
        }.start()
    }

    /** आँख दबाओ = हर हालत बारी-बारी (सिखाने के लिए) */
    private fun demoEye() {
        val all = Eye.values()
        demo = (demo + 1) % all.size
        eye.state = all[demo]
        toast(when (all[demo]) {
            Eye.DORMANT -> "बंद - DK सो रहा है"; Eye.STANDARD -> "तैयार"; Eye.LISTENING -> "सुन रहा है (पुतली चौड़ी)"
            Eye.ADVANCED -> "गहरा सोच-विचार (सुनहरी दो परतें)"; Eye.FOCUS -> "ध्यान से देख रहा है"
            Eye.SUCCESS -> "काम पक्का हुआ"; Eye.WARNING -> "चेतावनी"
        })
    }

    // ------------------------------------------------------------ छोटे हिस्से
    private fun stColor(s: St) = when (s) { St.READY -> 0xFF22C55E.toInt(); St.SETUP -> 0xFFF59E0B.toInt(); St.PARTIAL -> 0xFF38BDF8.toInt(); St.LATER -> k.gray }
    private fun title(t: String) = body.addView(TextView(this).apply { text = t; textSize = 24f; setTypeface(typeface, Typeface.BOLD); setTextColor(k.text); setPadding(0, (6 * dp).toInt(), 0, 0) })
    private fun head(t: String) = body.addView(TextView(this).apply { text = t; textSize = 15f; setTypeface(typeface, Typeface.BOLD); setTextColor(k.text); setPadding(0, (12 * dp).toInt(), 0, (2 * dp).toInt()) })
    private fun para(t: String) = body.addView(TextView(this).apply { text = t; textSize = 14f; setTextColor(k.text); setLineSpacing(0f, 1.15f); setPadding(0, (4 * dp).toInt(), 0, 0) })
    private fun small(t: String) = body.addView(TextView(this).apply { text = t; textSize = 12f; setTextColor(k.gray) })
    private fun btn(t: String, f: () -> Unit) = Button(this).apply { text = t; isAllCaps = false; textSize = 14f; minHeight = (48 * dp).toInt(); setOnClickListener { f() } }
    private fun weight() = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = (6 * dp).toInt() }
    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    companion object { const val EXTRA_TOUR = "tour" }
}
