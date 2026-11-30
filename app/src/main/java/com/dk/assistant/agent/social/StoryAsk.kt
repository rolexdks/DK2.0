package com.dk.assistant.agent.social

/**
 * 30 नवंबर 2026 (मालिक: "स्टेटस लगाने को बोलूँ तो पहले गैलरी से पिक कर लेता है - मेरी बात सुनो. 'मोटिवेशन वाला अच्छा-सा स्टोरी डाल दो'
 * तो पूछो - गैलरी से लेना है या खुद लिखना है. 'लिखो' बोलूँ तो खुद टेक्स्ट लिखकर स्टोरी लगा दो"):
 *
 * किसी विषय वाली स्टोरी/स्टेटस (मोटिवेशन, सुविचार, शायरी, good morning…) + कौन-सी फोटो, यह नहीं बताया = पहले पूछो.
 * उसने "लिखो" कहा = DK का लिखा टेक्स्ट ([SocialRequest.storyText]) फोटो बनकर लगे. पोस्ट से पहले "हाँ" वाला सवाल पहले जैसा.
 *
 * Android import नहीं -> JVM test.
 */
object StoryAsk {
    const val MAX_TEXT = 300

    /**
     * 30 नवंबर 2026 (मालिक: "अभी भी WhatsApp पे स्टोरी नहीं लगा पा रही"): जड़ - [next] का सवाल ("गैलरी से लूँ?") के बाद मॉडल
     * media=latest_gallery / media_query से दोबारा बुलाता है, पर "सोशल पोस्ट स्पेशलिस्ट" बंद (default) हो तो SocialAgent वह
     * गैलरी-चुनाव मानता ही नहीं था (media_not_allowed / specialist_off) -> स्टोरी लगती ही नहीं. अब सिर्फ़ स्टोरी/स्टेटस के लिए
     * गैलरी की फोटो चुनना बिना स्पेशलिस्ट के भी (कैप्शन-खुद / गाना / टैग अब भी स्पेशलिस्ट से). लगाने से पहले "हाँ" पहले जैसा.
     */
    fun galleryOk(r: SocialRequest): Boolean =
        r.action == SocialAction.POST_STORY && r.platform != Platform.YOUTUBE && !r.autoCaption && r.song.isEmpty() && r.tags.isEmpty() &&
            (r.mediaQuery.isNotEmpty() || r.media.trim().lowercase() == "latest_gallery")

    private val TOPIC = listOf("मोटिवेशन", "मोटिवेशनल", "motivation", "motivational", "सुविचार", "विचार", "थॉट", "thought", "quote", "quotes", "कोट",
        "शायरी", "shayari", "shayri", "गुड मॉर्निंग", "good morning", "गुड नाइट", "good night", "बधाई", "wish", "विश", "शुभकामना", "प्रेरणा",
        "inspiration", "inspirational", "पॉजिटिव", "positive", "अच्छा सा", "अच्छी सी", "अच्छा-सा", "अच्छी-सी", "कुछ अच्छा", "कोई अच्छा", "कोई अच्छी",
        "लव वाला", "love wala", "सैड", "sad", "attitude", "एटीट्यूड", "दोस्ती", "friendship", "भक्ति", "जय श्री", "festival", "त्योहार")
    private val MEDIA = listOf("गैलरी", "gallery", "फोटो", "फ़ोटो", "photo", "pic", "पिक", "तस्वीर", "इमेज", "image", "वीडियो", "video", "सेल्फी", "selfie",
        "जो भेजी", "जो भेजा", "भेजी है", "भेजा है", "shared", "शेयर की", "शेयर किया", "कैमरा", "camera", "रील", "reel")
    private val WRITE = listOf("लिखो", "लिख दो", "लिख के", "लिखके", "लिखकर", "खुद लिख", "तुम लिख", "आप लिख", "write", "likho", "likh do", "खुद बना",
        "टेक्स्ट वाला", "text वाला", "text wala", "सिर्फ टेक्स्ट", "सिर्फ़ टेक्स्ट", "only text", "बिना फोटो", "बिना फ़ोटो")

    private fun has(t: String, w: List<String>) = w.any { t.contains(it) }

    fun topic(said: String): Boolean = has(said.lowercase(), TOPIC)
    fun mentionsMedia(said: String): Boolean = has(said.lowercase(), MEDIA)
    private val NO_PHOTO = listOf("बिना फोटो", "बिना फ़ोटो", "फोटो मत", "फ़ोटो मत", "फोटो नहीं", "फ़ोटो नहीं", "गैलरी से नहीं", "गैलरी मत", "गैलरी नहीं",
        "no photo", "without photo", "gallery nahi", "photo nahi", "photo mat")

    /**
     * "लिखो / खुद लिख दो" = DK खुद लिखे. पर "ये फोटो डालो और कैप्शन लिख दो" = फोटो ही (कैप्शन वाला काम), लिखना नहीं -
     * फोटो/गैलरी की बात हो तो लिखना तभी जब साफ़ कहा हो "फोटो मत लो / बिना फोटो".
     */
    fun wantsWrite(said: String): Boolean {
        val t = said.lowercase()
        if (!has(t, WRITE)) return false
        return !mentionsMedia(t) || has(t, NO_PHOTO)
    }

    enum class Next { GO, ASK_SOURCE, WRITE_FIRST }

    /**
     * pure: [said] = मालिक ने हाल में क्या कहा (DKState.ownerSaid). [storyText] = Gemini ने खुद लिखा टेक्स्ट दिया?
     * GO = आगे बढ़ो (फोटो/टेक्स्ट तय है), ASK_SOURCE = पहले पूछो "गैलरी से या खुद लिखूँ?", WRITE_FIRST = उसने लिखने को कहा, पर टेक्स्ट नहीं आया.
     */
    fun next(story: Boolean, storyText: String, said: String): Next = when {
        !story || storyText.isNotBlank() -> Next.GO
        wantsWrite(said) -> Next.WRITE_FIRST
        topic(said) && !mentionsMedia(said) -> Next.ASK_SOURCE
        else -> Next.GO
    }

    /** मालिक से पूछने वाली एक लाइन (विषय उसी के शब्दों से) */
    fun question(said: String): String {
        val t = said.lowercase()
        val what = when {
            has(t, listOf("मोटिवेशन", "motivation", "प्रेरणा", "inspiration")) -> "मोटिवेशन वाला"
            has(t, listOf("शायरी", "shayari", "shayri")) -> "शायरी वाला"
            has(t, listOf("गुड मॉर्निंग", "good morning")) -> "गुड मॉर्निंग वाला"
            has(t, listOf("गुड नाइट", "good night")) -> "गुड नाइट वाला"
            else -> "अच्छा-सा"
        }
        return "गैलरी से कोई फोटो लूँ, या मैं खुद $what टेक्स्ट लिखकर स्टोरी लगा दूँ?"
    }

    /** टेक्स्ट साफ़: फ़ालतू खाली जगह / बहुत लंबा नहीं */
    fun clean(t: String): String = t.replace(Regex("[ \\t]+"), " ").replace(Regex("\\n{3,}"), "\n\n").trim().take(MAX_TEXT)
}
