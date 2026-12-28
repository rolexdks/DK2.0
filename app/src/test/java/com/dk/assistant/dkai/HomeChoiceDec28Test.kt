package com.dk.assistant.dkai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * 28 दिसंबर 2026 (मालिक): Appearance - "DKAI orb" के अंदर Energy Core / साइज़-रंग / झलक / हलचल / तैरता ORB; "Home character"
 * अलग; होम के लिए एक ही साझा चुनाव (गोला या पात्र), दोबारा खोलने पर भी वही; कैरेक्टर का आकार पट्टी से, सिर / शरीर न कटे.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class HomeChoiceDec28Test {
    private fun src(p: String): String =
        listOf(File("src/main/java/com/dk/assistant/$p"), File("app/src/main/java/com/dk/assistant/$p")).first { it.exists() }.readText()

    @Test fun orbOrCharacter_oneSharedChoice_persists() {
        val c = RuntimeEnvironment.getApplication()
        assertEquals(HomeAvatars.DEFAULT_ID, HomeAvatars.chosenId(c))        // पहली बार = पहला कैरेक्टर (पहले जैसा)
        assertFalse(HomeAvatars.orbChosen(c))
        HomeAvatars.chooseOrb(c)
        assertTrue(HomeAvatars.orbChosen(c)); assertNull(HomeAvatars.chosenId(c))
        assertEquals(HomeAvatars.ORB, HomeAvatars.choice(c))                  // किसी पात्र टाइल पर ✓ नहीं
        // ऐप दोबारा खुले = वही pref फिर से पढ़ा
        val raw = c.getSharedPreferences("dk_prefs", android.content.Context.MODE_PRIVATE).getString(HomeAvatars.PREF, null)
        assertEquals(HomeAvatars.ORB, raw)
        HomeAvatars.chooseAvatar(c, "dk_char_06")
        assertFalse(HomeAvatars.orbChosen(c)); assertEquals("dk_char_06", HomeAvatars.chosenId(c))
        val v = HomeAvatars.version; HomeAvatars.chooseOrb(c); assertTrue(HomeAvatars.version > v)   // होम तुरंत बदले
    }

    /** असली Settings पन्ना: गोला चुना हो, फिर पात्र की टाइल छुओ = पात्र चुना, गोले का ✓ हटा (emulator पर uiautomator चूकता था) */
    @Test fun tapCharacterTileAfterOrb_switchesChoice() {
        val c = RuntimeEnvironment.getApplication()
        HomeAvatars.chooseOrb(c)
        val a = org.robolectric.Robolectric.buildActivity(com.dk.assistant.SettingsActivity::class.java,
            android.content.Intent(c, com.dk.assistant.SettingsActivity::class.java).putExtra("section", "ui")).setup().get()
        fun all(v: android.view.View): List<android.view.View> =
            listOf(v) + if (v is android.view.ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
        val views = all(a.window.decorView)
        val tiles = views.filter { (it.contentDescription ?: "").startsWith(com.dk.assistant.UiLang.s("होम कैरेक्टर: ")) }
        assertTrue("tiles=${tiles.size}", tiles.size >= 10)
        assertTrue(tiles.none { it.isSelected })                                  // गोला चुना = किसी पात्र पर ✓ नहीं
        val orb = views.first { it.contentDescription == com.dk.assistant.UiLang.s("होम पर गोला (orb) दिखाओ") }
        assertTrue(orb.isSelected)
        tiles[1].performClick()
        assertFalse(orb.isSelected)                                               // पात्र चुना = गोले से ✓ हटा
        assertFalse(HomeAvatars.orbChosen(c))
        assertEquals(HomeAvatars.list(c)[1].id, HomeAvatars.chosenId(c))
        assertTrue(tiles[1].isSelected); assertEquals(1, tiles.count { it.isSelected })
        orb.performClick()                                                        // फिर गोला = पात्र से ✓ हटा
        assertTrue(HomeAvatars.orbChosen(c)); assertTrue(orb.isSelected); assertTrue(tiles.none { it.isSelected })
    }

    @Test fun charSize_clamped_andPersisted() {
        val c = RuntimeEnvironment.getApplication()
        assertEquals(100, HomeAvatars.charSize(c))
        HomeAvatars.setCharSize(c, 999); assertEquals(HomeAvatars.CHAR_MAX, HomeAvatars.charSize(c))
        HomeAvatars.setCharSize(c, 1); assertEquals(HomeAvatars.CHAR_MIN, HomeAvatars.charSize(c))
        HomeAvatars.setCharSize(c, 120); assertEquals(120, HomeAvatars.charSize(c))
    }

    @Test fun sizedScale_neverCutsHeadOrBody() {
        val boxes = listOf(floatArrayOf(1080f, 1400f), floatArrayOf(720f, 700f), floatArrayOf(1600f, 900f), floatArrayOf(480f, 420f))
        val imgs = listOf(floatArrayOf(512f, 768f), floatArrayOf(900f, 900f), floatArrayOf(300f, 520f))
        for (b in boxes) for (i in imgs) {
            var last = 0f
            for (p in HomeAvatars.CHAR_MIN..HomeAvatars.CHAR_MAX step 5) {
                val s = HomeCharacterView.sizedScale(b[0], b[1], i[0], i[1], p)
                assertTrue("कटा नहीं ${b.toList()} ${i.toList()} $p", i[0] * s <= b[0] * 0.92f + 0.5f && i[1] * s <= b[1] * 0.97f + 0.5f)
                assertTrue("असली के 2 गुने से ज़्यादा नहीं", s <= HomeCharacterView.MAX_UP_BIG + 1e-4f)
                assertTrue("पट्टी बढ़े तो छोटा नहीं", s >= last - 1e-5f); last = s
            }
            assertEquals(HomeCharacterView.scaleFor(b[0], b[1], i[0], i[1]), HomeCharacterView.sizedScale(b[0], b[1], i[0], i[1], 100), 1e-5f)
        }
        // बड़ा करने पर सच में बड़ा (जगह हो तो)
        assertTrue(HomeCharacterView.sizedScale(1080f, 1400f, 300f, 520f, 140) > HomeCharacterView.sizedScale(1080f, 1400f, 300f, 520f, 100))
        assertTrue(HomeCharacterView.sizedScale(1080f, 1400f, 300f, 520f, 60) < HomeCharacterView.sizedScale(1080f, 1400f, 300f, 520f, 100))
    }

    @Test fun settings_orbCardHoldsAll_homeCharacterSeparate() {
        val s = src("SettingsLook.kt")
        val ui = s.substringAfter("fun SettingsActivity.secUi()").substringBefore("\ninternal fun ")
        for (gone in listOf("DK Energy Core के रंग", "ORB का साइज़ और रंग", "झलक", "एनिमेशन", "तैरता ORB")) {
            assertFalse("अलग खाना हटा: $gone", ui.contains("card(\"$gone\""))
            assertTrue("DKAI orb के अंदर: $gone", s.contains("orbPart(box, \"$gone\""))
        }
        val orbCard = s.substringAfter("card(\"DKAI का orb\"").substringBefore("card(\"होम कैरेक्टर\"")
        for (k in listOf("homeOrbPick(box)", "DkaiOrbs.ORBS", "EnergyCore", "orbLookCard(box)", "OrbView(this)", "T.MOTIONS",
            "Prefs.setFloatOrbOn", "Prefs.setFloatBuddyDp", "Prefs.setFloatOrbDp", "pickFloatChar"))
            assertTrue("सुविधा वही: $k", orbCard.contains(k))
        val hc = s.substringAfter("card(\"होम कैरेक्टर\"").substringBefore("\n    }\n")
        assertTrue(hc.contains("homeCharacterGrid(box)") && hc.contains("homeCharSize(box)"))
        // एक चुनो = दूसरे से ✓ हटे
        assertTrue(s.contains("repaintOrb = homeOrbPick(box) { repaintChars() }"))
        assertTrue(s.contains("repaintChars = homeCharacterGrid(box) { repaintOrb(); prevRefresh() }"))
        assertTrue(s.contains("H.chooseOrb(this); paint(); onPick()"))
        // होम: आकार बदलते ही नया sig
        val d = src("dkai/DkaiScreen.kt")
        assertTrue(d.contains("|\$reserve|\$size\"") && d.contains("centerChar.sizePct = size"))
        val search = com.dk.assistant.SettingsSearch.ENTRIES.filter { it.section == "ui" }.map { it.card }
        for (gone in listOf("DK Energy Core के रंग", "ORB का साइज़ और रंग", "तैरता ORB", "एनिमेशन")) assertFalse(gone, search.contains(gone))
        assertTrue(search.contains("होम कैरेक्टर"))
    }
}
