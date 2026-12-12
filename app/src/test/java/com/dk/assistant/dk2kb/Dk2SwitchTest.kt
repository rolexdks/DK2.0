package com.dk.assistant.dk2kb

import android.app.Application
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.dkkb.DkPhotoHost
import com.dk.assistant.typewriter.TwKeyboardService
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * 11 दिसंबर 2026: थीम बदलना (KB1 की सेवा में KB2 का view). पक्का करो:
 * - थीम 2 पर सेवा बनते ही KB2 लगे; सेवा खुद अपना view (onCreateInputView/setInputView - जैसे config बदलने पर) लगाए तो KB2 वापस आए.
 * - थीम 1 पर KB1 का अपना view; बिना कीबोर्ड दोबारा चालू किए.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class Dk2SwitchTest {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()

    @After fun clean() { Dk2Switch.reset(); Dk2Prefs.setTheme(c, Dk2Prefs.KB1) }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun all(v: View): List<View> = if (v is ViewGroup) listOf(v) + (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else listOf(v)

    private fun hasKb2(s: TwKeyboardService) = all(s.window.window!!.decorView).any { it is DkPhotoHost }

    private fun field(s: TwKeyboardService, n: String): Any? = TwKeyboardService::class.java.getDeclaredField(n).apply { isAccessible = true }.get(s)

    @Test fun kb2AppliedAndReappliedAfterServiceResetsView() {
        Dk2Prefs.setTheme(c, Dk2Prefs.KB2)
        val s = Robolectric.buildService(TwKeyboardService::class.java).create().get()
        Dk2Switch.attach(s)
        idle()
        assertTrue("KB2 लगा", hasKb2(s))
        assertNull("KB1 का पुराना view भूला", field(s, "view"))
        // सेवा खुद (config बदलने / onStartInputView जैसा) अपना view लगाए
        s.setInputView(s.onCreateInputView())
        assertFalse(hasKb2(s))
        idle()
        assertTrue("KB2 फिर से लगा", hasKb2(s))
        assertNull(field(s, "view"))
        // दोबारा, दो बार लगातार
        repeat(2) { s.setInputView(s.onCreateInputView()); idle(); assertTrue(hasKb2(s)) }
        assertEquals("एक ही host", 1, all(s.window.window!!.decorView).count { it is DkPhotoHost })
    }

    /** 12 दिसंबर 2026 (मालिक: "DK कीबोर्ड 1 हटाओ, सिर्फ़ DK कीबोर्ड 2"): पुरानी सहेजी थीम 1 हो तब भी KB2; 1 चुनना = KB2 ही */
    @Test fun alwaysKb2EvenIfOldThemeWas1() {
        Dk2Prefs.p(c).edit().putInt(Dk2Prefs.THEME, Dk2Prefs.KB1).commit()
        assertEquals(Dk2Prefs.KB2, Dk2Prefs.theme(c))
        val s = Robolectric.buildService(TwKeyboardService::class.java).create().get()
        Dk2Switch.attach(s)
        idle()
        assertTrue("KB2 लगा", hasKb2(s))
        Dk2Switch.select(c, Dk2Prefs.KB1)
        idle()
        assertTrue("थीम 1 चुनने पर भी KB2", hasKb2(s))
        s.setInputView(s.onCreateInputView()); idle()
        assertTrue(hasKb2(s))
    }

    @Test fun defaultThemeIsKb2AndThemeCardGone() {
        Dk2Prefs.p(c).edit().clear().commit()
        assertEquals(Dk2Prefs.KB2, Dk2Prefs.theme(c))
        val k = File("src/main/java/com/dk/assistant/SettingsKeyboard.kt").readText()
        assertFalse("सेटिंग में थीम कार्ड नहीं", k.contains("Dk2ThemeSettings") || k.contains("card(\"थीम\"") || k.contains("card(\"दिखावट\""))
        assertFalse(File("src/main/java/com/dk/assistant/dk2kb/Dk2ThemeSettings.kt").exists())
    }

    @Test fun manifestChainsFactoryAndKb1Untouched() {
        val m = File("src/main/AndroidManifest.xml").readText()
        assertTrue(m.contains("android:appComponentFactory=\".dk2kb.Dk2ComponentFactory\""))
        assertTrue(m.contains("tools:replace=\"android:appComponentFactory\""))
        assertTrue(android.app.AppComponentFactory::class.java.isAssignableFrom(Dk2ComponentFactory::class.java))
        assertEquals("com.dk.assistant.typewriter.TwKeyboardService", Dk2ComponentFactory.KB1_SERVICE)
        assertEquals(TwKeyboardService::class.java.name, Dk2ComponentFactory.KB1_SERVICE)
        // KB1 के वो field जिन्हें KB2 null करता है, सच में मौजूद हैं
        for (f in Dk2Switch.KB1_FIELDS) TwKeyboardService::class.java.getDeclaredField(f)
        // KB1 का कोई code KB2 को नहीं जानता
        val kb1 = File("src/main/java/com/dk/assistant/typewriter").walkTopDown().filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
        assertFalse(kb1.contains("dk2kb"))
    }

    @Test fun factoryHandsKb1ServiceToSwitch() {
        Dk2Prefs.setTheme(c, Dk2Prefs.KB2)
        val f = Dk2ComponentFactory()
        val s = f.instantiateService(javaClass.classLoader!!, Dk2ComponentFactory.KB1_SERVICE, null)
        assertTrue(s is TwKeyboardService)
        assertTrue(Dk2Switch.service() === s)
    }
}
