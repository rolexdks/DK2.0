package com.dk.assistant.mascot

import com.dk.assistant.WorkState
import com.dk.assistant.plus.models.ModelCatalog
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 27 दिसंबर 2026 (मालिक: "मुँह क्यों नहीं दिख रहा, सही करो" + "island में DK के icon की जगह चंदू दिखे और सब काम करे").
 */
class ChanduIslandTest {
    private fun root(p: String) = listOf(File("../$p"), File(p)).first { it.exists() }
    private fun src(p: String) = listOf(File("src/main/java/com/dk/assistant/$p"), File("app/src/main/java/com/dk/assistant/$p"))
        .first { it.exists() }.readText()

    /** GLB में mesh के त्रिकोणों का क्षेत्र-भारित सामान्य (winding से, Filament इसी से पीछे वाली सतह छोड़ता है) */
    private fun meshNormal(name: String): DoubleArray {
        val b = File(root("mascot"), "dk_chandu.glb").readBytes()
        val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        val len = bb.getInt(12)
        val json = org.json.JSONObject(String(b, 20, len, Charsets.UTF_8))
        val bin = 20 + len + 8
        val acc = json.getJSONArray("accessors"); val views = json.getJSONArray("bufferViews")
        fun off(i: Int): Int { val a = acc.getJSONObject(i); return bin + views.getJSONObject(a.getInt("bufferView")).optInt("byteOffset", 0) + a.optInt("byteOffset", 0) }
        val meshes = json.getJSONArray("meshes")
        val m = (0 until meshes.length()).map { meshes.getJSONObject(it) }.first { it.getString("name") == name }
        val sum = DoubleArray(3)
        val prims = m.getJSONArray("primitives")
        for (p in 0 until prims.length()) {
            val pr = prims.getJSONObject(p)
            val pos = pr.getJSONObject("attributes").getInt("POSITION"); val po = off(pos)
            val ix = pr.getInt("indices"); val io = off(ix)
            val ct = acc.getJSONObject(ix).getInt("componentType"); val n = acc.getJSONObject(ix).getInt("count")
            fun idx(k: Int): Int = when (ct) { 5123 -> bb.getShort(io + k * 2).toInt() and 0xFFFF; 5125 -> bb.getInt(io + k * 4); else -> b[io + k].toInt() and 255 }
            fun v(i: Int, c: Int) = bb.getFloat(po + (i * 3 + c) * 4).toDouble()
            var t = 0
            while (t + 2 < n) {
                val a = idx(t); val c1 = idx(t + 1); val c2 = idx(t + 2)
                val ux = v(c1, 0) - v(a, 0); val uy = v(c1, 1) - v(a, 1); val uz = v(c1, 2) - v(a, 2)
                val wx = v(c2, 0) - v(a, 0); val wy = v(c2, 1) - v(a, 1); val wz = v(c2, 2) - v(a, 2)
                sum[0] += uy * wz - uz * wy; sum[1] += uz * wx - ux * wz; sum[2] += ux * wy - uy * wx
                t += 3
            }
        }
        val l = Math.sqrt(sum[0] * sum[0] + sum[1] * sum[1] + sum[2] * sum[2])
        return DoubleArray(3) { sum[it] / l }
    }

    @Test fun mouth_and_face_parts_face_the_camera() {
        // glTF में सामने = +z. पहले मुँह -0.38 (पीछे) = फ़ोन पर ग़ायब
        assertTrue(meshNormal("DK_Mouth")[2] > 0.2)
        for (n in listOf("DK_Face", "DK_Eye_L", "DK_Eye_R", "DK_Brows")) assertTrue(n, meshNormal(n)[2] > 0.5)
        val build = File(root("mascot"), "build_dk_chandu.py").readText()
        assertTrue(build.contains("faces.append((a, a + NS + 1, a + NS + 2, a + 1))"))
    }

    @Test fun new_glb_replaces_old_download() {
        assertEquals("dk_chandu_v2", MascotFiles.CHANDU.id)
        assertEquals("dk_chandu_v2.glb", MascotFiles.CHANDU.fileName)
        assertTrue("dk_chandu_v1.glb" in ModelCatalog.REMOVED_FILES)               // उल्टे मुँह वाली पुरानी फ़ाइल मिटे
        assertFalse(MascotFiles.CHANDU.fileName in ModelCatalog.REMOVED_FILES)
        assertTrue((MascotFiles.CHANDU_ASSETS + MascotFiles.ASSETS).none { it.fileName in ModelCatalog.REMOVED_FILES })
    }

    @Test fun island_strip_follows_work_state_and_star() {
        val P = ChanduIconPlan
        assertEquals(ChanduIconPlan.Strip.IDLE, P.strip(WorkState.IDLE, 0L, 10_000L))
        assertEquals(ChanduIconPlan.Strip.LISTEN, P.strip(WorkState.LISTENING, 0L, 10_000L))
        assertEquals(ChanduIconPlan.Strip.THINK, P.strip(WorkState.THINKING, 0L, 10_000L))
        assertEquals(ChanduIconPlan.Strip.SPEAK, P.strip(WorkState.SPEAKING, 0L, 10_000L))
        assertEquals(ChanduIconPlan.Strip.WORK, P.strip(WorkState.WORKING, 0L, 10_000L))
        assertEquals(ChanduIconPlan.Strip.STAR, P.strip(WorkState.IDLE, 9_000L, 10_000L))            // काम पूरा = तारा
        assertEquals(ChanduIconPlan.Strip.IDLE, P.strip(WorkState.IDLE, 9_000L, 9_000L + P.STAR_MS)) // फिर सामान्य
        assertEquals(0, P.frameAt(0L)); assertEquals(1, P.frameAt(100L)); assertEquals(0, P.frameAt(1200L))
        for (ms in 0L..5000L step 37) assertTrue(P.frameAt(ms) in 0 until P.FRAMES)
    }

    @Test fun island_frames_small_transparent_webp() {
        val dir = File(root("app/src/main"), "res/drawable-nodpi")
        var total = 0L
        for (s in ChanduIconPlan.Strip.values()) {
            val f = File(dir, s.file + ".webp")
            assertTrue(f.path, f.isFile)
            val b = f.readBytes(); total += b.size
            assertEquals("RIFF", String(b, 0, 4, Charsets.US_ASCII)); assertEquals("WEBP", String(b, 8, 4, Charsets.US_ASCII))
            assertEquals("VP8X", String(b, 12, 4, Charsets.US_ASCII))                     // VP8X = alpha (पारदर्शी, सफ़ेद डिब्बा नहीं)
            assertTrue((b[20].toInt() and 0x10) != 0)
            fun u24(o: Int) = (b[o].toInt() and 255) or ((b[o + 1].toInt() and 255) shl 8) or ((b[o + 2].toInt() and 255) shl 16)
            assertEquals(ChanduIconPlan.FRAMES * ChanduIconPlan.FRAME_PX, u24(24) + 1)
            assertEquals(ChanduIconPlan.FRAME_PX, u24(27) + 1)
        }
        assertTrue("कुल $total", total < 400_000L)
    }

    @Test fun island_uses_chandu_mark_with_toggle() {
        val isl = src("DKIsland.kt")
        assertTrue(isl.contains("private fun dkMark("))
        assertTrue(isl.contains("ChanduIcon(c)"))
        assertTrue(Regex("dkMark\\(").findAll(isl).count() >= 4)
        assertTrue(src("Prefs.kt").contains("getBoolean(\"island_chandu\", true)"))
        assertTrue(src("SettingsIslandLook.kt").contains("setIslandChandu"))
        val ic = src("mascot/ChanduIcon.kt")
        assertTrue(ic.contains("removeCallbacks(tick)"))                                  // छिपे तो रुके (बैटरी)
        assertTrue(ic.contains("inScaled = false"))
    }
}
