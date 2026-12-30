package com.dk.assistant.dkkb

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.dk2kb.Dk2Prefs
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
 * 17 दिसंबर 2026 (मालिक: "KB2 में रॉड का काम शुरू करो, जुड़ी पूरी कड़ी साथ नीचे आए"):
 * बटन दबाओ = उसकी टोपी की पूरी कड़ी (लीवर + जोड़) नीचे; पास पूरी, दूर थोड़ी कम (जोड़ पर खिसकना); प्लेट कभी नहीं.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkKb2LinkedRodsDec17Test {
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

    private fun shot(v: View, name: String): Bitmap {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "dkkb-shots") }.apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b
    }

    private fun lum(p: Int) = (Color.red(p) + Color.green(p) + Color.blue(p)) / 3
    private fun key(v: DKTypewriterKeyboardView, label: String) = v.keys.first { it.key.label == label }
    private fun act(v: DKTypewriterKeyboardView, a: DkAction) = v.keys.first { it.key.action == a }

    @Test fun topLayerSplitsIntoChains() {
        val v = view()
        // 17 दिसंबर 2026 (मालिक का बदलाव: "सबका सेपरेट रोड"): जुड़े टुकड़े अब हर टोपी की अलग रॉड में बँटते हैं - 12..30 से ज़्यादा
        assertTrue("कड़ियाँ मिलीं (${v.links.chains.size})", v.links.chains.size in 30..80)
    }

    @Test fun everyLetterHasItsChain() {
        val v = view()
        for (ch in "qwertyuiopasdfghjklzxcvbnm") assertTrue("$ch की कड़ी", v.chainsFor(key(v, ch.toString())).isNotEmpty())
    }

    /**
     * 17 दिसंबर 2026 (मालिक का बदलाव: "E दबाता हूँ तो चार रोड एक साथ नीचे आता है... सबका सेपरेट रोड होना चाहिए"):
     * पहले यहाँ q / a / Shift और d / e / s एक ही कड़ी और d के नीचे 3+ typebar जाँचे जाते थे. अब वही test नए नियम से:
     * हर बटन की अपनी अलग रॉड, और कोई पड़ोसी typebar साथ नहीं.
     */
    @Test fun linkedKeysShareOneChain() {
        val v = view()
        val q = v.chainsFor(key(v, "q")).toSet()
        assertTrue("q / a अलग रॉड", q.intersect(v.chainsFor(key(v, "a")).toSet()).isEmpty())
        val e = v.chainsFor(key(v, "e")).toSet()
        for (n in listOf("d", "s")) assertTrue("e / $n अलग रॉड", e.intersect(v.chainsFor(key(v, n)).toSet()).isEmpty())
        assertTrue("q और p अलग", q.intersect(v.chainsFor(key(v, "p")).toSet()).isEmpty())
        assertTrue("Enter = दो कड़ियाँ", v.chainsFor(act(v, DkAction.ENTER)).size >= 2)
        assertTrue("d के साथ कोई पड़ोसी typebar नहीं", v.linkedBars(key(v, "d")).isEmpty())
        assertTrue("q के साथ कोई typebar नहीं", v.linkedBars(key(v, "q")).isEmpty())
        assertTrue("Space की ऊपर कोई टोपी नहीं", v.chainsFor(act(v, DkAction.SPACE)).isEmpty())
    }

    @Test fun hangingPiecesBelongToChains() {
        // मालिक (17 दिसंबर): "जो रॉड लगा हुआ है, वो भी नीचे आना चाहिए" - छड़ वाले हिस्से की लटकी डंडियाँ कड़ियों से जुड़ीं
        val v = view()
        val pieces = v.links.pieces
        assertTrue("लटके टुकड़े मिले (${pieces.size})", pieces.size >= 6)
        assertTrue("हर टुकड़ा छड़ से जुड़ी कड़ी का", pieces.all { v.links.chains[it.chain].anchored })
        assertTrue("r की कड़ी के नीचे स्प्रिंग वाली डंडी", pieces.any { p -> p.chain in v.chainsFor(key(v, "r")) })
    }

    @Test fun pressedChainOffsets() {
        val v = view()
        val d = key(v, "d")
        d.showPressedForShot(true)
        shot(v, "x")
        val t = d.translationY
        val i = v.chainsFor(d).first()
        val ch = v.links.chains[i]
        val ky = v.keyChassis(d)[1]
        val near = (0..ch.rows).minByOrNull { kotlin.math.abs(ch.t + (ch.b - ch.t) * it / ch.rows.toFloat() - ky) }!!
        assertEquals("बटन के पास पूरी कड़ी उतनी ही नीचे", t, v.chainOffset(i, near), 0.5f)
        // मालिक: "जितना भी दब रहा है, उतना" - ऊपर से नीचे तक पूरी कड़ी बराबर नीचे
        for (r in 0..ch.rows) assertEquals("पंक्ति $r भी पूरी नीचे", t, v.chainOffset(i, r), 0.01f)
        val other = v.chainsFor(key(v, "p")).first()
        assertEquals("दूसरी कड़ी अपनी जगह", 0f, v.chainOffset(other, 0), 0f)
        d.showPressedForShot(false); shot(v, "x")
        assertEquals("छोड़ा = वापस", 0f, v.chainOffset(i, near), 0f)
    }

    @Test fun spacePullsShaftChains() {
        val v = view()
        val sp = act(v, DkAction.SPACE)
        sp.showPressedForShot(true); shot(v, "x")
        // 17 दिसंबर 2026 (मालिक: "स्पेस दबाए तो दो ही रॉड ऊपर का नीचे आए"): पहले छड़ से जुड़ी हर कड़ी (>= 4) - अब Space की
        // अपनी दो लंबी रॉड, पूरी (हर पंक्ति) Space जितनी नीचे
        val rods = v.links.chains.indices.filter { v.links.chains[it].spaceRod }
        assertEquals("Space की दो रॉड", 2, rods.size)
        for (i in rods) for (r in 0..v.links.chains[i].rows) assertEquals(sp.translationY, v.chainOffset(i, r), 0.01f)
    }

    private fun pixelsMoved(a: Bitmap, b: Bitmap, v: DKTypewriterKeyboardView, ch: DkRodLinks.Chain): Int {
        val sx = v.chassisW / 1240f; val ox = v.chassisX; val sy = v.chassisH / 719f // 30 दिसंबर 2026: chassis block अब Keyboard Size से, बीच में
        var n = 0
        for (y in ch.t until ch.b step 2) for (x in ch.l until ch.r step 2) {
            val px = (ox + x * sx).toInt(); val py = (v.toolbarH + y * sy).toInt()
            if (kotlin.math.abs(lum(a.getPixel(px, py)) - lum(b.getPixel(px, py))) > 12) n++
        }
        return n
    }

    @Test fun renderedChainMovesPlateStays() = listOf(false, true).forEach { dark ->
        val v = view(); v.darkMode = dark
        v.keys.forEach { it.visibility = View.INVISIBLE }
        val tag = if (dark) "dark" else "light"
        val rest = shot(v, "70_link_${tag}_rest")
        val d = key(v, "d"); val sp = act(v, DkAction.SPACE)
        val sh = act(v, DkAction.SHIFT); val en = act(v, DkAction.ENTER)
        for ((k, n) in listOf(d to "d", sp to "space", sh to "shift", en to "enter")) {
            k.showPressedForShot(true)
            val down = shot(v, "71_link_${tag}_$n")
            for (i in v.chainsFor(k)) assertTrue("$n: कड़ी $i खिसकी", pixelsMoved(rest, down, v, v.links.chains[i]) > 40)
            k.showPressedForShot(false)
        }
        // q/a/Shift वाली कड़ी नहीं दबी = p की कड़ी एक भी पिक्सेल नहीं बदली
        d.showPressedForShot(true)
        val down = shot(v, "72_link_${tag}_d_again")
        for (i in v.chainsFor(key(v, "p"))) assertEquals(0, pixelsMoved(rest, down, v, v.links.chains[i]))
        d.showPressedForShot(false)
        // बटन के साथ पूरी तस्वीरें
        v.keys.forEach { it.visibility = View.VISIBLE }
        shot(v, "73_link_${tag}_keys_rest")
        listOf(d, sp).forEach { it.showPressedForShot(true) }
        shot(v, "74_link_${tag}_keys_d_space")
        listOf(d, sp).forEach { it.showPressedForShot(false) }
        val after = run { v.keys.forEach { it.visibility = View.INVISIBLE }; shot(v, "75_link_${tag}_rest_again") }
        var diff = 0
        for (y in 0 until rest.height step 4) for (x in 0 until rest.width step 4) if (rest.getPixel(x, y) != after.getPixel(x, y)) diff++
        assertEquals("छोड़ने पर बिल्कुल पहले जैसा", 0, diff)
    }
}
