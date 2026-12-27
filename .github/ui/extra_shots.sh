# 27 दिसंबर 2026 (मालिक: "Ludo और साँप-सीढ़ी सुधारो - 2/3/4 खिलाड़ी, DK के साथ और दोस्त के साथ, छोटे फ़ोन और टैबलेट पर जाँचो").
# shots.sh के run() के अंदर source होता है ($tag, $PKG, $OUT, go, shot, tap, revive मौजूद).
# adb shell दूसरी ओर फिर से तोड़ता है, इसलिए नाम में खाली जगह = "\\ ".
# Game Hub की तैयारी (नाम / इंसान-DK) + खेल की स्क्रीन सीधे extras से (names / dk), पासे का डिब्बा छूकर.
tapx() {   # text या content-desc बिल्कुल बराबर ("4" से "2-4" न छुए)
  timeout 30 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || return 1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1 || return 1
  local xy
  xy=$(python3 - "$1" <<'PY'
import sys,re,xml.etree.ElementTree as E
for n in E.parse('/tmp/ui.xml').iter('node'):
    if sys.argv[1] in ((n.get('text') or '').strip(), (n.get('content-desc') or '').split(',')[0].strip()):
        a=list(map(int,re.findall(r'\d+',n.get('bounds')))); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
PY
)
  [ -n "$xy" ] && adb shell input tap $xy
}
tapdesc() {   # content-desc बिल्कुल बराबर वाला view छुओ
  timeout 30 adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || return 1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1 || return 1
  local xy
  xy=$(python3 - "$1" <<'PY'
import sys,re,xml.etree.ElementTree as E
for n in E.parse('/tmp/ui.xml').iter('node'):
    if (n.get('content-desc') or '') == sys.argv[1]:
        a=list(map(int,re.findall(r'\d+',n.get('bounds')))); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
PY
)
  [ -n "$xy" ] && adb shell input tap $xy
}
hub() {   # $1 = खेल, $2 = नाम-हिस्सा
  go .games.GameHubActivity --es open_game $1 >/dev/null 2>&1; sleep 5; shot ${tag}_g_$2_hub_1 1
  tapx "4"; sleep 2;                                   shot ${tag}_g_$2_hub_2_four 1
  adb shell input swipe 540 1700 540 700 300;         shot ${tag}_g_$2_hub_3_scroll 2
  adb shell input swipe 540 700 540 1700 300; sleep 1
  tapx "दोस्त के साथ" || tapx "with friend"; sleep 2;                          shot ${tag}_g_$2_hub_4_friend 1
  adb shell input swipe 540 1700 540 700 300;         shot ${tag}_g_$2_hub_5_friend_scroll 2
  adb shell am force-stop $PKG
}
play() {  # $1 खेल, $2 कितने, $3 नाम (,), $4 dk (,), $5 पहला नाम, $6 नाम-हिस्सा
  go .games.GamePlayActivity --es kind $1 --ei seats $2 --ei humans 1 --esa names "$3" --esa dk "$4" --es level MEDIUM >/dev/null 2>&1
  sleep 5;                                            shot ${tag}_p_$6_0_start 1
  tapdesc "$5"; sleep 0.4; timeout 40 adb exec-out screencap -p > "$OUT/${tag}_p_$6_1_rolling.png"
  sleep 2;                                            shot ${tag}_p_$6_2_rolled 1
  sleep 6;                                            shot ${tag}_p_$6_3_later 1
  adb shell am force-stop $PKG
}
all_play() {  # $1 = आकार-हिस्सा
  local s=$1
  play ludo 2 "Ram,DK" "false,true" "Ram" ${s}_ludo2dk
  play ludo 3 "Ram,Shyam,DK" "false,false,true" "Ram" ${s}_ludo3mix
  play ludo 4 "Bhagyashree\\ Kulkarni,Shyam,Meera,Ravi" "false,false,false,false" "Bhagyashree Kulkarni" ${s}_ludo4friend
  play snake 2 "Ram,Shyam" "false,false" "Ram" ${s}_snake2friend
  play snake 3 "Ram,DK\\ 1,DK\\ 2" "false,true,true" "Ram" ${s}_snake3dk
  play snake 4 "Ram,DK,Meera,Ravi" "false,true,false,false" "Ram" ${s}_snake4mix
}
if [ "$tag" = "before" ]; then
  hub ludo a_ludo
  go .games.GamePlayActivity --es kind ludo --ei seats 4 --ei humans 1 --es level MEDIUM >/dev/null 2>&1; sleep 5; shot ${tag}_p_old_ludo 1
  go .games.GamePlayActivity --es kind snake --ei seats 2 --ei humans 1 --es level MEDIUM >/dev/null 2>&1; sleep 5; shot ${tag}_p_old_snake 1
  adb shell am force-stop $PKG
else
  # दूसरा दौर (गोटी गाढ़ी, अंक ऊपर, छोटे फ़ोन पर बड़ा पट, नाम न टूटे) - पहले दौर में सब 18 हालतें देखी जा चुकीं
  hub ludo a_ludo
  play snake 4 "Ram,DK,Meera,Ravi" "false,true,false,false" "Ram" a_phone_snake4mix
  play ludo 3 "Ram,Shyam,DK" "false,false,true" "Ram" a_phone_ludo3mix
  adb shell wm size 720x1280; adb shell wm density 320
  play ludo 4 "Bhagyashree\\ Kulkarni,Shyam,Meera,Ravi" "false,false,false,false" "Bhagyashree Kulkarni" b_small_ludo4friend
  play snake 3 "Ram,DK\\ 1,DK\\ 2" "false,true,true" "Ram" b_small_snake3dk
  adb shell wm size 1600x2560; adb shell wm density 320
  play ludo 2 "Ram,DK" "false,true" "Ram" c_tab_ludo2dk
  play snake 2 "Ram,Shyam" "false,false" "Ram" c_tab_snake2friend
  adb shell wm size reset; adb shell wm density reset
fi
