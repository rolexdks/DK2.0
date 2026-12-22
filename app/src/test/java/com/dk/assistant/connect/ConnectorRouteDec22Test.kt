package com.dk.assistant.connect

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 22 दिसंबर 2026: जुड़े कनेक्टर की बात = सीधे कनेक्टर (बातचीत / ऐप खोलना नहीं), Accessibility बंद हो तब भी */
class ConnectorRouteDec22Test {
    private val on = setOf("gmail", "calendar", "drive")

    @Test fun mailAndCalendarGoToConnector() {
        assertEquals("gmail", ConnectorRoute.pickPure("मेरे मेल चेक करो", on))
        assertEquals("gmail", ConnectorRoute.pickPure("राहुल को ईमेल भेजो कि मीटिंग कल है", on))
        assertEquals("gmail", ConnectorRoute.pickPure("जीमेल में ड्राफ्ट सेव करो", on))
        assertEquals("calendar", ConnectorRoute.pickPure("कल कैलेंडर में क्या है", on))
        assertEquals("drive", ConnectorRoute.pickPure("ड्राइव में रिपोर्ट ढूंढो", on))
    }

    @Test fun notConnectedOrNotAboutItStaysOld() {
        assertNull(ConnectorRoute.pickPure("मेरे टास्क दिखाओ", on))           // tasks जुड़ा नहीं
        assertNull(ConnectorRoute.pickPure("व्हाट्सऐप पर मैसेज भेजो", on))
        assertNull(ConnectorRoute.pickPure("कुंभ मेला कब है", on))
        assertNull(ConnectorRoute.pickPure("ड्राइवर को कॉल करो", on))
        assertNull(ConnectorRoute.pickPure("मेल भेजो", emptySet()))
    }

    @Test fun openingTheAppItselfStaysApp() {
        assertNull(ConnectorRoute.pickPure("जीमेल ऐप खोलो", on))
        assertNull(ConnectorRoute.pickPure("gmail खोलो", on))
        assertEquals("gmail", ConnectorRoute.pickPure("जीमेल खोलकर नया मेल पढ़ो", on))
    }

    @Test fun mcpShoppingByHindiName() {
        val mcp = mapOf("mcp_1" to "Zepto https://mcp.zepto.co.in/mcp", "mcp_2" to "Swiggy Instamart https://mcp.swiggy.com/im")
        assertEquals("mcp_1", ConnectorRoute.pickPure("ज़ेप्टो से दूध मँगाओ", emptySet(), mcp))
        assertEquals("mcp_2", ConnectorRoute.pickPure("इंस्टामार्ट पर अंडे सर्च करो", emptySet(), mcp))
        assertNull(ConnectorRoute.pickPure("ज़ोमैटो से पिज़्ज़ा मँगाओ", emptySet(), mcp))
    }

    @Test fun shortYesAfterConnectorAskStaysOnIt() {
        val now = 1_000_000L
        assertEquals("gmail", ConnectorRoute.followUpPure("हाँ भेज दो", "gmail", now - 5_000, now))
        assertNull(ConnectorRoute.followUpPure("हाँ भेज दो", "gmail", now - ConnectorRoute.FOLLOW_MS - 1, now))
        assertNull(ConnectorRoute.followUpPure("ठीक है अब यूट्यूब पर गाना चलाओ प्लीज़", "gmail", now - 5_000, now))
        assertNull(ConnectorRoute.followUpPure("हाँ", "", now, now))
    }

    @Test fun notesTellAgentNotToOpenApp() {
        val n = ConnectorRoute.note("gmail")
        assertTrue(n.contains("\"connector\":\"gmail\""))
        assertTrue(n.contains("Do NOT open the app"))
        assertEquals("", ConnectorRoute.chatLinePure(emptyList(), emptyList()))
        assertTrue(ConnectorRoute.chatLinePure(listOf("gmail"), listOf("Zepto")).contains("[SCREEN]"))
    }

    @Test fun chatRunsOnlyConnectorActions() {
        val a = JSONArray().put(JSONObject().put("type", "connector").put("connector", "gmail").put("action", "search"))
            .put(JSONObject().put("type", "open_app").put("app", "Gmail"))
            .put(JSONObject().put("type", "ask").put("question", "भेज दूँ?"))
        val ran = mutableListOf<String>()
        val out = ConnectorChat.runActions(a) { ran += it.optString("action"); "OK: 3 mails" }
        assertEquals(listOf("search"), ran)
        assertTrue(out.contains("OK: 3 mails"))
        assertTrue(out.contains("STEP_FAILED"))
        assertEquals("", ConnectorChat.runActions(JSONArray()) { "x" })
        val r = JSONObject().put("say", "ड्राफ्ट तैयार है।").put("actions", JSONArray().put(JSONObject().put("type", "ask").put("question", "भेज दूँ?")))
        assertTrue(ConnectorChat.asks(r))
        assertEquals("ड्राफ्ट तैयार है। भेज दूँ?", ConnectorChat.askText(r))
        assertFalse(ConnectorChat.asks(JSONObject().put("say", "x")))
    }

    @Test fun orderToolsAreAskFirst() {
        val res = JSONObject().put("tools", JSONArray()
            .put(JSONObject().put("name", "place_order")).put(JSONObject().put("name", "checkout_cart"))
            .put(JSONObject().put("name", "search_products")))
        val t = Mcp.tools(res).associate { it.name to it.risky }
        assertTrue(t["place_order"]!!); assertTrue(t["checkout_cart"]!!); assertFalse(t["search_products"]!!)
    }
}
