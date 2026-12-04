package com.dk.assistant

/**
 * 4 दिसंबर 2026 (मालिक: "UI वाला check 50 मिनट में बंद हुआ तो PR merge नहीं हुआ, और "आगे करो" पर बोला कोई काम नहीं"):
 * merge से पहले कौन-से GitHub runs सच में ज़रूरी जाँच हैं.
 *
 * - "UI Preview" = सिर्फ़ screenshot (हाथ से / "स्क्रीनशॉट दो" से चलता है), code की जाँच नहीं -
 *   उसका cancel/timeout merge नहीं रोकता. (unit tests, build, lint, emulator check पहले जैसे ज़रूरी)
 * - एक ही workflow के कई run (दोबारा चलाया) = सिर्फ़ सबसे नया गिना जाए (GitHub नया पहले देता है)
 * Pure Kotlin - JUnit से जाँच.
 */
object MergeGate {
    /** screenshot वाले workflow का name: (ui-preview.yml) */
    const val SHOTS_ONLY = "UI Preview"

    fun shotsOnly(name: String): Boolean = name.trim().startsWith(SHOTS_ONLY, ignoreCase = true)

    /** merge/जाँच में गिने जाने वाले runs: screenshot वाले हटाकर, हर workflow का सबसे नया */
    fun required(runs: List<GitHub.Run>): List<GitHub.Run> =
        runs.filterNot { shotsOnly(it.name) }.distinctBy { it.name.trim().lowercase() }

    /** ज़रूरी run बीच में रुका (cancelled / timed_out) = code की गलती नहीं, दोबारा चलाने लायक */
    fun stopped(r: GitHub.Run): Boolean = r.status == "completed" && r.conclusion in listOf("cancelled", "timed_out", "stale")

    /**
     * "आगे करो" / "continue" आया, पर रुका काम (चौकी) नहीं है - फिर भी इस सत्र में खुला PR है
     * = उसी PR का काम आगे (merge की दोबारा जाँच → रुका check दोबारा → पास = merge). "कोई काम नहीं" नहीं.
     */
    fun continuesPr(isContinue: Boolean, hasCheckpoint: Boolean, openPr: Int?): Boolean =
        isContinue && !hasCheckpoint && openPr != null
}
