package com.dk.assistant.games

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 28 दिसंबर 2026: "DK चलो गेम खेलते हैं" -> हब, पूछना, खेल शुरू, दोस्त जैसी बातें */
class GameVoiceFlowDec28Test {
    private fun src(p: String) = java.io.File("src/main/java/com/dk/assistant/$p").readText()

    @Test fun gameWordsUnderstood() {
        assertEquals(GameKind.LUDO, GameVoiceFlow.kindOf("लूडो"))
        assertEquals(GameKind.LUDO, GameVoiceFlow.kindOf("Ludo"))
        assertEquals(GameKind.SNAKE, GameVoiceFlow.kindOf("साँप सीढ़ी"))
        assertEquals(GameKind.SNAKE, GameVoiceFlow.kindOf("snake and ladder"))
        assertEquals(GameKind.TTT, GameVoiceFlow.kindOf("tic tac toe"))
        assertEquals(GameKind.TTT, GameVoiceFlow.kindOf("शून्य-काटा"))
        assertEquals(GameKind.TTT, GameVoiceFlow.kindOf("ttt"))
        assertNull(GameVoiceFlow.kindOf("chess"))
        assertNull(GameVoiceFlow.kindOf(""))
        assertEquals(Level.EASY, GameVoiceFlow.levelOf("आसान"))
        assertEquals(Level.HARD, GameVoiceFlow.levelOf("hard"))
        assertEquals(Level.MEDIUM, GameVoiceFlow.levelOf(null))
    }

    @Test fun planSeats() {
        val p = GameVoiceFlow.plan(JSONObject("""{"game":"ludo","players":4,"dk_players":2,"names":"Rahul, Amit","level":"कठिन"}"""))!!
        assertEquals(GameKind.LUDO, p.kind); assertEquals(4, p.seats); assertEquals(Level.HARD, p.level)
        assertEquals(listOf(false, false, true, true), p.dk)
        assertEquals(listOf("Rahul", "Amit", "", ""), p.names)
        // पहली कुर्सी हमेशा मालिक; सीमा के अंदर
        val q = GameVoiceFlow.plan(JSONObject("""{"game":"snake","players":9,"dk_players":9}"""))!!
        assertEquals(4, q.seats); assertFalse(q.dk[0]); assertEquals(3, q.dk.count { it })
        val t = GameVoiceFlow.plan(JSONObject("""{"game":"ttt","players":4}"""))!!
        assertEquals(2, t.seats); assertEquals(listOf(false, true), t.dk)
        val f = GameVoiceFlow.plan(JSONObject("""{"game":"ludo","players":2,"dk_players":0,"names":"कोई भी"}"""))!!
        assertEquals(listOf(false, false), f.dk); assertEquals(listOf("", ""), f.names)
        assertNull(GameVoiceFlow.plan(JSONObject("""{"players":2}""")))
        assertTrue(GameVoiceFlow.startedNote(p).contains("Rahul (human)"))
    }

    @Test fun hubGuideAsksEverySetting() {
        val g = GameVoiceFlow.HUB_GUIDE
        for (w in listOf("Ludo", "साँप-सीढ़ी", "शून्य-काटा", "how many players", "names", "आसान", "ONE short question", "play_game start")) assertTrue(w, g.contains(w))
        assertTrue(GameVoiceFlow.HUB_OPENED.contains(g))
    }

    @Test fun phoneTaskRequestParsed() {
        // सीधी बात = हब
        for (r in listOf("चलो गेम खेलते हैं", "लूडो खेलें", "let's play a game", "साँप सीढ़ी खेलना है"))
            assertEquals(r, "hub", GameVoiceFlow.parseRequest(r)!!.optString("action"))
        // खेलना नहीं = phone_task पहले जैसा
        for (r in listOf("YouTube खोलो", "एक लूडो गेम बनाओ", "make a snake game", "गेम का वीडियो चलाओ", "Ludo King download करो", ""))
            assertNull(r, GameVoiceFlow.parseRequest(r))
        val a = GameVoiceFlow.parseRequest("play_game start game=ludo players=4 dk_players=2 names=Ravi Kumar, Amit level=hard")!!
        assertEquals("start", a.optString("action")); assertEquals("ludo", a.optString("game"))
        assertEquals(4, a.optInt("players")); assertEquals(2, a.optInt("dk_players")); assertEquals("hard", a.optString("level"))
        val p = GameVoiceFlow.plan(a)!!
        assertEquals(listOf("Ravi Kumar", "Amit", "", ""), p.names); assertEquals(Level.HARD, p.level)
        assertEquals("hub", GameVoiceFlow.parseRequest("play_game hub")!!.optString("action"))
        // DK ने गाइड वाला नमूना ही भेज दिया
        assertEquals(GameKind.SNAKE, GameVoiceFlow.plan(GameVoiceFlow.parseRequest("play_game start game=snake players=3 dk_players=1 names= level=easy")!!)!!.kind)
    }

    @Test fun wiredWithoutGrowingLiveTools() {
        assertTrue(src("GeminiLiveTools.kt").contains("GameVoiceFlow.fromRequest(svc, args.optString(\"request\")) ?: phoneTask("))
        assertTrue(src("LiveConnect.kt").contains("play_game hub"))
        assertTrue(GameVoiceFlow.HUB_GUIDE.contains("phone_task"))
        // हाथ से हब खोला + Live जुड़ा = DK को उसी समय पता
        assertTrue(src("games/GameHubActivity.kt").contains("GameVoiceFlow.HUB_OPENED"))
    }

    @Test fun friendlyBanterOnLiveOnly() {
        assertTrue(GameLiveRules.speakNow(GameLiveRules.Route.LIVE, false))
        assertFalse(GameLiveRules.speakNow(GameLiveRules.Route.LOCAL, false))
        assertFalse(GameLiveRules.speakNow(GameLiveRules.Route.MUTE, false))
        assertTrue(GameLiveRules.speakNow(GameLiveRules.Route.LOCAL, true))
        val intro = GameLiveRules.intro(GameKind.LUDO, SeatPlan.seats(GameKind.LUDO, 2, listOf("Ravi"), listOf(false, true)), Level.MEDIUM)
        for (w in listOf("FUN FRIEND", "आपका 5 आया", "मेरा 6 आया", "घट गया", "Every 3 or 4 turns")) assertTrue(w, intro.contains(w))
        assertTrue(src("games/GamePlayActivity.kt").contains("GameLiveRules.speakNow(talk.route, speak)"))
    }
}
