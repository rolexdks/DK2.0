package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream

/** 30 नवंबर 2026 (मालिक): लंबा टेक्स्ट = चैट में पूरा नहीं, डॉक / फ़ाइल; YouTube = पात्र-वार पूरा टेक्स्ट */
class LongTextDocNov30Test {
    private fun file(rel: String) = listOf(File("src/main/$rel"), File("app/src/main/$rel")).first { it.exists() }
    private fun src(rel: String) = file("java/com/dk/assistant/$rel").readText()
    private fun long(n: Int) = (1..n).joinToString(" ") { "शब्द$it" }

    @Test fun long_detect_preview_chunks() {
        assertEquals(1500, LongText.LIMIT_WORDS)
        assertFalse(LongText.isLong(long(1400)))
        assertTrue(LongText.isLong(long(1600)))
        assertFalse(LongText.isLong("a ".repeat(2000)))          // छोटे अक्षर = लंबा नहीं (length सीमा)
        val p = LongText.preview(long(1600))
        assertTrue(p.length <= LongText.PREVIEW_CHARS + 2 && p.endsWith("…"))
        val t = long(3000)
        val cs = LongText.chunks(t, 500)
        assertTrue(cs.size > 5 && cs.all { it.length <= 500 })
        assertEquals(t.split(" ").size, cs.joinToString(" ").split(Regex("\\s+")).size)   // एक भी शब्द नहीं छूटा
        assertTrue(LongText.SAY.contains("डॉक या फ़ाइल"))
    }

    @Test fun title_name_choice_format_error() {
        assertEquals("राम कथा (DK)", LongText.title("वीडियो का पूरा टेक्स्ट: राम कथा (DK)\nhttps://x\n\nपाठ"))
        assertEquals("a b c 2026-11-30.pdf", LongText.fileName("a/b:c?", "2026-11-30", LongText.Format.PDF))
        assertEquals("DK 2026-11-30.txt", LongText.fileName("  ", "2026-11-30", LongText.Format.TXT))
        assertEquals(LongText.Choice.DOC, LongText.choiceFrom("इसे डॉक में दो"))
        assertEquals(LongText.Choice.FILE, LongText.choiceFrom("PDF फ़ाइल बना दो"))
        assertEquals(LongText.Choice.BOTH, LongText.choiceFrom("डॉक और फ़ाइल दोनों"))
        assertNull(LongText.choiceFrom("इस वीडियो का पूरा टेक्स्ट दो"))
        assertEquals(LongText.Format.PDF, LongText.formatFrom("पीडीएफ में दो"))
        assertEquals(LongText.Format.DOCX, LongText.formatFrom("word file"))
        assertEquals(LongText.Format.TXT, LongText.formatFrom("txt में"))
        assertNull(LongText.formatFrom("फ़ाइल में"))
        assertTrue(LongText.errorText("ENOSPC (No space left on device)").startsWith("फ़ोन में जगह कम है"))
        assertTrue(LongText.errorText("x", security = true).contains("सुरक्षित"))
    }

    @Test fun docx_embeds_devanagari_font() {
        val font = ByteArray(100) { it.toByte() }
        val ob = LongDocx.obfuscate(font)
        assertFalse(ob.contentEquals(font))
        assertTrue(LongDocx.obfuscate(ob).contentEquals(font))                 // XOR = वापस वही
        assertTrue(ob.copyOfRange(32, 100).contentEquals(font.copyOfRange(32, 100)))
        val zip = LongDocx.build("शीर्षक", "राम: नमस्ते\nश्याम: <ठीक> & हाँ", font)
        val names = HashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(zip)).use { z ->
            var e = z.nextEntry
            while (e != null) { names[e.name] = z.readBytes().toString(Charsets.UTF_8); e = z.nextEntry }
        }
        assertTrue(names.containsKey("word/fonts/font1.odttf"))
        assertTrue(names["word/fontTable.xml"]!!.contains("Noto Sans Devanagari") && names["word/fontTable.xml"]!!.contains("embedRegular"))
        assertTrue(names["word/settings.xml"]!!.contains("embedTrueTypeFonts"))
        val doc = names["word/document.xml"]!!
        assertTrue(doc.contains("नमस्ते") && doc.contains("&lt;ठीक&gt; &amp; हाँ") && !doc.contains("Calibri"))
        assertTrue(file("res/font/noto_sans_devanagari.ttf").length() > 100_000)
    }

    @Test fun yt_speaker_rules_and_modes() {
        val link = "https://youtu.be/dQw4w9WgXcQ"
        assertEquals(YtBrief.Mode.TEXT, YtBrief.request(link, 1000, YtBrief.Mode.TEXT)!!.mode)       // सिर्फ़ लिंक = पूरा टेक्स्ट
        assertEquals(YtBrief.Mode.SUMMARY, YtBrief.request("$link समरी दो", 1000, YtBrief.Mode.TEXT)!!.mode)
        assertEquals(YtBrief.Mode.TEXT, YtBrief.linkMode("text")); assertEquals(YtBrief.Mode.SUMMARY, YtBrief.linkMode("summary"))
        val p = YtBrief.prompt(YtBrief.Req("dQw4w9WgXcQ", YtBrief.Mode.TEXT))
        for (k in listOf("पात्र 1", "सूत्रधार", "[अस्पष्ट]", "NEVER invent", "बोलने वाले", "Do NOT summarise")) assertTrue(k, p.contains(k))
        val only = YtBrief.request("$link सिर्फ़ राम की बातें दो", 2000, YtBrief.Mode.SUMMARY)!!
        assertEquals(YtBrief.Mode.TEXT, only.mode); assertTrue(only.note.contains("\"राम\""))
        assertTrue(YtBrief.note("सिर्फ़ संवाद, नाम के बिना").contains("Do NOT write speaker names"))
        assertTrue(YtBrief.note("इसे मराठी में अनुवाद करो").contains("Marathi"))
        val mid = YtBrief.request("अब इसका अंग्रेज़ी में अनुवाद करो", 3000)!!            // बीच बातचीत = पिछला वीडियो
        assertEquals("dQw4w9WgXcQ", mid.id); assertTrue(mid.note.contains("English"))
        YtBrief.forget()
        assertTrue(YtBrief.labelPrompt(YtBrief.Req("x", YtBrief.Mode.TEXT), "[00:00] नमस्ते").contains("CAPTIONS"))
        assertTrue(YtBrief.spoken(YtBrief.Req("x", YtBrief.Mode.TEXT), "T", long(1600), 1).contains("डॉक या फ़ाइल"))
    }

    @Test fun yt_blocked_reason() {
        assertTrue(YtBrief.blockReason("""{"playabilityStatus":{"status":"LOGIN_REQUIRED","reason":"This video is private"}}""")!!.contains("प्राइवेट"))
        assertTrue(YtBrief.blockReason("""{"playabilityStatus":{"status":"LOGIN_REQUIRED","reason":"Sign in to confirm your age"}}""")!!.contains("उम्र"))
        assertTrue(YtBrief.blockReason("""{"playabilityStatus":{"status":"ERROR","reason":"Video unavailable"}}""")!!.contains("मौजूद नहीं"))
        assertNull(YtBrief.blockReason("""{"playabilityStatus":{"status":"OK"}}"""))
        assertNull(YtBrief.blockReason("bad"))
    }

    @Test fun wired_everywhere() {
        assertTrue(file("AndroidManifest.xml").readText().contains(".LongTextActivity"))
        assertEquals(2, Regex("append\\(LongText.RULE\\)").findAll(src("BrainManager.kt")).count())
        assertTrue(LongText.RULE.contains("डॉक") || LongText.RULE.contains("doc"))
        for (f in listOf("ChatActivity.kt", "ComputerActivity.kt", "dkai/DkaiScreen.kt")) assertTrue(f, src(f).contains("LongTextCard.build"))
        assertTrue(src("ChatActivity.kt").contains("LongTextCard.autoAct"))
        assertTrue(src("AgentRunner.kt").contains("YtBrief.blockedFor(r.id)") && src("AgentRunner.kt").contains("YtBrief.speakers("))
        val a = src("LongTextActivity.kt")
        assertTrue(a.contains("पूरा कॉपी करो") && a.contains("MediaStore") || src("LongTextFile.kt").contains("MediaStore"))
    }
}
