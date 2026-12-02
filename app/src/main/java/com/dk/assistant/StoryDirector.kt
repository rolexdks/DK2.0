package com.dk.assistant

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URLEncoder

/**
 * 2 दिसंबर 2026 (मालिक: "कहानी पूरी होने पर DK डायरेक्टर बटन - डायरेक्टर की तरह समझाए: कौन सा सीन, कौन सा एनिमेशन,
 * कौन-कौन से किरदार और कैसे दिखें, कौन सा म्यूज़िक कहाँ, कौन सा साउंड इफेक्ट कहाँ, कौन सा बैकग्राउंड, कौन सा इफेक्ट,
 * कौन सा ट्रांज़िशन; और कहाँ से डाउनलोड करें - YouTube ऑडियो लाइब्रेरी / नो-कॉपीराइट वेबसाइट, लिंक के साथ").
 *
 * AI सिर्फ़ डायरेक्शन + अंग्रेज़ी खोज-शब्द ("खोज-MUSIC: sad piano") लिखता है; लिंक code बनाता है ([links]) -
 * इसलिए कोई लिंक नकली/टूटा नहीं होता, हमेशा असली नो-कॉपीराइट साइट का खोज-पन्ना खुलता है.
 * Pure logic (prompt, लिंक, सजावट) = JUnit: StoryDirectorTest
 */
object StoryDirector {
    enum class Kind(val hi: String) { MUSIC("म्यूज़िक"), SFX("साउंड इफेक्ट"), BG("बैकग्राउंड"), VIDEO("वीडियो/फुटेज"), CHAR("किरदार की तस्वीर") }

    /** YouTube ऑडियो लाइब्रेरी (Studio → Audio Library); इसका कोई सीधा खोज-लिंक नहीं, अंदर नाम/Mood से खोजते हैं */
    const val YT_AUDIO_LIBRARY = "https://studio.youtube.com/channel/UC/music"

    /** नो-कॉपीराइट साइटें (मुफ़्त; लाइसेंस की छोटी बात साथ में) */
    data class Site(val name: String, val home: String, val note: String)

    val SITES = listOf(
        Site("YouTube Audio Library", YT_AUDIO_LIBRARY, "YouTube Studio → Audio library. म्यूज़िक + साउंड इफेक्ट मुफ़्त; जिस ट्रैक पर 'Attribution required' लिखा हो, उसका नाम वीडियो के विवरण में लिखें"),
        Site("Pixabay", "https://pixabay.com/", "म्यूज़िक, साउंड इफेक्ट, फ़ोटो, वीडियो - मुफ़्त, नाम लिखना ज़रूरी नहीं"),
        Site("Mixkit", "https://mixkit.co/", "म्यूज़िक, साउंड इफेक्ट, वीडियो - मुफ़्त (Mixkit License)"),
        Site("Freesound", "https://freesound.org/", "साउंड इफेक्ट - सिर्फ़ 'Creative Commons 0' (CC0) वाले लें; CC-BY हो तो नाम लिखें (फ़्री अकाउंट से डाउनलोड)"),
        Site("Pexels", "https://www.pexels.com/", "बैकग्राउंड फ़ोटो + वीडियो - मुफ़्त, नाम ज़रूरी नहीं"),
        Site("Unsplash", "https://unsplash.com/", "बैकग्राउंड फ़ोटो - मुफ़्त"),
    )

    private fun q(s: String) = URLEncoder.encode(s.trim(), "UTF-8").replace("+", "%20")

    /** खोज-शब्द -> असली खोज-लिंक (नाम + URL). खाली = कुछ नहीं */
    fun links(kind: Kind, query: String): List<Pair<String, String>> {
        val t = query.trim().trim('"', '“', '”', '.', '।')
        if (t.isBlank()) return emptyList()
        val e = q(t)
        return when (kind) {
            Kind.MUSIC -> listOf(
                "YouTube Audio Library (यह नाम/Mood खोजें)" to YT_AUDIO_LIBRARY,
                "Pixabay Music" to "https://pixabay.com/music/search/$e/",
                "Mixkit Music" to "https://mixkit.co/free-stock-music/",
            )
            Kind.SFX -> listOf(
                "Pixabay Sound Effects" to "https://pixabay.com/sound-effects/search/$e/",
                "Freesound (CC0)" to "https://freesound.org/search/?q=$e&f=license:%22Creative+Commons+0%22",
                "YouTube Audio Library → Sound effects" to YT_AUDIO_LIBRARY,
                "Mixkit SFX" to "https://mixkit.co/free-sound-effects/",
            )
            Kind.BG -> listOf(
                "Pixabay Images" to "https://pixabay.com/images/search/$e/",
                "Pexels Photos" to "https://www.pexels.com/search/$e/",
                "Unsplash" to "https://unsplash.com/s/photos/$e",
            )
            Kind.VIDEO -> listOf(
                "Pixabay Videos" to "https://pixabay.com/videos/search/$e/",
                "Pexels Videos" to "https://www.pexels.com/search/videos/$e/",
                "Mixkit Videos" to "https://mixkit.co/free-stock-video/",
            )
            Kind.CHAR -> listOf(
                "Pixabay Illustrations" to "https://pixabay.com/illustrations/search/$e/",
            )
        }
    }

    private val TAG = Regex("""^(\s*[-•*]?\s*)(?:🔎\s*)?खोज\s*[-–]\s*(MUSIC|SFX|BG|VIDEO|CHAR)\s*[:：]\s*(.+)$""", RegexOption.IGNORE_CASE)

    /** AI की "खोज-MUSIC: ..." लाइनों के नीचे असली लिंक जोड़ो; बाकी टेक्स्ट वैसा ही */
    fun enrich(raw: String): String = clean(raw).lines().joinToString("\n") { line ->
        val m = TAG.find(line) ?: return@joinToString line
        val (pad, k, query) = m.destructured
        val kind = Kind.valueOf(k.uppercase())
        val ls = links(kind, query)
        if (ls.isEmpty()) line
        else "$pad🔎 ${kind.hi} खोजें: \"${query.trim()}\"\n" + ls.joinToString("\n") { (n, u) -> "$pad   ↳ $n: $u" }
    }

    fun clean(raw: String): String = raw.replace(Regex("(?s)<think>.*?</think>"), "")
        .replace("**", "").replace("__", "")
        .lines().map { it.trimEnd().replace(Regex("^#+\\s*"), "") }
        .joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()

    /** आख़िर में हमेशा: कहाँ से डाउनलोड करें (code से, पक्के लिंक) */
    fun footer(): String = buildString {
        append("\n\n━━━━━━━━━━━━━━━━\n📥 नो-कॉपीराइट डाउनलोड कहाँ से\n")
        SITES.forEach { s -> append("• ${s.name}: ${s.home}\n   ${s.note}\n") }
        append("\nध्यान दें: डाउनलोड से पहले हर फ़ाइल का लाइसेंस उसी पन्ने पर एक बार देख लें। YouTube पर Content ID से बचने के लिए सिर्फ़ इन्हीं मुफ़्त/नो-कॉपीराइट जगहों का सामान लें।")
    }

    /** कहानी लंबी हो तो सीन ज़्यादा; बहुत लंबी कहानी पर सीन कम-से-कम जोड़कर (एक जवाब में पूरा आए) */
    fun scenes(parts: Int): String = when {
        parts <= 1 -> "4-6"
        parts <= 4 -> "6-10"
        parts <= 8 -> "10-16"
        else -> "14-20"
    }

    val SYSTEM = """
You are "DK Director", a seasoned Indian film and animation director who turns a finished Hindi story into a clear, practical shooting / animation plan for a YouTube story channel (animated or AI-image style video with voice-over). You explain like a real director explaining to his team: confident, specific, practical, in simple spoken Hindi (Devanagari). Use English only for technical words editors use (Close-up, Zoom in, Fade, Cross dissolve, Ken Burns, etc.) and for the search keywords.

Rules:
- Follow the story exactly: same names, places, order of events. Do not invent new plot.
- Be concrete: every scene says WHAT the viewer sees, HOW it moves, WHAT is heard, and WHERE (which line of the story) each music or sound starts/stops.
- Music and sound must only be things that are free and no-copyright. NEVER suggest film songs, famous Bollywood tracks or any copyrighted music.
- For YouTube Audio Library you may name a real track only if you are sure it exists there; otherwise give the Mood + Genre filters to use (e.g. Mood: Sad, Genre: Cinematic) - never invent fake track names.
- For every music, sound effect, background and footage item add ONE separate line in exactly this form (English keywords, 2-5 words, the way you would type in a stock site search box):
  खोज-MUSIC: <keywords>
  खोज-SFX: <keywords>
  खोज-BG: <keywords>
  खोज-VIDEO: <keywords>
  The app turns these lines into real download links - so do NOT write any URLs yourself.
- No markdown tables. Use short headings, bullets and line breaks so it reads well on a phone.
- Content suitable for ages 13+.

Output in this order:
1. 🎬 डायरेक्टर की बात - 3-5 lines: the film's overall feel, colour tone / look (e.g. warm golden village, cold blue night), animation style (2D cartoon / 3D Pixar-like / realistic AI images), aspect ratio suggestion (16:9 long video, 9:16 for Shorts).
2. 👥 किरदार - for EVERY character: role in the story, age, body, face, clothes and colours, hair, typical expression, how they move/walk, voice type (deep, soft, rough, child...). Then one line "AI इमेज prompt:" in English to generate a consistent character image (same outfit in every scene).
3. 🎞 सीन-दर-सीन - number the scenes. For each scene:
   सीन N - <short name>
   • कहानी में कहाँ: starts at the line "<first few words of that story line>"
   • बैकग्राउंड / जगह: what it looks like, time of day, weather, lighting  + खोज-BG line (and खोज-VIDEO if moving footage fits better)
   • कैमरा / शॉट: Wide / Medium / Close-up, angle, camera move (Zoom in, Pan, Ken Burns, Shake)
   • एनिमेशन: what each character does, expressions, lip-sync, small movements (dust, rain, fire, leaves, birds)
   • म्यूज़िक: which mood, start at which line, volume (low under dialogue / full in silence), fade in/out  + खोज-MUSIC line
   • साउंड इफेक्ट: each effect with the exact moment (which line/action)  + one खोज-SFX line per effect
   • इफेक्ट: colour grade, glow, vignette, slow-motion, flashback (black & white / sepia), light leaks, particles etc.
   • ट्रांज़िशन अगले सीन में: Cut / Fade to black / Cross dissolve / Whip pan / Zoom transition / Light flash - and why
4. 🎵 म्यूज़िक प्लान - the 3-6 music tracks for the whole video in order (intro, tension, sad, climax, ending/moral), each with YouTube Audio Library Mood + Genre filters and a खोज-MUSIC line.
5. 🔊 साउंड इफेक्ट की पूरी सूची - every effect once, with scene numbers, each with a खोज-SFX line.
6. 🖼 बैकग्राउंड की पूरी सूची - every location once, with scene numbers, each with a खोज-BG line.
7. ✨ इफेक्ट और ट्रांज़िशन - a short summary list of which effects/transitions are used where, and editing tips (CapCut / Kinemaster / Premiere / any editor) like keeping music 15-25% under voice, adding silence before a twist, subtitles style.
8. 📌 थंबनेल + शुरुआत - one thumbnail idea (scene, expression, 2-4 word Hindi text) and how the first 5 seconds should hook the viewer.
   Right below the thumbnail idea add the line "थंबनेल AI प्रॉम्प्ट (English):" followed by ONE detailed English image prompt for that thumbnail, ready to paste into any AI image tool: style, characters (same look as in section 2), expression, pose, background, lighting, colour grade, framing with empty space for text, the Hindi text in double quotes with position and style, "YouTube thumbnail, 16:9, 1280x720, ultra sharp, high contrast", ending with --ar 16:9. (For a reference-based thumbnail the app also has the separate "DK थंबनेल डिज़ाइनर".)
""".trim()

    /** डायरेक्टर से माँग: पूरी कहानी + कितने सीन */
    fun request(title: String, parts: List<String>, chars: Int?, cast: String = ""): String = buildString {
        append("यह कहानी पूरी लिखी जा चुकी है। अब डायरेक्टर की तरह इसका पूरा वीडियो प्लान समझाओ (ऊपर बताए क्रम में)।\n")
        append("कुल भाग: ${parts.size}. लगभग ${scenes(parts.size)} सीन बनाओ (एक जैसे लगातार हिस्सों को एक सीन में जोड़ो)।\n")
        if (chars != null) append("किरदार: लगभग $chars (सबका विवरण दो)।\n")
        append("\nशीर्षक: ").append(title.ifBlank { "(बिना शीर्षक)" }).append("\n")
        if (cast.isNotBlank()) append("पात्र-परिचय (लेखक का):\n").append(cast.trim()).append("\n")
        append("\n<<<कहानी\n")
        parts.forEachIndexed { i, p -> append("[भाग ${i + 1}]\n").append(p.trim()).append("\n\n") }
        append(">>>")
    }

    /** जवाब कट गया तो आगे की माँग */
    const val CONTINUE = "तुम्हारा जवाब बीच में कट गया। ठीक वहीं से आगे लिखो जहाँ रुका था - कुछ भी दोहराओ मत, उसी फ़ॉर्मेट में (खोज- लाइनों के साथ), पूरा ख़त्म करो।"

    /** कहानी की पहचान - कहानी बदले तो पुराना डायरेक्शन नहीं दिखे */
    fun key(title: String, parts: List<String>): String =
        title + "|" + parts.size + "|" + parts.joinToString("\n").hashCode()
}

/** डायरेक्टर का काम - स्क्रीन बंद/घूमने पर भी बना रहे (कहानी जैसा) */
object StoryDirectorSession {
    var key = ""
    var text = ""
    var error: String? = null
    var job: Job? = null
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    @Volatile var listener: (() -> Unit)? = null
    val busy get() = job?.isActive == true

    /** इसी कहानी का डायरेक्शन तैयार/चल रहा है? */
    fun forStory(k: String) = key == k

    fun stop() { StoryAi.cancelNow(); job?.cancel(); error = "रोक दिया — फिर से बटन दबाएँ"; listener?.invoke() }

    fun start(c: Context, title: String, parts: List<String>, chars: Int?) {
        if (busy || parts.isEmpty()) return
        val app = c.applicationContext
        val k = StoryDirector.key(title, parts)
        key = k; text = ""; error = null
        val snap = parts.toList()
        StoryAi.stopped = false
        job = scope.launch {
            try {
                val ai = StoryAi.fromPrefs(app) ?: run { error = "AI key नहीं मिली — सेटिंग्स → AI दिमाग"; return@launch }
                val out = withContext(Dispatchers.IO) {
                    val msgs = mutableListOf("user" to StoryDirector.request(title, snap, StorySession.chars, StorySession.cast))
                    var r = ai.write(StoryDirector.SYSTEM, msgs)
                    val sb = StringBuilder(r.text)
                    var round = 0
                    while (r.cut && round < 2) {           // लंबा जवाब कटा = आगे लिखवाओ (2 बार तक)
                        msgs.add("model" to r.text); msgs.add("user" to StoryDirector.CONTINUE)
                        r = ai.write(StoryDirector.SYSTEM, msgs)
                        sb.append("\n").append(r.text); round++
                    }
                    sb.toString()
                }
                if (key != k) return@launch
                if (out.isBlank()) throw AiException(0, "AI ने खाली जवाब दिया")
                text = StoryDirector.enrich(out) + StoryDirector.footer()
                DKLog.d("Director: ${text.length} अक्षर")
            } catch (e: kotlinx.coroutines.CancellationException) {
                if (key == k && text.isBlank()) error = "रोक दिया — फिर से बटन दबाएँ"
            } catch (e: Exception) {
                if (key == k) error = "डायरेक्शन नहीं बन पाया: " + (e.message ?: e.javaClass.simpleName).take(200)
                DKLog.d("Director गलती: ${e.javaClass.simpleName} ${e.message}")
            } finally { listener?.invoke() }
        }
        listener?.invoke()
    }
}
