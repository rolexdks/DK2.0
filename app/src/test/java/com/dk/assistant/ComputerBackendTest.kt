package com.dk.assistant

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 9 दिसंबर 2026 (मालिक: "DK कंप्यूटर को backend से जोड़ो - ऐप में कंप्यूटर की API नहीं डली तो backend से जवाब"):
 * कोई key नहीं + DK सर्वर चालू = DK कंप्यूटर सर्वर से (काम "computer" नाम से), खोज भी सर्वर से, एक-key मोड में भी नहीं रुकता.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ComputerBackendTest {
    private val c: Context get() = ApplicationProvider.getApplicationContext()

    @After fun reset() {
        AiRouter.readyOverride = null
        AiRouter.customOverride = null
        Prefs.edit(c) { putBoolean(ApiScopes.ONE_KEY_ON, false) }
    }

    @Test fun noKeyUsesDkServerAsComputerTask() {
        AiRouter.readyOverride = true
        AiRouter.customOverride = false
        val ai = CoderAi.forComputer(c) { _, _ -> }
        assertNotNull("बिना key DK कंप्यूटर को सर्वर मिलना चाहिए", ai)
        assertEquals(AiRouter.PROVIDER_ID, ai!!.provider.id)
        assertEquals(AiRouter.Task.COMPUTER, ai.model)
    }

    @Test fun serverInChainGetsComputerTask() {
        AiRouter.readyOverride = true
        AiRouter.customOverride = false
        val own = CoderAi(Providers.byId("groq")!!, "gsk_test", "llama", "https://api.groq.com/openai/v1")
        val chain = CoderAi.withServer(own, { _, _ -> }, AiRouter.Task.CODER)!!.serverAs(AiRouter.Task.COMPUTER)
        assertEquals("groq", chain.provider.id)
        val last = chain.fallbackList().last()
        assertEquals(AiRouter.PROVIDER_ID, last.provider.id)
        assertEquals(AiRouter.Task.COMPUTER, last.model)
        assertTrue(own.serverAs(AiRouter.Task.COMPUTER) === own)          // सर्वर न जुड़ा हो तो कुछ नहीं बदलता
    }

    @Test fun noKeyNoServerStillSaysAddKey() {
        AiRouter.readyOverride = false
        AiRouter.customOverride = false
        assertNull(CoderAi.forComputer(c) { _, _ -> })
    }

    @Test fun oneKeyModeBlankKeyComputerRunsFromServer() {
        Prefs.edit(c) { putBoolean(ApiScopes.ONE_KEY_ON, true) }
        AiRouter.readyOverride = true
        assertNull(OneKeyGate.check(c, OneKeyGate.Work.COMPUTER))
        // बाकी भारी काम पहले जैसे (सिर्फ़ DK कंप्यूटर बदला)
        assertNotNull(OneKeyGate.check(c, OneKeyGate.Work.CODING))
        AiRouter.readyOverride = false
        assertNotNull(OneKeyGate.check(c, OneKeyGate.Work.COMPUTER))
        assertTrue(OneKeyGate.serverCovers(OneKeyGate.Work.COMPUTER, true))
        assertFalse(OneKeyGate.serverCovers(OneKeyGate.Work.COMPUTER, false))
        assertFalse(OneKeyGate.serverCovers(OneKeyGate.Work.CODING, true))
    }

    @Test fun searchFallsBackToServerLast() {
        assertEquals(listOf(ComputerTools.SERVER), ComputerTools.searchChain("auto", false, false, false, false, true))
        assertEquals(listOf("tavily", "exa", ComputerTools.SERVER), ComputerTools.searchChain("auto", false, true, false, true, true))
        assertEquals(listOf("exa", "gemini", ComputerTools.SERVER), ComputerTools.searchChain("exa", true, false, false, true, true))
        assertTrue(ComputerTools.searchChain("auto", false, false, false, false, false).isEmpty())
        assertEquals("DK सर्वर", ComputerTools.searchLabel(ComputerTools.SERVER))
    }

    @Test fun parsesServerSearch() {
        val raw = """{"ok":true,"provider":"tavily","results":[{"title":"A","url":"https://a.com","snippet":"aa"},{"title":"B","url":"","snippet":"x"},{"title":"C","url":"https://c.com","content":"cc"}]}"""
        val h = ComputerTools.parseServer(raw)
        assertEquals(listOf("https://a.com", "https://c.com"), h.map { it.url })
        assertEquals("aa", h[0].snippet); assertEquals("cc", h[1].snippet)
        assertTrue(ComputerTools.parseServer("{}").isEmpty())
    }
}
