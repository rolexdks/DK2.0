package com.dk.assistant

import com.dk.assistant.stt.ListenPick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 12 दिसंबर 2026: ऑलराउंडर (एक) key पर आवाज़ की बातचीत - सुनने के रास्ते के फ़ैसले */
class LiveOneKeyListenDec12Test {

    @Test fun backup_uses_downloaded_offline_model() {
        assertEquals(ListenPick.Ear.OWN_SHERPA, ListenPick.backupEar(sherpaReady = true, googleForced = false, googleWindow = false))
    }

    @Test fun backup_without_model_uses_phone_stt() {
        assertEquals(ListenPick.Ear.PHONE_STT, ListenPick.backupEar(sherpaReady = false, googleForced = false, googleWindow = false))
    }

    @Test fun backup_respects_google_choice_and_failure_window() {
        assertEquals(ListenPick.Ear.PHONE_STT, ListenPick.backupEar(true, googleForced = true, googleWindow = false))
        assertEquals(ListenPick.Ear.PHONE_STT, ListenPick.backupEar(true, googleForced = false, googleWindow = true))
    }

    @Test fun one_key_never_opens_second_live_session_for_caption() {
        assertEquals(ListenPick.Caption.LIVE_SELF, ListenPick.caption(sherpaReady = false, ownCaptionKey = false, liveKeyCount = 1, capKeyBlank = false))
        assertEquals(ListenPick.Caption.LIVE_SELF, ListenPick.caption(false, false, 0, false))
    }

    @Test fun caption_prefers_offline_model_then_own_key() {
        assertEquals(ListenPick.Caption.SHERPA, ListenPick.caption(true, true, 1, false))
        assertEquals(ListenPick.Caption.OWN_KEY, ListenPick.caption(false, true, 1, false))
        assertEquals(ListenPick.Caption.SHARED_KEY, ListenPick.caption(false, false, 2, false))
        assertEquals(ListenPick.Caption.LIVE_SELF, ListenPick.caption(false, false, 3, true))
    }

    @Test fun dk_own_speech_is_not_counted_as_video() {
        val ownOnly = listOf(OthersMedia.USAGE_MEDIA to OthersMedia.CONTENT_SPEECH)
        assertFalse(OthersMedia.playing(musicActive = true, ownLive = true, players = ownOnly))
    }

    @Test fun real_video_still_counts() {
        val withVideo = listOf(OthersMedia.USAGE_MEDIA to OthersMedia.CONTENT_SPEECH, OthersMedia.USAGE_MEDIA to 3)
        assertTrue(OthersMedia.playing(true, true, withVideo))
        assertTrue(OthersMedia.playing(true, ownLive = false, players = emptyList()))
        assertTrue(OthersMedia.playing(true, true, null))
        assertFalse(OthersMedia.playing(false, true, withVideo))
    }

    @Test fun fallback_models_include_current_live_model() {
        assertTrue(GeminiLive.FALLBACK_MODELS.contains("gemini-4-live"))
        assertEquals("gemini-3.1-flash-live-preview", GeminiLive.FALLBACK_MODELS.first())
    }
}
