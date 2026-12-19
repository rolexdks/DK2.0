package com.dk.assistant.web

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.dk.assistant.SecretCodec
import com.dk.assistant.agent.web.WebVault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 19 दिसंबर 2026: वेबसाइट लॉग-इन ताले में (असली में AndroidKeyStore; यहाँ नकली ताला) */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class WebVaultTest {
    private val c: Context get() = ApplicationProvider.getApplicationContext()

    private object Fake : SecretCodec {
        override fun seal(plain: String) = "dkenc1:" + plain.reversed()
        override fun open(sealed: String) = sealed.removePrefix("dkenc1:").reversed()
    }
    private object Broken : SecretCodec {
        override fun seal(plain: String): String? = null
        override fun open(sealed: String): String? = null
    }

    @Test fun saveFindRemove_neverPlain() {
        val v = WebVault(c, Fake)
        assertTrue(v.save("https://www.autodraft.ai/login", "me@x.com", "Pa55word!", allowAlways = false))
        val raw = c.getSharedPreferences(WebVault.FILE, Context.MODE_PRIVATE).all.values.joinToString()
        assertFalse(raw.contains("Pa55word!"))                       // फ़ाइल में सादा password नहीं
        assertEquals(listOf("autodraft.ai"), v.hosts())
        val l = v.find("https://accounts.autodraft.ai/signin")!!
        assertEquals("me@x.com", l.user)
        assertEquals("Pa55word!", l.pass)
        assertEquals("https://www.autodraft.ai/login", l.url)
        assertFalse(v.allowed("autodraft.ai"))                       // पहली बार पूछना है
        v.allow("autodraft.ai")
        assertTrue(v.allowed("autodraft.ai"))
        v.remove("autodraft.ai")
        assertNull(v.find("autodraft.ai"))
    }

    @Test fun keystoreFails_nothingSaved() {
        val v = WebVault(c, Broken)
        assertFalse(v.save("site.com", "u", "p", allowAlways = true))
        assertFalse(v.save("not a site", "u", "p", allowAlways = true))
        assertTrue(v.hosts().isEmpty())
    }
}
