package com.dk.assistant.biz

import android.Manifest
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.CallLog
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.dk.assistant.ComputerOffice
import com.dk.assistant.DKLog
import com.dk.assistant.PersonaCore
import com.dk.assistant.UiFit
import com.dk.assistant.UiLang
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 17 दिसंबर 2026 (मालिक का MASTER PROMPT, Module 5): बिज़नेस डैशबोर्ड - सार / लीड / ग्राहक / ऑर्डर-बुकिंग / पेमेंट-उधार / कॉल-कतार.
 * सब फ़ोन के SQLite ([BizDb]) में; WhatsApp follow-up = wa.me लिंक (मुफ़्त, सिर्फ़ भरा हुआ संदेश खुलता है - भेजना आप दबाएँ).
 */
class BusinessActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(UiFit.tablet(newBase)) }
    private val k get() = com.dk.assistant.ui.ClayTheme.t
    private val dp get() = resources.displayMetrics.density
    private val db by lazy { BizDb.get(this) }
    private lateinit var body: LinearLayout
    private var tab = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(k.bg); val p = (14 * dp).toInt(); setPadding(p, p, p, p) }
        root.addView(TextView(this).apply { text = "बिज़नेस डैशबोर्ड"; textSize = 22f; setTypeface(typeface, Typeface.BOLD); setTextColor(k.text) })
        val hs = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val tr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        TABS.forEachIndexed { i, t -> tr.addView(Button(this).apply { text = t; isAllCaps = false; textSize = 13f; stateListAnimator = null; tag = "btab$i"; setOnClickListener { tab = i; render() } },
            LinearLayout.LayoutParams(-2, (44 * dp).toInt()).apply { rightMargin = (6 * dp).toInt() }) }
        hs.addView(tr); root.addView(hs, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (8 * dp).toInt() })
        val sc = ScrollView(this); body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, (8 * dp).toInt(), 0, (30 * dp).toInt()) }
        sc.addView(body); root.addView(sc, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        render()
    }

    private fun render() {
        for (i in TABS.indices) window.decorView.findViewWithTag<Button>("btab$i")?.let { b ->
            b.background = GradientDrawable().apply { cornerRadius = 22 * dp; if (i == tab) setColor(k.accent) else { setColor(k.surface); setStroke((1 * dp).toInt(), k.sub) } }
            b.setTextColor(if (i == tab) k.onAccent else k.text)
        }
        body.removeAllViews()
        try {
            when (tab) {
                0 -> summary()
                1 -> table("leads", "लीड", listOf("नाम", "फ़ोन", "हालत (नई / बात हुई / पक्की)", "रकम ₹"), phoneIdx = 1)
                2 -> table("customers", "ग्राहक", listOf("नाम", "फ़ोन", "शहर", "कुल ख़रीद ₹"), phoneIdx = 1)
                3 -> table("orders", "ऑर्डर / बुकिंग", listOf("ग्राहक", "सामान / सेवा", "हालत (बुक / भेजा / पूरा)", "रकम ₹"), phoneIdx = -1)
                4 -> payments()
                else -> queue()
            }
        } catch (e: Exception) { DKLog.caught("Business.render", e); text("गड़बड़: ${e.message}") }
    }

    // ---------------------------------------------------------------- सार
    private fun summary() {
        val day = com.dk.assistant.DashboardRules.dayStart(System.currentTimeMillis()).toString()
        val pays = db.list("payments", 5000).map { BizRules.Payment(it.a, it.n, it.c == "udhaar") }
        val udhaar = BizRules.udhaarBalance(pays)
        head("आज")
        card("सार", BizRules.summary(db.count("calls", "dir=? AND ts>=?", arrayOf("in", day)), db.count("calls", "dir=? AND ts>=?", arrayOf("out", day)),
            db.count("leads"), db.count("customers"), db.count("orders"), udhaar.sumOf { it.second },
            db.sum("payments", "amount", "kind=? AND ts>=?", arrayOf("received", day))))
        button("फ़ोन की कॉल-लिस्ट से आज की कॉल जोड़ो") { syncCallLog() }
        head("सबसे ज़्यादा उधार")
        if (udhaar.isEmpty()) text("कोई उधार बाकी नहीं.")
        udhaar.take(10).forEach { (n, v) -> card(n, "बाकी: ${BizRules.rupees(v)}") }
    }

    private fun syncCallLog() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.READ_CALL_LOG), 71); return
        }
        lifecycleScope.launch {
            val n = withContext(Dispatchers.IO) {
                val day = com.dk.assistant.DashboardRules.dayStart(System.currentTimeMillis())
                val have = db.list("calls", 2000).filter { it.ts >= day && it.d == "log" }.map { it.ts }.toHashSet()
                var added = 0
                try {
                    contentResolver.query(CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.DATE, CallLog.Calls.TYPE, CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.DURATION),
                        "${CallLog.Calls.DATE}>=?", arrayOf(day.toString()), null)?.use { c ->
                        while (c.moveToNext()) {
                            val ts = c.getLong(0); if (ts in have) continue
                            val dir = if (c.getInt(1) == CallLog.Calls.OUTGOING_TYPE) "out" else "in"
                            db.add("calls", dir, c.getString(2).orEmpty(), c.getString(3).orEmpty(), c.getLong(4), "log", ts); added++
                        }
                    }
                } catch (e: Exception) { DKLog.caught("Business.calllog", e) }
                added
            }
            toast("$n कॉल जोड़ी"); render()
        }
    }

    // ---------------------------------------------------------------- सादी तालिका
    private fun table(t: String, title: String, fields: List<String>, phoneIdx: Int) {
        button("+ नया $title") { form("नया $title", fields) { v -> db.add(t, v[0], v[1], v[2], v[3].filter(Char::isDigit).toLongOrNull() ?: 0); render() } }
        val rows = db.list(t)
        head("$title (${rows.size})")
        if (rows.isEmpty()) text("अभी कुछ नहीं.")
        rows.forEach { r ->
            val v = card(r.a.ifBlank { "—" }, listOf(r.b, r.c, if (r.n != 0L) BizRules.rupees(r.n) else "").filter { it.isNotBlank() }.joinToString(" • ") + "  (देर तक दबाएँ = विकल्प)")
            v.setOnLongClickListener {
                val phone = if (phoneIdx == 1) r.b else ""
                val opts = mutableListOf("हालत बदलो", "हटाओ"); if (phone.isNotBlank()) { opts.add(0, "WhatsApp follow-up"); opts.add(0, "कॉल-कतार में डालो") }
                AlertDialog.Builder(this).setTitle(r.a).setItems(opts.toTypedArray()) { _, w ->
                    when (opts[w]) {
                        "कॉल-कतार में डालो" -> { db.add("queue", r.a, phone, "pending"); toast("कतार में जोड़ा") }
                        "WhatsApp follow-up" -> waFollowUp(r.a, phone)
                        "हालत बदलो" -> form("नई हालत", listOf("हालत")) { s -> db.setStatus(t, r.id, s[0]); render() }
                        "हटाओ" -> { db.delete(t, r.id); render() }
                    }
                }.show(); true
            }
        }
    }

    // ---------------------------------------------------------------- पेमेंट / उधार
    private fun payments() {
        button("+ पैसा मिला (जमा)") { form("पैसा मिला", listOf("ग्राहक का नाम", "फ़ोन", "रकम ₹", "नोट")) { v -> db.add("payments", v[0], v[1], "received", v[2].filter(Char::isDigit).toLongOrNull() ?: 0, v[3]); render() } }
        button("+ उधार दिया") { form("उधार", listOf("ग्राहक का नाम", "फ़ोन", "रकम ₹", "नोट")) { v -> db.add("payments", v[0], v[1], "udhaar", v[2].filter(Char::isDigit).toLongOrNull() ?: 0, v[3]); render() } }
        val rows = db.list("payments", 300)
        val bal = BizRules.udhaarBalance(rows.map { BizRules.Payment(it.a, it.n, it.c == "udhaar") })
        head("बाकी उधार: ${BizRules.rupees(bal.sumOf { it.second })}")
        bal.forEach { (n, v) ->
            val phone = rows.firstOrNull { it.a.trim().equals(n, true) && it.b.isNotBlank() }?.b.orEmpty()
            card(n, "बाकी ${BizRules.rupees(v)}${if (phone.isNotBlank()) " • $phone (दबाएँ = WhatsApp याद दिलाओ)" else ""}").setOnClickListener {
                if (phone.isNotBlank()) waFollowUp(n, phone, "नमस्ते $n जी, आपका ${BizRules.rupees(v)} बाकी है। सुविधा हो तो जमा कर दीजिए। धन्यवाद - ${PersonaCore.OWNER}")
            }
        }
        head("हाल के लेन-देन")
        rows.take(50).forEach { r -> card(r.a, "${if (r.c == "udhaar") "उधार" else "जमा"} ${BizRules.rupees(r.n)}${if (r.d.isNotBlank()) " • ${r.d}" else ""}") }
    }

    // ---------------------------------------------------------------- कॉल-कतार
    private fun queue() {
        val pend = CallQueue.pending(this)
        head("कॉल-कतार: ${pend.size} बाकी${if (CallQueue.running) " • ● चल रही" else ""}")
        text("Excel (.xlsx) या CSV चुनें - पहली पंक्ति में Name / Mobile हो तो अच्छा. कॉल फ़ोन की अपनी SIM से, एक के बाद एक (मुफ़्त).")
        button("Excel / CSV चुनो") { pick() }
        if (CallQueue.running) button("■ कतार रोको") { CallQueue.stop(); render() }
        else button("▶ अभी शुरू करो") { ensureCallPerm { CallQueue.start(this)?.let { toast(it) } ?: toast("कतार शुरू"); render() } }
        button("⏰ समय तय करो (HH:mm)") {
            form("कब शुरू करें?", listOf("समय, जैसे 10:30")) { v ->
                BizRules.atTime(System.currentTimeMillis(), v[0])?.let { at -> CallQueue.schedule(this, at); toast("तय: ${v[0]}") } ?: toast("समय HH:mm में लिखें")
            }
        }
        button("कतार खाली करो") { db.clear("queue"); render() }
        pend.take(100).forEach { r -> card(r.a, r.b) }
        val done = db.list("queue", 50).filter { it.c != "pending" }
        if (done.isNotEmpty()) { head("हो चुकी"); done.forEach { card(it.a, "${it.b} • ${if (it.c == "done") "✓ हुई" else "✗ नहीं लगी"}") } }
    }

    private var afterPerm: (() -> Unit)? = null
    private fun ensureCallPerm(then: () -> Unit) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) then()
        else { afterPerm = then; requestPermissions(arrayOf(Manifest.permission.CALL_PHONE), 72) }
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        @Suppress("DEPRECATION") super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val ok = grantResults.any { it == PackageManager.PERMISSION_GRANTED }
        if (requestCode == 72 && ok) afterPerm?.invoke()
        if (requestCode == 71 && ok) syncCallLog()
        afterPerm = null
    }

    private fun pick() = try {
        @Suppress("DEPRECATION")
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("text/csv", "text/comma-separated-values", "text/plain",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/octet-stream")), RC_PICK)
    } catch (e: Exception) { toast("फ़ाइल चुनने वाला नहीं खुला") }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (requestCode != RC_PICK || resultCode != RESULT_OK) return
        lifecycleScope.launch {
            val n = withContext(Dispatchers.IO) {
                try {
                    val name = uri.lastPathSegment.orEmpty().lowercase()
                    val head = contentResolver.openInputStream(uri)?.use { s -> ByteArray(2).also { s.read(it) } }
                    val isZip = head != null && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()
                    val rows = contentResolver.openInputStream(uri)?.use { s -> if (isZip || name.endsWith(".xlsx")) XlsxRead.rows(s) else ComputerOffice.csv(s.bufferedReader().readText()) }.orEmpty()
                    CallQueue.import(this@BusinessActivity, rows)
                } catch (e: Exception) { DKLog.caught("Business.import", e); -1 }
            }
            toast(if (n < 0) "फ़ाइल नहीं पढ़ पाया" else "$n नंबर कतार में जोड़े"); render()
        }
    }

    private fun waFollowUp(name: String, phone: String, msg: String = BizRules.followUpText(name, PersonaCore.OWNER)) {
        val n = BizRules.waNumber(phone) ?: return toast("नंबर सही नहीं")
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$n?text=" + Uri.encode(msg)))) } catch (e: Exception) { toast("WhatsApp नहीं खुला") }
    }

    // ---------------------------------------------------------------- छोटे हिस्से
    private fun form(title: String, fields: List<String>, done: (List<String>) -> Unit) {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = (16 * dp).toInt(); setPadding(p, p / 2, p, 0) }
        val eds = fields.map { f -> EditText(this).apply { hint = f; setSingleLine(); if (f.contains("₹") || f.contains("फ़ोन")) inputType = if (f.contains("₹")) InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_PHONE }.also { col.addView(it) } }
        AlertDialog.Builder(this).setTitle(title).setView(col).setPositiveButton("सेव") { _, _ ->
            val v = eds.map { it.text.toString().trim() }
            if (v.firstOrNull().isNullOrBlank()) toast("पहला खाना ज़रूरी") else done(v + List(4) { "" })
        }.setNegativeButton("रद्द", null).show()
    }
    private fun head(t: String) = body.addView(TextView(this).apply { text = t; textSize = 16f; setTypeface(typeface, Typeface.BOLD); setTextColor(k.text); setPadding(0, (12 * dp).toInt(), 0, (4 * dp).toInt()) })
    private fun text(t: String) = body.addView(TextView(this).apply { text = t; textSize = 13f; setTextColor(k.sub); setPadding(0, (4 * dp).toInt(), 0, (4 * dp).toInt()) })
    private fun button(t: String, on: () -> Unit) = body.addView(Button(this).apply { text = t; isAllCaps = false; setOnClickListener { on() } }, LinearLayout.LayoutParams(-1, -2))
    private fun card(title: String, sub: String): View {
        val v = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; val p = (12 * dp).toInt(); setPadding(p, p, p, p)
            background = GradientDrawable().apply { cornerRadius = 16 * dp; setColor(k.surface) }
            addView(TextView(context).apply { text = title; textSize = 15f; setTypeface(typeface, Typeface.BOLD); setTextColor(k.text) })
            addView(TextView(context).apply { text = sub; textSize = 13f; setTextColor(k.sub) })
        }
        body.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (8 * dp).toInt() }); return v
    }
    private fun toast(t: String) = UiLang.toast(this, t, 0).show()

    companion object {
        private const val RC_PICK = 7301
        val TABS = listOf("सार", "लीड", "ग्राहक", "ऑर्डर", "उधार / पैसा", "कॉल-कतार")
        fun open(c: Context) = try { c.startActivity(Intent(c, BusinessActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { DKLog.caught("Business.open", e) }
    }
}
