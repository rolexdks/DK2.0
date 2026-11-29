package com.dk.assistant.dkai.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** 29 नवंबर 2026 (मालिक: 3D Particle Core): हर हालत का अपना रंग / चाल, धीमा बदलाव, आवाज़ के दो स्रोत अलग */
class CoreLookTest {
    private fun rgb(v: FloatArray, at: Int) = Triple(v[at], v[at + 1], v[at + 2])
    private fun col(c: Int) = Triple(((c shr 16) and 0xFF) / 255f, ((c shr 8) and 0xFF) / 255f, (c and 0xFF) / 255f)
    private fun close(a: Triple<Float, Float, Float>, b: Triple<Float, Float, Float>) =
        abs(a.first - b.first) < 0.01f && abs(a.second - b.second) < 0.01f && abs(a.third - b.third) < 0.01f
    private fun hasColor(v: FloatArray, c: Int) = listOf(CoreLook.C0, CoreLook.C1, CoreLook.C2, CoreLook.C3).any { close(rgb(v, it), col(c)) }

    @Test fun everyStateHasItsOwnLook() {
        val all = CoreState.entries.map { CoreLook.of(it).toList() }
        // MEMORY की दो हालत में रंग वही, सिर्फ़ बहाव उल्टा - बाकी सब अलग
        assertEquals(all.size, all.toSet().size)
        for (s in CoreState.entries) assertEquals(CoreLook.N, CoreLook.of(s).size)
    }

    @Test fun ownerColorsPerState() {
        // THINKING: cyan / गहरा नीला / सुनहरा + नारंगी nucleus
        val th = CoreLook.of(CoreState.THINKING)
        assertTrue(hasColor(th, 0x22D3EE) && hasColor(th, 0x1D4ED8) && hasColor(th, 0xFACC15))
        val nuc = rgb(th, CoreLook.NUC); assertTrue("नारंगी nucleus", nuc.first > 0.9f && nuc.second in 0.4f..0.65f && nuc.third < 0.2f)
        // SPEAKING: golden orange / amber / yellow + cyan झलक
        val sp = CoreLook.of(CoreState.SPEAKING)
        assertTrue(hasColor(sp, 0xFF9F1C) && hasColor(sp, 0xFFB703) && hasColor(sp, 0xFFE066) && hasColor(sp, 0x5EEBFF))
        // PROCESSING: neon purple / electric blue / magenta + सफ़ेद बीच, घूमती धाराएँ
        val pr = CoreLook.of(CoreState.PROCESSING)
        assertTrue(hasColor(pr, 0xB026FF) && hasColor(pr, 0x3B5BFF) && hasColor(pr, 0xFF2BD6))
        assertTrue(close(rgb(pr, CoreLook.NUC), col(0xFFFFFF)))
        assertTrue(pr[CoreLook.SPIRAL] >= 0.9f)
        // ACTIVE: electric green / cyan / gold
        val ac = CoreLook.of(CoreState.ACTIVE)
        assertTrue(hasColor(ac, 0x22FF88) && hasColor(ac, 0x00E5FF) && hasColor(ac, 0xFFC83D))
        // SECURE: ice blue / cyan / white / deep blue + षट्कोण कवच + स्कैन
        val se = CoreLook.of(CoreState.SECURE)
        assertTrue(hasColor(se, 0xBFEFFF) && hasColor(se, 0x22D3EE) && hasColor(se, 0xFFFFFF) && hasColor(se, 0x1E3A8A))
        assertEquals(1f, se[CoreLook.HEX]); assertEquals(1f, se[CoreLook.SCAN])
        // MEMORY: violet / purple / blue / pink + झुंड; सेव = बाहर, खोज = अंदर
        val ms = CoreLook.of(CoreState.MEMORY_SAVING); val mr = CoreLook.of(CoreState.MEMORY_RETRIEVING)
        assertTrue(hasColor(ms, 0x8B5CF6) && hasColor(ms, 0xA855F7) && hasColor(ms, 0x3B82F6) && hasColor(ms, 0xF472B6))
        assertTrue(ms[CoreLook.CLUSTER] > 0.5f && mr[CoreLook.CLUSTER] > 0.5f)
        assertTrue(ms[CoreLook.FLOW] > 0f && mr[CoreLook.FLOW] < 0f)
        // CALM: गरम सुनहरा / amber / cream, सबसे धीमा
        val ca = CoreLook.of(CoreState.CALM)
        assertTrue(hasColor(ca, 0xF5C451) && hasColor(ca, 0xF59E0B) && hasColor(ca, 0xFFF3D6))
        assertTrue(CoreState.entries.all { CoreLook.of(it)[CoreLook.ROT] >= ca[CoreLook.ROT] })
        // LISTENING: blue / cyan / violet / white
        val li = CoreLook.of(CoreState.LISTENING)
        assertTrue(hasColor(li, 0x3B82F6) && hasColor(li, 0x22D3EE) && hasColor(li, 0x8B5CF6))
        // IDLE: deep blue / cyan / white / हल्का सुनहरा
        val id = CoreLook.of(CoreState.IDLE)
        assertTrue(hasColor(id, 0x1E3A8A) && hasColor(id, 0x22D3EE) && hasColor(id, 0xE8B54A))
    }

    @Test fun onlyVoiceStatesReactToAudio() {
        for (s in CoreState.entries) {
            val a = CoreLook.of(s)[CoreLook.AUDIO]
            if (s == CoreState.LISTENING || s == CoreState.SPEAKING) assertTrue(s.name, a > 0f) else assertEquals(s.name, 0f, a)
        }
    }

    @Test fun twoAudioSourcesNeverMix() {
        assertEquals(0.7f, CoreLook.audioFor(CoreState.LISTENING, 0.7f, 0.2f))
        assertEquals("सुनते समय DK की आवाज़ नहीं गिनी", 0f, CoreLook.audioFor(CoreState.LISTENING, 0f, 0.9f))
        assertEquals(0.4f, CoreLook.audioFor(CoreState.SPEAKING, 0.9f, 0.4f))
        assertEquals("बोलते समय माइक नहीं गिना", 0f, CoreLook.audioFor(CoreState.SPEAKING, 0.9f, 0f))
        assertEquals("नापी हुई आवाज़ नहीं = 0, नकली ज़ोर नहीं", 0f, CoreLook.audioFor(CoreState.SPEAKING, 0.9f, DKCoreView.NONE))
        for (s in CoreState.entries.filter { it != CoreState.LISTENING && it != CoreState.SPEAKING }) assertEquals(0f, CoreLook.audioFor(s, 1f, 1f))
        assertEquals(1f, CoreLook.audioFor(CoreState.LISTENING, 5f, 0f))
    }

    @Test fun transitionIsSmoothNoJump() {
        val cur = CoreLook.copy(CoreState.IDLE)
        val target = CoreLook.of(CoreState.SPEAKING)
        val k = CoreLook.approach(cur, target, 1f / 60f)
        assertTrue("एक frame में छोटा कदम (कोई झटका नहीं): $k", k in 0.01f..0.1f)
        repeat(60) { CoreLook.approach(cur, target, 1f / 60f) }          // ~1 सेकंड
        for (i in 0 until CoreLook.N) assertTrue("1 सेकंड में लगभग पूरा ($i)", abs(cur[i] - target[i]) <= abs(CoreLook.of(CoreState.IDLE)[i] - target[i]) * 0.1f + 1e-4f)
        // बड़ा dt (ऐप पीछे से लौटा) भी एक झटके में नहीं
        val c2 = CoreLook.copy(CoreState.IDLE)
        assertTrue(CoreLook.approach(c2, target, 5f) < 0.6f)
        // साझा पट्टी कभी नहीं बदलती
        assertNotEquals(CoreLook.of(CoreState.IDLE).toList(), cur.toList())
        assertEquals(CoreLook.copy(CoreState.IDLE).toList(), CoreLook.of(CoreState.IDLE).toList())
    }

    @Test fun lerp() {
        val out = FloatArray(CoreLook.N)
        CoreLook.lerp(CoreLook.of(CoreState.IDLE), CoreLook.of(CoreState.CALM), 0f, out)
        for (i in 0 until CoreLook.N) assertEquals(CoreLook.of(CoreState.IDLE)[i], out[i], 1e-5f)
        CoreLook.lerp(CoreLook.of(CoreState.IDLE), CoreLook.of(CoreState.CALM), 1f, out)
        for (i in 0 until CoreLook.N) assertEquals(CoreLook.of(CoreState.CALM)[i], out[i], 1e-5f)
        CoreLook.lerp(CoreLook.of(CoreState.IDLE), CoreLook.of(CoreState.CALM), 0.5f, out)
        assertEquals((CoreLook.of(CoreState.IDLE)[CoreLook.ROT] + CoreLook.of(CoreState.CALM)[CoreLook.ROT]) / 2f, out[CoreLook.ROT], 1e-5f)
    }
}
