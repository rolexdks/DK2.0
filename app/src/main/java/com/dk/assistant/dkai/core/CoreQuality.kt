package com.dk.assistant.dkai.core

/**
 * Core की क्वालिटी - फ़ोन के GPU से (सिर्फ़ RAM से नहीं), फिर असली FPS देखकर अपने-आप ऊपर-नीचे ([Governor]).
 * Android import नहीं - JVM test ([CoreQualityTest]).
 */
enum class CoreQuality(val key: String, val label: String, val particles: Int, val ringPoints: Int) {
    // 29 नवंबर 2026 (मालिक: "Core बहुत लैग कर रहा है"): कण पहले से ~3 गुना कम (2.4k/5k/9k/14k थे) - रूप वही, बोझ बहुत कम
    LOW("low", "कम (पुराने फ़ोन)", 1_200, 90),
    MEDIUM("medium", "मध्यम", 2_000, 120),
    HIGH("high", "ऊँची", 3_000, 160),
    ULTRA("ultra", "सबसे ऊँची", 4_000, 200);

    fun down(): CoreQuality = entries[(ordinal - 1).coerceAtLeast(0)]
    fun up(): CoreQuality = entries[(ordinal + 1).coerceAtMost(entries.size - 1)]

    companion object {
        const val AUTO = "auto"
        fun byKey(k: String?): CoreQuality? = entries.firstOrNull { it.key == k }

        /**
         * pure: GPU का नाम (GL_RENDERER) + GLES वर्ज़न -> शुरुआती क्वालिटी. [lowRam] = Android का "कम RAM वाला फ़ोन" -
         * तब एक दर्जा नीचे (सिर्फ़ RAM से तय नहीं होता, बस सावधानी).
         */
        fun detect(renderer: String?, glesMajor: Int, glesMinor: Int, lowRam: Boolean): CoreQuality {
            if (glesMajor < 3) return LOW
            val r = renderer.orEmpty().lowercase()
            fun num(prefix: String): Int? = Regex(Regex.escape(prefix) + "\\s*-?\\s*g?(\\d{2,4})").find(r)?.groupValues?.get(1)?.toIntOrNull()
            val q = when {
                "immortalis" in r || "xclipse" in r -> ULTRA
                "adreno" in r -> num("adreno (tm)")?.let { adreno(it) } ?: num("adreno")?.let { adreno(it) } ?: MEDIUM
                "mali" in r -> mali(r)
                "powervr" in r -> if ("bxm" in r || "dxt" in r) MEDIUM else LOW
                "swiftshader" in r || "llvmpipe" in r || "software" in r -> LOW      // emulator / software GPU
                else -> MEDIUM
            }
            val q2 = if (glesMajor == 3 && glesMinor == 0 && q == ULTRA) HIGH else q
            return if (lowRam) q2.down() else q2
        }

        private fun adreno(n: Int): CoreQuality = when {
            n >= 730 -> ULTRA
            n >= 640 -> HIGH
            n >= 600 -> MEDIUM
            n >= 500 -> MEDIUM
            else -> LOW
        }

        private fun mali(r: String): CoreQuality {
            val g = Regex("mali-g(\\d{2,3})").find(r)?.groupValues?.get(1)?.toIntOrNull() ?: return LOW   // Mali-T / 400 = पुराने
            return when {
                g >= 710 || g in 76..99 -> HIGH
                g >= 610 || g in 57..75 -> MEDIUM
                else -> LOW
            }
        }
    }

    /**
     * असली FPS से क्वालिटी: 2 सेकंड में दो frame के बीच का औसत समय (vsync से vsync) 60 FPS के लक्ष्य से बहुत धीमा
     * (> [SLOW_MS]) = एक दर्जा नीचे. स्क्रीन 60 Hz पर हमेशा ~16.7 ms देती है, इसलिए "जगह बची है" का पता अपने काम के समय
     * (draw का समय, swap से पहले) से: लंबे समय ([UP_AFTER_MS]) तक काम < [FAST_WORK_MS] = एक दर्जा ऊपर, पर [ceiling]
     * (GPU वाली / चुनी हुई) से ऊपर नहीं. हर frame [frame] - allocation नहीं.
     */
    class Governor(start: CoreQuality, private val ceiling: CoreQuality, private val adaptive: Boolean = true) {
        var quality: CoreQuality = if (start.ordinal > ceiling.ordinal) ceiling else start; private set
        private var sumMs = 0f
        private var n = 0
        private var windowMs = 0f
        private var fastFor = 0f
        /** कितनी बार बदला (test / debug) */
        var changes = 0; private set

        private var workSum = 0f

        /** [intervalMs] = पिछले frame से समय, [workMs] = इस frame का अपना काम. true = क्वालिटी बदली (कण फिर से बनें) */
        fun frame(intervalMs: Float, workMs: Float): Boolean {
            if (!adaptive || intervalMs <= 0f || intervalMs > 500f) return false   // ऐप पीछे से लौटा = वह frame नहीं गिनते
            sumMs += intervalMs; workSum += workMs; n++; windowMs += intervalMs
            if (windowMs < WINDOW_MS) return false
            val avg = sumMs / n
            val work = workSum / n
            sumMs = 0f; workSum = 0f; n = 0; windowMs = 0f
            if (avg > SLOW_MS && quality != LOW) { quality = quality.down(); fastFor = 0f; changes++; return true }
            if (avg <= SLOW_MS && work < FAST_WORK_MS) fastFor += WINDOW_MS else fastFor = 0f
            if (fastFor >= UP_AFTER_MS && quality.ordinal < ceiling.ordinal) { quality = quality.up(); fastFor = 0f; changes++; return true }
            return false
        }

        companion object {
            const val WINDOW_MS = 2_000f
            const val SLOW_MS = 21f          // ~48 FPS से कम
            const val FAST_WORK_MS = 5f      // frame का काम 5 ms से कम = काफ़ी जगह बची
            const val UP_AFTER_MS = 10_000f
        }
    }
}
