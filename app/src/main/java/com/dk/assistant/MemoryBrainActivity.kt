package com.dk.assistant

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.dk.assistant.plus.FeatureFlags
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 17 दिसंबर 2026 (मालिक का MASTER PROMPT, Module 4): Interactive 3D Memory Brain.
 * हर याद = एक चमकता बिंदु (गोले पर), विषय वाले गुच्छे बीच के दिमाग से जुड़े. उँगली से 360° घुमाओ, दो उँगली से zoom, बिंदु दबाओ = याद पढ़ो / हटाओ.
 * हल्का: सादा Canvas (कोई OpenGL / library नहीं), 200 बिंदु तक, रुकने पर धीरे अपने-आप घूमता; ऊपर Incognito + Auto-Save स्विच.
 */
class MemoryBrainActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(UiFit.tablet(newBase)) }
    private lateinit var brain: BrainGraphView
    private lateinit var info: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dp = resources.displayMetrics.density
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.rgb(6, 10, 24)) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = (14 * dp).toInt(); setPadding(p, p, p, (6 * dp).toInt()) }
        top.addView(TextView(this).apply { text = "DK मेमोरी ब्रेन"; textSize = 21f; setTextColor(Color.WHITE); setTypeface(typeface, android.graphics.Typeface.BOLD) })
        info = TextView(this).apply { textSize = 12f; setTextColor(Color.rgb(160, 190, 230)) }
        top.addView(info)
        fun sw(t: String, key: String) = SwitchCompat(this).apply {
            text = t; textSize = 14f; setTextColor(Color.WHITE); isChecked = FeatureFlags.on(this@MemoryBrainActivity, key)
            setOnCheckedChangeListener { _, on -> FeatureFlags.set(this@MemoryBrainActivity, key, on) }
        }
        top.addView(sw("Incognito (इस दौरान कुछ याद न रखो)", FeatureFlags.INCOGNITO))
        top.addView(sw("Auto-Save (ज़रूरी बातें अपने-आप याद)", FeatureFlags.AUTO_SAVE_MEMORIES))
        root.addView(top)
        brain = BrainGraphView(this) { node -> inspect(node) }
        root.addView(brain, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        load()
    }

    private fun load() {
        val facts = try { Memory.facts(this) } catch (e: Exception) { DKLog.caught("Brain.facts", e); emptyList() }
        brain.setFacts(facts)
        info.text = if (facts.isEmpty()) "अभी कोई याद नहीं. बोलिए: \"याद रखो ...\"" else
            "${facts.size} यादें • ${BrainMath.groups(facts).size} विषय • घुमाओ / zoom / दबाओ"
    }

    private fun inspect(fact: String) {
        AlertDialog.Builder(this).setTitle("याद (${BrainMath.topicOf(fact)})").setMessage(fact)
            .setPositiveButton("ठीक") { _, _ -> }
            .setNegativeButton("हटाओ") { _, _ ->
                try { Memory.removeFact(this, fact) } catch (e: Exception) { DKLog.caught("Brain.remove", e) }
                load()
            }.show()
    }

    companion object {
        fun open(c: Context) = try { c.startActivity(Intent(c, MemoryBrainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { DKLog.caught("Brain.open", e) }
    }
}

/** 3D गणित (Android नहीं) = JVM test */
object BrainMath {
    const val MAX_NODES = 200
    data class P3(val x: Double, val y: Double, val z: Double)
    data class P2(val x: Float, val y: Float, val depth: Double, val scale: Float)

    private val TOPICS = linkedMapOf(
        "परिवार" to Regex("(?i)मम्मी|पापा|माँ|पिता|भाई|बहन|पत्नी|बेटा|बेटी|family|wife|mother|father|brother|sister"),
        "काम" to Regex("(?i)काम|ऑफिस|दुकान|बिज़नेस|business|office|work|client|ग्राहक|customer|meeting"),
        "सेहत" to Regex("(?i)दवा|डॉक्टर|सेहत|health|medicine|doctor|gym|diet"),
        "पसंद" to Regex("(?i)पसंद|favourite|favorite|like|गाना|song|खाना|food|movie"),
        "तारीख़ें" to Regex("(?i)जन्मदिन|birthday|anniversary|तारीख|date|\\d{1,2}\\s*(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec|जनवरी|फ़रवरी|मार्च)"),
        "जगह / पैसे" to Regex("(?i)पता|address|शहर|city|पैसे|रुपये|₹|bank|udhaar|उधार"),
    )
    fun topicOf(f: String): String = TOPICS.entries.firstOrNull { it.value.containsMatchIn(f) }?.key ?: "बाकी"
    fun groups(facts: List<String>): Map<String, List<String>> = facts.take(MAX_NODES).groupBy { topicOf(it) }

    /** गोले पर बराबर फैले [n] बिंदु (Fibonacci) */
    fun sphere(n: Int, r: Double = 1.0): List<P3> {
        if (n <= 0) return emptyList()
        val golden = Math.PI * (3 - sqrt(5.0))
        return (0 until n).map { i ->
            val y = if (n == 1) 0.0 else 1 - (i / (n - 1.0)) * 2
            val rad = sqrt(1 - y * y); val th = golden * i
            P3(cos(th) * rad * r, y * r, sin(th) * rad * r)
        }
    }

    fun rotate(p: P3, yaw: Double, pitch: Double): P3 {
        val x1 = p.x * cos(yaw) + p.z * sin(yaw); val z1 = -p.x * sin(yaw) + p.z * cos(yaw)
        val y2 = p.y * cos(pitch) - z1 * sin(pitch); val z2 = p.y * sin(pitch) + z1 * cos(pitch)
        return P3(x1, y2, z2)
    }

    /** perspective: पास वाला (z बड़ा) बड़ा दिखे */
    fun project(p: P3, cx: Float, cy: Float, radiusPx: Float, zoom: Float, camera: Double = 3.0): P2 {
        val s = (camera / (camera - p.z)).toFloat() * zoom
        return P2(cx + (p.x * radiusPx * s).toFloat(), cy + (p.y * radiusPx * s).toFloat(), p.z, s)
    }

    /** सबसे पास (और सामने वाला) बिंदु, [maxPx] के अंदर */
    fun hit(pts: List<P2>, x: Float, y: Float, maxPx: Float): Int? =
        pts.indices.filter { val dx = pts[it].x - x; val dy = pts[it].y - y; dx * dx + dy * dy <= maxPx * maxPx }
            .maxByOrNull { pts[it].depth }
}

class BrainGraphView(c: Context, private val onTap: (String) -> Unit) : View(c) {
    private data class Node(val fact: String, val topic: String, val base: BrainMath.P3, val color: Int)
    private var nodes = emptyList<Node>()
    private var hubs = emptyList<Pair<String, BrainMath.P3>>()
    private var yaw = 0.0; private var pitch = -0.25; private var zoom = 1f
    private var lastX = 0f; private var lastY = 0f; private var dragged = false; private var touchAt = 0L
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.2f }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER }
    private val dp = resources.displayMetrics.density
    private val palette = intArrayOf(0xFF38BDF8.toInt(), 0xFFF472B6.toInt(), 0xFF34D399.toInt(), 0xFFFBBF24.toInt(), 0xFFA78BFA.toInt(), 0xFFF87171.toInt(), 0xFF94A3B8.toInt())
    private var proj = emptyList<BrainMath.P2>()

    private val scaler = ScaleGestureDetector(c, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean { zoom = (zoom * d.scaleFactor).coerceIn(0.5f, 3f); dragged = true; invalidate(); return true }
    })

    fun setFacts(facts: List<String>) {
        val g = BrainMath.groups(facts)
        val hubPts = BrainMath.sphere(g.size, 0.45)
        val all = BrainMath.sphere(g.values.sumOf { it.size }, 1.0)
        var i = 0
        hubs = g.keys.mapIndexed { hi, t -> t to hubPts[hi] }
        nodes = g.entries.flatMapIndexed { gi, (t, l) -> l.map { f -> Node(f, t, all[i++], palette[gi % palette.size]) } }
        invalidate()
    }

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2; val cy = h / 2; val r = minOf(w, h) * 0.38f
        val now = System.currentTimeMillis()
        if (!dragged || now - touchAt > 2500) yaw += 0.006           // रुकने पर धीरे 360° घूमता
        val hubP = hubs.map { (t, p) -> t to BrainMath.project(BrainMath.rotate(p, yaw, pitch), cx, cy, r, zoom) }
        val center = BrainMath.project(BrainMath.P3(0.0, 0.0, 0.0), cx, cy, r, zoom)
        proj = nodes.map { BrainMath.project(BrainMath.rotate(it.base, yaw, pitch), cx, cy, r, zoom) }
        // किनारे: दिमाग -> विषय -> याद
        hubP.forEach { (_, p) -> edge.color = Color.argb(90, 120, 170, 255); cv.drawLine(center.x, center.y, p.x, p.y, edge) }
        nodes.forEachIndexed { i, n -> hubP.firstOrNull { it.first == n.topic }?.second?.let { hp ->
            val a = (40 + 60 * ((proj[i].depth + 1) / 2)).toInt(); edge.color = Color.argb(a, Color.red(n.color), Color.green(n.color), Color.blue(n.color))
            cv.drawLine(hp.x, hp.y, proj[i].x, proj[i].y, edge)
        } }
        dot.color = 0xFF60A5FA.toInt(); cv.drawCircle(center.x, center.y, 16 * dp * zoom, dot)
        label.textSize = 12 * dp; cv.drawText("DK", center.x, center.y + 4 * dp, label)
        nodes.indices.sortedBy { proj[it].depth }.forEach { i ->
            val p = proj[i]; val a = (110 + 145 * ((p.depth + 1) / 2)).toInt().coerceIn(0, 255)
            dot.color = Color.argb(a, Color.red(nodes[i].color), Color.green(nodes[i].color), Color.blue(nodes[i].color))
            cv.drawCircle(p.x, p.y, 5 * dp * p.scale, dot)
        }
        hubP.forEach { (t, p) -> dot.color = Color.argb(220, 255, 255, 255); cv.drawCircle(p.x, p.y, 7 * dp * zoom, dot); label.textSize = 11 * dp; cv.drawText(t, p.x, p.y - 10 * dp, label) }
        if (nodes.isEmpty()) { label.textSize = 15 * dp; cv.drawText("कोई याद नहीं", cx, cy + 50 * dp, label) }
        postInvalidateDelayed(33)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        scaler.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { lastX = e.x; lastY = e.y; dragged = false; touchAt = System.currentTimeMillis() }
            MotionEvent.ACTION_MOVE -> if (e.pointerCount == 1 && !scaler.isInProgress) {
                val dx = e.x - lastX; val dy = e.y - lastY
                if (dx * dx + dy * dy > 16) dragged = true
                yaw += dx / (width.coerceAtLeast(1)) * Math.PI * 2; pitch = (pitch + dy / height.coerceAtLeast(1) * Math.PI).coerceIn(-1.4, 1.4)
                lastX = e.x; lastY = e.y; touchAt = System.currentTimeMillis(); invalidate()
            }
            MotionEvent.ACTION_UP -> { touchAt = System.currentTimeMillis(); if (!dragged) BrainMath.hit(proj, e.x, e.y, 22 * dp)?.let { onTap(nodes[it].fact) } ?: performClick() }
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }
}
