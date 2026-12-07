package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** 7 दिसंबर 2026 (मालिक: स्पीड, चरण 1): बिना AI वाले नए तेज़ रास्ते */
class SpeedFastPathTest {
    private val wake = listOf("डीके", "dk")
    private fun type(t: String, fg: String = "") = LocalRouter.route(t, wake, fg)?.action?.optString("type")
    private fun act(t: String, fg: String = "") = LocalRouter.route(t, wake, fg)!!.action

    @Test fun musicAppsPicked() {
        assertEquals("spotify", MusicApps.pick("spotify पर arijit singh चलाओ")?.key)
        assertEquals("ytmusic", MusicApps.pick("youtube music पर kesariya बजाओ")?.key)
        assertEquals("jiosaavn", MusicApps.pick("jiosaavn पर गाने चलाओ")?.key)
        assertNull(MusicApps.pick("एक गाना चलाओ"))   // "गाना" शब्द = Gaana ऐप नहीं
    }

    @Test fun musicRoutesWithoutAi() {
        assertEquals("music_play", type("Spotify पर Arijit Singh चलाओ"))
        assertEquals("spotify", act("Spotify पर Arijit Singh चलाओ").optString("app"))
        // YouTube (बिना music) = पुराना रास्ता
        assertNotEquals("music_play", type("YouTube पर Arijit Singh का गाना चलाओ"))
    }

    @Test fun appSettings() {
        assertEquals("app_settings", type("WhatsApp ऐप की सेटिंग खोलो"))
        assertEquals("whatsapp", act("WhatsApp ऐप की सेटिंग खोलो").optString("name"))
        assertEquals("app_settings", type("instagram app info"))
        // पुराने फ़ोन-सेटिंग वाले रास्ते नहीं छीनने
        assertNotEquals("app_settings", type("कीबोर्ड की सेटिंग खोलो"))
        assertNotEquals("app_settings", type("नोटिफिकेशन सेटिंग खोलो"))
    }

    @Test fun callLast() {
        assertEquals("call_last", type("आखिरी नंबर पर कॉल करो"))
        assertEquals("call_last", type("last number पर call करो"))
        assertEquals("call_last", type("redial"))
        assertNull(FastCmds.parse("आखिरी नंबर पर कॉल मत करो"))
        assertNull(FastCmds.parse("आखिरी नंबर पर मैसेज भेजो"))
    }

    @Test fun openFirst() {
        assertEquals("open_first", type("पहला वीडियो खोलो"))
        assertEquals("video", act("पहला वीडियो खोलो").optString("kind"))
        assertEquals("open_first", type("first result open करो"))
        assertNull(FastCmds.parse("पहला प्रोडक्ट कार्ट में डालो"))
    }

    @Test fun firstPickSkipsBarsAndPicksTopResult() {
        val w = 1080; val h = 2400
        val items = listOf(
            FirstPick.Item(1, "android.widget.EditText", "Search", true, true, 0, 100, 1080, 250),
            FirstPick.Item(2, "android.view.ViewGroup", "Shorts", true, false, 0, 2250, 1080, 2400),
            FirstPick.Item(3, "android.view.ViewGroup", "Second video", true, false, 0, 1200, 1080, 1800),
            FirstPick.Item(4, "android.view.ViewGroup", "First video", true, false, 0, 500, 1080, 1100),
            FirstPick.Item(5, "android.widget.Button", "All", true, false, 0, 380, 200, 460)
        )
        assertEquals(4, FirstPick.pick(items, w, h, video = true)?.id)
        assertNull(FirstPick.pick(items.take(2), w, h, video = true))
    }

    @Test fun waParseForDirectSend() {
        val (c, m) = TaskQueue.parseWa("राहुल को WhatsApp पर मैसेज भेजो कि मैं आ रहा हूँ")
        assertNotNull(c); assertNotEquals("", c.trim()); assertNotEquals("", m.trim())
    }
}
