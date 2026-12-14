package com.dk.assistant.plus.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 14 दिसंबर 2026 (मालिक: "पहली बार इंस्टॉल / अपडेट पर, सब सेटअप के बाद DK का TTS और सुनने वाला मॉडल अपने-आप
 * डाउनलोड, और डाउनलोड होते समय नोटिफ़िकेशन में दिखे").
 */
class AutoVoiceModelsDec14Test {
    private val tts = com.dk.assistant.voice.st3.St3Config.FAST_SET + com.dk.assistant.voice.st3.St3Config.voice(null).asset
    private val all = tts + ModelCatalog.STT_SHERPA

    @Test fun waitsForSetup() {
        assertEquals(AutoVoiceModels.Plan.Wait, AutoVoiceModels.plan(onboarded = false, done = false, all = all) { false })
    }

    @Test fun freshPhoneFetchesVoiceAndListening() {
        val p = AutoVoiceModels.plan(true, false, all) { false } as AutoVoiceModels.Plan.Fetch
        assertTrue("सुनने वाला मॉडल", p.ids.containsAll(ModelCatalog.STT_SHERPA.map { it.id }))
        assertTrue("ऑफ़लाइन आवाज़ (Supertonic 3)", p.ids.containsAll(tts.map { it.id }))
    }

    @Test fun updatedPhoneFetchesOnlyMissing() {
        val have = setOf(ModelCatalog.STT_ENCODER.id, ModelCatalog.STT_TOKENS.id)
        val p = AutoVoiceModels.plan(true, false, all) { it.id in have } as AutoVoiceModels.Plan.Fetch
        assertTrue(p.ids.none { it in have })
        assertEquals(tts.size, p.ids.size)
    }

    @Test fun allReadyAndDoneNeverRefetch() {
        assertEquals(AutoVoiceModels.Plan.AllReady, AutoVoiceModels.plan(true, false, all) { true })
        assertEquals("एक बार पूरा = मालिक हटाए तो फिर अपने-आप नहीं", AutoVoiceModels.Plan.Skip, AutoVoiceModels.plan(true, true, all) { false })
    }

    @Test fun percentText() {
        assertEquals(0, AutoVoiceModels.percent(0, 0))
        assertEquals(45, AutoVoiceModels.percent(45, 100))
        assertEquals(100, AutoVoiceModels.percent(120, 100))
        assertEquals("150", AutoVoiceModels.mb(150L * 1_048_576))
    }

    private fun src(p: String) = listOf(File(p), File("app/$p")).first { it.exists() }.readText()

    @Test fun wiredIntoStartupSetupAndNotification() {
        assertTrue(src("src/main/java/com/dk/assistant/DKApp.kt").contains("AutoVoiceModels.start(this)"))
        val ob = src("src/main/java/com/dk/assistant/onboard/OnboardingActivity.kt")
        assertTrue("सेटअप के आखिर में", ob.contains("AutoVoiceModels.start(this)"))
        assertTrue("पुराने उपयोगकर्ता (अपडेट)", ob.contains("AutoVoiceModels.start(a)"))
        val mm = src("src/main/java/com/dk/assistant/plus/models/ModelManager.kt")
        assertTrue(mm.contains("AutoVoiceModels.begin(") && mm.contains("AutoVoiceModels.show(") && mm.contains("AutoVoiceModels.end("))
        val av = src("src/main/java/com/dk/assistant/plus/models/AutoVoiceModels.kt")
        // 14 दिसंबर 2026 (मालिक: "मोबाइल डेटा, Wi-Fi - डाउनलोडिंग शुरू हो जाए"): नेट-नियम Settings के विकल्प से, default मोबाइल डेटा भी
        assertTrue("विकल्प से नेट-नियम", av.contains("wifi = wifi") && av.contains("getBoolean(WIFI_ONLY, false)"))
        assertTrue("Settings → आवाज़ में विकल्प", src("src/main/java/com/dk/assistant/SettingsActivity.kt").contains("autoModelsCard()"))
        assertTrue(src("src/main/java/com/dk/assistant/SettingsAutoModels.kt").contains("AutoVoiceModels.setWifiOnly(this, on)"))
        assertTrue("नोटिफ़िकेशन में प्रतिशत", av.contains("setProgress(100, pc"))
    }

    @Test fun mobileDataByDefaultAndRequeueOnRuleChange() {
        assertEquals("any", AutoVoiceModels.mode(false))
        assertEquals("wifi", AutoVoiceModels.mode(true))
        assertTrue("पिछले build की Wi-Fi वाली कतार -> मोबाइल डेटा वाली", AutoVoiceModels.needsRequeue(null, wifiOnly = false))
        assertTrue(AutoVoiceModels.needsRequeue("any", wifiOnly = true))
        assertTrue(!AutoVoiceModels.needsRequeue("any", wifiOnly = false))
        assertTrue(!AutoVoiceModels.needsRequeue("wifi", wifiOnly = true))
    }
}
