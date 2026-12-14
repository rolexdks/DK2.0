package com.dk.assistant.dkai

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.PersonaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** 14 दिसंबर 2026 (मालिक, "Dynamic Multi-Agent Home Orb"): हर किरदार का अपना orb, बदलते समय ~500ms में घुलकर */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class DynamicAgentOrbDec14Test {
    private val c: Application get() = ApplicationProvider.getApplicationContext()
    private fun src(p: String) = listOf(File("src/main/java/com/dk/assistant/$p"), File("app/src/main/java/com/dk/assistant/$p")).first { it.exists() }.readText()

    @Test fun themesMatchOwnerHex() {
        assertEquals(0xFF00D2FF.toInt(), OrbThemeConfig.DK.primary); assertEquals(0xFF0055FF.toInt(), OrbThemeConfig.DK.secondary)
        assertEquals(0xFF00FF9D.toInt(), OrbThemeConfig.FRIDAY.primary); assertEquals(0xFF00B8D4.toInt(), OrbThemeConfig.FRIDAY.secondary)
        assertEquals(0xFF7B00FF.toInt(), OrbThemeConfig.VENOM.primary); assertEquals(0xFF0A0014.toInt(), OrbThemeConfig.VENOM.secondary)
        assertEquals(0xFFFF9900.toInt(), OrbThemeConfig.JARVIS.primary); assertEquals(0xFFFFD700.toInt(), OrbThemeConfig.JARVIS.secondary)
        assertEquals(0xFFFF002B.toInt(), OrbThemeConfig.ULTRON.primary); assertEquals(0xFF1A0005.toInt(), OrbThemeConfig.ULTRON.secondary)
        assertEquals(listOf(OrbStyle.PLASMA, OrbStyle.RINGS, OrbStyle.TENDRILS, OrbStyle.HUD, OrbStyle.ARCS), OrbThemeConfig.ALL.map { it.style })
        for (p in PersonaType.values()) assertEquals(p, OrbThemeConfig.of(p).agent)
        assertEquals(500L, OrbThemeConfig.MORPH_MS)
    }

    private fun shot(v: View, px: Int = 320): Bitmap {
        v.measure(View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, px, px)
        val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        Canvas(b).apply { drawColor(0xFF05070D.toInt()); v.draw(this) }
        return b
    }

    @Test fun morphTakesAbout500ms() {
        var who = PersonaType.DK
        var now = 1_000L
        var settled = 0
        val o = DynamicAgentOrb(c).apply { agent = { who }; clock = { now }; onSettled = { settled++ } }
        shot(o)
        assertEquals(PersonaType.DK, o.shown); assertFalse(o.morphing)
        who = PersonaType.ULTRON
        o.sync()
        assertEquals(PersonaType.ULTRON, o.shown); assertTrue(o.morphing); assertEquals(0f, o.morphProgress, 0.001f)
        now += 250; shot(o); assertEquals(0.5f, o.morphProgress, 0.01f); assertTrue(o.morphing)
        now += 260; assertFalse(o.morphing); assertEquals(1f, o.morphProgress, 0.001f)
        shot(o)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(1, settled)
    }

    @Test fun eachAgentLooksDifferent_andShots() {
        val out = File("build/dkorb-shots").apply { mkdirs() }
        val sums = HashSet<Long>()
        for (p in PersonaType.values()) for ((name, st) in listOf("idle" to -1, "speak" to FluidOrbView.SPEAK)) {
            val o = DynamicAgentOrb(c).apply { agent = { p }; call = { st }; level = { if (st >= 0) 0.7f else 0f }; active = { st >= 0 } }
            repeat(6) { shot(o) }
            val b = shot(o)
            File(out, "orb_${p.name.lowercase()}_$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            // बीच का रंग किरदार का
            var s = 0L
            for (y in 0 until b.height step 8) for (x in 0 until b.width step 8) s = s * 31 + b.getPixel(x, y)
            sums += s
        }
        assertEquals(10, sums.size)
    }

    @Test fun wiredOnHome() {
        val s = src("dkai/DkaiScreen.kt")
        assertTrue(s.contains("centerAgent = DynamicAgentOrb(c)"))
        assertTrue(s.contains("AgentState.activeAgentState.value"))
        assertTrue(s.contains("PersonaCore.ORB_PREF"))
        assertTrue(src("PersonaCore.kt").contains("AgentState.set("))
    }
}
