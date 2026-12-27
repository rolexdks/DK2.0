# 27 दिसंबर 2026 (मालिक: "चयन, बटन और कार्ड का रूप - नीली परत हटाओ, धँसा डिब्बा + ✓, मुलायम बटन, लिखावट बाहर न निकले").
# shots.sh के run() के अंदर source होता है ($tag, $PKG, $OUT, go, shot, tap, revive मौजूद).
# हर थीम (Clay Day = हल्का, Midnight / Nocturne / Ember = गहरा) में: Themes सूची, DKAI orb डिब्बा (बंद + खुला),
# Game Hub Tic-Tac-Toe (with DK दबा हुआ), Game Hub Ludo; फिर बड़े अक्षर (1.3) और छोटा फ़ोन (720x1280).
t2() { tap "$1" || tap "$2"; }
themes_open() { go .SettingsActivity --es section ui >/dev/null 2>&1; sleep 4; t2 "Themes" "थीम"; sleep 2; }
pages() {   # $1 = नाम का हिस्सा
  local n=$1
  themes_open;                                             shot ${tag}_x_${n}_1_themes 2
  adb shell input swipe 540 1600 540 900 300;              shot ${tag}_x_${n}_2_themes_scroll 2
  go .SettingsActivity --es section ui >/dev/null 2>&1; sleep 4
  t2 "DKAI का orb" "DKAI orb"; sleep 2
  adb shell input swipe 540 1500 540 900 300;              shot ${tag}_x_${n}_3_orb_closed 2
  t2 "▾" "DK orb"; sleep 2;                                shot ${tag}_x_${n}_4_orb_open 2
  t2 "डार्क / लाइट मोड" "Dark / Light"; sleep 2;           shot ${tag}_x_${n}_5_darklight 2
  go .games.GameHubActivity --es open_game ttt >/dev/null 2>&1; sleep 5;  shot ${tag}_x_${n}_6_ttt 1
  # "DK के साथ" को दबाकर रखो (1.5 सेकंड) और बीच में तस्वीर
  timeout 30 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  xy=$(python3 - <<'PY'
import re,xml.etree.ElementTree as E
for n in E.parse('/tmp/ui.xml').iter('node'):
    t=(n.get('text') or '')+(n.get('content-desc') or '')
    if 'DK के साथ' in t or 'with DK' in t:
        a=list(map(int,re.findall(r'\d+',n.get('bounds')))); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
PY
)
  if [ -n "$xy" ]; then (adb shell input swipe $xy $xy 2500 &) ; sleep 1.2; timeout 40 adb exec-out screencap -p > "$OUT/${tag}_x_${n}_7_ttt_hold.png"; sleep 2; fi
  adb shell input swipe 540 1600 540 900 300;              shot ${tag}_x_${n}_8_ttt_scroll 2
  go .games.GameHubActivity --es open_game ludo >/dev/null 2>&1; sleep 5;  shot ${tag}_x_${n}_9_ludo 1
  adb shell am force-stop $PKG
}
pick_theme() { themes_open; t2 "$1" "$1"; sleep 4; adb shell am force-stop $PKG; }
if [ "$tag" = "before" ]; then
  pages a_default
else
  pages a_default
  for th in "Clay Day" "Midnight" "Nocturne" "Ember"; do pick_theme "$th"; pages "b_$(echo $th | tr -d ' ')"; done
  adb shell "cat /data/data/$PKG/shared_prefs/dk_prefs.xml" 2>/dev/null | grep -E 'clay_theme' > "$OUT/${tag}_x_theme_prefs.txt" || true
  pick_theme "Clay Day"
  adb shell settings put system font_scale 1.3;            pages c_font13
  adb shell wm size 720x1280; adb shell wm density 320;    pages d_small
  adb shell settings put system font_scale 1.0; adb shell wm size reset; adb shell wm density reset
fi
