package com.dk.assistant.agent.core

/**
 * 7 दिसंबर 2026 (मालिक: स्पीड, चरण 3e): आम ऐप-काम का तय नुस्खा (SocialPlanner जैसा) - "<ऐप> में X खोजो (और पहला नतीजा खोलो)".
 * नुस्खा = app_search (ऐप का अपना search intent / search box) -> ज़रूरत हो तो open_first. AI सिर्फ़ तब जब नुस्खा अटके.
 * कार्ट / खरीद / पेमेंट / भेजना / मिटाना = नुस्खा नहीं (उनका पक्की-जाँच वाला पुराना एजेंट रास्ता). Pure -> JVM test.
 */
object AppRecipe {
    data class Plan(val app: String, val query: String, val openFirst: Boolean, val video: Boolean)

    private val SEARCH = Regex("(?i)सर्च|खोज|ढूँढ|ढूंढ|search|find|dhundh|khoj")
    private val FIRST = Regex("(?i)पहला|पहले|पहली|first|top")
    private val OPEN = Regex("(?i)खोल|ओपन|open|चला|play|प्ले|दिखा|kholo|chalao")
    private val RISKY = Regex("(?i)कार्ट|cart|खरीद|buy|order|ऑर्डर|pay|पेमेंट|भुगतान|भेज|send|डिलीट|delete|मिटा|हटा|book|बुक|subscribe|सब्सक्राइब|like|लाइक|comment|कमेंट|share|शेयर")
    private val VIDEO = Regex("(?i)वीडियो|video|गाना|song")

    fun plan(goal: String, app: String, query: String): Plan? {
        if (app.isBlank() || query.isBlank() || query.length > 60) return null
        if (!SEARCH.containsMatchIn(goal) || RISKY.containsMatchIn(goal)) return null
        // 16 दिसंबर 2026: "कुछ" जैसा अधूरा शब्द / दाम-शर्त ("500 रुपये के अंदर", "सबसे सस्ता") = सिर्फ़ खोजकर "हो गया" नहीं - एजेंट शर्त देखे
        if (!AppAgent.queryOk(query, "") || ShopQuery.hasCondition(goal)) return null
        if (goal.trim().split(Regex("\\s+")).size > 16) return null
        val first = FIRST.containsMatchIn(goal) && OPEN.containsMatchIn(goal)
        // "और / फिर" सिर्फ़ "पहला खोलो" के साथ ठीक; बाकी कोई और काम = AI एजेंट
        val more = Regex("(?i)\\b(and|then|aur|phir|fir)\\b| और | फिर |,").containsMatchIn(" $goal ")
        if (more && !first) return null
        return Plan(app, query, first, VIDEO.containsMatchIn(goal))
    }
}
