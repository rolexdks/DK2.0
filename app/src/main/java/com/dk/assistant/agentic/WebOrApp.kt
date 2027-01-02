package com.dk.assistant.agentic

import com.dk.assistant.LocalRouter
import com.dk.assistant.agent.core.AppAgent
import com.dk.assistant.agent.core.ShopQuery

/**
 * 2 जनवरी 2027 (मालिक: "कार्ट में ऐड करने को बोलता हूँ या 'ब्लिंकिट में...' - तो डायरेक्ट Tavily (रेवली) / वेबसाइट पर सर्च कर देता है.
 * जो ऐप खुला है / जिस ऐप का नाम लिया, वहीं के सर्च में ढूँढकर वहीं काम करे; वेबसाइट पर कब खोजना है, यह खुद समझे").
 * जड़: [com.dk.assistant.AgentRunner] का explicitResearch "सर्च करो" सुनते ही इंटरनेट-खोज - ऐप की सूची में Blinkit / Zepto /
 * BigBasket / JioMart नहीं थे, कार्ट / ऐड वाली बात भी नहीं देखी; DK लाइव का web_search भी ऐप वाला काम ले लेता था. pure - JVM test.
 */
object WebOrApp {
    /** मालिक ने साफ़ इंटरनेट / वेबसाइट / Google कहा */
    private val WEB = Regex("(?i)(इंटरनेट|internet|गूगल|google|वेबसाइट|वेब\\s*साइट|website|ऑनलाइन\\s*सर्च|online\\s*search|ट्रेवली|टैवली|tavily)")
    private val DO = Regex("(?i)(खोल|\\bopen|दिखा|चला|\\bplay|बजा|ऑर्डर|आर्डर|\\border)")
    private val APP_WORD = Regex("(?i)(ऐप|एप\\b|\\bapp\\b|एप्लीकेशन|application)")
    private val ASK = Regex("(?i)(क्या|कौन|कैसे|कितन|\\?|\\bbest\\b|which|\\bwhat\\b|\\bhow\\b|सबसे अच्छा|बेहतर)")
    private val SEARCH = Regex("(?i)(सर्च|search|खोज|ढूंढ|ढूँढ|ढूढ)")

    /**
     * true = यह फ़ोन के ऐप का काम है (इंटरनेट-खोज नहीं): ऐप का नाम, "ऐप में", कार्ट / ऐड / ऑर्डर / खरीद,
     * या दुकान-ऐप सामने खुला और "सर्च करो" (साफ़ इंटरनेट / Google / वेबसाइट न कहा हो).
     */
    fun appWork(text: String, fgPkg: String): Boolean {
        val t = text.lowercase()
        if (t.isBlank()) return false
        if (LocalRouter.isCartGoal(t) || SameApp.addItem(t)) return true
        if (LocalRouter.buyGoal(t) && !ASK.containsMatchIn(t)) return true   // "कौनसा फ़ोन खरीदूँ?" = सवाल, ऐप का काम नहीं
        if (WEB.containsMatchIn(t)) return false
        val named = AppAgent.localIntent(t).app.isNotBlank() || ShopQuery.shopApp(t)
        if (APP_WORD.containsMatchIn(t)) return true
        if (named && (SEARCH.containsMatchIn(t) || DO.containsMatchIn(t))) return true
        return ShopQuery.shopApp(fgPkg) && SEARCH.containsMatchIn(t)
    }
}
