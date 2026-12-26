package com.dk.assistant.mascot

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * 26 दिसंबर 2026 (मालिक: "DK दोस्त 3D"): दोस्त का दिमाग़ - हर frame बताता है कौन सी हलचल (GLB animation), कितना
 * घुलना (cross-fade), शरीर कितना घूमा (yaw) और हर shape key का वज़न. कोई Android / Filament import नहीं -> JVM test.
 *
 *  - खाली समय: साँस (Idle), बीच-बीच में पलक, आँखें इधर-उधर, धीरे से इधर-उधर घूमना, कभी-कभी आगे-पीछे चलना (Walk)
 *  - सुनना: सामने रुककर (yaw 0), आँखें थोड़ी ऊपर - ध्यान से (Listen)
 *  - बोलना: DK की असली आवाज़ के ज़ोर से मुँह (MouthWide / MouthOpen / MouthO) + हाथ (Talk)
 *  - छूना: हँसी (Laugh + EyesHappy). 2 सेकंड में 3 बार छेड़ा = रूठकर मुँह घुमा ले (Sulk + MouthPout)
 *
 * [random] बाहर से - test में तय seed.
 */
class MascotBrain(private val random: java.util.Random = java.util.Random()) {

    enum class Mood { IDLE, LISTEN, TALK, LAUGH, SULK }

    companion object {
        /** होम की हालत ([com.dk.assistant.dkai.FluidOrbView] वाले अंक) */
        const val CALL_NONE = -1
        const val CALL_LISTEN = 0
        const val CALL_THINK = 1
        const val CALL_SPEAK = 2

        const val FADE_S = 0.35f
        const val LAUGH_S = 1.5f
        const val SULK_S = 3.0f
        /** Walk animation की लंबाई (120 frame / 30 fps) - एक पूरा चक्कर, फिर वहीं लौटे */
        const val WALK_S = 4.0f
        const val POKES_TO_SULK = 3
        const val POKE_WINDOW_S = 2.0f
        const val BLINK_S = 0.16f
        /** खाली समय में शरीर कितना घूमे (डिग्री) */
        const val IDLE_YAW_MAX = 22f

        /** GLB के shape key (नाम = Blender वाले) */
        val MORPHS = listOf("Blink", "EyesHappy", "LookLeft", "LookRight", "LookUp", "LookDown", "MouthOpen", "MouthO", "MouthWide", "MouthPout")
        /** GLB की animations */
        val CLIPS = listOf("Idle", "Walk", "Listen", "Talk", "Laugh", "Sulk")

        fun base(call: Int): Mood = when (call) {
            CALL_SPEAK -> Mood.TALK
            CALL_LISTEN, CALL_THINK -> Mood.LISTEN
            else -> Mood.IDLE
        }

        fun clipOf(m: Mood, walking: Boolean): String = when (m) {
            Mood.IDLE -> if (walking) "Walk" else "Idle"
            Mood.LISTEN -> "Listen"
            Mood.TALK -> "Talk"
            Mood.LAUGH -> "Laugh"
            Mood.SULK -> "Sulk"
        }

        private fun clamp01(v: Float) = v.coerceIn(0f, 1f)
    }

    var mood: Mood = Mood.IDLE; private set
    /** अभी की animation और उसका समय (सेकंड, view अपनी लंबाई से घुमाता है) */
    var clip: String = "Idle"; private set
    var clipT: Float = 0f; private set
    /** पिछली animation (घुलते समय), नहीं = null */
    var prevClip: String? = null; private set
    var prevT: Float = 0f; private set
    /** 0 = पूरी पिछली, 1 = पूरी नई (Filament `applyCrossFade` का alpha) */
    var fade: Float = 1f; private set
    /** शरीर का घूमना (डिग्री, + = बाईं ओर) */
    var yaw: Float = 0f; private set

    private val w = FloatArray(MORPHS.size)
    fun weight(name: String): Float = MORPHS.indexOf(name).let { if (it < 0) 0f else w[it] }
    fun weights(): Map<String, Float> = MORPHS.indices.associate { MORPHS[it] to w[it] }

    private var now = 0f
    private var special: Mood? = null
    private var specialLeft = 0f
    private val pokes = ArrayDeque<Float>()

    private var nextBlink = 1.5f + random.nextFloat() * 2f
    private var blinkT = -1f
    private var doubleBlink = false

    private var nextWalk = 9f + random.nextFloat() * 6f
    private var walkLeft = 0f

    private var lookX = 0f; private var lookY = 0f
    private var lookTX = 0f; private var lookTY = 0f
    private var nextLook = 1f

    private var yawT = 0f
    private var nextTurn = 5f + random.nextFloat() * 4f

    private var mouth = 0f
    private var vowelO = false
    private var mouthWasOpen = false

    /** छूना: हँसे; जल्दी-जल्दी 3 बार = रूठे */
    fun poke() {
        while (pokes.isNotEmpty() && now - pokes.first() > POKE_WINDOW_S) pokes.removeFirst()
        pokes.addLast(now)
        if (pokes.size >= POKES_TO_SULK) { pokes.clear(); sulk() } else if (special != Mood.SULK) laugh()
    }

    fun laugh() { special = Mood.LAUGH; specialLeft = LAUGH_S }
    fun sulk() { special = Mood.SULK; specialLeft = SULK_S }

    /** हर frame: [dt] सेकंड, [call] होम की हालत, [level] 0..1 (बोलते समय DK की आवाज़ का ज़ोर) */
    fun step(dt0: Float, call: Int, level: Float) {
        val dt = dt0.coerceIn(0f, 0.1f)          // ऐप पीछे से लौटा = एक बड़ी छलाँग नहीं
        now += dt
        if (special != null) { specialLeft -= dt; if (specialLeft <= 0f) special = null }
        val b = base(call)
        val m = special ?: b
        // चलना सिर्फ़ खाली समय में; बात शुरू = तुरंत रुककर सामने
        if (m == Mood.IDLE) {
            if (walkLeft > 0f) walkLeft -= dt
            else { nextWalk -= dt; if (nextWalk <= 0f) { walkLeft = WALK_S; nextWalk = 10f + random.nextFloat() * 8f } }
        } else walkLeft = 0f
        mood = m
        val want = clipOf(m, walkLeft > 0f)
        if (want != clip) { prevClip = clip; prevT = clipT; clip = want; clipT = 0f; fade = 0f }
        clipT += dt
        if (prevClip != null) { prevT += dt; fade = min(1f, fade + dt / FADE_S); if (fade >= 1f) prevClip = null }

        turn(dt, m)
        eyes(dt, m)
        mouth(dt, m, level)
    }

    private fun turn(dt: Float, m: Mood) {
        if (m == Mood.IDLE && walkLeft <= 0f) {
            nextTurn -= dt
            if (nextTurn <= 0f) { yawT = (random.nextFloat() * 2f - 1f) * IDLE_YAW_MAX; nextTurn = 4f + random.nextFloat() * 5f }
        } else if (m != Mood.SULK) yawT = 0f                 // सुनना / बोलना / हँसना / चलना = सामने
        // रूठना: Sulk animation ख़ुद मुँह फेरती है, शरीर वहीं
        yaw += (yawT - yaw) * min(1f, dt * 2.2f)
        if (abs(yaw) < 0.01f) yaw = 0f
    }

    private fun eyes(dt: Float, m: Mood) {
        // पलक
        if (blinkT >= 0f) {
            blinkT += dt
            if (blinkT >= BLINK_S) { if (doubleBlink) { doubleBlink = false; blinkT = 0f } else blinkT = -1f }
        } else {
            nextBlink -= dt
            if (nextBlink <= 0f) { blinkT = 0f; doubleBlink = random.nextFloat() < 0.2f; nextBlink = 2.2f + random.nextFloat() * 3.3f }
        }
        val blink = if (blinkT >= 0f) sin(PI.toFloat() * (blinkT / BLINK_S)).coerceAtLeast(0f) else 0f
        // इधर-उधर देखना (सिर्फ़ खाली समय)
        if (m == Mood.IDLE) {
            nextLook -= dt
            if (nextLook <= 0f) {
                lookTX = (random.nextFloat() * 2f - 1f) * 0.8f
                lookTY = (random.nextFloat() * 2f - 1f) * 0.35f
                if (random.nextFloat() < 0.3f) { lookTX = 0f; lookTY = 0f }
                nextLook = 1.4f + random.nextFloat() * 2.6f
            }
        } else { lookTX = 0f; lookTY = if (m == Mood.LISTEN) 0.2f else 0f }
        if (m == Mood.SULK) { lookTX = -0.75f; lookTY = -0.15f }    // नज़र फेर ली
        val k = min(1f, dt * 9f)
        lookX += (lookTX - lookX) * k; lookY += (lookTY - lookY) * k
        set("LookLeft", max(0f, lookX)); set("LookRight", max(0f, -lookX))
        set("LookUp", max(0f, lookY)); set("LookDown", max(0f, -lookY))
        when (m) {
            Mood.LAUGH -> { set("EyesHappy", 1f); set("Blink", 0f) }
            Mood.SULK -> { set("EyesHappy", 0f); set("Blink", max(0.3f, blink)) }        // आधी बंद आँखें
            else -> { set("EyesHappy", 0f); set("Blink", blink) }
        }
    }

    private fun mouth(dt: Float, m: Mood, level: Float) {
        val target = if (m == Mood.TALK) clamp01(level) else 0f
        val rate = if (target > mouth) 28f else 14f        // जल्दी खुले, थोड़ा धीरे बंद (असली होंठ जैसा)
        mouth += (target - mouth) * min(1f, dt * rate)
        // नया शब्दांश (मुँह बंद होकर फिर खुला) = कभी "ओ" वाला आकार
        val open = mouth > 0.18f
        if (open && !mouthWasOpen) vowelO = random.nextFloat() < 0.3f
        mouthWasOpen = open
        when (m) {
            Mood.TALK -> {
                val o = if (vowelO) mouth else 0f
                set("MouthWide", clamp01(mouth * 1.25f) * (if (vowelO) 0.25f else 1f))
                set("MouthOpen", clamp01((mouth - 0.4f) * 1.6f))
                set("MouthO", clamp01(o * 1.1f))
                set("MouthPout", 0f)
            }
            Mood.LAUGH -> {
                set("MouthOpen", 0.8f + 0.2f * sin(now * 18f)); set("MouthWide", 0.45f); set("MouthO", 0f); set("MouthPout", 0f)
            }
            Mood.SULK -> { set("MouthPout", 1f); set("MouthOpen", 0f); set("MouthWide", 0f); set("MouthO", 0f) }
            else -> { set("MouthOpen", 0f); set("MouthWide", 0f); set("MouthO", 0f); set("MouthPout", 0f) }
        }
    }

    private fun set(name: String, v: Float) { val i = MORPHS.indexOf(name); if (i >= 0) w[i] = clamp01(v) }
}
