package com.dk.assistant.agent.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 16 दिसंबर 2026 (मालिक: "बोलकर कहूँ - स्विगी खोलो, कुछ सर्च करो, कार्ट में ऐड करो - तो DK पहले समझे कि मुझे क्या चाहिए,
 * बात की हर काम की चीज़ पकड़े, फिर करे"): बोले गए हुक्म से ऐप + खोज-शब्द + सामान-सूची + शर्त - कोई ज़रूरी शब्द न खोए.
 */
class VoiceIntentDec16Test {
    private fun q(goal: String) = AppAgent.localIntent(goal).query

    @Test fun dishAndBrandNamesAreNotCutToOneWord() {
        // पहले: "paneer" / "milk" (बाकी शब्द फेंक दिए जाते थे)
        assertEquals("पनीर बटर मसाला", q("डीके स्विगी पर पनीर बटर मसाला सर्च करो"))
        assertEquals("अमूल दूध", q("ब्लिंकिट खोल के अमूल दूध कार्ट में डाल दो"))
        assertNull(ShopQuery.english("अमूल दूध"))
        assertEquals("अमूल दूध", ShopQuery.forSearch("अमूल दूध"))
        // ऐसा शब्द दुकान वाले ऐप में = AI से ऐप के कैटलॉग वाला नाम
        assertTrue(AppAgent.needsCatalogName(AppAgent.localIntent("स्विगी पर पनीर बटर मसाला सर्च करो")))
    }

    @Test fun simpleKnownItemsStillTranslate() {
        assertEquals("sugar 1 kg", q("ज़ेप्टो से एक किलो चीनी मँगाओ"))
        assertEquals("sugar 1 kg", ShopQuery.forSearch("मुझे एक किलो चीनी चाहिए"))
        assertEquals("red saree", q("मीशो पे लाल साड़ी सर्च करो"))
        assertEquals("potato", ShopQuery.forSearch("आलू चाहिए"))
        assertFalse(AppAgent.needsCatalogName(AppAgent.localIntent("ज़ेप्टो से एक किलो चीनी मँगाओ")))
    }

    @Test fun romanHinglishCommandWordsNeverGoInSearchBox() {
        // पहले: "kholo aur pizza karo" खोज-बॉक्स में
        assertEquals("pizza", q("zomato kholo aur pizza search karo"))
        assertEquals("biryani", q("swiggy open karo biryani search karo cart me add karo"))
        assertEquals("Zomato", AppAgent.localIntent("zomato kholo aur pizza search karo").app)
        assertFalse(AppAgent.queryOk("kholo aur pizza karo", "zomato kholo aur pizza search karo"))
        // "aur" = कई काम - सिर्फ़ खोजकर "हो गया" वाला नुस्खा नहीं
        assertNull(AppRecipe.plan("zomato kholo aur pizza search karo cart me dalo", "Zomato", "pizza"))
    }

    @Test fun vagueSearchAsksInsteadOfTypingKuch() {
        assertEquals("कुछ", q("स्विगी पर कुछ सर्च करो"))
        assertFalse(AppAgent.queryOk("कुछ", "स्विगी पर कुछ सर्च करो"))
        assertFalse(AppAgent.queryOk("something", "search something on swiggy"))
        assertNull(AppRecipe.plan("स्विगी पर कुछ सर्च करो", "Swiggy", "कुछ"))
    }

    @Test fun shoppingListKeepsEveryItem() {
        // पहले: "onion" - आलू और टमाटर छूट जाते थे
        val i = AppAgent.localIntent("इंस्टामार्ट में आलू प्याज टमाटर कार्ट में डालो")
        assertEquals("potato", i.query)
        assertEquals(3, i.steps.size)
        assertTrue(i.steps.joinToString().contains("onion") && i.steps.joinToString().contains("tomato"))
        assertEquals(listOf("milk", "bread"), ShopQuery.shoppingList("दूध और ब्रेड"))
        assertTrue(ShopQuery.agentRule("इंस्टामार्ट में आलू प्याज टमाटर कार्ट में डालो").contains("SHOPPING LIST (3 items): potato, onion, tomato"))
        // पकवान सूची नहीं
        assertTrue(ShopQuery.shoppingList("पनीर बटर मसाला").isEmpty())
    }

    @Test fun priceOrChoiceConditionIsNotDroppedByQuickRecipe() {
        val g = "अमेज़न पर 500 रुपये के अंदर ईयरफोन ढूंढो"
        assertEquals("earbuds", q(g))
        assertTrue(ShopQuery.hasCondition(g))
        assertNull(AppRecipe.plan(g, "Amazon", "earbuds"))     // पहले: सिर्फ़ "earbuds" खोजकर "खोज दिया" (दाम की शर्त गई)
        assertTrue(ShopQuery.hasCondition("स्विगी पर बिरयानी सर्च करो और जो सबसे सस्ती हो उसे कार्ट में डाल दो"))
        assertEquals("बिरयानी", q("स्विगी पर बिरयानी सर्च करो और जो सबसे सस्ती हो उसे कार्ट में डाल दो"))
        // शर्त न हो = तेज़ नुस्खा पहले जैसा
        assertEquals("red saree", AppRecipe.plan("मीशो पे लाल साड़ी सर्च करो", "Meesho", "red saree")?.query)
    }

    @Test fun casualSpeechStillUnderstood() {
        assertTrue(AppAgent.inApp("मुझे स्विगी से दो प्लेट मोमोज़ चाहिए"))
        assertTrue(AppAgent.inApp("भाई जरा स्विगी खोल के ना बिरयानी देख ले"))
        assertEquals("बिरयानी", q("भाई जरा स्विगी खोल के ना बिरयानी देख ले"))
        assertEquals("रेडमी नोट 13", q("फ्लिपकार्ट खोलो और रेडमी नोट 13 सर्च करो पहला वाला खोलो"))
        assertEquals("DMart", AppAgent.localIntent("डी मार्ट ऐप में तेल सर्च करो").app)
        // पुराना व्यवहार वैसा ही
        assertFalse(AppAgent.inApp("WhatsApp खोलो"))
        assertEquals("Diet Coke", q("DK Blinkit खोलो और Diet Coke सर्च करके कार्ट में डालो"))
        assertEquals("Head and Shoulders", AppAgent.cleanQuery("Head and Shoulders"))
    }

    @Test fun voicePathWiredInAgentRunner() {
        val s = File("src/main/java/com/dk/assistant/AgentRunner.kt").readText()
        assertTrue(s.contains("!AA.needsCatalogName(local0)"))
        assertTrue(s.contains("intent.copy(steps = local0.steps)"))
        assertTrue(s.contains("\\\\b(and|then|aur|phir|fir)\\\\b"))
    }
}
