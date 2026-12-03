package com.dk.assistant

import com.dk.assistant.dkai.DkaiKit

/**
 * 3 दिसंबर 2026 दोपहर 3:42 (मालिक: "आवाज़ बनाओ दबाऊँ तो जितने किरदार उतनी आवाज़ें - पुरुष, महिला, बच्चा - कहानी के हिसाब से जो
 * सबसे सही बैठे वही अपने-आप चुनी जाए; बच्चे के लिए बच्चे वाली सबसे बढ़िया आवाज़").
 * पहले: सिर्फ़ लिंग से सूची में अगली आवाज़. अब: लिंग + उम्र (बच्चा / जवान / बड़ा / बुज़ुर्ग) + स्वभाव (खलनायक / नरम) से
 * Gemini की 30 आवाज़ों में से सबसे सही (हर आवाज़ का अपना रंग - Leda = youthful, Gacrux = mature, Algenib = gravelly ...).
 * उम्र: पहले कहानी की योजना ([StoryBible] के किरदार की उम्र), फिर AI स्क्रिप्ट का अंदाज़ ("child", "old"), फिर नाम/रिश्ता (दादी, मुन्ना).
 * Pure logic = JUnit: StoryCastTest
 */
object StoryCast {
    enum class Age { CHILD, YOUNG, ADULT, OLD }

    /** लिंग + उम्र -> सबसे सही Gemini आवाज़ें (api नाम, पहले = सबसे बढ़िया) */
    private val FIT: Map<Pair<Boolean, Age>, List<String>> = mapOf(
        (true to Age.CHILD) to listOf("Leda", "Laomedeia", "Autonoe", "Zephyr", "Despina"),
        (false to Age.CHILD) to listOf("Puck", "Fenrir", "Sadachbia", "Achird", "Iapetus"),
        (true to Age.YOUNG) to listOf("Zephyr", "Autonoe", "Despina", "Erinome", "Aoede", "Laomedeia", "Leda"),
        (false to Age.YOUNG) to listOf("Achird", "Iapetus", "Umbriel", "Algieba", "Sadachbia", "Puck"),
        (true to Age.ADULT) to listOf("Kore", "Sulafat", "Callirrhoe", "Pulcherrima", "Despina", "Erinome", "Aoede"),
        (false to Age.ADULT) to listOf("Orus", "Alnilam", "Charon", "Schedar", "Rasalgethi", "Algieba", "Umbriel"),
        (true to Age.OLD) to listOf("Gacrux", "Vindemiatrix", "Achernar", "Sulafat", "Callirrhoe"),
        (false to Age.OLD) to listOf("Zubenelgenubi", "Algenib", "Sadaltager", "Enceladus", "Charon", "Schedar"),
    )
    /** खलनायक = सख़्त / खुरदुरी आवाज़ पहले */
    private val VILLAIN = mapOf(true to listOf("Kore", "Pulcherrima", "Gacrux"), false to listOf("Algenib", "Alnilam", "Orus", "Enceladus"))
    /** कहानी सुनाने वाला = गर्म, साफ़ आवाज़ */
    private val NARRATOR = mapOf(true to listOf("Sulafat", "Vindemiatrix", "Callirrhoe", "Kore"), false to listOf("Charon", "Rasalgethi", "Schedar", "Orus"))

    private val CHILD_W = listOf("child", "kid", "baby", "toddler", "बच्चा", "बच्ची", "बच्चे", "बालक", "बालिका", "मुन्ना", "मुन्नी", "छोटू", "छुटकी", "गुड़िया", "बबलू", "पिंटू", "चिंटू", "गोलू")
    private val OLD_W = listOf("old", "elder", "elderly", "aged", "grand", "बूढ़", "बुज़ुर्ग", "बुजुर्ग", "दादी", "दादा", "नानी", "नाना", "बाबा", "अम्मा जी", "वृद्ध", "बुढ़िया", "दादाजी", "दादीमाँ")
    private val YOUNG_W = listOf("young", "teen", "youth", "college", "जवान", "युवा", "किशोर", "लड़का", "लड़की", "बेटा", "बेटी", "बिटिया", "छात्र")
    private val VILLAIN_W = listOf("villain", "evil", "cruel", "greedy", "cunning", "menacing", "sinister", "wicked", "खलनायक", "लालची", "दुष्ट", "ज़ालिम", "जालिम", "साहूकार", "चालाक")

    /** अंग्रेज़ी शब्द = पूरा शब्द ("bold" में "old" नहीं), हिंदी = शब्द का हिस्सा भी (बूढ़ा / बूढ़ी) */
    private fun has(t: String, ws: List<String>) = ws.any { w ->
        if (w.first() in 'a'..'z') Regex("(?<![a-z])" + Regex.escape(w), RegexOption.IGNORE_CASE).containsMatchIn(t) else t.contains(w)
    }

    /** "8 साल" / "70" / "बूढ़ी" -> उम्र. न पता = null */
    fun ageOf(text: String): Age? {
        val t = text.trim()
        if (t.isEmpty()) return null
        Regex("\\d{1,3}").find(t)?.value?.toIntOrNull()?.let { n ->
            return when { n < 13 -> Age.CHILD; n < 25 -> Age.YOUNG; n < 55 -> Age.ADULT; else -> Age.OLD }
        }
        return when { has(t, CHILD_W) -> Age.CHILD; has(t, OLD_W) -> Age.OLD; has(t, YOUNG_W) -> Age.YOUNG; else -> null }
    }

    /** एक किरदार: योजना की उम्र + स्क्रिप्ट का अंदाज़ + नाम -> उम्र (न पता = बड़ा) */
    fun age(name: String, tones: List<String>, planAge: String = "", planText: String = ""): Age =
        ageOf(planAge) ?: tones.firstNotNullOfOrNull { ageOf(it) } ?: ageOf(name) ?: ageOf(planText) ?: Age.ADULT

    fun villain(tones: List<String>, planText: String = ""): Boolean = has(tones.joinToString(" ") + " " + planText, VILLAIN_W)

    data class Who(val female: Boolean, val age: Age, val villain: Boolean = false)

    /** हर किरदार की सबसे सही आवाज़ - पिछले भाग वाली वही; कोई दो किरदार एक आवाज़ में नहीं (30 ख़त्म = फिर से) */
    fun cast(speakers: Map<String, Who>, keep: Map<String, DkaiKit.StudioVoice> = emptyMap()): Map<String, DkaiKit.StudioVoice> {
        val all = DkaiKit.STUDIO_VOICES
        val byApi = all.associateBy { it.api }
        val out = LinkedHashMap<String, DkaiKit.StudioVoice>()
        val used = HashSet<String>()
        for ((n, w) in speakers) keep[n]?.takeIf { it.female == w.female && it.api !in used }?.let { out[n] = it; used += it.api }
        // नाम ही किसी आवाज़ का नाम (Swara / Dadi) = वही, पर सिर्फ़ तब जब उम्र से भी मेल खाए (बच्चे "Raghav" को बड़े की आवाज़ नहीं)
        for ((n, w) in speakers) if (n !in out) all.firstOrNull { it.name.equals(n.trim(), true) && it.female == w.female && it.api !in used && it.api in FIT.getValue(w.female to w.age) }?.let { out[n] = it; used += it.api }
        // कम अच्छे विकल्प वाले पहले (बच्चे, बुज़ुर्ग, खलनायक), फिर Narrator, फिर बाकी
        val order = speakers.entries.sortedBy { (n, w) -> when { n == NARRATOR_NAME -> 1; w.age == Age.CHILD || w.age == Age.OLD || w.villain -> 0; else -> 2 } }
        for ((n, w) in order) {
            if (n in out) continue
            val pref = when {
                n == NARRATOR_NAME -> NARRATOR.getValue(w.female)
                w.villain -> VILLAIN.getValue(w.female) + FIT.getValue(w.female to w.age)
                else -> FIT.getValue(w.female to w.age)
            }
            val v = pref.firstOrNull { it !in used }?.let { byApi[it] }
                ?: all.firstOrNull { it.female == w.female && it.api !in used }
                ?: byApi[pref.first()] ?: all.first { it.female == w.female }
            out[n] = v; used += v.api
        }
        return LinkedHashMap<String, DkaiKit.StudioVoice>().apply { for (n in speakers.keys) out[n]?.let { put(n, it) } }
    }

    const val NARRATOR_NAME = "Narrator"

    /** सेव की फ़ाइल का नाम: "शीर्षक - भाग 2.m4a" (फ़ाइल में न चलने वाले अक्षर हटे) */
    fun fileName(title: String, part: Int, ext: String): String =
        title.ifBlank { "कहानी" }.replace(Regex("[\\\\/:*?\"<>|\n\r\t]"), " ").replace(Regex("\\s+"), " ").trim().take(60) + " - भाग ${part + 1}." + ext.ifBlank { "m4a" }

    /** स्क्रिप्ट की लाइनें + कहानी की योजना -> हर बोलने वाले का लिंग/उम्र/स्वभाव */
    fun who(lines: List<DkaiKit.Line>, bible: StoryBible?): Map<String, Who> {
        val out = LinkedHashMap<String, Who>()
        val tones = lines.groupBy({ it.speaker }, { it.tone })
        for (l in lines) {
            if (out.containsKey(l.speaker)) continue
            val p = bible?.characters?.firstOrNull { it.name.isNotBlank() && (it.name.trim() == l.speaker.trim() || l.speaker.contains(it.name.trim()) || it.name.contains(l.speaker.trim())) }
            // परिवार/मकसद में दूसरों का ज़िक्र ("दो बच्चों की माँ", "लालची साहूकार से लड़ना") - इसलिए सिर्फ़ उसका अपना समाज/स्वभाव
            val ts = tones[l.speaker].orEmpty()
            val self = p?.social.orEmpty()
            out[l.speaker] = Who(l.female, if (l.speaker == NARRATOR_NAME) Age.ADULT else age(l.speaker, ts, p?.age.orEmpty(), self),
                l.speaker != NARRATOR_NAME && villain(ts, listOfNotNull(p?.nature, p?.social).joinToString(" ")))
        }
        return out
    }

    /** स्क्रीन पर: "बच्चा / जवान / बड़ा / बुज़ुर्ग" */
    fun label(a: Age): String = when (a) { Age.CHILD -> "बच्चा"; Age.YOUNG -> "जवान"; Age.ADULT -> "बड़ा"; Age.OLD -> "बुज़ुर्ग" }

    /** AI स्क्रिप्ट वाले को: हर लाइन में उम्र भी लिखो */
    const val AGE_RULE = "\n- In the bracket also write the speaker's age group as one word: child, young, adult or old (e.g. `Munna (male, child, excited): ...`, `Dadi (female, old, gentle): ...`). Keep the same age group for a character in every line."
}
