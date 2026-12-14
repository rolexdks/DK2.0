package com.dk.assistant

import com.dk.assistant.plus.models.AutoVoiceModels

/**
 * 14 दिसंबर 2026 (मालिक: "मोबाइल डेटा पर भी मॉडल डाउनलोड का ऑप्शन - मोबाइल डेटा, Wi-Fi, डाउनलोडिंग शुरू हो जाए"):
 * "आवाज़" में छोटा कार्ड - DK की ऑफ़लाइन आवाज़ + सुनने वाला मॉडल (~300 MB) अपने-आप डाउनलोड का नेट-नियम.
 * default बंद = मोबाइल डेटा और Wi-Fi दोनों पर; चालू = सिर्फ़ Wi-Fi (डेटा बचाने के लिए).
 */
internal fun SettingsActivity.autoModelsCard() {
    card("मॉडल अपने-आप डाउनलोड", "DK की ऑफ़लाइन आवाज़ + सुनने वाला मॉडल • मोबाइल डेटा / Wi-Fi") { box ->
        hint(box, "सेटअप के बाद DK की अपनी आवाज़ और सुनने वाला मॉडल (करीब 300 MB) अपने-आप डाउनलोड होते हैं - " +
            "मोबाइल डेटा या Wi-Fi, जो भी चालू हो. डाउनलोड चलते समय ऊपर नोटिफ़िकेशन में प्रतिशत दिखता है.")
        val s = switch(box, "सिर्फ़ Wi-Fi पर डाउनलोड करें (मोबाइल डेटा बचाएँ)", AutoVoiceModels.wifiOnly(this))
        s.setOnCheckedChangeListener { _, on ->
            try {
                AutoVoiceModels.setWifiOnly(this, on)
                toast(if (on) "अब सिर्फ़ Wi-Fi पर डाउनलोड होगा" else "अब मोबाइल डेटा और Wi-Fi दोनों पर डाउनलोड होगा")
            } catch (e: Exception) { toast("बदल नहीं पाया: ${e.message ?: "अनजानी गलती"}") }
        }
    }
}
