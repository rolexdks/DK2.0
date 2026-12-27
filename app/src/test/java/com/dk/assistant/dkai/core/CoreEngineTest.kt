package com.dk.assistant.dkai.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

/** 29 नवंबर 2026 (मालिक: 3D Particle Core): कण, GPU क्वालिटी, FPS governor, सेटिंग, shader और होम से जुड़ाव */
class CoreEngineTest {
    private fun src(rel: String): String = listOf(File("src/main/java/com/dk/assistant/$rel"), File("app/src/main/java/com/dk/assistant/$rel"))
        .first { it.exists() }.readText()

    // ------------------------------------------------------------------ कण
    @Test fun particlesFormASphereOfIndividualPoints() {
        val body = 5_000; val ring = 260
        val a = FloatArray(CoreParticles.floatsFor(body, ring))
        val n = CoreParticles.build(body, ring, a)
        assertEquals(body + ring * CoreParticles.RINGS, n)
        var shell = 0; var inner = 0; var dust = 0; val rings = IntArray(CoreParticles.RINGS)
        for (i in 0 until n) {
            val o = i * CoreParticles.STRIDE
            val len = sqrt(a[o] * a[o] + a[o + 1] * a[o + 1] + a[o + 2] * a[o + 2])
            assertEquals("दिशा इकाई लंबाई ($i)", 1f, len, 1e-3f)
            assertTrue(a[o + 3] in 0f..1f)
            val rad = a[o + 4]; val kind = a[o + 6]
            when {
                kind == CoreParticles.KIND_SHELL -> { shell++; assertTrue(rad in 0.93f..1.0f) }
                kind == CoreParticles.KIND_INNER -> { inner++; assertTrue(rad in 0.32f..0.9f) }
                kind == CoreParticles.KIND_DUST -> { dust++; assertTrue(rad in 1.05f..1.37f) }
                else -> { val r = (kind - CoreParticles.KIND_RING).toInt(); rings[r]++; assertEquals(0f, a[o + 1], 1e-6f) }
            }
        }
        assertTrue("ज़्यादातर कण बाहरी खोल पर (गोला कणों से बनता है)", shell >= body * 0.69f)
        assertTrue(inner > 0 && dust > 0)
        assertTrue("2-4 छल्ले", CoreParticles.RINGS in 2..4)
        rings.forEach { assertEquals(ring, it) }
    }

    @Test fun particlesAreDeterministicSoIdentityIsKept() {
        val a = FloatArray(CoreParticles.floatsFor(1000, 100)); val b = FloatArray(a.size)
        CoreParticles.build(1000, 100, a); CoreParticles.build(1000, 100, b)
        assertTrue(a.contentEquals(b))
    }

    @Test fun shellIsEvenlySpread() {
        // Fibonacci sphere: ऊपर / नीचे आधे-आधे (कोई गुच्छा नहीं)
        val a = FloatArray(CoreParticles.floatsFor(4000, 80)); CoreParticles.build(4000, 80, a)
        var up = 0; var total = 0
        for (i in 0 until 4000) { val o = i * CoreParticles.STRIDE; if (a[o + 6] == CoreParticles.KIND_SHELL) { total++; if (a[o + 1] > 0f) up++ } }
        assertTrue(abs(up - total / 2) <= 2)
    }

    // ------------------------------------------------------------------ GPU क्वालिटी (RAM से नहीं)
    @Test fun qualityFromGpu() {
        assertEquals(CoreQuality.ULTRA, CoreQuality.detect("Adreno (TM) 740", 3, 2, false))
        assertEquals(CoreQuality.HIGH, CoreQuality.detect("Adreno (TM) 650", 3, 2, false))
        assertEquals(CoreQuality.MEDIUM, CoreQuality.detect("Adreno (TM) 610", 3, 2, false))
        assertEquals(CoreQuality.MEDIUM, CoreQuality.detect("Adreno (TM) 506", 3, 2, false))
        assertEquals(CoreQuality.LOW, CoreQuality.detect("Adreno (TM) 308", 3, 0, false))
        assertEquals(CoreQuality.HIGH, CoreQuality.detect("Mali-G78 MP14", 3, 2, false))
        assertEquals(CoreQuality.HIGH, CoreQuality.detect("Mali-G710 MC10", 3, 2, false))
        assertEquals(CoreQuality.MEDIUM, CoreQuality.detect("Mali-G57 MC2", 3, 2, false))
        assertEquals(CoreQuality.LOW, CoreQuality.detect("Mali-G52 MC2", 3, 2, false))
        assertEquals(CoreQuality.LOW, CoreQuality.detect("Mali-T830", 3, 1, false))
        assertEquals(CoreQuality.ULTRA, CoreQuality.detect("Samsung Xclipse 920", 3, 2, false))
        assertEquals(CoreQuality.ULTRA, CoreQuality.detect("Mali-G720-Immortalis MC12", 3, 2, false))
        assertEquals(CoreQuality.LOW, CoreQuality.detect("PowerVR Rogue GE8320", 3, 2, false))
        assertEquals(CoreQuality.LOW, CoreQuality.detect("Android Emulator OpenGL ES Translator (SwiftShader)", 3, 0, false))
        assertEquals(CoreQuality.MEDIUM, CoreQuality.detect("कोई नया GPU", 3, 2, false))
        assertEquals("GLES 2 = सबसे कम", CoreQuality.LOW, CoreQuality.detect("Adreno (TM) 740", 2, 0, false))
        assertEquals("कम RAM = एक दर्जा नीचे (तय GPU से ही)", CoreQuality.HIGH, CoreQuality.detect("Adreno (TM) 740", 3, 2, true))
        assertEquals(CoreQuality.LOW, CoreQuality.detect("Adreno (TM) 308", 3, 0, true))
    }

    @Test fun governorDropsQualityWhenFramesAreSlow() {
        val g = CoreQuality.Governor(CoreQuality.ULTRA, CoreQuality.ULTRA)
        var changed = false
        repeat(80) { if (g.frame(33f, 25f)) changed = true }                     // ~30 FPS, 2.6 सेकंड
        assertTrue(changed); assertEquals(CoreQuality.HIGH, g.quality)
        repeat(400) { g.frame(33f, 25f) }
        assertEquals("और धीमा = और नीचे, पर LOW से नीचे नहीं", CoreQuality.LOW, g.quality)
    }

    @Test fun governorGoesBackUpOnlyToCeiling() {
        val g = CoreQuality.Governor(CoreQuality.LOW, CoreQuality.MEDIUM)
        repeat((12_000 / 16.7f).toInt()) { g.frame(16.7f, 2f) }                 // 60 FPS, बहुत कम काम, 12 सेकंड
        assertEquals(CoreQuality.MEDIUM, g.quality)
        repeat((30_000 / 16.7f).toInt()) { g.frame(16.7f, 2f) }
        assertEquals("GPU वाली / चुनी हुई से ऊपर कभी नहीं", CoreQuality.MEDIUM, g.quality)
        val steady = CoreQuality.Governor(CoreQuality.HIGH, CoreQuality.HIGH)
        repeat(2_000) { steady.frame(16.7f, 9f) }
        assertEquals("60 FPS पर चल रहा = कोई बदलाव नहीं", 0, steady.changes)
    }

    @Test fun governorOffWhenNotAdaptiveAndIgnoresResumeGap() {
        val g = CoreQuality.Governor(CoreQuality.HIGH, CoreQuality.HIGH, adaptive = false)
        repeat(500) { assertFalse(g.frame(50f, 40f)) }
        assertEquals(CoreQuality.HIGH, g.quality)
        val g2 = CoreQuality.Governor(CoreQuality.HIGH, CoreQuality.HIGH)
        repeat(10) { g2.frame(5_000f, 1f) }                                       // ऐप पीछे से लौटा
        assertEquals(CoreQuality.HIGH, g2.quality)
    }

    // ------------------------------------------------------------------ सेटिंग
    @Test fun settingsClampAndPick() {
        // मालिक (29 नवंबर 2026): "Core की सारी सेटिंग हटा दो, लोड बढ़ रहा है" - अब तय, हल्का रूप
        val v = CoreSettings.FIXED
        assertEquals(CoreQuality.HIGH.particles, v.particles(CoreQuality.HIGH))
        assertEquals(CoreQuality.LOW, v.pick(CoreQuality.LOW))
        assertEquals(CoreQuality.ULTRA, v.copy(quality = "ultra").pick(CoreQuality.LOW))
        assertEquals(CoreSettings.MAX_PARTICLES, v.copy(count = 160).particles(CoreQuality.ULTRA))
        assertTrue(v.copy(count = 40).particles(CoreQuality.LOW) >= CoreSettings.MIN_PARTICLES)
        // हल्का: सबसे ऊँची क्वालिटी भी 4,000 कण से ज़्यादा नहीं (पहले 14,000)
        for (q in CoreQuality.entries) assertTrue("$q", v.particles(q) <= 4_000 && v.particles(q) >= CoreSettings.MIN_PARTICLES)
        val cs = src("dkai/core/CoreSettings.kt")
        assertFalse("कोई slider / pref नहीं", cs.contains("SLIDERS") || cs.contains("getSharedPreferences"))
    }

    @Test fun lighterRenderingHalfRateAndSmallBuffer() {
        val v = src("dkai/core/DKCoreView.kt")
        assertTrue("छोटा buffer", v.contains("setDefaultBufferSize(scaled(w), scaled(h))") && v.contains("const val RES = 0.6f"))
        assertTrue("खाली / सोचते समय ~30 FPS", v.contains("if (!fast) { odd = !odd; if (odd && lastNs != 0L) return }"))
        assertTrue("आधी रफ़्तार governor को धीमा फ़ोन न लगे", v.contains("gov?.frame(intervalMs / step, workMs)"))
        val g = CoreQuality.Governor(CoreQuality.HIGH, CoreQuality.HIGH)
        repeat(2_000) { g.frame(33.4f / 2f, 6f) }
        assertEquals(0, g.changes)
        val s = src("dkai/DkaiScreen.kt")
        assertTrue("Core न दिखे = view हटे (GL thread छूटे)", s.contains("if (!showCore) centerCore?.let { v -> (v.parent as? ViewGroup)?.removeView(v); centerCore = null }"))
        assertTrue("होम के बीच वाला हिस्सा सेकंड में एक बार", s.contains("if (centerSig.isEmpty() || nowMs - centerAt >= CENTER_EVERY_MS) { centerAt = nowMs; renderCenter() }"))
    }

    // ------------------------------------------------------------------ shader: असली कण, कोई तस्वीर / वीडियो नहीं
    @Test fun shadersAreRealParticlesNoImages() {
        for (s in listOf(CoreShaders.PARTICLE_VS, CoreShaders.PARTICLE_FS, CoreShaders.GLOW_VS, CoreShaders.GLOW_FS)) {
            assertTrue(s.startsWith("#version 300 es\n"))
            assertFalse("कोई texture / तस्वीर नहीं", s.contains("sampler"))
        }
        assertTrue(CoreShaders.PARTICLE_VS.contains("gl_PointSize"))
        assertTrue(CoreShaders.PARTICLE_FS.contains("gl_PointCoord"))
        assertTrue(CoreShaders.PARTICLE_VS.contains("#define L_HEX uL[${CoreLook.HEX}]"))
        assertTrue(CoreShaders.PARTICLE_VS.contains("uniform float uL[${CoreLook.N}]"))
        assertTrue("किनारे तक चमक शून्य - चौकोर फ़्रेम नहीं", CoreShaders.GLOW_FS.contains("smoothstep(0.78, 0.98, r)"))
        val r = src("dkai/core/CoreRenderer.kt")
        assertTrue(r.contains("GL_POINTS") && r.contains("glBlendFuncSeparate(GLES30.GL_ONE, GLES30.GL_ONE"))
        assertFalse(r.contains("Bitmap") || r.contains("MediaPlayer") || r.contains("Movie"))
    }

    @Test fun noPerFrameAllocationInFrameLoop() {
        val v = src("dkai/core/DKCoreView.kt")
        val frame = v.substringAfter("override fun doFrame(ns: Long) {").substringBefore("private fun safeMic()")
        for (bad in listOf("FloatArray(", "IntArray(", "listOf(", "mutableListOf(", "arrayOf(", "ArrayList(", "HashMap(", "Paint(")) assertFalse("doFrame में $bad", frame.contains(bad))
        assertTrue("आवाज़ primitive float से (box नहीं)", v.contains("fun interface Level { fun get(): Float }"))
        val r = src("dkai/core/CoreRenderer.kt").substringAfter("fun draw(f: Frame) {").substringBefore("fun release()")
        for (bad in listOf("FloatArray(", "floatArrayOf(", "IntArray(", "buf(")) assertFalse("draw में $bad", r.contains(bad))
    }

    @Test fun lifecyclePausesAndFallsBack() {
        val v = src("dkai/core/DKCoreView.kt")
        assertTrue(v.contains("onWindowVisibilityChanged") && v.contains("removeFrameCallback"))
        assertTrue(v.contains("onSurfaceTextureDestroyed") && v.contains("eglTerminate"))
        assertTrue(v.contains("isOpaque = false"))
        assertTrue("GLES 3 नहीं = 2D orb, crash नहीं", v.contains("onFail"))
        val s = src("dkai/DkaiScreen.kt")
        assertTrue(s.contains("centerCore?.pause()") && s.contains("centerCore?.resume()"))
        assertTrue(s.contains("coreFailed = true"))
    }

    // ------------------------------------------------------------------ असली घटनाओं से जुड़ाव
    @Test fun wiredToRealEvents() {
        val s = src("dkai/DkaiScreen.kt")
        assertTrue("आधार हालत = असली voice status", s.contains("DKCoreStateManager.setBase(com.dk.assistant.dkai.core.DKCoreStateManager.fromStatus(st.name))"))
        assertTrue("माइक सिर्फ़ जब DK न बोल रहा", s.contains("private fun coreMic(): Float = if (DKState.live && !DKState.micMuted && DKState.mode != Mode.SPEAKING) DKState.level else 0f"))
        assertTrue("DK की आवाज़ = असली बजती आवाज़", s.contains("VoiceLevel.level()"))
        assertTrue(src("Memory.kt").contains("CoreState.MEMORY_SAVING) { writeArr(c, \"dk_facts.json\""))
        val lm = src("LocalMemory.kt")
        assertTrue(lm.contains("CoreState.MEMORY_SAVING, System.currentTimeMillis())") && lm.contains("DKCoreStateManager.end(core, System.currentTimeMillis(), saved)"))
        assertEquals(2, Regex("CoreState.MEMORY_RETRIEVING").findAll(lm).count())
        val boss = src("BossCheckActivity.kt")
        assertTrue(boss.contains("CoreState.SECURE") && boss.contains("coreEnd(ok && why == \"OK\")") && boss.contains("coreEnd(false)"))
        val lock = src("AppLockActivity.kt")
        assertTrue(lock.contains("CoreState.SECURE") && lock.contains("coreEnd(true)") && lock.contains("coreEnd(false)"))
        // हालत कभी टाइमर से तय नहीं
        val m = src("dkai/core/DKCoreStateManager.kt")
        assertFalse(m.contains("postDelayed") || m.contains("Timer(") || m.contains("delay("))
    }

    @Test fun settingsInOrbAndFaceAndLook() {
        // मालिक (29 नवंबर 2026): Core की अलग सेटिंग पूरी हटी; Core ORB "ओर्ब और चेहरा › ओर्ब का आकार" की सूची में
        val a = src("SettingsActivity.kt")
        assertTrue(a.contains("\"orb\" -> { title.text = \"ओर्ब और चेहरा\"; secOrb(); secIsland() }"))
        val look = src("SettingsLook.kt")
        assertFalse("secCore हटा", a.contains("secCore") || look.contains("secCore()"))
        assertFalse("SettingsCore.kt हटा", java.io.File(java.io.File(if (java.io.File("src/main").exists()) "src/main/java/com/dk/assistant" else "app/src/main/java/com/dk/assistant"), "SettingsCore.kt").exists())
        assertTrue(com.dk.assistant.Shapes.STYLES.any { it.first == com.dk.assistant.CoreOrbs.DK })
        assertTrue("DK Core चुनो = होम पर DK Core", look.contains("if (chosen == CoreOrbs.DK) com.dk.assistant.dkai.DkaiOrbs.CORE else com.dk.assistant.dkai.DkaiOrbs.CLASSIC"))
        assertTrue(com.dk.assistant.dkai.DkaiOrbs.ORBS.any { it.first == com.dk.assistant.dkai.DkaiOrbs.CORE })
        assertEquals(com.dk.assistant.dkai.DkaiOrbs.CORE, com.dk.assistant.dkai.DkaiOrbs.valid("core"))
    }

    @Test fun coreIsTheDefaultOrb() {
        // मालिक (29 नवंबर 2026): "Core को default orb बना दो" - नया फ़ोन / कुछ न चुना = होम पर DK Core
        assertEquals(com.dk.assistant.dkai.DkaiOrbs.CORE, com.dk.assistant.dkai.DkaiOrbs.DEFAULT)
        assertEquals(com.dk.assistant.dkai.DkaiOrbs.CORE, com.dk.assistant.dkai.DkaiOrbs.valid(null))
        // मालिक (27 दिसंबर 2026): "पहला अपने-आप चुना रहे" - होम पर कुछ न चुना = पहला नया पात्र (DKAI orb default वैसा ही)
        assertEquals(com.dk.assistant.dkai.HomeAvatars.DEFAULT_ID, com.dk.assistant.dkai.HomeAvatars.shownId(null))
        assertEquals("dk_char_01", com.dk.assistant.dkai.HomeAvatars.DEFAULT_ID)
        assertTrue(src("dkai/DkaiOrbs.kt").contains("prefs(c).getString(PREF, DEFAULT)"))
        // GLES 3 न मिले = 2D orb पर लौटना (crash नहीं)
        assertTrue(src("dkai/DkaiScreen.kt").contains("val core = DkaiOrbs.get(c) == DkaiOrbs.CORE && !coreFailed"))
    }
}
