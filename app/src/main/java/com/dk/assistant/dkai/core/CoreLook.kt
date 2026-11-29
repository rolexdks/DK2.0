package com.dk.assistant.dkai.core

import kotlin.math.exp

/**
 * हर हालत का अपना रूप (मालिक के prompt के रंग / चाल) - एक [N] float की पट्टी, सीधे shader के 8 vec4 uniform में जाती है.
 * हालत बदले = पट्टी धीरे-धीरे नई की ओर ([approach]) - कोई झटका / चमक-कूद नहीं, और कण वही रहते हैं (सिर्फ़ उनका रूप बदलता).
 * Android import नहीं - JVM test ([CoreLookTest]).
 */
object CoreLook {
    // ---- पट्टी में जगह (shader में भी यही क्रम: u[0..7])
    const val C0 = 0; const val C1 = 3; const val C2 = 6; const val C3 = 9   // चार रंग (rgb)
    const val NUC = 12                                                    // बीच (nucleus) का रंग
    const val ROT = 15          // घूमने की रफ़्तार (rad/s)
    const val RING = 16         // छल्लों की रफ़्तार
    const val TURB = 17         // कणों की हलचल
    const val PULSE_F = 18      // धड़कन (Hz)
    const val PULSE_A = 19      // धड़कन का ज़ोर
    const val GLOW = 20         // चमक
    const val AUDIO = 21        // आवाज़ से कितना फूले (0 = आवाज़ नहीं देखता)
    const val SPIRAL = 22       // घूमती धाराएँ (PROCESSING)
    const val CLUSTER = 23      // कणों के झुंड (MEMORY)
    const val FLOW = 24         // +1 = बाहर की ओर (सेव), -1 = अंदर की ओर (याद खोजना)
    const val HEX = 25          // षट्कोण कवच (SECURE)
    const val SCAN = 26         // स्कैन वाली लहर (SECURE)
    const val WAVE = 27         // ऊर्जा की लहरें
    const val NUC_SIZE = 28     // बीच का आकार
    const val RING_A = 29       // छल्लों की चमक
    const val RADIUS = 30       // गोले का आकार
    const val SPARK = 31        // टिमटिमाहट
    const val N = 32

    private fun rgb(out: FloatArray, at: Int, c: Int) {
        out[at] = ((c shr 16) and 0xFF) / 255f; out[at + 1] = ((c shr 8) and 0xFF) / 255f; out[at + 2] = (c and 0xFF) / 255f
    }

    @Suppress("LongParameterList")
    private fun look(c0: Int, c1: Int, c2: Int, c3: Int, nuc: Int, rot: Float, ring: Float, turb: Float, pf: Float, pa: Float,
                     glow: Float, audio: Float, wave: Float, nucSize: Float, ringA: Float, spark: Float,
                     spiral: Float = 0f, cluster: Float = 0f, flow: Float = 0f, hex: Float = 0f, scan: Float = 0f, radius: Float = 1f): FloatArray {
        val v = FloatArray(N)
        rgb(v, C0, c0); rgb(v, C1, c1); rgb(v, C2, c2); rgb(v, C3, c3); rgb(v, NUC, nuc)
        v[ROT] = rot; v[RING] = ring; v[TURB] = turb; v[PULSE_F] = pf; v[PULSE_A] = pa; v[GLOW] = glow; v[AUDIO] = audio
        v[SPIRAL] = spiral; v[CLUSTER] = cluster; v[FLOW] = flow; v[HEX] = hex; v[SCAN] = scan; v[WAVE] = wave
        v[NUC_SIZE] = nucSize; v[RING_A] = ringA; v[RADIUS] = radius; v[SPARK] = spark
        return v
    }

    private val IDLE = look(0x1E3A8A, 0x22D3EE, 0xF8FAFF, 0xE8B54A, 0xCFF6FF, 0.18f, 0.25f, 0.03f, 0.5f, 0.03f, 0.85f, 0f, 0.25f, 0.8f, 0.55f, 0.3f)
    private val CALM = look(0xF5C451, 0xF59E0B, 0xFFF3D6, 0xE8B86D, 0xFFF1D0, 0.07f, 0.1f, 0.015f, 0.22f, 0.04f, 0.8f, 0f, 0.12f, 0.8f, 0.45f, 0.12f)
    private val ACTIVE = look(0x22FF88, 0x00E5FF, 0xFFC83D, 0xE6FFF4, 0xEFFFF6, 0.45f, 0.8f, 0.08f, 1.6f, 0.06f, 1.1f, 0f, 0.6f, 1f, 0.8f, 0.6f)
    private val THINKING = look(0x22D3EE, 0x1D4ED8, 0xFACC15, 0x7DD3FC, 0xFF8A1F, 0.35f, 1.2f, 0.12f, 2.2f, 0.05f, 1f, 0f, 0.4f, 1.05f, 0.9f, 0.7f, spiral = 0.15f)
    private val PROCESSING = look(0xB026FF, 0x3B5BFF, 0xFF2BD6, 0x7C3AED, 0xFFFFFF, 0.6f, 1.6f, 0.1f, 3f, 0.04f, 1.15f, 0f, 0.5f, 1.1f, 0.85f, 0.8f, spiral = 1f)
    private val LISTENING = look(0x3B82F6, 0x22D3EE, 0x8B5CF6, 0xF1F5FF, 0xE6FBFF, 0.25f, 0.5f, 0.06f, 0.9f, 0.03f, 1f, 0.35f, 0.7f, 0.95f, 0.7f, 0.5f)
    private val SPEAKING = look(0xFF9F1C, 0xFFB703, 0xFFE066, 0x5EEBFF, 0xFFF1C1, 0.3f, 0.7f, 0.07f, 1.2f, 0.03f, 1.2f, 0.45f, 0.9f, 1.1f, 0.75f, 0.7f)
    private val MEM_SAVE = look(0x8B5CF6, 0xA855F7, 0x3B82F6, 0xF472B6, 0xE9D5FF, 0.22f, 0.4f, 0.05f, 1f, 0.03f, 1.05f, 0f, 0.3f, 0.95f, 0.65f, 0.55f, cluster = 0.8f, flow = 1f)
    private val MEM_GET = look(0x8B5CF6, 0xA855F7, 0x3B82F6, 0xF472B6, 0xE9D5FF, 0.22f, 0.4f, 0.05f, 1f, 0.03f, 1.05f, 0f, 0.3f, 0.95f, 0.65f, 0.55f, cluster = 0.8f, flow = -1f)
    private val SECURE = look(0xBFEFFF, 0x22D3EE, 0xFFFFFF, 0x1E3A8A, 0xE0F7FF, 0.15f, 0.35f, 0.01f, 0.6f, 0.02f, 0.95f, 0f, 0.2f, 0.85f, 0.9f, 0.2f, hex = 1f, scan = 1f)

    /** हालत का रूप (साझा पट्टी - बदलें नहीं; [copy] से कॉपी) */
    fun of(s: CoreState): FloatArray = when (s) {
        CoreState.IDLE -> IDLE
        CoreState.CALM -> CALM
        CoreState.ACTIVE -> ACTIVE
        CoreState.THINKING -> THINKING
        CoreState.PROCESSING -> PROCESSING
        CoreState.LISTENING -> LISTENING
        CoreState.SPEAKING -> SPEAKING
        CoreState.MEMORY_SAVING -> MEM_SAVE
        CoreState.MEMORY_RETRIEVING -> MEM_GET
        CoreState.SECURE -> SECURE
    }

    fun copy(s: CoreState): FloatArray = of(s).copyOf()

    /** हालत बदलने में कितना समय (सेकंड): इतने में ~63% रास्ता; ~1 सेकंड में लगभग पूरा */
    const val TAU = 0.32f

    /** pure: [cur] को [target] की ओर [dt] सेकंड चलाओ (जगह पर, allocation नहीं). लौटाता: k (0..1) */
    fun approach(cur: FloatArray, target: FloatArray, dt: Float, tau: Float = TAU): Float {
        val k = if (tau <= 0f) 1f else (1f - exp(-dt.coerceIn(0f, 0.25f) / tau))
        for (i in 0 until N) cur[i] += (target[i] - cur[i]) * k
        return k
    }

    /** pure: दो रूपों के बीच (t = 0 -> a, 1 -> b) - [out] में */
    fun lerp(a: FloatArray, b: FloatArray, t: Float, out: FloatArray) {
        val k = t.coerceIn(0f, 1f)
        for (i in 0 until N) out[i] = a[i] + (b[i] - a[i]) * k
    }

    /**
     * pure: आवाज़ का कौन सा स्रोत - मालिक: "दोनों आवाज़ें मिलाओ मत". LISTENING = सिर्फ़ माइक, SPEAKING = सिर्फ़ DK की
     * बजती आवाज़ (TTS / Live), बाकी हालत = 0. [tts] < 0 (कोई नापी हुई आवाज़ नहीं) = 0, कभी नकली ज़ोर नहीं.
     */
    fun audioFor(s: CoreState, mic: Float, tts: Float): Float = when (s) {
        CoreState.LISTENING -> mic.coerceIn(0f, 1f)
        CoreState.SPEAKING -> tts.coerceIn(0f, 1f)
        else -> 0f
    }
}
