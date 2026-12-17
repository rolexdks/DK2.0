package com.dk.assistant

import com.dk.assistant.awareness.AmbientSound
import com.dk.assistant.awareness.CheckIn
import com.dk.assistant.biz.BizRules
import com.dk.assistant.biz.XlsxRead
import com.dk.assistant.onboard.CalibrationPlus
import com.dk.assistant.plus.FeatureFlags
import com.dk.assistant.remote.TgRules
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream
import kotlin.math.PI
import kotlin.math.sin

/** 17 दिसंबर 2026: मालिक का MASTER PROMPT (6 मॉड्यूल) - हर नए pure हिस्से की जाँच */
class MasterModulesDec17Test {
    private fun src(p: String) = listOf(File("src/main/$p"), File("app/src/main/$p")).first { it.exists() }.readText()

    // ---------- Module 1 ----------
    @Test fun venomKeepsLengthAndClips() {
        VenomFx.reset()
        val pcm = ByteArray(4800) { if (it % 2 == 0) 0x10 else 0x20 }
        val out = VenomFx.process(pcm)
        assertEquals(pcm.size, out.size)
        assertTrue(VenomFx.softClip(1e6f) <= 32767f && VenomFx.softClip(-1e6f) >= -32768f)
        assertEquals(100f, VenomFx.softClip(100f), 0.001f)
        assertTrue(VenomFx.PITCH < 1f)
        VenomFx.reset()
    }

    @Test fun personaVoiceCleanFallsBack() {
        for (p in PersonaType.values()) assertTrue(PersonaVoices.defaultOf(p) in PersonaVoices.all)
        assertEquals("Kore", PersonaVoices.clean("NoSuchVoice", "Kore"))
        assertEquals(5, PersonaType.values().size)
        assertTrue(PersonaVoices.sample(PersonaType.VENOM).isNotBlank())
    }

    @Test fun ultronRefusesOutsideAbuse() {
        assertTrue(UltronGuard.outsideAbuseAsk("Rahul ko call karke gaali do"))
        assertTrue(UltronGuard.outsideAbuseAsk("राहुल को कॉल करके गाली दो"))
        assertFalse(UltronGuard.outsideAbuseAsk("Rahul ko call karo"))
        assertFalse(UltronGuard.outsideAbuseAsk("mujhe gaali de ke motivate kar"))
        assertTrue(UltronGuard.refusal(PersonaType.ULTRON).contains("रूल्स हैं भाई"))
        assertNotNull(UltronGuard.intercept("phone_task", JSONObject().put("request", "call Rahul"), "Rahul ko call karke gaali do", PersonaType.ULTRON))
        assertNull(UltronGuard.intercept("phone_task", JSONObject().put("request", "call Rahul"), "Rahul ko call karo", PersonaType.ULTRON))
        assertNull(UltronGuard.intercept("open_app", JSONObject(), "gaali do call", PersonaType.ULTRON))
    }

    // ---------- Module 2 ----------
    @Test fun calibrationMath() {
        assertEquals(-90.0, CalibrationPlus.dbfs(0.0), 0.0)
        assertTrue(CalibrationPlus.roomDb(32768.0) >= 90)
        assertEquals(1.0, CalibrationPlus.echoFactor(3), 0.0)
        assertEquals(1.5, CalibrationPlus.echoFactor(40), 0.0)
        val mid = CalibrationPlus.echoFactor(13)
        assertTrue(mid > 1.0 && mid < 1.5)
        assertTrue(CalibrationPlus.wakeTrained(listOf(true, false, true)))
        assertFalse(CalibrationPlus.wakeTrained(listOf(true, false, false)))
        assertEquals("Dhiraj", CalibrationPlus.cleanName("  "))
        assertEquals("Dhiraj Kumar", CalibrationPlus.cleanName(" Dhiraj   Kumar "))
        val t = CalibrationPlus.tone(16000, 100)
        assertEquals(1600, t.size)
        assertTrue(CalibrationPlus.wakeSampleOk(3000.0, 300.0))
    }

    // ---------- Module 3 ----------
    @Test fun excelHas100StyledRowsAndRoundTrips() {
        val rows = ExcelMaker.customers(100, 1L)
        assertEquals(101, rows.size)
        val bytes = ExcelMaker.xlsx("Customers", rows)
        val names = ArrayList<String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { z -> while (true) { val e = z.nextEntry ?: break; names += e.name } }
        assertTrue(names.containsAll(listOf("[Content_Types].xml", "xl/workbook.xml", "xl/styles.xml", "xl/worksheets/sheet1.xml")))
        assertTrue(ExcelMaker.styles().contains(ExcelMaker.HEADER_ARGB))
        val back = XlsxRead.rows(ByteArrayInputStream(bytes))
        assertEquals(101, back.size)
        assertEquals(rows[0], back[0])
        assertEquals(rows[5][2], back[5][2])   // 10 अंकों का मोबाइल text ही रहे
        assertFalse(ExcelMaker.isNumber("9876543210"))
        assertTrue(ExcelMaker.isNumber("450"))
        assertEquals("FFC00000", ExcelMaker.color("red"))
        assertEquals("FF123ABC", ExcelMaker.color("#123abc"))
        assertTrue(ExcelMaker.isCustomerKind("customers"))
    }

    @Test fun newFlagsOffByDefaultAndReady() {
        for (k in listOf(FeatureFlags.MAKE_EXCEL, FeatureFlags.SAVE_CONTACT, FeatureFlags.TELEGRAM, FeatureFlags.ROOM_SENSE)) {
            assertTrue(k, FeatureFlags.ready(k))
            assertFalse(k, FeatureFlags.defaultOf(k))
        }
    }

    // ---------- Module 4 ----------
    @Test fun agentSpeakAndDashboard() {
        assertNull(AgentSpeak.spoken("✅"))
        assertEquals("फ़ाइल बनी", AgentSpeak.spoken("✅ **फ़ाइल बनी**"))
        assertTrue(AgentSpeak.spoken("x".repeat(30) + " " + "y".repeat(100))!!.length <= 90)
        assertEquals(50, DashboardRules.pct(1, 2))
        assertEquals(0, DashboardRules.pct(1, 0))
        assertNull(DashboardRules.cpuPct(10, 0, 4, true))
        assertEquals(25, DashboardRules.cpuPct(1000, 1000, 4, true))
        assertEquals("2 KB", DashboardRules.size(2048))
        assertTrue(DashboardRules.bar(50, 10).startsWith("█████░"))
        assertEquals(7, DashboardRules.desks(emptyList()).size)
    }

    @Test fun brainMath() {
        val pts = BrainMath.sphere(50)
        assertEquals(50, pts.size)
        for (p in pts) assertEquals(1.0, kotlin.math.sqrt(p.x * p.x + p.y * p.y + p.z * p.z), 1e-6)
        val r = BrainMath.rotate(BrainMath.P3(1.0, 0.0, 0.0), PI / 2, 0.0)
        assertEquals(0.0, r.x, 1e-9)
        assertEquals("परिवार", BrainMath.topicOf("मेरी मम्मी का नाम सीता है"))
        assertEquals("बाकी", BrainMath.topicOf("xyz"))
        val p2 = listOf(BrainMath.project(BrainMath.P3(0.0, 0.0, 0.5), 100f, 100f, 50f, 1f), BrainMath.project(BrainMath.P3(0.0, 0.0, -0.5), 100f, 100f, 50f, 1f))
        assertEquals(0, BrainMath.hit(p2, 100f, 100f, 10f))
        assertNull(BrainMath.hit(p2, 500f, 500f, 10f))
    }

    // ---------- Module 5 ----------
    @Test fun bizRules() {
        val bal = BizRules.udhaarBalance(listOf(BizRules.Payment("Ramesh", 500, true), BizRules.Payment("ramesh ", 200, false), BizRules.Payment("Suresh", 100, false)))
        assertEquals(listOf("Ramesh" to 300L), bal)
        assertEquals("919876543210", BizRules.waNumber("98765 43210"))
        assertEquals("919876543210", BizRules.waNumber("09876543210"))
        assertNull(BizRules.cleanPhone("abc"))
        val q = BizRules.queueFrom(listOf(listOf("Name", "Mobile"), listOf("A", "9876543210"), listOf("B", "98765-43210"), listOf("C", "x")))
        assertEquals(1, q.size); assertEquals("A", q[0].name)
        assertEquals("₹1,23,45,678", BizRules.rupees(12345678))
        assertNull(BizRules.atTime(0, "25:00"))
        val now = System.currentTimeMillis()
        val at = BizRules.atTime(now, "10:30")!!
        assertTrue(at > now && at - now <= 24 * 3_600_000L)
    }

    @Test fun telegramRules() {
        assertEquals(TgRules.Auth.PAIR, TgRules.authorize("", "55", "/start 123456", "123456"))
        assertEquals(TgRules.Auth.ASK_PAIR, TgRules.authorize("", "55", "/start 999999", "123456"))
        assertEquals(TgRules.Auth.OWNER, TgRules.authorize("55", "55", "hi", "123456"))
        assertEquals(TgRules.Auth.IGNORE, TgRules.authorize("55", "66", "/start 123456", "123456"))
        assertEquals(TgRules.Cmd("get", "2"), TgRules.parse("/get@dkbot 2"))
        assertEquals(TgRules.Cmd("do", "excel banao"), TgRules.parse("excel banao"))
        assertTrue(TgRules.validToken("123456789:" + "A".repeat(35)))
        assertFalse(TgRules.validToken("hello"))
    }

    // ---------- Module 6 ----------
    private fun sine(hz: Double, amp: Double, secs: Double = 3.0) = ShortArray((16000 * secs).toInt()) { (amp * sin(2 * PI * hz * it / 16000)).toInt().toShort() }

    @Test fun ambientClassifier() {
        assertEquals(AmbientSound.Kind.SILENT, AmbientSound.classify(ShortArray(48000)).kind)
        assertEquals(AmbientSound.Kind.FAN, AmbientSound.classify(sine(200.0, 1500.0)).kind)
        assertEquals(AmbientSound.Kind.NOISY, AmbientSound.classify(sine(1000.0, 30000.0)).kind)
        // टाइपिंग: शांत में छोटे तेज़ क्लिक (ऊँची आवाज़), सेकंड में ~6
        val typing = ShortArray(48000)
        val rnd = java.util.Random(3)
        for (k in 0 until 18) { val at = k * 2650 + 400; for (i in 0 until 300) typing[at + i] = ((rnd.nextGaussian() * 6000).toInt().coerceIn(-32000, 32000)).toShort() }
        assertEquals(AmbientSound.Kind.TYPING, AmbientSound.classify(typing).kind)
        assertEquals(AmbientSound.Kind.SILENT, AmbientSound.classify(ShortArray(100)).kind)
        assertTrue(AmbientSound.line(AmbientSound.classify(sine(200.0, 1500.0))).contains("fan"))
    }

    @Test fun checkInDecide() {
        val h = 3_600_000L
        assertEquals(CheckIn.Act.NONE, CheckIn.decide(10 * h, 0, 2, 0, 0))
        assertEquals(CheckIn.Act.NONE, CheckIn.decide(10 * h, 9 * h, 2, 0, 0))
        assertEquals(CheckIn.Act.NONE, CheckIn.decide(10 * h, 1 * h, 0, 0, 0))
        assertEquals(CheckIn.Act.ASK, CheckIn.decide(10 * h, 7 * h, 2, 0, 0))
        assertEquals(CheckIn.Act.NONE, CheckIn.decide(10 * h, 7 * h, 2, 10 * h - 60_000, 0))
        assertEquals(CheckIn.Act.ALERT, CheckIn.decide(10 * h, 7 * h, 2, 10 * h - CheckIn.ALERT_AFTER_MS, 0))
        assertEquals(CheckIn.Act.NONE, CheckIn.decide(10 * h, 7 * h, 2, 9 * h, 9 * h + 1))
        assertEquals(listOf(0, 1, 2, 8), CheckIn.CHOICES)
        assertTrue(CheckIn.idleText(8, "Dhiraj").contains("Dhiraj"))
    }

    // ---------- Verify: Setting नाम + मालिक का नाम ----------
    @Test fun settingLabelAndOwnerIntact() {
        assertTrue(src("java/com/dk/assistant/SettingsActivity.kt").contains("title.text = \"Setting\""))
        assertFalse(src("java/com/dk/assistant/SettingsActivity.kt").contains("\"CONTROL CENTER\""))
        assertTrue(src("res/layout/activity_settings.xml").contains("android:text=\"Setting\""))
        val all = File(listOf("src/main", "app/src/main").first { File(it).exists() }).walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            .joinToString("\n") { it.readText() }
        assertTrue(all.contains("Dhiraj Kumar Singh"))
        assertFalse(Regex("\\bMaya\\b").containsMatchIn(all))
    }
}
