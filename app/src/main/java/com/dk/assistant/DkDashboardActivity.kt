package com.dk.assistant

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * 17 दिसंबर 2026 (मालिक का MASTER PROMPT, Module 4): DK का एक डैशबोर्ड - 5 टैब:
 *  1. एजेंट (Virtual Office: हर एजेंट की मेज़ + List view)  2. काम (Task Manager: चलते + पुराने)
 *  3. फ़ाइलें (DK की बनाई फ़ाइलें - खोलो / भेजो)  4. Session Recap (आज क्या हुआ)  5. Live System Monitor (RAM / CPU / बैटरी, हर 2 s).
 * हल्का: सादे View, कोई library नहीं; स्क्रीन बंद (onPause) = ताज़ा करना बंद.
 */
class DkDashboardActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(UiFit.tablet(newBase)) }

    private val k get() = com.dk.assistant.ui.ClayTheme.t
    private val dp get() = resources.displayMetrics.density
    private lateinit var body: LinearLayout
    private var tab = 0
    private var listView = false
    private val ui = Handler(Looper.getMainLooper())
    private var lastCpu = 0L; private var lastWall = 0L
    private val tick = object : Runnable {
        override fun run() {
            if (tab == 0 || tab == 1 || tab == 4) render()
            ui.postDelayed(this, 2000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tab = intent.getIntExtra(EXTRA_TAB, 0).coerceIn(0, TABS.size - 1)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(k.bg); val p = (14 * dp).toInt(); setPadding(p, p, p, p) }
        root.addView(TextView(this).apply { text = "DK डैशबोर्ड"; textSize = 22f; setTypeface(typeface, Typeface.BOLD); setTextColor(k.text) })
        root.addView(TextView(this).apply { text = "Owner: ${PersonaCore.OWNER}"; textSize = 12f; setTextColor(k.sub) })
        val tabs = android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val tabRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        TABS.forEachIndexed { i, t -> tabRow.addView(Button(this).apply {
            text = t; isAllCaps = false; textSize = 13f; stateListAnimator = null
            setOnClickListener { tab = i; render() }; tag = "tab$i"
        }, LinearLayout.LayoutParams(-2, (44 * dp).toInt()).apply { rightMargin = (6 * dp).toInt() }) }
        tabs.addView(tabRow); root.addView(tabs, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (10 * dp).toInt() })
        val scroll = ScrollView(this)
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, (10 * dp).toInt(), 0, (30 * dp).toInt()) }
        scroll.addView(body); root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        render()
    }

    override fun onResume() { super.onResume(); ui.removeCallbacks(tick); ui.postDelayed(tick, 2000) }
    override fun onPause() { super.onPause(); ui.removeCallbacks(tick) }

    private fun render() {
        for (i in TABS.indices) window.decorView.findViewWithTag<Button>("tab$i")?.let { b ->
            b.background = GradientDrawable().apply { cornerRadius = 22 * dp; if (i == tab) setColor(k.accent) else { setColor(k.surface); setStroke((1 * dp).toInt(), k.sub) } }
            b.setTextColor(if (i == tab) k.onAccent else k.text)
        }
        body.removeAllViews()
        try {
            when (tab) { 0 -> agents(); 1 -> tasks(); 2 -> files(); 3 -> recap(); else -> monitor() }
        } catch (e: Exception) { DKLog.caught("Dashboard.render", e); line("कुछ गड़बड़: ${e.message}") }
    }

    // ---------------------------------------------------------------- 1. एजेंट
    private fun agents() {
        val jobs = TaskStatus.all()
        row(btn(if (listView) "Virtual Office देखो" else "List view देखो") { listView = !listView; render() })
        val desks = DashboardRules.desks(jobs.map { DashboardRules.JobLite(it.key, it.active, it.last, it.who) })
        if (listView) {
            desks.forEach { d -> card("${d.icon}  ${d.name}", "${if (d.busy) "● काम पर" else "○ खाली"}${if (d.last.isNotBlank()) "\n${d.last}" else ""}\n${d.role}") }
        } else {
            val g = GridLayout(this).apply { columnCount = 2 }
            desks.forEach { d ->
                g.addView(TextView(this).apply {
                    text = "${d.icon}\n${d.name}\n${if (d.busy) "● काम पर" else "○ खाली"}" + if (d.busy && d.last.isNotBlank()) "\n${d.last.take(60)}" else ""
                    gravity = Gravity.CENTER; textSize = 14f; setTextColor(k.text)
                    val p = (12 * dp).toInt(); setPadding(p, p, p, p)
                    background = GradientDrawable().apply { cornerRadius = 18 * dp; setColor(k.surface); setStroke((2 * dp).toInt(), if (d.busy) k.accent else k.sub) }
                }, GridLayout.LayoutParams().apply {
                    width = 0; height = (130 * dp).toInt(); columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    val m = (5 * dp).toInt(); setMargins(m, m, m, m)
                })
            }
            body.addView(g, LinearLayout.LayoutParams(-1, -2))
        }
        val other = jobs.filter { j -> desks.none { j.key in it.keys } && j.active }
        other.forEach { card("⚙ ${it.who}", it.last.ifBlank { it.task }) }
        hintLine("बोलने का तरीका (Setting → Voice & Persona): ${if (AgentSpeak.everyStep(this)) "हर कदम बोलो" else "सिर्फ़ आख़िरी नतीजा (Bubble)"}")
    }

    // ---------------------------------------------------------------- 2. काम
    private fun tasks() {
        val live = TaskStatus.all().filter { it.active }
        header("अभी चल रहे (${live.size})")
        if (live.isEmpty()) line("अभी कोई काम नहीं चल रहा.")
        live.forEach { card("● ${it.who}", TaskStatus.line(it)) }
        val old = TaskHistory.all(this)
        header("पिछले काम (${old.size})")
        if (old.isEmpty()) line("अभी तक कोई काम नहीं.")
        old.take(40).forEach { card(it.who, TaskHistory.line(it)) }
    }

    // ---------------------------------------------------------------- 3. फ़ाइलें
    private fun files() {
        val l = ComputerTools.list(this)
        header("DK की फ़ाइलें (${l.size})")
        if (l.isEmpty()) line("अभी कोई फ़ाइल नहीं. बोलिए: \"100 ग्राहकों का Excel बनाओ\".")
        l.take(100).forEach { f ->
            val v = card("📄 ${f.name}", "${DashboardRules.size(f.length())} • ${java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale.US).format(java.util.Date(f.lastModified()))}  (दबाएँ = खोलो, देर तक = भेजो)")
            v.setOnClickListener { try { ComputerTools.open(this, f) } catch (e: Exception) { UiLang.toast(this, "नहीं खुली: ${e.message}", 0).show() } }
            v.setOnLongClickListener { try { ComputerTools.share(this, f) } catch (e: Exception) { Quiet.note(e) }; true }
        }
    }

    // ---------------------------------------------------------------- 4. Session Recap
    private fun recap() {
        val start = DashboardRules.dayStart(System.currentTimeMillis())
        val today = TaskHistory.all(this).filter { it.started >= start }
        header("आज का सार")
        line(DashboardRules.recap(today.map { it.who }, today.count { it.state.contains("पूरा") || it.state.contains("हो गया") }, Memory.facts(this).size,
            ComputerTools.list(this).count { it.lastModified() >= start }, PersonaCore.current.displayName))
        today.take(20).forEach { card(it.who, TaskHistory.line(it)) }
    }

    // ---------------------------------------------------------------- 5. System Monitor
    private fun monitor() {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val used = mi.totalMem - mi.availMem
        val b = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val lvl = b?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1; val sc = b?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val temp = (b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
        val charging = (b?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1).let { it == BatteryManager.BATTERY_STATUS_CHARGING || it == BatteryManager.BATTERY_STATUS_FULL }
        val cpuNow = android.os.Process.getElapsedCpuTime(); val wall = SystemClock.elapsedRealtime()
        val cores = Runtime.getRuntime().availableProcessors()
        val dkCpu = DashboardRules.cpuPct(cpuNow - lastCpu, wall - lastWall, cores, lastWall > 0)
        lastCpu = cpuNow; lastWall = wall
        val heap = Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }
        header("Live System Monitor (हर 2 सेकंड)")
        card("RAM", "${DashboardRules.size(used)} / ${DashboardRules.size(mi.totalMem)} इस्तेमाल (${DashboardRules.pct(used, mi.totalMem)}%)${if (mi.lowMemory) "  ⚠ कम मेमोरी" else ""}\n" + DashboardRules.bar(DashboardRules.pct(used, mi.totalMem)))
        card("CPU", "$cores cores • DK का हिस्सा: ${dkCpu?.let { "$it%" } ?: "नाप रहा…"}\n" + DashboardRules.bar(dkCpu ?: 0))
        card("बैटरी", "${if (lvl >= 0) lvl * 100 / sc.coerceAtLeast(1) else -1}% • ${temp}°C • ${if (charging) "चार्ज हो रहा" else "चार्ज नहीं"}\n" + DashboardRules.bar(if (lvl >= 0) lvl * 100 / sc.coerceAtLeast(1) else 0))
        card("DK ऐप", "Java heap: ${DashboardRules.size(heap)} • persona: ${PersonaCore.current.displayName}")
        hintLine("Android दूसरे ऐप्स का CPU नहीं दिखाने देता - इसलिए CPU में सिर्फ़ DK का हिस्सा.")
    }

    // ---------------------------------------------------------------- छोटे हिस्से
    private fun header(t: String) = body.addView(TextView(this).apply { text = t; textSize = 16f; setTypeface(typeface, Typeface.BOLD); setTextColor(k.text); setPadding(0, (12 * dp).toInt(), 0, (4 * dp).toInt()) })
    private fun line(t: String) = body.addView(TextView(this).apply { text = t; textSize = 14f; setTextColor(k.text); setPadding(0, (4 * dp).toInt(), 0, (4 * dp).toInt()) })
    private fun hintLine(t: String) = body.addView(TextView(this).apply { text = t; textSize = 12f; setTextColor(k.sub); setPadding(0, (10 * dp).toInt(), 0, 0) })
    private fun card(title: String, sub: String): View {
        val v = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; val p = (12 * dp).toInt(); setPadding(p, p, p, p)
            background = GradientDrawable().apply { cornerRadius = 16 * dp; setColor(k.surface) }
            addView(TextView(context).apply { text = title; textSize = 15f; setTypeface(typeface, Typeface.BOLD); setTextColor(k.text) })
            addView(TextView(context).apply { text = sub; textSize = 13f; setTextColor(k.sub); typeface = if (sub.contains('█') || sub.contains('░')) Typeface.MONOSPACE else Typeface.DEFAULT })
        }
        body.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (8 * dp).toInt() })
        return v
    }
    private fun btn(t: String, on: () -> Unit) = Button(this).apply { text = t; isAllCaps = false; setOnClickListener { on() } }
    private fun row(v: View) = body.addView(v, LinearLayout.LayoutParams(-1, -2))

    companion object {
        const val EXTRA_TAB = "tab"
        val TABS = listOf("एजेंट", "काम", "फ़ाइलें", "Recap", "System")
        fun open(c: Context, tab: Int = 0) = try {
            c.startActivity(Intent(c, DkDashboardActivity::class.java).putExtra(EXTRA_TAB, tab).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { DKLog.caught("Dashboard.open", e) }
    }
}

/** डैशबोर्ड के फ़ैसले (Android नहीं) = JVM test */
object DashboardRules {
    data class JobLite(val key: String, val active: Boolean, val last: String, val who: String)
    data class Desk(val icon: String, val name: String, val role: String, val keys: Set<String>, val busy: Boolean, val last: String)

    private data class D(val icon: String, val name: String, val role: String, val keys: Set<String>)
    private val DESKS = listOf(
        D("🌐", "Browser Agent", "वेब खोलना, फ़ॉर्म, YouTube / Chrome", setOf(TaskStatus.PC, "browser")),
        D("💻", "Coder Agent", "कोड, GitHub PR, build", setOf(TaskStatus.CODER, "seven")),
        D("🔎", "Research Agent", "खोज, रिपोर्ट, insights", setOf("insights", "research")),
        D("💬", "WhatsApp Agent", "संदेश, फ़ाइल, follow-up", setOf("wa", "whatsapp", "aitalk")),
        D("🧠", "Memory Agent", "याद रखना, याद दिलाना", setOf("memory")),
        D("✈", "Telegram Agent", "रिमोट कंट्रोल (Telegram bot)", setOf("telegram")),
        D("📞", "Phone / Call Agent", "कॉल, कॉल-कतार", setOf("call", "callq")),
    )

    fun desks(jobs: List<JobLite>): List<Desk> = DESKS.map { d ->
        val j = jobs.filter { it.key in d.keys }.let { l -> l.firstOrNull { it.active } ?: l.firstOrNull() }
        Desk(d.icon, d.name, d.role, d.keys, j?.active == true, j?.last.orEmpty())
    }

    fun pct(part: Long, total: Long): Int = if (total <= 0) 0 else ((part * 100) / total).toInt().coerceIn(0, 100)

    /** [cpuMs] प्रोसेस CPU समय, [wallMs] असली समय, सब cores में बँटा */
    fun cpuPct(cpuMs: Long, wallMs: Long, cores: Int, valid: Boolean): Int? =
        if (!valid || wallMs <= 0) null else ((cpuMs * 100.0) / (wallMs * cores.coerceAtLeast(1))).toInt().coerceIn(0, 100)

    fun bar(p: Int, width: Int = 20): String { val n = (p.coerceIn(0, 100) * width) / 100; return "█".repeat(n) + "░".repeat(width - n) + " $p%" }

    fun size(b: Long): String = when {
        b >= 1L shl 30 -> String.format(java.util.Locale.US, "%.1f GB", b / (1024.0 * 1024 * 1024))
        b >= 1L shl 20 -> String.format(java.util.Locale.US, "%.1f MB", b / (1024.0 * 1024))
        b >= 1024 -> "${b / 1024} KB"
        else -> "$b B"
    }

    fun dayStart(now: Long, tz: java.util.TimeZone = java.util.TimeZone.getDefault()): Long =
        java.util.Calendar.getInstance(tz).apply { timeInMillis = now; set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis

    fun recap(whos: List<String>, done: Int, facts: Int, files: Int, persona: String): String {
        val top = whos.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(3).joinToString { "${it.key} (${it.value})" }
        return "आज ${whos.size} काम (${done} पूरे)" + (if (top.isNotBlank()) " • सबसे ज़्यादा: $top" else "") +
            "\n$files नई फ़ाइल • $facts बातें याद • अभी किरदार: $persona"
    }
}
