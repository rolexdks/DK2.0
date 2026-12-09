package com.dk.assistant.charge

import kotlin.math.floor

/**
 * 9 दिसंबर 2026 (मालिक: "जैसे करंट बहता है ... चार्जर से अंदर बैटरी तक जाए, जहाँ % लिखा है, और अंदर जाकर गायब हो"):
 * चार्जर (स्क्रीन के नीचे) से करंट की चमकती धार - डिब्बे (पावर / बचा समय) के किनारे से होकर, ⚡ से गुज़रकर,
 * ऊपर बैटरी (जहाँ % लिखा है) के अंदर जाकर धीरे-धीरे गायब. सिर्फ़ गणित - Android पर निर्भर नहीं (JUnit में जाँच).
 *
 * रास्ता 0..1 : 0 = चार्जर (नीचे), 1 = % के अंदर. हर धार (pulse) अपने समय पर नीचे से चलती है.
 */
object ChargeFlow {
    /** एक साथ कितनी धारें (हर रास्ते पर) */
    const val PULSES = 4
    /** धार की लंबाई (रास्ते का हिस्सा) */
    const val LEN = 0.16f
    /** आख़िर का यह हिस्सा = बैटरी के अंदर, यहाँ धार पतली होकर गायब */
    const val FADE_END = 0.22f
    private const val FADE_IN = 0.06f

    private fun fract(x: Float) = x - floor(x)

    /** एक चक्कर (नीचे से अंदर तक) कितने सेकंड: करंट ज़्यादा = तेज़ बहाव, पता नहीं = बीच की चाल */
    fun cycleSec(amps: Double?): Float {
        val a = amps ?: return 2.6f
        return (3.4f - a.toFloat() * 0.45f).coerceIn(1.4f, 3.4f)
    }

    /** धार k का सिरा (head) अभी रास्ते पर कहाँ: 0..1+LEN (1 से आगे = अंदर जा चुकी, पूँछ अभी अंदर जा रही) */
    fun head(t: Float, k: Int, cycle: Float): Float {
        val ph = fract(t / cycle + k.toFloat() / PULSES)
        return ph * (1f + LEN)
    }

    /** धार की चमक 0..1 - नीचे धीरे आती, बैटरी के अंदर (आख़िरी FADE_END) धीरे-धीरे गायब, 1 पर पूरी गायब */
    fun alpha(pos: Float): Float {
        if (pos <= 0f || pos >= 1f) return 0f
        if (pos < FADE_IN) return pos / FADE_IN
        val inside = 1f - FADE_END
        if (pos > inside) { val f = 1f - (pos - inside) / FADE_END; return f * f }
        return 1f
    }

    /** धार की मोटाई का गुणक - अंदर जाते हुए सिकुड़ती */
    fun width(pos: Float): Float {
        val inside = 1f - FADE_END
        return if (pos <= inside) 1f else (1f - 0.75f * (pos - inside) / FADE_END).coerceIn(0.25f, 1f)
    }

    /** धार का दिखने वाला हिस्सा [पूँछ, सिरा] - 1 से आगे कुछ नहीं बनता (अंदर जाकर ख़त्म) */
    fun span(head: Float): Pair<Float, Float>? {
        val tail = (head - LEN).coerceAtLeast(0f)
        val h = head.coerceAtMost(1f)
        return if (h - tail < 0.004f) null else tail to h
    }

    /** धार अभी बैटरी के अंदर पहुँच रही = वहाँ हल्की चमक (0..1) - % के पीछे "समा जाने" की रोशनी */
    fun absorb(t: Float, cycle: Float): Float {
        var m = 0f
        for (k in 0 until PULSES) {
            val h = head(t, k, cycle)
            if (h > 1f - FADE_END && h < 1f + LEN) {
                val x = (h - (1f - FADE_END)) / (FADE_END + LEN)
                m = maxOf(m, 1f - kotlin.math.abs(x * 2f - 1f))
            }
        }
        return m
    }

    /** ⚡ के पास से धार गुज़री = ⚡ थोड़ा चमके. boltAt = ⚡ रास्ते पर कहाँ (0..1) */
    fun boltGlow(t: Float, cycle: Float, boltAt: Float): Float {
        var m = 0f
        for (k in 0 until PULSES) {
            val d = kotlin.math.abs(head(t, k, cycle) - boltAt)
            if (d < 0.08f) m = maxOf(m, 1f - d / 0.08f)
        }
        return m
    }
}

/**
 * हर थीम का रूप (मालिक की भेजी 10 तस्वीरें): नीचे लिखी पंक्ति, Settings का विवरण, और % / लोगो कहाँ दिखें.
 * textDy = दृश्य के बीच से % वाला हिस्सा कितना नीचे (दृश्य की आधी ऊँचाई का हिस्सा) - जैसे कमल / हिमयात्री में नीचे.
 */
data class ChargeLook(val id: String, val tagline: String, val about: String, val textDy: Float)

object ChargeLooks {
    val ALL: List<ChargeLook> = listOf(
        ChargeLook("cosmic", "Powering Your Life", "DK के चारों ओर बैंगनी-नीली बिजली की चमकती अंगूठी, लहराती ऊर्जा की धारियाँ", 0f),
        ChargeLook("liquid", "Smart Charging", "काँच की बैटरी - अंदर नीला तरल असली % तक भरा, ऊपर लहर, उठते बुलबुले, नीचे चमकता मंच", 0.02f),
        ChargeLook("nature", "Green Power", "घूमती हरी नियॉन अंगूठी, ऊपर झूमता पौधा, नीचे पानी में फैलती लहरें", 0f),
        ChargeLook("jelly", "Flow Energy", "धड़कती नीली जेलीफ़िश, नीचे लहराते चमकीले रेशे", 0.22f),
        ChargeLook("fire", "Super Charge", "लपटों की धधकती अंगूठी - अंदर पीली, बाहर नारंगी-लाल आग", 0f),
        ChargeLook("lotus", "Peace Charge", "धीरे खिलता-सिमटता चमकीला कमल, नीचे पानी की लहरें", 0.5f),
        ChargeLook("space", "Dream Big", "तैरता अंतरिक्ष यात्री, छल्ले वाला ग्रह, टिमटिमाते तारे", 0.5f),
        ChargeLook("hud", "Tech Power", "उलटी-सीधी घूमती टेक अंगूठियाँ, असली % तक भरा चमकता घेरा", 0f),
        ChargeLook("time", "Time Flow", "रेत-घड़ी - असली % जितनी रेत नीचे, बीच से गिरती चमकती धार", 0.3f),
        ChargeLook("infinity", "Infinite Energy", "घूमती आकाशगंगा जैसी ऊर्जा की सर्पिल भुजाएँ", 0f),
    )

    fun of(id: String): ChargeLook = ALL.firstOrNull { it.id == id } ?: ALL[0]
}
