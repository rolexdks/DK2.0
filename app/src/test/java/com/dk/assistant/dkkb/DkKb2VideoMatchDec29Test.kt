package com.dk.assistant.dkkb

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.dk2kb.Dk2Prefs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 29 दिसंबर 2026 (मालिक: "वीडियो में देखो कौन सा बटन टिपता है तो कौन सा रॉड नीचे आता है... सेम टू सेम, वही साउंड"):
 * वीडियो से निकाली typebar-तालिका, दबने की गहराई (व्यास का 12%), और वीडियो से काटी आवाज़ें.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkKb2VideoMatchDec29Test {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()

    @Before fun clean() { Dk2Prefs.p(c).edit().clear().commit() }

    private fun view(): DKTypewriterKeyboardView {
        val v = DKTypewriterKeyboardView(c, object : DKTypewriterKeyboardView.Listener {})
        val dm = v.resources.displayMetrics
        repeat(2) {
            v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        }
        return v
    }

    private fun dir(sub: String) = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "dkkb-shots/$sub") }.apply { mkdirs() }

    private fun shot(v: View, f: File) {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun key(v: DKTypewriterKeyboardView, label: String) = v.keys.first { it.key.label == label }
    private fun act(v: DKTypewriterKeyboardView, a: DkAction) = v.keys.first { it.key.action == a }

    @Test fun lettersPullTheVideoTypebars() {
        val v = view()
        val want = mapOf(
            "q" to 16, "w" to 14, "e" to 12, "r" to 10, "t" to 9, "y" to 7, "u" to 5, "i" to 4, "o" to 2, "p" to 0,
            // 30 दिसंबर 2026 (मालिक: नया वीडियो): A पर typebar 15 नीचे जाती है - 16 वाला assert बदला
            "a" to 15, "s" to 14, "d" to 12, "f" to 10, "g" to 8, "h" to 6, "j" to 4, "k" to 2, "l" to 1,
            "z" to 14, "x" to 12, "c" to 10, "v" to 8, "b" to 6, "n" to 4, "m" to 2,
        )
        for ((l, b) in want) {
            assertArrayEquals(l, intArrayOf(b), v.barsFor(key(v, l)))
            assertEquals(l, b, v.barFor(key(v, l)))
        }
        assertArrayEquals(intArrayOf(15, 16), v.barsFor(act(v, DkAction.SHIFT)))
        assertArrayEquals(intArrayOf(0, 1), v.barsFor(act(v, DkAction.DELETE)))
        assertArrayEquals(intArrayOf(0, 1, 2), v.barsFor(act(v, DkAction.ENTER)))
        assertArrayEquals(intArrayOf(4, 13), v.barsFor(key(v, ".")))
    }

    @Test fun pressedKeyMovesExactlyItsVideoTypebarsAndNothingElse() {
        val v = view()
        for (k in v.keys) {
            k.showPressedForShot(true)
            val down = DKTypewriterKeyboardView.BAR_X.indices.filter { v.barOffset(it) > 0.01f }.toSet()
            assertEquals(k.key.label, v.barsFor(k).toSet(), down)
            k.showPressedForShot(false)
        }
    }

    @Test fun travelIsTwelvePercentOfDiameter() {
        val v = view()
        val e = key(v, "e")
        assertTrue(e.diameter > 0f)
        // 30 दिसंबर 2026 (मालिक: नया वीडियो): वीडियो में बटन व्यास का ~9% (197% पर ~6px) दबता है - 12% वाला assert बदला
        assertEquals(e.diameter * 0.089f, e.pressTravel(), 0.01f)
        e.showPressedForShot(true)
        assertEquals(e.pressTravel(), e.translationY, 0.01f)
        // हुक खांचे के अंदर ही
        assertTrue(DKTypewriterKeyboardView.ROD_HOOK_TOP + DKTypewriterKeyboardView.ROD_DROP_PX < DKTypewriterKeyboardView.SLOT_BOTTOM)
    }

    private fun wav(name: String): ByteArray {
        val f = listOf(File("src/main/res/raw/$name.wav"), File("app/src/main/res/raw/$name.wav")).first { it.exists() }
        return f.readBytes()
    }

    @Test fun videoSoundsAreShortMonoPcm() {
        for (n in listOf("dk_key_click", "dk_key_click_2", "dk_key_click_3", "dk_key_click_4", "dk_key_click_5",
            "dk_key_space", "dk_key_delete", "dk_key_return", "dk_key_123")) {
            val b = wav(n)
            val bb = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            assertEquals(n, 1, bb.getShort(22).toInt())
            assertEquals(n, 48000, bb.getInt(24))
            assertEquals(n, 16, bb.getShort(34).toInt())
            val sec = (b.size - 44) / 2 / 48000.0
            assertTrue("$n $sec", sec in 0.22..0.46)
        }
        assertTrue(wav("dk_key_delete_repeat").size > 44)
    }

    @Test fun softLevelsAndRotation() {
        assertEquals(4, DkKbSound.Soft.values().size)
        assertTrue(DkKbSound.Soft.SOFTEST.gain < DkKbSound.Soft.SOFTER.gain)
        assertTrue(DkKbSound.Soft.SOFTER.gain < DkKbSound.Soft.SOFT.gain)
        assertEquals(1f, DkKbSound.Soft.DEFAULT.gain, 0f)
    }

    /** recording: "hello world." - हर 20ms एक frame (वीडियो जैसा: 40ms नीचे, 40ms टिका, 140ms ऊपर) */
    @Test fun recordPressFrames() {
        val v = view()
        val d = dir("rec").apply { listFiles()?.forEach { it.delete() } }
        val text = "hello world."
        val step = 260
        val frames = 20
        val total = text.length * step + 400
        val log = StringBuilder()
        text.forEachIndexed { i, ch -> log.append("${i * step + 200} $ch\n") }
        File(d, "events.txt").writeText(log.toString())
        var n = 0
        var t = 0
        while (t < total) {
            for (k in v.keys) k.poseForShot(0f)
            text.forEachIndexed { i, ch ->
                val dt = t - (i * step + 200)
                val p = when {
                    dt < 0 -> 0f
                    dt < 40 -> dt / 40f
                    dt < 80 -> 1f
                    dt < 220 -> 1f - (dt - 80) / 140f
                    else -> 0f
                }
                if (p > 0f) {
                    val k = if (ch == ' ') act(v, DkAction.SPACE) else key(v, ch.toString())
                    k.poseForShot(p)
                }
            }
            shot(v, File(d, "f%04d.png".format(n++)))
            t += frames
        }
    }
}
