package com.dk.assistant

import com.dk.assistant.rakshak.ProtectorRules
import com.dk.assistant.rakshak.ProtectorRules.Cmd
import com.dk.assistant.rakshak.RakshakRules
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 18 दिसंबर 2026 (मालिक): DK प्रोटेक्टर - Find My DK: "HELP DK <पिन>", भरोसेमंद नंबर, ग़लत पिन पर चुप, STOP, विनम्र अपील */
class ProtectorFindMyDkDec18Test {
    private fun src(p: String) = listOf(File("src/main/java/com/dk/assistant/$p"), File("app/src/main/java/com/dk/assistant/$p")).first { it.exists() }.readText()
    private fun manifest() = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.exists() }.readText()

    @Test fun parse_helpAndStopCodes() {
        assertEquals(Cmd.Help("1234"), ProtectorRules.parse("HELP DK 1234"))
        assertEquals(Cmd.Help("1234"), ProtectorRules.parse("help dk1234"))
        assertEquals(Cmd.Help("123456"), ProtectorRules.parse("  Help-DK  123456 ! "))
        assertEquals(Cmd.Stop("1234"), ProtectorRules.parse("STOP DK 1234"))
        assertEquals(Cmd.Help("4321"), ProtectorRules.parse("BACHAO 4321", "bachao", "ruko"))
        assertEquals(Cmd.Stop("4321"), ProtectorRules.parse("ruko 4321", "bachao", "ruko"))
        // पिन नहीं / आम बात / पुराना "HELP" = कुछ नहीं
        assertEquals(Cmd.None, ProtectorRules.parse("HELP DK"))
        assertEquals(Cmd.None, ProtectorRules.parse("HELP"))
        assertEquals(Cmd.None, ProtectorRules.parse("help dk app kaise chalaun"))
        assertEquals(Cmd.None, ProtectorRules.parse("HELP DK 12"))
        assertEquals(Cmd.None, ProtectorRules.parse("bhai mujhe help dk 1234 wala feature samjha do please yaar"))
        assertEquals(Cmd.None, ProtectorRules.parse(""))
        assertTrue(ProtectorRules.pinOk("1234") && ProtectorRules.pinOk("123456"))
        assertFalse(ProtectorRules.pinOk("123") || ProtectorRules.pinOk("1234567") || ProtectorRules.pinOk("12a4"))
        assertTrue(ProtectorRules.phraseOk("HELP DK") && !ProtectorRules.phraseOk("DK1") && !ProtectorRules.phraseOk("x"))
        assertEquals("HELP DK", ProtectorRules.phrase("", ProtectorRules.DEFAULT_TRIGGER))
        assertEquals("BACHAO DK", ProtectorRules.phrase(" bachao   dk ", ProtectorRules.DEFAULT_TRIGGER))
        assertEquals("HELP DK <पिन>", ProtectorRules.example("HELP DK"))
    }

    @Test fun wrongPin_fiveTimes_blocksOneHour() {
        var s = ProtectorRules.Strikes()
        var t = 1_000_000L
        repeat(ProtectorRules.MAX_WRONG - 1) { val (n, b) = ProtectorRules.wrong(s, t); assertFalse(b); s = n; t += 10_000 }
        val (n5, blockedNow) = ProtectorRules.wrong(s, t)
        assertTrue(blockedNow)                                         // मालिक को एक बार ख़बर
        assertTrue(ProtectorRules.blocked(n5, t + 59 * 60_000L))
        assertFalse(ProtectorRules.blocked(n5, t + ProtectorRules.BLOCK_MS + 1))
        assertFalse(ProtectorRules.wrong(n5, t + 1).second)            // रुके रहने तक दोबारा ख़बर नहीं
        // एक घंटे बाद की ग़लती = गिनती फिर 1 से
        val (fresh, _) = ProtectorRules.wrong(ProtectorRules.Strikes(4, 0L, 0L), ProtectorRules.WRONG_WINDOW_MS + 5)
        assertEquals(1, fresh.count)
        val note = ProtectorRules.blockedNote("+919876543210")
        assertTrue(note.contains("xxxxxx3210") && !note.contains("98765"))
    }

    @Test fun trusted_reply_age() {
        assertEquals(listOf("+919876543210", "9123456789"), ProtectorRules.parseTrusted("+91 98765 43210, 9876543210; 9123456789, 12345"))
        assertEquals(ProtectorRules.MAX_TRUSTED, ProtectorRules.parseTrusted((0..9).joinToString(",") { "98765432${10 + it}" }).size)
        assertEquals("अभी की", ProtectorRules.age(20_000))
        assertEquals("5 मिनट पुरानी", ProtectorRules.age(5 * 60_000L))
        assertEquals("3 घंटे पुरानी", ProtectorRules.age(3 * 3_600_000L))
        val link = RakshakRules.mapsLink(20.7, 77.0)
        val m = ProtectorRules.reply(ProtectorRules.DEFAULT_TEMPLATE, "Dhiraj", listOf("9876543210"), link, ProtectorRules.where(120_000, true, 8f), 54)
        assertTrue(m.startsWith("यह फ़ोन Dhiraj का है। कृपया इसे लौटा दीजिए। संपर्क: 9876543210। फ़ोन की लोकेशन: https://maps.google.com/?q=20.700000,77.000000"))
        assertTrue(m.contains("2 मिनट पुरानी") && m.contains("GPS") && m.contains("±8 m") && m.contains("बैटरी 54%"))
        // मालिक का संदेश जिसमें [लोकेशन] नहीं = फिर भी link जुड़े; लोकेशन न मिली = साफ़ बताओ
        assertTrue(ProtectorRules.reply("Mera phone lauta do please, call [नंबर]", "", listOf("9876543210"), link, "").contains(link))
        assertTrue(ProtectorRules.reply(ProtectorRules.DEFAULT_TEMPLATE, "", emptyList(), null, "").contains("लोकेशन नहीं मिली"))
    }

    @Test fun speech_politeDigitByDigit_noThreat() {
        assertEquals("नौ, आठ, सात, छह, पाँच, चार, तीन, दो, एक, शून्य", ProtectorRules.digits("+91 98765 43210"))
        val s = ProtectorRules.say(listOf("9876543210"))
        assertTrue(s.startsWith("यह फ़ोन आपका नहीं है। जिसका फ़ोन है उसे लौटा दीजिए। कृपया नौ, आठ"))
        assertTrue(s.endsWith("पर कॉल कीजिए और यह फ़ोन लौटा दीजिए, धन्यवाद।"))
        for (x in listOf(s, ProtectorRules.say(emptyList()), ProtectorRules.screen("Dhiraj", listOf("9876543210")), RakshakRules.say("Dk")))
            ProtectorRules.NEVER_SAY.forEach { bad -> assertFalse("$bad in $x", x.contains(bad, ignoreCase = true)) }
        assertTrue(ProtectorRules.screen("Dhiraj", listOf("9876543210")).contains("9876543210 पर कॉल"))
    }

    @Test fun channels_smsWhatsappMessenger() {
        assertEquals(ProtectorRules.Via.WHATSAPP, ProtectorRules.via("com.whatsapp"))
        assertEquals(ProtectorRules.Via.MESSENGER, ProtectorRules.via("org.telegram.messenger"))
        assertEquals(ProtectorRules.Via.MESSENGER, ProtectorRules.via("com.facebook.orca"))
        assertTrue(ProtectorRules.isSmsApp("com.google.android.apps.messaging") && !ProtectorRules.isChat("com.google.android.apps.messaging"))
        assertEquals("im:Ramesh", ProtectorRules.imId("", " Ramesh "))
        assertTrue(ProtectorRules.notifOnly("im:Ramesh") && ProtectorRules.notifOnly("wa:Ramesh") && !ProtectorRules.notifOnly("9876543210"))
        assertTrue(ProtectorRules.missing(true, true, true, true, true).isEmpty())
        assertEquals(5, ProtectorRules.missing(false, false, false, false, false).size)
        assertEquals(6, ProtectorRules.advice(false, false, false, false, false, false).size)
    }

    @Test fun wired_android() {
        val r = src("rakshak/Rakshak.kt")
        // कोड जाँच - ग़लत पिन = कोई जवाब नहीं; 5 बार = अनदेखा + मालिक को ख़बर; STOP से बंद
        assertTrue(r.contains("ProtectorRules.parse(body, trigger(app), stopWord(app))") && r.contains("ProtectorRules.parse(text, trigger(app), stopWord(app))"))
        assertTrue(r.contains("return                          // कोई जवाब नहीं"))
        assertTrue(r.contains("if (nowBlocked) tellOwner(app, ProtectorRules.blockedNote(from))"))
        assertTrue(r.contains("is ProtectorRules.Cmd.Stop") && r.contains("stopNow(app)"))
        // भरोसेमंद नंबर भी, GPS 15 सेकंड फिर आख़िरी ज्ञात, संदेश, विनम्र आवाज़
        assertTrue(r.contains("trusted(app).forEach") && r.contains("Guard.preciseFix(c, ProtectorRules.GPS_WAIT_MS)") && r.contains("getLastKnownLocation"))
        assertTrue(r.contains("ProtectorRules.reply(template(c)") && r.contains("ProtectorRules.say(trusted(c))"))
        assertTrue(r.contains("AppLockRules.seal") && r.contains("USAGE_ALARM") && r.contains("INTERRUPTION_FILTER_ALL") && r.contains("STREAM_ALARM, maxVol"))
        assertTrue(r.contains("RakshakService.start(app)") && r.contains("RakshakService.refresh("))
        // पिन लॉग में नहीं
        assertFalse(r.contains("note(app, \"HELP आया: \$body") || r.contains("\$pin\""))
        val n = src("DKNotifListener.kt")
        assertTrue(n.contains("rakshak.Rakshak.onWhatsApp(") && n.contains("cancelNotification(sbn.key)") && n.contains("codeKey == sbn.key"))
        // कोड वाला notification - ऑटो-रिप्लाई / याद रखने से पहले
        assertTrue(n.indexOf("rakshak.Rakshak.onWhatsApp(") < n.indexOf("NotifStore.add(NotifStore.Item(sbn.key"))
        assertTrue(n.indexOf("rakshak.Rakshak.onWhatsApp(") < n.indexOf("autoreply.AutoReply.onPosted("))
        val s = src("rakshak/RakshakService.kt")
        assertTrue(s.contains("START_STICKY") && s.contains("setFullScreenIntent(full, true)") && s.contains("FOREGROUND_SERVICE_TYPE_DATA_SYNC"))
        val b = src("rakshak/RakshakBoot.kt")
        assertTrue(b.contains("RakshakService.start(") && b.contains("ACTION_MY_PACKAGE_REPLACED"))
        val a = src("rakshak/RakshakActivity.kt")
        assertTrue(a.contains("ProtectorRules.screen(owner, trusted)") && a.contains("Intent.ACTION_CALL") && a.contains("Rakshak.inCall(c)) return"))
        val m = manifest()
        assertFalse(m.contains("SYSTEM_ALERT_WINDOW"))
        assertTrue(m.contains(".rakshak.RakshakService") && m.contains("android.permission.USE_FULL_SCREEN_INTENT") && m.contains("android.intent.action.MY_PACKAGE_REPLACED"))
        val st = src("SettingsRakshak.kt")
        assertTrue(st.contains("Rakshak.setTrusted(") && st.contains("Rakshak.setPhrases(") && st.contains("Rakshak.setTemplate(") && st.contains("ProtectorRules.pinOk(a)"))
        assertTrue(st.contains("सब इजाज़तें एक बार में") && st.contains("Setup.requestBatteryExempt(this)") && st.contains("MANAGE_APP_USE_FULL_SCREEN_INTENT"))
        assertTrue(src("voice/HeyDk.kt").contains("ProtectorRules.say(com.dk.assistant.rakshak.Rakshak.trusted(c))"))
    }
}
