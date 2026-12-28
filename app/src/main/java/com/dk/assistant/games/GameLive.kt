package com.dk.assistant.games

import android.content.Context
import com.dk.assistant.DKAccessibilityService
import com.dk.assistant.DKState
import com.dk.assistant.Quiet

/**
 * 27 दिसंबर 2026 (मालिक: "साधारण ऑफ़लाइन TTS की जगह DK की वही आवाज़ जो लाइव बातचीत में है. खेलते हुए DK मुझसे बात करे,
 * मेरी बात सुने और जवाब दे, छोटी-छोटी टिप्पणी करे. DK को हर चाल पर पूरी स्थिति दो. इंटरनेट न हो तो खेल चलता रहे और
 * साफ़ बताओ कि लाइव आवाज़ बंद है").
 *
 * चाल / नियम / पासा हमेशा ऐप का code ([Ludo], [SnakeLadder], [GameDice]) - Live सिर्फ़ बोलता-सुनता है.
 */
object GameLiveRules {
    enum class Route { LIVE, LOCAL, MUTE }

    /** आवाज़ बंद = चुप; इंटरनेट + DK सेवा + Live चल सके = लाइव आवाज़; वरना फ़ोन की आवाज़ और साफ़ सूचना */
    fun route(voiceOn: Boolean, online: Boolean, liveCapable: Boolean): Route = when {
        !voiceOn -> Route.MUTE
        online && liveCapable -> Route.LIVE
        else -> Route.LOCAL
    }

    /** स्क्रीन पर दिखने वाली पंक्ति (null = कुछ नहीं दिखाना) */
    fun banner(r: Route, online: Boolean, connected: Boolean): String? = when (r) {
        Route.MUTE -> null
        Route.LIVE -> if (connected) "DK लाइव आवाज़ में साथ है - बोलकर बात करें" else "DK की लाइव आवाज़ जुड़ रही है…"
        Route.LOCAL -> if (!online) "इंटरनेट नहीं - लाइव आवाज़ बंद है, खेल चलता रहेगा" else "लाइव आवाज़ बंद है (DK सेवा / Live चालू नहीं) - खेल चलता रहेगा"
    }

    fun intro(kind: GameKind, seats: List<Seat>, level: Level): String {
        val who = seats.joinToString("; ") { "${it.name} = " + if (it.human) "human" else "DK (you)" }
        val dk = seats.any { !it.human }
        return "SYSTEM NOTE: GAME MODE ON. The owner just opened ${kind.title} in DK Game Hub on this phone. Players in turn order: $who. " +
            (if (dk) "DK seats play at level ${level.name}. " else "No DK seat in this game - you only watch, cheer and chat; you never take a turn. ") +
            "The APP's code rolls every dice (truly random) and checks every rule; DK's moves are picked by the app from legal moves only. " +
            "Never claim you rolled for or moved a human's piece, never invent positions or dice - use only the GAME UPDATE notes. " +
            "After every move you get a 'GAME UPDATE' with the full board. If it ends with SPEAK, react in ONE short warm sentence " +
            "in the owner's language (max 14 words, no list, no numbers read twice). If it ends with SILENT, stay quiet. " +
            FRIEND +
            "If the owner talks to you during the game, listen and answer briefly and naturally, then let the game continue. Say a short hello now."
    }

    /**
     * 28 दिसंबर 2026 (मालिक: "खेलते हुए बोलते हुए बात भी करती रहे - कितना आया आपका, कितना आया मेरा, घटा तो... मज़े ले-लेकर जैसे
     * एक दोस्त खेलता है; बीच-बीच में बातें, गोटी कितनी आगे - सब बताती रहे"): दोस्त वाला अंदाज़ (सिर्फ़ Live में).
     */
    const val FRIEND = "PLAY LIKE A FUN FRIEND sitting next to him: on every SPEAK say whose roll it was and the number in a natural way " +
        "(आपका 5 आया! / मेरा 6 आया, अब देखो!), and where that token or piece is now when it matters (घर से निकली, 40 पर पहुँची, सीढ़ी चढ़े). " +
        "Have fun: cheer his 6, ladders and captures; tease him gently and kindly when he gets a 1, a snake bite (घट गया!) or loses a token; " +
        "be a happy show-off when you do well and a good sport when you do badly. Every 3 or 4 turns add one tiny friendly chat line or question " +
        "(not about the rules). Never repeat the same phrase twice in a row. "

    /** Live में हर चाल पर बोलो (दोस्त की तरह हर अंक बताओ); फ़ोन की साधारण आवाज़ में पहले जैसा - सिर्फ़ ख़ास चाल पर */
    fun speakNow(r: Route, speak: Boolean): Boolean = speak || r == Route.LIVE

    /** हर चाल के बाद पूरी हालत */
    fun update(kind: GameKind, seats: List<Seat>, board: String, event: String, nextTurn: String?, speak: Boolean): String =
        "SYSTEM NOTE: GAME UPDATE (${kind.title}). Event: $event. Board: $board. " +
            (nextTurn?.let { "Next turn: $it. " } ?: "") +
            "Players: " + seats.joinToString(", ") { it.name + if (it.human) " (human)" else " (DK)" } + ". " +
            if (speak) "SPEAK" else "SILENT"

    fun end(winner: String, places: String): String =
        "SYSTEM NOTE: GAME OVER. Winner: $winner. Places: $places. Celebrate the winner warmly in one or two short sentences " +
            "and ask if they want to play again. Then GAME MODE OFF - talk normally."

    /** Ludo की पूरी हालत (हर रंग की हर गोटी) */
    fun ludoBoard(s: Ludo.State, seatName: (Int) -> String): String = s.colors.mapIndexed { i, c ->
        seatName(i) + " [" + Ludo.NAMES[c] + "]: " + (0 until 4).joinToString(", ") { t ->
            val p = s.pos[c][t]
            "token ${t + 1} " + when {
                p == Ludo.YARD -> "in yard"
                p == Ludo.HOME -> "reached home"
                p > Ludo.LAST_MAIN -> "home lane ${p - Ludo.LAST_MAIN}/5"
                else -> "step $p of 50" + if (Ludo.abs(c, p)?.let { it in Ludo.SAFE } == true) " (safe)" else ""
            }
        }
    }.joinToString(" | ")

    fun snakeBoard(pos: IntArray, seatName: (Int) -> String): String =
        pos.indices.joinToString(" | ") { seatName(it) + ": " + if (pos[it] <= 0) "not on board" else "square ${pos[it]}" }
}

/** Live से जोड़ने वाला हिस्सा (Android). [say] = स्क्रीन वाली हिंदी पंक्ति; [note] = Live के लिए पूरी हालत */
class GameTalk(private val c: Context, private val onBanner: (String?) -> Unit) {
    private val local = GameVoice(c)
    private var startedLive = false
    var route = GameLiveRules.Route.MUTE; private set

    private fun svc(): DKAccessibilityService? = DKAccessibilityService.instance

    private fun liveCapable(): Boolean = try { svc()?.let { it.liveReady() && !it.callBusy() } == true } catch (e: Exception) { Quiet.note(e); false }

    private fun online(): Boolean = try { com.dk.assistant.NetProbe.online(c) } catch (e: Exception) { Quiet.note(e); false }

    private fun connected(): Boolean = try { svc()?.gemLive?.canTalk() == true } catch (e: Exception) { Quiet.note(e); false }

    /** खेल शुरू / आवाज़ चालू: रास्ता चुनो, ज़रूरत हो तो Live चालू करो और परिचय भेजो */
    fun begin(intro: String) {
        val on = online()
        route = GameLiveRules.route(GameVoice.on(c), on, liveCapable())
        if (route == GameLiveRules.Route.LIVE) {
            val s = svc()
            if (s != null && !DKState.live) { try { s.startLive(); startedLive = true } catch (e: Exception) { Quiet.note(e) } }
            sendWhenReady(intro, 20_000L)
        }
        onBanner(GameLiveRules.banner(route, on, connected()))
    }

    private val ui = android.os.Handler(android.os.Looper.getMainLooper())

    /** Live जुड़ने तक रुककर भेजो (जुड़ गया = पट्टी बदलो) */
    private fun sendWhenReady(note: String, waitMs: Long) {
        val until = System.currentTimeMillis() + waitMs
        fun tryNow() {
            if (route != GameLiveRules.Route.LIVE) return
            if (connected()) {
                try { svc()?.gemLive?.visionNote(note, evidence = false) } catch (e: Exception) { Quiet.note(e) }
                onBanner(GameLiveRules.banner(route, true, true))
            } else if (System.currentTimeMillis() < until) ui.postDelayed({ tryNow() }, 700)
            else { route = GameLiveRules.Route.LOCAL; onBanner(GameLiveRules.banner(route, online(), false)) }
        }
        tryNow()
    }

    /**
     * एक चाल के बाद: Live = पूरी हालत (बोले तो छोटी टिप्पणी); बिना Live = फ़ोन की आवाज़ में [line] (सिर्फ़ [speak] पर).
     */
    fun moved(line: String, note: String, speak: Boolean) {
        when (route) {
            GameLiveRules.Route.LIVE -> if (connected()) {
                try { svc()?.gemLive?.visionNote(note, evidence = false) } catch (e: Exception) { Quiet.note(e) }
            } else {
                // बीच में इंटरनेट / Live गया = खेल चलता रहे, साफ़ बताओ
                route = GameLiveRules.Route.LOCAL
                onBanner(GameLiveRules.banner(route, online(), false))
                if (speak) local.say(line)
            }
            GameLiveRules.Route.LOCAL -> if (speak) local.say(line)
            GameLiveRules.Route.MUTE -> Unit
        }
    }

    fun voiceChanged(intro: String) {
        if (!GameVoice.on(c)) { local.stop(); endLive(); route = GameLiveRules.Route.MUTE; onBanner(null) } else begin(intro)
    }

    private fun endLive() {
        if (!startedLive) return
        startedLive = false
        try { svc()?.stopLive("खेल बंद", quiet = true) } catch (e: Exception) { Quiet.note(e) }
    }

    fun close() { ui.removeCallbacksAndMessages(null); local.shutdown(); endLive() }
}
