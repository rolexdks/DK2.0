# 2 दिसंबर 2026: कोडिंग एजेंट - कंपनी चुनाव में Gemini Key 1-5, और Key 3 → Key 5 अपने-आप बदलना (debug डेमो)
go .CodingActivity --ez dk_pick_demo true; shot ${tag}_40_pick_keys 5
go .CodingActivity --ez dk_pick_demo true --ez dk_pick_switch true; sleep 2; adb shell input keyevent KEYCODE_BACK; shot ${tag}_41_pick_switched 4
