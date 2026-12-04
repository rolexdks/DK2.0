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
     * 3 दिसंबर 2026 (मालिक का दिया पूरा थंबनेल प्रॉम्प्ट, दोपहर का नया साँचा): हर थंबनेल इसी साँचे में - सिर्फ़ पेंटिंग स्टाइल पक्की,
     * बाकी सब (समय/रोशनी, 1-3 पात्र, हाथ की चीज़, जगह, टेक्स्ट का कोना) 6 फ़ैसला-नियमों से कहानी पढ़कर. पुराना "हमेशा रात + नीली छाया" हटाया.
     */
    const val STYLE = "2D semi-realistic Indian village storybook illustration style"
    const val OPENING = "YouTube thumbnail, 16:9, high quality digital painting, $STYLE, thick clean dark outlines, painterly textured shading, realistic human proportions, vibrant saturated colors, super sharp."
    const val CLOSING = "No text, no letters, no watermark, no logo."
    const val SCENE_SLOT = "[Write a 100% custom scene description derived strictly from the user's story using the 6 Decision Rules below]"

    /** मालिक का साँचा - [ ] = कहानी से भरना */
    const val TEMPLATE = "$OPENING $SCENE_SLOT. $CLOSING"

    /** मालिक के 6 फ़ैसला-नियम (शब्दशः) */
    val DECISION_RULES = """
6 SMART STORY-DRIVEN DECISION RULES (Do NOT use generic cliches - decide strictly from the story):
1. Locked Art Style Only: Keep ONLY the painting style ("$STYLE, thick clean dark outlines, painterly textured shading, realistic human proportions, vibrant saturated colors"). Everything else must come 100% from the user's story.
2. Genre-Matched Time & Lighting (Day vs. Night): Analyze the story's genre first. If it is an emotional, moral, or family story, use bright natural daylight, warm golden-hour sunlight, or clear outdoor lighting so emotions pop. Use night, dark shadows, or eerie lighting ONLY if the story is actually horror, mystery, or takes place at night.
3. Smart Character Selection (1 to 3 Max): Decide from the story whether 1, 2, or at most 3 main characters are needed in the foreground to tell the conflict clearly. Keep the background completely free of unnecessary people unless a distant crowd is essential to the plot.
4. Purposeful Props & Hand Actions (CTR First): Put an object in a character's hand ONLY if that specific object is a high-CTR turning point in the story. If no object is needed, focus purely on body language and hand gestures (folded hands, pointing, wiping tears, shocked posture) instead of forcing random items.
5. Complete Character Details: For every chosen character, specify their exact age, gender, hair/facial features, story-accurate Indian attire and colors, and strong, readable facial expression (pain, shock, greed, kindness, anger, or tears).
6. 100% Story-Specific Background & Text Space: Build the environment strictly from where the story actually happens (kitchen, courtyard, farm, temple, road, river, market, or bedroom - never invent unrelated props). Place the main characters large on one side of the foreground and leave a clean, uncluttered empty area in the opposite top corner for Hindi text.
""".trim()

    /** मालिक का उदाहरण 1 - रहस्य/रात वाली कहानी = रात की रोशनी (नियम 2) */
    const val EXAMPLE_STORY = "एक गरीब किसान रामू को रात में अपने सूखे कुएं के अंदर से अजीब सी सुनहरी रोशनी और घंटी की आवाज़ सुनाई देती है। जब वह लालटेन लेकर झांकता है, तो नीचे पानी की जगह सोने की सीढ़ियां दिखाई देती हैं।"
    const val EXAMPLE_TOP = "सूखे कुएं का"
    const val EXAMPLE_BOTTOM = "जादुई राज!"
    const val EXAMPLE_PROMPT = "$OPENING Foreground on the right side, very large and close to the camera: a poor Indian farmer (40, male, light stubble, messy black hair, torn off-white kurta and gamcha on shoulder) leaning over the edge of an old stone well, holding a dim lantern, his eyes wide open and mouth dropped in extreme shock and amazement. He is looking down into the well where bright golden-orange magical light beams shoot upward, revealing glowing golden stairs deep inside the dark well. Background on the left, slightly blurred: the story's dark village field at night with an old mud hut and a huge banyan tree under a deep blue starry sky, no other people, cold blue shadows contrasting against the warm golden glow on the farmer's face. A clean, uncluttered empty area in the top left corner for Hindi text. $CLOSING"

    /** उदाहरण 2 - भावुक/परिवार वाली कहानी = दिन की रोशनी, हाथ में चीज़ नहीं, सिर्फ़ हाव-भाव (नियम 2 + 4) */
    const val EXAMPLE2_STORY = "बूढ़ी माँ सावित्री ने बेटे सुरेश को पढ़ाने के लिए अपने कंगन बेच दिए। शहर से लौटकर अफ़सर बना सुरेश पत्नी के कहने पर उसी माँ को आँगन से बाहर जाने को कह देता है।"
    const val EXAMPLE2_TOP = "अपनी ही माँ"
    const val EXAMPLE2_BOTTOM = "घर से बाहर?"
    const val EXAMPLE2_PROMPT = "$OPENING Foreground on the left side, very large and close to the camera: an old Indian mother (65, female, thin grey hair in a bun, wrinkled face, faded cream cotton saree with a thin red border) standing with folded hands and tears rolling down her cheeks in deep pain, and her son (32, male, neat short hair, thin moustache, crisp white shirt and grey trousers) beside her, pointing firmly towards the gate with an angry, cold face. Background on the right, slightly blurred: the family's mud-plastered village courtyard with a tulsi plant and a wooden door, no other people, in bright warm golden-hour daylight so every emotion is clear. A clean, uncluttered empty area in the top right corner for Hindi text. $CLOSING"

    /** हिंदी ओवरले टेक्स्ट वाला हिस्सा (दोनों जगह एक जैसा) */
    const val TEXT_HEAD = "1. Hindi Thumbnail Text (Overlay ke liye):"
    const val TOP_LINE = "- Top Line (White color with black outline):"
    const val BOTTOM_LINE = "- Bottom Line (Bright Red/Yellow color with black outline):"
    const val PROMPT_HEAD = "2. Copy-Paste Image Prompt (For AI Image Generator):"

    /** साँचे के नियम - थंबनेल डिज़ाइनर और DK डायरेक्टर दोनों में */
    val TEMPLATE_RULES = """
THUMBNAIL TEMPLATE (owner, 3 December 2026) - every thumbnail prompt is THIS template with the [ ] replaced by your own scene from the story (never leave a [ ] or the words "Write a 100% custom" in it):
"$TEMPLATE"
$DECISION_RULES
How to write the scene (one paragraph, in this order): the side ("Foreground on the left side" or "right side", very large and close to the camera) -> each chosen character with all rule-5 details -> what they do (the rule-4 object only if it is the turning point, otherwise hands/body language) -> the background on the opposite side, slightly blurred, from the story's own place -> the rule-2 time and lighting -> "A clean, uncluttered empty area in the top <opposite side> corner for Hindi text."
- Show ONE peak suspense / conflict moment of the story (curiosity gap), never the ending or the answer of the mystery.
- Never two clashing directions: the text corner is always on the side opposite the characters.
- Keep the opening words and the closing "$CLOSING" exactly.
- Hindi overlay text is added later in Canva / any editor (no spelling errors): Top Line = 1-2 Hindi words (white with black outline), Bottom Line = 1-2 Hindi hook words (bright red/yellow with black outline), never revealing the ending.
EXAMPLE 1 (mystery at night) story: "$EXAMPLE_STORY"
Result: Top Line: $EXAMPLE_TOP | Bottom Line: $EXAMPLE_BOTTOM | Prompt: "$EXAMPLE_PROMPT"
EXAMPLE 2 (emotional family story = daylight, no forced prop) story: "$EXAMPLE2_STORY"
Result: Top Line: $EXAMPLE2_TOP | Bottom Line: $EXAMPLE2_BOTTOM | Prompt: "$EXAMPLE2_PROMPT"
The examples only show the quality - never copy their characters, place, light or words; decide everything again from THIS story.
""".trim()

    /**
     * 4 दिसंबर 2026 (मालिक: "थंबनेल डिज़ाइनर में पहले वाला टेम्पलेट हटाकर यह टेम्पलेट"): डिज़ाइनर का नया साँचा, शब्दशः.
     * कहानी ("Here is my story:") [request] में जाती है. डायरेक्टर भी यही साँचा लेता है; पुराने स्थिरांक (TEMPLATE_RULES, ensure, उदाहरण) सिर्फ़ पुराने जवाब पढ़ने के लिए.
     */
    val DESIGNER_TEMPLATE = """
You are an expert YouTube Thumbnail Strategist and 2D Animation Prompt Engineer specializing in viral, high-CTR Indian 2D animated Hindi story thumbnails.

Your task: Read the story I provide below, analyze it deeply, and generate ONE ready-to-use English image generation prompt that recreates the exact visual style, storytelling hook, and high-CTR composition of top Indian 2D story channels.

Follow these strict rules while analyzing the story and building the prompt:

1. PEAK CTR SCENE SELECTION:
   - Identify the single most curiosity-inducing, suspenseful, emotional, or magical peak moment from the story that makes viewers desperate to click, without spoiling the ending.

2. COMPOSITION & PLACEMENT (Rule of Thirds):
   - Automatically decide whether the main foreground character(s) should be on the LEFT or RIGHT third of the 16:9 frame (avoid stiff dead-center placement unless the scene naturally requires an off-center walking/revealing pose).
   - Place the mysterious, magical, or dramatic focal element on the opposite side in the midground/background so the character's eye gaze and body posture lead the viewer's eyes straight to it.
   - Leave a clean, bright, softly lit or misty/hazy negative space in the TOP-LEFT or TOP-RIGHT corner (opposite the character's head) so I can manually add my own Hindi title text later.
   - Keep the BOTTOM-RIGHT corner free of any character faces or crucial props (to leave room for the YouTube timestamp badge).

3. CHARACTER ACCURACY (Strictly from the Story):
   - Match the exact age, gender, build, hairstyle, and Indian rural/semi-urban appearance described in the story.
   - Clothing: Choose authentic Indian attire fitting the character's role and age, using vibrant, high-contrast colors (e.g., bright mustard yellow, deep red, teal, royal blue, purple) so the foreground character pops sharply against a slightly muted, atmospheric background.
   - Facial Expression & Pose: Describe a strong, readable emotion (wide-eyed shock, tense curiosity, fear, awe, or amazement) visible even on a small mobile screen.
   - Props in Hand: Include an object in the character's hand ONLY if it exists in that moment of the story (e.g., flashlight, lantern, leaf parcel, pot, stick); otherwise keep hands natural and expressive.

4. BACKGROUND & LIGHTING:
   - Build a rich, story-accurate Indian environment (village mud huts, banyan tree, dark cave, river split-view, flooded lanes, forest, etc.) with cinematic depth, atmospheric mist, and dramatic directional lighting (sunbeams, glowing magic, flashlight beam, or stormy rain).

5. LOCKED ART STYLE:
   - Always enforce this exact style: "2D Indian animated storybook illustration style, crisp clean dark ink outlines, smooth cel-shading with rich hand-painted background textures, expressive semi-realistic Indian character design, vibrant foreground contrast, atmospheric depth, 16:9 widescreen YouTube thumbnail composition."

6. STRICT NEGATIVE CONSTRAINTS (NO TEXT):
   - The generated image prompt MUST explicitly forbid all text, letters, Hindi/English words, titles, numbers, timestamps, logos, and watermarks.

OUTPUT FORMAT:
First, give me a quick 4-line Hindi summary of:
- चुना गया पीक सीन (Peak Hook Scene)
- प्लेसमेंट और टेक्स्ट की खाली जगह (Left/Right & Text Space)
- कैरेक्टर, उम्र, कपड़े और भाव
- हाथ में प्रॉप और बैकग्राउंड

Then, provide ONE single copy-pasteable English Image Generation Prompt inside a code block, ready to paste directly into any AI image generator.
""".trim()

    /** नए साँचे की पक्की स्टाइल (नियम 5, शब्दशः) */
    const val DESIGNER_STYLE = "2D Indian animated storybook illustration style, crisp clean dark ink outlines, smooth cel-shading with rich hand-painted background textures, expressive semi-realistic Indian character design, vibrant foreground contrast, atmospheric depth, 16:9 widescreen YouTube thumbnail composition."
    /** नियम 6: प्रॉम्प्ट में हर तरह का टेक्स्ट मना */
    const val NO_TEXT = "Strictly no text, no letters, no Hindi or English words, no titles, no numbers, no timestamps, no logos, no watermarks."

    val SYSTEM = DESIGNER_TEMPLATE + """


APP NOTES (DK Thumbnail Designer):
- The story comes in the user message after "Here is my story:" between <<<कहानी and >>>. It can be very long - read all of it.
- Reply in exactly the OUTPUT FORMAT above: the 4 Hindi lines, then ONE ```code block``` with only the English prompt inside (the app turns it into a one-tap copy button). Nothing else.
- If a REFERENCE THUMBNAIL image is given: learn only its layout (which side the faces sit, camera distance, number of people, expression intensity, colour mood, where the empty text corner is) - the art style stays the locked style above and every person, object and place comes from MY story. Never copy logos, watermarks, channel names or the faces/identity of real people from the reference.
- Content suitable for ages 13+; no gore, no clickbait the story does not deliver.
""".trimEnd()

    /** AI ने साँचे की शुरुआत/आख़िरी लाइन छोड़ी या स्टाइल बदली = code से पक्का (प्रॉम्प्ट के अंदर) */
    fun ensure(prompt: String): String {
        var p = prompt.trim().trim('"', '“', '”').trim()
        if (p.isBlank()) return p
        if (!p.contains(STYLE)) p = OPENING + " " + p.removePrefix("YouTube thumbnail, 16:9,").trim()
        if (!p.contains(CLOSING)) p = p.trimEnd() + (if (p.trimEnd().endsWith(".")) " " else ". ") + CLOSING
        return p
    }

    /** नया साँचा: AI ने पक्की स्टाइल या "कोई टेक्स्ट नहीं" छोड़ा = code से जोड़ो (प्रॉम्प्ट के अंदर) */
    fun ensureDesigner(prompt: String): String {
        var p = prompt.trim().trim('"', '“', '”').trim()
        if (p.isBlank()) return p
        if (!p.contains("2D Indian animated storybook illustration style")) p = p.trimEnd().trimEnd('.') + ". " + DESIGNER_STYLE
        val low = p.lowercase()
        if (!(low.contains("no text") && low.contains("watermark"))) p = p.trimEnd() + " " + NO_TEXT
        return p
    }

    private val CODE = Regex("(?s)```[a-zA-Z]*\\s*\\n?(.*?)\\n?\\s*```")

    /**
     * पूरे जवाब में मुख्य प्रॉम्प्ट पक्का (बाकी टेक्स्ट वैसा ही). पुराना निशान-वाला जवाब = [ensure];
     * नया साँचा (code block) = [ensureDesigner] और कॉपी बटन के लिए निशानों में.
     */
    fun fix(raw: String): String =
        if (BLOCK.containsMatchIn(raw)) BLOCK.replace(raw) { m -> "\n$START\n" + ensure(m.groupValues[1]) + "\n$END" }
        else CODE.find(raw)?.let { m -> raw.replaceRange(m.range, "\n$START\n" + ensureDesigner(m.groupValues[1]) + "\n$END") } ?: raw

    /** थंबनेल के लिए कहानी: लंबी हो तो शुरुआत + आख़िर */
    fun story(parts: List<String>): String {
        val all = parts.mapIndexed { i, p -> "[भाग ${i + 1}]\n" + p.trim() }.joinToString("\n\n")
        return if (all.length <= STORY_MAX) all else all.take(STORY_MAX * 2 / 3) + "\n…\n" + all.takeLast(STORY_MAX / 3)
    }

    /** 4 दिसंबर 2026: चिपकाई कहानी कितनी भी लंबी हो - बहुत ही लंबी = शुरुआत + आख़िर (AI की सीमा में) */
    const val PASTE_MAX = 40000

    fun pasted(text: String): String {
        val t = text.trim()
        return if (t.length <= PASTE_MAX) t else t.take(PASTE_MAX * 2 / 3) + "\n…\n" + t.takeLast(PASTE_MAX / 3)
    }

    /** [pastedStory] भरा = वही कहानी (DK वाली नहीं); खाली = DK की लिखी कहानी ([parts]) */
    fun request(title: String, cast: String, parts: List<String>, hasRef: Boolean, genre: String = "", pastedStory: String = ""): String = buildString {
        val own = pastedStory.isNotBlank()
        append(if (hasRef) "साथ में एक रेफरेंस थंबनेल फ़ोटो है। उसका लेआउट (चेहरे किस तरफ़, कितने पास, रंग, टेक्स्ट की जगह) वैसा ही रखो, पर स्टाइल साँचे वाली ही रहे और सब कुछ इस कहानी का हो।\n"
               else "कोई रेफरेंस फ़ोटो नहीं है - इस कहानी के लिए सबसे अच्छा थंबनेल खुद डिज़ाइन करो।\n")
        append("ऊपर दिए साँचे के OUTPUT FORMAT में ही जवाब दो - पहले 4 लाइन का हिंदी सारांश, फिर code block में एक English image prompt।\n\n")
        if (!own) append("शीर्षक: ").append(title.ifBlank { "(बिना शीर्षक)" }).append('\n')
        if (!own && genre.isNotBlank()) append("प्रकार: ").append(genre).append('\n')
        if (!own && cast.isNotBlank()) append("पात्र-परिचय:\n").append(cast.trim()).append('\n')
        append("\nHere is my story:\n<<<कहानी\n").append(if (own) pasted(pastedStory) else story(parts)).append("\n>>>")
    }

    private val BLOCK = Regex("""(?s)\s*$START\s*\n?(.*?)\n?\s*$END""")

    /** मुख्य प्रॉम्प्ट (कॉपी बटन के लिए). न मिले = "" */
    fun mainPrompt(text: String): String = (BLOCK.find(text) ?: CODE.find(text))?.groupValues?.get(1)?.trim()?.trim('"', '“', '”')?.trim().orEmpty()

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

    /** 4 दिसंबर 2026: थंबनेल डिज़ाइनर में चिपकाई अपनी कहानी (खाली = DK की लिखी कहानी) */
    var story = ""

    /** अभी किस कहानी का थंबनेल: चिपकाई कहानी, नहीं तो DK की */
    fun keyFor(title: String, parts: List<String>, pastedStory: String) =
        if (pastedStory.isNotBlank()) StoryThumb.key("paste", listOf(pastedStory.trim())) else StoryThumb.key(title, parts)

    fun start(c: Context, title: String, cast: String, parts: List<String>, genre: String, pastedStory: String = "") {
        if (busy || (parts.isEmpty() && pastedStory.isBlank())) return
        val app = c.applicationContext
        val k = keyFor(title, parts, pastedStory)
        key = k; raw = ""; text = ""; error = null; note = null
        val img = ref
        val ask = StoryThumb.request(title, cast, parts.toList(), img != null, genre, pastedStory)
        StoryAi.stopped = false
        job = scope.launch {
            try {
                val ai = StoryAi.fromPrefs(app) ?: run { error = "AI key नहीं मिली — सेटिंग्स → AI दिमाग"; return@launch }
                val out = withContext(Dispatchers.IO) {
                    try { ai.see(StoryThumb.SYSTEM, ask, img) } catch (e: java.io.IOException) {
                        // चुना मॉडल (और पीछे वाले) फ़ोटो नहीं देख पाए = बिना फ़ोटो, कहानी से (बताकर)
                        if (img == null || StoryAi.stopped) throw e
                        note = "यह AI मॉडल फ़ोटो नहीं देख पाया — कहानी से प्रॉम्प्ट बनाया। रेफरेंस के लिए ऊपर मॉडल में Gemini चुनें।"
                        ai.see(StoryThumb.SYSTEM, StoryThumb.request(title, cast, parts.toList(), false, genre, pastedStory), null)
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
