package com.dk.assistant.agentic

import com.dk.assistant.ChatGreet
import com.dk.assistant.DkPersona
import com.dk.assistant.LivePersonaSwitch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1 जनवरी 2027 (issues #795, #793, #787 - "बातचीत बीच में कटी"):
 * - एजेंटिक मोड ऑन/बंद = [DkPersona.effective] PRO बनता था -> Live की कुंजी बदली -> "DK का स्वभाव बदला" पर चलती बातचीत टूटी.
 *   अब कुंजी मालिक के चुने स्वभाव से; एजेंटिक ऑन/बंद पर कुंजी वही = connection नहीं टूटता.
 * - Live चलते आइकन से DK खोला (एजेंटिक काम दूसरे ऐप में था) = नई चैट नहीं ("चैट बदली" पर कटना बंद).
 */
class AgenticLiveNoDropJan01Test {
    private fun src(p: String): String {
        val roots = listOf("src/main/java/com/dk/assistant/", "app/src/main/java/com/dk/assistant/")
        return roots.map { File(it + p) }.first { it.exists() }.readText()
    }

    @Test fun agenticToggleKeepsLiveKey() {
        for (chosen in DkPersona.P.values()) {
            // एजेंटिक ऑन पर बोलने का अंदाज़ PRO (पुराना नियम बरकरार) ...
            assertEquals(DkPersona.P.PRO, DkPersona.workPick(true, chosen))
            // ... पर Live की कुंजी वाला स्वभाव एजेंटिक से नहीं बदलता
            val key = DkPersona.keyPersona(false, chosen)
            assertEquals(chosen, key)
            val k = DkPersona.keyOf(key.id, "बॉस", "falsefalse", false, "")
            assertFalse("एजेंटिक ऑन/बंद पर नया connection नहीं", LivePersonaSwitch.due(k, k, false, false, true))
        }
        assertEquals(DkPersona.P.GIRLFRIEND, DkPersona.keyPersona(true, DkPersona.P.FRIENDLY))
        // मालिक ने खुद स्वभाव बदला = पहले जैसा तुरंत नया connection
        val a = DkPersona.keyOf(DkPersona.P.FRIENDLY.id, "बॉस", "falsefalse", false, "")
        val b = DkPersona.keyOf(DkPersona.P.NATKHAT.id, "बॉस", "falsefalse", false, "")
        assertTrue(LivePersonaSwitch.due(a, b, false, false, true))
    }

    @Test fun liveKeyIgnoresAgenticOverride() {
        val p = src("DkPersona.kt")
        val body = p.substringAfter("fun liveKey(c: Context)").substringBefore("fun keyPersona")
        assertFalse("कुंजी effective() से नहीं (उसमें एजेंटिक PRO)", body.contains("effective(c)"))
        assertTrue(body.contains("AssistantPersona.chosen(c)"))
        assertFalse(src("agentic/AgenticMode.kt").contains("VoiceEngines.liveChanged()"))
    }

    @Test fun noFreshChatWhileLiveRuns() {
        assertTrue(ChatGreet.freshOnLaunch(false, true, true, false, true, false, liveOn = false))
        assertFalse("Live चल रहा = बातचीत जारी, नई चैट नहीं", ChatGreet.freshOnLaunch(false, true, true, false, true, false, liveOn = true))
        assertTrue(src("dkai/ChatFresh.kt").contains("busy, DKState.live)"))
    }
}
