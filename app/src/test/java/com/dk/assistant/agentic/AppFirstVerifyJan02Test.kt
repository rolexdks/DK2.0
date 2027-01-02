package com.dk.assistant.agentic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 2 जनवरी 2027 (मालिक): ऐप / कार्ट वाला काम = ऐप में (Tavily / वेबसाइट नहीं); कार्ट की पुष्टि न दिखे = कार्ट खोलकर दोबारा जाँच */
class AppFirstVerifyJan02Test {
    private fun src(p: String): String {
        val roots = listOf("src/main/java/com/dk/assistant/", "app/src/main/java/com/dk/assistant/")
        return roots.map { File(it + p) }.first { it.exists() }.readText()
    }

    @Test fun appWorkNotWebSearch() {
        assertTrue(WebOrApp.appWork("ब्लिंकिट में रेड बुल सर्च करो", ""))
        assertTrue(WebOrApp.appWork("ब्लिंकड में डाइट कोक सर्च करके दिखाओ", ""))
        assertTrue(WebOrApp.appWork("रेड बुल कार्ट में ऐड कर दो", ""))
        assertTrue(WebOrApp.appWork("एक मैगी भी डाल दो", ""))
        assertTrue(WebOrApp.appWork("zepto पर दूध खोजो", ""))
        assertTrue(WebOrApp.appWork("अमूल बटर सर्च करो", "com.grofers.customerapp.blinkit"))   // दुकान-ऐप सामने खुला
    }

    @Test fun realWebSearchStaysWeb() {
        assertFalse(WebOrApp.appWork("आज का मौसम सर्च करो", ""))
        assertFalse(WebOrApp.appWork("रेड बुल का दाम इंटरनेट पर सर्च करो", ""))
        assertFalse(WebOrApp.appWork("गूगल पर पीएम किसान की लिस्ट खोजो", "com.grofers.customerapp.blinkit"))
        assertFalse(WebOrApp.appWork("कौनसा फ़ोन खरीदना सबसे अच्छा है?", ""))
        assertFalse(WebOrApp.appWork("", ""))
    }

    @Test fun cartPage() {
        assertTrue(CartPage.isCartButton("View cart"))
        assertTrue(CartPage.isCartButton("2 items View Cart"))
        assertTrue(CartPage.isCartButton("कार्ट"))
        assertFalse(CartPage.isCartButton("Add to cart"))
        assertFalse(CartPage.isCartButton(""))
        assertTrue(CartPage.hasItem("Your cart Red Bull Energy Drink 250 ml ₹125", "red bull energy drink"))
        assertFalse(CartPage.hasItem("Your cart Diet Coke 300 ml", "red bull"))
        assertFalse(CartPage.hasItem("anything", ""))
    }

    @Test fun wiring() {
        val r = src("AgentRunner.kt")
        assertTrue(r.contains("WebOrApp.appWork(t,"))
        assertTrue(r.contains("cartPageCheck(want)"))
        assertTrue(src("GeminiLiveTools.kt").contains("return phoneTask(said)"))
        assertTrue(src("agentic/AgenticCore.kt").contains("up to 5 tries"))
        assertTrue(src("agent/core/AppAgent.kt").contains("\"ब्लिंकड\""))
    }
}
