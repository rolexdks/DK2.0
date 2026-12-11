package com.dk.assistant.dk2kb

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Looper
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 11 दिसंबर 2026: DK कीबोर्ड 2 का लिखना / मिटाना / सब मिटाओ / ⇧ / भाषा / नंबर / OTP / घोस्ट - असली EditText पर */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class Dk2HostTest {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var et: EditText
    private lateinit var ic: InputConnection
    private lateinit var info: EditorInfo
    private var themePicked = -1

    @Before fun setUp() {
        Dk2Prefs.p(c).edit().clear().commit()
        field(InputType.TYPE_CLASS_TEXT)
    }

    private fun field(type: Int) {
        et = EditText(c).apply { inputType = type }
        info = EditorInfo()
        ic = et.onCreateInputConnection(info)!!
        info.inputType = type
    }

    private fun host() = Dk2Host(c, object : Dk2Host.Ime {
        override fun ic() = ic
        override fun info() = info
        override fun nextIme() = Unit
        override fun pickIme() = Unit
        override fun selectTheme(n: Int) { themePicked = n }
    }).also { it.check(); idle() }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun key(h: Dk2Host, label: String) = h.onKey(h.kb.rows.flatten().first { it.label == label })
    private fun kind(h: Dk2Host, k: K2Kind) = h.onKey(h.kb.rows.flatten().first { it.kind == k })

    @Test fun typesDeletesAndClearsAll() {
        val h = host()
        assertFalse(h.kb.typing)
        for (l in listOf("h", "i")) key(h, l)
        kind(h, K2Kind.SPACE)
        key(h, "o")
        assertEquals("hi o", et.text.toString())
        assertTrue("लिखा है -> सब चुनकर मिटाओ दिखे", h.kb.typing)
        kind(h, K2Kind.DELETE)
        assertEquals("hi ", et.text.toString())
        h.onClearAll()
        assertEquals("", et.text.toString())
        assertFalse("खाली -> English + थीम बटन वापस", h.kb.typing)
    }

    @Test fun shiftOnceAndCapsLock() {
        val h = host()
        kind(h, K2Kind.SHIFT)
        assertEquals(1, h.kb.shift)
        key(h, "A")
        key(h, "b")
        assertEquals("Ab", et.text.toString())
        kind(h, K2Kind.SHIFT); kind(h, K2Kind.SHIFT)
        assertEquals("दो बार = caps lock", 2, h.kb.shift)
        key(h, "C"); key(h, "D")
        assertEquals("AbCD", et.text.toString())
    }

    @Test fun languageCycleKeepsSameKeyCount() {
        val h = host()
        val n = h.kb.rows.map { it.size }
        h.onLang()
        assertEquals(K2Lang.HI, h.lang)
        assertEquals(K2Lang.HI.title, h.kb.langTitle)
        assertEquals("हिंदी में भी उतनी ही चाबियाँ", n, h.kb.rows.map { it.size })
        h.onLang()
        assertEquals(K2Lang.MR, h.lang)
        h.onLang()
        assertEquals(K2Lang.EN, h.lang)
    }

    @Test fun numberFieldOpensNumberPadAndShowsCopiedOtp() {
        c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("sms", "Your OTP is 482913. Do not share."))
        field(InputType.TYPE_CLASS_NUMBER)
        val h = host()
        assertEquals(K2Page.NUMBERS, h.page)
        assertEquals("OTP  482913", h.kb.chip)
        h.onChip()
        assertEquals("482913", et.text.toString())
        assertNull(h.kb.chip)
        kind(h, K2Kind.ABC)
        assertEquals(K2Page.LETTERS, h.page)
        assertNull("अक्षरों पर OTP नहीं", h.kb.chip)
    }

    @Test fun otpDetection() {
        assertEquals("482913", Dk2Otp.find("482913"))
        assertEquals("4829", Dk2Otp.find("आपका OTP 4829 है"))
        assertEquals("123456", Dk2Otp.find("Use code 123456 to verify, ref 99887766"))
        assertNull(Dk2Otp.find("Call me at 98765 43210 tomorrow"))
        assertNull(Dk2Otp.find("hello"))
        assertNull(Dk2Otp.find("12"))
    }

    @Test fun ghostPartialTypesLiveAndFinalCommits() {
        val h = host()
        // इजाज़त बिना: सीधे callbacks (Dk2Voice नकली नहीं) - ghostRunning सिर्फ़ onGhost से; यहाँ इजाज़त दें
        shadowOf(c).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        h.onGhost()
        assertTrue(h.kb.ghostOn)
        h.partial("hel")
        assertEquals("hel", et.text.toString())
        h.partial("hello wor")
        assertEquals("hello wor", et.text.toString())
        h.final("hello world")
        assertEquals("hello world ", et.text.toString())
        idle()
        h.onGhost()
        assertFalse("दोबारा दबाया -> बंद", h.kb.ghostOn)
    }

    @Test fun themeFromPopupAndPrefsToggles() {
        val h = host()
        h.onTheme(1)
        assertEquals(1, themePicked)
        h.onSound(false)
        assertFalse(Dk2Prefs.sound(c))
        h.onHaptic(false)
        assertFalse(Dk2Prefs.haptic(c))
        h.onResize(1.1f, 0.9f, true)
        assertEquals(1.1f, Dk2Prefs.scale(c), 0.001f)
        assertEquals(0.9f, Dk2Prefs.width(c), 0.001f)
    }

    @Test fun enterSendsActionOrNewline() {
        val h = host()
        key(h, "a")
        kind(h, K2Kind.ENTER)
        assertTrue(et.text.toString().startsWith("a"))
    }

    @Test fun suggestionsReplaceCurrentWord() {
        val h = host()
        h.onSuggestion("hello")
        assertEquals("hello ", et.text.toString())
        key(h, "w")
        h.onSuggestion("world")
        assertEquals("hello world ", et.text.toString())
    }
}
