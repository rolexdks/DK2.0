package com.dk.assistant.mascot

import com.dk.assistant.FloatChar
import com.dk.assistant.plus.models.ModelCatalog
import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 26 दिसंबर 2026 (मालिक: "DK चंदू - तस्वीर वाला रोएँदार 3D पात्र होम स्क्रीन पर"): दिमाग़, फ़ाइल, छूना */
class BuddyBrainTest {
    private fun root(p: String) = listOf(File("../$p"), File(p)).first { it.exists() }
    private fun brain(seed: Long = 11) = BuddyBrain(java.util.Random(seed))
    private fun run(b: BuddyBrain, secs: Float, call: Int = BuddyBrain.CALL_NONE, level: Float = 0f, hour: Int = 13,
                    each: (BuddyBrain) -> Unit = {}) {
        var t = 0f
        while (t < secs) { b.step(1f / 30f, call, level, hour); each(b); t += 1f / 30f }
    }

    // ---------------------------------------------------------------- खाली समय
    @Test fun idle_walks_turns_sits_lies_waves_winks_peeks() {
        val seen = HashSet<BuddyBrain.Act>()
        var blinked = false; var turned = false
        for (seed in 1L..6L) {
            val b = brain(seed)
            run(b, 140f) {
                seen += it.act
                if (it.weight("Blink") > 0.9f) blinked = true
                if (kotlin.math.abs(it.yaw) > 30f) turned = true
                assertTrue(it.x in 0f..1f)
                it.weights().values.forEach { v -> assertTrue(v in 0f..1f) }
                it.props().values.forEach { v -> assertTrue(v in 0f..1f) }
            }
        }
        for (a in listOf(BuddyBrain.Act.WALK, BuddyBrain.Act.SIT, BuddyBrain.Act.LIE, BuddyBrain.Act.WAVE,
                BuddyBrain.Act.WINK, BuddyBrain.Act.VICTORY, BuddyBrain.Act.PEEK)) assertTrue(a.name, a in seen)
        assertTrue("पलक", blinked); assertTrue("मुड़ना", turned)
    }

    @Test fun quiet_long_time_yawns_then_sleeps_with_zzz() {
        val b = brain()
        var yawned = false
        run(b, BuddyBrain.SLEEP_AFTER_DAY_S + 30f) { if (it.act == BuddyBrain.Act.YAWN) yawned = true }
        assertTrue(yawned)
        assertEquals(BuddyBrain.Act.SLEEP, b.act)
        assertEquals("Sleep", b.clip)
        assertTrue(b.prop("prop_zzz") > 0.9f)
        assertTrue(b.weight("Blink") > 0.9f)
        assertTrue(b.calm)                                   // सोते समय कम fps = बैटरी
    }

    @Test fun night_sleeps_sooner_and_morning_stretch() {
        val b = brain()
        run(b, BuddyBrain.SLEEP_AFTER_NIGHT_S + 25f, hour = 23)
        assertEquals(BuddyBrain.Act.SLEEP, b.act)
        val d = brain()
        run(d, BuddyBrain.SLEEP_AFTER_NIGHT_S + 25f, hour = 13)
        assertFalse(d.act == BuddyBrain.Act.SLEEP)          // दिन में इतनी जल्दी नहीं
        // रात भर सोया - रात में नहीं उठता, सुबह अंगड़ाई
        run(b, 400f, hour = 2)
        assertEquals(BuddyBrain.Act.SLEEP, b.act)
        var stretched = false
        run(b, 3f, hour = 7) { if (it.act == BuddyBrain.Act.STRETCH) stretched = true }
        assertTrue(stretched)
        assertTrue(BuddyBrain.night(23) && BuddyBrain.night(3) && !BuddyBrain.night(12))
    }

    // ---------------------------------------------------------------- छूना
    @Test fun tap_laughs_with_giggle_then_sulks_then_furious() {
        val b = brain()
        run(b, 1f)
        b.tap(); run(b, 0.1f)
        assertEquals(BuddyBrain.Act.LAUGH, b.act); assertEquals("Laugh", b.clip)
        assertTrue(b.takeGiggle()); assertFalse(b.takeGiggle())
        b.tap(); b.tap(); run(b, 0.3f)
        assertEquals(BuddyBrain.Act.ANGRY, b.act); assertEquals("Angry", b.clip)
        assertTrue(b.prop("prop_anger") > 0.5f); assertTrue(b.weight("BrowAngry") > 0.5f)
        b.tap(); b.tap(); run(b, 0.3f)
        assertEquals(BuddyBrain.Act.FURIOUS, b.act)
        run(b, 8f)
        assertFalse(b.act == BuddyBrain.Act.FURIOUS)      // ग़ुस्सा कुछ देर में उतर जाए
    }

    @Test fun petting_hearts_in_eyes_and_tap_while_sleeping_startles() {
        val b = brain()
        run(b, 1f); b.pet(); run(b, 0.6f)
        assertEquals(BuddyBrain.Act.LOVE, b.act); assertTrue(b.prop("prop_hearteyes") > 0.9f)
        val s = brain()
        run(s, BuddyBrain.SLEEP_AFTER_DAY_S + 30f)
        assertEquals(BuddyBrain.Act.SLEEP, s.act)
        s.tap(); run(s, 0.4f)
        assertEquals(BuddyBrain.Act.STARTLE, s.act); assertTrue(s.prop("prop_excl") > 0.5f)
        assertFalse(s.takeGiggle())
    }

    @Test fun drag_holds_and_release_returns() {
        val b = brain(); run(b, 1f)
        b.hold(true); run(b, 2f); assertEquals(BuddyBrain.Act.HELD, b.act)
        b.hold(false); run(b, 0.1f); assertEquals(BuddyBrain.Act.STAND, b.act)
        b.placeAt(1.7f); assertEquals(1f, b.x, 0f)
    }

    // ---------------------------------------------------------------- बात
    @Test fun listen_think_talk_and_mouth_follows_voice() {
        val b = brain()
        run(b, 20f)
        run(b, 1.5f, BuddyBrain.CALL_LISTEN)
        assertEquals(BuddyBrain.Act.LISTEN, b.act); assertEquals("Listen", b.clip)
        assertEquals(0f, b.yaw, 2f)                                  // रुककर सामने देखे
        run(b, 1.5f, BuddyBrain.CALL_THINK)
        assertEquals("Think", b.clip); assertTrue(b.prop("prop_q") > 0.9f)
        run(b, 1f, BuddyBrain.CALL_SPEAK, 0f)
        assertEquals("Talk", b.clip)
        val shut = b.weight("MouthWide")
        run(b, 0.5f, BuddyBrain.CALL_SPEAK, 1f)
        assertTrue(b.weight("MouthWide") > shut + 0.5f); assertTrue(b.weight("MouthOpen") > 0.5f)
    }

    @Test fun emotions_and_star_after_good_work() {
        assertEquals(BuddyBrain.Emotion.SAD, BuddyBrain.emotionOf("माफ़ कीजिए, यह नहीं हो पाया"))
        assertEquals(BuddyBrain.Emotion.HAPPY, BuddyBrain.emotionOf("बधाई हो!"))
        assertEquals(BuddyBrain.Emotion.SURPRISE, BuddyBrain.emotionOf("वाह, सच में?"))
        assertEquals(BuddyBrain.Emotion.ANGRY, BuddyBrain.emotionOf("मुझे गुस्सा आ रहा है"))
        assertEquals(BuddyBrain.Emotion.NONE, BuddyBrain.emotionOf("कल मौसम साफ़ रहेगा"))
        assertEquals(BuddyBrain.Emotion.NONE, BuddyBrain.emotionOf(null))
        val b = brain()
        b.setEmotion(BuddyBrain.Emotion.SAD); run(b, 1f, BuddyBrain.CALL_SPEAK, 0.3f)
        assertEquals("Sad", b.clip); assertTrue(b.prop("prop_tears") > 0.9f)
        val h = brain()
        h.setEmotion(BuddyBrain.Emotion.HAPPY); run(h, 1f, BuddyBrain.CALL_SPEAK, 0.3f)
        assertEquals("Happy", h.clip)
        run(h, 0.6f, BuddyBrain.CALL_NONE)
        assertEquals(BuddyBrain.Act.STAR, h.act); assertTrue(h.prop("prop_star") > 0.9f)
        val s = brain(); s.star(); run(s, 0.6f); assertEquals("StarHold", s.clip)
    }

    @Test fun pose_changes_cross_fade_without_jump() {
        val b = brain()
        var last = b.fade
        var maxStep = 0f
        b.tap()
        run(b, 6f) {
            if (it.fade >= last) maxStep = maxOf(maxStep, it.fade - last)
            last = it.fade
        }
        assertTrue("fade एक frame में नहीं कूदता", maxStep < 0.2f)
        // morph भी धीरे-धीरे (एक frame में आधे से कम)
        val m = brain(); run(m, 1f)
        val before = m.weight("EyesAngry")
        m.tap(); m.tap(); m.tap(); m.step(1f / 30f, BuddyBrain.CALL_NONE, 0f, 13)
        assertTrue(m.weight("EyesAngry") - before < 0.5f)
    }

    // ---------------------------------------------------------------- GLB फ़ाइल
    @Test fun clips_morphs_props_match_glb_and_pinned() {
        val glb = File(root("mascot"), "dk_chandu.glb")
        assertEquals(MascotFiles.CHANDU.bytes, glb.length())
        val md = MessageDigest.getInstance("SHA-256")
        glb.inputStream().use { i -> val buf = ByteArray(1 shl 16); while (true) { val n = i.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        assertEquals(MascotFiles.CHANDU.sha256, md.digest().joinToString("") { "%02x".format(it) })
        // JSON chunk
        val bytes = glb.readBytes()
        val len = (bytes[12].toInt() and 255) or ((bytes[13].toInt() and 255) shl 8) or ((bytes[14].toInt() and 255) shl 16) or ((bytes[15].toInt() and 255) shl 24)
        val json = String(bytes, 20, len, Charsets.UTF_8)
        for (n in BuddyBrain.CLIPS + BuddyBrain.MORPHS + BuddyBrain.PROPS) assertTrue(n, json.contains("\"$n\""))
        for (a in BuddyBrain.Act.values()) for (e in BuddyBrain.Emotion.values()) for (s in listOf(-1, 1))
            assertTrue(BuddyBrain.clipOf(a, e, s) in BuddyBrain.CLIPS)
        assertEquals(emptyList<String>(), ModelCatalog.problems(ModelCatalog.ALL + MascotFiles.ASSETS + MascotFiles.CHANDU))
        assertTrue(MascotFiles.CHANDU !in MascotFiles.ASSETS)               // पुराना 2 MB वाला नियम अलग
        assertTrue(MascotFiles.CHANDU.urls.any { Regex("/[0-9a-f]{40}/mascot/dk_chandu.glb$").containsMatchIn(it) })
        assertTrue(MascotFiles.CHANDU_ASSETS.containsAll(listOf(MascotFiles.FILAMENT, MascotFiles.GLTFIO)))
    }

    @Test fun glb_not_inside_apk_and_giggle_small() {
        val main = root("app/src/main")
        assertTrue(main.walkTopDown().none { it.name.endsWith(".glb") })
        val w = File(main, "res/raw/dk_giggle.wav")
        assertTrue(w.isFile && w.length() in 4_000L..80_000L)
        assertEquals("RIFF", String(w.readBytes(), 0, 4, Charsets.US_ASCII))
    }

    // ---------------------------------------------------------------- तैरता पात्र
    @Test fun float_char_choice_touch_and_visibility() {
        assertEquals(FloatChar.ORB, FloatChar.clean(null))
        assertEquals(FloatChar.ORB, FloatChar.clean("xyz"))
        assertEquals(FloatChar.CHANDU, FloatChar.clean(FloatChar.CHANDU))
        assertEquals(FloatChar.MIN_DP, FloatChar.clampDp(10)); assertEquals(FloatChar.MAX_DP, FloatChar.clampDp(999))
        assertTrue(FloatChar.onBody(0.5f, 0.55f))
        assertFalse(FloatChar.onBody(0.03f, 0.05f))                     // कोना = नीचे के ऐप तक
        assertFalse(FloatChar.onBody(0.97f, 0.97f))
        assertTrue(FloatChar.wanted(true, true, true, false, false, true, false))
        assertFalse(FloatChar.wanted(false, true, true, false, false, true, false))   // बंद = हटे
        assertFalse(FloatChar.wanted(true, true, false, false, false, true, false))   // स्क्रीन बंद
        assertFalse(FloatChar.wanted(true, false, true, false, false, true, false))   // फ़ाइल नहीं
        assertTrue(FloatChar.wanted(true, true, true, false, false, false, true))     // बात हो तो कहीं भी
        assertTrue(FloatChar.isPetting(4, 20f, 400)); assertFalse(FloatChar.isPetting(1, 20f, 400))
        assertFalse(FloatChar.isPetting(4, 300f, 400))
    }

    // ---------------------------------------------------------------- चेहरे का रंग (मालिक: "तस्वीर जैसा क्रीम")
    @Test fun face_shows_true_cream_not_washed_white() {
        // सामने की सतह पर मूल रंग ×1 (पहले ~1.46 + ACES = सफ़ेद-सा)
        assertEquals(1.0, BuddyLight.frontGain(), 0.05)
        val v = listOf(File("src/main/java/com/dk/assistant/mascot/BuddyView.kt"), File("app/src/main/java/com/dk/assistant/mascot/BuddyView.kt"))
            .first { it.exists() }.readText()
        assertTrue(v.contains("ToneMapper.Linear()"))
        assertTrue(v.contains("destroyColorGrading"))
        assertFalse(v.contains("intensity(85_000f)"))
        // GLB में चेहरे का रंग = तस्वीर का क्रीम (sRGB ~252,226,196)
        val b = File(root("mascot"), "dk_chandu.glb").readBytes()
        val len = (b[12].toInt() and 255) or ((b[13].toInt() and 255) shl 8) or ((b[14].toInt() and 255) shl 16) or ((b[15].toInt() and 255) shl 24)
        val json = org.json.JSONObject(String(b, 20, len, Charsets.UTF_8))
        val bin = 20 + len + 8
        val meshes = json.getJSONArray("meshes")
        val face = (0 until meshes.length()).map { meshes.getJSONObject(it) }.first { it.getString("name") == "DK_Face" }
        val acc = json.getJSONArray("accessors").getJSONObject(face.getJSONArray("primitives").getJSONObject(0).getJSONObject("attributes").getInt("COLOR_0"))
        val view = json.getJSONArray("bufferViews").getJSONObject(acc.getInt("bufferView"))
        assertEquals(5126, acc.getInt("componentType"))
        val n = if (acc.getString("type") == "VEC4") 4 else 3
        val bb = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val off = bin + view.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
        val mx = FloatArray(3)
        for (i in 0 until acc.getInt("count")) for (k in 0 until 3) mx[k] = maxOf(mx[k], bb.getFloat(off + (i * n + k) * 4))
        fun srgb(x: Float) = 255.0 * (if (x <= 0.0031308f) x * 12.92 else 1.055 * Math.pow(x.toDouble(), 1 / 2.4) - 0.055)
        assertEquals(252.0, srgb(mx[0]), 4.0); assertEquals(226.0, srgb(mx[1]), 4.0); assertEquals(196.0, srgb(mx[2]), 6.0)
    }
}
