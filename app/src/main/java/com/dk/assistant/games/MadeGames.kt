package com.dk.assistant.games

import android.content.Context
import com.dk.assistant.Quiet
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 27 दिसंबर 2026 (मालिक: "नए game बनाना - माँगने पर DK पहले idea, नियम, खिलाड़ी और controls बताए; मेरी हाँ के बाद ही
 * बनाए. game एक offline HTML5 फ़ाइल हो, जो WebView में चले और Hub में जुड़े. game को फ़ोन की files या निजी जानकारी तक
 * पहुँच न मिले. DK के साथ खेलने के लिए हर game अपनी स्थिति और सही चालें app को बताए").
 *
 * योजना ([Plan]) → मालिक की हाँ → पूरा HTML ([buildPrompt]) → [check] (बाहर का कोई लिंक नहीं, DKGame पुल है) → सहेजो.
 * सब ऐप की अपनी निजी जगह (filesDir/dk_games) में - कोई अनुमति नहीं चाहिए.
 */
object MadeGames {
    const val DIR = "dk_games"
    const val MAX_HTML = 400_000

    class Plan(val name: String, val idea: String, val rules: List<String>, val minPlayers: Int, val maxPlayers: Int, val controls: List<String>) {
        fun players() = if (minPlayers == maxPlayers) "$minPlayers खिलाड़ी" else "$minPlayers-$maxPlayers खिलाड़ी"
        fun text(): String = buildString {
            append("नाम: ").append(name).append('\n')
            append("विचार: ").append(idea).append('\n')
            append("खिलाड़ी: ").append(players()).append(" (एक ही फ़ोन पर; खाली जगह पर DK)\n")
            append("नियम:\n"); rules.forEach { append("• ").append(it).append('\n') }
            append("नियंत्रण:\n"); controls.forEach { append("• ").append(it).append('\n') }
        }.trimEnd()
        fun json(): JSONObject = JSONObject().put("name", name).put("idea", idea).put("rules", JSONArray(rules))
            .put("minPlayers", minPlayers).put("maxPlayers", maxPlayers).put("controls", JSONArray(controls))
    }

    class Game(val id: String, val plan: Plan, val updated: Long)

    // ------------------------------------------------------------------ AI से बात (Pure हिस्से)
    const val PLAN_SYSTEM = "You design small offline HTML5 board/turn games for a Hindi Android app. Reply ONLY with JSON, no markdown."

    fun planPrompt(ask: String, old: Plan? = null): String =
        "User wants a game: \"${ask.trim()}\".\n" + (old?.let { "Previous plan (change it as the user says): ${it.json()}\n" } ?: "") +
            "Return JSON: {\"name\": short Hindi name, \"idea\": one Hindi sentence, \"rules\": [3-6 short Hindi rules], " +
            "\"minPlayers\": 1-4, \"maxPlayers\": 1-4, \"controls\": [2-4 short Hindi lines about touch controls]}. " +
            "It must be turn-based or have clear moves so an AI opponent can pick from legal moves. Same phone, players take turns."

    /** AI का जवाब → योजना (गड़बड़ = null) */
    fun parsePlan(reply: String?): Plan? = try {
        val raw = reply.orEmpty()
        val j = JSONObject(raw.substring(raw.indexOf('{'), raw.lastIndexOf('}') + 1))
        fun list(k: String) = j.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it).trim() }.filter { it.isNotEmpty() } }.orEmpty()
        val min = j.optInt("minPlayers", 2).coerceIn(1, 4)
        val max = j.optInt("maxPlayers", min).coerceIn(min, 4)
        val name = j.optString("name").trim().take(40)
        val rules = list("rules").take(8)
        if (name.isEmpty() || rules.isEmpty()) null
        else Plan(name, j.optString("idea").trim().take(200), rules, min, max, list("controls").take(6))
    } catch (e: Exception) { Quiet.note(e); null }

    const val BUILD_SYSTEM = "You are an expert HTML5 game developer. Output ONLY one complete HTML file, no explanation, no markdown fences."

    /** पूरा खेल लिखने का काम - DKGame पुल (DK के साथ खेलने के लिए) ज़रूरी */
    fun buildPrompt(p: Plan, change: String? = null, oldHtml: String? = null): String = buildString {
        append("Write the complete game as ONE self-contained offline HTML5 file (inline CSS + JS). Hindi UI text, big touch targets, ")
        append("portrait phone layout, works at any width, dark/light neutral colours.\n")
        append("Game plan: ").append(p.json()).append('\n')
        if (change != null && oldHtml != null) {
            append("CHANGE REQUEST from the user: \"").append(change.trim()).append("\". Keep everything else. Current file:\n")
            append(oldHtml.take(MAX_HTML / 2)).append('\n')
        }
        append(
            """
STRICT RULES:
- No external resources at all: no http/https URLs, no CDN, no fetch, no XMLHttpRequest, no WebSocket, no <iframe>, no forms. Images only as inline SVG/canvas/data: URLs.
- Do not use localStorage for anything except an optional high score.
- The app tells you who plays: window.DK_SEATS is an array of booleans (true = human on this phone, false = DK AI). Its length = number of players (use it, default [true,true] if missing).
- When the current player is NOT human, ignore touches; the app will play for that seat.
- You MUST define this bridge exactly:
window.DKGame = {
  currentPlayer: function(){ /* 0-based index */ },
  legalMoves: function(){ /* array of {id:"string", label:"short Hindi text"} for the current player; [] if game over */ },
  play: function(id){ /* apply the move with this id if legal, update screen, return true; else return false */ },
  winner: function(){ /* -1 = still playing, -2 = draw, else winning player index */ },
  state: function(){ /* small JSON-serialisable object of the game state */ },
  score: function(id){ /* optional: number, higher = better for currentPlayer */ }
};
- After the game starts and after EVERY move, call: if (window.DKHost) DKHost.turn();
- Show whose turn it is and the winner on screen.
""".trim()
        )
    }

    /** बना HTML ठीक है? null = ठीक, नहीं तो कमी (हिंदी) */
    fun check(html: String): String? {
        val h = html.trim()
        val low = h.lowercase()
        return when {
            h.length < 200 -> "फ़ाइल बहुत छोटी है"
            h.length > MAX_HTML -> "फ़ाइल बहुत बड़ी है"
            !low.contains("<html") && !low.contains("<!doctype") -> "पूरा HTML नहीं मिला"
            !h.contains("DKGame") -> "DK के साथ खेलने वाला DKGame पुल नहीं है"
            Regex("""(src|href)\s*=\s*["']?\s*(https?:)?//""", RegexOption.IGNORE_CASE).containsMatchIn(h) ||
                Regex("""url\(\s*["']?\s*(https?:)?//""", RegexOption.IGNORE_CASE).containsMatchIn(h) -> "बाहर का लिंक है (offline नहीं)"
            Regex("""\b(fetch\s*\(|XMLHttpRequest|WebSocket|EventSource|navigator\.(geolocation|mediaDevices|clipboard)|import\s*\()|<(iframe|frame|object|embed)\b""", RegexOption.IGNORE_CASE).containsMatchIn(h) ->
                "इंटरनेट / फ़ोन की चीज़ें छूने वाला code है"
            else -> null
        }
    }

    /** जवाब में से सिर्फ़ HTML (```html ... ``` भी चले) */
    fun extractHtml(reply: String?): String {
        var t = reply.orEmpty().trim()
        Regex("```(?:html)?\\s*([\\s\\S]*?)```").find(t)?.let { t = it.groupValues[1].trim() }
        val i = t.indexOf("<!DOCTYPE", ignoreCase = true).takeIf { it >= 0 } ?: t.indexOf("<html", ignoreCase = true)
        if (i > 0) t = t.substring(i)
        val e = t.lastIndexOf("</html>", ignoreCase = true)
        if (e > 0) t = t.substring(0, e + 7)
        return t
    }

    /**
     * WebView में चलाने से पहले: Content-Security-Policy (कोई नेटवर्क / फ़ाइल नहीं) + कौन खेलेगा ([seats]).
     * यह सबसे पहले चले, ताकि खेल का code इसे बदल न सके.
     */
    fun wrap(html: String, seats: List<Boolean>, level: Level): String {
        val head = "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; script-src 'unsafe-inline'; " +
            "style-src 'unsafe-inline'; img-src data: blob:; media-src data: blob:; font-src data:; connect-src 'none'; frame-src 'none'; form-action 'none'\">" +
            "<script>window.DK_SEATS=${JSONArray(seats)};window.DK_LEVEL=\"${level.name}\";</script>"
        val m = Regex("<head[^>]*>", RegexOption.IGNORE_CASE).find(html)
        return if (m != null) html.substring(0, m.range.last + 1) + head + html.substring(m.range.last + 1)
        else "<!DOCTYPE html><html><head>$head</head><body>$html</body></html>"
    }

    /** DK की चाल: सिर्फ़ खेल की बताई सही चालों में से. कठिन = सबसे अच्छा score, मध्यम = ज़्यादातर अच्छा, आसान = कोई भी */
    fun pick(moves: List<Pair<String, Double?>>, level: Level, rnd: kotlin.random.Random = kotlin.random.Random.Default): String? {
        if (moves.isEmpty()) return null
        val scored = moves.filter { it.second != null }
        if (level == Level.EASY || scored.isEmpty() || (level == Level.MEDIUM && rnd.nextInt(100) < 35)) return moves.random(rnd).first
        val best = scored.maxOf { it.second ?: 0.0 }
        return scored.filter { it.second == best }.random(rnd).first
    }

    fun safeId(name: String, now: Long): String =
        "g" + now.toString(36) + "_" + name.lowercase().replace(Regex("[^a-z0-9]+"), "").take(12)

    // ------------------------------------------------------------------ फ़ोन पर सहेजना (ऐप की निजी जगह)
    private fun root(c: Context) = File(c.filesDir, DIR).apply { mkdirs() }
    private fun dir(c: Context, id: String) = File(root(c), id.replace(Regex("[^A-Za-z0-9_]"), ""))

    fun save(c: Context, id: String, p: Plan, html: String) {
        val d = dir(c, id).apply { mkdirs() }
        File(d, "game.html").writeText(html)
        File(d, "meta.json").writeText(p.json().put("updated", System.currentTimeMillis()).toString())
    }

    fun html(c: Context, id: String): String? = try { File(dir(c, id), "game.html").takeIf { it.isFile }?.readText() } catch (e: Exception) { Quiet.note(e); null }

    fun get(c: Context, id: String): Game? = try {
        val j = JSONObject(File(dir(c, id), "meta.json").readText())
        parsePlan(j.toString())?.let { Game(id, it, j.optLong("updated")) }
    } catch (e: Exception) { Quiet.note(e); null }

    fun all(c: Context): List<Game> = (root(c).listFiles() ?: emptyArray()).filter { it.isDirectory }
        .mapNotNull { get(c, it.name) }.sortedByDescending { it.updated }

    fun delete(c: Context, id: String) { dir(c, id).deleteRecursively() }
}
