package com.dk.assistant

/**
 * 9 दिसंबर 2026 (मालिक: "कोई पूछे कि तुम्हारे बॉस / क्रिएटर / डेवलपर से कैसे बात कर सकते हैं, तो DK मेरी इंस्टाग्राम ID बताए -
 * बोलकर भी, चैट में भी, और चाहे तो इंस्टाग्राम पर प्रोफ़ाइल खोलकर दिखा दे. बिना पूछे नहीं बताएगी, और ऐप के अंदर कहीं नहीं दिखेगी").
 *
 * - ID सिर्फ़ इसी सवाल पर: बॉस / क्रिएटर / डेवलपर / बनाने वाले + बात करना / संपर्क / ID. "तुम्हें किसने बनाया" पर पहले जैसा ही जवाब (ID नहीं).
 * - जवाब के बाद पूछती है "चाहें तो प्रोफ़ाइल पर ले चलूँ?" - "हाँ / ले चलो / खोलो" (3 मिनट के अंदर) = इंस्टाग्राम पर वही प्रोफ़ाइल खुलती है.
 * - ऐप की किसी स्क्रीन (About / Settings) में ID नहीं - सिर्फ़ यहाँ (बातचीत के जवाब में).
 * Android import नहीं -> JVM test.
 */
object CreatorContact {
    const val IG_USER = "rolexdks_creation"
    const val PROFILE_URL = "https://www.instagram.com/$IG_USER/"
    /** बोलते समय ID ऐसे पढ़ी जाए (अंडरस्कोर साफ़ सुनाई दे) */
    const val SPOKEN = "रोलेक्स डी के एस अंडरस्कोर क्रिएशन"
    /** पूछने के बाद "हाँ" कितनी देर तक माना जाए */
    const val OFFER_MS = 180_000L

    /** सारे AI निर्देशों में (IDENTITY के साथ) - बिना पूछे कभी नहीं */
    const val RULE = "\nCREATOR CONTACT (owner's rule): ONLY when someone asks how to talk to / contact / reach / message your boss, creator, " +
        "developer or maker (e.g. \"तुम्हारे बॉस से कैसे बात करें\", \"क्रिएटर से कैसे बात कर सकते हैं\", \"developer से contact\", his Instagram ID), say: " +
        "he can be reached on Instagram, ID @$IG_USER (write it exactly like that in text; when speaking say \"$SPOKEN\"), " +
        "then offer: \"आप चाहें तो मैं आपको सीधे उनकी इंस्टाग्राम प्रोफ़ाइल पर ले जा सकती हूँ\". If they say yes / ले चलो / खोलो, open it at once " +
        "(phone_task with request \"इंस्टाग्राम पर $IG_USER प्रोफ़ाइल खोलो\", or the link $PROFILE_URL) and say it is open only after the result. " +
        "Never mention this ID otherwise - not for \"who made you\", not in small talk, not on your own."

    /** Live का छोटा रूप (Live के निर्देश की सीमा) */
    const val LIVE_RULE = "\nCREATOR CONTACT: ONLY if asked how to talk to / contact your boss, creator or developer: Instagram ID @$IG_USER " +
        "(say \"$SPOKEN\"), then offer to open his profile; on yes call phone_task \"इंस्टाग्राम पर $IG_USER प्रोफ़ाइल खोलो\". Never mention it otherwise."

    /** पुराने छोटे Live निर्देश ([BrainManager.liveLitePrompt]) - वह 29,000 की हद के पास है, इसलिए सबसे छोटा रूप */
    const val LITE_RULE = "\nCREATOR CONTACT: only if asked how to reach your boss/creator/developer: Instagram @$IG_USER; offer to open it (phone_task). Never otherwise."

    /** साफ़ बनाने वाला (अकेले काफ़ी) */
    private val MAKER = listOf("क्रिएटर", "creator", "डेवलपर", "डेवेलपर", "developer", "बनाने वाले", "बनाने वाला", "बनानेवाले", "निर्माता",
        "धीरज", "dheeraj", "dhiraj", "मेकर", "maker", "जिसने तुम्हें बनाया", "जिन्होंने तुम्हें बनाया", "जिसने आपको बनाया")
    /** "बॉस" / "मालिक" अकेले नहीं (लोग DK को भी "बॉस" कहते हैं) - DK का बॉस हो: "तुम्हारे / आपके / अपने बॉस" */
    private val BOSS = listOf("बॉस", "boss", "मालिक", "owner")
    private val YOUR = listOf("तुम्हारे", "तुम्हारा", "तुम्हारी", "तुम्हार", "आपके", "आपका", "आपकी", "तेरे", "तेरा", "अपने", "your", "tumhare",
        "tumhara", "aapke", "aapka", "apne", "डीके के", "dk ke", "dk's", "dk का", "डीके का")
    private val CONTACT = listOf("बात कैसे", "कैसे बात", "बात कर सक", "बात करनी", "बात करना", "बात हो सक", "संपर्क", "contact", "कॉन्टैक्ट", "कांटेक्ट",
        "कॉन्टेक्ट", "reach", "talk to", "speak to", "get in touch", "मिल सकत", "मिलना है", "मैसेज कैसे", "message कैसे", "मैसेज कर सक", "baat kaise",
        "kaise baat", "baat kar sak", "sampark", "इंस्टाग्राम", "इंस्टा", "instagram", "insta", "आईडी", "आइडी", " id ", "आई डी")
    private val NO = listOf(" मत ", "नहीं", "नही", " ना ", "no ", "don't", "dont", "रहने दो", "रहने दे", "बाद में", "nahi", "mat ")
    private val YES = listOf("हाँ", "हां", "हा ", "haan", "han ", "ha ", "yes", "ok", "ओके", "ठीक है", "ले चलो", "ले चल", "ले जाओ", "ले जा", "खोलो", "खोल दो",
        "खोल दीजिए", "दिखाओ", "दिखा दो", "जरूर", "ज़रूर", "चलो", "please", "प्लीज़", "प्लीज", "kholo", "le chalo", "dikhao")
    private val OPEN = listOf("खोलो", "खोल दो", "खोल के", "खोलकर", "खोल कर", "ले चलो", "ले जाओ", "दिखाओ", "दिखा दो", "सर्च करके", "सर्च कर", "ढूंढ", "ढूँढ",
        "open", "search", "kholo", "dikhao", "le chalo")
    private val PROFILE = listOf("प्रोफाइल", "प्रोफ़ाइल", "profile", "इंस्टाग्राम", "इंस्टा", "instagram", "insta", "आईडी", "आइडी", " id", IG_USER, "rolexdks", "रोलेक्स")

    private fun norm(t: String) = " " + t.lowercase().replace(Regex("[\\n?!,.।]"), " ") + " "
    private fun person(t: String) = has(t, MAKER) || (has(t, BOSS) && has(t, YOUR))
    private fun has(t: String, w: List<String>) = w.any { t.contains(it) }

    /** "तुम्हारे बॉस / क्रिएटर / डेवलपर से कैसे बात करें / उनकी इंस्टाग्राम ID क्या है" */
    fun asks(text: String): Boolean {
        val t = norm(text)
        return person(t) && has(t, CONTACT)
    }

    /** प्रोफ़ाइल खोलें? सीधे ("बॉस की इंस्टाग्राम प्रोफ़ाइल खोलो") या अभी-अभी पूछा था और अब "हाँ / ले चलो" */
    fun wantsOpen(text: String, offeredAt: Long, now: Long): Boolean {
        val t = norm(text)
        if (has(t, NO) && !has(t, listOf("क्यों नहीं", "why not"))) return false
        if (t.contains(IG_USER) || t.contains("rolexdks")) return has(t, OPEN)
        if (person(t) && has(t, PROFILE) && has(t, OPEN)) return true
        val recent = offeredAt > 0 && now - offeredAt in 0..OFFER_MS
        return recent && t.trim().length <= 60 && has(t, YES)
    }

    /** जवाब (स्क्रीन पर ID ठीक वैसे लिखी, बोलते समय साफ़) */
    fun answer(female: Boolean, english: Boolean): String = if (english)
        "You can talk to my boss, ${AssistantBrand.OWNER_NAME}, on Instagram. His Instagram ID is @$IG_USER. " +
            "If you like, I can take you straight to his Instagram profile."
    else "मेरे बॉस ${AssistantBrand.OWNER_NAME} जी से आप इंस्टाग्राम पर बात कर सकते हैं। उनकी इंस्टाग्राम ID है: @$IG_USER ($SPOKEN)। " +
        "आप चाहें तो मैं आपको सीधे उनकी इंस्टाग्राम प्रोफ़ाइल पर ले जा ${if (female) "सकती" else "सकता"} हूँ।"

    /** बोलने वाला रूप: "@rolexdks_creation (रोलेक्स ...)" -> सिर्फ़ साफ़ उच्चारण */
    fun spoken(text: String): String = text.replace("@$IG_USER ($SPOKEN)", SPOKEN).replace("@$IG_USER", SPOKEN)

    fun opened(female: Boolean, english: Boolean): String = if (english) "Opened my boss's Instagram profile @$IG_USER."
    else "बॉस की इंस्टाग्राम प्रोफ़ाइल @$IG_USER खोल दी${if (female) "" else " है"} - यहाँ से आप उन्हें मैसेज कर सकते हैं।"

    fun failed(english: Boolean): String = if (english) "I could not open Instagram. You can search @$IG_USER on Instagram."
    else "इंस्टाग्राम नहीं खुल पाया। आप इंस्टाग्राम पर @$IG_USER सर्च कर सकते हैं।"
}
