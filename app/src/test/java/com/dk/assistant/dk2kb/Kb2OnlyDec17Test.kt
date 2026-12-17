package com.dk.assistant.dk2kb

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.dkkb.DkPhotoHost
import com.dk.assistant.typewriter.TwKeyboardService
import com.dk.assistant.typewriter.TwText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * 17 दिसंबर 2026 (मालिक: "KB1 को पूरी तरह से हटा दो. KB2 ही रखो, सिर्फ़"):
 * - सेवा (नाम वही TwKeyboardService, ताकि फ़ोन में चालू कीबोर्ड चालू रहे) सीधे DK कीबोर्ड 2 दिखाती है.
 * - KB1 का code (view, फ़ोटो परतें, रॉड, चित्र, आवाज़ें) और component factory / switch अब नहीं.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class Kb2OnlyDec17Test {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()

    @After fun clean() { Dk2Prefs.p(c).edit().clear().commit() }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** 12 दिसंबर 2026 से: थीम चुनने का कार्ड नहीं, हमेशा KB2 */
    @Test fun defaultThemeIsKb2AndThemeCardGone() {
        Dk2Prefs.p(c).edit().clear().commit()
        assertEquals(Dk2Prefs.KB2, Dk2Prefs.theme(c))
        val k = File("src/main/java/com/dk/assistant/SettingsKeyboard.kt").readText()
        assertFalse("सेटिंग में थीम कार्ड नहीं", k.contains("Dk2ThemeSettings") || k.contains("card(\"थीम\"") || k.contains("card(\"दिखावट\""))
        assertFalse(File("src/main/java/com/dk/assistant/dk2kb/Dk2ThemeSettings.kt").exists())
    }

    @Test fun serviceShowsKb2DirectlyEvenIfOldThemeWas1() {
        Dk2Prefs.p(c).edit().putInt(Dk2Prefs.THEME, Dk2Prefs.KB1).commit()
        assertEquals(Dk2Prefs.KB2, Dk2Prefs.theme(c))
        val s = Robolectric.buildService(TwKeyboardService::class.java).create().get()
        val v = s.onCreateInputView()
        assertTrue("सेवा का view = KB2", v is DkPhotoHost)
        s.setInputView(v); idle()
        // config बदलने पर सेवा फिर view माँगे - वही एक KB2, नया KB1 नहीं
        val again = s.onCreateInputView()
        assertSame(v, again)
        s.setInputView(again); idle()
        assertSame(again, s.current())
        s.onDestroy()
    }

    @Test fun kb1CodeArtAndSwitchGone() {
        val tw = "src/main/java/com/dk/assistant/typewriter"
        for (n in listOf("TwKeyboardView", "TwPhotoLayers", "TwRodMap", "TwArt", "TwGeometry", "TwPanels", "TwSize", "TwTheme",
            "TwSwipe", "TwHaptic", "TwSound", "TwEmoji", "TwFonts", "TwStrip")) assertFalse(n, File("$tw/$n.kt").exists())
        assertFalse(File("src/main/java/com/dk/assistant/dk2kb/Dk2Switch.kt").exists())
        assertFalse(File("src/main/java/com/dk/assistant/dk2kb/Dk2ComponentFactory.kt").exists())
        val m = File("src/main/AndroidManifest.xml").readText()
        assertFalse("component factory की ज़रूरत नहीं", m.contains("Dk2ComponentFactory") || m.contains("tools:replace=\"android:appComponentFactory\""))
        val res = File("src/main/res")
        for (n in listOf("drawable-xxhdpi/rod_lever_vertical.png", "drawable-xxhdpi/rod_slot_guide.png", "drawable-xxhdpi/rod_spacebar_bottom_bracket.png",
            "drawable-xxhdpi/axle_housing.webp", "drawable-xxhdpi/bg_mechanical_cavity.webp", "raw/tw_clack_1.ogg")) assertFalse(n, File(res, n).exists())
        assertFalse("KB1 की cream बनावट", File("src/main/assets/kb/tw").exists())
        val svc = File("$tw/TwKeyboardService.kt").readText()
        assertTrue(svc.contains("DkPhotoHost(this, ime)"))
    }

    @Test fun typedLineShowsCurrentLineAndHidesPasswords() {
        assertEquals("hello wor", TwText.typedLine("first line\nhello wor", false))
        assertEquals("••••", TwText.typedLine("abcd", true))
        assertEquals("", TwText.typedLine("", false))
    }
}
