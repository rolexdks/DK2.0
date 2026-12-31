package com.dk.assistant.agentic

/**
 * 31 दिसंबर 2026 (मालिक): "नॉर्मल जवाब शॉर्ट, पर बोला जाए कि डिटेल में समझाओ तो सच में डिटेल में" -
 * पहले चैट 700 token पर कटती थी और DK Live खोज / रिसर्च के बाद हमेशा "2-4 वाक्य" बोलता था.
 * यह बोली पहचानता है; [com.dk.assistant.GeminiClient] (लंबी सीमा), DK Live के नियम और web_search / deep_research इसे देखते हैं.
 * Pure Kotlin -> JVM test [DetailAskTest]. एजेंटिक मोड बंद हो तब भी काम करता है.
 */
object DetailAsk {
    private val W = Regex(
        "(डिटेल|डीटेल|detail|विस्तार से|विस्तार में|विस्तृत|अच्छे से समझा|अच्छी तरह (से )?समझा|अच्छे तरीके से (समझा|बता)|ठीक से समझा|" +
            "पूरा समझा|पूरी तरह (से )?समझा|पूरी बात (बता|समझा)|सब कुछ समझा|खुलकर समझा|गहराई से (समझा|बता)|एक-एक करके|एक एक करके|" +
            "स्टेप बाय स्टेप|step by step|step-by-step|in depth|in-depth|explain fully|full explanation|लंबा जवाब|लंबे में|शॉर्ट में नहीं|छोटा नहीं)",
        RegexOption.IGNORE_CASE
    )

    /** मालिक ने डिटेल / विस्तार से समझाने को कहा? */
    fun asked(text: String): Boolean = text.isNotBlank() && W.containsMatchIn(text)

    /** डिटेल वाले जवाब की token-सीमा (सामान्य = पहले जैसी 700 / 1024) */
    const val OUT_TOKENS = 4096

    /** DK Live / चैट के निर्देश में एक बार */
    const val RULE = "\n- DETAIL: normal answers stay short. But when the owner asks for detail (डिटेल में / विस्तार से / अच्छे से समझाओ / " +
        "पूरा समझाओ / step by step), give a truly detailed, complete answer: every important part in order, steps, examples, reasons, numbers / dates, " +
        "and a one-line summary at the end. Do not cut it to 2-4 sentences and do not stop halfway."

    /** web_search / deep_research के नतीजे के साथ (डिटेल माँगा हो तभी) */
    const val TOOL_NOTE = "\nThe owner asked for DETAIL: explain this fully and in depth from the result above - all key points in order, steps, " +
        "examples, numbers and dates - not just 2-4 sentences. Finish the whole explanation."
}
