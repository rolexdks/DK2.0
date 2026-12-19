package com.dk.assistant.autoreply

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 19 दिसंबर 2026 (मालिक): "ऑटो रिप्लाई कभी-कभी रुक जाता है - Live चालू हो या न हो, जवाब जाता रहे" */
class AutoReplyReliableDec19Test {
    private fun src(p: String): String {
        val f = listOf("src/main/java/com/dk/assistant/$p", "app/src/main/java/com/dk/assistant/$p").map { File(it) }.first { it.exists() }
        return f.readText()
    }

    @Test fun chatModeWithoutLive_doesNotBlockAutoReply() {
        assertFalse(AutoReplyCore.otherBusy(sessionOn = false, chatModeOn = true, live = false))
        assertTrue(AutoReplyCore.otherBusy(sessionOn = false, chatModeOn = true, live = true))
        assertTrue(AutoReplyCore.otherBusy(sessionOn = true, chatModeOn = false, live = false))
        assertFalse(AutoReplyCore.otherBusy(sessionOn = false, chatModeOn = false, live = true))
        assertTrue(src("agent/android/WaAutoChat.kt").contains("if (canReply && DKState.live) { onChat("))
    }

    @Test fun aiFailure_isNotNoReply() {
        assertTrue(AutoReplyCore.aiFailed(null) && AutoReplyCore.aiFailed("  "))
        assertFalse(AutoReplyCore.aiFailed(AutoReplyCore.NO_REPLY))
        assertTrue(AutoReplyCore.AI_TRIES >= 2)
    }

    @Test fun fallbackText_sameLanguage_onceInAWhile() {
        assertTrue(AutoReplyCore.fallbackText(SmartReply.Lang.HINDI_DEVANAGARI).contains("देखता हूँ"))
        assertTrue(AutoReplyCore.fallbackText(SmartReply.Lang.ROMAN_HINDI).contains("dekhta hoon"))
        assertTrue(AutoReplyCore.fallbackText(SmartReply.Lang.ENGLISH).contains("get back"))
        SmartReply.Lang.values().forEach { l ->
            val t = AutoReplyCore.fallbackText(l)
            assertFalse(t.contains("busy", true) || AutoReplyCore.unsafe(t))
            assertEquals(t, AutoReplyCore.clean(t))
        }
        assertTrue(AutoReplyCore.fallbackOk(0L, 1_000L))
        assertFalse(AutoReplyCore.fallbackOk(1_000L, 1_000L + 60_000L))
        assertTrue(AutoReplyCore.fallbackOk(1_000L, 1_000L + AutoReplyCore.FALLBACK_GAP_MS))
    }

    @Test fun sendRetry_withNewestNotification() {
        assertTrue(AutoReplyCore.retrySend("पुराना", 1) && AutoReplyCore.retrySend("पुराना", AutoReplyCore.SEND_TRIES - 1))
        assertFalse(AutoReplyCore.retrySend("पुराना", AutoReplyCore.SEND_TRIES))
        assertFalse(AutoReplyCore.retrySend(null, 1))
        val a = src("autoreply/AutoReply.kt")
        assertTrue(a.contains("DKNotifListener.replyKeyFor(pkg, AutoReplyCore.chatName(snap.title))"))
        assertTrue(a.contains("AutoReplyCore.AI_TRIES") && a.contains("AutoReplyCore.fallbackText("))
        assertTrue(a.contains("PARTIAL_WAKE_LOCK") && a.contains("awake(c) { lock(k).withLock {"))
        assertTrue(a.contains("WaAutoChat.sessionActive(), WaAutoChat.chatActive(), com.dk.assistant.DKState.live"))
        assertTrue(src("DKNotifListener.kt").contains("fun replyKeyFor(pkg: String, chat: String): String?"))
        assertTrue(src("SettingsAutoReply.kt").contains("AutoReply.lastStatus(this)"))
    }

    @Test fun liveChatNotCutAt20() {
        assertTrue(AutoReplyCore.MAX_PER_HOUR >= 60)
    }
}
