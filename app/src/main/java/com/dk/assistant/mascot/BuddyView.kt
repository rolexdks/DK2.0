package com.dk.assistant.mascot

import android.content.Context
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import com.dk.assistant.DKLog
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.Animator
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tan

/**
 * 26 दिसंबर 2026 (मालिक: "तस्वीर वाला पात्र, असली घूमने वाला 3D, आसपास सफ़ेद डिब्बा नहीं, बैटरी कम"):
 * DK चंदू का असली 3D (GLB: [MascotFiles.CHANDU] - रोएँदार परतें, हड्डियाँ, 19 shape key, 26 हलचल, 10 चिह्न).
 *
 *  - [TextureView] + Filament [UiHelper] (`isOpaque = false`), [View.BlendMode.TRANSLUCENT], साफ़ रंग alpha 0 =
 *    पात्र के बाहर कुछ नहीं (होम स्क्रीन का वॉलपेपर जैसा का तैसा)
 *  - दिमाग़ [BuddyBrain]: clip + cross-fade, yaw (शरीर घूमना), उछाल, shape key, चिह्नों (prop_* हड्डी) का पैमाना
 *  - fps: हिलते समय ~30, सोते / शांत ~12, [pause] = पूरा रुका (स्क्रीन बंद / होम से बाहर)
 *  - .so / GLB / GPU कुछ भी न चले = [onFail], crash नहीं
 *
 * छूना यह view नहीं पकड़ता - [com.dk.assistant.FloatBuddy] पकड़ता है और [brain] को बताता है.
 */
class BuddyView(c: Context, private val glb: File, val brain: BuddyBrain = BuddyBrain()) : TextureView(c) {

    /** 0..1 - बोलते समय DK की आवाज़ का ज़ोर (-1 = पता नहीं) */
    var level: () -> Float = { 0f }
    var call: () -> Int = { BuddyBrain.CALL_NONE }
    var hour: () -> Int = { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) }
    /** हर frame के बाद (window खिसकाना, आवाज़) - main thread */
    var afterFrame: (() -> Unit)? = null
    var onFail: ((String) -> Unit)? = null

    private var ui = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private var engine: Engine? = null
    private var renderer: Renderer? = null
    private var scene: Scene? = null
    private var fview: View? = null
    private var camera: Camera? = null
    private var camEnt = 0
    private var swap: SwapChain? = null
    private var light: IndirectLight? = null
    private var grading: ColorGrading? = null
    private val lights = ArrayList<Int>()
    private var materials: UbershaderProvider? = null
    private var loader: AssetLoader? = null
    private var resources: ResourceLoader? = null
    private var asset: FilamentAsset? = null
    private var animator: Animator? = null
    private val clipIdx = HashMap<String, Int>()
    private val clipLen = HashMap<String, Float>()
    private class Morph(val inst: Int, val names: Array<String>, val w: FloatArray)
    private val morphs = ArrayList<Morph>()
    /** चिह्न: हड्डी का transform instance + आराम वाली (rest) local matrix */
    private class Prop(val name: String, val inst: Int, val rest: FloatArray)
    private val props = ArrayList<Prop>()
    private val tmpM = FloatArray(16)
    private val rootM = FloatArray(16)

    private var center = floatArrayOf(0f, 0.5f, 0f)
    private var half = floatArrayOf(0.5f, 0.6f, 0.4f)
    private var vw = 0
    private var vh = 0

    private var hostPaused = false
    private var looping = false
    private var lastNs = 0L
    private var lastDrawNs = 0L
    private var failed = false
    private var t = 0f

    init { isOpaque = false }

    fun pause() { hostPaused = true; stopLoop() }
    fun resume() { hostPaused = false; startLoop() }
    val paused: Boolean get() = hostPaused

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (engine == null && !failed) setup()
        startLoop()
    }

    override fun onDetachedFromWindow() {
        stopLoop()
        teardown()
        super.onDetachedFromWindow()
    }

    private fun fail(why: String) {
        if (failed) return
        failed = true
        DKLog.d("DK चंदू 3D: नहीं चला - $why")
        stopLoop()
        teardown()
        post { onFail?.invoke(why) }
    }

    private fun setup() {
        if (!MascotNative.load(context)) { fail(MascotNative.why); return }
        try {
            val e = Engine.create()
            engine = e
            renderer = e.createRenderer().apply {
                clearOptions = clearOptions.apply { clear = true; clearColor = doubleArrayOf(0.0, 0.0, 0.0, 0.0) }
            }
            val sc = e.createScene()
            scene = sc
            camEnt = EntityManager.get().create()
            camera = e.createCamera(camEnt)
            fview = e.createView().apply {
                scene = sc
                camera = this@BuddyView.camera
                blendMode = View.BlendMode.TRANSLUCENT
                antiAliasing = View.AntiAliasing.FXAA
                multiSampleAntiAliasingOptions = multiSampleAntiAliasingOptions.apply { enabled = true; sampleCount = 4 }
                setShadowingEnabled(false)
            }
            // रंग जैसा है वैसा (ACES क्रीम को सफ़ेद कर देता था) - हिसाब BuddyLight में
            grading = ColorGrading.Builder().toneMapper(ToneMapper.Linear()).build(e).also { fview?.colorGrading = it }
            lightUp(e, sc)
            loadModel(e, sc)
            ui = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
            ui.isOpaque = false
            ui.renderCallback = object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: Surface) {
                    val en = engine ?: return
                    swap?.let { en.destroySwapChain(it) }
                    swap = en.createSwapChain(surface, ui.swapChainFlags)
                }
                override fun onDetachedFromSurface() {
                    val en = engine ?: return
                    swap?.let { en.destroySwapChain(it); en.flushAndWait() }
                    swap = null
                }
                override fun onResized(width: Int, height: Int) { vw = width; vh = height; frameCamera() }
            }
            ui.attachTo(this)
        } catch (t: Throwable) {
            fail("${t.javaClass.simpleName}: ${t.message}")
        }
    }

    /** तस्वीर जैसी नरम स्टूडियो रोशनी: सामने-ऊपर से सफ़ेद key, पीछे से ठंडी नीली rim (रोएँ का किनारा चमके), हल्का ambient */
    private fun lightUp(e: Engine, sc: Scene) {
        val em = EntityManager.get()
        val key = em.create()
        val kd = BuddyLight.KEY_DIR; val fd = BuddyLight.FILL_DIR; val rd = BuddyLight.RIM_DIR
        LightManager.Builder(LightManager.Type.DIRECTIONAL).color(1.0f, 0.98f, 0.95f).intensity(BuddyLight.KEY_LUX)
            .direction(kd[0], kd[1], kd[2]).castShadows(false).build(e, key)
        val fill = em.create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL).color(0.92f, 0.94f, 1.0f).intensity(BuddyLight.FILL_LUX)
            .direction(fd[0], fd[1], fd[2]).castShadows(false).build(e, fill)
        val rim = em.create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL).color(0.82f, 0.87f, 1.0f).intensity(BuddyLight.RIM_LUX)
            .direction(rd[0], rd[1], rd[2]).castShadows(false).build(e, rim)
        lights += key; lights += fill; lights += rim
        sc.addEntity(key); sc.addEntity(fill); sc.addEntity(rim)
        val sh = floatArrayOf(
            BuddyLight.SH0, BuddyLight.SH0, BuddyLight.SH0,
            0.10f, 0.10f, 0.10f,
            0.00f, 0.00f, 0.00f,
            0.00f, 0.00f, 0.00f,
        )
        light = IndirectLight.Builder().irradiance(2, sh).intensity(BuddyLight.IBL).build(e).also { sc.indirectLight = it }
    }

    private fun loadModel(e: Engine, sc: Scene) {
        val bytes = glb.readBytes()
        val buf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes)
        buf.flip()
        val mp = UbershaderProvider(e)
        materials = mp
        val al = AssetLoader(e, mp, EntityManager.get())
        loader = al
        val a = al.createAsset(buf) ?: throw IllegalStateException("GLB नहीं पढ़ा गया")
        asset = a
        val rl = ResourceLoader(e, true)
        resources = rl
        rl.loadResources(a)
        a.releaseSourceData()
        sc.addEntities(a.entities)
        val an = a.instance.animator
        animator = an
        for (i in 0 until an.animationCount) { clipIdx[an.getAnimationName(i)] = i; clipLen[an.getAnimationName(i)] = an.getAnimationDuration(i) }
        val rm = e.renderableManager
        for (ent in a.renderableEntities) {
            val names = a.getMorphTargetNames(ent)
            if (names.isNotEmpty()) morphs += Morph(rm.getInstance(ent), names, FloatArray(names.size))
        }
        val tm = e.transformManager
        for (n in BuddyBrain.PROPS) {
            val ent = a.getFirstEntityByName(n)
            if (ent == 0) continue
            val ti = tm.getInstance(ent)
            if (ti == 0) continue
            val rest = FloatArray(16)
            tm.getTransform(ti, rest)
            props += Prop(n, ti, rest)
            setScaled(tm, Prop(n, ti, rest), 0f, 0f)   // शुरू में सब चिह्न छिपे
        }
        a.boundingBox.let { b -> center = b.center; half = b.halfExtent }
        DKLog.d("DK चंदू 3D: ${clipIdx.size} हलचल, ${morphs.sumOf { it.names.size }} shape key, ${props.size} चिह्न")
    }

    /** पूरा पात्र + ऊपर के चिह्न + उछाल view में, बीच में */
    private fun frameCamera() {
        val cam = camera ?: return
        val v = fview ?: return
        if (vw <= 0 || vh <= 0) return
        v.viewport = Viewport(0, 0, vw, vh)
        val aspect = vw.toDouble() / vh
        val fov = 26.0
        val tn = tan(Math.toRadians(fov / 2))
        val hy = half[1] * 1.08
        val hx = max(half[0], half[2]) * 1.12
        val dist = max(hy / tn, hx / (tn * aspect)) + half[2] * 1.2
        cam.setProjection(fov, aspect, 0.05, dist * 4 + 5.0, Camera.Fov.VERTICAL)
        val cy = center[1].toDouble()
        cam.lookAt(center[0].toDouble(), cy + half[1] * 0.05, center[2] + dist, center[0].toDouble(), cy, center[2].toDouble(), 0.0, 1.0, 0.0)
    }

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(ns: Long) {
            if (!looping) return
            Choreographer.getInstance().postFrameCallback(this)
            // बैटरी: हिलते समय ~30 fps, शांत / सोते ~12 fps (120 Hz स्क्रीन पर भी)
            val minGap = if (brain.calm) 80_000_000L else 31_000_000L
            if (lastDrawNs != 0L && ns - lastDrawNs < minGap) return
            lastDrawNs = ns
            draw(ns)
        }
    }

    private fun startLoop() {
        if (looping || hostPaused || failed || engine == null || !isAttachedToWindow) return
        looping = true; lastNs = 0L; lastDrawNs = 0L
        Choreographer.getInstance().postFrameCallback(frame)
    }

    private fun stopLoop() {
        looping = false
        Choreographer.getInstance().removeFrameCallback(frame)
    }

    private fun draw(ns: Long) {
        if (engine == null) return
        val r = renderer ?: return
        val sw = swap ?: return
        val v = fview ?: return
        if (!ui.isReadyToRender) return
        val dt = if (lastNs == 0L) 0f else (ns - lastNs) / 1e9f
        lastNs = ns
        t += dt
        try {
            brain.step(dt, call(), level(), hour())
            pose()
            if (r.beginFrame(sw, ns)) { r.render(v); r.endFrame() }
            afterFrame?.invoke()
        } catch (t: Throwable) {
            fail("frame: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    private fun setScaled(tm: com.google.android.filament.TransformManager, p: Prop, s0: Float, bob: Float) {
        val s = max(s0, 0.0001f)
        for (i in 0 until 16) tmpM[i] = p.rest[i]
        for (col in 0..2) for (row in 0..2) tmpM[col * 4 + row] = p.rest[col * 4 + row] * s
        tmpM[13] = p.rest[13] + bob
        tm.setTransform(p.inst, tmpM)
    }

    private fun pose() {
        val an = animator ?: return
        val a = asset ?: return
        val e = engine ?: return
        clipIdx[brain.clip]?.let { i -> an.applyAnimation(i, loopT(brain.clip, brain.clipT)) }
        brain.prevClip?.let { p -> clipIdx[p]?.let { i -> an.applyCrossFade(i, loopT(p, brain.prevT), brain.fade) } }
        val tm = e.transformManager
        // चिह्न: धीरे उभरें / छिपें, थोड़ा ऊपर-नीचे तैरें (Zzz, ?, !!, दिल)
        for (p in props) {
            val k = brain.prop(p.name)
            val bob = when (p.name) {
                "prop_zzz", "prop_q", "prop_hearts" -> 0.025f * sin(t * 2.2f)
                "prop_excl", "prop_anger" -> 0.012f * sin(t * 9f)
                "prop_star", "prop_sparkle" -> 0.010f * sin(t * 3f)
                else -> 0f
            }
            // उभरते समय हल्का उछाल (0 -> 1.12 -> 1)
            val pop = if (k < 1f) k * (1f + 0.35f * sin(k * Math.PI.toFloat())) else 1f
            setScaled(tm, p, pop, bob)
        }
        an.updateBoneMatrices()
        // शरीर का घूमना + उछाल (root पर, animation के ऊपर)
        val ti = tm.getInstance(a.root)
        val y = Math.toRadians(brain.yaw.toDouble())
        val cs = cos(y).toFloat(); val sn = sin(y).toFloat()
        rootM.fill(0f)
        rootM[0] = cs; rootM[2] = -sn; rootM[5] = 1f; rootM[8] = sn; rootM[10] = cs; rootM[15] = 1f
        rootM[13] = brain.hop
        tm.setTransform(ti, rootM)
        val rm = e.renderableManager
        for (m in morphs) {
            for (i in m.names.indices) m.w[i] = brain.weight(m.names[i])
            rm.setMorphWeights(m.inst, m.w, 0)
        }
    }

    private fun loopT(clip: String, t: Float): Float {
        val len = clipLen[clip] ?: return t
        return if (len > 0f) t % len else 0f
    }

    private fun teardown() {
        val e = engine ?: return
        try {
            ui.detach()
            swap?.let { e.destroySwapChain(it) }; swap = null
            asset?.let { a -> scene?.removeEntities(a.entities); loader?.destroyAsset(a) }; asset = null; animator = null
            resources?.destroy(); resources = null
            materials?.let { it.destroyMaterials(); it.destroy() }; materials = null
            loader?.destroy(); loader = null
            light?.let { e.destroyIndirectLight(it) }; light = null
            for (l in lights) { e.destroyEntity(l); EntityManager.get().destroy(l) }
            lights.clear()
            renderer?.let { e.destroyRenderer(it) }; renderer = null
            fview?.let { e.destroyView(it) }; fview = null
            grading?.let { e.destroyColorGrading(it) }; grading = null
            scene?.let { e.destroyScene(it) }; scene = null
            if (camEnt != 0) { e.destroyCameraComponent(camEnt); EntityManager.get().destroy(camEnt); camEnt = 0 }
            camera = null
            e.destroy()
        } catch (t: Throwable) {
            DKLog.d("DK चंदू 3D: बंद करते समय - ${t.message}")
        }
        engine = null
        morphs.clear(); props.clear(); clipIdx.clear(); clipLen.clear()
    }
}
