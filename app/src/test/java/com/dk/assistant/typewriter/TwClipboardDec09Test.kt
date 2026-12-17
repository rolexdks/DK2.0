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
        // 17 दिसंबर 2026: "अपने-आप साफ़" के लेबल KB1 की सेवा में थे - KB1 के साथ हटे
        assertEquals(60, TwPrefs.int(ctx, TwPrefs.CLIP_CLEAR_MIN))
        assertFalse("स्क्रीनशॉट डिफ़ॉल्ट बंद (इजाज़त पहली बार चालू करने पर)", TwPrefs.on(ctx, TwPrefs.SHOTS))
    }

    @Test fun manifestPathAndSoundExist() {
        val xml = listOf(File("src/main/res/xml/computer_files.xml"), File("app/src/main/res/xml/computer_files.xml")).first { it.exists() }.readText()
        assertTrue(xml.contains("path=\"tw_clips/\""))
        // 17 दिसंबर 2026: KB1 की tw_ding.ogg KB1 के साथ हटी - अब कोई tw_*.ogg नहीं, KB2 की घंटी अपनी (typewriter_return_bell)
        assertFalse(listOf(File("src/main/res/raw/tw_ding.ogg"), File("app/src/main/res/raw/tw_ding.ogg")).any { it.exists() })
        val bell = listOf(File("src/main/res/raw"), File("app/src/main/res/raw")).first { it.isDirectory }.listFiles()!!.first { it.name.startsWith("typewriter_return_bell.") }
        assertTrue("छोटी फ़ाइल", bell.length() in 1..200_000)
    }
}
