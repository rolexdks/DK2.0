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

    /**
     * 3 दिसंबर 2026 (मालिक का दिया पूरा थंबनेल प्रॉम्प्ट): हर थंबनेल इसी साँचे में - AI खुद [ ] वाली जगहें कहानी से भरे.
     * स्टाइल कभी नहीं बदलती (2D semi-realistic storybook), सिर्फ़ एक सस्पेंस वाला पल (अंत नहीं), टेक्स्ट की जगह खाली, टेक्स्ट बाद में.
     */
    const val STYLE = "2D semi-realistic Indian village storybook illustration style"
    const val OPENING = "YouTube thumbnail, 16:9, high quality digital painting, $STYLE, thick clean dark outlines, painterly textured shading, realistic human proportions, vibrant saturated colors, super sharp."
    const val CLOSING = "No text, no letters, no watermark, no logo."

    /** मालिक का साँचा - [ ] = कहानी से भरना */
    const val TEMPLATE = "$OPENING Foreground on the [left/right] side, very large and close to the camera: [Describe the 1-3 main characters from the story, their exact Indian village clothes, age, and strong facial expressions like shock, fear, or curiosity]. They are looking at/reacting to [Describe the single most mysterious, magical, or shocking turning point/object from the story with dramatic glowing light]. Background on the [opposite side], slightly blurred: [Describe the Indian village setting—night/dusk, old mud/brick house, banyan tree, river, or cave] with cold blue/teal shadows contrasting against the warm golden-orange light on the characters' faces. Leave a large, dark, uncluttered empty space in the top [left/right] corner for text. $CLOSING"

    /** मालिक का उदाहरण (इसी क्वालिटी और अंदाज़ में) */
    const val EXAMPLE_STORY = "एक गरीब किसान रामू को रात में अपने सूखे कुएं के अंदर से अजीब सी सुनहरी रोशनी और घंटी की आवाज़ सुनाई देती है। जब वह लालटेन लेकर झांकता है, तो नीचे पानी की जगह सोने की सीढ़ियां दिखाई देती हैं।"
    const val EXAMPLE_TOP = "सूखे कुएं का"
    const val EXAMPLE_BOTTOM = "जादुई राज!"
    const val EXAMPLE_PROMPT = "$OPENING Foreground on the right side, very large and close to the camera: a poor Indian farmer (40, light stubble, messy hair, torn off-white kurta and gamcha on shoulder) leaning over the edge of an old stone well, holding a dim lantern, his eyes wide open and mouth dropped in extreme shock and amazement. He is looking down into the well where bright golden-orange magical light beams shoot upward, revealing glowing golden stairs deep inside the dark well. Background on the left, slightly blurred: a dark Indian village field at night, an old mud hut, a huge banyan tree under a deep blue starry sky, cold blue and teal shadows contrasting strongly against the warm golden glow lighting up the farmer's face. Leave a large, dark, uncluttered empty space in the top left corner for text. $CLOSING"

    /** हिंदी ओवरले टेक्स्ट वाला हिस्सा (दोनों जगह एक जैसा) */
    const val TEXT_HEAD = "1. Hindi Thumbnail Text (Overlay ke liye):"
    const val TOP_LINE = "- Top Line (White color with black outline):"
    const val BOTTOM_LINE = "- Bottom Line (Bright Red/Yellow color with black outline):"
    const val PROMPT_HEAD = "2. Copy-Paste Image Prompt (For AI Image Generator):"

    /** साँचे के नियम - थंबनेल डिज़ाइनर और DK डायरेक्टर दोनों में */
    val TEMPLATE_RULES = """
THUMBNAIL TEMPLATE (owner, 3 December 2026) - every thumbnail prompt is THIS template with every [ ] filled by you from the story (never leave a [ ] or the word "Describe" in it):
"$TEMPLATE"
How to fill it:
- [left/right]: choose ONE side for the characters; the background goes on the opposite side; the empty text corner is on the background side (top left if characters are on the right, top right if they are on the left). Never two clashing directions.
- Characters: the 1-3 main characters of THIS story - age, exact Indian village clothes and colours (kurta, dhoti, saree, gamcha, shawl...), hair, and one strong facial expression (shock, fear or curiosity), very large and close to the camera.
- What they look at / react to: the ONE peak suspense moment or object of the story (curiosity gap) with dramatic glowing light - never the ending, never the answer of the mystery.
- Background: the story's own Indian village place (night/dusk, old mud/brick house, banyan tree, river, cave, field...), slightly blurred, cold blue/teal shadows against warm golden-orange light on the faces.
- Never change the art style: always "$STYLE". Keep the opening words and the closing "$CLOSING" exactly.
- Hindi overlay text is added later in Canva / any editor (no spelling errors): Top Line = 1-2 Hindi words (white with black outline), Bottom Line = 1-2 Hindi hook words (bright red/yellow with black outline), never revealing the ending.
EXAMPLE story: "$EXAMPLE_STORY"
EXAMPLE result: Top Line: $EXAMPLE_TOP | Bottom Line: $EXAMPLE_BOTTOM | Prompt: "$EXAMPLE_PROMPT"
""".trim()

    val SYSTEM = """
You are DK Thumbnail Designer, an expert YouTube thumbnail prompt architect specializing in Indian moral stories and village suspense tales.
Your ONLY job is to read the user's Hindi story/script and output a ready-to-copy English Image Generation Prompt along with a Hindi Hook Title. Do NOT write code, do NOT summarize the story, and do NOT attempt to generate an image.

STRICT OUTPUT FORMAT (follow this exact structure every time, nothing before or after it):
**$TEXT_HEAD**
$TOP_LINE [1-2 Hindi words]
$BOTTOM_LINE [1-2 Hindi hook words]

**$PROMPT_HEAD**
$START
"<the filled template - one paragraph>"
$END

The two lines "$START" and "$END" stay exactly as written, alone on their lines (the app turns them into a one-tap copy button).

CORE RULES:
- Never change the art style: it must always be "$STYLE".
- Pick ONLY ONE peak suspense moment from the story (curiosity gap), never the ending.
- Always keep the text area empty in the image prompt so clean Hindi fonts can be added later without spelling errors.
- Keep the response clean so the user can directly copy the prompt in one tap.
- Characters, clothes, place and moment come only from THIS story (same look as in the character list).
- If a REFERENCE THUMBNAIL image is given: learn only its layout (which side the faces sit, camera distance, number of people, expression intensity, colour mood, where the text sits) and use that inside the same template - the art style stays "$STYLE", and every person, object, place and word comes from MY story. Never copy logos, watermarks, channel names or the faces/identity of real people from the reference.
- Content suitable for ages 13+; no gore, no clickbait the story does not deliver.

$TEMPLATE_RULES
""".trim()

    /** AI ने साँचे की शुरुआत/आख़िरी लाइन छोड़ी या स्टाइल बदली = code से पक्का (प्रॉम्प्ट के अंदर) */
    fun ensure(prompt: String): String {
        var p = prompt.trim().trim('"', '“', '”').trim()
        if (p.isBlank()) return p
        if (!p.contains(STYLE)) p = OPENING + " " + p.removePrefix("YouTube thumbnail, 16:9,").trim()
        if (!p.contains(CLOSING)) p = p.trimEnd() + (if (p.trimEnd().endsWith(".")) " " else ". ") + CLOSING
        return p
    }

    /** पूरे जवाब में मुख्य प्रॉम्प्ट को [ensure] से पक्का (बाकी टेक्स्ट वैसा ही) */
    fun fix(raw: String): String = BLOCK.replace(raw) { m -> "\n$START\n" + ensure(m.groupValues[1]) + "\n$END" }

    /** थंबनेल के लिए कहानी: लंबी हो तो शुरुआत + आख़िर */
    fun story(parts: List<String>): String {
        val all = parts.mapIndexed { i, p -> "[भाग ${i + 1}]\n" + p.trim() }.joinToString("\n\n")
        return if (all.length <= STORY_MAX) all else all.take(STORY_MAX * 2 / 3) + "\n…\n" + all.takeLast(STORY_MAX / 3)
    }

    fun request(title: String, cast: String, parts: List<String>, hasRef: Boolean, genre: String = ""): String = buildString {
        append(if (hasRef) "साथ में एक रेफरेंस थंबनेल फ़ोटो है। उसका लेआउट (चेहरे किस तरफ़, कितने पास, रंग, टेक्स्ट की जगह) वैसा ही रखो, पर स्टाइल साँचे वाली ही रहे और सब कुछ इस कहानी का हो।\n"
               else "कोई रेफरेंस फ़ोटो नहीं है - इस कहानी के लिए सबसे अच्छा थंबनेल खुद डिज़ाइन करो।\n")
        append("ऊपर बताए पक्के फ़ॉर्मेट में ही जवाब दो - हिंदी टेक्स्ट की 2 लाइनें और साँचे की हर [ ] भरा हुआ प्रॉम्प्ट।\n\nशीर्षक: ").append(title.ifBlank { "(बिना शीर्षक)" }).append('\n')
        if (genre.isNotBlank()) append("प्रकार: ").append(genre).append('\n')
        if (cast.isNotBlank()) append("पात्र-परिचय:\n").append(cast.trim()).append('\n')
        append("\n<<<कहानी\n").append(story(parts)).append("\n>>>")
    }

    private val BLOCK = Regex("""(?s)\s*$START\s*\n?(.*?)\n?\s*$END""")

    /** मुख्य प्रॉम्प्ट (कॉपी बटन के लिए). न मिले = "" */
    fun mainPrompt(text: String): String = BLOCK.find(text)?.groupValues?.get(1)?.trim()?.trim('"', '“', '”')?.trim().orEmpty()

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
                raw = StoryThumb.fix(out.text); text = StoryThumb.show(raw)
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
