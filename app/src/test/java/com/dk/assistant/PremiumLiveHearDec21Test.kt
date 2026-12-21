package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 21 दिसंबर 2026 (मालिक): प्रीमियम फ़ोन पर Live जुड़ता पर सुनता/लिखता नहीं + Live चालू रहने पर बैटरी */
class PremiumLiveHearDec21Test {
    private fun src(name: String) = listOf(File("src/main/java/com/dk/assistant/$name"), File("app/src/main/java/com/dk/assistant/$name"))
        .first { it.exists() }.readText()

    @Test fun serverTicket_tokenModelsFirst_ownKeyUnchanged() {
        val old = GeminiLive.FALLBACK_MODELS
        val srv = LiveDkServer.serverOrder(true, old)
        assertEquals("gemini-live-1", srv[0]); assertEquals("gemini-4-live", srv[1])
        assertEquals(srv.size, srv.distinct().size)
        assertTrue(srv.containsAll(old))
        assertEquals(old, LiveDkServer.serverOrder(false, old))   // अपनी key = वैसा ही
    }

    @Test fun serverOrder_wiredOnBothPaths() {
        val g = src("GeminiLive.kt")
        assertEquals(2, Regex(Regex.escape("LiveDkServer.serverOrder(LiveDkServer.isServer(key), LiveModelPick.order(")).findAll(g).count())
    }

    @Test fun guard_neverHoldsWithoutCaption() {
        assertFalse(PhoneAudioGuard.canHold(true, 5_000, captionUsable = false))   // बिना caption = आवाज़ Gemini को
        assertTrue(PhoneAudioGuard.canHold(true, 5_000, captionUsable = true))     // caption हो = पहले जैसा
        assertFalse(PhoneAudioGuard.canHold(false, 5_000, captionUsable = true))
        assertFalse(PhoneAudioGuard.canHold(true, 500, captionUsable = true))
        assertTrue(src("GeminiLiveMic.kt").contains("PhoneAudioGuard.canHold(mediaOn, now - playEnd, caption?.usable == true)"))
    }

    @Test fun quietRoom_skipsSilero_onlyWhenSafe() {
        assertTrue(LiveQuietVad.skip(200.0, 250.0, false, 10_000))
        assertFalse(LiveQuietVad.skip(400.0, 250.0, false, 10_000))   // शोर से 1.6 गुना = धीमी बात भी जाँचो
        assertFalse(LiveQuietVad.skip(100.0, 250.0, true, 10_000))    // बात चल रही
        assertFalse(LiveQuietVad.skip(100.0, 250.0, false, 500))      // DK अभी बोला (टोकने की जाँच)
        assertTrue(LiveQuietVad.QUIET_FACTOR < 1.6)
        assertTrue(src("GeminiLiveMic.kt").contains("val prob = if (quiet) 0f else vad?.feed(buf, CHUNK_SAMPLES) ?: -1f"))
    }
}
