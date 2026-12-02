package com.dk.assistant

import com.dk.assistant.dkai.ModelCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2 दिसंबर 2026: स्टोरी राइटर का मॉडल - ताज़ा सूची से, हटा = अपने-आप, तुरंत रोकें */
class StoryModelsDec2Test {
    private fun e(p: String, m: String, paid: Boolean = false, voice: Boolean = false) = ModelCatalog.Entry(p, m, m, "", paid, voice)
    private val groups = listOf(
        ModelCatalog.Group("gemini", "Gemini", listOf(e("gemini", "gemini-live-x", voice = true), e("gemini", "gemini-9-flash"), e("gemini", "gemini-8-flash"))),
        ModelCatalog.Group("groq", "Groq", listOf(e("groq", "big-paid", paid = true), e("groq", "llama-free"))))

    @Test fun encodeDecode() {
        val p = StoryModels.Pick("openrouter", "meta/llama:free")
        assertEquals(p, StoryModels.decode(StoryModels.encode(p)))
        assertNull(StoryModels.decode("")); assertNull(StoryModels.decode("gemini|")); assertEquals("", StoryModels.encode(null))
    }

    @Test fun newestFreeTextModelAndGoneModels() {
        assertEquals(StoryModels.Pick("gemini", "gemini-9-flash"), StoryModels.newest(groups))      // Live (आवाज़) वाला नहीं
        assertEquals(StoryModels.Pick("gemini", "gemini-8-flash"), StoryModels.newest(groups, StoryModels.Pick("gemini", "gemini-9-flash")))
        assertTrue(StoryModels.stillThere(StoryModels.Pick("groq", "llama-free"), groups))
        assertFalse(StoryModels.stillThere(StoryModels.Pick("gemini", "gemini-old-gone"), groups))   // हटा = अपने-आप
        assertTrue(StoryModels.stillThere(StoryModels.Pick("x", "y"), emptyList()))                   // सूची अभी नहीं = चुना ही रहे
        assertFalse(StoryModels.textEntries(groups).any { it.supportsVoice })
    }

    @Test fun wired() {
        fun src(n: String) = listOf(java.io.File("src/main/java/com/dk/assistant/$n"), java.io.File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()
        val w = src("StoryWriter.kt")
        assertTrue(w.contains("stopped = true; StoryAi.cancelNow(); job?.cancel()"))
        assertTrue(w.contains("StoryModels.stillThere(it, groups)"))
        assertTrue(src("StoryWriterActivity.kt").contains("sub.setOnClickListener { pickModel() }"))
    }
}
