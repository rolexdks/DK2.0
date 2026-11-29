package com.dk.assistant.onboard

/**
 * v3.58 (Part 11): पहली बार खोलने का परिचय कब दिखे - सिर्फ़ हिसाब (JVM test)।
 * पुराने उपयोगकर्ता (अपडेट करके आए) को कभी नहीं दिखता - उनका ऐप पहले जैसा।
 * 29 नवंबर 2026 (मालिक): 6 कदम - परिचय → Google लॉगिन → आपकी जानकारी → इजाज़तें → API key → DK कैसे चलाएँ → ऐप के अंदर।
 */
object OnboardingRules {
    /** कदमों के id - यही [GuideText] / बैकएंड की गाइड-आवाज़ के id */
    val STEPS = listOf("welcome", "login", "details", "perms", "key", "guide")
    val PAGES = STEPS.size
    const val LOGIN = 1
    const val DETAILS = 2
    const val PERMS = 3
    const val KEY = 4

    /**
     * @param onboarded पहले परिचय पूरा/छोड़ दिया
     * @param freshInstall पहली बार install (अपडेट नहीं)
     * @param hasUserName नाम पहले से भरा है (मतलब ऐप पहले इस्तेमाल हुआ)
     * @param inProgress 29 नवंबर 2026: सेटअप बीच में छोड़ा था (नाम भर चुके हों तब भी) = वहीं से फिर
     */
    fun shouldShow(onboarded: Boolean, freshInstall: Boolean, hasUserName: Boolean, inProgress: Boolean = false): Boolean =
        !onboarded && (inProgress || (freshInstall && !hasUserName))

    /** अगले पेज का नंबर; आख़िरी के बाद null = परिचय खत्म */
    fun next(page: Int): Int? = if (page + 1 < PAGES) page + 1 else null

    /** 18 नवंबर 2026 (मालिक): परिचय के बाद Gemini key वाला पन्ना - key नहीं और मालिक नहीं (मालिक सर्वर की keys से चलता है) */
    fun askKey(hasKey: Boolean, owner: Boolean): Boolean = !hasKey && !owner

    /** लॉगिन वाले कदम से आगे: लॉगिन हो गया, या इस build में लॉगिन है ही नहीं, या एक बार कोशिश फ़ेल हुई ("बाद में" दिखता है) */
    fun loginDone(loggedIn: Boolean, backendReady: Boolean): Boolean = loggedIn || !backendReady

    /**
     * "सब चालू करें": अगली कौन सी इजाज़त माँगें - जो अभी नहीं मिली और इस दौर में अभी पूछी नहीं (मना की = दोबारा नहीं, अटके नहीं).
     * null = सब हो गया.
     */
    fun nextAsk(granted: List<Boolean>, tried: Set<Int>): Int? = granted.indices.firstOrNull { !granted[it] && it !in tried }

    /** Gemini key जैसी दिखती है? (AIza…, 30+ अक्षर, बीच में खाली जगह नहीं) */
    fun geminiKeyLooksOk(k: String): Boolean {
        val t = k.trim()
        return t.startsWith("AIza") && t.length >= 30 && t.none { it.isWhitespace() }
    }
}

/** घर की स्क्रीन पर समय के हिसाब से अभिवादन */
object Greeting {
    fun word(hour: Int): String = when (hour) {
        in 4..11 -> "सुप्रभात"
        in 17..21 -> "शुभ संध्या"
        else -> "नमस्ते"
    }

    fun of(hour: Int, user: String): String {
        val w = word(hour)
        return if (user.isBlank()) w else "$w, ${user.trim()}"
    }
}
