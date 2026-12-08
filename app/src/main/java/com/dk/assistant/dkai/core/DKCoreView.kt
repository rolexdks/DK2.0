package com.dk.assistant.dkai.core

import android.app.ActivityManager
import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.TextureView
import android.view.View
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 29 नवंबर 2026 (मालिक): "DK AI - 3D Particle Core" - होम के ORB वाली जगह पर GPU (OpenGL ES 3.0) से बना,
 * हज़ारों अलग-अलग चमकते कणों का 3D गोला + बीच का nucleus + पतले घूमते छल्ले + ऊर्जा की लहरें + glow.
 *
 *  - TextureView (GLSurfaceView नहीं): view की परतों में सही बैठता है - पारदर्शी, ऊपर का मेनू / बॉक्स इसे ढक सकें,
 *    कोई काला चौकोर नहीं. अपना GL thread + Choreographer (स्क्रीन के vsync पर, ~60 FPS).
 *  - हालत: [forced] (Settings की झलक) या [DKCoreStateManager.current] (असली घटनाएँ). आवाज़: [mic] सिर्फ़ LISTENING में,
 *    [tts] सिर्फ़ SPEAKING में ([CoreLook.audioFor]) - दोनों कभी मिलते नहीं.
 *  - ऐप पीछे / view छुपा / स्क्रीन बंद = frame बंद (बैटरी / GPU का कोई काम नहीं). लौटते ही वहीं से.
 *  - GLES 3 न चले (पुराना फ़ोन / emulator) = [onFail] - होम पुराना 2D orb दिखाता है, कभी खाली / crash नहीं.
 */
class DKCoreView(c: Context) : TextureView(c), TextureView.SurfaceTextureListener {
    /** null = असली हालत; नहीं = वही (Settings की झलक / जाँच) */
    @Volatile var forced: CoreState? = null
    /**
     * आवाज़ का ज़ोर पढ़ने वाला - primitive float (Kotlin का `() -> Float` हर बार Float box बनाता = हर frame कचरा).
     * 0..1; [NONE] (< 0) = कोई नापी हुई आवाज़ नहीं.
     */
    fun interface Level { fun get(): Float }
    /** माइक का ज़ोर 0..1 (सिर्फ़ LISTENING में पढ़ा जाता) */
    @Volatile var mic: Level = Level { 0f }
    /** DK की बजती आवाज़ (TTS / Gemini Live) का ज़ोर 0..1, [NONE] = कोई नापी हुई आवाज़ नहीं (सिर्फ़ SPEAKING में) */
    @Volatile var tts: Level = Level { NONE }
    /** GLES 3 / EGL नहीं चला - UI thread पर, वजह के साथ */
    var onFail: ((String) -> Unit)? = null
    /** अभी की जानकारी (Settings में दिखती): GPU, क्वालिटी, कण, FPS, हालत */
    @Volatile var stats: String = ""; private set
    /**
     * 7 दिसंबर 2026 (मालिक: "DKAI Particle-Based 3D Energy Core"): true = वही कणों वाला गोला, थोड़ा ऊपर, और साथ में
     * बीच के चमकते "DK" अक्षर, नीचे का platform, ऊपर जाती ऊर्जा की धाराएँ, अंदर बहती लहरें ([EnergyRenderer]).
     * false = पहले जैसा DK Core (कुछ नहीं बदलता).
     */
    @Volatile var energy: Boolean = false
    /** Energy Core के रंग ([EnergyCore.colors]; खाली = इंद्रधनुष) और तरीका - UI thread से, GL thread बस पढ़ता है */
    @Volatile var energyColors: IntArray = EnergyCore.DEF_GRADIENT
    @Volatile var energyMode: String = EnergyCore.DEFAULT_MODE
    /** Energy Core का साइज़ (ORB साइज़ Settings, 1 = पूरी जगह अपने आप) */
    @Volatile var energyK: Float = 1f
    /** अभी कौन सी हालत दिख रही (जाँच / Settings) */
    @Volatile var shown: CoreState = CoreState.IDLE; private set

    private val lowRam = try { (c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice } catch (e: Exception) { com.dk.assistant.DKLog.caught("DKCoreView.lowRam", e); false }
    private var thread: HandlerThread? = null
    private var gl: Handler? = null
    private val ui = Handler(Looper.getMainLooper())
    @Volatile private var hostPaused = false

    init {
        isOpaque = false
        surfaceTextureListener = this
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Activity के onPause / onResume से (DkaiScreen) */
    fun pause() { hostPaused = true; post { gl?.post(loop.stopR) } }
    fun resume() { hostPaused = false; kick() }

    override fun onWindowVisibilityChanged(visibility: Int) { super.onWindowVisibilityChanged(visibility); kick() }
    override fun onVisibilityChanged(changedView: View, visibility: Int) { super.onVisibilityChanged(changedView, visibility); kick() }

    private fun shouldRun(): Boolean = !hostPaused && isAttachedToWindow && isShown && windowVisibility == View.VISIBLE

    private fun kick() {
        val h = gl ?: return
        if (shouldRun()) h.post(loop.startR) else h.post(loop.stopR)
    }

    // ---------------------------------------------------------------- SurfaceTexture
    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
        val t = HandlerThread("DKCore-GL").also { it.start() }
        thread = t
        val handler = Handler(t.looper)
        gl = handler
        buffer(st, w, h)
        handler.post { loop.open(st, w, h) }
        kick()
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
        val bw = scaled(w); val bh = scaled(h)
        buffer(st, w, h)
        gl?.post { loop.frame.w = bw; loop.frame.h = bh; loop.resized(st, w, h) }
    }

    /**
     * 29 नवंबर 2026 (मालिक: "बहुत लैग कर रहा है"): GPU पूरे view के हर pixel पर नहीं - [RES] गुना छोटे buffer पर बनाता है,
     * TextureView उसे view के बराबर फैला देता है (glow / कण वैसे ही दिखते हैं, GPU का काम ~2.8 गुना कम).
     */
    private fun buffer(st: SurfaceTexture, w: Int, h: Int) {
        try { st.setDefaultBufferSize(scaled(w), scaled(h)) } catch (e: Exception) { com.dk.assistant.DKLog.caught("DKCoreView.buffer", e) }
    }

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        val h = gl
        val t = thread
        gl = null; thread = null
        if (h != null) {
            val done = CountDownLatch(1)
            h.post { loop.close(); done.countDown() }
            try { done.await(600, TimeUnit.MILLISECONDS) } catch (e: InterruptedException) { com.dk.assistant.DKLog.caught("DKCoreView.destroy", e) }
        }
        t?.quitSafely()
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit

    // ---------------------------------------------------------------- GL thread
    private val loop = Loop()

    private inner class Loop : Choreographer.FrameCallback {
        val frame = CoreRenderer.Frame()
        private val r = CoreRenderer()
        private var dpy: EGLDisplay? = EGL14.EGL_NO_DISPLAY
        private var ctx: EGLContext? = EGL14.EGL_NO_CONTEXT
        private var surf: EGLSurface? = EGL14.EGL_NO_SURFACE
        private var ready = false
        private var running = false
        private var lastNs = 0L
        private val t0 = SystemClock.uptimeMillis()
        private var target = CoreLook.copy(CoreState.IDLE)
        private var lastState: CoreState? = null
        private var audio = 0f
        private var vals = CoreSettings.FIXED
        private var gov: CoreQuality.Governor? = null
        private var builtQ: CoreQuality? = null
        private var builtCount = -1
        private var builtEnergy = false
        private var fpsFrames = 0
        private var fpsMs = 0f
        private var fps = 0f
        private var detected = CoreQuality.MEDIUM
        private var odd = false
        val startR = Runnable { start() }
        val stopR = Runnable { stop() }

        fun open(st: SurfaceTexture, w: Int, h: Int) {
            frame.w = scaled(w); frame.h = scaled(h)
            // 8 दिसंबर 2026: नया surface (वापस आने पर) = नया GL context, कण फिर से भरो (पुराने buffer मिट चुके)
            builtQ = null; builtCount = -1
            resized(st, w, h)
            CoreLook.of(CoreState.IDLE).copyInto(frame.look)
            val why = try { egl(st) } catch (e: Exception) { com.dk.assistant.DKLog.caught("DKCoreView.egl", e); e.message ?: "EGL" }
            if (why != null) { fail(why); return }
            if (!r.init()) { fail("shader: " + r.error); return }
            detected = CoreQuality.detect(r.renderer, r.glesMajor, r.glesMinor, lowRam)
            com.dk.assistant.DKLog.d("DK Core: GPU \"${r.renderer}\" GLES ${r.glesMajor}.${r.glesMinor} → $detected (कम RAM: $lowRam, point ≤ ${r.maxPoint})")
            ready = true
            if (gov != null) rebuild()      // दूसरी बार खुला (वापस आए) = कण नए context में फिर से
        }

        private fun egl(st: SurfaceTexture): String? {
            dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (dpy == EGL14.EGL_NO_DISPLAY) return "EGL display नहीं"
            val ver = IntArray(2)
            if (!EGL14.eglInitialize(dpy, ver, 0, ver, 1)) return "EGL init नहीं"
            val attrs = intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT, EGL14.EGL_NONE)
            val cfgs = arrayOfNulls<EGLConfig>(1)
            val n = IntArray(1)
            if (!EGL14.eglChooseConfig(dpy, attrs, 0, cfgs, 0, 1, n, 0) || n[0] == 0) return "OpenGL ES 3.0 config नहीं (यह GPU GLES 3 नहीं देता)"
            val cfg = cfgs[0] ?: return "EGL config नहीं"
            ctx = EGL14.eglCreateContext(dpy, cfg, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
            if (ctx == EGL14.EGL_NO_CONTEXT) return "GLES 3 context नहीं"
            surf = EGL14.eglCreateWindowSurface(dpy, cfg, st, intArrayOf(EGL14.EGL_NONE), 0)
            if (surf == EGL14.EGL_NO_SURFACE) return "EGL surface नहीं"
            if (!EGL14.eglMakeCurrent(dpy, surf, surf, ctx)) return "EGL makeCurrent नहीं"
            return null
        }

        private fun fail(why: String) {
            com.dk.assistant.DKLog.d("DK Core: GPU वाला Core नहीं चला - $why (होम पर 2D orb)")
            stats = "GPU Core नहीं चला: $why"
            close()
            ui.post { onFail?.invoke(why) }
        }

        fun start() {
            if (!ready || running) return
            running = true; lastNs = 0L
            Choreographer.getInstance().postFrameCallback(this)
        }

        fun stop() {
            if (!running) return
            running = false
            Choreographer.getInstance().removeFrameCallback(this)
        }

        fun close() {
            stop()
            releaseEnergy()
            if (ready) try { r.release() } catch (e: Exception) { com.dk.assistant.DKLog.caught("DKCoreView.release", e) }
            ready = false
            if (dpy != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (surf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, surf)
                if (ctx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(dpy, ctx)
                EGL14.eglTerminate(dpy)
            }
            dpy = EGL14.EGL_NO_DISPLAY; ctx = EGL14.EGL_NO_CONTEXT; surf = EGL14.EGL_NO_SURFACE
        }

        // ---------------------------------------------------------------- Energy Core (7 दिसंबर 2026)
        private val er = EnergyRenderer()
        private var erReady = false
        private var erFailed = false
        private var erQ: CoreQuality? = null
        private val pal = FloatArray(EnergyCore.PAL * 3)
        private val vp = IntArray(4)
        private val sc = FloatArray(3)
        private val qs = IntArray(2)
        private val adapt = EnergyCore.Adapt()
        private var aMs = 0f; private var aN = 0; private var aSum = 0f; private var aWork = 0f
        private var surface: SurfaceTexture? = null
        private var viewW = 1; private var viewH = 1

        fun resized(st: SurfaceTexture, w: Int, h: Int) { surface = st; viewW = w; viewH = h; if (adapt.res < 1f) applyRes() }

        /** रंग (हर frame, बिना allocation) + गोले की जगह (ऊपर, नीचे platform के लिए) */
        private fun energyLook() {
            EnergyCore.fill(energyColors, energyMode, frame.t, pal)
            EnergyCore.tintLook(frame.look, pal)
            if (erFailed) return
            EnergyCore.scene(frame.w, frame.h, energyK, sc)
            frame.su = sc[0]; frame.scx = sc[1]; frame.scy = sc[2]
            EnergyCore.orbViewport(sc[0], sc[1], sc[2], vp)
            frame.vx = vp[0]; frame.vy = vp[1]; frame.vw = vp[2]; frame.vh = vp[3]
        }

        private fun energyDraw() {
            if (!erReady && !erFailed) {
                erReady = try { er.init() } catch (e: Exception) { com.dk.assistant.DKLog.caught("DKCoreView.energy", e); false }
                erFailed = !erReady
                if (erFailed) com.dk.assistant.DKLog.d("DK Energy Core: shader नहीं चला - ${er.error} (सिर्फ़ गोला)")
            }
            if (!erReady) return
            val q = gov?.quality ?: detected
            if (q != erQ) { er.upload(EnergyCore.streamCount(q)); erQ = q }
            // "DK" की हल्की धड़कन - धीमी, कोई झटका नहीं; आवाज़ के साथ थोड़ी तेज़
            val pulse = 0.5f + 0.5f * kotlin.math.sin(frame.t * 2.2f) * (1f - frame.audio * 0.3f) + frame.audio * 0.3f
            er.draw(frame, pal, pulse.coerceIn(0f, 1f), if (adapt.half) 0.8f else 1f, r.maxPoint)
        }

        private fun releaseEnergy() {
            if (erReady) try { er.release() } catch (e: Exception) { com.dk.assistant.DKLog.caught("DKCoreView.energyRelease", e) }
            erReady = false; erQ = null
            frame.vw = 0; frame.vh = 0
        }

        /** हर 2 सेकंड: धीमा / गर्म = 30 FPS, फिर कम resolution; लंबे समय ठीक = धीरे-धीरे वापस */
        private fun adaptFrame(intervalMs: Float, workMs: Float) {
            if (intervalMs <= 0f || intervalMs > 500f) return
            aMs += intervalMs; aSum += intervalMs; aWork += workMs; aN++
            if (aMs < CoreQuality.Governor.WINDOW_MS) return
            val avg = aSum / aN; val work = aWork / aN
            aMs = 0f; aSum = 0f; aWork = 0f; aN = 0
            val wasHalf = adapt.half
            if (adapt.window(avg, work, (gov?.quality ?: detected) == CoreQuality.LOW, EnergyCore.hot(thermal()))) applyRes()
            if (wasHalf != adapt.half) com.dk.assistant.DKLog.d("DK Energy Core: " + (if (adapt.half) "30 FPS (धीमा / गर्म फ़ोन)" else "फिर 60 FPS"))
        }

        private val power = try { context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager } catch (e: Exception) { com.dk.assistant.DKLog.caught("DKCoreView.power", e); null }

        private fun thermal(): Int = if (android.os.Build.VERSION.SDK_INT >= 29) try { power?.currentThermalStatus ?: 0 } catch (e: Exception) { com.dk.assistant.DKLog.caught("DKCoreView.thermal", e); 0 } else 0

        private fun applyRes() {
            val st = surface ?: return
            val bw = (scaled(viewW) * adapt.res).toInt().coerceAtLeast(1)
            val bh = (scaled(viewH) * adapt.res).toInt().coerceAtLeast(1)
            try { st.setDefaultBufferSize(bw, bh) } catch (e: Exception) { com.dk.assistant.DKLog.caught("DKCoreView.res", e) }
            frame.w = bw; frame.h = bh
            com.dk.assistant.DKLog.d("DK Energy Core: resolution ${(adapt.res * 100).toInt()}%")
        }

        override fun doFrame(ns: Long) {
            if (!running || !ready) return
            Choreographer.getInstance().postFrameCallback(this)
            // 29 नवंबर 2026 (लैग): खाली / सोचते समय हर दूसरा vsync (~30 FPS) - धीमी चाल में फ़र्क नहीं दिखता, बैटरी / GPU आधा.
            // सुनते / बोलते समय (आवाज़ से हिलता) पूरा ~60 FPS
            // 7 दिसंबर 2026: Energy Core की धाराएँ लगातार चलती हैं = लक्ष्य 60 FPS; धीमा / गर्म फ़ोन = 30 ([EnergyCore.Adapt])
            val en = energy
            val fast = lastState == CoreState.LISTENING || lastState == CoreState.SPEAKING || (en && !adapt.half)
            if (!fast) { odd = !odd; if (odd && lastNs != 0L) return }
            val step = if (fast) 1f else 2f
            val work0 = SystemClock.elapsedRealtimeNanos()
            val intervalMs = if (lastNs == 0L) 0f else (ns - lastNs) / 1e6f
            lastNs = ns
            val dt = (intervalMs / 1000f).coerceIn(0f, 0.1f)
            settings()
            val now = System.currentTimeMillis()
            val st = forced ?: DKCoreStateManager.current(now)
            if (st != lastState) { target = CoreLook.of(st); lastState = st; shown = st }
            CoreLook.approach(frame.look, target, dt)
            syncSize()
            if (en) energyLook() else if (erReady || frame.vw != 0) releaseEnergy()
            if (en != builtEnergy && gov != null) rebuild()
            // असली आवाज़: हालत के हिसाब से सिर्फ़ एक स्रोत; खुलना तेज़, बंद होना धीमा
            val raw = when (st) {
                CoreState.LISTENING -> CoreLook.audioFor(st, safeMic(), NONE)
                CoreState.SPEAKING -> CoreLook.audioFor(st, 0f, safeTts())     // NONE (< 0) = 0, कभी नकली ज़ोर नहीं
                else -> 0f
            }
            audio += (raw - audio) * (if (raw > audio) 0.45f else 0.12f)
            val ms = SystemClock.uptimeMillis() - t0
            frame.t = (ms % 3_600_000L) / 1000f
            frame.spin = (frame.spin + dt * frame.look[CoreLook.ROT] * vals.k(vals.rot)) % 6.2831855f
            frame.tilt = 0.32f + kotlin.math.sin(frame.t * 0.21f) * 0.12f
            frame.ringT = (frame.ringT + dt * (0.35f + frame.look[CoreLook.RING]) * vals.k(vals.ring)) % 1000f
            frame.audio = audio
            frame.scanY = kotlin.math.sin(frame.t * 1.6f) * 1.05f
            frame.secOk = if (forced == null && DKCoreStateManager.secureOk(now)) 1f else 0f
            frame.size = vals.k(vals.size); frame.glow = vals.k(vals.glow); frame.bright = vals.k(vals.bright)
            frame.intensity = vals.k(vals.intensity)
            if (en && adapt.half) frame.glow *= 0.8f
            r.draw(frame)
            if (en) energyDraw()
            val workMs = (SystemClock.elapsedRealtimeNanos() - work0) / 1e6f
            EGL14.eglSwapBuffers(dpy, surf)
            if (gov?.frame(intervalMs / step, workMs) == true) rebuild()      // आधी रफ़्तार जानबूझकर - उसे "धीमा फ़ोन" न समझे
            if (en) adaptFrame(intervalMs, workMs)
            fpsFrames++; fpsMs += intervalMs
            if (fpsMs >= 2000f) {
                fps = fpsFrames * 1000f / fpsMs; fpsFrames = 0; fpsMs = 0f
                stats = "GPU: ${r.renderer.ifBlank { "?" }} • GLES ${r.glesMajor}.${r.glesMinor} • ${builtQ?.label} • ${r.particles()} कण • " +
                    String.format(java.util.Locale.US, "%.0f FPS", fps) + " • ${st.name}" +
                    (if (en) " • Energy: ${er.streams()} धारा-कण, " + (if (adapt.half) "30 FPS" else "60 FPS") + (if (adapt.res < 1f) ", कम resolution" else "") else "")
            }
        }

        /**
         * 8 दिसंबर 2026 (मालिक: "वापस आने पर ORB छोटा होकर एक साइड"): हर frame असली EGL surface का नाप पढ़ो - buffer का नाप
         * बदला (वापस आना / layout / resolution) और हमारा पुराना नाप रह गया तो चित्र नीचे-बाएँ कोने में छोटा बनता. अब कभी नहीं.
         */
        private fun syncSize() {
            if (!EGL14.eglQuerySurface(dpy, surf, EGL14.EGL_WIDTH, qs, 0) || !EGL14.eglQuerySurface(dpy, surf, EGL14.EGL_HEIGHT, qs, 1)) return
            if (qs[0] > 0 && qs[1] > 0 && (qs[0] != frame.w || qs[1] != frame.h)) { frame.w = qs[0]; frame.h = qs[1] }
        }

        private fun safeMic(): Float = try { mic.get() } catch (e: Exception) { com.dk.assistant.DKLog.caught("DKCoreView.mic", e); 0f }
        private fun safeTts(): Float = try { tts.get() } catch (e: Exception) { com.dk.assistant.DKLog.caught("DKCoreView.tts", e); NONE }

        /** एक ही बार (Core की अब कोई Settings नहीं - तय रूप) */
        private fun settings() {
            if (gov != null) return
            vals = CoreSettings.FIXED
            val ceiling = vals.pick(detected)
            gov = CoreQuality.Governor(ceiling, ceiling, adaptive = vals.adaptive)
            rebuild()
        }

        private fun rebuild() {
            val q = gov?.quality ?: detected
            val n = vals.particles(q)
            val en = energy
            if (q == builtQ && n == builtCount && en == builtEnergy) return
            // 7 दिसंबर 2026: Energy Core = छल्लों के कण ज़्यादा (पतली चमकती रेखा), गोले के कण वही
            r.upload(n, if (en) vals.ringPoints(q) * EnergyCore.RING_X else vals.ringPoints(q))
            builtQ = q; builtCount = n; builtEnergy = en
            com.dk.assistant.DKLog.d("DK Core: क्वालिटी $q, ${r.particles()} कण")
        }
    }

    companion object {
        /** EGL_OPENGL_ES3_BIT_KHR (EGL14 में नाम नहीं) */
        const val EGL_OPENGL_ES3_BIT = 0x40
        const val NONE = -1f
        /** buffer का आकार view का इतना गुना (0.6 = ~36% pixel) */
        const val RES = 0.6f
        fun scaled(px: Int): Int = (px * RES).toInt().coerceAtLeast(1)
    }
}
