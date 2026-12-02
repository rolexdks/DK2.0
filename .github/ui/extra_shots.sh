# 2 दिसंबर 2026: कोडिंग एजेंट का लाइव दृश्य (debug डेमो) - काम चलते समय, और फ़ाइल प्रीव्यू खुलने पर
go .CodingActivity --ez dk_live_demo true; sleep 3; adb shell input keyevent KEYCODE_BACK; shot ${tag}_30_coder_live 4
go .CodingActivity --ez dk_live_demo true --ez dk_live_preview true; shot ${tag}_31_coder_preview 8
