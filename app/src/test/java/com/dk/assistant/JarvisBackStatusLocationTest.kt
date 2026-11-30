package com.dk.assistant

import com.dk.assistant.agent.core.Box
import com.dk.assistant.agent.core.DriverResult
import com.dk.assistant.agent.core.ScreenDriver
import com.dk.assistant.agent.core.ScreenObservation
import com.dk.assistant.agent.core.SeeTap
import com.dk.assistant.agent.core.UiElement
import com.dk.assistant.agent.social.Platform
import com.dk.assistant.agent.social.SharedItem
import com.dk.assistant.agent.social.SocialPlanner
import com.dk.assistant.agent.social.SocialRequestParser
import com.dk.assistant.agent.social.SocialTaskRunner
import com.dk.assistant.agent.social.TaskStatus
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 30 नवंबर 2026: जार्विस -> डीके वापस (बोलकर, "डीके हाज़िर है बॉस"), WhatsApp स्टेटस का आख़िरी Send, "ठीक कहाँ हूँ" (मीटर में) */
class JarvisBackStatusLocationTest {
    private fun src(p: String) = listOf(File("src/main/java/com/dk/assistant/$p"), File("app/src/main/java/com/dk/assistant/$p")).first { it.exists() }.readText()

    // ---------- जार्विस <-> डीके
    @Test fun backToDk_byVoice() {
        assertEquals(false, JarvisMode.parse("जार्विस डीके में स्विच हो जाओ"))
        assertEquals(false, JarvisMode.parse("डीके में स्विच हो जाओ"))
        assertEquals(false, JarvisMode.parse("डीके को बुलाओ"))
        assertEquals(false, JarvisMode.parse("फीमेल कैरेक्टर में स्विच करो"))
        assertEquals(true, JarvisMode.parse("जार्विस को बुलाओ"))
    }

    @Test fun greetings_eachVoice() {
        assertEquals(JarvisMode.DK_GREETING, JarvisMode.quick(false).ack)
        assertTrue(JarvisMode.DK_GREETING.contains("डीके हाज़िर है बॉस"))
        assertEquals("जार्विस हाज़िर है सर। बताइए क्या करना है?", JarvisMode.quick(true).ack)
    }

    @Test fun greet_onceAfterSwitch_thenStale() {
        JarvisMode.armGreet(false, 1_000)
        val n = JarvisMode.takeGreet(2_000)
        assertNotNull(n); assertTrue(n!!.contains(JarvisMode.DK_GREETING))
        assertNull(JarvisMode.takeGreet(3_000))                       // सिर्फ़ एक बार
        JarvisMode.armGreet(true, 10_000)
        assertNull(JarvisMode.takeGreet(10_000 + JarvisMode.GREET_MS + 1))  // पुराना = नहीं
    }

    @Test fun greet_wiredIn() {
        assertTrue(src("GeminiLiveTurn.kt").contains("JarvisMode.takeGreet"))
        assertTrue(src("DKAccessibilityService.kt").contains("JarvisMode.armGreet"))
        assertTrue(JarvisMode.switchedNote(false).contains("Do NOT speak"))
    }

    // ---------- WhatsApp स्टेटस का आख़िरी Send
    private fun el(id: Int, text: String = "", desc: String = "", vid: String = "", b: Box) =
        UiElement(id, text, desc, vid, "View", true, false, false, true, b)

    /** click() कुछ नहीं करता (WhatsApp का custom बटन), उँगली वाला tap ही चलता है */
    private class DeafDriver(val pkg: String, val screens: Map<String, List<UiElement>>, var current: String) : ScreenDriver {
        val next = mutableMapOf<Pair<String, Int>, String>()
        var clicks = 0; var taps = 0; private var id = 0L
        override suspend fun capture() = ScreenObservation(++id, pkg, screens[current] ?: emptyList())
        override suspend fun click(obs: ScreenObservation, e: UiElement): DriverResult { clicks++; return DriverResult.OK }
        override suspend fun tapAt(x: Int, y: Int): DriverResult {
            taps++
            val e = (screens[current] ?: emptyList()).firstOrNull { x in it.bounds.left..it.bounds.right && y in it.bounds.top..it.bounds.bottom } ?: return DriverResult.FAILED
            next[current to e.id]?.let { current = it }; return DriverResult.OK
        }
        override suspend fun setText(obs: ScreenObservation, e: UiElement, text: String) = DriverResult.OK
        override suspend fun scroll(down: Boolean) = DriverResult.OK
        override suspend fun back() = DriverResult.OK
        override suspend fun pause(ms: Long) {}
    }

    private fun statusTask() = SocialPlanner.plan("s1",
        (SocialRequestParser.parse(JSONObject("""{"platform":"whatsapp","action":"post_story"}""")) as SocialRequestParser.Parsed.Ok).r,
        SharedItem("content://dk/shared_media/a.jpg", "image/jpeg", 1), null)

    private fun go(d: ScreenDriver, seek: (suspend (String) -> Pair<Int, Int>?)? = null) = runBlocking {
        lateinit var r: SocialTaskRunner
        r = SocialTaskRunner(d, { true }, { rep -> if (rep.status == TaskStatus.WAITING_CONFIRMATION) r.control(SocialTaskRunner.Control.CONFIRM) },
            confirmWaitMs = 5_000, settleMs = 0, seek = seek)
        r.run(statusTask())
    }

    @Test fun status_sendTap_ignored_thenFingerTap_posts() {
        val wa = Platform.WHATSAPP.pkg
        val d = DeafDriver(wa, mapOf(
            "send" to listOf(el(0, "Add a caption…", b = Box(0, 2000, 800, 2100)), el(1, desc = "Send", vid = "$wa:id/send", b = Box(880, 2150, 1060, 2300))),
            "done" to listOf(el(0, "My status", b = Box(0, 300, 1000, 400)), el(1, "Sending…", b = Box(0, 420, 1000, 500))),
        ), "send")
        d.next["send" to 1] = "done"
        val rep = go(d)
        assertTrue(rep.status == TaskStatus.COMPLETED || rep.status == TaskStatus.SUBMITTED_UNVERIFIED)
        assertEquals("done", d.current)
        assertTrue(d.taps >= 1)
    }

    @Test fun status_sendWithoutName_foundByLooseId() {
        val wa = Platform.WHATSAPP.pkg
        val d = DeafDriver(wa, mapOf(
            "send" to listOf(el(0, "Add a caption…", b = Box(0, 2000, 800, 2100)), el(1, vid = "$wa:id/fab", b = Box(880, 2150, 1060, 2300))),
            "done" to listOf(el(0, "My status", b = Box(0, 300, 1000, 400))),
        ), "send")
        d.next["send" to 1] = "done"
        go(d)
        assertEquals("done", d.current)
    }

    @Test fun status_noNameNoId_seenOnScreen() {
        val wa = Platform.WHATSAPP.pkg
        val d = DeafDriver(wa, mapOf(
            "send" to listOf(el(0, "Add a caption…", b = Box(0, 2000, 800, 2100)), el(1, b = Box(880, 2150, 1060, 2300))),
            "done" to listOf(el(0, "My status", b = Box(0, 300, 1000, 400))),
        ), "send")
        d.next["send" to 1] = "done"
        var asked = ""
        go(d) { what -> asked = what; 970 to 2220 }
        assertTrue(asked.contains("SEND"))
        assertEquals("done", d.current)
    }

    @Test fun status_noSendAnywhere_noBlindTap() {
        val wa = Platform.WHATSAPP.pkg
        val d = DeafDriver(wa, mapOf("send" to listOf(el(0, "Add a caption…", b = Box(0, 2000, 800, 2100)))), "send")
        val rep = go(d) { null }
        assertEquals(0, d.taps)
        assertFalse(rep.status == TaskStatus.COMPLETED)
    }

    @Test fun seeTap_parse_andEveryStepInApps() {
        assertEquals(540 to 1200, SeeTap.parse("""```json {"found":true,"x":500,"y":500} ```""", 1080, 2400))
        assertEquals(108 to 1200, SeeTap.parse("""{"found":true,"point":[500,100]}""", 1080, 2400))
        assertNull(SeeTap.parse("""{"found":false}""", 1080, 2400))
        assertNull(SeeTap.parse("नहीं दिखा", 1080, 2400))
        assertNull(SeeTap.parse("""{"found":true,"x":1500,"y":20}""", 1080, 2400))
        assertTrue(SeeTap.prompt("the Send button", "Send").contains("Never guess"))
        assertTrue(SeeTap.shotNow(false, 30, "com.whatsapp", "com.dk.assistant"))
        assertFalse(SeeTap.shotNow(false, 30, "com.dk.assistant", "com.dk.assistant"))
        assertTrue(SeeTap.shotNow(false, 2, "com.dk.assistant", "com.dk.assistant"))
        assertTrue(src("agent/android/SocialAgent.kt").contains("ScreenSeek.find"))
        assertTrue(src("AgentRunner.kt").contains("SeeTap.shotNow"))
    }

    // ---------- "मैं ठीक कहाँ हूँ" - 40 m के अंदर, मीटर + दिशा
    @Test fun here_closeThings_inMeters() {
        val lat = 19.997000; val lon = 73.789000
        val j = """{"elements":[
          {"type":"node","lat":19.997100,"lon":73.789000,"tags":{"name":"Sai Medical","shop":"chemist"}},
          {"type":"way","center":{"lat":19.997000,"lon":73.789250},"tags":{"name":"Shree Apartment","building":"apartments"}},
          {"type":"way","center":{"lat":19.997010,"lon":73.789010},"tags":{"name":"College Road","highway":"primary"}},
          {"type":"node","lat":19.997020,"lon":73.789000,"tags":{"name":"Chai Point","amenity":"cafe"}}
        ]}"""
        val h = NearbyPlaces.parseHere(j, lat, lon)
        assertEquals(listOf("Chai Point", "Sai Medical", "Shree Apartment"), h.map { it.name })   // सड़क नहीं, पास से दूर
        assertEquals("उत्तर", h[1].dir)
        assertEquals("पूर्व", h[2].dir)
        assertTrue(h[1].distM in 9..13)
        assertEquals("करीब 10 मीटर", NearbyPlaces.meters(11))
        assertTrue(NearbyPlaces.meters(2).contains("ठीक यहीं"))
        assertEquals("करीब 1.5 किलोमीटर", NearbyPlaces.meters(1500))
        assertTrue(NearbyPlaces.hereQuery(lat, lon).contains("around:40,"))
        val t = NearbyPlaces.hereText(h, lat, lon)
        assertTrue(t.contains("Sai Medical") && t.contains("करीब 10 मीटर") && t.contains("19.997000"))
        assertEquals("", NearbyPlaces.hereText(emptyList()))
        assertTrue(src("LocalInfo.kt").contains("hereList("))
    }
}
