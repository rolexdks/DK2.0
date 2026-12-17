package com.dk.assistant.typewriter

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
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
import kotlin.math.abs

/**
 * 17 दिसंबर 2026 (मालिक: "बटन दबे तो उससे जुड़ी हर रॉड साथ खिसककर नीचे आए - Space की 3-4 रॉड हों तो सब; और जहाँ रॉड
 * जुड़ी है वहाँ भी लगे कि खिसक रही है"). हिसाब की जाँच + असली परतें (TwPhotoLayers + TwKeyboardView, सेवा जैसी)
 * रेंडर करके दबे / छूटे बटन की तस्वीरें build/tw-shots/rods_*.png में.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class TwLinkedRodsDec17Test {
    private val dp = 2.75f
    private fun geo(rows: List<List<TwKey>> = TwLayouts.rows(TwLang.EN, TwPage.LETTERS, false)) =
        TwGeometry(411f * dp, 260f * dp, dp, rows, TwGeometry.DEFAULT_KEY_SCALE, false, photo = true)

    @Test fun wideKeysGetTwoRodsAndEveryRodHasACollarAtItsSlot() {
        val g = geo()
        val specs = TwRodMap.build(g)
        val by = TwRodMap.byKey(specs)
        listOf(TwKind.SHIFT, TwKind.DELETE, TwKind.ENTER).forEach { kind ->
            val i = g.keys.indexOfFirst { it.key.kind == kind }
            val k = g.keys[i]
            assertTrue("$kind दो रॉड वाला", TwRodMap.twin(g, k))
            val mine = by[i].orEmpty().map { specs[it] }
            assertEquals("$kind की 2 रॉड", 2, mine.count { it.kind == TwRodKind.LEVER })
            assertTrue(mine.all { it.cx > k.cap.l && it.cx < k.cap.r })
        }
        val space = g.keys.indexOfFirst { it.key.kind == TwKind.SPACE }
        assertEquals("Space = 2 रॉड + 2 bracket", 4, by[space]!!.size)
        // 123 (1.4 इकाई) और साधारण अक्षर: 1 रॉड
        assertEquals(1, by[g.keys.indexOfFirst { it.key.kind == TwKind.SYMBOLS }]!!.size)
        val d = g.keys.indexOfFirst { it.key.label == "d" }
        assertEquals(1, by[d]!!.size)
        assertTrue(!TwRodMap.twin(g, g.keys[d]))
        specs.filter { it.kind == TwRodKind.LEVER }.forEach { r ->
            val c = TwRodMap.collarRect(g, r.cx)
            val s = TwRodMap.slotRect(g, r.cx)
            assertEquals(r.cx, c.cx, 0.01f)
            assertTrue("collar रॉड से चौड़ा", c.w > r.w * 1.5f)
            assertTrue("collar खाँचे से पतला", c.w < s.w)
            // आराम में आधा खाँचे में (जोड़ पर), 6dp दबने पर पूरा बाहर = खिसकना दिखता है
            assertEquals(s.b, (c.t + c.b) / 2f, 0.01f)
            assertTrue(c.t + TwPhotoLayers.ROD_DP * dp > s.b)
            // collar रॉड पर ही बैठा (रॉड के ऊपर-नीचे के बीच)
            assertTrue(c.t > r.top && c.b < r.bottom)
            // रॉड का ऊपरी सिरा 6dp दबने पर भी housing के पीछे
            assertTrue(r.top + TwPhotoLayers.ROD_DP * dp < g.housing.b)
        }
        // Shift / Space वगैरह की रॉड किसी दूसरे बटन की रॉड पर नहीं चढ़ती (कम से कम आधा खाँचा दूर)
        specs.filter { it.kind == TwRodKind.LEVER }.forEach { a ->
            specs.filter { it.kind == TwRodKind.LEVER && it.key != a.key }.forEach { b ->
                assertTrue("${g.keys[a.key].key.label} / ${g.keys[b.key].key.label} की रॉड एक-दूसरे पर",
                    abs(a.cx - b.cx) >= TwRodMap.slotW(g) * 0.5f || (!TwRodMap.twin(g, g.keys[a.key]) && g.keys[a.key].key.kind != TwKind.SPACE &&
                        !TwRodMap.twin(g, g.keys[b.key]) && g.keys[b.key].key.kind != TwKind.SPACE))
            }
        }
        // हिंदी / चिह्न वाले पन्ने पर भी हर बटन की रॉड
        listOf(TwLayouts.rows(TwLang.HI, TwPage.LETTERS, false), TwLayouts.rows(TwLang.EN, TwPage.SYMBOLS, false)).forEach { rows ->
            val gg = geo(rows)
            val b = TwRodMap.byKey(TwRodMap.build(gg))
            assertTrue(gg.keys.indices.all { b[it]?.isNotEmpty() == true })
        }
        assertEquals(TwPhotoLayers.ROD_DP, TwPhotoKeyView.PRESS_DP, 0f)
        assertTrue(TwPhotoLayers.SLOT_DP in 0.5f..2f)
    }

    // ---------------- असली परतें ----------------

    private class Kb(val root: FrameLayout, val v: TwKeyboardView, val layers: TwPhotoLayers)

    private fun kb(): Kb {
        // असली window से जुड़ा (ViewPropertyAnimator / SpringAnimation तभी चलते हैं)
        val c = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val v = TwKeyboardView(c, object : TwKeyboardView.Listener {
            override fun onKey(k: TwKey) = Unit
            override fun onText(t: String) = Unit
            override fun onDeleteRepeat() = Unit
            override fun onCursor(steps: Int) = Unit
            override fun onSwipeWord(path: String) = Unit
            override fun onZone(z: TwZone, slot: Int, long: Boolean) = Unit
            override fun onSpaceLong() = Unit
            override fun onQuick(item: TwKeyboardView.Quick) = Unit
            override fun onOneHand(action: Int) = Unit
            override fun onResizeDone(s: TwSize) = Unit
            override fun onResizeReset(): TwSize = TwSize(260f)
            override fun press(k: TwKey) = Unit
        })
        val layers = TwPhotoLayers(c)
        val root = FrameLayout(c)
        root.addView(layers, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        v.photo = layers
        root.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        val dm = v.resources.displayMetrics
        val w = dm.widthPixels / dm.density; val h = dm.heightPixels / dm.density
        v.setScreen(h)
        v.limits = TwSize.limits(w, h, 4)
        v.size = TwSize.default(w, h, false, false, 4)
        c.setContentView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (dm.heightPixels * 0.45f).toInt()))
        idle(50)
        return Kb(root, v, layers)
    }

    private fun layout(k: Kb) {
        val dm = k.root.resources.displayMetrics
        k.root.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((dm.heightPixels * 0.45f).toInt(), View.MeasureSpec.EXACTLY))
        k.root.layout(0, 0, k.root.measuredWidth, k.root.measuredHeight)
        k.v.geometry()
        k.layers.requestLayout()
        k.root.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((dm.heightPixels * 0.45f).toInt(), View.MeasureSpec.EXACTLY))
        k.root.layout(0, 0, k.root.measuredWidth, k.root.measuredHeight)
    }

    private fun shot(k: Kb, name: String): Bitmap {
        layout(k)
        val b = Bitmap.createBitmap(k.root.width, k.root.height, Bitmap.Config.ARGB_8888)
        k.root.draw(Canvas(b))
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "tw-shots") }.apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b
    }

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun touch(k: Kb, i: Int, action: Int) {
        val c = k.v.geometry().keys[i].cap
        val t = SystemClock.uptimeMillis()
        k.v.dispatchTouchEvent(MotionEvent.obtain(t, t, action, k.v.kb.left + c.cx, k.v.kb.top + c.cy, 0))
    }

    /** [r] (कीबोर्ड के अंदर के px) में कितने पिक्सल बदले */
    private fun diff(k: Kb, a: Bitmap, b: Bitmap, r: TwRect): Int {
        val ox = k.v.left + k.v.kb.left; val oy = k.v.top + k.v.kb.top
        var n = 0
        for (y in (oy + r.t).toInt()..(oy + r.b).toInt()) for (x in (ox + r.l).toInt()..(ox + r.r).toInt()) {
            if (x !in 0 until a.width || y !in 0 until a.height) continue
            val p = a.getPixel(x, y); val q = b.getPixel(x, y)
            if (abs((p shr 8 and 0xFF) - (q shr 8 and 0xFF)) > 12) n++
        }
        return n
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi") fun pressingMovesEveryLinkedRodCollarAndJoint() {
        val k = kb()
        val rest = shot(k, "rods_00_rest")
        val g = k.v.geometry()
        val specs = TwRodMap.build(g)
        val by = TwRodMap.byKey(specs)
        val dpx = k.v.resources.displayMetrics.density
        for ((name, pick) in listOf<Pair<String, (TwKeyGeo) -> Boolean>>(
            "d" to { it.key.label == "d" },
            "space" to { it.key.kind == TwKind.SPACE },
            "shift" to { it.key.kind == TwKind.SHIFT },
            "enter" to { it.key.kind == TwKind.ENTER },
        )) {
            val i = g.keys.indexOfFirst(pick)
            touch(k, i, MotionEvent.ACTION_DOWN)
            idle(120)
            // सब जुड़ी रॉड / bracket / collar सच में दबे
            val linked = k.layers.links[i].orEmpty()
            assertEquals("$name: हर रॉड + हर collar", by[i]!!.size + by[i]!!.count { specs[it].kind == TwRodKind.LEVER }, linked.size)
            linked.forEach { assertTrue("$name: ${it.translationY}", it.down && abs(it.translationY - TwPhotoLayers.ROD_DP * dpx) < 0.5f) }
            k.layers.slotLinks[i].orEmpty().forEach { assertTrue("$name खाँचा", it.down && it.translationY > 0f) }
            val pressed = shot(k, "rods_${name}_pressed")
            // हर रॉड के जोड़ (collar + खाँचे के मुँह) पर तस्वीर सच में बदली
            by[i]!!.map { specs[it] }.filter { it.kind == TwRodKind.LEVER }.forEach { r ->
                val c = TwRodMap.collarRect(g, r.cx)
                val zone = TwRect(c.l, c.t, c.r, c.b + TwPhotoLayers.ROD_DP * dpx)
                assertTrue("$name: जोड़ पर खिसकना नहीं दिखा", diff(k, rest, pressed, zone) > 20)
            }
            touch(k, i, MotionEvent.ACTION_UP)
            idle(900)
            k.layers.links[i].orEmpty().forEach { assertTrue("$name: वापस", !it.down && abs(it.translationY) < 0.5f) }
            if (name == "shift") { touch(k, i, MotionEvent.ACTION_DOWN); touch(k, i, MotionEvent.ACTION_UP); idle(900) }
        }
        shot(k, "rods_99_released")
    }
}
