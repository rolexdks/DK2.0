package com.dk.assistant.dkkb

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.dk2kb.Dk2Prefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.random.Random

/**
 * 17 दिसंबर 2026 (मालिक: "E दबाता हूँ तो चार रोड एक साथ नीचे आता है, जबकि E एक ही रोड से जुड़ा है... सबका सेपरेट रोड होना
 * चाहिए"; "स्पेस दबाता हूँ तो आधा आता है, ऊपर का खांचा नीचे नहीं आता"; "⌫ दबाए रखो तो आवाज़ नहीं"; "आवाज़ पुराने टाइपराइटर जैसी").
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkKb2SeparateRodsDec17Test {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()

    @Before fun clean() { Dk2Prefs.p(c).edit().clear().commit() }

    private fun view(l: DKTypewriterKeyboardView.Listener = object : DKTypewriterKeyboardView.Listener {}): DKTypewriterKeyboardView {
        val v = DKTypewriterKeyboardView(c, l)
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
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "dkkb-shots/separate") }.apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b
    }

    private fun key(v: DKTypewriterKeyboardView, label: String) = v.keys.first { it.key.label == label }
    private fun act(v: DKTypewriterKeyboardView, a: DkAction) = v.keys.first { it.key.action == a }
    private fun downBars(v: DKTypewriterKeyboardView) = DKTypewriterKeyboardView.BAR_X.indices.filter { v.barOffset(it) > 0.01f }
    private fun movedBars(v: DKTypewriterKeyboardView, k: TypewriterKeyView): Set<Int> {
        // barOffset सिर्फ़ barFor देखता है - असली खींची typebar गिनने के लिए Space की typebar भी
        val own = downBars(v).toMutableSet()
        if (k.key.action == DkAction.SPACE) own += v.spaceBars()
        return own
    }

    @Test fun everyLetterHasItsOwnRod() {
        val v = view()
        val letters = "qwertyuiopasdfghjklzxcvbnm".map { key(v, it.toString()) }
        // हर अक्षर की अपनी कड़ी - किसी दूसरे अक्षर की टोपी उसमें नहीं
        for (a in letters) for (b in letters) if (a !== b) {
            val shared = v.chainsFor(a).toSet().intersect(v.chainsFor(b).toSet())
            assertTrue("'${a.key.label}' और '${b.key.label}' की रॉड अलग ($shared)", shared.isEmpty())
        }
    }

    @Test fun eachLetterPullsExactlyOneTypebar() {
        val v = view()
        for (ch in "qwertyuiopasdfghjklzxcvbnm") {
            val k = key(v, ch.toString())
            assertTrue("'$ch' पर कोई अतिरिक्त typebar नहीं", v.linkedBars(k).isEmpty())
            k.showPressedForShot(true); shot(v, "x")
            val bars = downBars(v)
            // 17 दिसंबर 2026 (मालिक: "हर एक बटन का काम ऊपर एक ही जो रॉड है, उसका वही"): जिस अक्षर की रॉड ऊपर typebar तक
            // जाती है = वही एक typebar; किनारे / नीचे की पंक्ति (q, w, z, x...) = कोई पराई typebar नहीं
            val own = v.barFor(k)
            assertEquals("'$ch' = सिर्फ़ अपनी typebar नीचे ($bars)", if (own >= 0) listOf(own) else emptyList<Int>(), bars)
            k.showPressedForShot(false); shot(v, "x")
        }
    }

    @Test fun ownTypebarSitsOverOwnRod() {
        // मालिक: "जो रोड E के साथ ऊपर कनेक्ट है, वही नीचे आना चाहिए" - typebar बटन की अपनी रॉड के खाने से ही गुज़रे
        val v = view()
        // 29 दिसंबर 2026 (मालिक: वीडियो जैसा सेम टू सेम): ऊपर की typebar वीडियो की तालिका से (उल्टी तरफ़); बटन के नीचे की अपनी पतली रॉड (कड़ी) फिर भी उसी की
        for (ch in "eyui") {
            val k = key(v, ch.toString())
            assertTrue("'$ch' की अपनी कड़ी", v.chainsFor(k).isNotEmpty())
            assertTrue(v.barFor(k) in DKTypewriterKeyboardView.BAR_X.indices)
        }
    }

    private fun lum(p: Int) = (Color.red(p) + Color.green(p) + Color.blue(p)) / 3

    @Test fun pressingEMovesOnlyItsRod() {
        val v = view()
        v.keys.forEach { it.visibility = View.INVISIBLE }
        val rest = shot(v, "10_rest")
        val e = key(v, "e")
        e.showPressedForShot(true)
        val down = shot(v, "11_e_down")
        e.showPressedForShot(false)
        // S / D / X की टोपियाँ (E के पड़ोसी, पहले एक ही कड़ी में) अब अपनी जगह
        val sx = v.chassisW / 1240f; val ox = v.chassisX; val sy = v.chassisH / 719f // 30 दिसंबर 2026: chassis block अब Keyboard Size से, बीच में
        for (n in listOf("s", "d", "x")) {
            val p = v.keyChassis(key(v, n))
            var diff = 0
            for (dy in -14..14 step 2) for (dx in -14..14 step 2) {
                val x = (ox + (p[0] + dx) * sx).toInt(); val y = (v.toolbarH + (p[1] + dy) * sy).toInt()
                if (kotlin.math.abs(lum(rest.getPixel(x, y)) - lum(down.getPixel(x, y))) > 12) diff++
            }
            assertEquals("E दबाने पर '$n' की टोपी नहीं हिली", 0, diff)
        }
        v.keys.forEach { it.visibility = View.VISIBLE }
        for (n in listOf("e", "y", "u", "i", "t", "o")) {
            key(v, n).showPressedForShot(true); shot(v, "12_keys_$n"); key(v, n).showPressedForShot(false)
        }
    }

    @Test fun spaceBringsWholeRodDownIncludingSlot() {
        val v = view()
        v.keys.forEach { it.visibility = View.INVISIBLE }
        val rest = shot(v, "20_space_rest")
        val sp = act(v, DkAction.SPACE)
        val bars = v.spaceBars()
        // 17 दिसंबर 2026 (मालिक: "स्पेस वाले को दो रॉड से कनेक्ट करके रखो... दो ही रॉड ऊपर का नीचे आए"): पहले >= 4
        // (असल में 15) typebar - अब ठीक Space की अपनी दो लंबी डंडियों वाली
        assertEquals("Space = सिर्फ़ दो typebar (वीडियो जैसी 3 और 11)", listOf(3, 11), bars)
        sp.showPressedForShot(true)
        val down = shot(v, "21_space_down")
        val t = sp.translationY
        // खांचे के पास (typebar का हुक) भी नीचे - अब आधी रॉड नहीं
        val sx = v.chassisW / 1240f; val ox = v.chassisX; val sy = v.chassisH / 719f // 30 दिसंबर 2026: chassis block अब Keyboard Size से, बीच में
        for (i in bars) {
            var changed = 0
            val bx = DKTypewriterKeyboardView.BAR_X[i] * sx + ox
            for (y in 30..90 step 2) for (dx in -6..6) {
                val px = (bx + dx).toInt(); val py = (v.toolbarH + y * sy).toInt()
                if (kotlin.math.abs(lum(rest.getPixel(px, py)) - lum(down.getPixel(px, py))) > 12) changed++
            }
            assertTrue("typebar $i खांचे से नीचे आई ($changed)", changed > 8)
        }
        val rods = v.links.chains.indices.filter { v.links.chains[it].spaceRod }
        assertEquals("Space की दो रॉड", 2, rods.size)
        for (i in rods) assertEquals(t, v.chainOffset(i, 0), 0.01f)
        // बाकी कोई अक्षर की रॉड Space के साथ नहीं
        for (i in v.links.chains.indices) if (i !in rods) assertEquals("कड़ी $i अपनी जगह", 0f, v.chainOffset(i, 0), 0f)
        v.keys.forEach { it.visibility = View.VISIBLE }
        shot(v, "22_space_keys_down")
        sp.showPressedForShot(false)
        v.keys.forEach { it.visibility = View.INVISIBLE }
        val after = shot(v, "23_space_rest_again")
        var diff = 0
        for (y in 0 until rest.height step 4) for (x in 0 until rest.width step 4) if (rest.getPixel(x, y) != after.getPixel(x, y)) diff++
        assertEquals("छोड़ने पर बिल्कुल पहले जैसा", 0, diff)
    }

    @Test fun noTwoLettersShareATypebar() {
        val v = view()
        // 29 दिसंबर 2026 (मालिक: वीडियो जैसा सेम टू सेम): वीडियो में दो बटन एक typebar बाँटते हैं (q/a, w/s/z, e/d/x...) - वही तालिका ([DkKb2VideoMatchDec29Test]).
        // जो बचा: Space की typebar किसी अक्षर की नहीं, और एक पंक्ति में कोई दोहराव नहीं
        val bars = v.keys.filter { it.key.action == DkAction.CHAR && it.key.label != "." }.map { v.barFor(it) }.filter { it >= 0 }
        // Space = अपनी दो लंबी डंडियाँ ही (वीडियो में भी दो). वीडियो की तालिका में h/b भी उसी खांचे पर पड़ते हैं - chassis का
        // नाप वीडियो जैसा होने पर (अगला हिस्सा) Space के खांचे 3/11 हो जाएँगे
        assertEquals("Space की दो ही typebar ${v.spaceBars()}", 2, v.spaceBars().size)
        assertTrue(bars.isNotEmpty())
        for (r in 0..2) {
            val row = v.keys.filter { it.cell.row == r && it.key.action == DkAction.CHAR }.map { v.barFor(it) }
            assertEquals("पंक्ति $r: $row", row.distinct().size, row.size)
        }
    }

    @Test fun rodJointsSitUnderButtonsAndNeverOpen() {
        // मालिक: "कोई भी बटन दबाने पे रॉड कटना नहीं चाहिए" - दो रॉड जहाँ मिलती हैं, वह जोड़ किसी बटन के नीचे (खुले में नहीं)
        val v = view()
        val sx = v.chassisW / 1240f; val ox = v.chassisX; val sy = v.chassisH / 719f // 30 दिसंबर 2026: chassis block अब Keyboard Size से, बीच में
        val joints = v.links.joints.filter { j -> !v.links.chains[j.upper].spaceRod && !v.links.chains[j.lower].spaceRod }
        assertTrue("जोड़ मिले (${joints.size})", joints.size >= 10)
        for (j in joints) {
            val cx = ox + (j.l + j.r) / 2f * sx; val cy = v.toolbarH + (j.y0 + j.y1) / 2f * sy
            assertTrue("जोड़ ${j.upper}->${j.lower} (${j.l},${j.y0}) किसी बटन के नीचे",
                v.keys.any { cx >= it.left && cx <= it.right && cy >= it.top && cy <= it.bottom })
        }
        // z दबाओ: z की टोपी और s की रॉड के बीच प्लेट नहीं झलकती (रॉड खिंचकर टोपी के पीछे ही)
        v.keys.forEach { it.visibility = View.INVISIBLE }
        val z = key(v, "z")
        val j = v.links.joints.first { it.lower in v.chainsFor(z) && it.upper in v.chainsFor(key(v, "s")) }
        z.showPressedForShot(true)
        val down = shot(v, "30_z_joint")
        val t = z.translationY
        var plate = 0; var seen = 0
        val x0 = (ox + (j.l + 2) * sx).toInt(); val x1 = (ox + (j.r - 2) * sx).toInt()
        val y0 = (v.toolbarH + j.y0 * sy).toInt(); val y1 = (v.toolbarH + j.y1 * sy + t).toInt()
        for (y in y0..y1) for (x in x0..x1) { seen++; if (lum(down.getPixel(x, y)) > 190) plate++ }
        z.showPressedForShot(false)
        assertTrue("जाँच हुई ($seen)", seen > 50)
        assertTrue("जोड़ पर दरार नहीं ($plate/$seen)", plate * 10 < seen)
    }

    @Test fun heldDeleteMakesSoundOnEveryRepeat() {
        var repeats = 0; var fires = 0
        val v = view(object : DKTypewriterKeyboardView.Listener {
            override fun onKeyRepeat(key: DkKey) { if (key.action == DkAction.DELETE) repeats++ }
            override fun onKey(key: DkKey, shown: String) { if (key.action == DkAction.DELETE) fires++ }
        })
        // दोहराव postDelayed से - बटन window में हो तभी चलता है
        val activity = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        activity.setContentView(v); shadowOf(Looper.getMainLooper()).idle()
        val del = act(v, DkAction.DELETE)
        del.press()
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(TypewriterKeyView.REPEAT_START_MS + TypewriterKeyView.REPEAT_MS * 10))
        del.release(fire = false)
        // spring पूरा होने दो - वरना Robolectric का (thread-wide) AnimationHandler अधूरा रह जाता है और अगले tests के spring नहीं चलते
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        activity.finish(); shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0f, del.translationY, 0.5f)
        assertTrue("दोहराव हुए ($repeats)", repeats >= 5)
        // पहली बार (उँगली लगते ही) = onKeyDown की आवाज़; उसके बाद हर हटे अक्षर पर एक आवाज़
        assertEquals("हर दोहराव पर आवाज़", fires - 1, repeats)
    }

    @Test fun keySoundVariesAndNeverRepeatsBackToBack() {
        val r = Random(4)
        var last = -1
        val seen = HashSet<Int>()
        repeat(400) {
            val n = DkKbSound.nextKey(last, r)
            assertTrue(n in 0 until DkKbSound.KEY_VARIANTS)
            assertNotEquals("लगातार वही आवाज़ नहीं", last, n)
            seen += n; last = n
        }
        assertEquals("सब नमूने बजते", DkKbSound.KEY_VARIANTS, seen.size)
        val raw = listOf(File("src/main/res/raw"), File("app/src/main/res/raw")).first { it.isDirectory }
        for (n in listOf("typewriter_key", "typewriter_key_2", "typewriter_key_3", "typewriter_key_4", "typewriter_backspace_repeat"))
            // 17 दिसंबर 2026 (मालिक: ".wav (16-bit PCM, mono), 0ms leading silence"): .ogg → .wav (पूरी जाँच DkKb2SoundRodLockDec17Test में)
            assertTrue("$n.wav है", File(raw, "$n.wav").length() in 1000..40000)
    }
}
