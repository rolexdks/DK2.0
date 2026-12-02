package com.dk.assistant

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 2 दिसंबर 2026 रात (मालिक: "DK डायरेक्टर के नीचे एक नया DK थंबनेल डिज़ाइनर - कहानी के हिसाब से थंबनेल बनाने का अच्छा प्रॉम्प्ट;
 * टैप करूँ तो फ़ोटो अपलोड का सेक्शन - रेफरेंस थंबनेल दूँ तो वैसा ही दिखे पर मेरी कहानी के कॉन्सेप्ट पर; रेफरेंस न दूँ तो कहानी से").
 * AI सिर्फ़ प्रॉम्प्ट लिखता है (कोई इमेज नहीं बनाता) - उसे किसी भी AI इमेज टूल में चिपकाओ.
 * Pure logic = JUnit: StoryThumbTest
 */
object StoryThumb {
    const val START = "PROMPT_START"
    const val END = "PROMPT_END"
    /** कहानी बहुत लंबी = शुरुआत + आख़िर (थंबनेल के लिए इतना काफ़ी), ताकि फ़ोटो वाली माँग हल्की रहे */
    const val STORY_MAX = 12000

    val SYSTEM = """
You are "DK Thumbnail Designer", an expert YouTube thumbnail designer for Hindi story channels (moral, family, social, mystery, horror, magic stories; animated or AI-image videos). You know what makes people click: one strong emotion on a big face, a clear conflict or mystery, high contrast, very few words.
Write everything in simple Hindi (Devanagari) EXCEPT the image prompts, which must be in English (AI image tools understand English best). Use short headings and bullets, no markdown tables.
Rules:
- The thumbnail must show THIS story's own concept: its main characters (same look as in the story / character list), its key emotional or twist moment, its place. Never reveal the ending or the big twist - create curiosity.
- If a REFERENCE THUMBNAIL image is given: study it carefully and copy its DESIGN, not its content - layout and composition (where faces, objects and text sit), camera distance, number of people, facial expression intensity, colour palette and grading, lighting, background style, borders/glow/outlines, arrows or circles, text size, font style (bold, outline, shadow), text colour and position. The new thumbnail must LOOK like the same style/series, but every person, object, place and word must come from MY story. Never copy logos, watermarks, channel names or the faces/identity of real people from the reference.
- If no reference is given: design the best thumbnail for this story yourself.
- Thumbnail text: Hindi, 2-4 words, big and readable on a phone.
- Content suitable for ages 13+; no gore, no misleading clickbait that the story does not deliver.

Output in this order:
1. 🔍 रेफरेंस में क्या है - ONLY if a reference image is given: layout, faces/expressions, colours, light, background, text style and position, effects (5-8 bullets). If no reference, write "रेफरेंस नहीं दिया - कहानी से डिज़ाइन".
2. 🖼 थंबनेल आइडिया - which moment of the story, who is in frame, their expression, what is in the background, colour mood, where the text goes, why a viewer will click.
3. ✍ थंबनेल पर लिखने के शब्द - 3 options (2-4 Hindi words each), say which is best, plus text colour / outline / font style.
4. Then the MAIN PROMPT, in English, ready to paste into any AI image tool (Gemini, ChatGPT, Midjourney, Ideogram, Leonardo, Bing, Canva). Put it EXACTLY between a line "$START" and a line "$END" with nothing else on those two lines. The prompt is one detailed paragraph: style (e.g. cinematic 3D Pixar-like / realistic / 2D cartoon - match the reference if given), subject and character details (age, clothes, face, expression), action/pose, background and place, lighting, colour grading, camera angle and framing (close-up face on one side, empty space for text on the other), the Hindi text in double quotes with its position and style, "YouTube thumbnail, 16:9, 1280x720, ultra sharp, high contrast, vibrant". End with: --ar 16:9
5. 🚫 Negative prompt - one English line (blurry, extra fingers, distorted face, watermark, logo, wrong text, low quality...).
6. 🔤 बिना-टेक्स्ट वाला प्रॉम्प्ट - the same image in English WITHOUT any text (many tools write Hindi wrongly), and how to add the Hindi words later in Canva / PixelLab / any editor (font, size, colour, outline).
7. 🔁 2 और विकल्प - two short alternative English prompts (different moment or composition) for A/B testing.
""".trim()

    /** थंबनेल के लिए कहानी: लंबी हो तो शुरुआत + आख़िर */
    fun story(parts: List<String>): String {
        val all = parts.mapIndexed { i, p -> "[भाग ${i + 1}]\n" + p.trim() }.joinToString("\n\n")
        return if (all.length <= STORY_MAX) all else all.take(STORY_MAX * 2 / 3) + "\n…\n" + all.takeLast(STORY_MAX / 3)
    }

    fun request(title: String, cast: String, parts: List<String>, hasRef: Boolean, genre: String = ""): String = buildString {
        append(if (hasRef) "साथ में एक रेफरेंस थंबनेल फ़ोटो है। उसका डिज़ाइन/अंदाज़ बिल्कुल वैसा ही रखो, पर सब कुछ इस कहानी का हो।\n"
               else "कोई रेफरेंस फ़ोटो नहीं है - इस कहानी के लिए सबसे अच्छा थंबनेल खुद डिज़ाइन करो।\n")
        append("ऊपर बताए क्रम में जवाब दो।\n\nशीर्षक: ").append(title.ifBlank { "(बिना शीर्षक)" }).append('\n')
        if (genre.isNotBlank()) append("प्रकार: ").append(genre).append('\n')
        if (cast.isNotBlank()) append("पात्र-परिचय:\n").append(cast.trim()).append('\n')
        append("\n<<<कहानी\n").append(story(parts)).append("\n>>>")
    }

    private val BLOCK = Regex("""(?s)\s*$START\s*\n?(.*?)\n?\s*$END""")

    /** मुख्य प्रॉम्प्ट (कॉपी बटन के लिए). न मिले = "" */
    fun mainPrompt(text: String): String = BLOCK.find(text)?.groupValues?.get(1)?.trim().orEmpty()

    /** स्क्रीन के लिए: निशान हटाकर साफ़ शीर्षक */
    fun show(raw: String): String {
        val t = StoryDirector.clean(raw)
        return BLOCK.replace(t) { m -> "\n\n✅ मुख्य प्रॉम्प्ट (किसी भी AI इमेज टूल में चिपकाएँ — \"प्रॉम्प्ट कॉपी\" बटन):\n" + m.groupValues[1].trim() + "\n" }
            .replace(Regex("\n{3,}"), "\n\n").trim()
    }

    fun key(title: String, parts: List<String>) = StoryDirector.key(title, parts)
}

/** थंबनेल डिज़ाइनर का काम - स्क्रीन बंद/घूमने पर भी बना रहे; रेफरेंस फ़ोटो (छोटी की हुई JPEG) याद रहती है */
object StoryThumbSession {
    var key = ""
    var raw = ""
    var text = ""
    var error: String? = null
    var note: String? = null
    /** रेफरेंस थंबनेल (छोटा किया, JPEG). null = नहीं दिया */
    var ref: ByteArray? = null
    var open = false
    var job: Job? = null
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    @Volatile var listener: (() -> Unit)? = null
    val busy get() = job?.isActive == true

    fun forStory(k: String) = key == k
    fun prompt() = StoryThumb.mainPrompt(raw)

    fun stop() { StoryAi.cancelNow(); job?.cancel(); error = "रोक दिया — फिर से बटन दबाएँ"; listener?.invoke() }

    fun start(c: Context, title: String, cast: String, parts: List<String>, genre: String) {
        if (busy || parts.isEmpty()) return
        val app = c.applicationContext
        val k = StoryThumb.key(title, parts)
        key = k; raw = ""; text = ""; error = null; note = null
        val img = ref
        val ask = StoryThumb.request(title, cast, parts.toList(), img != null, genre)
        StoryAi.stopped = false
        job = scope.launch {
            try {
                val ai = StoryAi.fromPrefs(app) ?: run { error = "AI key नहीं मिली — सेटिंग्स → AI दिमाग"; return@launch }
                val out = withContext(Dispatchers.IO) {
                    try { ai.see(StoryThumb.SYSTEM, ask, img) } catch (e: java.io.IOException) {
                        // चुना मॉडल (और पीछे वाले) फ़ोटो नहीं देख पाए = बिना फ़ोटो, कहानी से (बताकर)
                        if (img == null || StoryAi.stopped) throw e
                        note = "यह AI मॉडल फ़ोटो नहीं देख पाया — कहानी से प्रॉम्प्ट बनाया। रेफरेंस के लिए ऊपर मॉडल में Gemini चुनें।"
                        ai.see(StoryThumb.SYSTEM, StoryThumb.request(title, cast, parts.toList(), false, genre), null)
                    }
                }
                if (key != k) return@launch
                if (out.text.isBlank()) throw AiException(0, "AI ने खाली जवाब दिया")
                raw = out.text; text = StoryThumb.show(out.text)
            } catch (e: kotlinx.coroutines.CancellationException) {
                if (key == k && text.isBlank()) error = "रोक दिया — फिर से बटन दबाएँ"
            } catch (e: Exception) {
                if (key == k) error = "थंबनेल प्रॉम्प्ट नहीं बन पाया: " + (e.message ?: e.javaClass.simpleName).take(200)
                DKLog.d("Thumb गलती: ${e.javaClass.simpleName} ${e.message}")
            } finally { listener?.invoke() }
        }
        listener?.invoke()
    }
}
