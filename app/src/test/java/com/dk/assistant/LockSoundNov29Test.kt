package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 29 नवंबर 2026 (मालिक): "फ़ोन लॉक होगा और अनलॉक होगा तो एक साउंड आना चाहिए - लॉक और अनलॉक के लिए अलग-अलग साउंड,
 * वॉइस कमांड से लॉक / अनलॉक हो तो DK बोलता ही है, साथ में साउंड भी".
 */
class LockSoundNov29Test {
    private fun main(n: String) = listOf(File("src/main/$n"), File("app/src/main/$n")).first { it.exists() }
    private fun src(n: String) = main("java/com/dk/assistant/$n").readText()

    @Test fun soundOnlyWhenReallyDone() {
        assertEquals(LockSound.LOCK, LockSound.forLock("ok"))
        assertNull("Android ने लॉक नहीं किया = साउंड नहीं", LockSound.forLock("ERROR"))
        assertEquals(LockSound.UNLOCK, LockSound.forUnlock("phone unlock ho gaya"))
        assertNull("पहले से खुला था = साउंड नहीं", LockSound.forUnlock("screen on hai, phone pehle se unlocked hai"))
        assertNull("PIN नहीं डल पाया = साउंड नहीं", LockSound.forUnlock(PhoneLockVoice.UNLOCK_FAIL + " फ़ोन खुद खोलिए।"))
        assertNull(LockSound.forUnlock(null))
    }

    @Test fun unlockedTextMatchesUnlocker() {
        // PhoneUnlocker / unlockNow का "खुल गया" वाला जवाब बदले तो साउंड चुपचाप बंद न हो जाए
        assertTrue(src("PhoneUnlocker.kt").contains("return \"${LockSound.UNLOCKED}\""))
        assertTrue(src("DKAccessibilityScreen.kt").contains("\"${LockSound.UNLOCKED}\""))
    }

    @Test fun noDoubleSoundFromTwoPaths() {
        assertTrue(LockSound.repeat(LockSound.LOCK, 1_000, LockSound.LOCK, 0))
        assertFalse(LockSound.repeat(LockSound.LOCK, LockSound.GAP_MS + 1, LockSound.LOCK, 0))
        assertFalse("लॉक के तुरंत बाद अनलॉक = दोनों बजें", LockSound.repeat(LockSound.UNLOCK, 100, LockSound.LOCK, 0))
    }

    @Test fun twoDifferentRealSounds() {
        val lock = main("res/raw/dk_lock.wav").readBytes()
        val unlock = main("res/raw/dk_unlock.wav").readBytes()
        for (w in listOf(lock, unlock)) {
            assertEquals("RIFF", String(w, 0, 4)); assertEquals("WAVE", String(w, 8, 4))
            assertTrue("छोटी आवाज़ (1 s से कम) पर खाली नहीं", w.size in 4_000..44_100)
        }
        assertNotEquals("लॉक और अनलॉक की आवाज़ अलग", lock.toList(), unlock.toList())
        assertNotEquals(LockSound.raw(LockSound.LOCK), LockSound.raw(LockSound.UNLOCK))
    }

    @Test fun wiredOnVoiceCommandPath() {
        val s = src("DKAccessibilityService.kt")
        assertTrue(s.contains("global(GLOBAL_ACTION_LOCK_SCREEN).also { LockSound.play(this, LockSound.forLock(it)) }"))
        assertTrue(s.contains("\"unlock\", \"wake\" -> unlock().also { LockSound.play(this, LockSound.forUnlock(it)) }"))
        // DK की आवाज़ वाली धारा पर, बजकर खुद बंद
        val l = src("LockSound.kt")
        assertTrue(l.contains("USAGE_ASSISTANT") && l.contains("release()"))
    }
}
