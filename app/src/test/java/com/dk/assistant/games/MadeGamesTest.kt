package com.dk.assistant.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/** 27 दिसंबर 2026 (मालिक: नए खेल बनाना) - योजना, HTML की जाँच, बंद WebView, DK की सही चाल */
class MadeGamesTest {
    private val good = "<!DOCTYPE html><html><head><title>x</title></head><body><canvas id=c></canvas><script>" +
        "window.DKGame={currentPlayer:function(){return 0},winner:function(){return -1},legalMoves:function(){return [{id:'a',label:'A'}]},play:function(id){return true},state:{}};" +
        "/* " + "x".repeat(200) + " */</script></body></html>"

    @Test fun planParsed() {
        val p = MadeGames.parsePlan("जवाब: {\"name\":\"चार-चौक\",\"idea\":\"चार गोटी एक लाइन में\",\"rules\":[\"बारी-बारी\",\"चार मिलाओ\"],\"minPlayers\":2,\"maxPlayers\":9,\"controls\":[\"खाना छुओ\"]}")
        assertNotNull(p)
        assertEquals("चार-चौक", p!!.name)
        assertEquals(2, p.minPlayers)
        assertEquals("4 से ज़्यादा खिलाड़ी नहीं", 4, p.maxPlayers)
        assertTrue(p.text().contains("चार मिलाओ"))
        assertNull(MadeGames.parsePlan("कुछ भी"))
        assertNull("नियम ज़रूरी", MadeGames.parsePlan("{\"name\":\"x\",\"rules\":[]}"))
    }

    @Test fun planPromptCarriesOldPlan() {
        val p = MadeGames.Plan("खेल", "विचार", listOf("नियम"), 2, 2, listOf("छुओ"))
        assertTrue(MadeGames.planPrompt("बड़ा बोर्ड", p).contains("Previous plan"))
        assertTrue(MadeGames.buildPrompt(p).contains("DKGame"))
    }

    @Test fun htmlCheck() {
        assertNull(MadeGames.check(good))
        assertNotNull("DKGame ज़रूरी", MadeGames.check(good.replace("DKGame", "Game")))
        assertNotNull("बाहर की script नहीं", MadeGames.check(good.replace("<title>", "<script src=\"https://cdn.x/a.js\"></script><title>")))
        assertNotNull("fetch नहीं", MadeGames.check(good.replace("return true", "fetch('/x');return true")))
        assertNotNull("iframe नहीं", MadeGames.check(good.replace("<canvas", "<iframe src=a></iframe><canvas")))
        assertNotNull("location नहीं", MadeGames.check(good.replace("return true", "navigator.geolocation.x;return true")))
        assertNotNull("छोटी फ़ाइल", MadeGames.check("<html>DKGame</html>"))
    }

    @Test fun extractHtmlFromReply() {
        assertEquals(good, MadeGames.extractHtml("यह रहा:\n```html\n$good\n```\nधन्यवाद"))
        assertEquals(good, MadeGames.extractHtml("ok $good बस"))
    }

    @Test fun wrapAddsCspAndSeatsFirst() {
        val w = MadeGames.wrap(good, listOf(true, false), Level.HARD)
        val csp = w.indexOf("Content-Security-Policy")
        assertTrue(csp in 0 until w.indexOf("window.DKGame"))
        assertTrue(w.contains("connect-src 'none'"))
        assertTrue(w.contains("default-src 'none'"))
        assertTrue(w.contains("window.DK_SEATS=[true,false]"))
        assertTrue(w.contains("DK_LEVEL=\"HARD\""))
        assertTrue(MadeGames.wrap("<p>x</p>", listOf(true), Level.EASY).contains("<head><meta http-equiv"))
    }

    @Test fun dkPicksOnlyLegalMoves() {
        val moves = listOf("a" to 1.0, "b" to 5.0, "c" to null)
        repeat(50) { assertEquals("कठिन = सबसे अच्छा", "b", MadeGames.pick(moves, Level.HARD, Random(it))) }
        val ids = moves.map { it.first }.toSet()
        repeat(100) { assertTrue(MadeGames.pick(moves, Level.EASY, Random(it)) in ids) }
        repeat(100) { assertTrue(MadeGames.pick(moves, Level.MEDIUM, Random(it)) in ids) }
        assertNull(MadeGames.pick(emptyList(), Level.HARD))
    }

    @Test fun safeIdOnlySafeChars() {
        val id = MadeGames.safeId("साँप ../ Game!", 123456L)
        assertTrue(id.matches(Regex("[a-z0-9_]+")))
    }

    @Test fun sandboxedWebView() {
        val s = File("src/main/java/com/dk/assistant/games/MadeGameActivity.kt").readText()
        assertTrue(s.contains("allowFileAccess = false"))
        assertTrue(s.contains("allowContentAccess = false"))
        assertTrue("हर नेटवर्क माँग बंद", s.contains("403"))
        assertTrue("कैमरा / माइक की इजाज़त नहीं", s.contains("request.deny()"))
        assertEquals("सिर्फ़ एक पुल (DKHost)", 1, Regex("addJavascriptInterface\\(").findAll(s).count())
        assertTrue(s.contains("\"DKHost\""))
        assertTrue(s.contains("MadeGames.pick"))
        val man = File("src/main/AndroidManifest.xml").readText()
        assertTrue(man.contains(".games.MadeGameActivity"))
        val mk = File("src/main/java/com/dk/assistant/games/GameMaking.kt").readText()
        listOf("हाँ, बनाओ", "खेलें", "बदलें", "मिटाएँ", "APK बनाकर install करें").forEach { assertTrue(it, mk.contains(it)) }
        val hub = File("src/main/java/com/dk/assistant/games/GameHubActivity.kt").readText()
        assertTrue(hub.contains("GameMaking.cards(this, list)"))
        // 2 जनवरी 2027 (मालिक: "गेम मोड में Google वाला माइक नहीं, DK STT"): बोलकर लिखना अब भी है, पर DK STT से
        assertTrue(hub.contains("com.dk.assistant.DkMic(") && !hub.contains("ACTION_RECOGNIZE_SPEECH"))
    }

    @Test fun gameApkIsOfflineAndAllHuman() {
        val a = GameApk.assets(good, 3)
        assertTrue(a.getValue("index.html").contains("DK_SEATS=[true,true,true]"))
        assertFalse(a.getValue("index.html").contains("https://"))
    }
}
