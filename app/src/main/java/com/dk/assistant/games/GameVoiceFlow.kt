package com.dk.assistant.games

import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject

/**
 * 28 दिसंबर 2026 (मालिक: "DK लाइव कनेक्ट हो और बोलें 'DK चलो गेम खेलते हैं' तो DK गेम हब खोलकर पूछे - लूडो खेलें या साँप-सीढ़ी
 * या जो भी गेम हो; बोलें तो वही गेम खोल दे; कितने लोग, जो-जो सेटिंग हैं सब बोलकर पूछे; फिर खेलते हुए बात भी करती रहे").
 *
 * Live का नया tool नहीं (tools की सीमा, LiveDietDec06Test) - CORE वाले phone_task के request से ([parseRequest]):
 *  - action=hub   -> Game Hub स्क्रीन पर, और DK को बताया जाता है कि अब एक-एक करके क्या पूछना है ([HUB_GUIDE]).
 *  - action=start -> खेल सीधे शुरू (वही [GamePlayActivity], वही नियम / पासा ऐप का). फिर खेल की स्क्रीन ([GameTalk]) हर चाल
 *    पर DK को पूरी हालत भेजती है - DK दोस्त की तरह हर अंक बताती, मज़े लेती, बीच-बीच में बात करती है.
 * Pure हिस्सा ([plan], [parseRequest], [wantsPlay], [startedNote]) JVM test में.
 */
object GameVoiceFlow {
    const val NAME = "play_game"

    /** Live का एक-एक सवाल - जो मालिक पहले ही बोल चुका, वह दोबारा नहीं */
    const val HUB_GUIDE = "Game Hub is open on screen now. Talk like a fun friend, ONE short question at a time, in his language, " +
        "and skip anything he already said: 1) which game - Ludo, साँप-सीढ़ी (Snake & Ladder) or शून्य-काटा (Tic-Tac-Toe); " +
        "2) how many players (Ludo / साँप-सीढ़ी 2 to 4, शून्य-काटा always 2); 3) with DK or with friends - how many of them are DK; " +
        "4) the friends' names (optional, he can say 'कोई भी'); 5) DK's level - आसान, मध्यम or कठिन (only if DK plays; default मध्यम). " +
        "Then call phone_task with request 'play_game start game=ludo|snake|ttt players=N dk_players=N names=A, B level=easy|medium|hard' " +
        "(what he chose). Never start before he picked the game."

    data class Plan(val kind: GameKind, val seats: Int, val names: List<String>, val dk: List<Boolean>, val level: Level)

    /** मालिक के शब्द -> खेल ("लूडो", "snake", "साँप सीढ़ी", "tic tac toe", "शून्य काटा"...) */
    fun kindOf(s: String?): GameKind? {
        val t = (s ?: "").lowercase().replace(Regex("[\\s_\\-]+"), "")
        return when {
            t.isEmpty() -> null
            t.contains("ludo") || t.contains("लूडो") || t.contains("लुडो") -> GameKind.LUDO
            t.contains("snake") || t.contains("ladder") || t.contains("साँप") || t.contains("सांप") || t.contains("सीढ़ी") || t.contains("सीढी") -> GameKind.SNAKE
            t.contains("tictac") || t.contains("ttt") || t.contains("शून्य") || t.contains("काटा") || t.contains("zerokata") || t.contains("crosszero") -> GameKind.TTT
            else -> GameKind.of(t)
        }
    }

    fun levelOf(s: String?): Level {
        val t = (s ?: "").lowercase()
        return when {
            t.contains("easy") || t.contains("आसान") || t.contains("सरल") -> Level.EASY
            t.contains("hard") || t.contains("कठिन") || t.contains("मुश्किल") || t.contains("tough") -> Level.HARD
            else -> Level.MEDIUM
        }
    }

    /**
     * pure: tool के args -> खेल की तैयारी. players = कुल कुर्सियाँ, dk_players = उनमें DK कितने (बाकी इंसान, पहली कुर्सी हमेशा इंसान),
     * names = इंसानों के नाम (क्रम से). null = खेल समझ नहीं आया.
     */
    fun plan(args: JSONObject): Plan? {
        val kind = kindOf(args.optString("game")) ?: return null
        val n = (if (kind == GameKind.TTT) 2 else args.optInt("players", 2)).coerceIn(kind.minSeats, kind.maxSeats)
        val dkN = (if (args.has("dk_players")) args.optInt("dk_players", 1) else 1).coerceIn(0, n - 1)
        val dk = (0 until n).map { it >= n - dkN }
        val humanNames = names(args.opt("names"))
        var h = 0
        val names = dk.map { isDk -> if (isDk) "" else humanNames.getOrElse(h++) { "" } }
        return Plan(kind, n, names, dk, levelOf(args.optString("level")))
    }

    private fun names(v: Any?): List<String> = when (v) {
        is JSONArray -> (0 until v.length()).map { v.optString(it) }
        is String -> v.split(',', '،', '|', '/').map { it }
        else -> emptyList()
    }.map { it.trim() }.filter { it.isNotEmpty() && it.lowercase() !in setOf("कोई भी", "koi bhi", "any", "none") }

    /** खेल शुरू होने पर DK को (खेल की स्क्रीन फिर हर चाल पर GAME UPDATE भेजेगी) */
    fun startedNote(p: Plan): String {
        val seats = SeatPlan.seats(p.kind, p.seats, p.names, p.dk)
        return "STARTED ${p.kind.title} on screen: " + seats.joinToString(", ") { it.name + if (it.human) " (human)" else " (DK)" } +
            (if (p.dk.any { it }) ", DK level ${p.level.hi}" else "") +
            ". Say one short excited line (e.g. चलो शुरू करते हैं!). The game screen now sends you GAME MODE / GAME UPDATE notes - follow them."
    }

    /** खेलने वाली बात ("चलो गेम खेलते हैं", "लूडो खेलें", "let's play a game") - बनाना / वीडियो / गाना नहीं */
    fun wantsPlay(req: String): Boolean {
        val t = req.lowercase()
        val play = listOf("खेल", "play").any { t.contains(it) }
        val game = listOf("गेम", "game", "लूडो", "लुडो", "ludo", "साँप", "सांप", "snake", "शून्य", "tic tac", "tictac").any { t.contains(it) }
        val not = listOf("बना", "make", "create", "build", "youtube", "यूट्यूब", "video", "वीडियो", "गाना", "song", "store", "download", "डाउनलोड", "install").any { t.contains(it) }
        return play && game && !not
    }

    /**
     * pure: phone_task का request -> खेल वाले args (null = यह खेल की बात नहीं, phone_task पहले जैसा चले).
     * "play_game hub" / "play_game start game=ludo players=3 dk_players=1 names=Ravi, Amit level=easy" / सीधी बात "चलो गेम खेलते हैं".
     */
    fun parseRequest(req: String?): JSONObject? {
        val r = (req ?: "").trim()
        if (!r.lowercase().contains(NAME)) return if (wantsPlay(r)) JSONObject().put("action", "hub") else null
        val o = JSONObject().put("action", if (Regex("\\bstart\\b", RegexOption.IGNORE_CASE).containsMatchIn(r)) "start" else "hub")
        val m = Regex("\\b(game|players|dk_players|names|level)\\s*[=:]", RegexOption.IGNORE_CASE).findAll(r).toList()
        m.forEachIndexed { k, hit ->
            val end = if (k + 1 < m.size) m[k + 1].range.first else r.length
            val v = r.substring(hit.range.last + 1, end).trim().trimEnd(',', ';').trim()
            val key = hit.groupValues[1].lowercase()
            if (key == "players" || key == "dk_players") v.filter { it.isDigit() }.toIntOrNull()?.let { o.put(key, it) } else o.put(key, v)
        }
        return o
    }

    /** phone_task में से खेल वाली बात चलाओ; null = दूसरी बात */
    fun fromRequest(c: Context, req: String?): String? = parseRequest(req)?.let { run(c, it) }

    /** Live tool चलाओ (Android) */
    fun run(c: Context, args: JSONObject): String {
        val action = args.optString("action").ifBlank { if (args.optString("game").isBlank()) "hub" else "start" }
        if (action != "start") {
            open(c, Intent(c, GameHubActivity::class.java).putExtra(GamePlayActivity.EXTRA_BY_VOICE, true))
            return HUB_GUIDE
        }
        val p = plan(args) ?: run {
            open(c, Intent(c, GameHubActivity::class.java).putExtra(GamePlayActivity.EXTRA_BY_VOICE, true))
            return "Which game? Not understood. Ask him: Ludo, साँप-सीढ़ी or शून्य-काटा - then call phone_task 'play_game start ...' again."
        }
        val i = Intent(c, GamePlayActivity::class.java)
            .putExtra(GamePlayActivity.EXTRA_KIND, p.kind.id)
            .putExtra(GamePlayActivity.EXTRA_SEATS, p.seats)
            .putExtra(GamePlayActivity.EXTRA_HUMANS, p.dk.count { !it })
            .putExtra(GamePlayActivity.EXTRA_LEVEL, p.level.name)
            .putExtra(GamePlayActivity.EXTRA_BY_VOICE, true)
        if (p.kind != GameKind.TTT) {
            i.putExtra(GamePlayActivity.EXTRA_NAMES, p.names.toTypedArray())
            i.putExtra(GamePlayActivity.EXTRA_DK, p.dk.toBooleanArray())
        }
        open(c, i)
        return startedNote(p)
    }

    private fun open(c: Context, i: Intent) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        try { c.startActivity(i) } catch (e: Exception) { com.dk.assistant.Quiet.note(e) }
    }

    /** 28 दिसंबर 2026 (मालिक: "जैसे ही गेम ओपन करें, DK लाइव कनेक्ट है तो उसी टाइम पता चल जाए"): हाथ से हब खोला = DK को बताओ */
    const val HUB_OPENED = "SYSTEM NOTE: The owner just opened DK Game Hub himself. Greet him in one short fun line and ask which game to play " +
        "(Ludo, साँप-सीढ़ी or शून्य-काटा). " + HUB_GUIDE
}
