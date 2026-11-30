package com.dk.assistant

import com.dk.assistant.agent.social.SocialRequestParser
import com.dk.assistant.agent.social.SocialRequest
import com.dk.assistant.agent.social.StoryAsk
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 30 नवंबर 2026 (मालिक): (1) DK जुड़ा न हो तो सूचना फ़ोन की ऑफ़लाइन आवाज़ में, (2) "सब काम रोको" = island तुरंत साफ़,
 * (3) Play Store से ऐप इंस्टॉल, (4) WhatsApp स्टेटस, (5) ब्राउज़र में लिंक, (6) एग्ज़ैक्ट लोकेशन + Google Maps, (7) धीमे काम पर पहले "एक मिनट".
 */
class OfflineNoticeStopAllNov30Test {
    private fun src(rel: String) = listOf(File("src/main/java/com/dk/assistant/$rel"), File("app/src/main/java/com/dk/assistant/$rel"))
        .first { it.exists() }.readText()
    private val wake = listOf("dk", "डीके")
    private fun req(j: String): SocialRequest = (SocialRequestParser.parse(JSONObject(j)) as SocialRequestParser.Parsed.Ok).r

    // ---------- (1) ऑफ़लाइन सूचना ----------
    @Test fun notice_uses_phone_voice_not_gemini() {
        val s = src("DKAccessibilityHear.kt")
        assertTrue(s.contains(".noticeSay(msg: String)"))
        assertTrue(s.contains("PhoneVoice.say(applicationContext"))
    }

    // ---------- (2) सब काम रोको ----------
    @Test fun stop_hides_old_tasks_and_shows_stop_card() {
        val at = 10_000L
        val old = IslandCore.Task("a", "k", "DK", "खोज", "चल रहा", "", 1, at - 5000, 0, active = true)
        val fresh = IslandCore.Task("b", "k", "DK", "नया", "चल रहा", "", 1, at + 1000, 0, active = true)
        val v = StopAll.visible(listOf(old), at, at + 500)
        assertTrue(v.none { it.id == "a" })
        assertTrue(v.any { it.key == StopAll.KEY })
        val v2 = StopAll.visible(listOf(old, fresh), at, at + 2000)
        assertEquals(listOf("b"), v2.map { it.id })
        // खिड़की ख़त्म = पहले जैसा
        assertEquals(listOf(old), StopAll.visible(listOf(old), at, at + StopAll.SHOW_MS + 10))
        assertTrue(StopAll.hideModeOnly(at, at + 100))
        assertFalse(StopAll.hideModeOnly(0, at))
    }

    @Test fun stop_really_cancels_live_tools() {
        assertTrue(src("StopAll.kt").contains("stopAllWork(keep)"))
        val t = src("GeminiLiveTools.kt")
        assertTrue(t.contains("fun GeminiLive.stopAllWork(") && t.contains("StopAll.CANCELLED_NOTE"))
        assertTrue(src("DKIsland.kt").contains("StopAll.visible("))
        assertTrue(src("WorkAwake.kt").contains("fun clear()"))
    }

    // ---------- (3) Play Store ----------
    @Test fun install_opens_play_store_search() {
        for ((say, name) in listOf(
            "प्ले स्टोर पे जाके इंस्टाग्राम इंस्टॉल कर दो" to "instagram",
            "play store open karke instagram install kar do" to "instagram",
            "प्ले स्टोर में ludo king सर्च करके इंस्टॉल कर दो" to "ludo king",
            "प्ले स्टोर खोलो और फ्री फायर डाउनलोड करो" to "free fire",
            "whatsapp business app install karo" to "whatsapp business",
        )) {
            assertEquals(say, name, SiteWork.installName(say))
            val sp = LocalRouter.split(say, wake)
            val a = sp.local?.action
            assertNotNull(say, a)
            assertEquals("open_url", a!!.optString("type"))
            assertTrue(a.optString("url").startsWith("market://search?q="))
            assertTrue(a.optString("url").endsWith("&c=apps"))
            assertEquals(say, sp.rest)          // एजेंट उसी स्क्रीन से Install दबाए
        }
        assertEquals("market://search?q=ludo+king&c=apps", SiteWork.playInstall("प्ले स्टोर में ludo king इंस्टॉल करो")!!.action.optString("url"))
    }

    @Test fun install_not_for_uninstall_question_or_plain_open() {
        assertNull(SiteWork.installName("इंस्टाग्राम अनइंस्टॉल कर दो"))
        assertNull(SiteWork.installName("मेरे फोन में इंस्टाग्राम इंस्टॉल है क्या"))
        assertNull(SiteWork.playInstall("प्ले स्टोर खोलो"))
        assertEquals("open_app", LocalRouter.split("प्ले स्टोर खोलो", wake).local?.action?.optString("type"))
        assertTrue(SiteWork.hint("प्ले स्टोर से इंस्टाग्राम इंस्टॉल करो")!!.contains("already open"))
        assertTrue(src("AppLauncher.kt").contains("setPackage(\"com.android.vending\")"))
    }

    // ---------- (4) WhatsApp स्टेटस ----------
    @Test fun status_done_needs_real_send() {
        val social = src("agent/social/Social.kt")
        assertTrue(social.contains("val WA_STATUS_SENT"))
        val sent = Regex("val WA_STATUS_SENT = listOf\\(([^)]*)\\)").find(social)!!.groupValues[1]
        assertFalse(sent.contains("my status"))
        assertFalse(sent.contains("मेरा स्टेटस"))
        val plan = src("agent/social/SocialPlanner.kt")
        assertTrue(plan.contains("PlanStep.AdvanceUntil(S.WA_MY_STATUS, S.WA_CAPTION"))
        assertTrue(plan.contains("PlanStep.Final(S.WA_SEND, S.WA_STATUS_SENT"))
        assertFalse(plan.contains("PlanStep.Tap(S.WA_MY_STATUS"))
    }

    @Test fun story_gallery_without_specialist() {
        assertTrue(StoryAsk.galleryOk(req("""{"platform":"whatsapp","action":"post_story","media":"latest_gallery"}""")))
        assertTrue(StoryAsk.galleryOk(req("""{"platform":"whatsapp","action":"post_story","media_query":"sunset"}""")))
        assertFalse(StoryAsk.galleryOk(req("""{"platform":"whatsapp","action":"post_story","media_query":"sunset","song":"auto"}""")))
        assertFalse(StoryAsk.galleryOk(req("""{"platform":"instagram","action":"post_photo","media":"latest_gallery"}""")))
        val a = src("agent/android/SocialAgent.kt")
        assertTrue(a.contains("!storyPick)") && a.contains("(smartOn || storyPick)"))
    }

    // ---------- (5) ब्राउज़र ----------
    @Test fun browser_opens_exact_link() {
        val a = LocalRouter.split("ब्राउज़र में इस लिंक को खोलो https://example.com/abc", wake).local!!.action
        assertEquals("browser_search", a.optString("type"))
        assertEquals("https://example.com/abc", a.optString("query"))
        assertEquals("youtube.com", LocalRouter.split("क्रोम में youtube.com लिंक खोलो", wake).local!!.action.optString("query"))
        assertEquals("https://x.in/a?b=1", LocalRouter.linkIn("यह https://x.in/a?b=1 खोलो"))
    }

    // ---------- (6) लोकेशन ----------
    @Test fun location_mirrors_and_google_maps() {
        assertTrue(NearbyPlaces.OVERPASS_ALL.size >= 2 && NearbyPlaces.OVERPASS_ALL.first() == NearbyPlaces.OVERPASS)
        val b = JSONObject(NearbyPlaces.mapsBody(19.9975, 73.7898, 8))
        assertTrue(b.getJSONArray("tools").getJSONObject(0).has("googleMaps"))
        assertEquals(19.9975, b.getJSONObject("toolConfig").getJSONObject("retrievalConfig").getJSONObject("latLng").getDouble("latitude"), 1e-6)
        val reply = """{"candidates":[{"content":{"parts":[{"text":"Green Nursery - 5 m east\nHP Petrol Pump - 12 m north"}]}}]}"""
        val r = NearbyPlaces.mapsReply(reply)
        assertTrue(r.contains("Green Nursery") && r.contains("HP Petrol Pump"))
        assertEquals("", NearbyPlaces.mapsReply("not json"))
        assertEquals("", NearbyPlaces.mapsText(""))
        val t = NearbyPlaces.toolText(NearbyPlaces.Addr("MG Road", "", "Nashik", ""), emptyList(), null, maps = NearbyPlaces.mapsText(r))
        assertTrue(t.contains("GOOGLE MAPS") && t.contains("Green Nursery"))
        assertFalse(t.contains("none found"))
        val li = src("LocalInfo.kt")
        assertTrue(li.contains("mapsAround(c, l.latitude, l.longitude, acc)") && li.contains("NearbyPlaces.OVERPASS_ALL"))
    }

    // ---------- (7) पहले "एक मिनट" ----------
    @Test fun slow_tool_says_wait_first() {
        assertTrue(SlowAck.wants("local_info") && SlowAck.wants("web_search") && !SlowAck.wants("remember_fact"))
        assertTrue(SlowAck.due(true, false, 0, 1000, 0, 30_000))
        assertFalse(SlowAck.due(false, false, 0, 1000, 0, 30_000))      // काम ख़त्म
        assertFalse(SlowAck.due(true, true, 0, 1000, 0, 30_000))        // आवाज़ बज रही
        assertFalse(SlowAck.due(true, false, 2000, 1000, 0, 30_000))    // मॉडल खुद बोल चुका
        assertFalse(SlowAck.due(true, false, 0, 1000, 25_000, 30_000))  // अभी-अभी बोला था
        assertTrue(src("voice/HeyDk.kt").contains("SlowAck.LINE"))
        val live = LiveSrc.all()
        assertTrue(live.contains("SlowAck.wants(name)") && live.contains("एक मिनट देखती हूँ"))
    }
}
