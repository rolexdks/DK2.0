package com.dk.assistant.mascot

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/**
 * 26 दिसंबर 2026 (मालिक: "तस्वीर वाला गहरा नीला रोएँदार पात्र - DK चंदू 3D, होम स्क्रीन पर तैरे"):
 * चंदू का दिमाग़. हर frame बताता है: कौन सी GLB हलचल (clip), पिछली से कितना घुलना (cross-fade),
 * शरीर कितना घूमा (yaw), स्क्रीन पर कहाँ है (x 0..1, किनारे से झाँकना), उछाल (hop), हर shape key और
 * हर चिह्न (Zzz, ?, !!, 💢, दिल, आँसू, तारा, V) का पैमाना. कोई Android / Filament import नहीं -> JVM test.
 *
 * खाली समय: खड़ा (साँस, पलक, इधर-उधर देखना) / चलना (मुड़कर, रुककर) / बैठना / पेट के बल लेटना / हाथ हिलाना /
 *   आँख मारना / V / किनारे से झाँकना. देर तक कोई न छेड़े = जम्हाई -> नींद (Zzz). रात (22-6) में जल्दी और देर तक सोए,
 *   सुबह (6-11) अंगड़ाई लेकर उठे.
 * छूना: [tap] = खिलखिलाकर हँसी + उछाल + हँसी की आवाज़ ([takeGiggle]); जल्दी-जल्दी 3 बार = हाथ बाँधकर रूठे (💢),
 *   5 बार = ज़्यादा गुस्सा; [pet] (सहलाना) = आँखों में दिल; सोते में छूना = चौंककर उठे (!!); [hold] = हाथ-पैर हिलाए.
 * बात: [CALL_LISTEN] = चलना रोककर सामने देखे, सिर टेढ़ा; [CALL_THINK] = ऊपर ?; [CALL_SPEAK] = मुँह आवाज़ से,
 *   हाथ-सिर हिलें; [emotion] से खुशी / आँसू / हैरानी / तनी भौंहें; [star] = अच्छा काम पूरा = हाथ में चमकता तारा.
 *
 * सब बदलाव मुलायम: clip के बीच [FADE_S] का cross-fade, shape key / चिह्न / yaw / x सब धीरे-धीरे (exp smoothing).
 * [random] बाहर से - test में तय seed.
 */
class BuddyBrain(private val random: java.util.Random = java.util.Random()) {

    enum class Act {
        STAND, WALK, SIT, LIE, WAVE, WINK, VICTORY, PEEK, YAWN, SLEEP, STRETCH,
        LAUGH, ANGRY, FURIOUS, LOVE, SHY, STARTLE, HELD,
        LISTEN, THINK, TALK, STAR,
    }

    enum class Emotion { NONE, HAPPY, SAD, SURPRISE, ANGRY }

    companion object {
        const val CALL_NONE = MascotBrain.CALL_NONE
        const val CALL_LISTEN = MascotBrain.CALL_LISTEN
        const val CALL_THINK = MascotBrain.CALL_THINK
        const val CALL_SPEAK = MascotBrain.CALL_SPEAK

        const val FADE_S = 0.45f
        /** इतनी देर (सेकंड) कोई न छेड़े / बात न हो = जम्हाई -> नींद. रात में जल्दी */
        const val SLEEP_AFTER_DAY_S = 150f
        const val SLEEP_AFTER_NIGHT_S = 45f
        /** दिन की झपकी कितनी लंबी (सेकंड) */
        const val NAP_MIN_S = 70f
        const val NAP_MAX_S = 160f
        const val TAP_WINDOW_S = 2.5f
        const val TAPS_TO_SULK = 3
        const val TAPS_TO_FURY = 5
        /** चलने की रफ़्तार (स्क्रीन की चौड़ाई / सेकंड) */
        const val WALK_SPEED = 0.11f
        const val WALK_YAW = 72f
        const val STAR_S = 3.2f

        /** GLB के shape key (Blender वाले नाम) */
        val MORPHS = listOf(
            "Blink", "EyesHappy", "WinkL", "WinkR", "EyesWide", "EyesAngry", "EyesSad",
            "LookLeft", "LookRight", "LookUp", "LookDown",
            "MouthOpen", "MouthWide", "MouthO", "MouthFrown", "MouthShout", "MouthFlat",
            "BrowAngry", "BrowSad",
        )
        /** GLB की हड्डियाँ जिनका पैमाना Kotlin तय करता (animation में इनके channel नहीं) */
        val PROPS = listOf(
            "prop_zzz", "prop_q", "prop_excl", "prop_anger", "prop_hearts", "prop_hearteyes",
            "prop_tears", "prop_star", "prop_sparkle", "prop_vsign",
        )
        /** GLB की animations */
        val CLIPS = listOf(
            "Idle", "Walk", "Sit", "LieAwake", "Sleep", "Wave", "Wink", "Victory", "PeekL", "PeekR",
            "Yawn", "Stretch", "Laugh", "Angry", "Furious", "Love", "Shy", "Startle",
            "Listen", "Think", "Talk", "Happy", "Sad", "Surprise", "StarHold", "Held",
        )

        fun night(hour: Int) = hour >= 22 || hour < 6
        fun morning(hour: Int) = hour in 6..10

        /** DK के जवाब के शब्दों से भाव (हिंदी / हिंग्लिश / अंग्रेज़ी) */
        fun emotionOf(text: String?): Emotion {
            val t = text?.lowercase() ?: return Emotion.NONE
            if (t.isBlank()) return Emotion.NONE
            fun has(vararg w: String) = w.any { t.contains(it) }
            return when {
                has("माफ़", "माफ", "दुख", "दुःख", "अफ़सोस", "अफसोस", "उदास", "बुरा लगा", "नहीं हो पाया", "नहीं हो सका",
                    "sorry", "sad", "afsos", "maaf", "dukh", "failed", "couldn't", "could not", "unable") -> Emotion.SAD
                has("गुस्सा", "नाराज़", "नाराज", "angry", "gussa", "naraz") -> Emotion.ANGRY
                has("वाह", "अरे!", "सच में", "क्या बात", "wow", "really?", "omg", "kya baat", "arey", "अरे वाह") -> Emotion.SURPRISE
                has("बधाई", "शाबाश", "बढ़िया", "बहुत अच्छा", "खुश", "मज़ा", "हा हा", "हाहा", "😊", "great", "awesome",
                    "congrat", "badhai", "shabash", "badhiya", "happy", "haha", "done!", "हो गया!") -> Emotion.HAPPY
                else -> Emotion.NONE
            }
        }

        fun clipOf(a: Act, emotion: Emotion, peekSide: Int): String = when (a) {
            Act.STAND -> "Idle"
            Act.WALK -> "Walk"
            Act.SIT -> "Sit"
            Act.LIE -> "LieAwake"
            Act.WAVE -> "Wave"
            Act.WINK -> "Wink"
            Act.VICTORY -> "Victory"
            Act.PEEK -> if (peekSide > 0) "PeekR" else "PeekL"   // दाएँ किनारे पर = बीच (बाईं ओर) झुके
            Act.YAWN -> "Yawn"
            Act.SLEEP -> "Sleep"
            Act.STRETCH -> "Stretch"
            Act.LAUGH -> "Laugh"
            Act.ANGRY -> "Angry"
            Act.FURIOUS -> "Furious"
            Act.LOVE -> "Love"
            Act.SHY -> "Shy"
            Act.STARTLE -> "Startle"
            Act.HELD -> "Held"
            Act.LISTEN -> "Listen"
            Act.THINK -> "Think"
            Act.TALK -> when (emotion) {
                Emotion.SAD -> "Sad"
                Emotion.SURPRISE -> "Surprise"
                Emotion.HAPPY -> "Happy"
                else -> "Talk"
            }
            Act.STAR -> "StarHold"
        }

        /** बात / छूने वाली हालत - खाली समय की योजना इसमें दख़ल नहीं देती */
        private val REACT = setOf(Act.LAUGH, Act.ANGRY, Act.FURIOUS, Act.LOVE, Act.SHY, Act.STARTLE, Act.HELD, Act.STAR)
        private val TALKS = setOf(Act.LISTEN, Act.THINK, Act.TALK)
    }

    // ------------------------------------------------------------------ बाहर दिखने वाली हालत
    var act: Act = Act.STAND; private set
    var emotion: Emotion = Emotion.NONE; private set
    var clip: String = "Idle"; private set
    var clipT: Float = 0f; private set
    var prevClip: String? = null; private set
    var prevT: Float = 0f; private set
    /** 0 = पूरी पिछली, 1 = पूरी नई (Filament `applyCrossFade` का alpha, [MascotBrain] जैसा) */
    var fade: Float = 1f; private set
    /** शरीर का घूमना (डिग्री, + = स्क्रीन के दाएँ मुँह) */
    var yaw: Float = 0f; private set
    /** स्क्रीन पर जगह: 0 = बायाँ किनारा, 1 = दायाँ */
    var x: Float = 0.5f; private set
    /** झाँकते समय: -1 बायाँ किनारा, +1 दायाँ, 0 नहीं; [peekK] 0..1 कितना किनारे के पीछे */
    var peekSide: Int = 0; private set
    var peekK: Float = 0f; private set
    /** उछाल (मॉडल की इकाई, ऊपर) */
    var hop: Float = 0f; private set
    /** सो रहा है / बहुत कम हिल रहा = view कम fps पर चले (बैटरी) */
    val calm: Boolean get() = act == Act.SLEEP || (act == Act.STAND && fade >= 1f && quiet > 20f)

    private val w = FloatArray(MORPHS.size)
    private val wt = FloatArray(MORPHS.size)
    private val p = FloatArray(PROPS.size)
    private val pt = FloatArray(PROPS.size)
    fun weight(name: String): Float = MORPHS.indexOf(name).let { if (it < 0) 0f else w[it] }
    fun prop(name: String): Float = PROPS.indexOf(name).let { if (it < 0) 0f else p[it] }
    fun weights(): Map<String, Float> = MORPHS.indices.associate { MORPHS[it] to w[it] }
    fun props(): Map<String, Float> = PROPS.indices.associate { PROPS[it] to p[it] }

    // ------------------------------------------------------------------ अंदर
    private var now = 0f
    private var actT = 0f
    private var actLen = 4f
    private var quiet = 0f
    private var hour = 12
    private var targetX = 0.5f
    private var targetYaw = 0f
    private var nextBlink = 2f
    private var blinkT = -1f
    private var lookT = 3f
    private var lookX = 0f
    private var lookY = 0f
    private val taps = ArrayList<Float>()
    private var giggle = false
    private var sleptAtNight = false
    private var lastCall = CALL_NONE
    private var level = 0f

    /** हँसी की आवाज़ बजानी है? (एक बार true, फिर false) */
    fun takeGiggle(): Boolean { val g = giggle; giggle = false; return g }

    // ------------------------------------------------------------------ बाहर से घटनाएँ
    fun tap() {
        quiet = 0f
        if (act == Act.SLEEP || act == Act.YAWN) { taps.clear(); go(Act.STARTLE, 1.3f); return }
        taps.removeAll { now - it > TAP_WINDOW_S }
        taps += now
        when {
            taps.size >= TAPS_TO_FURY -> go(Act.FURIOUS, 3.2f)
            taps.size >= TAPS_TO_SULK -> go(Act.ANGRY, 4.0f)
            else -> { go(Act.LAUGH, 1.4f); giggle = true }
        }
    }

    /** प्यार से सहलाना (उँगली आगे-पीछे) */
    fun pet() {
        quiet = 0f
        taps.clear()
        if (act == Act.SLEEP) { go(Act.STARTLE, 1.3f); return }
        if (act != Act.LOVE) go(Act.LOVE, 3.0f) else actLen = actT + 2.4f
    }

    /** उँगली से पकड़ा / छोड़ा (खींचते समय) */
    fun hold(on: Boolean) {
        quiet = 0f
        if (on) { if (act != Act.HELD) go(Act.HELD, 1e6f) } else if (act == Act.HELD) go(Act.STAND, 2f)
    }

    /** अच्छा काम पूरा = हाथ में चमकता तारा */
    fun star() { quiet = 0f; go(Act.STAR, STAR_S) }

    fun setEmotion(e: Emotion) { emotion = e }

    /** host ने window को खींचकर कहीं और रखा = वहीं से चले */
    fun placeAt(nx: Float) { x = nx.coerceIn(0f, 1f); targetX = x; peekSide = 0 }

    // ------------------------------------------------------------------ हर frame
    fun step(dt0: Float, call: Int, level0: Float, hourNow: Int) {
        val dt = dt0.coerceIn(0f, 0.1f)
        now += dt
        actT += dt
        hour = hourNow
        level = if (level0 < 0f) 0f else level0.coerceIn(0f, 1f)
        if (call != CALL_NONE) quiet = 0f else quiet += dt
        talkState(call)
        if (act !in TALKS && act !in REACT) idlePlan()
        else if (act in REACT && actT >= actLen) go(Act.STAND, 2.5f)
        if (fade < 1f) fade = (fade + dt / FADE_S).coerceAtMost(1f)
        if (fade >= 1f) prevClip = null
        clipT += dt
        prevT += dt
        move(dt)
        face(dt)
        lastCall = call
    }

    private fun talkState(call: Int) {
        if (call == lastCall) return
        when (call) {
            CALL_LISTEN -> { emotion = Emotion.NONE; go(Act.LISTEN, 1e6f) }
            CALL_THINK -> go(Act.THINK, 1e6f)
            CALL_SPEAK -> go(Act.TALK, 1e6f)
            else -> if (act in TALKS) { go(Act.STAND, 3f); if (emotion == Emotion.HAPPY) star() }
        }
    }

    private fun go(a: Act, len: Float) {
        val c = clipOf(a, emotion, peekSide)
        if (a != Act.PEEK && act == Act.PEEK) peekSide = 0
        if (a != Act.SLEEP && act == Act.SLEEP) sleptAtNight = false
        act = a
        actT = 0f
        actLen = len
        if (c != clip) {
            prevClip = clip; prevT = clipT
            clip = c; clipT = 0f
            fade = 0f
        }
        if (a == Act.WALK) targetYaw = if (targetX > x) WALK_YAW else -WALK_YAW
        else if (a != Act.SLEEP && a != Act.LIE) targetYaw = 0f
    }

    private fun rnd(a: Float, b: Float) = a + (b - a) * random.nextFloat()

    /** खाली समय: अगली हरकत चुनना */
    private fun idlePlan() {
        val nightNow = night(hour)
        val sleepAfter = if (nightNow) SLEEP_AFTER_NIGHT_S else SLEEP_AFTER_DAY_S
        when (act) {
            Act.SLEEP -> {
                // रात में सोता रहे; सुबह हुई = अंगड़ाई. दिन की झपकी actLen के बाद ख़त्म
                if (sleptAtNight && !nightNow) { go(Act.STRETCH, 2.6f); return }   // सुबह (या स्क्रीन बंद रहकर दिन में लौटे) = अंगड़ाई
                if (!nightNow && !sleptAtNight && actT >= actLen) go(Act.STRETCH, 2.6f)
                return
            }
            Act.YAWN -> if (actT >= actLen) { sleptAtNight = nightNow; go(Act.SLEEP, rnd(NAP_MIN_S, NAP_MAX_S)) }
            Act.WALK -> if (abs(targetX - x) < 0.01f) {
                x = targetX
                if (x <= 0.001f || x >= 0.999f) { peekSide = if (x > 0.5f) 1 else -1; go(Act.PEEK, rnd(4f, 7f)) }
                else go(Act.STAND, rnd(1.5f, 3f))
            }
            else -> if (actT >= actLen) next(quiet >= sleepAfter)
        }
    }

    private fun next(sleepy: Boolean) {
        if (sleepy && act != Act.YAWN) { go(Act.YAWN, 2.6f); return }
        if (act != Act.STAND) { go(Act.STAND, rnd(2f, 5f)); return }
        val r = random.nextFloat()
        when {
            r < 0.36f -> walkTo(rnd(0.08f, 0.92f))
            r < 0.46f -> go(Act.SIT, rnd(6f, 12f))
            r < 0.53f -> go(Act.LIE, rnd(6f, 12f))
            r < 0.61f -> go(Act.WAVE, 2f * 2)
            r < 0.68f -> go(Act.WINK, 1.4f)
            r < 0.75f -> go(Act.VICTORY, 2.2f)
            r < 0.86f -> walkTo(if (random.nextBoolean()) 0f else 1f)      // किनारे जाकर झाँकना
            else -> go(Act.STAND, rnd(3f, 6f))
        }
    }

    private fun walkTo(tx: Float) {
        targetX = tx.coerceIn(0f, 1f)
        if (abs(targetX - x) < 0.04f) { go(Act.STAND, 2f); return }
        go(Act.WALK, 1e6f)
    }

    private fun ease(cur: Float, target: Float, rate: Float, dt: Float) = cur + (target - cur) * (1f - exp(-rate * dt))

    private fun move(dt: Float) {
        // चलना = पहले मुड़े, फिर चले; रुके = सामने मुड़े
        if (act == Act.WALK) {
            val dir = if (targetX > x) 1f else -1f
            targetYaw = dir * WALK_YAW
            if (abs(yaw - targetYaw) < 25f) {
                val stepX = WALK_SPEED * dt
                x = if (abs(targetX - x) <= stepX) targetX else x + dir * stepX
            }
        } else if (act == Act.STAND && fade >= 1f) {
            // खड़े-खड़े थोड़ा इधर-उधर मुड़ना
            targetYaw = 14f * sin(now * 0.31f)
        } else if (act in TALKS) targetYaw = 0f
        yaw = ease(yaw, targetYaw, 5f, dt)
        peekK = ease(peekK, if (act == Act.PEEK) 1f else 0f, 3f, dt)
        hop = when (act) {
            Act.LAUGH -> 0.10f * abs(sin(actT * PI.toFloat() / 0.45f)) * (1f - (actT / actLen).coerceIn(0f, 1f))
            Act.STARTLE -> if (actT < 0.45f) 0.16f * sin(actT * PI.toFloat() / 0.45f) else 0f
            Act.STAR -> if (actT < 0.5f) 0.07f * sin(actT * PI.toFloat() / 0.5f) else 0f
            else -> 0f
        }
    }

    private fun face(dt: Float) {
        wt.fill(0f); pt.fill(0f)
        fun m(n: String, v: Float) { wt[MORPHS.indexOf(n)] = v }
        fun pr(n: String, v: Float = 1f) { pt[PROPS.indexOf(n)] = v }
        var eyesFree = true
        when (act) {
            Act.SIT -> { m("EyesHappy", 1f); eyesFree = false }
            Act.WAVE -> m("MouthOpen", 0.35f)
            Act.WINK -> { m("WinkL", 1f); eyesFree = false }
            Act.VICTORY -> { m("WinkL", 1f); pr("prop_vsign"); eyesFree = false }
            Act.PEEK -> m(if (peekSide > 0) "LookLeft" else "LookRight", 0.7f)
            Act.YAWN -> { m("Blink", 0.85f); m("MouthO", 1f); pr("prop_zzz", (actT / actLen).coerceIn(0f, 1f)); eyesFree = false }
            Act.SLEEP -> { m("Blink", 1f); pr("prop_zzz"); eyesFree = false }
            Act.STRETCH -> { m("EyesHappy", 1f); m("MouthO", 0.7f); eyesFree = false }
            Act.LAUGH -> { m("EyesHappy", 1f); m("MouthOpen", 1f); eyesFree = false }
            Act.ANGRY -> { m("EyesAngry", 1f); m("BrowAngry", 1f); m("MouthFrown", 1f); pr("prop_anger"); eyesFree = false }
            Act.FURIOUS -> { m("EyesAngry", 1f); m("BrowAngry", 1f); m("MouthShout", 1f); pr("prop_anger"); eyesFree = false }
            Act.LOVE -> { m("EyesHappy", 1f); m("MouthOpen", 0.7f); pr("prop_hearteyes"); eyesFree = false }
            Act.SHY -> { m("EyesHappy", 1f); pr("prop_hearts"); eyesFree = false }
            Act.STARTLE -> { m("EyesWide", 1f); m("MouthO", 1f); pr("prop_excl"); eyesFree = false }
            Act.HELD -> { m("EyesWide", 0.6f); m("MouthO", 0.5f) }
            Act.LISTEN -> m("LookUp", 0.15f)
            Act.THINK -> { m("LookUp", 0.8f); m("LookRight", 0.3f); m("MouthFlat", 1f); pr("prop_q"); eyesFree = false }
            Act.TALK -> {
                // मुँह आवाज़ के ज़ोर से: धीमा = थोड़ा खुला, तेज़ = पूरा
                val l = level
                m("MouthWide", (l * 1.6f).coerceAtMost(1f))
                m("MouthOpen", ((l - 0.45f) * 1.8f).coerceIn(0f, 1f))
                when (emotion) {
                    Emotion.HAPPY -> { m("EyesHappy", 1f); eyesFree = false }
                    Emotion.SAD -> { m("EyesSad", 1f); m("BrowSad", 1f); pr("prop_tears"); if (l < 0.05f) m("MouthFrown", 1f) }
                    Emotion.SURPRISE -> { m("EyesWide", 1f); pr("prop_excl", if (actT < 2.5f) 1f else 0f); if (l < 0.05f) m("MouthO", 1f) }
                    Emotion.ANGRY -> { m("EyesAngry", 1f); m("BrowAngry", 1f) }
                    Emotion.NONE -> {}
                }
            }
            Act.STAR -> { m("EyesHappy", 1f); m("MouthOpen", 0.5f); pr("prop_star"); pr("prop_sparkle"); eyesFree = false }
            else -> {}
        }
        // पलक + आँखें इधर-उधर (जब आँखें खुली हों)
        nextBlink -= dt
        if (nextBlink <= 0f) { blinkT = 0f; nextBlink = rnd(2.2f, 5.5f) }
        if (blinkT >= 0f) {
            blinkT += dt
            if (blinkT > 0.18f) blinkT = -1f
        }
        lookT -= dt
        if (lookT <= 0f) {
            lookT = rnd(1.5f, 4f)
            val r = random.nextFloat()
            lookX = if (act in TALKS || r < 0.45f) 0f else rnd(-0.8f, 0.8f)
            lookY = if (act in TALKS || r < 0.6f) 0f else rnd(-0.4f, 0.5f)
        }
        if (eyesFree) {
            if (blinkT >= 0f) m("Blink", maxOf(wt[0], sin(blinkT / 0.18f * PI.toFloat())))
            if (act == Act.STAND || act == Act.SIT || act == Act.LIE || act == Act.WALK) {
                if (lookX > 0f) m("LookRight", lookX) else m("LookLeft", -lookX)
                if (lookY > 0f) m("LookUp", lookY) else m("LookDown", -lookY)
            }
        }
        val fast = act == Act.TALK
        for (i in w.indices) {
            val rate = if (fast && i in 11..16) 22f else if (i == 0) 30f else 9f
            // पलक का sine ख़ुद मुलायम है - उस पर ease लगाया तो पलक पूरी बंद ही नहीं होती थी
            w[i] = if (i == 0 && eyesFree && blinkT >= 0f) wt[i] else ease(w[i], wt[i], rate, dt)
        }
        for (i in p.indices) p[i] = ease(p[i], pt[i], if (pt[i] > p[i]) 9f else 6f, dt)
    }
}
