package com.dk.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 21 दिसंबर 2026 (मालिक): कोडिंग एजेंट - कस्टम → कंपनियाँ → उसी कंपनी के मॉडल; कस्टम API की 10 वाली सीमा हटी */
class CustomCompanyPickDec21Test {
    private fun src(name: String) = listOf(File("src/main/java/com/dk/assistant/$name"), File("app/src/main/java/com/dk/assistant/$name"))
        .first { it.exists() }.readText()

    private fun s(id: String, name: String, base: String, model: String) = CustomApi.Setup(id, name, base, "k-$id", model)
    private val list = listOf(
        s("a1", "Alpha", "https://api.alpha.com/v1", "same-model"),
        s("b1", "Beta", "https://beta.ai/v1", "beta-coder"),
        s("a2", "Alpha", "https://api.alpha.com/v1", "alpha-big"),
        s("b2", "Beta", "https://beta.ai/v1", "same-model"),
    )

    @Test fun groupsByCompany_inSavedOrder() {
        val cos = CustomApi.companies(list)
        assertEquals(listOf("Alpha", "Beta"), cos.map { it.title })
        assertEquals(listOf("same-model", "alpha-big"), cos[0].models)
        assertEquals(listOf("beta-coder", "same-model"), cos[1].models)
        assertEquals("beta.ai", cos[1].host)
    }

    @Test fun onlyThatCompanysModels_blankOrGoneMeansAll() {
        val beta = CustomApi.companies(list)[1].key
        assertEquals(listOf("b1", "b2"), CustomApi.ofCompany(list, beta).map { it.id })
        assertEquals(list, CustomApi.ofCompany(list, ""))
        assertEquals(list, CustomApi.ofCompany(list, "हटी|कंपनी"))
    }

    @Test fun chosenCompanyFirst_restStayAsFallback() {
        val beta = CustomApi.companies(list)[1].key
        val o = CoderPick.customOrder(list, "same-model", beta)
        assertEquals("b2", o.first().id)                 // उसी नाम का मॉडल, पर चुनी कंपनी वाला
        assertEquals(list.size, o.size)                   // बाकी सब fallback में
        assertEquals("a1", CoderPick.customOrder(list, "same-model").first().id)   // कंपनी न चुनी = पहले जैसा
    }

    @Test fun noLimitOnCustomApi() {
        var l = emptyList<CustomApi.Meta>()
        for (i in 1..50) l = CustomApi.add(l, CustomApi.Meta("id$i", "n$i", "https://x$i.com/v1", "m$i"))
        assertEquals(50, l.size)
        assertEquals(50, CustomApi.parse(CustomApi.encode(l)).size)
    }

    @Test fun wiredIntoCodingScreen() {
        val a = src("CodingActivity.kt")
        assertTrue(a.contains("if (id == CoderPick.CUSTOM && CoderPick.customReady(this)) { pickCustomCompany(); return@setItems }"))
        assertTrue(a.contains("CoderPick.setCustomCompany(this, co.key)"))
        val p = src("CoderPick.kt")
        assertTrue(p.contains("CustomApi.ofCompany(CustomApi.setups(c, ApiScopes.CODER), customCompany(c))"))
        assertTrue(p.contains("customOrder(CustomApi.runOrder(list, null, CustomApi::cooling), chosen, customCompany(c))"))
    }
}
