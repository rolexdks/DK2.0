# 28 दिसंबर 2026 (मालिक: "पासे के 1 से 6 तक सभी अंक, गोला और पात्र का बदलना, और आकार की पट्टी जाँचो").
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
tapt() {   # $1 = python शर्त t (छोटे अक्षर text) / d (content-desc) पर - पहला मिला view छुओ
  timeout 30 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || return 1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1 || return 1
  local xy
  xy=$(python3 - "$1" <<'PY'
import sys,re,xml.etree.ElementTree as E
for n in E.parse('/tmp/ui.xml').iter('node'):
    t=(n.get('text') or '').strip().lower(); d=(n.get('content-desc') or '').strip().lower()
    if eval(sys.argv[1]):
        a=list(map(int,re.findall(r'\d+',n.get('bounds')))); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
PY
)
  [ -n "$xy" ] && adb shell input tap $xy
}
pint() {   # $1 = नाम, $2 = अंक
  adb shell am force-stop $PKG
  adb shell "f=/data/data/$PKG/shared_prefs/dk_prefs.xml; sed -i '/name=\"$1\"/d' \$f; sed -i 's#</map>#<int name=\"$1\" value=\"$2\" /></map>#' \$f"
}
home() { revive; timeout 90 adb shell am start -W -n $PKG/.MainActivity >/dev/null 2>&1; }
prefs() { adb shell "cat /data/data/$PKG/shared_prefs/dk_prefs.xml" 2>/dev/null | grep -E 'home_center|home_char_size|dkai_orb' > "$OUT/${tag}_$1_prefs.txt" || true; }
tapdesc() {   # content-desc बिल्कुल बराबर
  tapt "d == '$(echo "$1" | tr A-Z a-z)'"
}
pset clay_theme midnight; pset dkai_theme dark

# ---------------- भाग 1: पासा (Ludo, Ram बनाम DK) - हर फेंक: घूमते समय, रुकने पर, DK की बारी के बाद
go .games.GamePlayActivity --es kind ludo --ei seats 2 --ei humans 1 --esa names "Ram,DK" --esa dk "false,true" --es level MEDIUM >/dev/null 2>&1
sleep 5; shot ${tag}_d_00_start 1
for r in 1 2 3 4 5 6 7 8; do
  tapdesc "Ram"; sleep 0.35; timeout 40 adb exec-out screencap -p > "$OUT/${tag}_d_${r}_a_spin.png"
  sleep 1.1; timeout 40 adb exec-out screencap -p > "$OUT/${tag}_d_${r}_b_rest.png"
  sleep 7; shot ${tag}_d_${r}_c_after_dk 1
done
adb shell am force-stop $PKG
go .games.GamePlayActivity --es kind snake --ei seats 2 --ei humans 1 --esa names "Ram,DK" --esa dk "false,true" --es level MEDIUM >/dev/null 2>&1
sleep 5
for r in 1 2 3; do
  tapdesc "Ram"; sleep 1.5; timeout 40 adb exec-out screencap -p > "$OUT/${tag}_d_s${r}_rest.png"; sleep 8
done
adb shell am force-stop $PKG

# ---------------- भाग 2: दिखावट - "DKAI का orb" (सब अंदर), गोला <-> पात्र
pset home_center "avatar:dk_char_05"; pint home_char_size 100
go .SettingsActivity --es section ui >/dev/null 2>&1; sleep 5; shot ${tag}_a_00_page 1
tapt "('dkai' in t and 'orb' in t)"; sleep 2; shot ${tag}_a_01_orbcard 1
for k in 2 3 4 5 6 7 8 9 10 11 12 13 14; do adb shell input swipe 540 1600 540 900 400; sleep 1; shot ${tag}_a_0$(printf %02d $k)_scroll 0; done
# ऊपर लौटो, "होम पर गोला" चुनो
# (पिछली बार ऊपर की ओर तेज़ swipe ने notification shade खोल दिया था) - पन्ना फिर से खोलो, orb खाना खोलो, बिना scroll
go .SettingsActivity --es section ui >/dev/null 2>&1; sleep 5
tapt "('dkai' in t and 'orb' in t)"; sleep 2; shot ${tag}_a_19_orbcard_again 1
for k in 1 2 3 4; do tapt "('होम पर गोला' in t) or ('home' in t and 'orb' in t and len(t) < 40)" && break; tapt "('dkai' in t and 'orb' in t)"; sleep 2; done
sleep 1; shot ${tag}_a_20_orb_picked 1; prefs a_20
# उसी पन्ने पर "होम कैरेक्टर" - कोई ✓ नहीं
for k in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18; do tapt "t in ('होम कैरेक्टर','home character','home characters')" && break; adb shell input swipe 540 1600 540 900 300; sleep 1; done
sleep 2; shot ${tag}_a_21_chars_no_tick 1
home; sleep 8; shot ${tag}_a_22_home_orb 1
adb shell am force-stop $PKG; home; sleep 8; shot ${tag}_a_23_home_orb_restart 1; prefs a_23
# पात्र चुनो (Settings में टैप)
go .SettingsActivity --es section ui >/dev/null 2>&1; sleep 5
for k in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18; do tapt "t in ('होम कैरेक्टर','home character','home characters')" && break; adb shell input swipe 540 1600 540 900 300; sleep 1; done
sleep 2
# (अंग्रेज़ी में desc "Home Characters:<नाम>" है - "home character: " से मेल नहीं खाता था) - पहला पात्र छुओ, prefs से पक्का करो
# (orb चुना हो तो पन्ने पर चलता गोला - uiautomator dump "idle" नहीं होता, tapt चूकता है) - यह बदलाव Robolectric HomeChoiceDec28Test.tapCharacterTileAfterOrb_switchesChoice में जाँचा
for k in 1 2 3 4; do tapt "d.startswith('होम कैरेक्टर') or d.startswith('home character')"; sleep 2
  adb shell "cat /data/data/$PKG/shared_prefs/dk_prefs.xml" 2>/dev/null | grep -q 'home_center">avatar:' && break
  sleep 1; done
sleep 1; shot ${tag}_a_30_char_picked 1; prefs a_30
for k in 1 2 3; do adb shell input swipe 540 1600 540 900 300; sleep 1; shot ${tag}_a_3${k}_size_preview 0; done
# ऊपर: गोले से ✓ हटा
for k in 1 2 3 4 5 6 7 8 9 10 11 12; do adb shell input swipe 540 600 540 1700 200; done; sleep 1; shot ${tag}_a_34_orb_untick_top 1
adb shell input swipe 540 1500 540 1100 300; sleep 1; shot ${tag}_a_35_orb_untick 1
home; sleep 8; shot ${tag}_a_36_home_char 1
adb shell am force-stop $PKG; home; sleep 8; shot ${tag}_a_37_home_char_restart 1

# ---------------- आकार की पट्टी: 60 / 100 / 140 - सिर / पैर न कटें (फ़ोन, छोटा फ़ोन, टैबलेट)
for i in 05 09; do for z in 60 140; do
  pset home_center "avatar:dk_char_$i"; pint home_char_size $z; home; shot ${tag}_z_${i}_${z} 7
done; done
adb shell wm size 720x1280; adb shell wm density 320
pset home_center "avatar:dk_char_07"; pint home_char_size 140; home; shot ${tag}_z_07_140_small 8
adb shell wm size 1600x2560; adb shell wm density 320
pset home_center "avatar:dk_char_02"; pint home_char_size 140; home; shot ${tag}_z_02_140_tablet 8
adb shell wm size reset; adb shell wm density reset
# Settings झलक 140 पर
pset home_center "avatar:dk_char_03"; pint home_char_size 140
go .SettingsActivity --es section ui >/dev/null 2>&1; sleep 5
for k in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18; do tapt "t in ('होम कैरेक्टर','home character','home characters')" && break; adb shell input swipe 540 1600 540 900 300; sleep 1; done
sleep 2; adb shell input swipe 540 1600 540 700 300; sleep 1; shot ${tag}_z_40_settings_140 1
adb shell input swipe 540 1600 540 1100 300; sleep 1; shot ${tag}_z_41_settings_140b 1
pint home_char_size 100
timeout 20 adb logcat -d | grep -E "ANR in|FATAL|dk.assistant.*Exception" | tail -60 > "$OUT/${tag}_log.txt" || true
adb shell am force-stop $PKG
