package com.dk.assistant.dkai.core

/**
 * Core के GLSL ES 3.00 shader. सारी हलचल GPU पर: CPU हर frame सिर्फ़ कुछ uniform भेजता है (कणों की जगह नहीं).
 *  - [PARTICLE_VS]/[PARTICLE_FS]: हर कण एक चमकता point sprite (बीच तेज़, किनारे नरम glow), additive blending.
 *  - [GLOW_VS]/[GLOW_FS]: बीच का चमकता nucleus + volumetric glow + ऊर्जा की लहरें (एक चौकोर पर, पर किनारे तक
 *    शून्य - कोई चौकोर फ़्रेम नहीं दिखता).
 * uL[] = [CoreLook] की 32 float वाली पट्टी (वही क्रम).
 */
object CoreShaders {
    // CoreLook के index - shader में नाम से (Kotlin const से बने, ताकि दोनों कभी अलग न हों)
    private val DEFS = """
        #define C0 vec3(uL[${CoreLook.C0}], uL[${CoreLook.C0 + 1}], uL[${CoreLook.C0 + 2}])
        #define C1 vec3(uL[${CoreLook.C1}], uL[${CoreLook.C1 + 1}], uL[${CoreLook.C1 + 2}])
        #define C2 vec3(uL[${CoreLook.C2}], uL[${CoreLook.C2 + 1}], uL[${CoreLook.C2 + 2}])
        #define C3 vec3(uL[${CoreLook.C3}], uL[${CoreLook.C3 + 1}], uL[${CoreLook.C3 + 2}])
        #define NUC vec3(uL[${CoreLook.NUC}], uL[${CoreLook.NUC + 1}], uL[${CoreLook.NUC + 2}])
        #define L_ROT uL[${CoreLook.ROT}]
        #define L_RING uL[${CoreLook.RING}]
        #define L_TURB uL[${CoreLook.TURB}]
        #define L_PF uL[${CoreLook.PULSE_F}]
        #define L_PA uL[${CoreLook.PULSE_A}]
        #define L_GLOW uL[${CoreLook.GLOW}]
        #define L_AUDIO uL[${CoreLook.AUDIO}]
        #define L_SPIRAL uL[${CoreLook.SPIRAL}]
        #define L_CLUSTER uL[${CoreLook.CLUSTER}]
        #define L_FLOW uL[${CoreLook.FLOW}]
        #define L_HEX uL[${CoreLook.HEX}]
        #define L_SCAN uL[${CoreLook.SCAN}]
        #define L_WAVE uL[${CoreLook.WAVE}]
        #define L_NUC uL[${CoreLook.NUC_SIZE}]
        #define L_RINGA uL[${CoreLook.RING_A}]
        #define L_RADIUS uL[${CoreLook.RADIUS}]
        #define L_SPARK uL[${CoreLook.SPARK}]
    """.let(::clean)

    /** हर पंक्ति के आगे की जगह हटाओ - `#version` सबसे पहली पंक्ति, बिना जगह के */
    private fun clean(s: String): String = s.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")

    /** कैमरा: गोला (बाहर की धूल समेत ~1.45) view के अंदर, कभी किनारे से न कटे */
    const val CAM_Z = 3.2f
    const val FOCAL = 2.05f

    val PARTICLE_VS = """
        #version 300 es
        precision highp float;
        layout(location = 0) in vec3 aDir;
        layout(location = 1) in vec4 aAttr;      // बीज, त्रिज्या, phase, किस्म
        uniform float uL[${CoreLook.N}];
        uniform mat3 uRot;
        uniform mat3 uRing[${CoreParticles.RINGS}];
        uniform float uTime, uRingT, uAudio, uSize, uIntensity, uScanY, uPx, uMaxPt, uBright;
        uniform vec2 uAspect;
        out vec3 vCol;
        out float vA;
        $DEFS
        const vec3 CL[6] = vec3[6](vec3(0.0, 0.85, 0.53), vec3(0.82, -0.3, 0.48), vec3(-0.75, 0.4, -0.52),
                                   vec3(0.1, -0.9, -0.42), vec3(-0.5, -0.2, 0.84), vec3(0.6, 0.55, -0.58));
        vec3 pal(float m) {
            if (m < 0.5) return mix(C0, C1, m * 2.0);
            return mix(C1, C2, (m - 0.5) * 2.0);
        }
        void main() {
            float seed = aAttr.x, rad = aAttr.y, ph = aAttr.z, kind = aAttr.w;
            float t = uTime;
            float bright = 1.0;
            float sz;
            vec3 p;
            vec3 col;
            if (kind >= ${CoreParticles.KIND_RING}) {
                // पतले 3D छल्ले - कणों से; छल्ले पर चलती चमक (धूमकेतु जैसी)
                int ri = int(kind - ${CoreParticles.KIND_RING} + 0.5);
                float dir = (ri == 1) ? -1.0 : 1.0;
                float ang = uRingT * (0.7 + 0.22 * float(ri)) * dir;
                float c = cos(ang), s = sin(ang);
                vec3 d = vec3(aDir.x * c - aDir.z * s, 0.0, aDir.x * s + aDir.z * c);
                float th = atan(aDir.z, aDir.x);
                p = uRing[ri] * (d * rad * L_RADIUS * (1.0 + uAudio * L_AUDIO * 0.12 * uIntensity));
                float comet = pow(0.5 + 0.5 * sin(th * 2.0 - t * (1.0 + 2.0 * L_RING) * dir + float(ri) * 2.1), 4.0);
                bright = L_RINGA * (0.22 + 0.9 * comet);
                col = mix(C1, C2, 0.5 + 0.5 * sin(th + float(ri)));
                col = mix(col, vec3(1.0), comet * 0.35);
                sz = 0.0068;
            } else {
                vec3 d = aDir;
                // PROCESSING: घूमती धाराएँ - ऊँचाई के हिसाब से अलग घुमाव (spiral)
                float sa = L_SPIRAL * (d.y * 2.6 + t * 1.4) * 0.75;
                float cs = cos(sa), sn = sin(sa);
                d = vec3(d.x * cs - d.z * sn, d.y, d.x * sn + d.z * cs);
                // MEMORY: कण कुछ झुंडों में
                int ci = int(seed * 5.999);
                d = normalize(mix(d, CL[ci], L_CLUSTER * 0.42 * (0.6 + 0.4 * sin(ph + t * 0.8))));
                float r = rad;
                // MEMORY: सेव = कण बीच से बाहर की ओर बहें, याद खोजना = बाहर से अंदर की ओर
                float tr = fract(seed * 7.13 + t * 0.32);
                float fl = L_FLOW;
                r += fl * (tr - 0.5) * 0.55 * abs(fl);
                // हलचल (हल्का 3D noise) - "हलचल का ज़ोर" से
                vec3 n = vec3(sin(d.y * 5.0 + t * 1.3 + ph), sin(d.z * 5.3 + t * 1.1 + ph * 1.3), sin(d.x * 4.7 + t * 1.7 + ph * 0.7));
                r += (n.x + n.y + n.z) * 0.333 * L_TURB * uIntensity;
                // असली आवाज़ (माइक या DK की आवाज़ - हालत के हिसाब से एक ही) से लहराता खोल
                float aud = uAudio * L_AUDIO * uIntensity;
                r += aud * (0.10 + 0.22 * max(0.0, sin(d.x * 6.0 + d.y * 4.0 + t * 9.0 + ph)));
                // साँस / धड़कन
                r *= 1.0 + L_PA * sin(t * 6.2831853 * L_PF * 0.5 + seed * 0.6);
                // SECURE: षट्कोण कवच - बाहरी खोल के कण एक पतली परत पर, षट्कोण की किनारियाँ चमकें
                if (kind < 0.5) {
                    r = mix(r, 1.03, L_HEX * 0.85);
                    vec2 q = vec2(atan(aDir.z, aDir.x) * 2.6, asin(clamp(aDir.y, -1.0, 1.0)) * 3.0);
                    vec2 hs = vec2(1.0, 1.7320508);
                    vec2 a = mod(q, hs) - hs * 0.5;
                    vec2 b = mod(q - hs * 0.5, hs) - hs * 0.5;
                    vec2 g = dot(a, a) < dot(b, b) ? a : b;
                    float e = max(dot(abs(g), normalize(hs)), abs(g.x));
                    bright *= mix(1.0, 0.18 + 1.7 * smoothstep(0.36, 0.5, e), L_HEX);
                }
                p = uRot * (d * r * L_RADIUS);
                float m = fract(seed + 0.12 * sin(t * 0.3 + ph));
                col = pal(m);
                if (fract(seed * 13.7) > 0.86) col = mix(col, C3, 0.85);                 // चौथा रंग: छोटी झलकियाँ
                if (kind > 0.5 && kind < 1.5) {                                              // अंदर की भराई: nucleus की ओर गरम
                    col = mix(col, NUC, clamp((1.0 - rad) * 0.7, 0.0, 0.8));
                    bright *= 0.55;
                }
                if (kind > 1.5) bright *= 0.45;                                              // बाहर की धूल हल्की
                sz = (kind < 0.5) ? 0.0105 : ((kind < 1.5) ? 0.0085 : 0.006);
                sz *= 1.0 + aud * 0.6;
            }
            // ऊर्जा की लहरें (बीच से बाहर) + टिमटिमाहट
            float rr = length(p.xy);
            bright *= 1.0 + L_WAVE * 0.7 * pow(0.5 + 0.5 * sin(rr * 9.0 - t * 3.0), 8.0);
            bright *= 1.0 + L_SPARK * 0.9 * pow(0.5 + 0.5 * sin(t * (2.5 + seed * 6.0) + ph * 5.0), 14.0);
            // SECURE: ऊपर-नीचे चलती स्कैन वाली लहर
            float sd = (p.y - uScanY) * 11.0;
            bright *= 1.0 + L_SCAN * 1.6 * exp(-sd * sd);
            // गहराई: पीछे वाले कण धीमे और छोटे (parallax)
            float depth = clamp((p.z + 1.4) / 2.8, 0.0, 1.0);
            bright *= mix(0.28, 1.0, depth);
            float w = $CAM_Z - p.z;
            gl_Position = vec4(p.x * $FOCAL * uAspect.x, p.y * $FOCAL * uAspect.y, 0.0, w);
            gl_PointSize = clamp(sz * uSize * uPx * ($CAM_Z / w), 1.0, uMaxPt);
            vCol = clamp(col, 0.0, 1.0);
            vA = clamp(bright * uBright, 0.0, 4.0);
        }
    """.let(::clean)

    val PARTICLE_FS = """
        #version 300 es
        precision mediump float;
        in vec3 vCol;
        in float vA;
        uniform float uGlow;
        out vec4 o;
        void main() {
            vec2 q = gl_PointCoord * 2.0 - 1.0;
            float d = dot(q, q);
            if (d > 1.0) discard;
            float a = (exp(-d * 7.0) + exp(-d * 2.4) * 0.32 * uGlow) * vA * 0.62;
            a = min(a, 1.0);
            o = vec4(vCol * a, a);              // premultiplied - additive blending
        }
    """.let(::clean)

    val GLOW_VS = """
        #version 300 es
        layout(location = 0) in vec2 aPos;
        out vec2 vUv;
        void main() { vUv = aPos; gl_Position = vec4(aPos, 0.0, 1.0); }
    """.let(::clean)

    val GLOW_FS = """
        #version 300 es
        precision mediump float;
        in vec2 vUv;
        uniform float uL[${CoreLook.N}];
        uniform float uTime, uAudio, uGlow, uBright, uIntensity, uSecOk;
        uniform vec2 uAspect;
        out vec4 o;
        $DEFS
        void main() {
            vec2 uv = vUv / uAspect;
            float r = length(uv);
            float t = uTime;
            float edge = 1.0 - smoothstep(0.78, 0.98, r);         // किनारे तक शून्य: कोई चौकोर फ़्रेम नहीं
            float pulse = 1.0 + L_PA * 2.0 * sin(t * 6.2831853 * L_PF * 0.5);
            float ns = 0.085 * L_NUC * pulse * (1.0 + uAudio * L_AUDIO * 0.5 * uIntensity);
            float hot = exp(-pow(r / (ns * 0.38), 2.0));           // सफ़ेद तपता बीच
            float nuc = exp(-pow(r / ns, 2.0));
            float halo = exp(-r * r * 6.5) * 0.30 * uGlow * L_GLOW;  // volumetric glow
            float wave = L_WAVE * 0.16 * pow(0.5 + 0.5 * sin(r * 26.0 - t * 3.6), 10.0) * (1.0 - smoothstep(0.15, 0.7, r));
            vec3 c = NUC * nuc * 1.1 + vec3(1.0) * hot * 0.9 + mix(C1, C0, clamp(r * 1.6, 0.0, 1.0)) * halo + C1 * wave;
            // SECURE: असली जाँच सफल हुई तभी बाहर एक पतली पक्की रिंग
            float ok = uSecOk * exp(-pow((r - 0.70) * 60.0, 2.0)) * 0.9;
            c += C1 * ok;
            c *= uBright * edge;
            float a = clamp(max(c.r, max(c.g, c.b)), 0.0, 1.0);
            o = vec4(min(c, vec3(a)), a);
        }
    """.let(::clean)
}
