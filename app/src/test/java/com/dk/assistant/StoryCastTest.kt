package com.dk.assistant

import com.dk.assistant.dkai.DkaiKit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3 दिसंबर 2026, 3:42 (मालिक): हर किरदार की सबसे सही आवाज़ (बच्चा = बच्चे वाली), आवाज़ सेव */
class StoryCastTest {

    @Test fun ageFromText() {
        assertEquals(StoryCast.Age.CHILD, StoryCast.ageOf("8 साल"))
        assertEquals(StoryCast.Age.OLD, StoryCast.ageOf("70"))
        assertEquals(StoryCast.Age.YOUNG, StoryCast.ageOf("19 साल"))
        assertEquals(StoryCast.Age.ADULT, StoryCast.ageOf("40"))
        assertEquals(StoryCast.Age.OLD, StoryCast.ageOf("दादी"))
        assertEquals(StoryCast.Age.CHILD, StoryCast.ageOf("child, excited"))
        assertNull(StoryCast.ageOf("bold, angry"))      // "bold" में "old" नहीं
        assertNull(StoryCast.ageOf(""))
        assertEquals(StoryCast.Age.ADULT, StoryCast.age("रामू", listOf("calm")))
        assertEquals(StoryCast.Age.CHILD, StoryCast.age("मुन्ना", emptyList()))
        assertEquals(StoryCast.Age.OLD, StoryCast.age("रामू", listOf("old, tired")))
        assertEquals(StoryCast.Age.CHILD, StoryCast.age("रामू", emptyList(), "10 साल"))
    }

    @Test fun bestVoicePerCharacter() {
        val c = StoryCast.cast(linkedMapOf(
            StoryCast.NARRATOR_NAME to StoryCast.Who(true, StoryCast.Age.ADULT),
            "मुन्नी" to StoryCast.Who(true, StoryCast.Age.CHILD),
            "मुन्ना" to StoryCast.Who(false, StoryCast.Age.CHILD),
            "दादी" to StoryCast.Who(true, StoryCast.Age.OLD),
            "दादाजी" to StoryCast.Who(false, StoryCast.Age.OLD),
            "साहूकार" to StoryCast.Who(false, StoryCast.Age.ADULT, villain = true),
        ))
        assertEquals("Sulafat", c.getValue(StoryCast.NARRATOR_NAME).api)
        assertEquals("Leda", c.getValue("मुन्नी").api)
        assertEquals("Puck", c.getValue("मुन्ना").api)
        assertEquals("Gacrux", c.getValue("दादी").api)
        assertEquals("Zubenelgenubi", c.getValue("दादाजी").api)
        assertEquals("Algenib", c.getValue("साहूकार").api)
        assertEquals(c.size, c.values.map { it.api }.toSet().size)   // कोई दो किरदार एक आवाज़ में नहीं
        c.forEach { (n, v) -> assertEquals(n, v.female, listOf("Narrator", "मुन्नी", "दादी").contains(n)) }
        assertEquals("Charon", StoryCast.cast(mapOf(StoryCast.NARRATOR_NAME to StoryCast.Who(false, StoryCast.Age.ADULT))).getValue(StoryCast.NARRATOR_NAME).api)
    }

    @Test fun keepsVoiceAcrossParts() {
        val old = DkaiKit.STUDIO_VOICES.first { it.api == "Autonoe" }
        val c = StoryCast.cast(mapOf("मुन्नी" to StoryCast.Who(true, StoryCast.Age.CHILD), "गुड़िया" to StoryCast.Who(true, StoryCast.Age.CHILD)), mapOf("मुन्नी" to old))
        assertEquals("Autonoe", c.getValue("मुन्नी").api)
        assertEquals("Leda", c.getValue("गुड़िया").api)
        // बहुत सारे किरदार = तब भी हर एक को आवाज़ (लिंग वही)
        val many = StoryCast.cast((1..20).associate { "m$it" to StoryCast.Who(false, StoryCast.Age.ADULT) })
        assertEquals(20, many.size); assertTrue(many.values.all { !it.female })
    }

    @Test fun whoFromScriptAndPlan() {
        val lines = listOf(
            DkaiKit.Line("Narrator", true, "एक दिन…", "calm storytelling"),
            DkaiKit.Line("राघव", false, "माँ!", "excited"),
            DkaiKit.Line("सेठ", false, "पैसे लाओ", "angry"),
        )
        val bible = StoryBible.parse("""{"characters":[{"name":"राघव","age":"9 साल","family":"दादी का पोता"},{"name":"सेठ","age":"50","nature":"लालची, चालाक"}],"beats":["a"]}""", 1)
        val w = StoryCast.who(lines, bible)
        assertEquals(StoryCast.Age.CHILD, w.getValue("राघव").age); assertFalse(w.getValue("राघव").villain)
        assertTrue(w.getValue("सेठ").villain); assertEquals(StoryCast.Age.ADULT, w.getValue("सेठ").age)
        assertFalse(w.getValue("Narrator").villain)
        assertEquals("Puck", StoryCast.cast(w).getValue("राघव").api)
        assertEquals("बच्चा", StoryCast.label(StoryCast.Age.CHILD))
    }

    @Test fun saveNameAndWiring() {
        assertEquals("गाँव का रहस्य - भाग 2.m4a", StoryCast.fileName("गाँव का रहस्य", 1, "m4a"))
        assertEquals("a b - भाग 1.wav", StoryCast.fileName("a/b", 0, "wav"))
        assertEquals("कहानी - भाग 3.m4a", StoryCast.fileName("", 2, ""))
        val dir = listOf("src/main/java/com/dk/assistant", "app/src/main/java/com/dk/assistant").map { File(it) }.first { it.exists() }
        val voice = File(dir, "StoryVoice.kt").readText()
        assertTrue(voice.contains("StoryCast.cast(StoryCast.who(lines, StorySession.bible), keep)"))
        assertTrue(voice.contains("append(StoryCast.AGE_RULE)"))
        val ui = File(dir, "StoryWriterActivity.kt").readText()
        assertTrue(ui.contains("pill(\"सेव\") { saveVoice(i) }"))
        assertTrue(ui.contains("LiveSave.toDownloads(this@StoryWriterActivity, name"))
    }
}
