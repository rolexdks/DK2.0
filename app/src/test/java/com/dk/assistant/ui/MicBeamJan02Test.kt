package com.dk.assistant.ui

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/**
 * 2 जनवरी 2027 (मालिक: "माइक वाले हर टाइपिंग खाने पर घूमती रोशनी वाला घेरा; तभी दिखे जब माइक सच में सुन रहा हो;
 * बंद / गलती / स्क्रीन छोड़ी = तुरंत हटे; सिर्फ़ उसी खाने पर; DK कीबोर्ड में नहीं; एक साझा कोड; आकार न बदले").
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class MicBeamJan02Test {
    private fun src(p: String) = listOf("src/main/java/com/dk/assistant/$p", "app/src/main/java/com/dk/assistant/$p").map(::File).first { it.exists() }

    private fun field(a: Activity, root: FrameLayout): View = View(a).apply {
        background = GradientDrawable().apply { cornerRadius = 18 * resources.displayMetrics.density; setColor(0xFF202020.toInt()) }
        root.addView(this, FrameLayout.LayoutParams(900, 200))
    }

    private fun shot(v: View): Bitmap = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }

    @Test fun rules_sameLookAsComposeStarter() {
        assertEquals(2000L, MicBeamRules.PERIOD_MS)
        assertEquals(2.5f, MicBeamRules.STROKE_DP)
        assertEquals(listOf(Color.TRANSPARENT, 0xFFFFB347.toInt(), Color.WHITE, Color.TRANSPARENT), MicBeamRules.COLORS.toList())
        assertTrue(MicBeamRules.show(listening = true, attached = true))
        assertFalse(MicBeamRules.show(listening = false, attached = true))
        assertFalse(MicBeamRules.show(listening = true, attached = false))
    }

    @Test fun ringOnlyOnEdge_sizeSame_offAtOnce_andOnLeavingScreen() {
        val a = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = FrameLayout(a); a.setContentView(root)
        val f = field(a, root); val other = field(a, root)
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1080, 1920)
        val w = f.width; val h = f.height
        val before = shot(f)
        // Robolectric में animator का scale 0 (animation बंद) हो सकता है - फ़ोन जैसा 1 करो
        android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, 1f)
        val beam = MicBeam.on(f)
        val otherBeam = MicBeam.on(other)
        beam.set(true)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        assertTrue(beam.shown); assertFalse(otherBeam.shown)          // सिर्फ़ उसी खाने पर
        assertEquals(w, f.width); assertEquals(h, f.height)           // आकार वही
        val on = shot(f)
        // किनारे (ऊपर की लकीर) पर कहीं तो रोशनी, बीच में कुछ नहीं बदला
        assertTrue((0 until w).any { x -> on.getPixel(x, 2) != before.getPixel(x, 2) })
        assertEquals(before.getPixel(w / 2, h / 2), on.getPixel(w / 2, h / 2))
        // घूमता है: animator चालू, और कोण बदलने पर रोशनी किनारे पर खिसकती है
        assertTrue("animator चालू नहीं (enabled=${android.animation.ValueAnimator.areAnimatorsEnabled()})", beam.spinning)
        beam.angle = 0f; val at0 = shot(f)
        beam.angle = 120f; val later = shot(f)
        assertFalse(at0.sameAs(later))
        // बंद = उसी पल हटे
        beam.set(false)
        assertFalse(beam.shown); assertFalse(beam.spinning)
        val off = shot(f)
        assertTrue((0 until w).all { x -> off.getPixel(x, 2) == before.getPixel(x, 2) })
        // स्क्रीन छोड़ी (खाना हटा) = हटे, और हटे खाने पर दोबारा चालू न हो
        beam.set(true); assertTrue(beam.shown)
        root.removeView(f)
        assertFalse(beam.shown)
        beam.set(true); assertFalse(beam.shown)
    }

    @Test fun wiredOnEveryDictationField_notKeyboard() {
        // चैट / DK Computer / कोडिंग / Studio (स्टोरी) / SevenSymbols = DKComposer; DKAI होम + ChatActivity = DkaiScreen
        val comp = src("DKChatUi.kt").readText()
        assertTrue(comp.contains("MicBeam.on(this, ComposerShape.RADIUS_DP)"))
        assertTrue(comp.contains("if (dict === d0) beam.set(true)"))
        assertTrue(comp.contains("if (!on) beam.set(false)"))
        val home = src("dkai/DkaiScreen.kt").readText()
        assertTrue(home.contains("MicBeam.on(inputBox,"))
        assertTrue(home.contains("if (dictation != null) beam?.set(true)"))
        val fin = home.substring(home.indexOf("private fun finishDictation("))
        assertTrue(fin.indexOf("beam?.set(false)") in 0 until fin.indexOf("dd.stop()"))
        // DK कीबोर्ड में नहीं
        src("dkkb").walkTopDown().filter { it.extension == "kt" }.forEach { assertFalse(it.name, it.readText().contains("MicBeam")) }
        src("typewriter").walkTopDown().filter { it.extension == "kt" }.forEach { assertFalse(it.name, it.readText().contains("MicBeam")) }
        // एक ही साझा कोड
        val users = src("").walkTopDown().filter { it.extension == "kt" && it.readText().contains("class MicBeam") }.map { it.name }.toList()
        assertEquals(listOf("MicBeam.kt"), users)
    }
}
