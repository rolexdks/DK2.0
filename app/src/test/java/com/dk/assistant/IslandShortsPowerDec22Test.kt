package com.dk.assistant

import com.dk.assistant.ReelRules.App
import com.dk.assistant.ReelRules.Node
import com.dk.assistant.power.PowerTick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 22 दिसंबर 2026 (मालिक): island में 🧠 और गिनती चिपके न हों + island उतना ही खुले; YouTube में सिर्फ़ शॉर्ट्स गिने;
 * बैटरी - स्क्रीन बंद में हर सेकंड वाले टाइमर नहीं; Accessibility बंद में भी notification बोलना.
 */
class IslandShortsPowerDec22Test {
    private fun src(p: String) = listOf(File("src/main/java/com/dk/assistant/$p"), File("app/src/main/java/com/dk/assistant/$p")).first { it.exists() }.readText()

    private val rail = listOf(
        Node("", "", "Like", 0.92f, 0.45f, 0.1f, 0.05f), Node("", "", "Dislike", 0.92f, 0.55f, 0.1f, 0.05f),
        Node("", "", "Comments", 0.92f, 0.67f, 0.1f, 0.05f), Node("", "", "Share", 0.92f, 0.8f, 0.1f, 0.05f),
    )

    @Test fun youtubeLongVideo_withSideButtons_notCounted() {
        val full = listOf(Node("com.google.android.youtube:id/watch_player", "", "", 0.5f, 0.5f, 1f, 1f)) + rail
        assertFalse(ReelRules.reelMode(App.YOUTUBE, full))
        val portrait = listOf(Node("com.google.android.youtube:id/player_view", "", "", 0.5f, 0.15f, 1f, 0.28f)) + rail
        assertFalse(ReelRules.reelMode(App.YOUTUBE, portrait))
    }

    @Test fun youtubeShorts_stillCounted() {
        val shorts = listOf(Node("com.google.android.youtube:id/reel_player_page_container", "", "", 0.5f, 0.5f, 1f, 0.92f)) + rail
        assertTrue(ReelRules.reelMode(App.YOUTUBE, shorts))
        // Shorts, नीचे छोटा mini player - फिर भी शॉर्ट्स
        assertTrue(ReelRules.reelMode(App.YOUTUBE, shorts + Node("com.google.android.youtube:id/watch_player", "", "", 0.2f, 0.9f, 0.3f, 0.07f)))
        // इंस्टाग्राम / फेसबुक पहले जैसे (बटन वाली पहचान चालू)
        assertTrue(ReelRules.reelMode(App.FACEBOOK, rail))
    }

    @Test fun islandReel_compactWithGap() {
        assertEquals(10f, IslandCore.REEL_GAP_DP, 0f)
        val i = src("DKIsland.kt")
        assertTrue(i.contains("if (first.kind == IslandCore.Kind.REEL && sn.reel?.text?.startsWith(ReelRules.BRAIN) == true) return reelSmall(s, sn)"))
        val body = i.substringAfter("private fun reelSmall(").substringBefore("/** बड़ा island")
        assertFalse(body.contains("minimumWidth"))
        assertFalse(body.contains("LinearLayout.LayoutParams(0, "))      // खाली खिंचाव नहीं
        assertTrue(body.contains("marginStart = px(s, IslandCore.REEL_GAP_DP)"))
    }

    @Test fun power_screenOffSlows() {
        assertEquals(900L, PowerTick.next(true, 900L))
        assertEquals(PowerTick.SCREEN_OFF_MS, PowerTick.next(false, 900L))
        assertEquals(20_000L, PowerTick.next(false, 20_000L))
        assertTrue(PowerTick.REEL_IDLE_MS > 1_500L)
    }

    @Test fun power_wired() {
        val r = src("ReelWatch.kt")
        assertTrue(r.contains("com.dk.assistant.power.PowerTick.screenOn(svc)") && r.contains("fun poke()"))
        assertTrue(r.contains("return if (app == null) com.dk.assistant.power.PowerTick.REEL_IDLE_MS else 900L"))
        val i = src("DKIsland.kt")
        assertTrue(i.contains("if (!com.dk.assistant.power.PowerTick.screenOn(s)) { main.postDelayed(ticker, com.dk.assistant.power.PowerTick.SCREEN_OFF_MS); return }"))
        assertTrue(i.contains("Intent.ACTION_SCREEN_ON") && i.contains("unregisterReceiver(screenRx)"))
        assertTrue(src("WorkAwake.kt").contains("PowerTick.next(com.dk.assistant.power.PowerTick.screenOn(svc), 900L)"))
        assertTrue(src("DKAccessibilityService.kt").contains("ReelRules.appOf(event.packageName?.toString()) != null) reelPoke()"))
    }

    @Test fun notifSpeak_worksWithoutAccessibility() {
        val n = src("NotifSpeak.kt")
        assertFalse(n.contains("val svc = DKAccessibilityService.instance ?: return"))
        assertTrue(n.contains("if (svc == null) { offlineFlush(c); return }"))
        assertTrue(n.contains("OfflineVoice.say(app, say)"))
    }
}
