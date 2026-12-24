package com.dk.assistant

import com.dk.assistant.remotelock.RemoteLockRules
import com.dk.assistant.remotelock.RemoteLockRules.Cmd
import com.dk.assistant.remotelock.RemoteLockRules.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 24 दिसंबर 2026 (मालिक): WhatsApp पर "DK LOCK <कोड>" = फ़ोन लॉक, "DK UNLOCK <कोड>" = अनलॉक, अपना अलग कोड */
class RemoteLockDec24Test {
    private fun src(p: String): String =
        listOf("src/main/java/com/dk/assistant/$p", "app/src/main/java/com/dk/assistant/$p").map { File(it) }.first { it.exists() }.readText()

    @Test fun parsesLock() {
        for (m in listOf("DK LOCK 4826", "dk lock 4826", "Dklock4826", "DK-LOCK 4826", "  dk  lock  4826 ", "डीके लॉक 4826", "DK LOCK ४८२६"))
            assertEquals(m, Cmd.Lock("4826"), RemoteLockRules.parse(m))
        assertEquals(Cmd.Lock(""), RemoteLockRules.parse("Dklock"))
        assertEquals(Cmd.Lock(""), RemoteLockRules.parse("DK LOCK"))
    }

    @Test fun parsesUnlock() {
        for (m in listOf("DK UNLOCK 4826", "dk unlock 4826", "DKUNLOCK4826", "डीके अनलॉक 4826"))
            assertEquals(m, Cmd.Unlock("4826"), RemoteLockRules.parse(m))
        assertEquals(Cmd.Unlock(""), RemoteLockRules.parse("dk unlock"))
    }

    @Test fun normalChatIsNotCommand() {
        for (m in listOf("", "hello", "DK lock kaise karte hain bhai", "mera dk lock 1234", "DK LOCK please", "DK LOCK 123456789",
                "DK LOCK 1234 " + "x".repeat(50), "lock"))
            assertEquals(m, Cmd.None, RemoteLockRules.parse(m))
    }

    @Test fun verdicts() {
        assertEquals(Verdict.RUN, RemoteLockRules.verdict(Cmd.Lock("4826"), true, false, false))
        assertEquals(Verdict.WRONG, RemoteLockRules.verdict(Cmd.Lock("1111"), false, false, false))
        assertEquals(Verdict.WRONG, RemoteLockRules.verdict(Cmd.Lock(""), false, false, false))
        assertEquals(Verdict.RUN, RemoteLockRules.verdict(Cmd.Lock(""), false, true, false))        // लॉक बिना कोड चालू
        assertEquals(Verdict.WRONG, RemoteLockRules.verdict(Cmd.Lock("9999"), false, true, false))  // कोड लिखा तो सही हो
        // अनलॉक = कोड हमेशा
        assertEquals(Verdict.WRONG, RemoteLockRules.verdict(Cmd.Unlock(""), false, true, false))
        assertEquals(Verdict.RUN, RemoteLockRules.verdict(Cmd.Unlock("4826"), true, false, false))
        assertEquals(Verdict.IGNORE, RemoteLockRules.verdict(Cmd.Unlock("4826"), true, false, true))
        assertEquals(Verdict.IGNORE, RemoteLockRules.verdict(Cmd.None, true, true, false))
    }

    @Test fun strikesBlockAfterFive() {
        var st = 0 to 0L
        repeat(RemoteLockRules.MAX_WRONG - 1) { st = RemoteLockRules.wrong(st.first, 1000L); assertEquals(0L, st.second) }
        st = RemoteLockRules.wrong(st.first, 1000L)
        assertTrue(RemoteLockRules.blocked(st.second, 2000L))
        assertFalse(RemoteLockRules.blocked(st.second, 1000L + RemoteLockRules.BLOCK_MS + 1))
    }

    @Test fun codeRules() {
        assertTrue(RemoteLockRules.codeOk("4826")); assertTrue(RemoteLockRules.codeOk("48261937"))
        assertFalse(RemoteLockRules.codeOk("482")); assertFalse(RemoteLockRules.codeOk("482619371")); assertFalse(RemoteLockRules.codeOk("48a6"))
        assertFalse(RemoteLockRules.mask("+919876543210").contains("98765"))
    }

    @Test fun wiredIn() {
        val n = src("DKNotifListener.kt")
        assertTrue(n.contains("com.dk.assistant.remotelock.RemoteLock.onWhatsApp("))
        // रक्षक से पहले (रक्षक बंद हो तब भी चले)
        assertTrue(n.indexOf("remotelock.RemoteLock.onWhatsApp(") < n.indexOf("rakshak.Rakshak.onWhatsApp("))
        val r = src("remotelock/RemoteLock.kt")
        assertTrue(r.contains("GLOBAL_ACTION_LOCK_SCREEN")); assertTrue(r.contains("lockNow()"))
        assertTrue(r.contains("RakshakWa.open(svc)")); assertTrue(r.contains("AppLockRules.seal(code, salt)"))
        assertFalse(r.contains("putString(K_CODE"))   // कोड सादा कहीं नहीं
        val s = src("SettingsActivity.kt")
        assertTrue(s.contains("\"remotelock\" -> { title.text = \"DK रिमोट लॉक\"; secRemoteLock() }"))
    }
}
