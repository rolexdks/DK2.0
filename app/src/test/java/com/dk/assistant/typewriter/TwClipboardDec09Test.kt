package com.dk.assistant.typewriter

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 9 दिसंबर 2026 (मालिक: "Smart Clipboard + Screenshot strip"): क्लिपबोर्ड चिप, पिन, 20 आइटम, अपने-आप सफ़ाई,
 * स्क्रीनशॉट पहचान, चिप की जगह और टैप / लंबा दबाना. पुराने टेस्ट वैसे ही.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class TwClipboardDec09Test {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext<Application>()

    // ---------- TwClip ----------

    @Test fun keepsLast20NewestFirstAndPinSurvives() {
        var t = 0L
        val c = TwClip(max = TwClip.PANEL_MAX, ttl = 60 * 60_000L) { t }
        val first = c.add("pehla copy", false)!!
        c.pin(first.id, true)
        repeat(30) { i -> t += 1000; c.add("item number $i", false) }
        val all = c.items()
        assertEquals("20 + पिन वाला", 21, all.size)
        assertEquals("नया पहले", "item number 29", all.first().text)
        assertTrue(all.any { it.text == "pehla copy" && it.pinned })
        // 1 घंटे बाद: पिन वाला रहता है, बाक़ी हटे
        t += 61 * 60_000L
        assertEquals(listOf("pehla copy"), c.items().map { it.text })
    }

    @Test fun imagesExportImportAndClearKeepsPinned() {
        var t = 0L
        val dropped = ArrayList<String>()
        val c = TwClip(max = TwClip.PANEL_MAX, ttl = 60 * 60_000L) { t }.apply { onDropped = { it.image?.let(dropped::add) } }
        c.add("hello", false)
        val shot = c.addImage("/x/tw_clips/shot_1.png", shot = true, label = "स्क्रीनशॉट")
        assertTrue(shot.isImage && shot.shot)
        val keep = c.addImage("/x/tw_clips/copy_2.png", shot = false)
        c.pin(keep.id, true)
        val json = c.export()
        val d = TwClip(max = TwClip.PANEL_MAX, ttl = 60 * 60_000L) { t }
        d.import(json)
        assertEquals(c.items().map { it.text to it.image }, d.items().map { it.text to it.image })
        assertTrue(d.items().first { it.image == "/x/tw_clips/copy_2.png" }.pinned)
        c.clear()
        assertEquals("पिन वाला रहता है", listOf("/x/tw_clips/copy_2.png"), c.items().map { it.image })
        assertTrue("हटे स्क्रीनशॉट की फ़ाइल मिटती है", dropped.contains("/x/tw_clips/shot_1.png"))
        c.removeItem(keep.id)
        assertTrue(c.items().isEmpty())
    }

    @Test fun secretsAndSensitiveAreNeverStored() {
        val c = TwClip(max = TwClip.PANEL_MAX)
        assertNull(c.add("482913", false))
        assertNull(c.add("Xy7#kLp9qQ", false))
        assertNull(c.add("koi bhi", true))
        assertTrue(c.items().isEmpty())
    }

    @Test fun screenshotDetectionAndClearLabels() {
        assertTrue(TwClipStore.looksLikeShot("Screenshot_20261209-101010.png", "Pictures/Screenshots/"))
        assertTrue(TwClipStore.looksLikeShot("IMG_1.png", "DCIM/Screenshots/"))
        assertFalse(TwClipStore.looksLikeShot("IMG_20261209.jpg", "DCIM/Camera/"))
        assertEquals("15 मिनट", TwKeyboardService.clearLabel(15))
        assertEquals("1 घंटे", TwKeyboardService.clearLabel(60))
        assertEquals("24 घंटे", TwKeyboardService.clearLabel(1440))
        assertEquals(60, TwPrefs.int(ctx, TwPrefs.CLIP_CLEAR_MIN))
        assertFalse("स्क्रीनशॉट डिफ़ॉल्ट बंद (इजाज़त पहली बार चालू करने पर)", TwPrefs.on(ctx, TwPrefs.SHOTS))
    }

    // ---------- पट्टी ----------

    @Test fun chipZoneSitsBeforeSuggestions() {
        val r = TwRect(0f, 0f, 1000f, 100f)
        val plain = TwStrip(r)
        val s = TwStrip(r, chipW = 150f)
        assertNull(plain.chip)
        val chip = s.chip!!
        assertEquals(s.center.l, chip.l, 0.01f)
        assertEquals(s.center.l + 150f, chip.r, 0.01f)
        assertEquals(TwZone.CHIP, s.zone(chip.cx, 50f))
        assertTrue("सुझाव चिप के बाद", s.slot(0).l >= chip.r - 0.01f)
        assertEquals(TwZone.CENTER, s.zone(s.slot(1).cx, 50f))
        assertEquals(1, s.slotAt(s.slot(1).cx))
        // बहुत चौड़ी चिप भी बीच के आधे से ज़्यादा नहीं
        assertTrue(TwStrip(r, chipW = 5000f).chip!!.w <= s.center.w * 0.5f + 0.01f)
    }

    private val zones = ArrayList<Pair<TwZone, Boolean>>()

    private fun view(): TwKeyboardView = TwKeyboardView(ctx, object : TwKeyboardView.Listener {
        override fun onKey(k: TwKey) = Unit
        override fun onText(t: String) = Unit
        override fun onDeleteRepeat() = Unit
        override fun onCursor(steps: Int) = Unit
        override fun onSwipeWord(path: String) = Unit
        override fun onZone(z: TwZone, slot: Int, long: Boolean) { zones.add(z to long) }
        override fun onSpaceLong() = Unit
        override fun onQuick(item: TwKeyboardView.Quick) = Unit
        override fun onOneHand(action: Int) = Unit
        override fun onResizeDone(s: TwSize) = Unit
        override fun onResizeReset(): TwSize = TwSize(260f)
        override fun press(k: TwKey) = Unit
    })

    private fun render(v: TwKeyboardView): Bitmap {
        val dm = v.resources.displayMetrics
        val w = dm.widthPixels / dm.density; val h = dm.heightPixels / dm.density
        v.setScreen(h)
        v.limits = TwSize.limits(w, h, 4)
        v.size = TwSize.default(w, h, false, false, 4)
        v.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        return b
    }

    private fun save(b: Bitmap, name: String) {
        val dir = listOf(File("build"), File("app/build")).first { it.exists() }.let { File(it, "tw-shots") }.apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    @Test fun textChipDrawsAndTapGoesToChipZone() {
        val v = view()
        v.suggestions = listOf("I'm", "I", "The")
        render(v)
        assertNull(v.stripNow()?.chip)
        v.chip = TwKeyboardView.Chip(1L, "कॉपी किया टेक्स्ट", null, false)
        SystemClock.sleep(TwKeyboardView.CHIP_IN_MS + 50)
        render(v)
        val b = render(v)
        save(b, "phone_clip_chip")
        val chip = v.stripNow()?.chip
        assertNotNull("चिप की जगह बनी", chip)
        val x = v.kb.left + chip!!.cx; val y = v.kb.top + chip.cy
        val t = SystemClock.uptimeMillis()
        v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0))
        assertEquals(TwZone.CHIP to false, zones.last())
        // चिप हटी = पट्टी पहले जैसी
        v.chip = null
        render(v)
        assertNull(v.stripNow()?.chip)
    }

    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    @Test fun screenshotChipShowsThumbnail() {
        val v = view()
        v.suggestions = listOf("I'm", "I", "The")
        val thumb = Bitmap.createBitmap(90, 160, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(30, 110, 200))
            Canvas(this).drawRect(0f, 0f, 90f, 28f, android.graphics.Paint().apply { color = Color.WHITE })
        }
        v.chip = TwKeyboardView.Chip(2L, "", thumb, true)
        SystemClock.sleep(TwKeyboardView.CHIP_IN_MS + 50)
        render(v)
        val b = render(v)
        save(b, "phone_shot_chip")
        val chip = v.stripNow()!!.chip!!
        val px = b.getPixel((v.kb.left + chip.cx).toInt(), (v.kb.top + chip.cy).toInt())
        assertTrue("चिप में स्क्रीनशॉट का नीला", Color.blue(px) > 150 && Color.red(px) < 90)
    }

    @Test fun manifestPathAndSoundExist() {
        val xml = listOf(File("src/main/res/xml/computer_files.xml"), File("app/src/main/res/xml/computer_files.xml")).first { it.exists() }.readText()
        assertTrue(xml.contains("path=\"tw_clips/\""))
        val ding = listOf(File("src/main/res/raw/tw_ding.ogg"), File("app/src/main/res/raw/tw_ding.ogg")).first { it.exists() }
        assertTrue("छोटी फ़ाइल", ding.length() in 1..40_000)
    }
}
