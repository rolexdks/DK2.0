package com.dk.assistant.dkkb

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.dk2kb.Dk2Prefs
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

/**
 * 14 दिसंबर 2026 (मालिक: "Vintage Mechanical Typewriter - MASTER PROMPT" + "बनाना शुरू करो, सबके लिए हां"):
 * SoundPool 8 streams, 7dp गहराई + परछाईं, typebar डंडी नीचे (सिर्फ़ वायर, खाना वहीं; दबाए रखो = नीचे टिकी),
 * Space के नीचे के स्प्रिंग साथ नीचे, 3 बराबर खाने ("लिखा" | अनुमान | अनुमान; खाली = the | to | I),
 * सब-मिटाओ टाइपिंग में 👻 के बगल में, 👻 तब तक सुनता रहे जब तक यूज़र खुद बंद न करे,
 * Cream / Darkmatter Edition बटन + Match Dark Mode (पूरा chassis + पट्टी गहरे, डंडियाँ साफ़).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkKb2TypewriterDec14Test {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()
    private val edit by lazy { EditText(c) }
    private var ic: InputConnection? = null
    private var info = EditorInfo()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun idleFor(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms))

    @Before fun clean() { Dk2Prefs.p(c).edit().clear().commit() }

    private fun view() = DKTypewriterKeyboardView(c, object : DKTypewriterKeyboardView.Listener {})

    private fun layout(v: View) {
        val dm = v.resources.displayMetrics
        repeat(2) {
            v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        }
    }

    private fun host(): DkPhotoHost {
        edit.inputType = android.text.InputType.TYPE_CLASS_TEXT
        info = EditorInfo()
        ic = edit.onCreateInputConnection(info)
        val h = DkPhotoHost(c, object : DkPhotoHost.Ime {
            override fun ic() = ic
            override fun info() = info
            override fun pickIme() = Unit
            override fun selectTheme(n: Int) = Unit
            override fun hide() = Unit
        })
        val a = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        a.setContentView(h)
        layout(h)
        idle()
        return h
    }

    private fun tap(h: DkPhotoHost, label: String) {
        val k = h.kb.keys.first { it.key.label == label }
        k.press(); k.release(fire = true); idle()
        idleFor(400)
    }

    private fun shot(v: View, name: String): Bitmap {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "dkkb-shots") }.apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b
    }

    private fun lum(p: Int) = (Color.red(p) + Color.green(p) + Color.blue(p)) / 3

    // ---------------------------------------------------------------- आवाज़

    @Test fun soundPoolHasEightStreamsAndDistinctSounds() {
        assertTrue(DkKbSound.MAX_STREAMS >= 8)
        // 17 दिसंबर 2026 (मालिक: "maxStreams = 10", ⇧ लीवर की अपनी आवाज़): 4 → 5 (KEY, SPACE, BACKSPACE, RETURN, SHIFT)
        assertEquals(10, DkKbSound.MAX_STREAMS)
        // 17 दिसंबर 2026 (मालिक: "मेटल छूटे फिर अटके"): + RELEASE (उँगली उठी = रॉड छूटने की खटक)
        assertEquals(6, DkKbSound.Kind.values().size)
    }

    // ---------------------------------------------------------------- 7dp गहराई + डंडी नीचे

    @Test fun keyTravelIsSixToEightDp() {
        assertTrue(TypewriterKeyView.PRESS_DP in 6f..8f)
        // 30 दिसंबर 2026 (मालिक का spec, Part 3: "0-75ms नीचे"): पहले 40-60ms
        assertEquals(75L, TypewriterKeyView.PRESS_MS)
    }

    @Test fun heldKeyKeepsRodFullyDownAndSlotStaysEmpty() {
        val v = view(); layout(v)
        val k = v.keys.first { it.key.label == "t" }
        val bar = v.barFor(k)
        val before = shot(v, "40_kb2_rod_rest")
        val bx = DKTypewriterKeyboardView.BAR_X[bar] * v.chassisW / 1240f + v.chassisX
        val sy = v.chassisH / 719f
        // खांचे का ऊपरी हिस्सा (डंडी का हुक जहाँ था) - आराम में धातु
        val slotTopY = (v.toolbarH + 40 * sy).toInt()
        k.press(); idleFor(200)
        // 29 दिसंबर 2026 (मालिक: वीडियो जैसा सेम टू सेम): गहराई = व्यास का 12% (पहले 7dp)
        val travel = k.pressTravel()
        assertTrue(k.down)
        assertEquals("दबाए रखा = बटन पूरा नीचे", travel, k.translationY, 0.5f)
        // 17 दिसंबर 2026: डंडी की दूरी = [DKTypewriterKeyboardView.rodTravel] (खांचे के अंदर), अपने animator से
        val rod = v.rodTravel()
        assertEquals("दबाए रखा = डंडी पूरी नीचे ही", rod, v.barOffset(bar), 0.5f)
        idleFor(600)
        assertEquals("देर तक दबाए रखा = अब भी नीचे, ऊपर नहीं गई", rod, v.barOffset(bar), 0.5f)
        val down = shot(v, "41_kb2_rod_held_down")
        // ऊपर खांचे में डंडी की जगह अब खाली (गहरा); खाना ख़ुद अपनी जगह (उसके बाहर का रंग वही)
        var changed = 0
        val y0 = (v.toolbarH + DKTypewriterKeyboardView.BAR_TOP * sy).toInt()
        val y1 = (v.toolbarH + 90 * sy).toInt()
        for (y in y0..y1) for (dx in -6..6) {
            val x = (bx + dx).toInt()
            if (lum(before.getPixel(x, y)) - lum(down.getPixel(x, y)) > 25) changed++
        }
        assertTrue("खांचे का ऊपर का हिस्सा खाली हुआ ($changed)", changed >= 8)
        val outside = (bx + 30 * v.chassisW / 1240f).toInt()
        assertTrue("खाना / chassis नहीं हिला", kotlin.math.abs(lum(before.getPixel(outside, slotTopY)) - lum(down.getPixel(outside, slotTopY))) < 6)
        k.release(fire = false); idleFor(800)
        assertEquals("छोड़ा = स्प्रिंग से वापस ऊपर", 0f, v.barOffset(bar), 0.5f)
        assertEquals(0f, k.translationY, 0.5f)
    }

    @Test fun spaceMovesLowerSpringsDown() {
        val v = view(); layout(v)
        val sp = v.keys.first { it.key.action == DkAction.SPACE }
        assertEquals(DKTypewriterKeyboardView.SPRING_BAR, v.barFor(sp))
        val rest = shot(v, "42_kb2_space_rest")
        sp.showPressedForShot(true)
        val down = shot(v, "43_kb2_space_springs_down")
        val sy = v.chassisH / 719f
        val sx = v.chassisW / 1240f; val ox = v.chassisX // 30 दिसंबर 2026: chassis block अब Keyboard Size से, बीच में
        var diff = 0
        for (y in 640..700 step 4) for (x in 400..520 step 4) {
            if (kotlin.math.abs(lum(rest.getPixel((ox + x * sx).toInt(), (v.toolbarH + y * sy).toInt())) - lum(down.getPixel((ox + x * sx).toInt(), (v.toolbarH + y * sy).toInt()))) > 20) diff++
        }
        assertTrue("नीचे के स्प्रिंग खिसके ($diff)", diff > 10)
        sp.showPressedForShot(false)
        assertEquals(0f, v.barOffset(DKTypewriterKeyboardView.SPRING_BAR), 0f)
    }

    @Test fun keysMapAcrossAllTypebarsLeftToRight() {
        val v = view(); layout(v)
        val row = v.keys.filter { it.cell.row == 0 }.sortedBy { it.cell.artCx }
        // 17 दिसंबर 2026 (मालिक: "हर एक बटन का काम ऊपर एक ही जो रॉड है, उसका वही"): पहले q/p को भी (पराई) किनारे की typebar
        // 0/16 दी जाती थी. अब जिनकी रॉड typebar तक पहुँचती है उनकी अपनी typebar - फिर भी बाएँ से दाएँ क्रम में, कोई दोहराव नहीं
        val bars = row.map { v.barFor(it) }.filter { it >= 0 }
        assertTrue("ऊपर की पंक्ति में typebar (${bars.size})", bars.size >= 6)
        // 29 दिसंबर 2026 (मालिक: वीडियो जैसा सेम टू सेम): वीडियो में typebar उल्टे क्रम में - q सबसे दाईं, p सबसे बाईं
        assertEquals(bars.sortedDescending(), bars)
        assertEquals(bars.distinct(), bars)
    }

    // ---------------------------------------------------------------- सुझाव

    @Test fun barHasLiteralThenTwoPredictionsAndStarters() {
        assertEquals(listOf("\"tat\"", "that", "tag"), DkWords.bar(listOf("that", "tag", "tap"), "tat", english = true))
        assertEquals(listOf("the", "to", "I"), DkWords.bar(emptyList(), "", english = true))
        assertEquals(listOf("world", "the", "to"), DkWords.bar(listOf("world"), "", english = true))
        assertTrue(DkWords.bar(emptyList(), "", english = false).isEmpty())
        // लिखा शब्द ही अनुमान में दोबारा नहीं
        assertEquals(listOf("\"hel\"", "hello"), DkWords.bar(listOf("hel", "hello"), "hel", english = true))
    }

    @Test fun threeEqualColumnsLiteralCommitsWithoutAutocorrect() {
        DkWords.loadNow(c)
        val h = host()
        for (l in listOf("t", "e", "h")) tap(h, l)
        val kb = h.kb
        assertEquals(DKTypewriterKeyboardView.SUG_SLOTS, kb.sugViews.size)
        val w = kb.sugViews.map { it.width }
        assertTrue("3 बराबर खाने $w", w.max() - w.min() <= 2)
        assertEquals("\"teh\"", kb.sugViews[0].text.toString().lowercase())
        assertTrue(kb.sugViews[1].text.isNotEmpty())
        shot(h, "44_kb2_three_columns")
        kb.sugViews[0].performClick(); idle()
        assertEquals("जैसा लिखा वैसा ही, autocorrect नहीं", "teh ", edit.text.toString().lowercase())
        // शब्द ख़त्म = अगले शब्द / the | to | I - फिर भी 3 खाने, पट्टी की ऊँचाई / चौड़ाई वही (कोई layout shift नहीं)
        val bar = kb.sugBar.width to kb.sugBar.height
        assertEquals(3, kb.suggestions.size)
        tap(h, "a")
        assertEquals(bar, kb.sugBar.width to kb.sugBar.height)
    }

    @Test fun clearAllSitsNextToGhostWhileTyping() {
        val h = host()
        val kb = h.kb
        assertEquals("खाली = सब-मिटाओ ⚙ के बाएँ", kb.settings.left, kb.clearAll.right)
        tap(h, "a"); idleFor(500); layout(h)
        assertTrue(kb.typingShown)
        assertEquals("टाइपिंग = सब-मिटाओ ठीक 👻 के बगल में", kb.ghost.left, kb.clearAll.right)
        assertTrue(kb.sugBar.right <= kb.clearAll.left)
        shot(h, "45_kb2_clear_next_to_ghost")
        edit.setText(""); h.refreshTyped(); idleFor(300); layout(h)
        assertEquals(kb.settings.left, kb.clearAll.right)
    }

    // ---------------------------------------------------------------- 👻 लगातार

    @Test fun ghostKeepsListeningUntilUserTapsAgain() {
        val h = host()
        h.ghostWanted = true
        h.kb.ghostOn = true
        // इंजन खुद रुका (चुप्पी / वाक्य पूरा) = 👻 चालू ही, थोड़ी देर बाद फिर सुनना
        repeat(3) {
            h.stopped()
            assertTrue("यूज़र ने बंद नहीं किया = चालू", h.kb.ghostOn)
            assertTrue(h.ghostWanted)
            idleFor(DkPhotoHost.GHOST_RESTART_MS + 50)
            h.final("ok")
        }
        // यूज़र ने 👻 दोबारा टैप किया = बंद
        h.kb.ghost.performClick(); idle()
        assertFalse(h.ghostWanted)
        assertFalse(h.kb.ghostOn)
        h.stopped()
        assertFalse("बंद के बाद अपने-आप चालू नहीं", h.kb.ghostOn)
    }

    @Test fun ghostGivesUpOnlyAfterManyInstantStops() {
        val h = host()
        h.ghostWanted = true
        h.kb.ghostOn = true
        repeat(DkPhotoHost.GHOST_MAX_RESTARTS) { h.stopped(); assertTrue(h.kb.ghostOn) }
        h.stopped()
        assertFalse(h.kb.ghostOn)
        assertFalse(h.ghostWanted)
    }

    @Test fun ghostVoiceIsContinuous() {
        val dir = listOf(File("src/main/java/com/dk/assistant"), File("app/src/main/java/com/dk/assistant")).first { it.isDirectory }
        val g = File(dir, "typewriter/TwGhostVoice.kt").readText()
        assertTrue(g.contains("continuous = true"))
        assertFalse(g.contains("TwVoice(c, cb)"))
        assertTrue(com.dk.assistant.typewriter.TwVoice.MAX_RETRIES >= 3)
    }

    // ---------------------------------------------------------------- दो परत वाली थीम

    @Test fun darkmatterOnlyBlackensKeycapsRedStaysChassisCream() {
        val v = view(); layout(v)
        val k = v.keys.first { it.key.label == "g" }
        val del = v.keys.first { it.key.action == DkAction.DELETE }
        val cream = shot(v, "46_kb2_cream")
        v.darkmatter = true
        val dm = shot(v, "47_kb2_darkmatter")
        fun center(b: Bitmap, t: TypewriterKeyView, fx: Float = 0.25f) =
            b.getPixel(t.left + (t.cell.artCx - t.cell.left - t.diameter * fx).toInt(), t.top + t.height / 2)
        assertTrue(lum(center(cream, k)) > 180)
        assertTrue("Darkmatter = काला बटन", lum(center(dm, k)) < 70)
        assertEquals("हल्का अक्षर", TypewriterKeyView.INK_LIGHT, k.ink)
        val p = center(dm, del, 0.3f)
        assertTrue("⌫ लाल ही", Color.red(p) > Color.green(p) + 40)
        // chassis (बटनों के बीच) cream ही
        val y = v.toolbarH + 10
        assertEquals(lum(cream.getPixel(20, y)), lum(dm.getPixel(20, y)))
        assertTrue(lum(dm.getPixel(20, y)) > 180)
    }

    @Test fun matchDarkModeDarkensChassisAndBarWithVisibleRods() {
        val v = view(); layout(v)
        v.darkMode = true
        val b = shot(v, "48_kb2_match_dark")
        assertTrue("पट्टी गहरी", lum(b.getPixel(v.width / 2, v.toolbarH / 2)) < 50)
        assertEquals(TypewriterKeyView.INK_LIGHT, v.typed.currentTextColor)
        assertTrue("chassis गहरा", lum(b.getPixel(20, v.toolbarH + 10)) < 60)
        // डंडियाँ साफ़ दिखें: typebar की धातु गहरे chassis से काफ़ी हल्की
        val sy = v.chassisH / 719f; val sx = v.chassisW / 1240f; val ox = v.chassisX // 30 दिसंबर 2026: chassis block अब Keyboard Size से, बीच में
        var bright = 0
        for (i in DKTypewriterKeyboardView.BAR_X.indices) {
            val x = (ox + DKTypewriterKeyboardView.BAR_X[i] * sx).toInt()
            val col = (110..125).maxOf { y -> (-3..3).maxOf { dx -> lum(b.getPixel(x + dx, (v.toolbarH + y * sy).toInt())) } }
            if (col > 95) bright++
        }
        assertTrue("गहरे में डंडियाँ दिखती ($bright/17)", bright >= 14)
        val del = v.keys.first { it.key.action == DkAction.DELETE }
        val p = b.getPixel(del.left + (del.cell.artCx - del.cell.left - del.diameter * 0.3f).toInt(), del.top + del.height / 2)
        assertTrue("⌫ लाल ही", Color.red(p) > Color.green(p) + 40)
        v.darkmatter = true
        shot(v, "49_kb2_match_dark_darkmatter")
        // दबाने पर भी गहरे में डंडी नीचे
        val k = v.keys.first { it.key.label == "t" }
        k.showPressedForShot(true)
        shot(v, "50_kb2_match_dark_pressed")
        assertTrue(v.barOffset(v.barFor(k)) > 0f)
    }

    @Test fun settingsPanelSavesKeycapAndMatchDark() {
        val panel = DkSettingsPanel(c, null, object : DkSettingsPanel.Cb {
            override fun close() = Unit
            override fun changed() = Unit
            override fun fullSettings() = Unit
        })
        assertFalse(Dk2Prefs.darkmatter(c)); assertFalse(Dk2Prefs.matchDark(c))
        panel.capDark.performClick()
        assertTrue(Dk2Prefs.darkmatter(c))
        assertTrue(panel.capDark.text.toString().endsWith("✓"))
        panel.capCream.performClick()
        assertFalse(Dk2Prefs.darkmatter(c))
        panel.matchDark.isChecked = true
        assertTrue(Dk2Prefs.matchDark(c))
        panel.matchDark.isChecked = false
        assertFalse(Dk2Prefs.matchDark(c))
    }

    @Test fun hostAppliesThemePrefs() {
        Dk2Prefs.setKeycap(c, Dk2Prefs.CAP_DARKMATTER)
        Dk2Prefs.setBool(c, Dk2Prefs.MATCH_DARK, true)
        val h = host()
        assertTrue(h.kb.darkmatter)
        assertTrue(h.kb.darkMode)
        shot(h, "51_kb2_host_dark")
    }
}
