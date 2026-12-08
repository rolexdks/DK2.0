package com.dk.assistant

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * 1 दिसंबर 2026 (मालिक): कोडिंग एजेंट की स्क्रीन पर "कंपनी + मॉडल" चुनना.
 *
 * जाँच: सूची/क्रम ठीक, चुना मॉडल पहले, बैकअप सिर्फ़ उसी कंपनी के, कुछ न चुना = पहले जैसा,
 * मॉडल बदलने की खबर और "सारे फेल" का संदेश साफ़, और असली कोड से जुड़ा होना.
 */
class CoderPickTest {

    private fun src(path: String) = listOf(File("src/main/java/com/dk/assistant/$path"), File("app/src/main/java/com/dk/assistant/$path"))
        .first { it.exists() }.readText()

    private val free = listOf("m-big", "m-mid", "m-small")

    @Test fun companiesAreTheOwnersListInOrder() {
        // मालिक: Google Gemini, Groq, OpenRouter, Z.ai (GLM), NVIDIA NIM (8 दिसंबर 2026: एक-key वाली पुरानी कंपनी हटी)
        assertEquals(listOf("gemini", "groq", "openrouter", "zai", "nvidia"), CoderPick.COMPANIES)
        assertEquals(CoderPick.COMPANIES + CoderPick.CUSTOM, CoderPick.ALL_COMPANIES)
        assertFalse("oneai" in CoderPick.ALL_COMPANIES)
        assertEquals("Google Gemini", CoderPick.label("gemini"))
        assertEquals("Groq", CoderPick.label("groq"))
        assertEquals("OpenRouter", CoderPick.label("openrouter"))
        assertEquals("Z.ai (GLM)", CoderPick.label("zai"))
        assertEquals("NVIDIA NIM", CoderPick.label("nvidia"))
        // बटन पर छोटा नाम (जगह कम) - कंपनी का नाम ही रहता है
        assertEquals("Gemini", CoderPick.short("gemini"))
        assertEquals("NVIDIA", CoderPick.short("nvidia"))
    }

    @Test fun chosenModelIsFirstThenOnlySameCompanyModels() {
        val p = CoderPick.plan("groq", "m-mid", free)!!
        assertEquals("groq", p.company)
        assertEquals(listOf("m-mid", "m-big", "m-small"), p.models)
        // दोहराव नहीं
        assertEquals(listOf("m-big", "m-mid", "m-small"), CoderPick.plan("groq", "m-big", listOf("m-big", "m-mid", "m-small", "m-big"))!!.models)
        // बैकअप में चुना मॉडल दोबारा नहीं (वही पहले चलता है)
        assertEquals(listOf("m-big", "m-small"), CoderPick.backups("m-mid", free))
    }

    @Test fun noChoiceMeansOldBehaviour() {
        // "कोई नहीं" / खाली = कुछ नहीं चुना = पहले जैसा
        assertNull(CoderPick.plan("", "m-big", free))
        assertNull(CoderPick.plan(CoderPick.NONE, "", free))
        assertNull(CoderPick.plan("koi-bhi", "m-big", free))     // अनजानी कंपनी
        assertNull(CoderPick.plan("groq", "", emptyList()))      // कोई फ्री मॉडल नहीं = कुछ नहीं
        // कंपनी चुनी, मॉडल नहीं = उस कंपनी का पहला फ्री मॉडल (मालिक का नियम)
        assertEquals("m-big", CoderPick.plan("groq", "", free)!!.chosen)
        // चुना मॉडल सूची में न हो (नाम बदल गया) तो भी पहले वही, फिर सूची
        assertEquals(listOf("naya-model", "m-big", "m-mid", "m-small"), CoderPick.plan("groq", "naya-model", free)!!.models)
    }

    @Test fun onlyFreeModelsAreListed() {
        // Gemini: फ्री (flash / gemma) ही - Pro / Live / audio / embedding नहीं
        val g = CoderPick.geminiFree(listOf("gemini-3.8-flash", "gemini-3.5-pro", "gemini-3.1-flash-live", "gemini-embedding-001"))
        assertTrue(g.contains("gemini-3.8-flash"))
        assertFalse(g.any { it.contains("pro") || it.contains("live") || it.contains("embed") })
        assertTrue(CoderPick.geminiFree(emptyList()).contains("gemini-3.6-flash"))   // जाने-माने फ्री मॉडल
        assertFalse(CoderPick.geminiFree(listOf("gemini-3.5-flash")).contains("gemini-3.5-flash"))  // बंद हो चुका
        assertEquals(g.distinct(), g)                                                  // दोहराव नहीं

    }

    @Test fun switchMessageSaysSameCompanyNewModel() {
        val t = CoderPick.switchText("gemini", "gemini-3.5-flash", "gemini-3.6-flash", "free limit / कोटा खत्म (429)")
        assertTrue(t.contains("Gemini"))
        assertTrue(t.contains("gemini-3.5-flash"))
        assertTrue(t.contains("gemini-3.6-flash"))
        assertTrue(t.contains("जारी"))
        assertFalse(t.contains("दूसरी कंपनी"))
        // कारण खाली हो तो भी संदेश ठीक
        val u = CoderPick.switchText("groq", "a", "b", "")
        assertTrue(u.contains("मॉडल a") && u.contains("मॉडल b"))
        // शुरू की लाइन (History) में कंपनी + मॉडल
        assertTrue(CoderPick.startText("zai", "glm-4.7-flash").contains("glm-4.7-flash"))
        assertTrue(CoderPick.startText("zai", "glm-4.7-flash").contains("Z.ai"))
    }

    @Test fun allModelsFailedSaysOtherCompaniesAreTriedNext() {
        // 8 दिसंबर 2026 (मालिक): एक कंपनी के सब फेल = काम रुके नहीं, दूसरी कंपनी पर अपने-आप ([CoderHop])
        val t = CoderPick.allFailedText("Groq", listOf("a", "b"))
        assertTrue(t.contains("Groq"))
        assertTrue(t.contains("सारे फ्री मॉडल"))
        assertTrue(t.contains("अपने-आप कोशिश"))
        assertFalse(t.contains("दूसरी कंपनी पर अपने आप नहीं"))
        assertTrue(t.contains("a") && t.contains("b"))
    }

    @Test fun codingAgentUsesTheChoiceAndFallsBackInsideOneCompany() {
        val ai = src("CoderAi.kt")
        // fromPrefs = चुनी कंपनी पहले, नहीं तो पुराना (चिप) रास्ता - पुराना व्यवहार बना रहे
        val from = ai.substringAfter("fun fromPrefs(c: Context): CoderAi?")
        assertTrue(from.substringBefore("fun withChip").contains("CoderPick.chain(c)"))
        assertTrue(from.contains("CoderPick.disarm()"))
        // एक कंपनी के सारे फेल = साफ़ कारण, फिर [CoderHop] अगली कंपनी
        assertTrue(ai.contains("CoderPick.allFailedText(provider.name"))
        assertTrue(ai.contains("val h = hop ?: return chatRetry(system, msgs, media)"))
        assertTrue(ai.contains("it.hop = hop"))
        // सर्वर / मज़बूत मॉडल कभी नहीं (pinned)
        assertTrue(ai.contains("internal fun pinCompany(models: List<String>): CoderAi"))
        assertTrue(ai.substringAfter("internal fun pinCompany").substringBefore("}").contains("pinned = true"))
        assertFalse(ai.contains("OneAi"))
    }

    @Test fun screenHasBothButtonsAroundTheTitle() {
        val a = src("CodingActivity.kt")
        // बाएँ कंपनी, दाएँ मॉडल - headSlot (नाम) के दोनों ओर, वही हेडर पंक्ति
        val row = a.substringAfter("val headRow = LinearLayout(this)")
        assertTrue(row.substringBefore("titles.addView(headRow").contains("addView(companyBtn"))
        assertTrue(row.substringBefore("titles.addView(headRow").contains("addView(headSlot"))
        assertTrue(row.substringBefore("titles.addView(headRow").contains("addView(modelBtn"))
        assertTrue(row.indexOf("addView(companyBtn") < row.indexOf("addView(headSlot"))
        assertTrue(row.indexOf("addView(headSlot") < row.indexOf("addView(modelBtn"))
        // कंपनी नहीं = मॉडल बटन बंद
        assertTrue(a.contains("modelBtn.isEnabled = id.isNotBlank()"))
        // सूचियाँ + सेव
        assertTrue(a.contains("private fun pickCompany()"))
        assertTrue(a.contains("private fun pickModel()"))
        assertTrue(a.contains("CoderPick.setCompany(this, id)"))
        assertTrue(a.contains("CoderPick.setModel(this, m)"))
        // टाइपिंग बॉक्स / माइक / अटैच के पास कुछ नया नहीं (उन्हीं पुरानी लाइनों में बदलाव नहीं)
        assertFalse(a.substringAfter("composer = DKComposer").substringBefore("send.setOnClickListener").contains("companyBtn"))
    }

    @Test fun choiceIsSavedAndUsedForEverySubAgent() {
        val pick = src("CoderPick.kt")
        // सेव (ऐप बंद होकर खुले तो भी) + कंपनी बदलने पर पहला फ्री मॉडल डिफ़ॉल्ट
        assertTrue(pick.contains("private const val P_COMPANY = \"coder_pick_company\""))
        assertTrue(pick.contains("private const val P_MODEL = \"coder_pick_model\""))
        assertTrue(pick.contains("putString(P_COMPANY, v); putString(P_MODEL, first)"))
        // पूरा काम उसी कंपनी के उसी मॉडल से: pinCompany (pinned) = सब सब-एजेंट वही (सब फेल = [CoderHop])
        val pin = pick.substringAfter("val root = CoderAi(")
        assertTrue(pin.substringBefore("return root").contains("root.pinCompany(pl.models)"))
        // सब फेल = 12 मिनट इंतज़ार नहीं (तुरंत अगली कंपनी)
        assertTrue(pin.substringBefore("return root").contains("root.waitOnLimit = false"))
        // मॉडल बदलने की खबर चैट/History में
        assertTrue(pick.contains("CoderAi.onSwitch = { from, to, why ->"))
    }

    @Test fun hopWiring() {
        val pick = src("CoderPick.kt")
        assertTrue(pick.contains("CoderHop.order(id, ALL_COMPANIES) { ready(app, it) }"))
        assertTrue(pick.contains("root.hop = CoderHop.Hop(ids, chains)"))
        // बटन पर नई कंपनी + मॉडल
        assertTrue(pick.contains("putString(P_COMPANY, to); putString(P_MODEL, model.trim())"))
        assertTrue(pick.contains("changed?.invoke()"))
    }
}
