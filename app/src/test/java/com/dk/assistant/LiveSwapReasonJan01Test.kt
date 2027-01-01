package com.dk.assistant

import com.dk.assistant.voicereport.VoiceReportCore
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1 जनवरी 2027 (issue #782): DK ने खुद connection बदला, पर रिपोर्ट में सिर्फ़ "connection बदला" लिखा आया -
 * थामो-बदलो / पुराना connection / मॉडल / आवाज़ / स्वभाव / चैट वाले रास्ते वजह दर्ज ही नहीं करते थे.
 */
class LiveSwapReasonJan01Test {
    private fun src(p: String): String =
        listOf("src/main/java/com/dk/assistant/$p", "app/src/main/java/com/dk/assistant/$p").map { File(it) }.first { it.exists() }.readText()

    @Test fun selfSwapReasonReachesReport() {
        val r = LiveToolCarry.selfReason(false, "Live मॉडल बदला")
        val why = VoiceReportCore.closeWhy(1000, r, 261_000L)
        assertTrue(why, why.contains("Live मॉडल बदला") && why.contains("Google ने नहीं काटा"))
        assertFalse(why, why.contains("(connection बदला)"))
    }

    @Test fun everySelfSwapRecordsWhy() {
        val live = src("GeminiLive.kt")
        for (w in listOf("आवाज़ इंजन बदला", "Live मॉडल बदला", "Live की आवाज़ बदली", "DK का स्वभाव बदला", "चैट बदली"))
            assertTrue(w, live.contains("selfWhy = \"$w\""))
        assertTrue(live.contains("if (recoverWhy == null) { recoverWhy = w;"))
        val rot = src("GeminiLiveRotate.kt")
        assertTrue(rot.contains("selfWhy = why"))
        assertTrue(rot.contains("rotFallbacks++; selfWhy = null"))
    }
}
