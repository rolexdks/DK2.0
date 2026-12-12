package com.dk.assistant.dkkb

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.typewriter.TwPrivacy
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

/**
 * 12 दिसंबर 2026 (मालिक: "कुछ भी कॉपी करें तो कीबोर्ड पर आए, स्क्रीनशॉट भी; OTP वाली जगह पर सिर्फ़ नंबर").
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DkKb2ClipOtpDec12Test {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()
    private val edit by lazy { EditText(c) }
    private var ic: InputConnection? = null
    private var info = EditorInfo()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun host(type: Int = InputType.TYPE_CLASS_TEXT, hint: String? = null): DkPhotoHost {
        edit.inputType = type
        edit.hint = hint
        info = EditorInfo()
        ic = edit.onCreateInputConnection(info)
        val h = DkPhotoHost(c, object : DkPhotoHost.Ime {
            override fun ic() = ic
            override fun info() = info
            override fun pickIme() = Unit
        })
        val a = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        a.setContentView(h)
        val dm = c.resources.displayMetrics
        repeat(2) {
            h.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST))
            h.layout(0, 0, h.measuredWidth, h.measuredHeight)
        }
        h.check()
        idle()
        return h
    }

    private fun copy(text: String) {
        c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("t", text))
    }

    @Test fun copiedTextShowsAsChipAndPastes() {
        val h = host()
        copy("Hello world")
        h.clipboard.read(fresh = true); idle(); h.refreshTyped()
        val kb = h.kb
        assertTrue("चिप दिखी", kb.clipShown)
        assertEquals(View.VISIBLE, kb.sugBar.visibility)
        assertTrue(kb.sugViews[0].text.toString().contains("Hello world"))
        assertEquals("सब-मिटाओ और 👻 रहते", View.VISIBLE, kb.clearAll.visibility)
        kb.sugViews[0].performClick(); idle()
        assertEquals("Hello world", edit.text.toString())
        assertFalse("चिपकाने के बाद चिप नहीं", kb.clipShown)
        // वही दोबारा नहीं
        h.clipboard.read(fresh = false); h.refreshTyped()
        assertFalse(kb.clipShown)
    }

    @Test fun longPressDismissesChip() {
        val h = host()
        copy("dismiss me")
        h.clipboard.read(fresh = true); h.refreshTyped()
        assertTrue(h.kb.clipShown)
        h.kb.sugViews[0].performLongClick(); idle()
        assertFalse(h.kb.clipShown)
        assertEquals("", edit.text.toString())
    }

    @Test fun numberFieldShowsOnlyDigitPad() {
        val h = host(InputType.TYPE_CLASS_NUMBER)
        assertTrue(h.numPad)
        assertEquals(DkPage.PHONE, h.kb.page)
        val chars = h.kb.keys.filter { it.key.action == DkAction.CHAR }.map { it.key.label }
        assertTrue("कोई अक्षर नहीं: $chars", chars.none { l -> l.any { it.isLetter() } })
        for (d in "0123456789") assertTrue("$d है", d.toString() in chars)
        h.kb.keys.first { it.key.label == "4" }.let { it.press(); it.release(fire = true) }; idle()
        assertEquals("4", edit.text.toString())
    }

    @Test fun otpTextFieldByHintShowsDigitPadAndPastesCopiedCode() {
        val h = host(InputType.TYPE_CLASS_TEXT, hint = "Enter OTP")
        assertTrue(h.numPad)
        assertEquals(DkPage.PHONE, h.kb.page)
        copy("Your DK verification code is 482913. Do not share.")
        h.clipboard.read(fresh = true); h.refreshTyped()
        assertTrue(h.kb.clipShown)
        assertTrue(h.kb.sugViews[0].text.toString().contains("482913"))
        h.kb.sugViews[0].performClick(); idle()
        assertEquals("482913", edit.text.toString())
    }

    @Test fun normalTextFieldKeepsLetters() {
        val h = host(InputType.TYPE_CLASS_TEXT, hint = "Message")
        assertFalse(h.numPad)
        assertEquals(DkPage.LETTERS, h.kb.page)
    }

    @Test fun numPadRules() {
        assertTrue(DkNumPad.wants(TwPrivacy.CLASS_NUMBER))
        assertTrue(DkNumPad.wants(TwPrivacy.CLASS_PHONE))
        assertTrue(DkNumPad.wants(TwPrivacy.CLASS_NUMBER or TwPrivacy.NUM_VAR_PASSWORD))
        assertTrue(DkNumPad.wants(TwPrivacy.CLASS_TEXT, "Enter OTP"))
        assertTrue(DkNumPad.wants(TwPrivacy.CLASS_TEXT, "6-digit code"))
        assertTrue(DkNumPad.wants(TwPrivacy.CLASS_TEXT, null, null, "smsOtpCode"))
        assertTrue(DkNumPad.wants(TwPrivacy.CLASS_TEXT, "ओटीपी डालें"))
        assertTrue(DkNumPad.wants(TwPrivacy.CLASS_TEXT, "Verification code"))
        assertFalse(DkNumPad.wants(TwPrivacy.CLASS_TEXT, "Message"))
        assertFalse(DkNumPad.wants(TwPrivacy.CLASS_TEXT, "Shopping"))
        assertFalse(DkNumPad.wants(TwPrivacy.CLASS_TEXT or TwPrivacy.VAR_EMAIL, "OTP email"))
        assertFalse(DkNumPad.wants(TwPrivacy.CLASS_TEXT or TwPrivacy.VAR_PASSWORD, "PIN"))
        assertFalse(DkNumPad.wants(0, "OTP"))
    }

    @Test fun previewAndCode() {
        assertEquals("482913", DkClipboard.preview("482913"))
        assertEquals("••••••", DkClipboard.preview("aB3#xYz9q"))
        assertTrue(DkClipboard.preview("a".repeat(60)).endsWith("…"))
        assertEquals("one two", DkClipboard.preview("one\n two"))
        assertEquals("482913", DkClipboard.code("OTP 482913 hai"))
        assertNull(DkClipboard.code("no code here"))
        assertNull(DkClipboard.code("call 98765432101"))
    }

    @Test fun chipExpires() {
        val now = 1_000_000_000L
        val t = DkClipboard.Chip("k", "x", null, false, now)
        assertTrue(DkClipboard.alive(t, now + DkClipboard.TEXT_MS))
        assertFalse(DkClipboard.alive(t, now + DkClipboard.TEXT_MS + 1))
        val s = DkClipboard.Chip("s", null, "/x.png", true, now)
        assertFalse(DkClipboard.alive(s, now + DkClipboard.SHOT_MS + 1))
    }

    @Test fun screenshotChipWiring() {
        val dir = listOf(java.io.File("src/main/java/com/dk/assistant/dkkb"), java.io.File("app/src/main/java/com/dk/assistant/dkkb")).first { it.isDirectory }
        val clip = java.io.File(dir, "DkClipboard.kt").readText()
        assertTrue(clip.contains("TwClipStore.latestShot") && clip.contains("TwClipStore.hasShotPermission"))
        val host = java.io.File(dir, "DkPhotoHost.kt").readText()
        assertTrue("इमेज वहीं जहाँ ऐप ले सके", host.contains("InputConnectionCompat.commitContent") && host.contains("getContentMimeTypes"))
    }
}
