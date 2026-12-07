package com.dk.assistant.dkai.core

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.sin

/**
 * Core का GPU वाला हिस्सा (OpenGL ES 3.0) - सिर्फ़ GL thread से ([DKCoreView] का thread).
 *
 *  - कण एक बार GPU की memory (VBO + VAO) में - हर frame कोई allocation नहीं, CPU कणों की जगह नहीं गिनता.
 *  - हर frame: [CoreLook] वाली पट्टी नई हालत की ओर ([CoreLook.approach]), घुमाव की matrix, कुछ uniform, 2 draw call
 *    (पहले चमक / nucleus, फिर सारे कण - additive blending).
 *  - क्वालिटी / कणों की संख्या बदले = सिर्फ़ तब VBO फिर से (हर frame नहीं).
 */
class CoreRenderer {
    private var prog = 0
    private var glowProg = 0
    private var vao = 0
    private var vbo = 0
    private var quadVao = 0
    private var quadVbo = 0
    private var count = 0
    var maxPoint = 64f; private set
    var renderer: String = ""; private set
    var glesMajor = 3; private set
    var glesMinor = 0; private set

    // uniform locations
    private var uL = -1; private var uRot = -1; private var uRing = -1; private var uTime = -1; private var uRingT = -1
    private var uAudio = -1; private var uSize = -1; private var uIntensity = -1; private var uScanY = -1; private var uPx = -1
    private var uMaxPt = -1; private var uBright = -1; private var uAspect = -1; private var uGlowP = -1
    private var gL = -1; private var gTime = -1; private var gAudio = -1; private var gGlow = -1; private var gBright = -1
    private var gIntensity = -1; private var gSecOk = -1; private var gAspect = -1

    // हर frame वाले काम के लिए पहले से बने array (allocation नहीं)
    private val rot = FloatArray(9)
    private val ringM = FloatArray(9 * CoreParticles.RINGS)
    private val tmpA = FloatArray(9)
    private val tmpB = FloatArray(9)
    private val tilts = arrayOf(floatArrayOf(1.22f, 0f), floatArrayOf(1.22f, 2.094f), floatArrayOf(1.22f, 4.189f))

    /** true = GLES 3 तैयार. false = यह फ़ोन / emulator नहीं चला सकता ([error] में वजह) */
    fun init(): Boolean {
        val v = IntArray(1)
        GLES30.glGetIntegerv(GLES30.GL_MAJOR_VERSION, v, 0); glesMajor = v[0]
        GLES30.glGetIntegerv(GLES30.GL_MINOR_VERSION, v, 0); glesMinor = v[0]
        renderer = GLES30.glGetString(GLES30.GL_RENDERER).orEmpty()
        val pr = FloatArray(2)
        GLES30.glGetFloatv(GLES30.GL_ALIASED_POINT_SIZE_RANGE, pr, 0)
        maxPoint = pr[1].coerceAtLeast(8f)
        prog = link(CoreShaders.PARTICLE_VS, CoreShaders.PARTICLE_FS)
        glowProg = link(CoreShaders.GLOW_VS, CoreShaders.GLOW_FS)
        if (prog == 0 || glowProg == 0) return false
        uL = GLES30.glGetUniformLocation(prog, "uL"); uRot = GLES30.glGetUniformLocation(prog, "uRot")
        uRing = GLES30.glGetUniformLocation(prog, "uRing"); uTime = GLES30.glGetUniformLocation(prog, "uTime")
        uRingT = GLES30.glGetUniformLocation(prog, "uRingT"); uAudio = GLES30.glGetUniformLocation(prog, "uAudio")
        uSize = GLES30.glGetUniformLocation(prog, "uSize"); uIntensity = GLES30.glGetUniformLocation(prog, "uIntensity")
        uScanY = GLES30.glGetUniformLocation(prog, "uScanY"); uPx = GLES30.glGetUniformLocation(prog, "uPx")
        uMaxPt = GLES30.glGetUniformLocation(prog, "uMaxPt"); uBright = GLES30.glGetUniformLocation(prog, "uBright")
        uAspect = GLES30.glGetUniformLocation(prog, "uAspect"); uGlowP = GLES30.glGetUniformLocation(prog, "uGlow")
        gL = GLES30.glGetUniformLocation(glowProg, "uL"); gTime = GLES30.glGetUniformLocation(glowProg, "uTime")
        gAudio = GLES30.glGetUniformLocation(glowProg, "uAudio"); gGlow = GLES30.glGetUniformLocation(glowProg, "uGlow")
        gBright = GLES30.glGetUniformLocation(glowProg, "uBright"); gIntensity = GLES30.glGetUniformLocation(glowProg, "uIntensity")
        gSecOk = GLES30.glGetUniformLocation(glowProg, "uSecOk"); gAspect = GLES30.glGetUniformLocation(glowProg, "uAspect")
        // चमक वाला चौकोर (दो त्रिकोण)
        val a = IntArray(1)
        GLES30.glGenVertexArrays(1, a, 0); quadVao = a[0]
        GLES30.glGenBuffers(1, a, 0); quadVbo = a[0]
        GLES30.glBindVertexArray(quadVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        val q = buf(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 8 * 4, q, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glBindVertexArray(0)
        GLES30.glGenVertexArrays(1, a, 0); vao = a[0]
        GLES30.glGenBuffers(1, a, 0); vbo = a[0]
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFuncSeparate(GLES30.GL_ONE, GLES30.GL_ONE, GLES30.GL_ONE, GLES30.GL_ONE)
        val e = GLES30.glGetError()
        if (e != GLES30.GL_NO_ERROR) error = "gl error 0x" + Integer.toHexString(e) + " (चलता रहेगा)"
        return true
    }

    var error = ""; private set

    /** कण GPU में (सिर्फ़ शुरू में / क्वालिटी बदलने पर) */
    fun upload(body: Int, ringPoints: Int) {
        val data = FloatArray(CoreParticles.floatsFor(body, ringPoints))
        count = CoreParticles.build(body, ringPoints, data)
        GLES30.glBindVertexArray(vao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, buf(data), GLES30.GL_STATIC_DRAW)
        val stride = CoreParticles.STRIDE * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 4, GLES30.GL_FLOAT, false, stride, 12)
        GLES30.glBindVertexArray(0)
    }

    fun particles(): Int = count

    /** frame के मान (CPU से) - एक ही object, हर frame भरा जाता */
    class Frame {
        var t = 0f; var spin = 0f; var tilt = 0f; var ringT = 0f; var audio = 0f; var scanY = 0f; var secOk = 0f
        var size = 1f; var glow = 1f; var bright = 1f; var intensity = 1f
        var w = 1; var h = 1
        /** 7 दिसंबर 2026 (Energy Core): गोला view के इस हिस्से में (px; [vw] = 0 = पूरा view) - नीचे platform की जगह */
        var vx = 0; var vy = 0; var vw = 0; var vh = 0
        /** Energy Core का पूरा दृश्य: इकाई (px) और बीच (GL px) - [EnergyCore.scene] */
        var su = 0f; var scx = 0f; var scy = 0f
        val look = FloatArray(CoreLook.N)
    }

    fun draw(f: Frame) {
        GLES30.glViewport(0, 0, f.w, f.h)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        val vw = if (f.vw > 0) f.vw else f.w
        val vh = if (f.vh > 0) f.vh else f.h
        if (f.vw > 0) GLES30.glViewport(f.vx, f.vy, vw, vh)
        val minPx = minOf(vw, vh).toFloat()
        val ax = minPx / vw; val ay = minPx / vh        // चौड़ा / लंबा view = गोला गोल ही रहे, खिंचे नहीं
        // घुमाव: y के चारों ओर (धीमा) + हल्का आगे-पीछे झुकाव (parallax)
        rotY(f.spin, tmpA); rotX(f.tilt, tmpB); mul(tmpB, tmpA, rot)
        for (i in 0 until CoreParticles.RINGS) {
            rotX(tilts[i][0], tmpA); rotY(tilts[i][1], tmpB)
            mul(tmpB, tmpA, tmpA)                         // छल्ले का अपना झुकाव
            mul(rot, tmpA, tmpB)                          // गोले के साथ घूमे
            System.arraycopy(tmpB, 0, ringM, i * 9, 9)
        }
        // 1) चमक + nucleus
        GLES30.glUseProgram(glowProg)
        GLES30.glUniform1fv(gL, CoreLook.N, f.look, 0)
        GLES30.glUniform1f(gTime, f.t); GLES30.glUniform1f(gAudio, f.audio); GLES30.glUniform1f(gGlow, f.glow)
        GLES30.glUniform1f(gBright, f.bright); GLES30.glUniform1f(gIntensity, f.intensity); GLES30.glUniform1f(gSecOk, f.secOk)
        GLES30.glUniform2f(gAspect, ax, ay)
        GLES30.glBindVertexArray(quadVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        // 2) सारे कण
        if (count > 0) {
            GLES30.glUseProgram(prog)
            GLES30.glUniform1fv(uL, CoreLook.N, f.look, 0)
            GLES30.glUniformMatrix3fv(uRot, 1, false, rot, 0)
            GLES30.glUniformMatrix3fv(uRing, CoreParticles.RINGS, false, ringM, 0)
            GLES30.glUniform1f(uTime, f.t); GLES30.glUniform1f(uRingT, f.ringT); GLES30.glUniform1f(uAudio, f.audio)
            GLES30.glUniform1f(uSize, f.size); GLES30.glUniform1f(uIntensity, f.intensity); GLES30.glUniform1f(uScanY, f.scanY)
            GLES30.glUniform1f(uPx, minPx); GLES30.glUniform1f(uMaxPt, maxPoint); GLES30.glUniform1f(uBright, f.bright)
            GLES30.glUniform1f(uGlowP, f.glow)
            GLES30.glUniform2f(uAspect, ax, ay)
            GLES30.glBindVertexArray(vao)
            GLES30.glDrawArrays(GLES30.GL_POINTS, 0, count)
        }
        GLES30.glBindVertexArray(0)
    }

    fun release() {
        val a = intArrayOf(vbo, quadVbo)
        GLES30.glDeleteBuffers(2, a, 0)
        val v = intArrayOf(vao, quadVao)
        GLES30.glDeleteVertexArrays(2, v, 0)
        if (prog != 0) GLES30.glDeleteProgram(prog)
        if (glowProg != 0) GLES30.glDeleteProgram(glowProg)
        prog = 0; glowProg = 0; count = 0
    }

    private fun link(vs: String, fs: String): Int = link(vs, fs) { error = it }

    companion object {
        /** shader जोड़ो (Core और Energy Core दोनों) - नहीं बना = 0, वजह [err] में */
        fun link(vs: String, fs: String, err: (String) -> Unit): Int {
            val v = compile(GLES30.GL_VERTEX_SHADER, vs, err); val f = compile(GLES30.GL_FRAGMENT_SHADER, fs, err)
            if (v == 0 || f == 0) {
                if (v != 0) { GLES30.glDeleteShader(v) }
                if (f != 0) { GLES30.glDeleteShader(f) }
                return 0
            }
            val p = GLES30.glCreateProgram()
            GLES30.glAttachShader(p, v); GLES30.glAttachShader(p, f); GLES30.glLinkProgram(p)
            GLES30.glDeleteShader(v); GLES30.glDeleteShader(f)
            val ok = IntArray(1)
            GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
            if (ok[0] == 0) { err("link: " + GLES30.glGetProgramInfoLog(p)); GLES30.glDeleteProgram(p); return 0 }
            return p
        }

        private fun compile(type: Int, src: String, err: (String) -> Unit): Int {
            val s = GLES30.glCreateShader(type)
            GLES30.glShaderSource(s, src); GLES30.glCompileShader(s)
            val ok = IntArray(1)
            GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) { err((if (type == GLES30.GL_VERTEX_SHADER) "vs: " else "fs: ") + GLES30.glGetShaderInfoLog(s)); GLES30.glDeleteShader(s); return 0 }
            return s
        }

        fun buf(a: FloatArray): FloatBuffer = ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(a); position(0) }

        /** column-major 3x3 (GL जैसा) */
        fun rotY(a: Float, o: FloatArray) {
            val c = cos(a); val s = sin(a)
            o[0] = c; o[1] = 0f; o[2] = -s; o[3] = 0f; o[4] = 1f; o[5] = 0f; o[6] = s; o[7] = 0f; o[8] = c
        }
        fun rotX(a: Float, o: FloatArray) {
            val c = cos(a); val s = sin(a)
            o[0] = 1f; o[1] = 0f; o[2] = 0f; o[3] = 0f; o[4] = c; o[5] = s; o[6] = 0f; o[7] = -s; o[8] = c
        }
        private val mt = FloatArray(9)
        /** o = a * b (column-major). o, a या b एक ही array हो सकता है */
        fun mul(a: FloatArray, b: FloatArray, o: FloatArray) {
            synchronized(mt) {
                for (col in 0..2) for (row in 0..2) {
                    var s = 0f
                    for (k in 0..2) s += a[k * 3 + row] * b[col * 3 + k]
                    mt[col * 3 + row] = s
                }
                System.arraycopy(mt, 0, o, 0, 9)
            }
        }
    }
}
