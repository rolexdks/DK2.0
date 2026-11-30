package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 30 नवंबर 2026 (मालिक): YouTube लिंक - "समरी दो" = समरी, "इसका पूरा टेक्स्ट निकालकर दो" = पूरे वीडियो का टेक्स्ट */
class YtFullTextNov30Test {
    private val link = "https://youtu.be/dQw4w9WgXcQ"
    private fun src(rel: String) = listOf(File("src/main/java/com/dk/assistant/$rel"), File("app/src/main/java/com/dk/assistant/$rel"))
        .first { it.exists() }.readText()

    @Test fun full_text_with_link() {
        for (say in listOf("$link इसका पूरा टेक्स्ट निकालकर दो", "$link पूरे वीडियो का टेक्स्ट दो", "$link full text do",
                "$link इसका transcript दो", "$link सबटाइटल निकालो", "$link पूरा लिखकर दो")) {
            assertEquals(say, YtBrief.Mode.TEXT, YtBrief.request(say, 1000)!!.mode)
        }
    }

    @Test fun summary_still_summary() {
        YtBrief.forget()
        assertEquals(YtBrief.Mode.SUMMARY, YtBrief.request(link, 1000)!!.mode)                       // सिर्फ़ लिंक
        assertEquals(YtBrief.Mode.SUMMARY, YtBrief.request("$link इसका समरी दो", 1000)!!.mode)
        assertEquals(YtBrief.Mode.SUMMARY, YtBrief.request("$link समरी टेक्स्ट में दो", 1000)!!.mode) // "टेक्स्ट" अकेला + समरी = समरी
        assertEquals(YtBrief.Mode.SCRIPT, YtBrief.request("$link इसकी स्क्रिप्ट दो", 1000)!!.mode)    // पुराना वैसा ही
        assertEquals(YtBrief.Mode.SCRIPT, YtBrief.request("$link पूरा टेक्स्ट हिंदी में दो", 1000)!!.mode)
        assertNull(YtBrief.request("$link चलाओ", 1000))
    }

    @Test fun later_message_without_link() {
        YtBrief.forget()
        YtBrief.request(link, 1000)
        val r = YtBrief.request("अब इसका पूरा टेक्स्ट निकालकर दो", 2000)
        assertNotNull(r)
        assertEquals(YtBrief.Mode.TEXT, r!!.mode)
        assertEquals("dQw4w9WgXcQ", r.id)
        assertEquals(YtBrief.Mode.SUMMARY, YtBrief.request("इस वीडियो का समरी दो", 3000)!!.mode)
        YtBrief.forget()
        assertNull(YtBrief.request("इसका पूरा टेक्स्ट दो", 4000))
    }

    @Test fun prompts() {
        val r = YtBrief.Req("dQw4w9WgXcQ", YtBrief.Mode.TEXT)
        val p = YtBrief.prompt(r)
        assertTrue(p.contains("FULL TRANSCRIPT") && p.contains("ORIGINAL spoken language") && p.contains("CANNOT_WATCH"))
        assertTrue(YtBrief.more(r, "abc").contains("transcript"))
        assertTrue(YtBrief.header(r, "T", "C").startsWith("वीडियो का पूरा टेक्स्ट: T (C)"))
        assertTrue(YtBrief.spoken(r, "T", "x", 2).contains("पूरा टेक्स्ट") && YtBrief.spoken(r, "T", "x", 2).contains("2 हिस्सों"))
    }

    @Test fun captions_parse_json3_and_xml() {
        val player = """{"captions":{"playerCaptionsTracklistRenderer":{"captionTracks":[
            {"baseUrl":"https://www.youtube.com/api/timedtext?v=x&lang=en&kind=asr&fmt=srv3","languageCode":"en","kind":"asr"},
            {"baseUrl":"https://www.youtube.com/api/timedtext?v=x&lang=hi","languageCode":"hi"},
            {"baseUrl":"https://www.youtube.com/api/timedtext?v=x&lang=en","languageCode":"en"}]}}}"""
        val ts = YtBrief.tracks(player)
        assertEquals(3, ts.size)
        assertEquals("hi", YtBrief.pick(ts, english = false)!!.lang)
        val en = YtBrief.pick(ts, english = true)!!
        assertEquals("en", en.lang); assertTrue(!en.auto)
        assertEquals("https://www.youtube.com/api/timedtext?v=x&lang=en&kind=asr&fmt=json3", YtBrief.json3Url(ts[0].url))
        assertTrue(YtBrief.tracks("{}").isEmpty() && YtBrief.tracks("bad").isEmpty())

        val j3 = """{"events":[{"tStartMs":0,"segs":[{"utf8":"नमस्ते "},{"utf8":"दोस्तों"}]},{"tStartMs":5000,"segs":[{"utf8":"\n"}]},
            {"tStartMs":12000,"segs":[{"utf8":"आज बात करेंगे"}]},{"tStartMs":41000,"segs":[{"utf8":"अगली बात"}]}]}"""
        val t = YtBrief.captionText(j3)
        assertEquals("[00:00] नमस्ते दोस्तों आज बात करेंगे\n\n[00:41] अगली बात", t)
        val xml = """<?xml version="1.0"?><transcript><text start="0.5" dur="2">Hello &amp;#39;world&amp;#39;</text><text start="3725" dur="1">bye</text></transcript>"""
        assertEquals("[00:00] Hello 'world'\n\n[1:02:05] bye", YtBrief.captionText(xml))
        assertEquals("", YtBrief.captionText(""))
        assertTrue(YtBrief.playerBody("abc").contains("\"clientName\":\"ANDROID\""))
    }

    @Test fun wired_in_chat() {
        val a = src("AgentRunner.kt")
        assertTrue(a.contains("r.mode == YtBrief.Mode.TEXT") && a.contains("YtBrief.captions(r)"))
        val c = src("ChatActivity.kt")
        assertTrue(c.contains("YtBrief.request(t)?.let { ytChat(it)"))
    }
}
