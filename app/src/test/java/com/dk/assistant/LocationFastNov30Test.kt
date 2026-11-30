package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 30 नवंबर 2026 (मालिक का log): "मैं कहाँ हूँ" का जवाब 38-44 सेकंड - अब नेटवर्क हिस्सा ~10 s में, Maps नाकाम = कुछ देर नहीं */
class LocationFastNov30Test {
    private fun src(rel: String) = listOf(File("src/main/java/com/dk/assistant/$rel"), File("app/src/main/java/com/dk/assistant/$rel"))
        .first { it.exists() }.readText()

    @Test fun budget_and_cooldown() {
        assertTrue(NearbyPlaces.WHERE_NET_MS <= 10_000 && NearbyPlaces.OVERPASS_BUDGET_MS <= NearbyPlaces.WHERE_NET_MS)
        assertTrue(NearbyPlaces.OVERPASS_CALL_S * 1000 <= NearbyPlaces.OVERPASS_BUDGET_MS)
        assertEquals(10_000L, NearbyPlaces.leftMs(1000, 1000))
        assertEquals(3_000L, NearbyPlaces.leftMs(1000, 8000))
        assertEquals(0L, NearbyPlaces.leftMs(1000, 60_000))
        assertFalse(NearbyPlaces.mapsSkip(0, 5000))
        assertTrue(NearbyPlaces.mapsSkip(1000, 1000 + 60_000))
        assertFalse(NearbyPlaces.mapsSkip(1000, 1000 + NearbyPlaces.MAPS_COOLDOWN_MS + 1))
        assertFalse(NearbyPlaces.MAPS_MODELS.contains("gemini-2.5-flash"))     // log: 404
    }

    @Test fun mirrors_race_and_cancel() {
        val li = src("LocalInfo.kt")
        assertTrue(li.contains("callAwait(slow,") && li.contains("win.complete(out)") && li.contains("cancelChildren()"))
        assertTrue(li.contains("call.cancel()"))
        assertTrue(li.contains(".within(") && li.contains("NearbyPlaces.leftMs(t0"))
        assertTrue(li.contains("NearbyPlaces.mapsSkip(mapsFailAt"))
        assertFalse(li.contains("for (url in NearbyPlaces.OVERPASS_ALL)"))      // एक-एक करके नहीं
    }
}
