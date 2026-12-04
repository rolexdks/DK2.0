package com.dk.assistant

import com.dk.assistant.agent.core.AppAgent
import com.dk.assistant.agent.core.Box
import com.dk.assistant.agent.core.PlayInstall
import com.dk.assistant.agent.core.ScreenObservation
import com.dk.assistant.agent.core.UiElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 4 दिसंबर 2026 (मालिक: "पूरा वाक्य खोज-बॉक्स में गया, कार्ट में कुछ नहीं जुड़ा", "इंस्टॉल हो रहा है कहा, हुआ नहीं").
 * चीज़ों के नाम नकली / बदलते हुए - कोई तय नाम नहीं.
 */
class ShopRouteProofTest {
    private val wake = listOf("dk", "डीके")

    @Test fun cartCommandNeverSearchesLocally() {
        for (item in listOf("अल्फ़ा पेय", "बीटा बिस्कुट", "गामा 1 किलो")) {
            for (s in listOf("DK Blinkit खोलो और $item सर्च करके कार्ट में जोड़ो", "Zepto खोलो और $item सर्च करके कार्ट में ऐड करो",
                    "Blinkit में $item सर्च करो और कार्ट में जोड़ो", "ब्लिंकिट पर $item सर्च करके कार्ट में डालो", "Zepto पर $item सर्च करके मँगाओ")) {
                val sp = LocalRouter.split(s, wake, "")
                val t = sp.local?.action?.toString().orEmpty()
                assertFalse("$s -> $t (खोज फ़ोन पर नहीं)", t.contains("shop_search") || t.contains("app_search"))
                assertNotNull("$s -> बाकी काम AI एजेंट को", sp.rest)
            }
        }
    }

    @Test fun openStaysInstantForCartCommand() {
        val sp = LocalRouter.split("Blinkit खोलो और कुछ भी सर्च करके कार्ट में जोड़ो", wake, "")
        assertEquals("open_app", sp.local?.action?.optString("type"))
    }

    @Test fun plainSearchAndSimpleCommandsUnchanged() {
        assertEquals("shop_search", LocalRouter.route("Blinkit पर दूध सर्च करो", wake, "")?.action?.optString("type"))
        assertNotNull(LocalRouter.route("WhatsApp खोलो", wake, ""))
        assertNotNull(LocalRouter.route("होम स्क्रीन पर जाओ", wake, ""))
    }

    @Test fun followUpCodGoesToAgent() {
        assertNull("\"अब इसे COD से प्रोसेस करो\" = उसी स्क्रीन से एजेंट", LocalRouter.route("अब इसे COD से प्रोसेस करो", wake, ""))
        assertTrue(AppAgent.followUp("अब इसे COD से प्रोसेस करो"))
    }

    @Test fun searchTermCheck() {
        val goal = "Blinkit खोलो और अल्फ़ा पेय सर्च करके कार्ट में जोड़ो"
        assertTrue(AppAgent.queryOk("alpha drink", goal))
        assertFalse("पूरा वाक्य", AppAgent.queryOk(goal, goal))
        assertFalse("आदेश-शब्द", AppAgent.queryOk("अल्फ़ा पेय कार्ट जोड़ो", goal))
        assertFalse("खाली", AppAgent.queryOk("", goal))
        assertEquals("alpha drink", AppAgent.fixTyped("अल्फ़ा पेय सर्च करके कार्ट में जोड़ो", goal, "alpha drink"))
        assertNull("सही शब्द = कुछ नहीं बदलना", AppAgent.fixTyped("alpha drink", goal, "alpha drink"))
    }

    @Test fun intentAltsParsed() {
        val i = AppAgent.parseIntent("{\"app\":\"X\",\"goal\":\"g\",\"query\":\"alpha drink\",\"alts\":[\"alpha\",\"alpha drink\",\"a b\",\"c\"],\"steps\":[],\"risky\":[],\"ask\":\"\"}")!!
        assertEquals("alpha drink", i.query)
        assertEquals(listOf("alpha", "a b"), i.alts)
        assertTrue(AppAgent.intentNote(i).contains("search again with"))
    }

    @Test fun promptsHaveNoFixedItemNames() {
        val p = AppAgent.intentPrompt("x") + AppAgent.LOOP_RULE
        for (w in listOf("Diet Coke", "Campa", "coffee", "₹50", "₹30")) assertFalse(w, p.contains(w, ignoreCase = true))
    }

    private fun el(id: Int, text: String, top: Int, enabled: Boolean = true) = UiElement(id, text = text, clickable = true, enabled = enabled, bounds = Box(0, top, 500, top + 100))

    @Test fun playStoreAccountOrPaymentStops() {
        val obs = ScreenObservation(1, PlayInstall.VENDING, listOf(el(1, "Choose an account", 300), el(2, "Continue", 900)))
        val s = PlayInstall.step(obs, "alpha app", tapped = true)
        assertTrue("$s", s is PlayInstall.Step.NeedUser)
        val pay = ScreenObservation(2, PlayInstall.VENDING, listOf(el(1, "Add payment method", 300), el(2, "Accept", 900)))
        assertTrue(PlayInstall.step(pay, "alpha app", tapped = true) is PlayInstall.Step.NeedUser)
    }

    @Test fun playStoreOpenMeansInstalled() {
        val obs = ScreenObservation(3, PlayInstall.VENDING, listOf(el(1, "Alpha App", 300), el(2, "Open", 450)))
        val s = PlayInstall.step(obs, "alpha app", tapped = true)
        assertTrue("$s", s is PlayInstall.Step.Installed)
        assertTrue(PlayInstall.describe(obs).contains("Alpha App"))
        assertTrue(PlayInstall.sig(obs) != PlayInstall.sig(ScreenObservation(4, PlayInstall.VENDING, listOf(el(1, "Alpha App", 300), el(2, "Install", 450)))))
    }
}
