package com.dk.assistant.dkai.core

/**
 * 7 दिसंबर 2026: Energy Core के GLSL ES 3.00 shader (DK Core वाले [CoreShaders] बिना बदले, उनके ऊपर).
 *  - [STREAM_VS]: platform से गोले तक ऊपर जाते चमकते कण - रास्ता GPU पर गणित से (CPU हर frame सिर्फ़ समय भेजता है).
 *    fragment वही [CoreShaders.PARTICLE_FS] (नरम चमकता point sprite).
 *  - [ENERGY_FS]: एक ही चौकोर पर - नीचे का platform (गोल छल्ले + बीच का emitter), ऊपर जाती रोशनी की किरण,
 *    गोले के अंदर बहती लहरें, और बीच में "DK" (अक्षर भी गणित से - SDF; कोई font / तस्वीर नहीं, हर साइज़ पर तेज़ किनारे).
 *    "DK" सबसे आख़िर में और ढका हुआ नहीं (premultiplied alpha) - कण / लहरें उसे कभी नहीं छुपातीं.
 * जगह की इकाई: view का छोटा हिस्सा / 2 (गोल हमेशा गोल). uPal[7] = चुने रंग ([EnergyCore.fill]).
 */
object EnergyShaders {
    private fun clean(s: String): String = s.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")

    private val PAL_FN = """
        vec3 pal(float x) {
            float p = fract(x) * 7.0;
            int i = int(p);
            int j = i + 1;
            if (j > 6) j = 0;
            return mix(uPal[i], uPal[j], fract(p));
        }
    """

    val STREAM_VS = """
        #version 300 es
        precision highp float;
        layout(location = 0) in vec4 aS;          // बीज, धारा, रफ़्तार, आकार
        uniform float uTime, uPlatY, uPx, uMaxPt, uBright, uAudio;
        uniform vec3 uOrb;                        // गोले का बीच (x, y) + त्रिज्या
        uniform vec2 uAspect;
        uniform vec3 uPal[7];
        out vec3 vCol;
        out float vA;
        $PAL_FN
        void main() {
            float seed = aS.x, lane = aS.y, sp = aS.z, sz = aS.w;
            float k = fract(uTime * sp * (1.0 + uAudio * 0.6) + seed);
            float ang = lane * 6.2831853;
            float rr = 0.12 + 0.30 * fract(seed * 3.7);
            vec2 start = vec2(cos(ang) * rr, uPlatY + sin(ang) * rr * 0.28);
            vec2 enter = vec2(uOrb.x, uOrb.y - uOrb.z * 0.9);
            vec2 p;
            float a;
            if (k < 0.78) {
                // ऊपर की ओर, धीरे-धीरे बीच में मिलती धाराएँ (हल्की लहर के साथ)
                float u = k / 0.78;
                float e = u * u * (3.0 - 2.0 * u);
                p = mix(start, enter, vec2(e * e, u));
                p.x += sin(u * 7.0 + seed * 40.0 + uTime * 1.3) * 0.03 * (1.0 - u);
                a = smoothstep(0.0, 0.1, u) * (0.55 + 0.45 * u);
            } else {
                // गोले में पहुँचकर ऊर्जा पूरे गोले में फैलती है
                float u = (k - 0.78) / 0.22;
                float phi = 0.35 + fract(seed * 7.1) * 2.45;
                vec2 target = uOrb.xy + vec2(cos(phi), sin(phi)) * uOrb.z * (0.35 + 0.55 * fract(seed * 5.3));
                p = mix(enter, target, u * (2.0 - u));
                a = 1.0 - u * u;
            }
            gl_Position = vec4(p * uAspect, 0.0, 1.0);
            gl_PointSize = clamp(sz * uPx * (0.7 + 0.5 * a), 1.0, uMaxPt);
            vCol = mix(pal(seed + lane * 0.3), vec3(1.0), 0.35);
            vA = a * uBright * 0.95;
        }
    """.let(::clean)

    val ENERGY_FS = """
        #version 300 es
        precision highp float;
        uniform vec2 uRes;
        uniform vec3 uOrb;
        uniform vec3 uPal[7];
        uniform float uTime, uAudio, uPulse, uGlow, uPlatY, uBright;
        out vec4 o;
        $PAL_FN
        float seg(vec2 p, vec2 a, vec2 b) {
            vec2 pa = p - a, ba = b - a;
            float h = clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0);
            return length(pa - ba * h);
        }
        float box(vec2 p, vec2 b) {
            vec2 d = abs(p) - b;
            return length(max(d, 0.0)) + min(max(d.x, d.y), 0.0);
        }
        // गोल कोनों वाला आयत - r = (दायाँ-ऊपर, दायाँ-नीचे, बायाँ-ऊपर, बायाँ-नीचे)
        float rbox(vec2 p, vec2 b, vec4 r) {
            r.xy = (p.x > 0.0) ? r.xy : r.zw;
            r.x = (p.y > 0.0) ? r.x : r.y;
            vec2 q = abs(p) - b + r.x;
            return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r.x;
        }
        // "DK": ऊँचाई 1 (y -0.5..0.5), तिरछे मोटे अक्षर. < 0 = अक्षर के अंदर
        float dk(vec2 p) {
            const float W = 0.17;
            p.x += p.y * 0.2;
            // D = एक गोल-कोने वाला खोखला आयत (बाएँ कोने सीधे, दाएँ पूरे गोल) - हर जगह एक ही मोटाई, कोई जोड़ नहीं
            vec2 q = p - vec2(-0.31, 0.0);
            float dD = abs(rbox(q, vec2(0.27, 0.5), vec4(0.33, 0.33, 0.03, 0.03)) + W * 0.5) - W * 0.5;
            vec2 k = p - vec2(0.24, 0.0);
            float stem = box(k, vec2(W * 0.5, 0.5));
            float a1 = max(seg(k, vec2(0.03, -0.02), vec2(0.34, 0.5)) - W * 0.5, abs(k.y) - 0.5);
            float a2 = max(seg(k, vec2(0.10, 0.06), vec2(0.36, -0.5)) - W * 0.5, abs(k.y) - 0.5);
            return min(dD, min(stem, min(a1, a2)));
        }
        void main() {
            float mn = min(uRes.x, uRes.y);
            vec2 uv = (gl_FragCoord.xy - uRes * 0.5) / (mn * 0.5);
            float t = uTime;
            vec3 add = vec3(0.0);
            // ---- नीचे का platform: गोल छल्ले (ellipse = नीचे से देखा 3D), बीच का emitter, घूमती रोशनी
            vec2 pp = uv - vec2(0.0, uPlatY);
            if (abs(pp.y) < 0.24 && abs(pp.x) < 0.68) {
                vec2 e = vec2(pp.x, pp.y / 0.28);
                float er = length(e);
                float an = atan(e.y, e.x);
                float rings = 0.0;
                rings += exp(-abs(er - 0.16) * 110.0) * 0.9;
                rings += exp(-abs(er - 0.28) * 120.0) * (0.55 + 0.45 * sin(an * 3.0 + t * 1.1));
                rings += exp(-abs(er - 0.40) * 130.0) * (0.45 + 0.4 * step(0.0, sin(an * 10.0 - t * 0.8)));
                rings += exp(-abs(er - 0.54) * 140.0) * 0.5;
                float disk = exp(-er * er * 10.0) * 0.30;
                float emit = exp(-length(pp * vec2(1.0, 2.2)) * 22.0) * (1.2 + 0.4 * uPulse);
                add += pal(an * 0.159 + t * 0.03) * (rings + disk) * uGlow + mix(pal(0.0), vec3(1.0), 0.6) * emit;
            }
            // ---- platform से गोले तक की किरण
            float top = uOrb.y - uOrb.z * 0.85;
            if (uv.y > uPlatY && uv.y < top && abs(uv.x) < 0.12) {
                float h = (uv.y - uPlatY) / (top - uPlatY);
                float w = 0.022 + 0.028 * (1.0 - h);
                float core = exp(-uv.x * uv.x / (w * w));
                float fl = 0.82 + 0.18 * sin(uv.y * 22.0 - t * 5.0);
                float fade = smoothstep(0.0, 0.08, h) * (1.0 - smoothstep(0.85, 1.0, h) * 0.6);
                add += mix(pal(h * 0.5 + t * 0.04), vec3(1.0), 0.45 * core) * core * fl * fade * 0.7 * uGlow;
            }
            // ---- गोले के अंदर बहती लहरें (DK के चारों ओर)
            vec2 q = (uv - uOrb.xy) / uOrb.z;
            float qr = length(q);
            float fill = 0.0;
            vec3 txt = vec3(0.0);
            float side = 0.0;
            if (qr < 1.02) {
                float edge = 1.0 - smoothstep(0.82, 1.0, qr);
                for (int i = 0; i < 3; i++) {
                    float fi = float(i);
                    float yv = (0.20 + 0.06 * uAudio) * sin(q.x * (2.4 + 0.6 * fi) + t * (0.8 + 0.25 * fi) + fi * 2.1) * (1.0 - q.x * q.x)
                               + (fi - 1.0) * 0.22;
                    float ln = exp(-abs(q.y - yv) * 34.0) * 0.55 + exp(-abs(q.y - yv) * 9.0) * 0.12;
                    add += pal(q.x * 0.25 + fi * 0.33 + t * 0.03) * ln * edge * 0.55 * uGlow;
                }
                // ---- "DK": धातु जैसा, नरम चमकते किनारे, हल्की 3D गहराई, अंदर बहती ऊर्जा
                vec2 lp = q / 0.72;
                if (abs(lp.x) < 0.95 && abs(lp.y) < 0.8) {
                    float aa = 2.2 / (mn * 0.5 * uOrb.z * 0.72);
                    float d = dk(lp);
                    fill = smoothstep(aa, -aa, d);
                    float ds = dk(lp + vec2(-0.03, 0.045));
                    side = smoothstep(aa, -aa, ds) * (1.0 - fill);
                    float inner = clamp(-d / 0.085, 0.0, 1.0);
                    vec3 metal = mix(vec3(0.46, 0.52, 0.64), vec3(1.0), smoothstep(-0.55, 0.45, lp.y));
                    metal += exp(-pow((lp.y - 0.06 + lp.x * 0.15) * 7.0, 2.0)) * 0.45;
                    vec3 tint = pal(lp.x * 0.3 + t * 0.02);
                    txt = mix(tint * 1.15, metal * (0.62 + 0.38 * inner), smoothstep(0.0, 0.6, inner));
                    txt += tint * 0.32 * (0.5 + 0.5 * sin(lp.x * 9.0 - t * 2.5 + lp.y * 4.0)) * inner * (0.6 + 0.4 * uPulse);
                    txt *= 0.86 + 0.22 * uPulse;
                    float win = (1.0 - smoothstep(0.7, 0.95, abs(lp.x))) * (1.0 - smoothstep(0.55, 0.8, abs(lp.y)));
                    float g = exp(-max(d, 0.0) * 16.0) * (0.45 + 0.25 * uPulse) * uGlow * win;
                    add += tint * g * (1.0 - fill);
                }
            }
            vec3 sideCol = pal(0.5) * 0.30;
            float a = max(fill, side * 0.92);
            vec3 c = txt * fill + sideCol * side + add * (1.0 - a * 0.95);
            c *= uBright;
            o = vec4(min(c, vec3(4.0)), a);
        }
    """.let(::clean)
}
