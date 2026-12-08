package com.dk.assistant.fx

import com.dk.assistant.Mode
import kotlin.math.PI
import kotlin.math.sin

/** सुनते/बोलते समय स्क्रीन के किनारों की चमक - कब और किस रंग में */
object EdgeGlowRules {
    /**
     * v4.x: रंग-बिरंगी चमक - ये रंग एक के बाद एक स्क्रीन के चारों किनारों (और कोनों) पर घूमते रहते हैं.
     * आख़िरी = पहला, ताकि घेरे में कहीं जोड़ न दिखे.
     * 7 दिसंबर 2026 (मालिक): 7 रंग - नीला, सियान, हरा, पीला, नारंगी, गुलाबी, बैंगनी (फिर नीला).
     */
    val RAINBOW = intArrayOf(
        0xFF2F6BFF.toInt(), 0xFF00E5FF.toInt(), 0xFF34FF6B.toInt(), 0xFFFFE600.toInt(),
        0xFFFF9500.toInt(), 0xFFFF2DCB.toInt(), 0xFFB04DFF.toInt(), 0xFF2F6BFF.toInt()
    )

    /** रंग कितनी तेज़ घूमें (पूरे चक्कर प्रति सेकंड): सुनते समय आवाज़ के साथ, सोचते समय तेज़, बोलते समय मध्यम */
    fun flowSpeed(mode: Mode, level: Float, reducedMotion: Boolean): Float {
        if (reducedMotion) return 0f
        return when (mode) {
            Mode.LISTENING -> 0.18f + 0.35f * level.coerceIn(0f, 1f)
            Mode.THINKING, Mode.WORKING -> 0.45f
            Mode.SPEAKING -> 0.28f
            Mode.IDLE -> 0.10f
        }
    }

    const val VIOLET = 0xFF8B5CF6.toInt()   // सुन रहा
    const val AMBER = 0xFFFFB300.toInt()    // v3.88: सोच रहा (अलग रंग)
    const val PINK = 0xFFFF6FAE.toInt()     // बोल रहा
    const val RED = 0xFFFF7A85.toInt()      // गड़बड़
    /** 7 दिसंबर 2026: गड़बड़ वाली चेतावनी की चमक - साफ़ लाल, पर आँखों में न चुभे */
    const val WARN_RED = 0xFFFF3B4A.toInt()

    /** null = चमक नहीं दिखानी */
    fun color(enabled: Boolean, live: Boolean, mode: Mode, error: Boolean = false): Int? {
        if (!enabled) return null
        if (error) return RED
        if (!live && mode == Mode.IDLE) return null
        return when (mode) {
            Mode.SPEAKING -> PINK
            Mode.LISTENING -> VIOLET
            Mode.THINKING, Mode.WORKING -> AMBER
            Mode.IDLE -> if (live) VIOLET else null
        }
    }

    /** चमक की तेज़ी 0..1 (धीमी साँस); motion बंद = स्थिर */
    fun intensity(mode: Mode, level: Float, t: Float, reducedMotion: Boolean): Float {
        if (reducedMotion) return 0.75f
        return when (mode) {
            Mode.LISTENING -> (0.55f + 0.45f * level.coerceIn(0f, 1f)).coerceIn(0f, 1f)
            Mode.SPEAKING -> 0.7f + 0.3f * sin(t * 6f)
            Mode.IDLE -> 0.35f + 0.15f * sin(t * 1.5f)
            else -> 0.55f + 0.2f * sin(t * 3f)
        }.coerceIn(0f, 1f)
    }

    // ------------------------------------------------------------------ 7 दिसंबर 2026: 7-रंग वाली चलती चमक (v2)

    /** DK की हालत -> चमक का रूप. OFF = कुछ नहीं बनता (बैटरी नहीं) */
    enum class Look { OFF, READY, LISTENING, THINKING, SPEAKING, WORKING }

    /** DK बंद (Live नहीं, कुछ नहीं कर रहा) या स्विच बंद = OFF; Live में खाली बैठा = READY */
    fun look(enabled: Boolean, live: Boolean, mode: Mode): Look {
        if (!enabled) return Look.OFF
        return when (mode) {
            Mode.IDLE -> if (live) Look.READY else Look.OFF
            Mode.LISTENING -> Look.LISTENING
            Mode.THINKING -> Look.THINKING
            Mode.SPEAKING -> Look.SPEAKING
            Mode.WORKING -> Look.WORKING
        }
    }

    /** रंग-तरीके (Settings → किनारों की चमक) */
    const val STYLE_RAINBOW = "rainbow"
    const val STYLE_OCEAN = "ocean"
    const val STYLE_SUNSET = "sunset"
    val STYLES = listOf(
        STYLE_RAINBOW to "इंद्रधनुष — 7 रंग (नीला, सियान, हरा, पीला, नारंगी, गुलाबी, बैंगनी)",
        STYLE_OCEAN to "समंदर — नीला, सियान, बैंगनी",
        STYLE_SUNSET to "सूर्यास्त — पीला, नारंगी, गुलाबी, बैंगनी"
    )
    fun validStyle(s: String?): String = if (STYLES.any { it.first == s }) s!! else STYLE_RAINBOW

    /** 7 रंग (सिर्फ़ एक बार, बिना दोहराए) - पूँछ से सिर तक इसी क्रम में */
    val SEVEN = RAINBOW.copyOf(7)
    private val OCEAN = intArrayOf(0xFF2F6BFF.toInt(), 0xFF00B3FF.toInt(), 0xFF00E5FF.toInt(), 0xFF5B8CFF.toInt(), 0xFF8B5CF6.toInt(), 0xFFB04DFF.toInt())
    private val SUNSET = intArrayOf(0xFFFFE600.toInt(), 0xFFFFB300.toInt(), 0xFFFF9500.toInt(), 0xFFFF5E7E.toInt(), 0xFFFF2DCB.toInt(), 0xFFB04DFF.toInt())
    /** सुनते समय: नीला + सियान (मालिक का नियम) */
    val LISTEN = intArrayOf(0xFF2F6BFF.toInt(), 0xFF00B3FF.toInt(), 0xFF00E5FF.toInt(), 0xFF7DF9FF.toInt(), 0xFF00E5FF.toInt(), 0xFF2F6BFF.toInt())

    fun palette(style: String): IntArray = when (validStyle(style)) {
        STYLE_OCEAN -> OCEAN
        STYLE_SUNSET -> SUNSET
        else -> SEVEN
    }

    /** पूरा घेरा (बिना जोड़): रंग + पहला रंग आख़िर में */
    fun ringColors(p: IntArray): IntArray = IntArray(p.size + 1) { p[it % p.size] }

    /**
     * चलती लकीर का रंग-क्रम (SweepGradient के लिए, 0..1 = पूरा घेरा):
     * 0 (पूँछ = End Point, पारदर्शी) -> रंग धीरे-धीरे तेज़ -> [TRAIL] (सिर = Start Point, सबसे तेज़) -> बाकी घेरा पारदर्शी.
     * [steps] टुकड़े = रंगों के बीच कोई सीधा जोड़ / टुकड़ा न दिखे.
     */
    fun trailStops(p: IntArray, steps: Int = 28, colors: IntArray = IntArray(steps + 3), pos: FloatArray = FloatArray(steps + 3)): Pair<IntArray, FloatArray> {
        for (i in 0..steps) {
            val f = i / steps.toFloat()                       // पूँछ 0 -> सिर 1
            val c = mix(p, f)
            // पूँछ नरम (smoothstep), सिर पूरा; सिर पर हल्की "नोक" - तीखा कटाव नहीं
            val a = smooth(0f, 0.55f, f) * (0.55f + 0.45f * f)
            colors[i] = withAlpha(c, a)
            pos[i] = f * (TRAIL - HEAD_SOFT)
        }
        colors[steps + 1] = withAlpha(p.last(), 0f); pos[steps + 1] = TRAIL
        colors[steps + 2] = withAlpha(p.first(), 0f); pos[steps + 2] = 1f
        return colors to pos
    }

    /** लकीर = आधा घेरा. आधा = सिर और पूँछ हमेशा ठीक आमने-सामने (180°) - दोनों बराबर चाल से चलते हैं, कोनों पर भी */
    const val TRAIL = 0.5f
    // ---------------------------------------------------------------- 8 दिसंबर 2026 (रात, मालिक): दो सफ़ेद पट्टियाँ (आमने-सामने), हर एक पूरी सफ़ेद, 2-3 इंच लंबी, पतली साफ़ रोशनी
    /**
     * सफ़ेद पट्टी की लंबाई (dp) - किनारे के साथ असली लंबाई (कोण से नहीं, इसलिए हर किनारे पर बराबर).
     * 1 इंच = 160 dp -> 400 dp ≈ 2.5 इंच (मालिक: "कम से कम 2-3 इंच").
     */
    const val SPARK_LEN_DP = 400f
    /** छोटी स्क्रीन पर एक पट्टी घेरे के इस हिस्से से लंबी नहीं (दो पट्टियाँ हैं - बीच में रंग दिखता रहे) */
    const val SPARK_MAX_FRAC = 0.22f
    /** पट्टी की लंबाई (px): [SPARK_LEN_DP], पर घेरे के [SPARK_MAX_FRAC] से ज़्यादा नहीं */
    fun sparkLenPx(density: Float, perimeterPx: Float): Float =
        minOf(SPARK_LEN_DP * density, SPARK_MAX_FRAC * perimeterPx).coerceAtLeast(0f)
    /** दो पट्टियाँ - ठीक आमने-सामने (घेरे पर आधे की दूरी), एक-दूसरे के पीछे-पीछे घड़ी की दिशा में */
    const val SPARK_COUNT = 2
    /** पट्टी नंबर [i] का सिर (0..1): पहली [head] पर, दूसरी ठीक सामने (+0.5) */
    fun sparkHead(head: Float, i: Int): Float { val u = head + i.toFloat() / SPARK_COUNT; return u - kotlin.math.floor(u) }
    /** सिर्फ़ पूँछ का आख़िरी इतना हिस्सा नरम होकर ग़ायब - बाकी पूरी पट्टी एकदम पूरी सफ़ेद */
    const val SPARK_FADE = 0.14f
    /**
     * पट्टी के टुकड़े (पूँछ 0 -> सिर 1): (शुरू, अंत, तेज़ी). पूँछ के [SPARK_FADE] में [fadeSteps] छोटे टुकड़े धीरे-धीरे तेज़
     * (smoothstep - सीढ़ी नहीं दिखती), फिर सिर तक एक ही टुकड़ा तेज़ी 1 = पूरी सफ़ेद.
     */
    fun sparkPieces(fadeSteps: Int = 7): Array<FloatArray> = Array(fadeSteps + 1) { i ->
        if (i == fadeSteps) floatArrayOf(SPARK_FADE, 1f, 1f)
        else {
            val s = SPARK_FADE * i / fadeSteps; val e = SPARK_FADE * (i + 1) / fadeSteps
            floatArrayOf(s, e, smooth(0f, 1f, (i + 0.5f) / fadeSteps))
        }
    }

    /** पूरे रंगीन घेरे की तेज़ी. 8 दिसंबर 2026: 0.72 -> 0.92 (रंग पूरा, फीका नहीं) */
    const val RING_FULL = 0.92f
    /**
     * 8 दिसंबर 2026 (मालिक: "रंग पूरा रहना चाहिए"): घेरे का रंग DK की हालत से कभी इससे फीका नहीं.
     * पहले Live में खाली बैठे (READY) रंग की तेज़ी 0.42 × 80% × 0.72 ≈ 24% थी - फ़ोन पर बस एक पतली धुँधली रेखा.
     */
    const val RING_MIN = 0.75f
    /** हालत की तेज़ी (0..1) -> घेरे के रंग की तेज़ी: [RING_MIN]..1 (DK बोले/सुने तो और तेज़) */
    fun ringLevel(bright: Float): Float = RING_MIN + (1f - RING_MIN) * bright.coerceIn(0f, 1f)
    /** user की तेज़ी (Settings 30..100%) का असर नरम - 30% पर भी रंग साफ़ दिखे */
    fun userLevel(user: Float): Float = 0.5f + 0.5f * user.coerceIn(0f, 1f)

    /**
     * नरम चमक की परतें: (चौड़ाई dp, तेज़ी) बाहर से अंदर. चौड़ाई धीरे-धीरे घटे (घात 1.6) और तेज़ी धीरे-धीरे बढ़े = बिना किनारे
     * वाली रोशनी, बीच में [core] dp की तेज़ रेखा. (रेखा स्क्रीन के ठीक किनारे पर है, इसलिए हर परत की आधी चौड़ाई ही दिखती है.)
     */
    fun glowLayers(outer: Float, core: Float, n: Int, a0: Float, a1: Float): Array<FloatArray> = Array(n) { i ->
        val k = if (n <= 1) 1f else i / (n - 1f)
        val w = core + (outer - core) * Math.pow((1f - k).toDouble(), 1.6).toFloat()
        floatArrayOf(w, a0 + (a1 - a0) * k * k)
    }
    /**
     * 8 दिसंबर 2026 (रात, मालिक: "बिखरा-बिखरा नहीं, AMOLED जैसी सख़्त साफ़ रोशनी, चौड़ा नहीं - पतला"):
     * पहले 52 dp की धुंध (~26 dp दिखती) - रोशनी फैली/बिखरी लगती. अब 14 dp (~7 dp दिखती) + 2.6 dp की तेज़ साफ़ रेखा,
     * 8 पास-पास परतें = पतली, कसी हुई, किनारा नरम.
     */
    const val GLOW_OUTER_DP = 14f
    const val GLOW_CORE_DP = 2.6f
    val RING_LAYERS = glowLayers(GLOW_OUTER_DP, GLOW_CORE_DP, 8, 0.07f, 1f)
    /**
     * सफ़ेद पट्टी: रंग जितनी ही चौड़ी, पर हर परत ज़्यादा तेज़ - नीचे का रंग ढक जाए, पट्टी "पूरी सफ़ेद" दिखे (रंग मिली नहीं)
     */
    val SPARK_LAYERS = glowLayers(GLOW_OUTER_DP, GLOW_CORE_DP, 8, 0.32f, 1f)
    /** Power saving: हर दूसरी परत (बीच की तेज़ रेखा हमेशा) */
    fun liteLayer(i: Int, n: Int): Boolean = i == n - 1 || i % 2 == 0
    /** पट्टी कहाँ से शुरू (घेरे पर 0..1, लगभग दाएँ-ऊपर कोना) */
    const val START_CORNER = 0.08f

    private const val HEAD_SOFT = 0.012f

    /** एक पूरे चक्कर में कितने सेकंड (speedPct 50..200, 100 = सामान्य) */
    fun lapSeconds(look: Look, speedPct: Int): Float {
        val base = when (look) {
            Look.READY -> 9f
            Look.LISTENING -> 5f
            Look.THINKING -> 3.6f
            Look.SPEAKING -> 4.2f
            Look.WORKING -> 2.8f
            Look.OFF -> 9f
        }
        return base / speedFactor(speedPct)
    }
    fun speedFactor(pct: Int): Float = pct.coerceIn(SPEED_MIN, SPEED_MAX) / 100f
    fun intensityFactor(pct: Int): Float = pct.coerceIn(INTENSITY_MIN, INTENSITY_MAX) / 100f
    const val SPEED_MIN = 50; const val SPEED_MAX = 200; const val SPEED_DEF = 100
    const val INTENSITY_MIN = 30; const val INTENSITY_MAX = 100; const val INTENSITY_DEF = 80

    /** सिर (Start Point) घेरे पर आगे: 0..1, कभी उछाल / reset नहीं (wrap चुपचाप) */
    fun advance(pos: Float, dt: Float, lapSec: Float): Float {
        if (lapSec <= 0f || dt <= 0f) return pos
        val p = pos + dt / lapSec
        return p - kotlin.math.floor(p)
    }

    /** लकीर की तेज़ी 0..1 (आँखों में न चुभे - 1 कभी पार नहीं). voice = बोलती आवाज़ का ज़ोर (-1 = पता नहीं) */
    fun brightness(look: Look, mic: Float, voice: Float, t: Float, reduced: Boolean): Float {
        if (reduced) return when (look) { Look.OFF -> 0f; Look.READY -> 0.45f; else -> 0.75f }
        return when (look) {
            Look.OFF -> 0f
            Look.READY -> 0.42f + 0.06f * sin(t * 1.2f)
            Look.LISTENING -> 0.68f + 0.32f * mic.coerceIn(0f, 1f)
            Look.THINKING -> 0.74f + 0.08f * sin(t * 2.4f)
            Look.SPEAKING -> if (voice >= 0f) 0.62f + 0.38f * voice.coerceIn(0f, 1f) else 0.72f + 0.18f * sin(t * 6f)
            Look.WORKING -> 0.86f
        }.coerceIn(0f, 1f)
    }

    /** लकीर के नीचे पूरे घेरे की हल्की रंगीन धुंध (काम चलता रहे = लगातार इंद्रधनुष) */
    fun ringUnder(look: Look): Float = when (look) {
        Look.WORKING -> 0.30f
        Look.THINKING -> 0.12f
        Look.SPEAKING -> 0.08f
        else -> 0f
    }

    // ------------------------------------------------------------------ notification / कॉल / गड़बड़ की झलक
    /**
     * ms = झलक कितनी देर. 8 दिसंबर 2026 (मालिक): कॉल = एक बार नहीं, जब तक उठे/कटे नहीं तब तक धड़कन लगातार
     * ([EdgeGlowPulse.stopCall] से बंद). CALL.ms = बस सुरक्षा सीमा (घंटी कभी 75 s से ज़्यादा नहीं बजती).
     */
    enum class Pulse(val ms: Long) { NOTIF(1700L), CALL(CALL_MAX_MS), ERROR(1300L) }

    /** झलक कितनी तेज़ 0..1 (ms = शुरू हुए कितनी देर). 0 = ख़त्म, वापस पिछली चमक */
    fun pulseLevel(kind: Pulse, ms: Long): Float {
        if (ms < 0 || ms >= kind.ms) return 0f
        val f = ms / kind.ms.toFloat()
        return when (kind) {
            // तेज़ चमक, फिर दूसरी हल्की लहर, फिर धीरे से वापस
            Pulse.NOTIF -> {
                val a = bump(f, 0f, 0.42f)
                val b = 0.6f * bump(f, 0.36f, 0.92f)
                maxOf(a, b)
            }
            // दिल की धड़कन जैसी धक-धक, हर CALL_BEAT_MS पर दोहराती - कॉल उठे/कटे तक (धीमी नहीं पड़ती)
            Pulse.CALL -> {
                val beat = (ms % CALL_BEAT_MS) / CALL_BEAT_MS.toFloat()
                val strong = bump(beat, 0f, 0.32f)
                val soft = 0.7f * bump(beat, 0.30f, 0.62f)
                maxOf(strong, soft)
            }
            // दो छोटी लाल झपक
            Pulse.ERROR -> maxOf(bump(f, 0f, 0.45f), 0.8f * bump(f, 0.45f, 1f))
        }.coerceIn(0f, 1f)
    }

    /** नई झलक पुरानी को हटाए? कॉल सबसे ऊपर; बहुत पास-पास आए notification एक ही बार */
    fun pulseWins(cur: Pulse?, curMs: Long, next: Pulse): Boolean {
        if (cur == null || curMs >= cur.ms) return true
        if (cur == Pulse.CALL && next != Pulse.CALL) return false
        if (cur == next && next == Pulse.NOTIF && curMs < NOTIF_GAP_MS) return false
        return true
    }
    const val NOTIF_GAP_MS = 700L

    /** कॉल की एक धड़कन (धक-धक) कितनी देर */
    const val CALL_BEAT_MS = 1200L
    /** कॉल की चमक की सुरक्षा सीमा - [com.dk.assistant.AppCall] की घंटी भी 75 s पर ख़त्म मानी जाती है */
    const val CALL_MAX_MS = 75_000L

    /**
     * 8 दिसंबर 2026 (मालिक): notification / कॉल की चमक सिर्फ़ Notification Glow स्विच से - Edge Glow स्विच से नहीं.
     * Edge Glow = DK की बातचीत/काम की चमक; Notification Glow = notification + कॉल. दोनों अलग.
     */
    fun notifAllowed(notifOn: Boolean): Boolean = notifOn

    /** झलक दिखे या नहीं: गड़बड़ (लाल) = Edge Glow का हिस्सा; notification / कॉल = Notification Glow का */
    fun pulseShown(kind: Pulse?, glowOn: Boolean, notifOn: Boolean): Boolean = when (kind) {
        null -> false
        Pulse.ERROR -> glowOn
        Pulse.NOTIF, Pulse.CALL -> notifOn
    }

    /** कम बैटरी (Power saving) = कम परतें, ~30 FPS */
    fun frameGapMs(powerSave: Boolean): Long = if (powerSave) 33L else 0L

    // ------------------------------------------------------------------ छोटे गणित (frame में कोई नया object नहीं)
    private fun bump(f: Float, a: Float, b: Float): Float {
        if (f <= a || f >= b) return 0f
        val x = (f - a) / (b - a)
        return sin(x * PI.toFloat()).let { it * it }       // sin² = नरम उठान और नरम उतार
    }
    private fun smooth(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }

    /** रंग-सूची में f (0..1) पर मिला हुआ रंग */
    fun mix(p: IntArray, f: Float): Int {
        if (p.size == 1) return p[0]
        val x = f.coerceIn(0f, 1f) * (p.size - 1)
        val i = x.toInt().coerceAtMost(p.size - 2)
        return lerp(p[i], p[i + 1], x - i)
    }
    fun lerp(a: Int, b: Int, t: Float): Int {
        fun ch(s: Int) = (((a shr s) and 0xFF) + (((b shr s) and 0xFF) - ((a shr s) and 0xFF)) * t).toInt().coerceIn(0, 255)
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
    fun withAlpha(c: Int, a: Float): Int = ((a.coerceIn(0f, 1f) * 255).toInt() shl 24) or (c and 0xFFFFFF)

    // ------------------------------------------------------------------ घेरे पर बिंदु (गोल कोनों वाला आयत, clockwise)
    /**
     * घेरे पर u (0..1) वाला बिंदु -> out[0]=x, out[1]=y. शुरुआत ऊपर बीच से, घड़ी की दिशा में.
     * सीधे किनारे + गोल कोने - बराबर दूरी = बराबर u (Start/End Point एक-सी चाल से चलते हैं).
     */
    fun perimeterPoint(u: Float, l: Float, t: Float, r: Float, b: Float, rad: Float, out: FloatArray) {
        val w = r - l; val h = b - t
        val cr = rad.coerceIn(0f, minOf(w, h) / 2f)
        val sx = w - 2 * cr; val sy = h - 2 * cr
        val arc = (PI.toFloat() / 2f) * cr
        val total = 2 * sx + 2 * sy + 4 * arc
        if (total <= 0f) { out[0] = (l + r) / 2; out[1] = (t + b) / 2; return }
        var d = (u - kotlin.math.floor(u)) * total
        val cx = (l + r) / 2
        // ऊपर बीच -> ऊपर-दायाँ कोना
        val half = sx / 2
        if (d <= half) { out[0] = cx + d; out[1] = t; return }
        d -= half
        if (d <= arc) { corner(r - cr, t + cr, cr, -90f, d / arc, out); return }
        d -= arc
        if (d <= sy) { out[0] = r; out[1] = t + cr + d; return }
        d -= sy
        if (d <= arc) { corner(r - cr, b - cr, cr, 0f, d / arc, out); return }
        d -= arc
        if (d <= sx) { out[0] = r - cr - d; out[1] = b; return }
        d -= sx
        if (d <= arc) { corner(l + cr, b - cr, cr, 90f, d / arc, out); return }
        d -= arc
        if (d <= sy) { out[0] = l; out[1] = b - cr - d; return }
        d -= sy
        if (d <= arc) { corner(l + cr, t + cr, cr, 180f, d / arc, out); return }
        d -= arc
        out[0] = l + cr + d.coerceAtMost(half); out[1] = t
    }
    private fun corner(cx: Float, cy: Float, r: Float, start: Float, f: Float, out: FloatArray) {
        val a = Math.toRadians((start + 90f * f).toDouble())
        out[0] = cx + r * kotlin.math.cos(a).toFloat(); out[1] = cy + r * kotlin.math.sin(a).toFloat()
    }
}
