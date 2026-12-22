package com.dk.assistant.dkkb

/**
 * 22 दिसंबर 2026 (मालिक: "सुझाव वाला शब्द आधा दिखता है, पूरा दिखे - शब्द बड़ा हो तो अक्षर छोटे हों; कॉपी वाले पैनल में
 * पहला बड़ा, फिर छोटे-छोटे"): DK कीबोर्ड 2 के नाप-जोख के सीधे नियम. Android import नहीं -> JVM test.
 */
object DkKbFit {
    const val SUG_MAX_SP = 16f
    const val SUG_MIN_SP = 9f

    /**
     * सुझाव का अक्षर-साइज़: [widthAtMax] = [maxSp] पर लिखे की चौड़ाई, [avail] = खाने में जगह (दोनों px).
     * समा जाए = पूरा [maxSp]; नहीं = उतना छोटा कि पूरा दिखे (आधे-sp में नीचे की ओर), पर [minSp] से कम नहीं.
     */
    fun sugSp(widthAtMax: Float, avail: Float, maxSp: Float = SUG_MAX_SP, minSp: Float = SUG_MIN_SP): Float {
        if (widthAtMax <= 0f || avail <= 0f || widthAtMax <= avail) return maxSp
        val s = kotlin.math.floor(maxSp * avail / widthAtMax * 2f) / 2f
        return s.coerceIn(minSp, maxSp)
    }

    /**
     * पट्टी के खाने की चौड़ाई का हिस्सा: आम शब्द (10 अक्षर तक) = बराबर 1; लंबा (ईमेल / लंबा शब्द) = ज़्यादा जगह, ज़्यादा से ज़्यादा 3.
     */
    fun sugWeight(text: String): Float {
        val n = text.length
        return if (n <= 10) 1f else minOf(3f, n / 10f)
    }

    /** 📋 पैनल: एक ही कॉपी = बड़ा और पूरा; कई = नया सबसे ऊपर बड़ा, फिर धीरे-धीरे छोटे (कम से कम 12sp) */
    fun clipSp(rank: Int, total: Int): Float = when {
        total <= 1 -> 18f
        rank <= 0 -> 17f
        else -> maxOf(12f, 16f - rank)
    }

    /** 📋 पैनल: कितनी पंक्ति दिखें - अकेला = 10 तक (लगभग पूरा), पहला 5, दूसरा 3, तीसरा 2, बाकी 1 */
    fun clipLines(rank: Int, total: Int): Int = when {
        total <= 1 -> 10
        rank <= 0 -> 5
        rank == 1 -> 3
        rank == 2 -> 2
        else -> 1
    }

    /** पिन वाला कब तक रहेगा / बिना पिन कब तक (घंटे, ऊपर की ओर) - पैनल पर छोटा लिखा */
    fun hoursLeft(at: Long, pinned: Boolean, now: Long): Long {
        val ttl = if (pinned) com.dk.assistant.typewriter.TwClip.PIN_TTL_MS else com.dk.assistant.typewriter.TwClip.HISTORY_TTL_MS
        val left = at + ttl - now
        return if (left <= 0) 0 else (left + 3_599_999L) / 3_600_000L
    }
}
