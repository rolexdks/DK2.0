package com.dk.assistant.dkkb

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 18 दिसंबर 2026 (मालिक: "टाइप करते समय वाइब्रेशन नहीं हो पाता - कारण देखो, ठीक करो").
 * जड़: बिना usage वाला, 50% पर ~16ms/155 का कमज़ोर झटका - Android 13+ बैटरी सेवर / touch-vibration बंद पर चुपचाप छूट जाता था.
 */
class DkKb2HapticsFixDec18Test {
    private val src get() = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        .resolve("com/dk/assistant/dkkb/DkHaptics.kt").readText()

    @Test fun usesHardwareFeedbackUsage() {
        assertTrue("USAGE_HARDWARE_FEEDBACK (बैटरी सेवर में भी चले)", src.contains("USAGE_HARDWARE_FEEDBACK"))
    }

    @Test fun usesPhoneOwnClickWhenAvailable() {
        assertTrue(src.contains("PRIMITIVE_CLICK") && src.contains("areAllPrimitivesSupported"))
    }

    @Test fun failuresAreLoggedNotSilent() {
        assertTrue(src.contains("DKLog"))
    }

    @Test fun weakestSettingIsStillFelt() {
        assertTrue("10% पर तीव्रता ${DkHaptics.amplitudeFor(0.1f)}", DkHaptics.amplitudeFor(0.1f) >= 100)
        assertTrue(DkHaptics.primitiveScale(0.1f) >= 0.3f && DkHaptics.primitiveScale(1f) == 1f)
        assertTrue(DkHaptics.durationFor(0.1f, false) >= 15L)
    }
}
