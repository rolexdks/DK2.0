package com.dk.assistant.mascot

import android.content.Context
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import com.dk.assistant.DKLog
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.Animator
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tan

/**
 * 26 दिसंबर 2026 (मालिक: "DK दोस्त 3D - Filament से पारदर्शी पृष्ठभूमि पर"): होम के बीच का असली 3D दोस्त.
 *
 *  - [TextureView] + Filament [UiHelper] (`isOpaque = false`), [View.BlendMode.TRANSLUCENT], साफ़ रंग alpha 0 -
 *    पीछे ऐप का बैकग्राउंड / थीम जैसा का तैसा दिखता है
 *  - रोशनी: सामने-ऊपर से हल्की गर्म key light, पीछे से लैवेंडर rim, लैवेंडर ambient (SH) - KTX / IBL फ़ाइल नहीं
 *  - हलचल / shape key [MascotBrain] से; मुँह DK की असली आवाज़ ([level]) से
 *  - MSAA 4x + FXAA = किनारे मुलायम
 *  - .so / GLB / GPU कुछ भी न चले = [onFail] (होम पुराना orb दिखाता है), crash नहीं
 *
 * यह view छूना नहीं पकड़ता - होम का डिब्बा पकड़ता है और [poke] बुलाता है (टैप वाला पुराना काम भी चलता रहे).
 */
class MascotView(c: Context) : TextureView(c) {

    /** 0..1 - बोलते समय DK की आवाज़ का ज़ोर */
    var level: () -> Float = { 0f }
    /** [MascotBrain.CALL_NONE] / LISTEN / THINK / SPEAK */
    var call: () -> Int = { MascotBrain.CALL_NONE }
    var onFail: ((String) -> Unit)? = null

    private val brain = MascotBrain()
    /** हर setup पर नया (detach के बाद दोबारा attach नहीं) */
    private var ui = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)

    private var engine: Engine? = null
    private var renderer: Renderer? = null
    private var scene: Scene? = null
    private var fview: View? = null
    private var camera: Camera? = null
    private var camEnt = 0
    private var swap: SwapChain? = null
    private var light: IndirectLight? = null
    private val lights = ArrayList<Int>()
    private var materials: UbershaderProvider? = null
    private var loader: AssetLoader? = null
    private var resources: ResourceLoader? = null
    private var asset: FilamentAsset? = null
    private var animator: Animator? = null
    private val clipIdx = HashMap<String, Int>()
    private val clipLen = HashMap<String, Float>()
    /** shape key वाले हिस्से (आँखें, मुँह): renderable instance + उनके नाम + वज़न */
    private class Morph(val inst: Int, val names: Array<String>, val w: FloatArray)
    private val morphs = ArrayList<Morph>()
    private val yawM = FloatArray(16)

    private var center = floatArrayOf(0f, 0.5f, 0f)
    private var half = floatArrayOf(0.5f, 0.6f, 0.4f)
    private var vw = 0
    private var vh = 0

    private var hostPaused = false
    private var looping = false
    private var lastNs = 0L
    private var failed = false

    init { isOpaque = false }

    fun poke() = brain.poke()
    fun sulk() = brain.sulk()
    fun pause() { hostPaused = true; stopLoop() }
    fun resume() { hostPaused = false; startLoop() }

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
        DKLog.d("DK दोस्त 3D: orb पर लौटा - $why")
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
                camera = this@MascotView.camera
                blendMode = View.BlendMode.TRANSLUCENT
                antiAliasing = View.AntiAliasing.FXAA
                multiSampleAntiAliasingOptions = multiSampleAntiAliasingOptions.apply { enabled = true; sampleCount = 4 }
                setShadowingEnabled(false)
            }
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

    private fun lightUp(e: Engine, sc: Scene) {
        val em = EntityManager.get()
        // सामने-ऊपर-बाएँ से key (हल्की गर्म सफ़ेद), पीछे-दाएँ से लैवेंडर rim - render वाली रोशनी जैसी
        val key = em.create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL).color(1.0f, 0.97f, 0.95f).intensity(70_000f)
            .direction(0.35f, -0.55f, -0.75f).castShadows(false).build(e, key)
        val rim = em.create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL).color(0.80f, 0.74f, 1.0f).intensity(35_000f)
            .direction(-0.5f, -0.25f, 0.83f).castShadows(false).build(e, rim)
        lights += key; lights += rim
        sc.addEntity(key); sc.addEntity(rim)
        // लैवेंडर ambient: SH के 2 band (4 गुणांक) - ऊपर से थोड़ा ज़्यादा, नीचे बैंगनी छाया
        val sh = floatArrayOf(
            0.86f, 0.82f, 1.00f,    // L00
            0.00f, 0.00f, 0.00f,    // L1-1 (y)  - नीचे से
            0.00f, 0.00f, 0.00f,    // L10 (z)
            0.00f, 0.00f, 0.00f,    // L11 (x)
        )
        sh[3] = 0.10f; sh[4] = 0.10f; sh[5] = 0.08f
        light = IndirectLight.Builder().irradiance(2, sh).intensity(32_000f).build(e).also { sc.indirectLight = it }
    }

    private fun loadModel(e: Engine, sc: Scene) {
        val bytes = MascotNative.glb(context).readBytes()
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
        a.boundingBox.let { b -> center = b.center; half = b.halfExtent }
        DKLog.d("DK दोस्त 3D: ${clipIdx.keys} हलचल, ${morphs.sumOf { it.names.size }} shape key")
    }

    /** पूरा दोस्त (चलते समय आगे-पीछे की जगह समेत) view में, बीच में, नीचे थोड़ी जगह */
    private fun frameCamera() {
        val cam = camera ?: return
        val v = fview ?: return
        if (vw <= 0 || vh <= 0) return
        v.viewport = Viewport(0, 0, vw, vh)
        val aspect = vw.toDouble() / vh
        val fov = 28.0
        val t = tan(Math.toRadians(fov / 2))
        val hy = half[1] * 1.22
        val hx = max(half[0], half[2]) * 1.45
        val dist = max(hy / t, hx / (t * aspect)) + half[2] * 1.6
        cam.setProjection(fov, aspect, 0.05, dist * 4 + 5.0, Camera.Fov.VERTICAL)
        val cy = center[1].toDouble()
        cam.lookAt(center[0].toDouble(), cy + half[1] * 0.08, center[2] + dist, center[0].toDouble(), cy, center[2].toDouble(), 0.0, 1.0, 0.0)
    }

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(ns: Long) {
            if (!looping) return
            Choreographer.getInstance().postFrameCallback(this)
            draw(ns)
        }
    }

    private fun startLoop() {
        if (looping || hostPaused || failed || engine == null || !isAttachedToWindow) return
        looping = true; lastNs = 0L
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
        try {
            brain.step(dt, call(), level())
            pose()
            if (r.beginFrame(sw, ns)) { r.render(v); r.endFrame() }
        } catch (t: Throwable) {
            fail("frame: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    private fun pose() {
        val an = animator ?: return
        val a = asset ?: return
        val e = engine ?: return
        clipIdx[brain.clip]?.let { i -> an.applyAnimation(i, loopT(brain.clip, brain.clipT)) }
        brain.prevClip?.let { p -> clipIdx[p]?.let { i -> an.applyCrossFade(i, loopT(p, brain.prevT), brain.fade) } }
        an.updateBoneMatrices()
        // शरीर का धीरे घूमना (root पर, animation के ऊपर)
        val tm = e.transformManager
        val ti = tm.getInstance(a.root)
        val y = Math.toRadians(brain.yaw.toDouble())
        val cs = cos(y).toFloat(); val sn = sin(y).toFloat()
        yawM.fill(0f)
        yawM[0] = cs; yawM[2] = -sn; yawM[5] = 1f; yawM[8] = sn; yawM[10] = cs; yawM[15] = 1f
        tm.setTransform(ti, yawM)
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
            scene?.let { e.destroyScene(it) }; scene = null
            if (camEnt != 0) { e.destroyCameraComponent(camEnt); EntityManager.get().destroy(camEnt); camEnt = 0 }
            camera = null
            e.destroy()
        } catch (t: Throwable) {
            DKLog.d("DK दोस्त 3D: बंद करते समय - ${t.message}")
        }
        engine = null
        morphs.clear(); clipIdx.clear(); clipLen.clear()
    }
}
