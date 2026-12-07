package com.dk.assistant.dkai.core

import android.opengl.GLES30

/**
 * 7 दिसंबर 2026: Energy Core का GPU हिस्सा (OpenGL ES 3.0, सिर्फ़ GL thread) - [CoreRenderer] के बाद उसी frame में.
 *  - धारा वाले कण: एक तय साइज़ का VBO (एक बार / क्वालिटी बदलने पर), हर frame सिर्फ़ uniform + 1 draw call.
 *  - platform / किरण / लहरें / "DK": एक चौकोर पर 1 draw call ([EnergyShaders.ENERGY_FS]).
 *  - कोई texture / तस्वीर नहीं. हर frame कोई allocation नहीं. [release] = सारे GPU buffer / program छूटें.
 */
class EnergyRenderer {
    private var streamProg = 0
    private var fxProg = 0
    private var vao = 0
    private var vbo = 0
    private var quadVao = 0
    private var quadVbo = 0
    private var count = 0
    var error = ""; private set

    private var sTime = -1; private var sPlat = -1; private var sPx = -1; private var sMax = -1; private var sBright = -1
    private var sAudio = -1; private var sOrb = -1; private var sAspect = -1; private var sOff = -1; private var sPal = -1; private var sGlow = -1
    private var fRes = -1; private var fOrb = -1; private var fPal = -1; private var fTime = -1; private var fAudio = -1
    private var fPulse = -1; private var fGlow = -1; private var fPlat = -1; private var fBright = -1

    /** true = तैयार. false = shader नहीं चला ([error]) - तब सिर्फ़ गोला (बाकी हिस्से नहीं), कोई crash नहीं */
    fun init(): Boolean {
        streamProg = CoreRenderer.link(EnergyShaders.STREAM_VS, CoreShaders.PARTICLE_FS) { error = it }
        fxProg = CoreRenderer.link(CoreShaders.GLOW_VS, EnergyShaders.ENERGY_FS) { error = it }
        if (streamProg == 0 || fxProg == 0) { release(); return false }
        sTime = loc(streamProg, "uTime"); sPlat = loc(streamProg, "uPlatY"); sPx = loc(streamProg, "uPx"); sMax = loc(streamProg, "uMaxPt")
        sBright = loc(streamProg, "uBright"); sAudio = loc(streamProg, "uAudio"); sOrb = loc(streamProg, "uOrb")
        sAspect = loc(streamProg, "uAspect"); sOff = loc(streamProg, "uOff"); sPal = loc(streamProg, "uPal"); sGlow = loc(streamProg, "uGlow")
        fRes = loc(fxProg, "uScene"); fOrb = loc(fxProg, "uOrb"); fPal = loc(fxProg, "uPal"); fTime = loc(fxProg, "uTime")
        fAudio = loc(fxProg, "uAudio"); fPulse = loc(fxProg, "uPulse"); fGlow = loc(fxProg, "uGlow"); fPlat = loc(fxProg, "uPlatY")
        fBright = loc(fxProg, "uBright")
        val a = IntArray(1)
        GLES30.glGenVertexArrays(1, a, 0); quadVao = a[0]
        GLES30.glGenBuffers(1, a, 0); quadVbo = a[0]
        GLES30.glBindVertexArray(quadVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 8 * 4, CoreRenderer.buf(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)), GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glBindVertexArray(0)
        GLES30.glGenVertexArrays(1, a, 0); vao = a[0]
        GLES30.glGenBuffers(1, a, 0); vbo = a[0]
        return true
    }

    private fun loc(p: Int, n: String) = GLES30.glGetUniformLocation(p, n)

    /** धारा के कण GPU में (सिर्फ़ शुरू में / क्वालिटी बदलने पर) */
    fun upload(n: Int) {
        val data = FloatArray(n * EnergyCore.STREAM_STRIDE)
        count = EnergyCore.buildStream(n, data)
        GLES30.glBindVertexArray(vao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, CoreRenderer.buf(data), GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 4, GLES30.GL_FLOAT, false, EnergyCore.STREAM_STRIDE * 4, 0)
        GLES30.glBindVertexArray(0)
    }

    fun streams(): Int = count

    /**
     * गोले ([CoreRenderer.draw]) के बाद: पूरे view पर. [pal] = 21 float (7 रंग), [glow] = चमक (धीमे फ़ोन पर कम),
     * [pulse] 0..1 = "DK" की हल्की धड़कन (धारा पहुँचने के साथ).
     */
    fun draw(f: CoreRenderer.Frame, pal: FloatArray, pulse: Float, glow: Float, maxPt: Float) {
        GLES30.glViewport(0, 0, f.w, f.h)
        // पूरे view में दृश्य ([EnergyCore.scene]): इकाई u px, बीच (cx, cy)
        val u = if (f.su > 0f) f.su else minOf(f.w, f.h) / 2f
        val cx = if (f.su > 0f) f.scx else f.w / 2f; val cy = if (f.su > 0f) f.scy else f.h / 2f
        val minPx = 2f * u
        val ax = minPx / f.w; val ay = minPx / f.h
        val r = EnergyCore.ORB_R * f.look[CoreLook.RADIUS]
        // 1) धारा वाले कण - additive
        if (count > 0) {
            GLES30.glUseProgram(streamProg)
            GLES30.glUniform1f(sTime, f.t); GLES30.glUniform1f(sPlat, EnergyCore.PLAT_Y); GLES30.glUniform1f(sPx, minPx)
            GLES30.glUniform1f(sMax, maxPt); GLES30.glUniform1f(sBright, f.bright); GLES30.glUniform1f(sAudio, f.audio)
            GLES30.glUniform3f(sOrb, 0f, EnergyCore.ORB_Y, r); GLES30.glUniform2f(sAspect, ax, ay); GLES30.glUniform2f(sOff, 2f * cx / f.w - 1f, 2f * cy / f.h - 1f)
            GLES30.glUniform3fv(sPal, EnergyCore.PAL, pal, 0); GLES30.glUniform1f(sGlow, glow)
            GLES30.glBindVertexArray(vao)
            GLES30.glDrawArrays(GLES30.GL_POINTS, 0, count)
        }
        // 2) platform, किरण, लहरें, "DK" - DK ढका न जाए: premultiplied "ऊपर रखो" वाला blend (बाकी चमक additive ही रहती है)
        GLES30.glBlendFuncSeparate(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA, GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glUseProgram(fxProg)
        GLES30.glUniform3f(fRes, cx, cy, u); GLES30.glUniform3f(fOrb, 0f, EnergyCore.ORB_Y, r)
        GLES30.glUniform3fv(fPal, EnergyCore.PAL, pal, 0); GLES30.glUniform1f(fTime, f.t); GLES30.glUniform1f(fAudio, f.audio)
        GLES30.glUniform1f(fPulse, pulse); GLES30.glUniform1f(fGlow, glow); GLES30.glUniform1f(fPlat, EnergyCore.PLAT_Y)
        GLES30.glUniform1f(fBright, f.bright)
        // पूरा view बड़ा हुआ - shader सिर्फ़ दृश्य वाले डिब्बे में चले (खाली जगह पर GPU का काम नहीं)
        val bx = (cx - EnergyCore.SCENE_HALF_W * u).toInt().coerceAtLeast(0)
        val by = (cy + EnergyCore.SCENE_BOT * u).toInt().coerceAtLeast(0)
        val bw = ((cx + EnergyCore.SCENE_HALF_W * u).toInt() + 1).coerceAtMost(f.w) - bx
        val bh = ((cy + EnergyCore.SCENE_TOP * u).toInt() + 1).coerceAtMost(f.h) - by
        GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
        GLES30.glScissor(bx, by, bw.coerceAtLeast(1), bh.coerceAtLeast(1))
        GLES30.glBindVertexArray(quadVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glBlendFuncSeparate(GLES30.GL_ONE, GLES30.GL_ONE, GLES30.GL_ONE, GLES30.GL_ONE)
    }

    fun release() {
        if (vbo != 0 || quadVbo != 0) GLES30.glDeleteBuffers(2, intArrayOf(vbo, quadVbo), 0)
        if (vao != 0 || quadVao != 0) GLES30.glDeleteVertexArrays(2, intArrayOf(vao, quadVao), 0)
        if (streamProg != 0) GLES30.glDeleteProgram(streamProg)
        if (fxProg != 0) GLES30.glDeleteProgram(fxProg)
        streamProg = 0; fxProg = 0; vao = 0; vbo = 0; quadVao = 0; quadVbo = 0; count = 0
    }
}
