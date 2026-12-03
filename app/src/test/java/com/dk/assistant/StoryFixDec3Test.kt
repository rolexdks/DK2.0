package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3 दिसंबर 2026 (मालिक): कहानी की कमियाँ (समय, सुराग, वजह, स्वभाव, छोटे संवाद, वर्तनी) + DK डायरेक्टर (3D कार्टून, थंबनेल, साफ़ लिंक) */
class StoryFixDec3Test {
    private fun src(n: String): String = listOf("src/main/java/com/dk/assistant/$n", "app/src/main/java/com/dk/assistant/$n").map { File(it) }.first { it.exists() }.readText()

    @Test fun storyRulesAddedLastAndOldKept() {
        val sys = StoryCraft.system(StoryPrompt.SYSTEM)
        assertTrue(sys.startsWith(StoryPrompt.SYSTEM))
        assertTrue(sys.indexOf("13. OWNER'S STORY FIX RULES") > sys.indexOf("12. DKAI ADVANCED STORY SYSTEM"))
        listOf("TIME MUST BE CLEAR", "\"कल\"", "EVERY CLUE GETS AN ANSWER", "\"चोरी\"", "six months", "CHARACTER NATURE STAYS THE SAME",
            "10-15 words", "क्षमा प्रार्थी", "पर्दादारी", "SIMPLE NARRATION", "broke trust", "रुआँसा", "FINAL CHECK", "\"नाम (भाव): संवाद\"", "\"नरेशन: ...\"")
            .forEach { assertTrue(it, sys.contains(it)) }
        assertTrue(StoryQuality.SYSTEM.contains("EVERY clue") && StoryQuality.SYSTEM.contains("\"कल\""))
        assertTrue(StoryPlanner.SYSTEM.contains("\"clues\""))
    }

    @Test fun spellingFixedInPolish() {
        assertEquals("गुड्डू (रुआँसा होकर): भैया।", StoryFix.spell("गुड्डू (रुसासा होकर): भैया।"))
        assertEquals("उन्होंने कहा, बहुत।", StoryFix.spell("उन्होने कहा, बोहोत।"))
        assertEquals("अमित (रुआँसी आवाज़ में): चलो।", StoryOptions().polish("अमित (रुसासी आवाज़ में): चलो।"))
        assertEquals("बोहोतेरा", StoryFix.spell("बोहोतेरा"))      // पूरा शब्द ही बदले
    }

    @Test fun longBookishAndTimeSlipCaught() {
        val long = "आदित्य (गुस्से में): तुम लोग समझते क्यों नहीं हो कि पापा ने यह सब किसके लिए और किस मजबूरी में किया होगा भला?"
        assertEquals(1, StoryFix.longLines(long + "\nअभिषेक (शांत): बैठो।\nनरेशन: " + "बहुत ".repeat(30)).size)
        val p = StoryCheck.part(long, 2, 4, null, emptyList())
        assertTrue(p.any { !it.severe && it.text.contains("longer than 15 words") })
        assertTrue(StoryCheck.part(List(4) { long }.joinToString("\n"), 2, 4, null, emptyList()).any { it.severe && it.text.contains("longer than 15 words") })
        assertTrue(StoryFix.bookish("अमित (डरते हुए): मैं क्षमा प्रार्थी हूँ।").any { it.first == "क्षमा प्रार्थी" })
        assertTrue(StoryFix.bookish("नेत्रहीन").isEmpty())
        val t = "नरेशन: एक महीने बाद, शाम को।\nअमित (डरते हुए): कल जो हुआ... व... वो।"
        assertEquals(1, StoryFix.timeSlips(t).size)
        assertTrue(StoryFix.timeSlips("अमित: कल चलेंगे।\nनरेशन: एक महीने बाद।").isEmpty())
        assertTrue(StoryCheck.part(t, 2, 4, null, emptyList()).any { it.text.contains("\"कल\"") })
        assertTrue(StoryFix.issues("नरेशन: अगली सुबह।\nअभिषेक (नरमी से): चाय पी लो भैया।\nMoral:\nसच छुपाने से भरोसा टूटता है।").isEmpty())
    }

    @Test fun cluesPlannedCarriedAndChecked() {
        val json = """{"title":"तिजोरी","timeline":"6 महीने","characters":[{"name":"आदित्य","nature":"गुस्सैल"},{"name":"अमित","nature":"डरपोक"}],
            "beats":["क","ख"],"clues":[{"clue":"अनजान आदमी","answer":"पापा का डॉक्टर","part":2},"नए पैसे → कर्ज़ चुकाने के"]}"""
        val b = StoryBible.parse(json, 2)!!
        assertEquals(listOf("अनजान आदमी → पापा का डॉक्टर (भाग 2)", "नए पैसे → कर्ज़ चुकाने के"), b.clues)
        assertTrue(b.brief().contains("CLUE LEDGER") && b.brief().contains("पापा का डॉक्टर"))
        assertEquals(b.clues, StoryBible.parse(b.toJson(), 2)!!.clues)
        assertTrue(StoryCheck.whole(listOf("आदित्य: चलो।", "अमित: हाँ।"), b).any { it.contains("सुराग") && it.contains("अनजान आदमी") })
        assertTrue(StoryFix.lastNote(b).contains("अनजान आदमी")); assertTrue(StoryFix.lastNote(null).contains("every clue"))
        assertTrue(src("StoryWriter.kt").contains("StoryFix.lastNote(bible)"))
    }

    @Test fun directorOneCartoonStyleAndRules() {
        val s = StoryDirector.SYSTEM
        listOf(StoryDirector.STYLE, "--ar 1:1", "no people", "3D render", "cartoon illustration", "2-3 different backgrounds", "एक महीने बाद", "छह महीने बाद",
            "समय की चेतावनी", "No text, no letters", "Canva", "ONE side only", "पापा ज़िंदा हैं?", "2-4 simple words", "no backticks", "आखिरी जाँच",
            "खोज-SFX", "no-copyright", "थंबनेल AI प्रॉम्प्ट (English):").forEach { assertTrue(it, s.contains(it)) }
        assertFalse(s.contains("realistic AI images"))
        assertFalse(s.contains("the Hindi text in double quotes"))
        val out = StoryDirector.enrich("AI इमेज prompt: photorealistic old man, 8k, ultra sharp\nलुक: रियलिस्टिक, live-action फ़िल्म")
        assertFalse(out.contains("realistic", true) || out.contains("8k", true) || out.contains("live-action") || out.contains("रियलिस्टिक"))
        assertTrue(out.contains("3D animated cartoon old man, ultra sharp"))
    }

    @Test fun directorLinksClean() {
        val ls = StoryDirector.links(StoryDirector.Kind.BG, "`dark old house night`")
        assertTrue(ls.any { it.second == "https://pixabay.com/images/search/dark%20old%20house%20night/" })
        ls.forEach { assertFalse(it.second.contains("%60") || it.second.contains("`")) }
        assertEquals("dark old house night", StoryDirector.cleanQuery("%60dark old house night%60"))
        val out = StoryDirector.enrich("• खोज-BG: `dark old house night 3D render`")
        assertTrue(out.contains("https://pixabay.com/images/search/dark%20old%20house%20night%203D%20render/"))
        assertFalse(out.contains("`") || out.contains("%60"))
    }
}
