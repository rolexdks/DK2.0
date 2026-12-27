package com.dk.assistant

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.dk.assistant.dkai.HomeAvatars
import com.dk.assistant.dkai.LegacyHomeArt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 24 नवंबर 2026 (मालिक: "ORB और कैरेक्टर धुंधले - हाई क्वालिटी बनाओ, इंटरनेट से डाउनलोड हो, APK में न रहे").
 * असली वजह: drawable-nodpi वाले आर्टवर्क कोलाज से कटे 90-190px के टुकड़े थे. अब हर एक की 2048px HQ तस्वीर
 * repo के `avatars/` में (APK के बाहर) - फ़ोन पर डाउनलोड होकर वही दिखती है.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class HqArtNov24Test {
    private fun repo(p: String): File = listOf(File("../$p"), File(p)).first { it.exists() }

    /** WebP ("VP8 " lossy) फ़्रेम हेडर से चौड़ाई / ऊँचाई */
    private fun webpSize(f: File): Pair<Int, Int> {
        val b = f.inputStream().use { it.readNBytes(30) }
        assertEquals("VP8 ", String(b, 12, 4, Charsets.US_ASCII))
        fun s(o: Int) = ((b[o].toInt() and 255) or ((b[o + 1].toInt() and 255) shl 8)) and 0x3FFF
        return s(26) to s(28)
    }

    @After fun clean() {
        val c = RuntimeEnvironment.getApplication()
        HomeAvatars.dir(c).listFiles()?.forEach { it.delete() }
    }

    /**
     * 27 दिसंबर 2026 (मालिक: "होम के सभी पुराने कैरेक्टर और उनकी तस्वीरें पूरी तरह हटाओ"): पुराने 11 की HQ WebP repo से हटीं;
     * HQ वाला कोड (इंटरनेट वाले अवतार के लिए) उनकी परिभाषा ([LegacyHomeArt]) और नकली HQ से जाँचा. नए 10 = APK के अंदर, कोई HQ नहीं.
     */
    @Test fun everyArtworkHasHqFileOnline_notInApk() {
        for (a in LegacyHomeArt.ALL) {
            val n = HomeAvatars.hqName(a)
            assertEquals(a.id + "_hq.webp", n)                                              // 30 नवंबर: PNG -> WebP
            assertTrue(HomeAvatars.safeFile(n))
            assertFalse(n, File(repo("avatars"), n!!).exists())                               // 27 दिसंबर: पुरानी तस्वीर हटी
            assertFalse(a.id, File(repo("avatars"), a.id + HomeAvatars.HQ_LEGACY_SUFFIX).exists())
            assertNotNull(a.hqSubject); assertEquals(4, a.hqSubject!!.size)
            assertTrue(a.id, a.id in HomeAvatars.REMOVED)
        }
        for (a in HomeAvatars.BUNDLED) assertNull(a.id, HomeAvatars.hqName(a))             // नए: कोई डाउनलोड नहीं
        // HQ APK में नहीं (res में कोई _hq नहीं)
        val res = repo("app/src/main/res")
        assertTrue(res.walk().none { it.name.contains("_hq") })
        assertTrue(HomeAvatars.HQ_MAX_BYTES > HomeAvatars.MAX_BYTES)
    }

    @Test fun alreadyDownloadedPngStillUsed_noRedownload() {
        val c = RuntimeEnvironment.getApplication()
        val a = LegacyHomeArt.byId("dk_art_sleepy")
        assertFalse(HomeAvatars.hqReady(c, a))
        // पुराने वर्ज़न ने PNG डाउनलोड की थी (नकली 2048px HQ फ़ोन के फ़ोल्डर में)
        LegacyHomeArt.writeHq(a.id, File(HomeAvatars.dir(c), a.id + HomeAvatars.HQ_LEGACY_SUFFIX), webp = false)
        assertTrue(HomeAvatars.hqReady(c, a))
        assertTrue(HomeAvatars.hqFile(c, a)!!.name.endsWith(".png"))
        assertEquals(2048, HomeAvatars.bitmap(c, HomeAvatars.withHq(c, a), 2400)!!.width)
        // नई WebP आ जाए तो वही
        LegacyHomeArt.writeHq(a.id, File(HomeAvatars.dir(c), HomeAvatars.hqName(a)!!))
        assertTrue(HomeAvatars.hqFile(c, a)!!.name.endsWith(".webp"))
        assertEquals(2048, HomeAvatars.bitmap(c, HomeAvatars.withHq(c, a), 2400)!!.width)
    }

    @Test fun downloadAcceptsPngAndWebp_notHtml() {
        assertTrue(HomeAvatars.safeFile("x_hq.webp")); assertTrue(HomeAvatars.safeFile("x.png"))
        assertFalse(HomeAvatars.safeFile("../x.webp")); assertFalse(HomeAvatars.safeFile("x.gif"))
        val f = File.createTempFile("hq_test", ".webp").apply { deleteOnExit() }
        LegacyHomeArt.writeHq("dk_art_hearts", f)
        val webp = f.inputStream().use { it.readNBytes(12) }
        assertTrue(HomeAvatars.isImage(webp)); assertFalse(HomeAvatars.isPng(webp))
        assertFalse(HomeAvatars.isImage("<html><body>404</body>".toByteArray()))
        assertFalse(HomeAvatars.isWebp("RIFF".toByteArray()))
    }

    @Test fun hqLookUsesItsOwnFraming() {
        val bf = LegacyHomeArt.byId("orb_art_butterfly")
        val l = HomeAvatars.hqLook(bf)
        assertEquals(bf.hqSubject, l.subject)
        assertEquals(0.56f, l.badgeY)
        assertEquals(HomeAvatars.BADGE_Y, bf.badgeY)                                  // पुरानी छोटी तस्वीर = पुरानी जगह
        val net = HomeAvatars.Avatar("boy1", "लड़का", "boy", "boy1.png")
        assertNull(HomeAvatars.hqName(net))
        assertEquals(net, HomeAvatars.hqLook(net))
    }

    @Test fun downloadedHqIsShownSharp_smallUntilThen() {
        val c = RuntimeEnvironment.getApplication()
        // नया डिफ़ॉल्ट कैरेक्टर: APK के अंदर - कभी खाली नहीं, HQ का इंतज़ार नहीं
        val d = HomeAvatars.BUNDLED.first { it.id == HomeAvatars.DEFAULT_ID }
        assertNotNull(HomeAvatars.bitmap(c, d, 800))
        assertFalse(HomeAvatars.hqReady(c, d))
        val a = LegacyHomeArt.byId("orb_art_dk_wave")
        assertFalse(HomeAvatars.hqReady(c, a))
        assertEquals(a.subject, HomeAvatars.withHq(c, a).subject)                         // तब तक पुरानी
        // डाउनलोड हुई (यहाँ: नकली HQ फ़ोन के फ़ोल्डर में)
        LegacyHomeArt.writeHq(a.id, HomeAvatars.hqFile(c, a)!!)
        assertTrue(HomeAvatars.hqReady(c, a))
        val shown = HomeAvatars.withHq(c, a)
        assertEquals(a.hqSubject, shown.subject)
        val big = HomeAvatars.bitmap(c, shown, 2400)!!
        assertEquals(2048, big.width)                                                     // असली पिक्सल, खींचा नहीं
        val small = HomeAvatars.bitmap(c, shown, 900)!!
        assertTrue(small.width in 900..2048)                                              // ज़रूरत भर (memory बचे)
        val th = HomeAvatars.thumb(c, shown)!!
        assertTrue(th.width in HomeAvatars.THUMB_PX..(HomeAvatars.THUMB_PX * 2))
    }

    @Test fun brokenHqIsDroppedAndOldShown() {
        val c = RuntimeEnvironment.getApplication()
        val a = LegacyHomeArt.byId("dk_art_cat_ears")
        HomeAvatars.hqFile(c, a)!!.writeBytes(ByteArray(500) { 7 })
        HomeAvatars.bitmap(c, a, 800)
        assertFalse(HomeAvatars.hqReady(c, a))                                            // टूटी हटी - फिर डाउनलोड होगी
        assertNotNull(HomeAvatars.bitmap(c, HomeAvatars.BUNDLED.first(), 800))            // होम पर नया कैरेक्टर कभी खाली नहीं
    }

    @Test fun wiredOnHomeAndSettings() {
        val home = repo("app/src/main/java/com/dk/assistant/dkai/DkaiScreen.kt").readText()
        assertTrue(home.contains("HomeAvatars.fetchHq(c, av)"))
        assertTrue(home.contains("centerAvatar.badgeY = av?.badgeY"))
        val set = repo("app/src/main/java/com/dk/assistant/SettingsLook.kt").readText()
        // 27 दिसंबर 2026: होम कैरेक्टर की जाली में सिर्फ़ नए 10 (APK के अंदर) - कोई HQ डाउनलोड नहीं
        assertFalse(set.contains("H.fetchHq(this, a)"))
        assertTrue(set.contains("H.thumb(this@homeCharacterGrid, it)"))
    }
}
