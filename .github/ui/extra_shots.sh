# 2 दिसंबर 2026: कोडिंग एजेंट - कंपनी चुनाव में Gemini Key 1-5, और Key 3 → Key 5 अपने-आप बदलना (debug डेमो)
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1
go .CodingActivity --ez dk_pick_demo true; sleep 3; adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1; shot ${tag}_40_pick_keys 3
go .CodingActivity --ez dk_pick_demo true --ez dk_pick_switch true; sleep 3; adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1; shot ${tag}_41_pick_switched 3
