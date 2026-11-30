package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 30 नवंबर 2026 (मालिक का log): Play Store इंस्टॉल छूटना, बोलते ही ऐप का काम रद्द, एक ही जगह-जवाब दोबारा */
class LiveGoalKeepNov30Test {
    private fun src(rel: String) = listOf(File("src/main/java/com/dk/assistant/$rel"), File("app/src/main/java/com/dk/assistant/$rel"))
        .first { it.exists() }.readText()

    @Test fun install_words_from_user_when_gemini_drops_them() {
        val u = "प्ले स्टोर पे जाके इंस्टाग्राम इंस्टॉल कर दो"
        assertEquals(u, SiteWork.liveGoal("Play Store open karo", u))
        assertEquals(u, SiteWork.liveGoal("Instagram APK इंस्टॉल कर दो", u))
        // Gemini की बात में पहले से इंस्टॉल = वही
        assertEquals("play store se instagram install karo", SiteWork.liveGoal("play store se instagram install karo", u))
        // आपने इंस्टॉल नहीं कहा / APK कहा = Gemini वाली
        assertEquals("Play Store open karo", SiteWork.liveGoal("Play Store open karo", "प्ले स्टोर खोलो"))
        assertEquals("Play Store open karo", SiteWork.liveGoal("Play Store open karo", ""))
        assertEquals("VN APK डाउनलोड करो", SiteWork.liveGoal("VN APK डाउनलोड करो", "VN का APK डाउनलोड करके इंस्टॉल कर दो"))
        assertTrue(src("GeminiLiveQueue.kt").contains("SiteWork.liveGoal(given, turnUser"))
        assertTrue(SiteWork.hint(u)!!.contains("इंस्टॉल करें"))
    }

    @Test fun app_work_survives_gemini_cancel() {
        assertTrue(LiveKeep.keep("phone_task") && LiveKeep.keep("whatsapp_task") && LiveKeep.keep("story_task"))
        assertFalse(LiveKeep.keep("local_info") || LiveKeep.keep("web_search"))
        assertTrue(src("GeminiLiveServer.kt").contains("LiveKeep.keep(n)"))
        assertTrue(src("GeminiLiveTools.kt").contains("serverCancelled.remove(id)"))
    }

    @Test fun one_location_check_at_a_time() {
        assertTrue(NearbyPlaces.joinWhere(true, 1000, 5000))
        assertFalse(NearbyPlaces.joinWhere(false, 1000, 5000))
        assertFalse(NearbyPlaces.joinWhere(true, 1000, 1000 + NearbyPlaces.WHERE_JOIN_MS))
        assertTrue(NearbyPlaces.SHARPEN_MS <= 5_000)
        assertTrue(src("GeminiLiveTools.kt").contains("LocalInfo.whereOnce(svc)"))
        val t = NearbyPlaces.toolText(NearbyPlaces.Addr("द्वारका", "नाशिक", "", ""), emptyList(), null)
        assertTrue(t.contains("Answer HIS exact question") && !t.contains("सर, आप अभी"))
    }
}
