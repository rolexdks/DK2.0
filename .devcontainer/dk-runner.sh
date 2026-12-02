#!/usr/bin/env bash
# DK sandbox runner (नवंबर 2026).
# माँग:  refs/heads/dk-run/<sha12>  (DK फ़ोन से बनाता है - नया commit नहीं, सिर्फ़ ref)
# काम:   उसी commit पर प्रोजेक्ट की तरह के हिसाब से तय (allowlist) commands - कोई और command कभी नहीं:
#         Android: gradle :app:testDebugUnitTest | Gradle: gradle test | Node: npm ci/install, lint, test, build (जो scripts हों)
#         Python: pip install -r requirements.txt, compileall, pytest (tests हों तो) | Flutter: pub get, analyze, test
#         (2 दिसंबर 2026: पहले सिर्फ़ Android; यही सूची app में ProjectKind.ALLOW)
# नतीजा: refs/heads/dk-result/<sha12>  -> dk-result.txt  (पहली लाइन "DK-RESULT OK|FAIL", फिर secs=, फिर log)
set -u
SRC="$(cd "$(dirname "$0")/.." && pwd)"
WORK="$HOME/dk-run"
SDK="${ANDROID_HOME:-$HOME/android-sdk}"
TOOLS_ZIP="https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip"
POLL=6

log() { echo "[$(date +%H:%M:%S)] $*"; }

setup_sdk() {
  if [ -d "$SDK/platforms/android-34" ] && [ -d "$SDK/build-tools" ]; then return 0; fi
  log "Android SDK लगा रहा हूँ (सिर्फ़ पहली बार)"
  mkdir -p "$SDK/cmdline-tools"
  if [ ! -x "$SDK/cmdline-tools/latest/bin/sdkmanager" ]; then
    command -v unzip >/dev/null || sudo apt-get install -y -qq unzip >/dev/null 2>&1
    curl -fsSL -o /tmp/clt.zip "$TOOLS_ZIP" || return 1
    rm -rf /tmp/clt && mkdir -p /tmp/clt && unzip -q /tmp/clt.zip -d /tmp/clt || return 1
    rm -rf "$SDK/cmdline-tools/latest" && mv /tmp/clt/cmdline-tools "$SDK/cmdline-tools/latest"
  fi
  yes | "$SDK/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$SDK" --licenses >/dev/null 2>&1
  "$SDK/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$SDK" "platforms;android-34" "build-tools;34.0.0" "platform-tools" >/dev/null || return 1
  log "SDK तैयार"
}

setup_work() {
  if [ -d "$WORK/.git" ]; then return 0; fi
  git clone -q "$(git -C "$SRC" remote get-url origin)" "$WORK" || return 1
  echo "sdk.dir=$SDK" > "$WORK/local.properties"
}

gradle_bin() { command -v gradle || ls /usr/local/sdkman/candidates/gradle/current/bin/gradle 2>/dev/null || { [ -x ./gradlew ] && echo ./gradlew; }; }

# 2 दिसंबर 2026: प्रोजेक्ट की तरह (app का ProjectKind.detect जैसा) - सिर्फ़ फ़ाइलों के नाम से
dk_kind() {
  if { [ -f settings.gradle ] || [ -f settings.gradle.kts ] || [ -f build.gradle ] || [ -f build.gradle.kts ]; } && ls app/src/main/AndroidManifest.xml >/dev/null 2>&1; then echo android
  elif [ -f pubspec.yaml ]; then echo flutter
  elif [ -f settings.gradle ] || [ -f settings.gradle.kts ] || [ -f build.gradle ] || [ -f build.gradle.kts ]; then echo gradle
  elif [ -f package.json ]; then echo node
  elif [ -f requirements.txt ] || [ -f pyproject.toml ] || [ -f setup.py ] || ls ./*.py >/dev/null 2>&1; then echo python
  else echo web; fi
}

# तय commands ही (allowlist). पहली fail पर रुको (set -e)
dk_checks() {
  set -e
  local k; k=$(dk_kind); echo "DK project: $k"
  case "$k" in
    android) "$(gradle_bin)" :app:testDebugUnitTest --console=plain ;;
    gradle) if [ -x ./gradlew ]; then ./gradlew test --console=plain; else "$(gradle_bin)" test --console=plain; fi ;;
    node)
      if [ -f package-lock.json ]; then npm ci; else npm install; fi
      for s in lint test build; do
        if node -e "process.exit((require('./package.json').scripts||{})['$s']?0:1)"; then npm run "$s"; fi
      done ;;
    python)
      if [ -f requirements.txt ]; then python3 -m pip install -q -r requirements.txt; fi
      python3 -m compileall -q .
      if ls test_*.py tests/test_*.py ./*_test.py >/dev/null 2>&1; then python3 -m pip install -q pytest && python3 -m pytest -q; fi ;;
    flutter) flutter pub get && flutter analyze && flutter test ;;
    *) echo "सादी वेबसाइट / अनजान - चलाने को कोई build नहीं (app की पक्की जाँच काफ़ी)" ;;
  esac
}

result_push() { # $1=key $2=file
  local blob tree c
  blob=$(git -C "$WORK" hash-object -w "$2") || return 1
  tree=$(printf "100644 blob %s\tdk-result.txt\n" "$blob" | git -C "$WORK" mktree) || return 1
  c=$(git -C "$WORK" -c user.name=dk-runner -c user.email=dk-runner@users.noreply.github.com commit-tree "$tree" -m "dk-runner result $1") || return 1
  git -C "$WORK" push -q -f origin "$c:refs/heads/dk-result/$1"
}

run_one() { # $1=sha $2=key
  local sha="$1" key="$2" out="/tmp/dk-out-$2.txt" res="/tmp/dk-res-$2.txt" t0 rc secs
  log "माँग $key"
  t0=$(date +%s)
  if ! git -C "$WORK" fetch -q origin "+refs/heads/dk-run/$key:refs/remotes/dk-run/$key" 2>"$out"; then
    rc=99
  else
    git -C "$WORK" checkout -q -f "$sha" && git -C "$WORK" clean -q -fd -e local.properties
    ( cd "$WORK" && timeout 25m bash -c "$(declare -f dk_kind dk_checks gradle_bin); dk_checks" ) >"$out" 2>&1
    rc=$?
  fi
  secs=$(( $(date +%s) - t0 ))
  {
    if [ "$rc" -eq 0 ]; then echo "DK-RESULT OK"; else echo "DK-RESULT FAIL"; fi
    echo "secs=$secs"
    echo "sha=$sha"
    # पहले असली गलतियाँ (compile की e: लाइनें, fail हुए tests), फिर आख़िर का हिस्सा
    grep -E "^e: |FAILED|AssertionError|Exception:|What went wrong|^> [^T]" "$out" | head -80
    echo "-----"
    tail -n 60 "$out"
  } > "$res"
  result_push "$key" "$res" && log "नतीजा $key: rc=$rc ${secs}s" || log "नतीजा push नहीं हुआ $key"
  git -C "$WORK" push -q origin ":refs/heads/dk-run/$key" 2>/dev/null || true
}

log "DK runner शुरू"
# 2 दिसंबर 2026: Android SDK सिर्फ़ Android प्रोजेक्ट में (Node/Python/वेबसाइट में बेकार के मिनट नहीं)
NEED_SDK=0; [ "$(cd "$SRC" && dk_kind)" = android ] && NEED_SDK=1
[ "$NEED_SDK" = 1 ] && { setup_sdk || log "SDK setup fail - फिर भी माँग देखता रहूँगा (अगली बार फिर कोशिश)"; }
setup_work || { log "clone fail"; exit 1; }
while true; do
  [ "$NEED_SDK" = 1 ] && { setup_sdk >/dev/null 2>&1 || true; }
  git ls-remote origin 'refs/heads/dk-run/*' 2>/dev/null | while read -r sha ref; do
    key="${ref#refs/heads/dk-run/}"
    case "$key" in *[!0-9a-f]*|"") continue ;; esac   # सिर्फ़ sha वाले नाम - कोई और कभी नहीं
    [ "${sha:0:12}" = "$key" ] || continue
    run_one "$sha" "$key"
  done
  sleep "$POLL"
done
