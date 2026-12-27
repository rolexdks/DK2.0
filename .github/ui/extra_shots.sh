# 27 दिसंबर 2026 (मालिक: "होम के 10 नए कैरेक्टर - हर कैरेक्टर को जाँचकर बताओ").
# shots.sh के run() के अंदर source होता है ($tag, $PKG, $OUT, go, shot, tap, revive मौजूद).
# root है: चुना कैरेक्टर / थीम सीधे dk_prefs.xml में लिखो (ऐप बंद करके), फिर होम खोलो.
pset() {   # $1 = नाम, $2 = मान (string)
  adb shell am force-stop $PKG
  adb shell "f=/data/data/$PKG/shared_prefs/dk_prefs.xml; [ -f \$f ] || echo '<map></map>' > \$f; sed -i '/name=\"$1\"/d' \$f; sed -i 's#</map>#<string name=\"$1\">$2</string></map>#' \$f; sed -i 's#<map />#<map><string name=\"$1\">$2</string></map>#' \$f"
}
pbool() {   # $1 = नाम, true - परिचय/कैलिब्रेशन हो चुका (वरना होम की जगह "Step 1/6" खुलता है)
  adb shell am force-stop $PKG
  adb shell "f=/data/data/$PKG/shared_prefs/dk_prefs.xml; [ -f \$f ] || echo '<map></map>' > \$f; sed -i '/name=\"$1\"/d' \$f; sed -i 's#</map>#<boolean name=\"$1\" value=\"true\" /></map>#' \$f; sed -i 's#<map />#<map><boolean name=\"$1\" value=\"true\" /></map>#' \$f"
}
pbool onboarded; pbool is_calibrated; pset dk_age_gate adult   # "your age" डायलॉग होम को न ढके
tapi() {   # "होम कैरेक्टर" / अनुवाद में "Home character" (बड़े-छोटे अक्षर कोई भी)
  timeout 30 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || return 1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1 || return 1
  local xy
  xy=$(python3 - <<'PY'
import re,xml.etree.ElementTree as E
for n in E.parse('/tmp/ui.xml').iter('node'):
    t=(n.get('text') or '').strip().lower()
    if t in ('होम कैरेक्टर','home character','home characters'):
        a=list(map(int,re.findall(r'\d+',n.get('bounds')))); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
PY
)
  [ -n "$xy" ] && adb shell input tap $xy
}
home() { revive; timeout 90 adb shell am start -W -n $PKG/.MainActivity >/dev/null 2>&1; }
# पहली बार: कुछ न चुना = पहला अपने-आप
home; sleep 8; shot ${tag}_h_00_default 2
pset clay_theme midnight; pset dkai_theme dark   # 10 के 10 गहरे रूप में (हल्का रूप ऊपर default शॉट में)
for i in 01 02 03 04 05 06 07 08 09 10; do
  pset home_center "avatar:dk_char_$i"; home; shot ${tag}_h_${i}_dark 7
done
# हल्का रूप (Clay Day) - 3 कैरेक्टर
for i in 01 05 09; do
  pset clay_theme clay_day; pset dkai_theme light; pset home_center "avatar:dk_char_$i"; home; shot ${tag}_h_${i}_light 7
done
pset clay_theme midnight; pset dkai_theme dark
# छूने पर छलांग (बीच में छूकर तुरंत तस्वीर)
pset home_center "avatar:dk_char_03"; home; sleep 7
adb shell input tap 540 1150; sleep 0.2; timeout 40 adb exec-out screencap -p > "$OUT/${tag}_h_03_hop.png"
adb shell input keyevent KEYCODE_BACK; sleep 1
# छोटा फ़ोन, टैबलेट, बड़े अक्षर
pset home_center "avatar:dk_char_07"
adb shell wm size 720x1280; adb shell wm density 320; home; shot ${tag}_h_07_small 8
pset home_center "avatar:dk_char_08"; home; shot ${tag}_h_08_small 7
adb shell wm size 1600x2560; adb shell wm density 320; pset home_center "avatar:dk_char_02"; home; shot ${tag}_h_02_tablet 8
adb shell wm size reset; adb shell wm density reset
adb shell settings put system font_scale 1.3; pset home_center "avatar:dk_char_10"; home; shot ${tag}_h_10_font13 8
adb shell settings put system font_scale 1.0
# Settings › दिखावट › होम कैरेक्टर: सिर्फ़ 10 नए, चुना वाला
pset home_center "avatar:dk_char_06"
go .SettingsActivity --es section ui >/dev/null 2>&1; sleep 5
for k in 1 2 3 4 5 6 7 8 9 10 11 12; do tapi && break; adb shell input swipe 540 1700 540 900 300; sleep 1; done
sleep 2; shot ${tag}_h_20_settings_grid 1
adb shell input swipe 540 1500 540 1000 300; shot ${tag}_h_21_settings_grid2 2
adb shell input swipe 540 1500 540 1000 300; shot ${tag}_h_22_settings_grid3 2
adb shell "cat /data/data/$PKG/shared_prefs/dk_prefs.xml" 2>/dev/null | grep -E 'home_center|clay_theme' > "$OUT/${tag}_h_prefs.txt" || true
timeout 20 adb logcat -d | grep -E "ANR in|FATAL|dk.assistant.*Exception|Skipped [0-9]+ frames" | tail -60 > "$OUT/${tag}_h_log.txt" || true
adb shell am force-stop $PKG
