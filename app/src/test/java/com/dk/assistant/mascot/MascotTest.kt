package com.dk.assistant.mascot

import com.dk.assistant.dkai.DkaiOrbs
import com.dk.assistant.plus.models.ModelCatalog
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 26 दिसंबर 2026 (मालिक: "DK दोस्त 3D - Filament, APK में भारी चीज़ नहीं"): दिमाग़, फ़ाइलें, APK नियम */
class MascotTest {
    private fun root(p: String) = listOf(File("../$p"), File(p)).first { it.exists() }
    private fun src(p: String) = listOf(File("src/main/java/com/dk/assistant/$p"), File("app/src/main/java/com/dk/assistant/$p")).first { it.exists() }.readText()

    private fun brain() = MascotBrain(java.util.Random(7))
    private fun run(b: MascotBrain, secs: Float, call: Int, level: Float = 0f, each: (MascotBrain) -> Unit = {}) {
        var t = 0f
        while (t < secs) { b.step(1f / 60f, call, level); each(b); t += 1f / 60f }
    }

    // ---------------------------------------------------------------- दिमाग़
    @Test fun idle_breathes_blinks_looks_walks_turns() {
        val b = brain()
        var blinked = false; var looked = false; var walked = false; var turned = false
        run(b, 40f, MascotBrain.CALL_NONE) {
            if (it.weight("Blink") > 0.9f) blinked = true
            if (it.weight("LookLeft") > 0.2f || it.weight("LookRight") > 0.2f) looked = true
            if (it.clip == "Walk") walked = true
            if (kotlin.math.abs(it.yaw) > 5f) turned = true
            assertTrue(kotlin.math.abs(it.yaw) <= MascotBrain.IDLE_YAW_MAX + 0.01f)
            assertEquals(0f, it.weight("MouthOpen"), 0f)          // चुप = मुँह बंद
        }
        assertTrue("पलक", blinked); assertTrue("इधर-उधर देखना", looked); assertTrue("चलना", walked); assertTrue("घूमना", turned)
        assertEquals(MascotBrain.Mood.IDLE, b.mood)
    }

    @Test fun listen_stops_and_faces_front() {
        val b = brain()
        run(b, 20f, MascotBrain.CALL_NONE)
        run(b, 3f, MascotBrain.CALL_LISTEN)
        assertEquals(MascotBrain.Mood.LISTEN, b.mood)
        assertEquals("Listen", b.clip)
        assertEquals(0f, b.yaw, 0.5f)                                   // सामने
        assertEquals(0f, b.weight("LookLeft") + b.weight("LookRight"), 0.05f)
        assertTrue(b.weight("LookUp") > 0.1f)                           // ध्यान से
        run(b, 1f, MascotBrain.CALL_THINK)
        assertEquals("Listen", b.clip)
    }

    @Test fun talk_mouth_follows_voice() {
        val b = brain()
        run(b, 1f, MascotBrain.CALL_SPEAK, 0.9f)
        assertEquals("Talk", b.clip)
        val loud = b.weight("MouthWide") + b.weight("MouthO") + b.weight("MouthOpen")
        assertTrue(loud > 0.6f)
        run(b, 0.5f, MascotBrain.CALL_SPEAK, 0f)
        assertTrue(b.weight("MouthWide") + b.weight("MouthO") + b.weight("MouthOpen") < 0.1f)   // आवाज़ रुकी = मुँह बंद
        // बोलते समय मुँह खुलता-बंद होता (एक जैसा खुला नहीं)
        var lo = 1f; var hi = 0f; var t = 0f
        while (t < 3f) { val lv = if ((t * 6).toInt() % 2 == 0) 0.8f else 0.05f; b.step(1f / 60f, MascotBrain.CALL_SPEAK, lv)
            val m = b.weight("MouthWide") + b.weight("MouthO"); lo = minOf(lo, m); hi = maxOf(hi, m); t += 1f / 60f }
        assertTrue(hi - lo > 0.4f)
        run(b, 1f, MascotBrain.CALL_NONE, 0.9f)
        assertTrue(b.weight("MouthWide") < 0.05f)                       // बोलना बंद = level हो तो भी मुँह नहीं
    }

    @Test fun poke_laughs_then_returns() {
        val b = brain()
        run(b, 1f, MascotBrain.CALL_NONE)
        b.poke()
        run(b, 0.3f, MascotBrain.CALL_NONE)
        assertEquals(MascotBrain.Mood.LAUGH, b.mood)
        assertEquals("Laugh", b.clip)
        assertEquals(1f, b.weight("EyesHappy"), 0f)
        assertTrue(b.weight("MouthOpen") > 0.5f)
        run(b, MascotBrain.LAUGH_S + 0.5f, MascotBrain.CALL_NONE)
        assertEquals(MascotBrain.Mood.IDLE, b.mood)
        assertEquals(0f, b.weight("EyesHappy"), 0f)
    }

    @Test fun teased_three_times_sulks_and_turns_away() {
        val b = brain()
        run(b, 1f, MascotBrain.CALL_NONE)
        repeat(MascotBrain.POKES_TO_SULK) { b.poke(); run(b, 0.2f, MascotBrain.CALL_NONE) }
        assertEquals(MascotBrain.Mood.SULK, b.mood)
        assertEquals("Sulk", b.clip)
        run(b, 0.5f, MascotBrain.CALL_NONE)
        assertEquals(1f, b.weight("MouthPout"), 0f)
        assertTrue(b.weight("LookRight") > 0.4f)                        // नज़र फेर ली
        b.poke(); run(b, 0.1f, MascotBrain.CALL_NONE)
        assertEquals(MascotBrain.Mood.SULK, b.mood)                     // रूठा है - एक टैप से नहीं हँसता
        run(b, MascotBrain.SULK_S + 0.5f, MascotBrain.CALL_NONE)
        assertEquals(MascotBrain.Mood.IDLE, b.mood)
        // धीमे-धीमे छूना = हर बार हँसी, रूठना नहीं
        repeat(4) { b.poke(); run(b, MascotBrain.POKE_WINDOW_S + 0.1f, MascotBrain.CALL_NONE) { x -> assertFalse(x.mood == MascotBrain.Mood.SULK) } }
    }

    @Test fun crossfade_is_smooth_and_weights_bounded() {
        val b = brain()
        run(b, 1f, MascotBrain.CALL_NONE)
        b.step(1f / 60f, MascotBrain.CALL_SPEAK, 0.5f)
        assertEquals("Idle", b.prevClip)
        assertTrue(b.fade in 0f..0.2f)
        run(b, MascotBrain.FADE_S + 0.1f, MascotBrain.CALL_SPEAK, 0.5f)
        assertNull(b.prevClip); assertEquals(1f, b.fade, 0f)
        b.step(5f, MascotBrain.CALL_NONE, 0f)                           // ऐप पीछे से लौटा = बड़ी छलाँग नहीं
        assertTrue(b.clipT < 0.2f)
        run(b, 30f, MascotBrain.CALL_SPEAK, 1.5f) { x -> x.weights().values.forEach { assertTrue(it in 0f..1f) } }
        assertEquals(MascotBrain.MORPHS.toSet(), b.weights().keys)
    }

    @Test fun clips_and_morphs_match_glb() {
        assertEquals(setOf("Idle", "Walk", "Listen", "Talk", "Laugh", "Sulk"), MascotBrain.CLIPS.toSet())
        for (m in MascotBrain.Mood.values()) assertTrue(MascotBrain.clipOf(m, false) in MascotBrain.CLIPS)
        assertEquals(MascotBrain.Mood.TALK, MascotBrain.base(MascotBrain.CALL_SPEAK))
        assertEquals(MascotBrain.Mood.IDLE, MascotBrain.base(MascotBrain.CALL_NONE))
        // GLB (रिपो की mascot/) में यही नाम हैं
        val glb = File(root("mascot"), "dk_mascot.glb")
        assertEquals(MascotFiles.GLB.bytes, glb.length())
        val txt = String(glb.readBytes(), 0, 200_000, Charsets.ISO_8859_1)
        for (n in MascotBrain.MORPHS + MascotBrain.CLIPS) assertTrue(n, txt.contains("\"$n\""))
        for (j in listOf("head", "hand.L", "hand.R", "foot.L", "foot.R", "chest")) assertTrue(j, txt.contains("\"$j\""))
    }

    // ---------------------------------------------------------------- फ़ाइलें / APK नियम
    @Test fun files_pinned_and_outside_apk() {
        assertEquals(emptyList<String>(), ModelCatalog.problems(MascotFiles.ASSETS))
        assertEquals(emptyList<String>(), ModelCatalog.problems(ModelCatalog.ALL + MascotFiles.ASSETS))   // नाम / id टकराते नहीं
        assertTrue(MascotFiles.ASSETS.all { it.kind == ModelCatalog.Kind.MASCOT && it !in ModelCatalog.ALL })
        assertTrue(MascotFiles.ASSETS.none { it.fileName in ModelCatalog.REMOVED_FILES })
        assertEquals(MascotFiles.GLB.sha256, ModelCatalogSha.of(File(root("mascot"), "dk_mascot.glb")))
        assertTrue(MascotFiles.GLB.bytes < 2_100_000L)                  // मालिक: "2 MB तक"
        assertTrue(MascotFiles.FILAMENT.urls.all { it.contains("/filament-android/${MascotFiles.FILAMENT_VERSION}/") })
        assertTrue(MascotFiles.GLTFIO.urls.all { it.contains("/gltfio-android/${MascotFiles.FILAMENT_VERSION}/") })
        assertTrue(MascotFiles.GLB.urls.any { Regex("/[0-9a-f]{40}/mascot/").containsMatchIn(it) })   // commit-pinned
        // build.gradle का संस्करण = .so वाला संस्करण, और .so APK में नहीं
        val g = root("app/build.gradle.kts").readText()
        assertTrue(g.contains("filament-android:${MascotFiles.FILAMENT_VERSION}\"") && g.contains("gltfio-android:${MascotFiles.FILAMENT_VERSION}\""))
        assertTrue(g.contains("\"**/libfilament-jni.so\"") && g.contains("\"**/libgltfio-jni.so\""))
        val main = listOf(File("src/main"), File("app/src/main")).first { it.exists() }
        assertFalse(File(main, "assets/dk_mascot.glb").exists())
        // Filament.init / Gltfio.init = System.loadLibrary (APK में .so नहीं) - कहीं नहीं बुलाते
        val code = main.walkTopDown().filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
        assertFalse(code.contains("Filament.init(") || code.contains("Gltfio.init(") || code.contains("Utils.init("))
    }

    @Test fun abi_and_entries() {
        assertEquals("arm64-v8a", MascotFiles.abi(arrayOf("arm64-v8a", "armeabi-v7a", "armeabi")))
        assertEquals("armeabi-v7a", MascotFiles.abi(arrayOf("armeabi-v7a", "armeabi")))
        assertEquals("x86_64", MascotFiles.abi(arrayOf("x86_64", "arm64-v8a")))
        assertNull(MascotFiles.abi(arrayOf("mips")))
        assertNull(MascotFiles.abi(null))
        assertEquals("jni/arm64-v8a/libfilament-jni.so", MascotFiles.entry("arm64-v8a", MascotFiles.LIB_FILAMENT))
        assertEquals(listOf(MascotFiles.LIB_FILAMENT, MascotFiles.LIB_GLTFIO), MascotFiles.LOAD_ORDER.map { it.second })   // filament पहले
        assertTrue(MascotFiles.totalMb.endsWith("MB"))
    }

    @Test fun home_uses_mascot_with_fallback() {
        assertTrue(DkaiOrbs.ORBS.any { it.first == DkaiOrbs.MASCOT })
        assertEquals(DkaiOrbs.MASCOT, DkaiOrbs.valid("mascot"))
        assertEquals(3, DkaiOrbs.palette(DkaiOrbs.MASCOT).size)
        val s = src("dkai/DkaiScreen.kt")
        assertTrue(s.contains("onFail = { why -> mascotFailed = true"))                 // न चले = पुराना orb
        assertTrue(s.contains("centerMascot?.poke()"))                                  // छूना
        assertTrue(s.contains("centerMascot?.pause()") && s.contains("centerMascot?.resume()"))
        assertTrue(s.contains("if (!showMascot) centerMascot?.let { v -> (v.parent as? ViewGroup)?.removeView(v); centerMascot = null }"))
        val v = src("mascot/MascotView.kt")
        assertTrue(v.contains("View.BlendMode.TRANSLUCENT") && v.contains("ui.isOpaque = false") && v.contains("clearColor = doubleArrayOf(0.0, 0.0, 0.0, 0.0)"))
    }
}

/** test के लिए SHA-256 (ModelManager वाला Android import खींचता) */
private object ModelCatalogSha {
    fun of(f: File): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val buf = ByteArray(65536); while (true) { val n = i.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
