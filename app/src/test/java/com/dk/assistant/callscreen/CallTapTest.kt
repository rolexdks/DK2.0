package com.dk.assistant.callscreen

import com.dk.assistant.callscreen.CallTapCore.Ready
import com.dk.assistant.callscreen.CallTapCore.SecureShz
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 20 दिसंबर 2026 (मालिक: "DK उठाकर चुप, 20 सेकंड में कट; आवाज़ सीधे कॉलर तक; 'बात कराओ' = रिंगटोन फिर") */
class CallTapTest {
    private fun src(n: String) = listOf(File("src/main/java/com/dk/assistant/$n"), File("app/src/main/java/com/dk/assistant/$n")).first { it.exists() }.readText()

    @Test fun ready_order() {
        assertEquals(Ready.OLD_ANDROID, CallTapCore.ready(32, SecureShz.READY, true, true))
        assertEquals(Ready.NO_SHIZUKU, CallTapCore.ready(34, SecureShz.NOT_INSTALLED, true, true))
        assertEquals(Ready.SHIZUKU_OFF, CallTapCore.ready(34, SecureShz.NOT_RUNNING, true, true))
        assertEquals(Ready.NO_PERMISSION, CallTapCore.ready(34, SecureShz.NO_PERMISSION, true, true))
        assertEquals(Ready.NOT_CHECKED, CallTapCore.ready(34, SecureShz.READY, null, true))
        assertEquals(Ready.HW_NO, CallTapCore.ready(34, SecureShz.READY, false, true))
        assertEquals(Ready.NO_EAR, CallTapCore.ready(34, SecureShz.READY, true, false))
        assertEquals(Ready.READY, CallTapCore.ready(33, SecureShz.READY, true, true))
        for (r in Ready.values()) assertTrue(CallTapCore.hint(r).isNotBlank())
    }

    @Test fun probe_parse() {
        assertEquals(true, CallTapCore.parseProbe("SDK=34\nMODE=0\nCAN=true\n"))
        assertEquals(false, CallTapCore.parseProbe("CAN=false"))
        assertNull(CallTapCore.parseProbe("CAN=unknown"))
        assertNull(CallTapCore.parseProbe(""))
    }

    @Test fun command_runsHelperFromApk() {
        val c = CallTapCore.command("/data/app/x/base.apk", "tap")
        assertTrue(c.startsWith("CLASSPATH='/data/app/x/base.apk' app_process /system/bin "))
        assertTrue(c.endsWith("com.dk.assistant.callscreen.CallTapMain tap"))
    }

    private fun wav(rate: Int, ch: Int, samples: ShortArray): ByteArray {
        val data = ByteArray(samples.size * 2).also { b -> samples.forEachIndexed { i, s -> b[i * 2] = (s.toInt() and 0xff).toByte(); b[i * 2 + 1] = (s.toInt() shr 8).toByte() } }
        val h = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + data.size).put("WAVE".toByteArray()).put("fmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(ch.toShort()).putInt(rate).putInt(rate * ch * 2).putShort((ch * 2).toShort()).putShort(16)
            .put("data".toByteArray()).putInt(data.size)
        return h.array() + data
    }

    @Test fun wav_toCallPcm() {
        val w = wav(24_000, 1, ShortArray(2400) { 1000 })
        val (p, r) = CallTapCore.wavPcm(w)
        assertEquals(24_000, r); assertEquals(4800, p.size)
        assertEquals(4800, CallTapCore.toCall(w).size)
        // 48 kHz stereo -> 24 kHz mono, लंबाई आधी (एक चैनल) और फिर आधी (rate)
        val st = wav(48_000, 2, ShortArray(4800 * 2) { 500 })
        assertEquals(4800, CallTapCore.toCall(st).size)
        // बिना header = वैसा ही
        assertEquals(100, CallTapCore.toCall(ByteArray(100)).size)
        assertEquals(100L, CallTapCore.playMs(4800))
    }

    @Test fun resample_keepsLevel() {
        val pcm = ByteArray(1600 * 2).also { b -> for (i in 0 until 1600) { b[i * 2] = (0x10).toByte(); b[i * 2 + 1] = 0x27 } }   // 10000
        val o = CallTapCore.resample(pcm, 16_000, 24_000)
        assertEquals(2400 * 2, o.size)
        val v = (o[100].toInt() and 0xff) or (o[101].toInt() shl 8)
        assertEquals(10000, v)
        assertEquals(0.30517578f, CallTapCore.floats(pcm)[0], 0.0001f)
    }

    @Test fun parts_shortAndCached() {
        val g = CallScreenCore.greeting("राहुल")
        val p = CallTapCore.parts(g)
        assertEquals(2, p.size)
        assertTrue(p.all { it.length <= CallTapCore.CACHE_LEN })
        assertEquals(g, p.joinToString(" "))
    }

    @Test fun wantsOwner_transfer() {
        assertTrue(CallScreenCore.wantsOwner("हाँ, बात कराओ"))
        assertTrue(CallScreenCore.wantsOwner("मुझे राहुल सर से बात करनी है"))
        assertTrue(CallScreenCore.wantsOwner("please connect me"))
        assertFalse("स्पैम = नहीं", CallScreenCore.wantsOwner("सर से बात करनी है, लोन के बारे में"))
        assertFalse(CallScreenCore.wantsOwner("मैं बाद में कॉल करूँगा"))
        assertTrue(CallScreenCore.ownerNoPickLine("राहुल").contains("राहुल सर"))
    }

    @Test fun flow_wiring() {
        val scr = src("DKAccessibilityCallScreen.kt")
        // सच में बात न कर सके तो उठाना ही नहीं (पहले: उठाकर चुप और 20 सेकंड में कट)
        assertTrue(scr.contains("if (!CallTap.canScreen(this))"))
        assertTrue(scr.contains("screenCallDirect(why)"))
        val d = src("DKAccessibilityCallDirect.kt")
        assertFalse("सीधे रास्ते में DK फ़ोन के स्पीकर पर नहीं बोलता", d.contains("speaker.speak("))
        assertFalse("स्पीकर चालू नहीं", d.contains("setSpeaker(true)"))
        assertTrue("उठाने के बाद कॉल स्क्रीन हटे", d.contains("GLOBAL_ACTION_HOME"))
        assertTrue("जोड़ते समय रिंगटोन", d.contains("CallHandover.startRing("))
        assertTrue("रास्ता न खुले = कॉल मालिक को", d.contains("giveToOwner(null, false)"))
        val main = src("callscreen/CallTapMain.kt")
        assertTrue(main.contains("VOICE_DOWNLINK"))
        assertTrue(main.contains("USAGE_CALL_ASSISTANT"))
        assertTrue(main.contains("MODE_CALL_REDIRECT"))
        assertTrue(main.contains("setCallRedirectionMode"))
        assertTrue(src("SettingsCallScreen.kt").contains("कॉल व कॉन्टैक्ट की इजाज़त दें"))
        val pro = listOf(File("proguard-rules.pro"), File("app/proguard-rules.pro")).first { it.exists() }.readText()
        assertTrue(pro.contains("com.dk.assistant.callscreen.CallTapMain"))
    }
}
