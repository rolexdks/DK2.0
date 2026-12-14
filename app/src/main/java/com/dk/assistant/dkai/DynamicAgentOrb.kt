package com.dk.assistant.dkai

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import com.dk.assistant.AgentState
import com.dk.assistant.PersonaType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/**
 * 14 दिसंबर 2026 (मालिक, "Dynamic Multi-Agent Home Orb"): होम स्क्रीन का बीच वाला एक ही orb, जो अभी के किरदार
 * ([AgentState.activeAgentState]) के हिसाब से बदलता है - हर किरदार का रंग + बनावट [OrbThemeConfig] से.
 *
 * किरदार बदले = पुराना orb धीरे घुलता + छोटा (1 → 0.75), नया उभरता + बड़ा (0.75 → 1) हल्की धड़कन के साथ,
 * ~[OrbThemeConfig.MORPH_MS] में. आवाज़ ([level]) और हालत ([call]: सुनना / सोचना / बोलना / शांत) पर हिलता है.
 *
 * Compose नहीं: ऐप में Compose है ही नहीं, जोड़ना भारी (>1MB, AGENTS.md मना). यह सीधा Canvas View
 * (hardware-accelerated, हर frame कोई नई चीज़ नहीं बनती - gradient पहले से बने, सिर्फ़ matrix बदलता), [DkaiAnimView]
 * जैसा: दिखे तभी चले.
 */
class DynamicAgentOrb(c: Context) : DkaiAnimView(c) {
    /** अभी कौन सा किरदार (test में बदल सकते हैं) */
    var agent: () -> PersonaType = { AgentState.activeAgentState.value }
    /** कॉल की हालत: -1 = कुछ नहीं, [FluidOrbView.LISTEN] / [FluidOrbView.THINK] / [FluidOrbView.SPEAK] */
    var call: () -> Int = { -1 }
    /** समय (ms) - test में बदल सकते हैं */
    var clock: () -> Long = { SystemClock.uptimeMillis() }
    /** बदलाव पूरा होने पर (होम स्क्रीन फिर से तय करे कि यही orb दिखे या DK वाला पुराना) */
    var onSettled: (() -> Unit)? = null

    private var from: PersonaType? = null
    private var to: PersonaType? = null
    private var morphAt = 0L

    /** अभी दिख रहा किरदार (बदलाव के बीच = नया) */
    val shown: PersonaType? get() = to
    /** 0..1 बदलाव कितना हुआ (1 = पूरा / कोई बदलाव नहीं) */
    val morphProgress: Float get() = if (from == null) 1f else ((clock() - morphAt).toFloat() / OrbThemeConfig.MORPH_MS).coerceIn(0f, 1f)
    val morphing: Boolean get() = from != null && morphProgress < 1f

    /**
     * अभी का किरदार देखो; बदला = बदलाव शुरू. छुपे रहते भी होम स्क्रीन बुलाती है - ताकि DK से Friday बनते ही
     * पहला frame DK वाले orb से घुलना शुरू करे (पहली बार = सीधा, कोई बदलाव नहीं).
     */
    fun sync(): PersonaType {
        val now = try { agent() } catch (_: Exception) { PersonaType.DK }
        val cur = to
        if (cur == null) to = now
        else if (now != cur) { from = cur; to = now; morphAt = clock() }
        return now
    }

    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    private val mx = Matrix()
    /** हर किरदार के gradient (त्रिज्या 1, बीच 0,0) - एक बार बने, फिर सिर्फ़ matrix */
    private val halos = HashMap<PersonaType, Shader>()
    private val cores = HashMap<PersonaType, Shader>()

    private fun halo(t: OrbThemeConfig) = halos.getOrPut(t.agent) {
        RadialGradient(0f, 0f, 1f, intArrayOf(a(t.primary, 0x66), a(t.secondary, 0x22), 0), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    }

    private fun core(t: OrbThemeConfig) = cores.getOrPut(t.agent) {
        when (t.style) {
            OrbStyle.TENDRILS -> RadialGradient(0f, 0f, 1f, intArrayOf(t.secondary, t.secondary, t.primary), floatArrayOf(0f, 0.62f, 1f), Shader.TileMode.CLAMP)
            OrbStyle.ARCS -> RadialGradient(0f, 0f, 1f, intArrayOf(Color.WHITE, t.primary, t.secondary), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
            else -> RadialGradient(0f, 0f, 1f, intArrayOf(Color.WHITE, t.primary, t.secondary), floatArrayOf(0f, 0.3f, 1f), Shader.TileMode.CLAMP)
        }
    }

    private fun place(s: Shader, cx: Float, cy: Float, r: Float): Shader {
        mx.setScale(r, r); mx.postTranslate(cx, cy); s.setLocalMatrix(mx); return s
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        step()
        val now = sync()
        val p = morphProgress
        val cx = width / 2f; val cy = height / 2f
        val base = min(width, height) / 2f
        if (base <= 0f) { again(); return }
        val t = secs()
        val state = try { call() } catch (_: Exception) { -1 }
        val f = from
        if (f != null && p < 1f) {
            // पुराना: घुलता + सिकुड़ता; नया: उभरता + 0.75 → 1 + हल्की धड़कन (sin)
            layer(canvas, OrbThemeConfig.of(f), 1f - p, 1f - 0.25f * p, cx, cy, base, t, state)
            val pulse = 0.75f + 0.25f * p + 0.08f * sin(PI.toFloat() * p)
            layer(canvas, OrbThemeConfig.of(to ?: now), p, pulse, cx, cy, base, t, state)
        } else {
            if (f != null) { from = null; onSettled?.let { cb -> main.post { cb() } } }
            draw(canvas, OrbThemeConfig.of(to ?: now), cx, cy, base, t, state, 255)
        }
        again()
    }

    private fun layer(c: Canvas, th: OrbThemeConfig, alpha: Float, scale: Float, cx: Float, cy: Float, base: Float, t: Float, state: Int) {
        val al = (alpha.coerceIn(0f, 1f) * 255).toInt()
        if (al <= 2) return
        val save = c.save()
        c.scale(scale, scale, cx, cy)
        draw(c, th, cx, cy, base, t, state, al)
        c.restoreToCount(save)
    }

    /** एक किरदार का orb ([al] = कुल पारदर्शिता 0..255) */
    private fun draw(c: Canvas, th: OrbThemeConfig, cx: Float, cy: Float, base: Float, t: Float, state: Int, al: Int) {
        val speaking = state == FluidOrbView.SPEAK || (state < 0 && active() && lv > 0.05f)
        val listening = state == FluidOrbView.LISTEN
        val thinking = state == FluidOrbView.THINK
        val breath = 0.5f + 0.5f * sin(2f * PI.toFloat() * th.pulseHz * t)
        val r = base * (0.5f + 0.03f * breath + th.react * lv + if (listening) 0.02f else 0f)
        // बाहर की चमक
        glow.shader = place(halo(th), cx, cy, base * 0.98f); glow.alpha = al
        c.drawCircle(cx, cy, base * 0.98f, glow)
        when (th.style) {
            OrbStyle.PLASMA -> plasma(c, th, cx, cy, r, t, speaking, al)
            OrbStyle.RINGS -> rings(c, th, cx, cy, r, t, speaking || thinking, al)
            OrbStyle.TENDRILS -> tendrils(c, th, cx, cy, r, t, speaking, al)
            OrbStyle.HUD -> hud(c, th, cx, cy, r, t, speaking, al)
            OrbStyle.ARCS -> arcs(c, th, cx, cy, r, t, speaking, al)
        }
    }

    // DK: बहता गोला + शांत लहरें
    private fun plasma(c: Canvas, th: OrbThemeConfig, cx: Float, cy: Float, r: Float, t: Float, speaking: Boolean, al: Int) {
        if (speaking) {
            line.strokeWidth = r * 0.025f
            for (i in 0 until 3) {
                val k = ((t * 0.5f + i / 3f) % 1f)
                line.color = a(th.primary, ((1f - k) * 150 * al / 255).toInt())
                c.drawCircle(cx, cy, r * (1.02f + 0.45f * k), line)
            }
        }
        blob(cx, cy, r, t, 6, 0.035f + lv * 0.05f, 0.9f)
        fill.shader = place(core(th), cx - r * 0.25f, cy - r * 0.3f, r * 1.5f); fill.alpha = al
        c.drawPath(path, fill)
        // अंदर घूमती प्लाज़्मा धारियाँ
        line.strokeWidth = r * 0.03f
        for (i in 0 until 4) {
            val ang = t * (0.4f + i * 0.15f) + i * 1.6f
            line.color = a(if (i % 2 == 0) th.primary else Color.WHITE, 70 * al / 255)
            val rr = r * (0.35f + 0.12f * i)
            c.drawArc(cx - rr, cy - rr, cx + rr, cy + rr, deg(ang), 70f + 30f * sin(t + i), false, line)
        }
    }

    // Friday: तेज़ घूमते छल्ले + तीखा core + फुर्तीली धड़कन
    private fun rings(c: Canvas, th: OrbThemeConfig, cx: Float, cy: Float, r: Float, t: Float, busy: Boolean, al: Int) {
        val snap = floor((t * th.pulseHz * 2f) % 2f)   // झटके वाली (step) धड़कन
        val coreR = r * (0.38f + 0.05f * snap + 0.15f * lv)
        fill.shader = place(core(th), cx, cy, coreR); fill.alpha = al
        c.drawCircle(cx, cy, coreR, fill)
        val speed = th.spin * (if (busy) 1.8f else 1f)
        for (i in 0 until 3) {
            val save = c.save()
            c.rotate(deg(2f * PI.toFloat() * speed * t * (if (i % 2 == 0) 1f else -1.3f)) + i * 60f, cx, cy)
            val rx = r * (0.95f + i * 0.14f); val ry = rx * (0.32f + 0.12f * i)
            line.strokeWidth = r * 0.03f
            line.color = a(if (i == 1) th.secondary else th.primary, 210 * al / 255)
            c.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, line)
            fill.shader = null; fill.color = a(Color.WHITE, al)
            c.drawCircle(cx + rx, cy, r * 0.035f, fill)
            c.restoreToCount(save)
        }
        line.strokeWidth = r * 0.012f; line.color = a(th.secondary, 120 * al / 255)
        c.drawCircle(cx, cy, r * 1.5f, line)
    }

    // Venom: काला core, बैंगनी नसें, बेचैन किनारा + तंतु
    private fun tendrils(c: Canvas, th: OrbThemeConfig, cx: Float, cy: Float, r: Float, t: Float, speaking: Boolean, al: Int) {
        val throb = 0.5f + 0.5f * sin(2f * PI.toFloat() * th.pulseHz * t).let { it * it * it }
        val rr = r * (1f + 0.06f * throb)
        // तंतु
        line.strokeWidth = r * 0.05f
        val n = 9
        for (i in 0 until n) {
            val a0 = i * 2f * PI.toFloat() / n + 0.3f * sin(t * 0.7f + i)
            val len = rr * (0.25f + 0.2f * (0.5f + 0.5f * sin(t * 1.3f + i * 2.1f)) + (if (speaking) 0.2f * lv else 0f))
            path.reset()
            path.moveTo(cx + cos(a0) * rr * 0.85f, cy + sin(a0) * rr * 0.85f)
            val bend = a0 + 0.5f * sin(t * 1.1f + i * 1.7f)
            path.quadTo(cx + cos(bend) * (rr + len * 0.6f), cy + sin(bend) * (rr + len * 0.6f),
                cx + cos(a0 + 0.25f) * (rr + len), cy + sin(a0 + 0.25f) * (rr + len))
            line.color = a(th.primary, 170 * al / 255)
            c.drawPath(path, line)
        }
        blob(cx, cy, rr, t * 1.6f, 7, 0.07f + 0.08f * lv, 1f)
        fill.shader = place(core(th), cx, cy, rr * 1.08f); fill.alpha = al
        c.drawPath(path, fill)
        // बैंगनी नसें
        line.strokeWidth = r * 0.012f
        for (i in 0 until 6) {
            val a0 = i * 1.05f + 0.15f * sin(t * 0.5f + i)
            path.reset()
            path.moveTo(cx + cos(a0) * rr * 0.15f, cy + sin(a0) * rr * 0.15f)
            path.quadTo(cx + cos(a0 + 0.4f) * rr * 0.5f, cy + sin(a0 + 0.4f) * rr * 0.5f, cx + cos(a0 + 0.1f) * rr * 0.85f, cy + sin(a0 + 0.1f) * rr * 0.85f)
            line.color = a(th.primary, ((60 + 60 * throb) * al / 255).toInt())
            c.drawPath(path, line)
        }
    }

    // Jarvis: Arc-Reactor HUD छल्ले (उल्टी दिशा), बारीक निशान, waveform
    private fun hud(c: Canvas, th: OrbThemeConfig, cx: Float, cy: Float, r: Float, t: Float, speaking: Boolean, al: Int) {
        val coreR = r * (0.34f + 0.1f * lv)
        fill.shader = place(core(th), cx, cy, coreR); fill.alpha = al
        c.drawCircle(cx, cy, coreR, fill)
        val segs = intArrayOf(6, 12, 3)
        for (i in 0 until 3) {
            val rr = r * (0.55f + 0.27f * i)
            val dir = if (i % 2 == 0) 1f else -1f
            val rot = deg(2f * PI.toFloat() * th.spin * t * dir * (1f + 0.4f * i))
            val n = segs[i]; val sweep = 360f / n
            line.strokeWidth = r * (0.07f - 0.015f * i)
            line.color = a(if (i == 1) th.secondary else th.primary, 220 * al / 255)
            for (s in 0 until n) c.drawArc(cx - rr, cy - rr, cx + rr, cy + rr, rot + s * sweep, sweep * 0.72f, false, line)
        }
        // बारीक निशान (बाहरी)
        val tr = r * 1.42f
        line.strokeWidth = r * 0.012f; line.color = a(th.secondary, 170 * al / 255)
        val off = -t * th.spin * 2f * PI.toFloat()
        for (k in 0 until 60) {
            val ang = off + k * (2f * PI.toFloat() / 60)
            val l = if (k % 5 == 0) 0.1f else 0.05f
            c.drawLine(cx + cos(ang) * tr, cy + sin(ang) * tr, cx + cos(ang) * tr * (1f - l), cy + sin(ang) * tr * (1f - l), line)
        }
        // तकनीकी waveform (बोलते समय तेज़)
        val amp = r * (0.04f + (if (speaking) 0.18f * lv + 0.04f else 0f))
        path.reset()
        val w = coreR * 1.6f
        for (k in 0..40) {
            val x = cx - w / 2 + w * k / 40f
            val y = cy + amp * sin(k * 0.9f + t * 9f) * (if (k % 4 == 0) 1.6f else 1f)
            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        line.strokeWidth = r * 0.02f; line.color = a(Color.WHITE, 200 * al / 255)
        c.drawPath(path, line)
    }

    // Ultron: लाल core + बिजली के चाप + glitch
    private fun arcs(c: Canvas, th: OrbThemeConfig, cx: Float, cy: Float, r: Float, t: Float, speaking: Boolean, al: Int) {
        val tick = floor(t * 14f).toInt()
        val glitch = (hash(tick) % 11) == 0
        val gx = if (glitch) r * 0.04f * (if (tick % 2 == 0) 1 else -1) else 0f
        val flick = if (glitch) 0.6f else 1f
        val spike = 0.5f + 0.5f * abs(sin(2f * PI.toFloat() * th.pulseHz * t))
        val coreR = r * (0.5f + 0.06f * spike + 0.14f * lv)
        // बिजली के चाप (हर ~70ms नया आकार)
        val n = if (speaking) 11 else 7
        line.strokeWidth = r * 0.025f
        for (i in 0 until n) {
            val h = hash(tick * 31 + i)
            val a0 = i * 2f * PI.toFloat() / n + (h % 100) / 100f * 0.5f
            val len = coreR * (0.45f + (h % 37) / 37f * 0.6f + (if (speaking) 0.5f * lv else 0f))
            path.reset()
            path.moveTo(cx + gx + cos(a0) * coreR * 0.9f, cy + sin(a0) * coreR * 0.9f)
            for (k in 1..4) {
                val jig = ((hash(h + k) % 21) - 10) / 10f * 0.18f
                val d = coreR * 0.9f + len * k / 4f
                path.lineTo(cx + gx + cos(a0 + jig) * d, cy + sin(a0 + jig) * d)
            }
            line.color = a(if (i % 3 == 0) Color.WHITE else th.primary, (220 * flick * al / 255).toInt())
            c.drawPath(path, line)
        }
        // नुकीला core
        path.reset()
        val pts = 18
        for (k in 0 until pts * 2) {
            val ang = k * PI.toFloat() / pts + t * th.spin
            val d = if (k % 2 == 0) coreR * (1.08f + 0.06f * spike) else coreR * 0.9f
            val x = cx + gx + cos(ang) * d; val y = cy + sin(ang) * d
            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        fill.shader = place(core(th), cx + gx, cy, coreR * 1.1f); fill.alpha = (al * flick).toInt()
        c.drawPath(path, fill)
    }

    /** लहराता गोल किनारा [path] में */
    private fun blob(cx: Float, cy: Float, r: Float, t: Float, lobes: Int, wob: Float, sp: Float) {
        path.reset()
        val steps = 72
        for (k in 0..steps) {
            val ang = k * 2f * PI.toFloat() / steps
            val d = r * (1f + wob * sin(lobes * ang + t * sp) + wob * 0.6f * sin((lobes - 2) * ang - t * sp * 1.3f))
            val x = cx + cos(ang) * d; val y = cy + sin(ang) * d
            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }

    private companion object {
        fun a(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)
        fun deg(rad: Float) = rad * 180f / PI.toFloat()
        fun hash(x: Int): Int { var h = x * 0x45d9f3b; h = h xor (h ushr 16); h *= 0x45d9f3b; h = h xor (h ushr 16); return h and 0x7FFFFFFF }
    }
}
