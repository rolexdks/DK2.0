package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 30 नवंबर 2026: JARVIS में "डीके में स्विच करो" पक्का, वेबसाइट से APK (डाउनलोड पक्का + इंस्टॉल), YouTube लिंक की समरी / स्क्रिप्ट */
class ApkYtJarvisNov30Test {
    private fun src(p: String) = listOf(File("src/main/java/com/dk/assistant/$p"), File("app/src/main/java/com/dk/assistant/$p")).first { it.exists() }.readText()

    // ---------- JARVIS -> DK (Live में भी)
    @Test fun jarvisToDk_switchFor() {
        for (s in listOf("डीके में स्विच करो", "जार्विस डीके में स्विच हो जाओ", "फीमेल करेक्टर में स्विच करो", "फीमेल कैरेक्टर में स्विच करो", "डीके को बुलाओ", "DK मोड ऑन करो", "जार्विस बंद करो"))
            assertEquals(s, false, JarvisMode.switchFor(s, true))
        assertNull(JarvisMode.switchFor("डीके में स्विच करो", false))        // पहले से DK = कुछ नहीं
        assertEquals(true, JarvisMode.switchFor("जार्विस को बुलाओ", false))
        assertNull(JarvisMode.switchFor("टच मोड ऑन करो", true))
        assertNull(JarvisMode.switchFor("आज मौसम कैसा है", true))
    }

    @Test fun switchOnce_noDouble() {
        assertTrue(JarvisMode.switchOnce(false, 100_000))
        assertFalse(JarvisMode.switchOnce(false, 101_000))
        assertTrue(JarvisMode.switchOnce(true, 101_500))
        assertTrue(JarvisMode.switchOnce(false, 200_000))
    }

    @Test fun jarvisPrompt_callsTool_notJustSaysDone() {
        val b = JarvisMode.block("राहुल")
        assertTrue(b.contains("call phone_task with exactly \"DK मोड ऑन करो\""))
        assertFalse(b.contains("it is handled by the phone - just confirm"))
        assertEquals(false, JarvisMode.parse("DK मोड ऑन करो"))
        assertTrue(src("GeminiLiveCaption.kt").contains("JarvisMode.switchFor(t, JarvisMode.on(svc))"))
        assertTrue(src("GeminiLiveTools.kt").contains("?: personaSwitchTool(name)"))
    }

    // ---------- APK वेबसाइट से
    @Test fun apk_kinds_andSteps() {
        val k = SiteWork.kinds("chrome खोलो और vlc का apk डाउनलोड करो")
        assertTrue(SiteWork.Kind.APK in k)
        assertFalse(SiteWork.Kind.INSTALL in k)                 // प्ले स्टोर वाला रास्ता नहीं
        assertFalse(SiteWork.apkInstall("vlc का apk डाउनलोड करो"))
        assertTrue(SiteWork.apkInstall("vlc का एपीके डाउनलोड करके इंस्टॉल कर दो"))
        val h = SiteWork.hint("क्रोम में vlc का एपीके डाउनलोड करके इंस्टॉल कर दो")!!
        assertTrue(h.contains("OFFICIAL") && h.contains("download_status") && h.contains("open_download") && h.contains("Allow from this source"))
        assertFalse(SiteWork.hint("vlc का apk डाउनलोड करो")!!.contains("open_download\\\",\\\"name"))
        assertEquals(300_000L, SiteWork.waitMs("vlc का apk डाउनलोड करो"))
        assertTrue(SiteWork.kinds("प्ले स्टोर से whatsapp डाउनलोड करो").contains(SiteWork.Kind.INSTALL))
        assertTrue(src("BrainManager.kt").contains("{\"type\":\"download_status\""))
        assertTrue(src("DKAccessibilityService.kt").contains("\"download_status\" -> ApkDownload.status"))
    }

    @Test fun apk_downloadState() {
        val run = ApkDownload.Item("com.android.chrome", "vlc-3.6.apk", "Downloading…", 40, 100, false)
        val done = ApkDownload.Item("com.android.chrome", "vlc-3.6.apk", "Download complete", 0, 0, false)
        val fail = ApkDownload.Item("com.android.chrome", "vlc-3.6.apk", "Download failed", 0, 0, false)
        assertEquals(ApkDownload.S.RUNNING, ApkDownload.state(run))
        assertEquals(ApkDownload.S.DONE, ApkDownload.state(done))
        assertEquals(ApkDownload.S.FAILED, ApkDownload.state(fail))
        assertNull(ApkDownload.state(ApkDownload.Item("com.whatsapp", "Ravi", "hello", 0, 0, false)))
        val other = ApkDownload.Item("com.android.chrome", "report.pdf", "Download complete", 0, 0, false)
        val s = ApkDownload.pick(listOf(other, run, ApkDownload.Item("com.whatsapp", "Ravi", "downloaded", 0, 0, false)), "VLC")!!
        assertEquals("vlc-3.6.apk", s.item.title); assertEquals(40, s.pct)
        assertTrue(ApkDownload.result(s, true, 30_000).startsWith("DOWNLOADING 40%"))
        assertTrue(ApkDownload.result(ApkDownload.pick(listOf(done), "vlc"), true, 5_000).contains("डाउनलोड हो गया"))
        assertTrue(ApkDownload.result(null, true, 20_000).startsWith("NO_DOWNLOAD_SEEN"))
        assertTrue(ApkDownload.result(null, false, 0).startsWith("CANNOT_SEE_DOWNLOADS"))
    }

    // ---------- YouTube लिंक
    @Test fun yt_linkKinds() {
        assertEquals("dQw4w9WgXcQ", YtBrief.videoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=10s"))
        assertEquals("dQw4w9WgXcQ", YtBrief.videoId("https://youtu.be/dQw4w9WgXcQ?si=abc"))
        assertEquals("abcdefghijk", YtBrief.videoId("https://youtube.com/shorts/abcdefghijk"))
        assertEquals("abcdefghijk", YtBrief.videoId("https://m.youtube.com/watch?feature=share&v=abcdefghijk"))
        assertNull(YtBrief.videoId("https://example.com/watch?v=abcdefghijk"))
    }

    @Test fun yt_request() {
        YtBrief.forget()
        assertEquals(YtBrief.Mode.SUMMARY, YtBrief.request("https://youtu.be/dQw4w9WgXcQ", 1_000)!!.mode)       // सिर्फ़ लिंक = समरी
        assertEquals(YtBrief.Mode.SCRIPT, YtBrief.request("इसकी पूरी स्क्रिप्ट दो https://youtu.be/dQw4w9WgXcQ", 1_000)!!.mode)
        assertNull(YtBrief.request("ये गाना चलाओ https://youtu.be/dQw4w9WgXcQ", 1_000))                         // चलाना = पुराना काम
        val f = YtBrief.request("अब इस वीडियो में जो बोला गया वो पूरा हिंदी में लिख के दो", 60_000)
        assertNotNull(f); assertEquals("dQw4w9WgXcQ", f!!.id); assertEquals(YtBrief.Mode.SCRIPT, f.mode)
        assertEquals(YtBrief.Mode.SUMMARY, YtBrief.request("इसका समरी बताओ", 60_000)!!.mode)
        assertNull(YtBrief.request("इस वीडियो की समरी", 1_000 + YtBrief.REMEMBER_MS + 1))                       // पुराना लिंक नहीं
        YtBrief.forget()
        assertNull(YtBrief.request("कहानी की स्क्रिप्ट लिखो", 1_000))
        assertTrue(src("AgentRunner.kt").contains("YtBrief.request(command)"))
    }

    @Test fun yt_bodyAndParse() {
        val r = YtBrief.Req("dQw4w9WgXcQ", YtBrief.Mode.SCRIPT)
        val b = YtBrief.body(r, YtBrief.prompt(r), 60_000)
        assertTrue(b.contains("\"file_uri\":\"https:\\/\\/www.youtube.com\\/watch?v=dQw4w9WgXcQ\"") || b.contains("\"file_uri\":\"https://www.youtube.com/watch?v=dQw4w9WgXcQ\""))
        assertTrue(YtBrief.prompt(r).contains("Do NOT summarise"))
        assertTrue(YtBrief.prompt(YtBrief.Req("x", YtBrief.Mode.SUMMARY)).contains("मुख्य बातें"))
        val o = YtBrief.parse("""{"candidates":[{"content":{"parts":[{"text":"सोच","thought":true},{"text":"## शुरुआत\n* [00:00] नमस्ते **दोस्तों**"}]},"finishReason":"MAX_TOKENS"}]}""")!!
        assertTrue(o.cut); assertEquals("शुरुआत\n• [00:00] नमस्ते दोस्तों", o.text)
        assertNull(YtBrief.parse("""{"candidates":[]}"""))
        assertTrue(YtBrief.cannot("CANNOT_WATCH"))
        assertTrue(YtBrief.spoken(r, "Song", "x", 3).contains("3 हिस्सों"))
    }
}
