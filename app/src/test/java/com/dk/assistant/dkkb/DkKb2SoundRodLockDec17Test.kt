package com.dk.assistant.dkkb

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.dk2kb.Dk2Prefs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

/**
 * 17 दिसंबर 2026 (मालिक: "Upgrade ONLY the sound engine and mechanical steel rod animations"):
 * 1) असली टाइपराइटर की 5 .wav (16-bit PCM mono, 0ms शुरुआती खामोशी, < 200ms, Enter < 350ms), SoundPool 10 streams,
 *    सुर 0.96–1.04 (अक्षर) / 0.90–0.98 (Space, ⌫), आवाज़ ACTION_DOWN पर.
 * 2) हर बटन सिर्फ़ अपनी रॉड: दबाओ = पहले जितनी नीचे, हुक ऊपर के खांचे के अंदर (45ms Accelerate), छोड़ो = 0% (90ms Decelerate), हर रॉड अलग.
 * 3) Caps Lock = सबसे बाएँ की 2 रॉड नीचे टिकीं + ⇧ टोपी गहरी; बाकी अक्षर अपनी रॉड से; बंद = दोनों ऊपर.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkKb2SoundRodLockDec17Test {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun idleFor(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms))

    @Before fun clean() { Dk2Prefs.p(c).edit().clear().commit() }
    // चलता animator अगले test को न बिगाड़े
    @After fun settle() { idleFor(2000) }

    private val raw get() = listOf(File("src/main/res/raw"), File("app/src/main/res/raw")).first { it.isDirectory }

    private class Wav(val format: Int, val channels: Int, val rate: Int, val bits: Int, val samples: ShortArray)

    private fun readWav(f: File): Wav {
        val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val tag = { n: Int -> String(ByteArray(n).also { b.get(it) }, Charsets.US_ASCII) }
        assertEquals("${f.name}: RIFF (HTML / टूटी फ़ाइल नहीं)", "RIFF", tag(4)); b.int
        assertEquals("${f.name}: WAVE", "WAVE", tag(4))
        var format = 0; var ch = 0; var rate = 0; var bits = 0; var data: ShortArray? = null
        while (b.remaining() >= 8) {
            val id = tag(4); val size = b.int
            val start = b.position()
            when (id) {
                "fmt " -> { format = b.short.toInt(); ch = b.short.toInt(); rate = b.int; b.int; b.short; bits = b.short.toInt() }
                "data" -> data = ShortArray(size / 2).also { s -> for (i in s.indices) s[i] = b.short }
            }
            b.position(start + size + (size and 1))
        }
        return Wav(format, ch, rate, bits, data ?: ShortArray(0))
    }

    @Test fun allFiveTypewriterSoundsAreRealTrimmedPcmWav() {
        val limits = mapOf(
            "typewriter_key" to 200, "typewriter_space" to 200, "typewriter_backspace" to 200,
            "typewriter_enter" to 350, "typewriter_shift" to 200,
            "typewriter_key_2" to 200, "typewriter_key_3" to 200, "typewriter_key_4" to 200,
            "typewriter_backspace_repeat" to 200, "typewriter_return_bell" to 350,
        )
        for ((n, maxMs) in limits) {
            val f = File(raw, "$n.wav")
            assertTrue("$n.wav है", f.isFile && f.length() > 1000)
            assertFalse("$n: पुरानी .ogg नहीं (एक ही नाम दो बार)", File(raw, "$n.ogg").exists())
            val w = readWav(f)
            assertEquals("$n: PCM", 1, w.format)
            assertEquals("$n: mono", 1, w.channels)
            assertEquals("$n: 16-bit", 16, w.bits)
            assertTrue("$n: आवाज़ है", w.samples.isNotEmpty())
            val ms = w.samples.size * 1000.0 / w.rate
            assertTrue("$n: $ms ms < $maxMs", ms in 20.0..maxMs.toDouble())
            val peak = w.samples.maxOf { kotlin.math.abs(it.toInt()) }
            assertTrue("$n: खाली / धीमी नहीं ($peak)", peak > 8000)
            // 0ms शुरुआती खामोशी: पहले 1ms में ही चोट (चोटी का 10%)
            val first = w.samples.indexOfFirst { kotlin.math.abs(it.toInt()) >= peak / 10 }
            assertTrue("$n: शुरुआत में खाली हवा नहीं (${first * 1000.0 / w.rate} ms)", first in 0..(w.rate / 1000))
        }
    }

    @Test fun soundPoolTenStreamsAndPitchRanges() {
        assertEquals(10, DkKbSound.MAX_STREAMS)
        val r = Random(7)
        repeat(500) {
            assertTrue(DkKbSound.rateFor(DkKbSound.Kind.KEY, r) in 0.96f..1.04f)
            assertTrue(DkKbSound.rateFor(DkKbSound.Kind.SPACE, r) in 0.90f..0.98f)
            assertTrue(DkKbSound.rateFor(DkKbSound.Kind.BACKSPACE, r) in 0.90f..0.98f)
        }
        val src = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val s = File(src, "com/dk/assistant/dkkb/DkKbSound.kt").readText()
        assertTrue(s.contains("USAGE_ASSISTANCE_SONIFICATION"))
        for (n in listOf("typewriter_key", "typewriter_space", "typewriter_backspace", "typewriter_enter", "typewriter_shift"))
            assertTrue("$n लोड होती है", s.contains("R.raw.$n,"))
        val host = File(src, "com/dk/assistant/dkkb/DkPhotoHost.kt").readText()
        assertTrue("⇧ = लीवर की आवाज़", host.contains("DkAction.SHIFT -> DkKbSound.Kind.SHIFT"))
    }

    private fun attached(downs: MutableList<DkKey> = ArrayList()): DKTypewriterKeyboardView {
        val v = DKTypewriterKeyboardView(c, object : DKTypewriterKeyboardView.Listener {
            override fun onKeyDown(key: DkKey) { downs += key }
        })
        val a = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        a.setContentView(v)
        val dm = v.resources.displayMetrics
        repeat(2) {
            v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        }
        idle()
        return v
    }

    private fun touch(k: View, action: Int) {
        val t = SystemClock.uptimeMillis()
        val e = MotionEvent.obtain(t, t, action, k.width / 2f, k.height / 2f, 0)
        k.dispatchTouchEvent(e); e.recycle()
    }

    @Test fun soundFiresOnActionDownNotUp() {
        val downs = ArrayList<DkKey>()
        val v = attached(downs)
        val k = v.keys.first { it.key.label == "g" }
        touch(k, MotionEvent.ACTION_DOWN)
        assertEquals("उँगली लगते ही आवाज़", listOf("g"), downs.map { it.label })
        touch(k, MotionEvent.ACTION_UP)
        assertEquals("छोड़ने पर दोबारा नहीं", 1, downs.size)
    }

    @Test fun eachRodPlungesOnlyItsOwnFifteenToTwentyPercentAndSpringsBack() {
        // 30 दिसंबर 2026 (मालिक का spec, Part 3: "0-75ms नीचे... 150-250ms वापस ऊपर"): पहले 45 / 90ms
        assertEquals(75L, TypewriterKeyView.ROD_DOWN_MS)
        assertEquals(100L, TypewriterKeyView.ROD_UP_MS)
        assertTrue(TypewriterKeyView.ROD_DOWN_EASE is android.view.animation.AccelerateInterpolator)
        assertTrue(TypewriterKeyView.ROD_UP_EASE is android.view.animation.DecelerateInterpolator)
        // मालिक: "गैप से बाहर नहीं आना चाहिए, गैप के एंड तक" - दबी रॉड का हुक ऊपर के खांचे के अंदर ही
        val hook = DKTypewriterKeyboardView.ROD_HOOK_TOP + DKTypewriterKeyboardView.ROD_DROP_PX
        assertTrue("हुक खांचे के अंदर ($hook)", hook in DKTypewriterKeyboardView.SLOT_TOP.toFloat()..(DKTypewriterKeyboardView.SLOT_BOTTOM - 10).toFloat())
        val v = attached()
        val travel = v.rodTravel()
        // 29 दिसंबर 2026 (मालिक: वीडियो जैसा सेम टू सेम): वीडियो में हुक चौड़ाई का ~0.83% नीचे आता है
        assertTrue("वीडियो जितनी ($travel)", travel in v.width * 0.007f..v.width * 0.011f)
        val e = v.keys.first { it.key.label == "e" }
        val t = v.keys.first { it.key.label == "t" }
        val be = v.barFor(e); val bt = v.barFor(t)
        assertTrue(be >= 0 && bt >= 0 && be != bt)
        e.press(); t.press(); idleFor(100)
        assertEquals("e की रॉड पूरी नीचे", travel, v.barOffset(be), 0.5f)
        assertEquals("t की रॉड पूरी नीचे", travel, v.barOffset(bt), 0.5f)
        for (i in DKTypewriterKeyboardView.BAR_X.indices) if (i != be && i != bt) assertEquals("रॉड $i अपनी जगह", 0f, v.barOffset(i), 0f)
        e.release(fire = false); idleFor(200)
        assertEquals("e छोड़ा = 0%", 0f, v.barOffset(be), 0.5f)
        assertEquals("t अब भी दबा = नीचे ही (अलग animation)", travel, v.barOffset(bt), 0.5f)
        t.release(fire = false); idleFor(200)
        assertEquals(0f, v.barOffset(bt), 0.5f)
    }

    @Test fun capsLockKeepsTwoLeftmostRodsDownAndDarkensShift() {
        val v = attached()
        val travel = v.rodTravel()
        val shift = v.keys.first { it.key.action == DkAction.SHIFT }
        assertFalse(shift.locked)
        v.shift = DKTypewriterKeyboardView.Shift.ONCE; idleFor(200)
        assertEquals("एक बार ⇧ = ताला नहीं", 0f, v.barOffset(0), 0f)
        v.shift = DKTypewriterKeyboardView.Shift.LOCK; idleFor(200)
        assertTrue("⇧ टोपी गहरी", shift.locked)
        for (i in DKTypewriterKeyboardView.LOCK_BARS) assertEquals("ताले की रॉड $i नीचे", travel, v.barOffset(i), 0.5f)
        for (i in DKTypewriterKeyboardView.BAR_X.indices) if (i !in DKTypewriterKeyboardView.LOCK_BARS) assertEquals("रॉड $i आराम में", 0f, v.barOffset(i), 0f)
        idleFor(1500)
        // 30 दिसंबर 2026 (मालिक: वीडियो जैसा सेम टू सेम): वीडियो में ⇧ की typebar 15, 16 - पहले सीधे 0 / 1 लिखे थे
        assertEquals("ताला = टिकी रहे", travel, v.barOffset(DKTypewriterKeyboardView.LOCK_BARS[0]), 0.5f)
        val g = v.keys.first { it.key.label.equals("g", true) }
        val bg = v.barFor(g)
        assertTrue(bg !in DKTypewriterKeyboardView.LOCK_BARS)
        g.press(); idleFor(100)
        assertEquals("बाकी अक्षर अपनी रॉड से", travel, v.barOffset(bg), 0.5f)
        g.release(fire = false); idleFor(200)
        assertEquals(0f, v.barOffset(bg), 0.5f)
        assertEquals("ताले की रॉड हिली नहीं", travel, v.barOffset(DKTypewriterKeyboardView.LOCK_BARS[1]), 0.5f)
        v.shift = DKTypewriterKeyboardView.Shift.OFF; idleFor(200)
        assertFalse(v.keys.first { it.key.action == DkAction.SHIFT }.locked)
        for (i in DKTypewriterKeyboardView.LOCK_BARS) assertEquals("ताला खुला = 0%", 0f, v.barOffset(i), 0.5f)
    }
}
