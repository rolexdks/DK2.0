package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2 दिसंबर 2026: DK डायरेक्टर - लिंक code से (असली नो-कॉपीराइट साइटें), खोज-लाइनें सजती हैं, माँग में पूरी कहानी */
class StoryDirectorTest {
    @Test fun linksAreRealAndEncoded() {
        val m = StoryDirector.links(StoryDirector.Kind.MUSIC, "sad piano village")
        assertTrue(m.any { it.second == StoryDirector.YT_AUDIO_LIBRARY })
        assertTrue(m.any { it.second == "https://pixabay.com/music/search/sad%20piano%20village/" })
        val s = StoryDirector.links(StoryDirector.Kind.SFX, "door creak")
        assertTrue(s.any { it.second.startsWith("https://freesound.org/search/?q=door%20creak") && it.second.contains("Creative+Commons+0") })
        assertTrue(s.any { it.second == "https://pixabay.com/sound-effects/search/door%20creak/" })
        assertTrue(StoryDirector.links(StoryDirector.Kind.BG, "village night").any { it.second == "https://www.pexels.com/search/village%20night/" })
        assertTrue(StoryDirector.links(StoryDirector.Kind.VIDEO, "rain").any { it.second == "https://www.pexels.com/search/videos/rain/" })
        assertTrue(StoryDirector.links(StoryDirector.Kind.SFX, "  ").isEmpty())
        StoryDirector.Kind.values().forEach { k -> StoryDirector.links(k, "x y").forEach { assertTrue(it.second.startsWith("https://")); assertFalse(it.second.contains(" ")) } }
    }

    @Test fun enrichTurnsSearchLinesIntoLinks() {
        val raw = "सीन 1 - **गाँव की सुबह**\n• म्यूज़िक: धीमी बाँसुरी\n  खोज-MUSIC: indian flute calm\n• साउंड: मुर्गे की बांग\n  - खोज-SFX: rooster crow\nखोज-BG: indian village morning"
        val out = StoryDirector.enrich(raw)
        assertFalse(out.contains("**"))
        assertFalse(out.contains("खोज-MUSIC"))
        assertTrue(out.contains("म्यूज़िक खोजें: \"indian flute calm\""))
        assertTrue(out.contains("https://pixabay.com/music/search/indian%20flute%20calm/"))
        assertTrue(out.contains("https://pixabay.com/sound-effects/search/rooster%20crow/"))
        assertTrue(out.contains("https://pixabay.com/images/search/indian%20village%20morning/"))
        assertTrue(out.contains("• म्यूज़िक: धीमी बाँसुरी"))     // बाकी लाइनें वैसी ही
    }

    @Test fun requestHasWholeStoryAndFooterHasSites() {
        val r = StoryDirector.request("बेटे की चिट्ठी", listOf("रामू (रोते हुए): अम्मा।", "अम्मा (धीरे से): आ गया बेटा।"), 2)
        assertTrue(r.contains("बेटे की चिट्ठी")); assertTrue(r.contains("[भाग 1]")); assertTrue(r.contains("[भाग 2]"))
        assertTrue(r.contains("आ गया बेटा")); assertTrue(r.contains("लगभग 2"))
        assertTrue(StoryDirector.SYSTEM.contains("खोज-SFX")); assertTrue(StoryDirector.SYSTEM.contains("no-copyright"))
        val f = StoryDirector.footer()
        listOf("YouTube Audio Library", "Pixabay", "Freesound", "Pexels", "Mixkit").forEach { assertTrue(f.contains(it)) }
        assertEquals("4-6", StoryDirector.scenes(1)); assertEquals("14-20", StoryDirector.scenes(12))
    }

    @Test fun keyChangesWithStory() {
        val a = StoryDirector.key("क", listOf("एक"))
        assertEquals(a, StoryDirector.key("क", listOf("एक")))
        assertNotEquals(a, StoryDirector.key("क", listOf("दो")))
    }
}
