package com.dk.assistant

import com.dk.assistant.connect.ConnectorHelp
import com.dk.assistant.connect.GKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 9 दिसंबर 2026 (मालिक): "कनेक्टर पर सिर्फ़ Drive वाला ईमेल दिखता है, 'DKAI wants additional access', दूसरा खाता नहीं चुन सकते".
 * जड़: ConnectorsActivity.googleConnect -> GoogleAuth.request(d.scopes) बिना खाते के = Play services पिछला खाता लेकर उसी में नई इजाज़त.
 * अब: हर कनेक्टर पर पहले खाता-चुनने वाला popup, फिर उसी ईमेल पर इजाज़त; हर कनेक्टर का ईमेल / token अलग.
 * साथ में DK को कनेक्टर जोड़ने की गाइड ([ConnectorHelp]).
 */
class ConnectorAccountsTest {
    private fun src(f: String) = listOf(File("src/main/java/com/dk/assistant/$f"), File("app/src/main/java/com/dk/assistant/$f"))
        .first { it.exists() }.readText()

    @Test fun keysArePerConnector() {
        val ids = listOf("drive", "gmail", "youtube", "calendar")
        for (f in listOf(GKeys::account, GKeys::token, GKeys::time)) {
            val keys = ids.map { f(it) }
            assertEquals("हर कनेक्टर की अपनी key", ids.size, keys.toSet().size)
            ids.forEach { id -> assertTrue(keys[ids.indexOf(id)].endsWith(id)) }
        }
        assertNotEquals(GKeys.account("drive"), GKeys.token("drive"))
    }

    @Test fun tokenFreshness() {
        val t0 = 1_000_000L
        assertTrue(GKeys.fresh(t0, t0 + 60_000))
        assertFalse("50 मिनट बाद नया", GKeys.fresh(t0, t0 + GKeys.TOKEN_LIFE_MS))
        assertFalse("कभी सहेजा नहीं", GKeys.fresh(0L, t0))
        assertFalse("घड़ी पीछे गई", GKeys.fresh(t0, t0 - 1))
    }

    @Test fun connectorScreenPicksAccountFirst() {
        val a = src("connect/ConnectorsActivity.kt")
        val connect = a.substringAfter("private fun googleConnect(d: ConnectorDef)").substringBefore("private fun authorizeFor")
        assertTrue("पहले खाता popup", connect.contains("googlePick.launch(GoogleAuth.connectorPickIntent("))
        assertFalse("सीधी इजाज़त नहीं", connect.contains("getAuthorizationClient"))
        assertTrue("चुने ईमेल पर इजाज़त", a.contains("GoogleAuth.request(d.scopes, email)"))
        assertFalse("बिना खाते वाली पुरानी कॉल नहीं", a.contains("GoogleAuth.request(d.scopes))"))
        assertTrue(a.contains("ConnectorStore.setGoogle(this, d.id, email, token)"))
        for (w in listOf("\"अकाउंट बदलो\"", "\"डिस्कनेक्ट\"", "\"जुड़ा खाता\"")) assertTrue(w, a.contains(w))
        assertTrue("डिस्कनेक्ट = सिर्फ़ यही कनेक्टर", a.contains("ConnectorStore.clearGoogle(this, d.id)") && a.contains("ConnectorStore.clearGoogle(this, r.id)"))
    }

    @Test fun pickerHasNoPreselectedAccount() {
        val g = src("connect/GoogleAuth.kt")
        assertTrue(g.contains("fun connectorPickIntent(title: String): android.content.Intent = chooseAccountIntent(null, title)"))
        assertTrue("एक खाता हो तब भी popup", g.contains("arrayOf(GOOGLE_TYPE),\n        true,"))
    }

    @Test fun runnerUsesEachConnectorsOwnAccount() {
        val r = src("connect/ConnectorRunner.kt")
        assertTrue(r.contains("GoogleAuth.tokenBlocking(c, scopes, ConnectorStore.googleAccount(c, id).ifBlank { null })"))
        assertTrue(r.contains("ConnectorStore.googleToken(c, d.id) ?:"))
        val calls = Regex("""gTokenFor\(c, [^\n]*""").findAll(r).map { it.value }.toList()
        assertEquals("3 token-कॉल", 3, calls.size)
        calls.forEach { assertTrue("हर token-कॉल में कनेक्टर id: $it", it.contains(", d.id)") || it.contains(", Catalog.YOUTUBE.id)")) }
        val s = src("connect/ConnectorStore.kt")
        assertTrue("token Keystore से बंद", s.contains("setSecret(c, GKeys.token(id), token)"))
    }

    @Test fun helpOnlyForConnectorQuestions() {
        for (q in listOf("कनेक्टर नहीं जुड़ रहा", "Google hasn't verified this app आ रहा है", "Access blocked लिखा आ रहा",
            "unsafe वाला लिंक नहीं दिख रहा", "YouTube दूसरे ईमेल से जोड़ना है", "gmail login नहीं हो रहा", "Drive का अकाउंट बदलना है"))
            assertTrue(q, ConnectorHelp.asks(q))
        for (q in listOf("", "आज मौसम कैसा है", "मेरे नए मेल पढ़ो", "wifi कनेक्ट करो", "एक गाना सुनाओ", "Drive में बिल ढूँढो"))
            assertFalse(q, ConnectorHelp.asks(q))
        assertTrue(DkSelf.forQuestion("कनेक्टर नहीं जुड़ रहा").contains("CONNECTOR HELP"))
        assertEquals("", DkSelf.forQuestion("आज मौसम कैसा है"))
    }

    @Test fun guideHasEveryStep() {
        val g = ConnectorHelp.GUIDE
        for (w in listOf("Google hasn't verified this app", "Advanced", "Go to DKAI (unsafe)", "View your YouTube account", "Continue / Allow",
            "Add another account", "अकाउंट बदलो", "डिस्कनेक्ट", "Access blocked", "टिक", "दोबारा जोड़ो", "नीचे स्क्रॉल",
            "सिर्फ़ वही अनुमतियाँ", "भरोसेमंद", "(1, 2, 3)"))
            assertTrue(w, g.contains(w))
        assertTrue(LiveConnect.features(false, emptyList(), false).contains(g))
        assertTrue(src("GeminiLiveSetup.kt").contains("CONNECTOR HELP: call it when the user says a connector"))
    }
}
