#!/usr/bin/env bash
# Every everyui check, in one command.
#
#   tools/check.sh             offline: reactify on the JVM matches its golden; all three Roku channels compile with no
#                              gaps and no brighterscript errors; the shared font table matches the bundled fonts; and
#                              youi's AnimationExample, frozen at the same moment, has the geometry in
#                              tools/golden/animation-tree.txt (every component's position, size and rotation, within
#                              1px) on the web (headless Chrome) and the desktop (JavaFX, under Xvfb)
#   tools/check.sh --live      also the web build's live frame rate, in a real (headful) Chrome on a virtual
#                              1920x1080 display via RoboBrowser — headless Chrome throttles requestAnimationFrame
#   tools/check.sh --native    also the desktop as a GraalVM native image: build it, the same frame, the frame rate
#   tools/check.sh --android   also on Android: build the APKs, run them on an emulator, compare the same frame
#   tools/check.sh --device    also on the Roku: reactify acceptance, the same frame, and the live frame rate
#   tools/check.sh --tvos      also on the Apple TV simulator (via the Mac, ssh mbp): the same frame, and the live
#                              frame rate — tools/tvos-run.sh
#   tools/check.sh --update    rewrite the golden from the web's frame, after an intended change
#
# Every backend is compared with the ONE golden: identical geometry on every platform is the point.
#
# Environment: SBT, BSC (brighterscript's cli.js), CHROME; ANDROID_SERIAL (default: the first emulator on adb); for
# --device ROKU_PASS (and ROKU_IP); for --live and --device FPS_SECONDS (60), FPS_MEDIAN_MIN (59.5), FPS_MIN (58.5).
# Logs, and each backend's screenshot of the frozen frame, go to target/check/.
set -uo pipefail

ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$ROOT"

ANDROID=0
NATIVE=0
TVOS=0
LIVE=0
DEVICE=0
UPDATE=0
for arg in "$@"; do
  case "$arg" in
    --android) ANDROID=1 ;;
    --native) NATIVE=1 ;;
    --tvos) TVOS=1 ;;
    --live) LIVE=1 ;;
    --device) DEVICE=1 ;;
    --update) UPDATE=1 ;;
    -h|--help) awk 'NR > 1 && /^#/ { sub(/^# ?/, ""); print; next } NR > 1 { exit }' "$0"; exit 0 ;;
    *) echo "unknown option: $arg (see --help)" >&2; exit 2 ;;
  esac
done

SBT=${SBT:-$(command -v sbt || echo "$HOME/.local/share/coursier/bin/sbt")}
BSC=${BSC:-/data/storage/everyui-scratch/bsc/node_modules/brighterscript/dist/cli.js}
CHROME=${CHROME:-$(command -v google-chrome || command -v chromium || echo google-chrome)}
FREEZE=0.434                      # the moment of youi's reference capture
LOGS="$ROOT/target/check"
GOLDEN="$ROOT/tools/golden/animation-tree.txt"
# the helpers are a Scala CLI (everyui.checks.Checks), run from the classpath the build stages
. "$ROOT/tools/durable.sh"           # the network module's check: server_start, durable_web … (needs $CHECKS)

checks_cli() { CHECKS="java -cp $(cat "$ROOT/checks/out/classpath.txt") everyui.checks.Checks"; }
rm -rf "$LOGS"
mkdir -p "$LOGS" "$(dirname "$GOLDEN")"

RESULTS=()
FAILED=0
STARTED=$(date +%s)

# run NAME LOG FUNCTION: run a check, print PASS/FAIL, keep its output in target/check/LOG
run() {
  local name=$1 log=$2 fn=$3
  printf '%-50s ' "$name"
  "$fn" > "$LOGS/$log" 2>&1
  local rc=$?
  if [ $rc = 0 ]; then
    echo "PASS"
    RESULTS+=("PASS  $name")
  else
    echo "FAIL   (target/check/$log)"
    tail -n 15 "$LOGS/$log" | sed 's/^/    /'
    RESULTS+=("FAIL  $name   (target/check/$log)")
    FAILED=1
  fi
  return $rc
}

skip() {
  printf '%-50s SKIP   (%s)\n' "$1" "$2"
  RESULTS+=("SKIP  $1   ($2)")
}

# frame BACKEND CONSOLE_LOG: extract the frozen frame and compare it with the golden (which --update writes from the web)
frame() {
  local backend=$1 console=$2
  $CHECKS extract-tree "$console" "$LOGS/$backend-tree.txt" || return 1
  if [ $UPDATE = 1 ] && [ "$backend" = web ]; then
    cp "$LOGS/$backend-tree.txt" "$GOLDEN"
    echo "golden written: tools/golden/animation-tree.txt"
  else
    [ -f "$GOLDEN" ] || { echo "no golden yet: run tools/check.sh --update"; return 1; }
    $CHECKS compare-tree "$GOLDEN" "$LOGS/$backend-tree.txt"
  fi
}

# ── offline ──────────────────────────────────────────────────────────────────

faces() { $CHECKS faces assets/fonts shared/src/main/scala/everyui/font/Faces.scala; }

build() {                          # one sbt run: the JVM suite, every Roku channel, the desktop (and web checker) classpath
  # (webcheck: the web checks run the page in a real Chrome via RoboBrowser — the live frame rate and the durable demo)

  "$SBT" "checks/checksClasspath; reactiveTest/run; network/run; reactive/emitRoku; reactiveTest/emitRoku; roku/emitRoku; network/emitRoku; desktop/desktopClasspath; server/serverClasspath; webcheck/webcheckClasspath" &&
    [ "$(grep -c 'emitRoku: emitting' "$LOGS/build.log")" = 4 ]
}

# suite_lines LOG MARKER OUT: one program's RX lines from the build log — from the line containing MARKER to its RX DONE
suite_lines() { awk -v m="$2" 'index($0, "RX ") && index($0, m) { p = 1 } p && match($0, /RX .*/) { print substr($0, RSTART) } p && /RX DONE/ { exit }' "$1" > "$3"; }

jvm_suite() {
  suite_lines "$LOGS/build.log" "var.initial" "$LOGS/jvm-suite.txt"
  diff -u reactive-test/expected-output.txt "$LOGS/jvm-suite.txt" &&
    echo "identical to reactive-test/expected-output.txt ($(wc -l < "$LOGS/jvm-suite.txt") lines)"
}

# the network probe: spice's durable client over a loopback socket, the JVM run is its golden for the devices
jvm_probe() {
  suite_lines "$LOGS/build.log" "socket.open" "$LOGS/jvm-probe.txt"
  diff -u network/expected-output.txt "$LOGS/jvm-probe.txt" &&
    echo "identical to network/expected-output.txt ($(wc -l < "$LOGS/jvm-probe.txt") lines)"
}

gaps() {
  local rc=0 out
  for d in reactive reactive-test roku network; do
    out=$($CHECKS gaps "$d/out-roku/components")
    echo "$d: $(echo "$out" | tail -n 1)"
    echo "$out" | tail -n 1 | grep -qE 'TOTAL GAPS +: 0$' || { echo "$out"; rc=1; }
  done
  return $rc
}

brighterscript() {
  [ -f "$BSC" ] || { echo "brighterscript not found at $BSC (set BSC to its dist/cli.js)"; return 1; }
  local rc=0 stage errors count
  for d in reactive reactive-test roku network; do
    stage=$(mktemp -d)
    # BS1054 (`: if` one-liners in the runtime) and BS1104 (a local named like a function) are brighterscript
    # strictness the Roku itself accepts.
    errors=$(node "$BSC" --rootDir "$d/out-roku" --stagingDir "$stage" --createPackage false 2>&1 |
      grep -E ' - error ' | grep -vE 'BS1054|BS1104')
    rm -rf "$stage"
    count=$([ -z "$errors" ] && echo 0 || echo "$errors" | wc -l)
    echo "$d: $count error(s)"
    [ "$count" = 0 ] || { echo "$errors" | head -n 20; rc=1; }
  done
  return $rc
}

web_build() {
  mkdir -p web/out-js &&
    cp web/index.html web/out-js/ &&
    cp -r assets/images assets/fonts web/out-js/ &&
    scala-cli --power package web -o web/out-js/main.js -f
}

web_frame() {
  local page="file://$ROOT/web/out-js/index.html?freeze=$FREEZE"
  local chrome=("$CHROME" --headless=new --disable-gpu --disable-extensions --no-sandbox --force-device-scale-factor=1
    --virtual-time-budget=3000)
  # The page lays out in the window minus 87px of browser UI, but a screenshot is taken at the full window size, and
  # the page re-lays out to that before it is captured. So the frame is logged from a 1920x1167 window (a 1080px
  # viewport) and photographed from a 1920x1080 one (re-laid out to 1080px): the same frozen frame both ways.
  "${chrome[@]}" --window-size=1920,1167 --enable-logging=stderr --v=0 --dump-dom "$page" \
    > /dev/null 2> "$LOGS/web-console.log"
  "${chrome[@]}" --window-size=1920,1080 --screenshot="$LOGS/web-frame.png" "$page" > /dev/null 2>&1
  frame web "$LOGS/web-console.log"
}

# web_hidden: what is made or changed in a hidden panel has its size when the panel shows (HiddenDemo)
web_hidden() {
  "$CHROME" --headless=new --disable-gpu --disable-extensions --no-sandbox --force-device-scale-factor=1 --virtual-time-budget=4000 \
    --window-size=1440,900 --enable-logging=stderr --v=0 --dump-dom "file://$ROOT/web/out-js/index.html?demo=hidden" \
    > /dev/null 2> "$LOGS/web-hidden-console.log"
  grep -o "\[ui\] hidden[^\"]*" "$LOGS/web-hidden-console.log"
  grep -q "\[ui\] hidden ok" "$LOGS/web-hidden-console.log"
}

web_live() {
  command -v Xvfb > /dev/null || { echo "Xvfb not found"; return 1; }
  local seconds=${FPS_SECONDS:-60}
  timeout $(( seconds + 120 )) java --enable-native-access=ALL-UNNAMED --add-modules jdk.incubator.vector \
    -cp "$(cat webcheck/out/classpath.txt)" everyui.webcheck.WebLive \
    "file://$ROOT/web/out-js/index.html?fps=1" "$seconds" "$LOGS/web-live.png" "$LOGS/web-live-earlier.png" > "$LOGS/web-live-console.log" 2>&1
  grep -h '\[webcheck\] viewport' "$LOGS/web-live-console.log"
  $CHECKS fps "$LOGS/web-live-console.log" --median-min "${FPS_MEDIAN_MIN:-59.5}" --min "${FPS_MIN:-58.5}" ||
    { echo "--- console:"; tail -n 20 "$LOGS/web-live-console.log"; return 1; }
  $CHECKS motion "$LOGS/web-live-earlier.png" "$LOGS/web-live.png"
}

desktop_frame() {
  command -v xvfb-run > /dev/null || { echo "xvfb-run not found"; return 1; }
  timeout 120 xvfb-run -a -s "-screen 0 1920x1080x24" \
    java -Dprism.order=sw -Dprism.lcdtext=false -cp "$(cat desktop/out/classpath.txt)" everyui.desktop.DesktopApp \
    --freeze="$FREEZE" --screenshot="$LOGS/desktop-frame.png" > "$LOGS/desktop-console.log" 2>&1
  frame desktop "$LOGS/desktop-console.log" || { echo "--- desktop console:"; tail -n 20 "$LOGS/desktop-console.log"; return 1; }
}

# ── input: the input demo on every backend ──────────────────────────────────
# The self-driven probe must print the same line everywhere; on the web and Android, real events must reach the same
# channels: the arrows and Enter (a keyboard, a remote in a browser, a D-pad), a click or a tap on the third box.
INPUT_OK="input ok focus=a focus=b click=b focus=a"

input_result() {
  grep -q "\[ui\] $INPUT_OK" "$1" || { echo "expected: $INPUT_OK"; grep "\[ui\]" "$1" | tail -n 8; return 1; }
  echo "$INPUT_OK"
}

# the web, twice: the probe, then real DOM events (webcheck/WebInput), which must add the pointer's lines on box c
input_web() {
  timeout 60 java --enable-native-access=ALL-UNNAMED --add-modules jdk.incubator.vector \
    -cp "$(cat webcheck/out/classpath.txt)" everyui.webcheck.WebLive \
    "file://$ROOT/web/out-js/index.html?demo=input&probe=1" 4 > "$LOGS/input-web-probe.log" 2>&1 || true
  input_result "$LOGS/input-web-probe.log" || return 1
  timeout 60 java --enable-native-access=ALL-UNNAMED --add-modules jdk.incubator.vector \
    -cp "$(cat webcheck/out/classpath.txt)" everyui.webcheck.WebInput \
    "file://$ROOT/web/out-js/index.html?demo=input" > "$LOGS/input-web-events.log" 2>&1 || true
  local got expected="focus=a focus=b click=b focus=a enter c focus=c click=c leave c"
  got=$(grep -oE "^\[ui\] (focus=|click=|enter |leave ).*" "$LOGS/input-web-events.log" | sed "s/^\[ui\] //" | tr "\n" " " | sed "s/ $//")
  [ "$got" = "$expected" ] || { echo "real events: got '$got', expected '$expected'"; return 1; }
  echo "real events: $got"
}

# the web's forms as autofill and password managers see them (tools/autofill-check.js in a real Chrome): each field's
# autocomplete, a manager's fill and click reaching the app, a silent fill heard as the field is left, and a sign-in
# that succeeded giving its fields up
AUTOFILL_FIELDS="signin:email=username,current-password=current-password contact:name=name,contact-email=email,tel=tel,notes=off | signin fields left: 0"
web_autofill() {
  command -v Xvfb > /dev/null || { echo "Xvfb not found"; return 1; }
  timeout 60 java --enable-native-access=ALL-UNNAMED --add-modules jdk.incubator.vector \
    -cp "$(cat webcheck/out/classpath.txt)" everyui.webcheck.WebDrive \
    "file://$ROOT/web/out-js/index.html?demo=autofill" tools/autofill-check.js > "$LOGS/web-autofill.log" 2>&1 || true
  grep "\[webdrive\]" "$LOGS/web-autofill.log" | grep -qF "$AUTOFILL_FIELDS" ||
    { echo "expected: $AUTOFILL_FIELDS"; grep '\[webdrive\]' "$LOGS/web-autofill.log"; return 1; }
  grep -q "\[ui\] autofill signed in as ann@example.com" "$LOGS/web-autofill.log" || { echo "the sign-in was not heard"; return 1; }
  grep -q "\[ui\] autofill tel=555-0100" "$LOGS/web-autofill.log" || { echo "the silent fill was not heard"; return 1; }
  echo "$AUTOFILL_FIELDS; the fill, the send and the silent fill reached the app"
}

# a rail in a right-to-left page as the browser's own scroll holds it (tools/rtl-scroll-check.js in a real Chrome):
# its first card at its right end as it opens, narrows and grows, and a card revealed at its start; and a timeline run
# from its left (followsDirection off), scrolled left to right, holding right-to-left words, kept in place as the
# direction changes
RTL_SCROLL="open red=0 scrolls=true, narrowed red=0 scrolls=true, grown red=0 scrolls=true, revealed blue=0, timeline yellow=0 scrolled=200 holds=rtl"
web_rtl_scroll() {
  command -v Xvfb > /dev/null || { echo "Xvfb not found"; return 1; }
  timeout 60 java --enable-native-access=ALL-UNNAMED --add-modules jdk.incubator.vector \
    -cp "$(cat webcheck/out/classpath.txt)" everyui.webcheck.WebDrive \
    "file://$ROOT/web/out-js/index.html?demo=rtlscroll" tools/rtl-scroll-check.js > "$LOGS/web-rtl-scroll.log" 2>&1 || true
  grep "\[webdrive\]" "$LOGS/web-rtl-scroll.log" | grep -qF "$RTL_SCROLL" ||
    { echo "expected: $RTL_SCROLL"; grep '\[webdrive\]' "$LOGS/web-rtl-scroll.log"; return 1; }
  grep -q "\[ui\] rtlscroll revealed at 500" "$LOGS/web-rtl-scroll.log" || { echo "the reveal was not 500 along"; return 1; }
  grep -q "\[ui\] rtlscroll timeline at 200" "$LOGS/web-rtl-scroll.log" || { echo "the timeline moved with the direction"; return 1; }
  echo "$RTL_SCROLL; revealed 500 along; the timeline kept its place"
}

# the page's own notices with an importance and buttons (demo=notices) in a headless Chrome, its worker as an app's
# build writes it, served on a port of its own (webcheck's NoticeCheck): kept until answered or silent as their
# importance says, Open and Pause as the urgent one's actions, each handed back by the worker doing its work
web_notices() {
  timeout 180 java -cp "$(cat webcheck/out/classpath.txt)" everyui.webcheck.NoticeCheck web/out-js \
    > "$LOGS/web-notices.log" 2>&1 || { grep "\[notices\]" "$LOGS/web-notices.log"; return 1; }
  grep -q "\[notices\] all passed" "$LOGS/web-notices.log" || { grep "\[notices\]" "$LOGS/web-notices.log"; return 1; }
  echo "kept or silent as their importance says; Open and Pause shown and handed back to their work"
}

# the web app's service worker with a push module (WebPushModule) in a headless Chrome, a page of its own
# (webcheck's PushModuleCheck): data pushes delivered with no window of the app open shown in the module's words, or
# as their stand-in where it throws, does not answer in time or answers with none; a push the page shows shown
web_push_module() {
  timeout 180 java -cp "$(cat webcheck/out/classpath.txt)" everyui.webcheck.PushModuleCheck \
    > "$LOGS/web-push-module.log" 2>&1 || { grep "\[push-module\]" "$LOGS/web-push-module.log"; return 1; }
  grep -q "\[push-module\] all passed" "$LOGS/web-push-module.log" || { grep "\[push-module\]" "$LOGS/web-push-module.log"; return 1; }
  echo "the module's words with no window open; the stand-in where it throws, is late or answers none; Push.show"
}

input_desktop() {
  command -v xvfb-run > /dev/null || { echo "xvfb-run not found"; return 1; }
  timeout 20 xvfb-run -a -s "-screen 0 1280x720x24" \
    java -Dprism.order=sw -cp "$(cat desktop/out/classpath.txt)" everyui.desktop.DesktopApp \
    --size=1280x720 --demo=input --probe=1 > "$LOGS/input-desktop-console.log" 2>&1 || true
  input_result "$LOGS/input-desktop-console.log"
}

# Android: the probe, then the D-pad and a tap through adb (no hover on a touch screen, so no enter/leave)
input_android() {
  local serial=${ANDROID_SERIAL:-$(adb devices | awk '$1 ~ /^emulator-/ && $2 == "device" { print $1; exit }')}
  [ -n "$serial" ] || { echo "no Android emulator on adb"; return 1; }
  adb -s "$serial" logcat -c
  adb -s "$serial" shell am start -S -n com.outr.everyui/everyui.activity.MainActivity --es demo input --es probe 1 --es viewport 1920x1080 > /dev/null || return 1
  $CHECKS android-wait "$serial" "$LOGS/input-android-probe.log" --pattern "input ok|uncaught|FATAL" --timeout 60
  input_result "$LOGS/input-android-probe.log" || return 1
  adb -s "$serial" logcat -c
  adb -s "$serial" shell am start -S -n com.outr.everyui/everyui.activity.MainActivity --es demo input --es viewport 1920x1080 > /dev/null || return 1
  sleep 4
  for k in KEYCODE_DPAD_RIGHT KEYCODE_DPAD_CENTER KEYCODE_DPAD_LEFT KEYCODE_DPAD_DOWN; do adb -s "$serial" shell input keyevent $k; done
  adb -s "$serial" shell input tap 630 160
  sleep 2
  adb -s "$serial" logcat -d -s everyui > "$LOGS/input-android-events.log"
  adb -s "$serial" shell am force-stop com.outr.everyui
  local got expected="focus=a focus=b click=b focus=a focus=c click=c"
  got=$(grep -oE "\[ui\] (focus=|click=).*" "$LOGS/input-android-events.log" | sed "s/^\[ui\] //" | tr "\n" " " | sed "s/ $//")
  [ "$got" = "$expected" ] || { echo "real events: got '$got', expected '$expected'"; return 1; }
  echo "real events: $got"
}

input_tvos() {
  EXTRA_ARGS="--demo=input --probe=1" LIVE_SECONDS=8 tools/tvos-run.sh --console > "$LOGS/input-tvos-run.log" 2>&1 || { tail -n 5 "$LOGS/input-tvos-run.log"; return 1; }
  input_result target/tvos/console.log
}

# ── desktop, native image ────────────────────────────────────────────────────

desktop_native() { tools/desktop-native.sh; }

# ── Android ──────────────────────────────────────────────────────────────────

android_build() { "$SBT" "android/packageApk; terminalAndroid/packageApk"; }

android_frame() {
  local serial=${ANDROID_SERIAL:-$(adb devices | awk '$1 ~ /^emulator-/ && $2 == "device" { print $1; exit }')}
  [ -n "$serial" ] || { echo "no Android emulator on adb (start one, or set ANDROID_SERIAL)"; return 1; }
  echo "device: $serial ($(adb -s "$serial" shell getprop ro.product.model | tr -d '\r'))"
  adb -s "$serial" install -r android/out-apk/everyui.apk || return 1
  adb -s "$serial" logcat -c
  adb -s "$serial" shell am start -S -W -n com.outr.everyui/everyui.activity.MainActivity \
    --es freeze "$FREEZE" --es viewport 1920x1080 || return 1
  $CHECKS android-wait "$serial" "$LOGS/android-console.log" || return 1
  adb -s "$serial" exec-out screencap -p > "$LOGS/android-frame.png"
  frame android "$LOGS/android-console.log"
}

# live on the same device: the frame rate, and two screenshots a second apart must differ (the animation moves)
android_live() {
  local serial=${ANDROID_SERIAL:-$(adb devices | awk '$1 ~ /^emulator-/ && $2 == "device" { print $1; exit }')}
  [ -n "$serial" ] || { echo "no Android emulator on adb"; return 1; }
  adb -s "$serial" logcat -c
  adb -s "$serial" shell am start -S -n com.outr.everyui/everyui.activity.MainActivity --es fps 1 > /dev/null || return 1
  sleep "${ANDROID_LIVE_SECONDS:-25}"
  adb -s "$serial" exec-out screencap -p > "$LOGS/android-live-1.png"; sleep 1
  adb -s "$serial" exec-out screencap -p > "$LOGS/android-live-2.png"
  adb -s "$serial" logcat -d -s everyui:I AndroidRuntime:E > "$LOGS/android-live-console.log"
  adb -s "$serial" shell am force-stop com.outr.everyui
  $CHECKS fps "$LOGS/android-live-console.log" --samples-min 15 --median-min "${FPS_MEDIAN_MIN:-59.5}" --min "${FPS_MIN:-55}" &&
    $CHECKS motion "$LOGS/android-live-1.png" "$LOGS/android-live-2.png"
}

# the example's `demo=rings hung=1` (Voidcraft's rail tiles, an 11 px pie on a disc hung past each tile's corner) at the
# device's own density and drawn 1.1 times larger, each pie lit as far as its fraction and no further (Checks hung-pies)
android_rings() {
  local serial=${ANDROID_SERIAL:-$(adb devices | awk '$1 ~ /^emulator-/ && $2 == "device" { print $1; exit }')}
  [ -n "$serial" ] || { echo "no Android emulator on adb"; return 1; }
  local dpi scale zoom status=0
  dpi=$(adb -s "$serial" shell wm density | awk -F': ' '{ d = $2 } END { print d }' | tr -d '\r')
  scale=$(awk -v d="$dpi" 'BEGIN { print d / 160 }')
  echo "density: $dpi ($scale pixels to the unit)"
  for zoom in 1 1.1; do
    adb -s "$serial" logcat -c
    adb -s "$serial" shell am start -S -W -n com.outr.everyui/everyui.activity.MainActivity \
      --es demo rings --es hung 1 --es zoom "$zoom" > /dev/null || return 1
    sleep 3
    adb -s "$serial" exec-out screencap -p > "$LOGS/android-rings-$zoom.png"
    adb -s "$serial" logcat -d -s AndroidRuntime:E > "$LOGS/android-rings-$zoom-crash.log"
    if grep -q "FATAL" "$LOGS/android-rings-$zoom-crash.log"; then echo "the app crashed"; status=1; fi
    $CHECKS hung-pies "$LOGS/android-rings-$zoom.png" --scale "$scale" --zoom "$zoom" || status=1
  done
  adb -s "$serial" shell am force-stop com.outr.everyui
  return $status
}

# the example's `demo=textscroll` under a finger and a mouse's wheel (Matt's ruling of 2026-11-30, `TextArea.scrollChain`):
# each swipe up on the note, and each turn of the wheel over it, scrolls its words while they can go, and only then the
# page, never both; a swipe on a box whose words all show scrolls the page at once; a tap on the note starts editing it;
# and with `contain=1` neither a swipe nor a turn on the note ever moves the page. Each box found on the screen by
# uiautomator, each step read from the demo's log.
android_textscroll() {
  local serial=${ANDROID_SERIAL:-$(adb devices | awk '$1 ~ /^emulator-/ && $2 == "device" { print $1; exit }')}
  [ -n "$serial" ] || { echo "no Android emulator on adb"; return 1; }
  local status=0
  # the demo launched (with `$1`'s extras), and the last line it logged
  ts_open() {
    adb -s "$serial" logcat -c
    adb -s "$serial" shell am start -S -W -n com.outr.everyui/everyui.activity.MainActivity --es demo textscroll "$@" > /dev/null
    $CHECKS android-wait "$serial" "$LOGS/android-textscroll-open.log" --pattern "textscroll ok|uncaught|FATAL" --timeout 60
    sleep 1
  }
  ts_said() { sleep 1.2; adb -s "$serial" logcat -d -s everyui:I | grep -oE "textscroll page=.*" | tail -1; }
  ts_field() { echo "$1" | grep -oE "$2=[^ ]+" | cut -d= -f2; }
  # the middle of the box whose words begin `$1`, in the screen's pixels, and its height
  ts_box() {
    adb -s "$serial" shell uiautomator dump /sdcard/textscroll.xml > /dev/null
    adb -s "$serial" exec-out cat /sdcard/textscroll.xml | tr '>' '\n' | grep "text=\"$1" |
      grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | head -1 |
      sed -E 's/bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]"/\1 \2 \3 \4/' |
      awk '{ print int(($1 + $3) / 2), int(($2 + $4) / 2), $4 - $2 }'
  }
  # a slow swipe up (down, with `back`) through the middle of the box at `$1 $2`, `$3` high, so it flings nothing
  ts_swipe() {
    if [ "${4:-}" = back ]; then adb -s "$serial" shell input swipe "$1" $(($2 - $3 / 4)) "$1" $(($2 + $3 / 4)) 700
    else adb -s "$serial" shell input swipe "$1" $(($2 + $3 / 4)) "$1" $(($2 - $3 / 4)) 700; fi
  }
  # the note's words swiped back to their start (a field shows the end of what it is given, its caret there)
  ts_start() {
    local box
    box=$(ts_box "Line 1 of the note")
    for _ in $(seq 1 20); do
      [ "$(ts_field "$(ts_said)" note)" = 0 ] && return 0
      ts_swipe $box back
    done
    [ "$(ts_field "$(ts_said)" note)" = 0 ]
  }
  # turns of a mouse wheel over the box at `$1 $2`: `$3` of them, each up (1) or down (-1) by `$4`; what each moved
  ts_turns() {
    local moved="" before after w p
    before=$(ts_said)
    for _ in $(seq 1 "$3"); do
      adb -s "$serial" shell input mouse scroll "$1" "$2" --axis "VSCROLL,$4"
      after=$(ts_said)
      [ "$(ts_field "$before" note)" != "$(ts_field "$after" note)" ] && w=1 || w=0
      [ "$(ts_field "$before" page)" != "$(ts_field "$after" page)" ] && p=1 || p=0
      if [ $w = 1 ] && [ $p = 1 ]; then moved="$moved both"; elif [ $w = 1 ]; then moved="$moved words"
      elif [ $p = 1 ]; then moved="$moved page"; else moved="$moved none"; fi
      before=$after
    done
    echo $moved
  }
  # swipes up on the note until the page moves (at most `$1`): what each moved, "words", "page", "both" or "none"
  ts_steps() {
    local most=$1 moved="" box before after w p
    box=$(ts_box "Line 1 of the note")
    [ -n "$box" ] || { echo "the note is not on the screen" >&2; return 1; }
    before=$(ts_said)
    for _ in $(seq 1 "$most"); do
      ts_swipe $box
      after=$(ts_said)
      [ "$(ts_field "$before" note)" != "$(ts_field "$after" note)" ] && w=1 || w=0
      [ "$(ts_field "$before" page)" != "$(ts_field "$after" page)" ] && p=1 || p=0
      if [ $w = 1 ] && [ $p = 1 ]; then moved="$moved both"; elif [ $w = 1 ]; then moved="$moved words"
      elif [ $p = 1 ]; then moved="$moved page"; else moved="$moved none"; fi
      before=$after
      [ $p = 1 ] && break
    done
    echo $moved
  }
  ts_open
  local moved words
  ts_start || { echo "FAILED: the note's words swiped back to their start"; status=1; }
  moved=$(ts_steps 30)
  words=$(echo "$moved" | awk '{ n = 0; for (i = 1; i <= NF && $i == "words"; i++) n++; print n }')
  echo "swipes on the note: $moved"
  if [ "$words" -gt 2 ] && [ "${moved##* }" = page ] && ! echo "$moved" | grep -q both; then
    echo "ok: the note's words first, then the page"
  else echo "FAILED: the note's words first, then the page"; status=1; fi
  local short said before
  before=$(ts_said)
  short=$(ts_box "Two lines")
  ts_swipe $short
  said=$(ts_said)
  if [ "$(ts_field "$said" page)" -gt "$(ts_field "$before" page)" ] && [ "$(ts_field "$said" short)" = 0 ]; then
    echo "ok: a swipe on a box whose words all show scrolls the page ($said)"
  else echo "FAILED: a swipe on a box whose words all show scrolls the page ($said)"; status=1; fi
  # the wheel: the note opens on its words' end (its caret there), so turns up move them, and as many down bring them back
  # to their end, and the next moves the page
  ts_open
  local at up down
  at=$(ts_box "Line 1 of the note" | awk '{ print $1, $2 }')
  up=$(ts_turns $at 3 1)
  down=$(ts_turns $at 4 -1)
  echo "the wheel over the note: up $up, down $down"
  if [ "$up" = "words words words" ] && [ "$down" = "words words words page" ]; then
    echo "ok: the wheel scrolls the note's words first, then the page"
  else echo "FAILED: the wheel scrolls the note's words first, then the page"; status=1; fi
  ts_open
  adb -s "$serial" shell input tap $(ts_box "Line 1 of the note" | awk '{ print $1, $2 }')
  said=$(ts_said)
  if [ "$(ts_field "$said" editing)" = Note ]; then echo "ok: a tap on the note starts editing it"
  else echo "FAILED: a tap on the note starts editing it ($said)"; status=1; fi
  adb -s "$serial" shell input keyevent KEYCODE_BACK
  ts_open --es contain 1
  ts_start || { echo "FAILED: the note's words swiped back to their start, contained"; status=1; }
  moved=$(ts_steps 24)
  echo "contained, swipes on the note: $moved"
  if echo "$moved" | grep -q words && ! echo "$moved" | grep -qE "page|both"; then
    echo "ok: contained, no swipe on the note moves the page"
  else echo "FAILED: contained, no swipe on the note moves the page"; status=1; fi
  down=$(ts_turns $(ts_box "Line 1 of the note" | awk '{ print $1, $2 }') 2 -1)
  echo "contained, the wheel down at the note's end: $down"
  if [ "$down" = "none none" ]; then echo "ok: contained, the wheel at the note's end moves nothing"
  else echo "FAILED: contained, the wheel at the note's end moves nothing"; status=1; fi
  adb -s "$serial" logcat -d -s AndroidRuntime:E > "$LOGS/android-textscroll-crash.log"
  if grep -q "FATAL" "$LOGS/android-textscroll-crash.log"; then echo "the app crashed"; status=1; fi
  adb -s "$serial" shell am force-stop com.outr.everyui
  return $status
}

# the terminal demo's context menu under a finger (everyui-terminal's APK, terminalAndroid): a long-press in the terminal
# opens EveryUI's Menu with Copy out of use (nothing selected); Select all selects, and it stays selected as the soft
# keyboard comes back with the focus; Copy is then in use and copies; Clear leaves the prompt alone; Paste sends what was
# copied to the shell. Each entry found on the screen by uiautomator, each step read from the demo's log.
android_terminal_menu() {
  local serial=${ANDROID_SERIAL:-$(adb devices | awk '$1 ~ /^emulator-/ && $2 == "device" { print $1; exit }')}
  [ -n "$serial" ] || { echo "no Android emulator on adb"; return 1; }
  local app=com.outr.everyui.terminal status=0 said web at x y
  adb -s "$serial" install -r terminal/android/out-apk/everyui-terminal.apk > /dev/null || return 1
  adb -s "$serial" logcat -c
  adb -s "$serial" shell am start -S -W -n $app/everyui.terminal.demo.TerminalDemoActivity > /dev/null || return 1
  $CHECKS android-wait "$serial" "$LOGS/android-terminal-menu-open.log" --pattern "terminal at|uncaught|FATAL" --timeout 60
  sleep 2
  # what the demo said of its terminal and its menu, a line each
  tm_said() { adb -s "$serial" logcat -d -s everyui:I | grep -oE "\[ui\] terminal (secondary|menu|input) .*" | sed 's/^\[ui\] //'; }
  # wait (at most 10 s) until the demo has said more than `$1` lines matching `$2`; the last of them
  tm_next() {
    local i
    for i in $(seq 1 50); do
      [ "$(tm_said | grep -cE "$2")" -gt "$1" ] && break
      sleep 0.2
    done
    tm_said | grep -E "$2" | tail -1
  }
  tm_count() { tm_said | grep -cE "$1"; }
  # the bounds of the views of class `$1` with the text `$2` (all when none), a line each: left top right bottom
  tm_boxes() {
    adb -s "$serial" shell uiautomator dump /sdcard/terminal-menu.xml > /dev/null
    adb -s "$serial" exec-out cat /sdcard/terminal-menu.xml | tr '>' '\n' | grep "class=\"$1\"" | grep "${2:+text=\"$2\"}" |
      grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' |
      sed -E 's/bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]"/\1 \2 \3 \4/'
  }
  web=$(tm_boxes android.webkit.WebView | head -1)
  [ -n "$web" ] || { echo "FAILED: no terminal (web view) on the screen"; return 1; }
  x=$(echo "$web" | awk '{ print $1 + 250 }')
  y=$(echo "$web" | awk '{ print $2 + 90 }')
  # a finger held on the terminal; the menu's line
  tm_hold() {
    local n
    n=$(tm_count "^terminal menu (open|closed)")
    adb -s "$serial" shell input swipe "$x" "$y" "$x" "$y" 1200
    tm_next "$n" "^terminal menu (open|closed)"
  }
  # the menu's entry `$1` tapped (in the terminal, below the demo's own buttons of the same names); what the terminal
  # holds once the menu has closed
  tm_choose() {
    local n box
    n=$(tm_count "^terminal menu done")
    box=$(tm_boxes android.widget.TextView "$1" | awk -v top="$(echo "$web" | awk '{ print $2 }')" '$2 > top' | head -1)
    [ -n "$box" ] || { echo "no entry $1 in the menu" >&2; return 1; }
    adb -s "$serial" shell input tap $(echo "$box" | awk '{ print int(($1 + $3) / 2), int(($2 + $4) / 2) }')
    tm_next "$n" "^terminal menu done"
  }
  check() { if [ "$2" = 0 ]; then echo "ok: $1"; else echo "FAILED: $1"; status=1; fi; }

  said=$(tm_hold)
  echo "held: $(tm_said | grep '^terminal secondary' | tail -1); $said"
  tm_said | grep '^terminal secondary' | tail -1 | grep -qE '^terminal secondary [0-9-]+ [0-9-]+ true 0$'; check "a long-press is heard as a finger's secondary click" $?
  [ "$said" = "terminal menu open Copy(off),Paste,Select all,Clear" ]; check "the menu opens, Copy out of use with nothing selected" $?
  said=$(tm_choose "Select all")
  echo "Select all: $said"
  local lines selected
  lines=$(echo "$said" | awk '{ print $4 }')
  selected=$(echo "$said" | awk '{ print $7 }')
  [ "${selected:-0}" -gt 0 ]; check "Select all selects, kept as the keyboard comes back" $?
  said=$(tm_hold)
  echo "held: $said"
  [ "$said" = "terminal menu open Copy,Paste,Select all,Clear" ]; check "with a selection, Copy is in use" $?
  said=$(tm_choose Copy)
  echo "Copy: $said"
  said=$(tm_hold)
  said=$(tm_choose Clear)
  echo "Clear: $said (before: $lines lines)"
  [ "$(echo "$said" | awk '{ print $4 }')" = 1 ] && [ "${lines:-0}" -gt 1 ]; check "Clear leaves the prompt alone" $?
  local inputs
  inputs=$(tm_count "^terminal input ")
  said=$(tm_hold)
  said=$(tm_choose Paste)
  said=$(tm_next "$inputs" "^terminal input ")
  echo "Paste: ${said:0:120}"
  echo "$said" | grep -q "everyui-terminal"; check "Paste sends what Copy copied" $?
  adb -s "$serial" logcat -d -s everyui:I AndroidRuntime:E > "$LOGS/android-terminal-menu.log"
  if grep -q "FATAL" "$LOGS/android-terminal-menu.log"; then echo "the app crashed"; status=1; fi
  adb -s "$serial" shell am force-stop $app
  return $status
}

# ── tvOS ─────────────────────────────────────────────────────────────────────

tvos_frame() { tools/tvos-run.sh --freeze; }
tvos_fps() { LIVE_SECONDS="${FPS_SECONDS:-60}" tools/tvos-run.sh; }

# ── Roku ─────────────────────────────────────────────────────────────────────

# the app's own notices with an importance and buttons (demo=notices): each importance on its channel (the default on
# the notifications' own, Min, Low and High on channels of their own, at their importance), the urgent one with Open
# and Pause; Pause tapped as the system taps it (its PendingIntent sent: NoticeTaps) runs ExampleBackground's
# onNoticeAction and takes the notice away, and Open takes the app to /notices/opened and takes it away
android_notices() {
  local serial=${ANDROID_SERIAL:-$(adb devices | awk '$1 ~ /^emulator-/ && $2 == "device" { print $1; exit }')}
  [ -n "$serial" ] || { echo "no Android emulator on adb"; return 1; }
  local app=com.outr.everyui main=com.outr.everyui/everyui.activity.MainActivity status=0
  adb -s "$serial" install -r android/out-apk/everyui.apk > /dev/null || return 1
  [ "$(adb -s "$serial" shell getprop ro.build.version.sdk | tr -d '\r')" -ge 33 ] &&
    adb -s "$serial" shell pm grant $app android.permission.POST_NOTIFICATIONS
  adb -s "$serial" shell cmd notification cancel-all > /dev/null 2>&1 || adb -s "$serial" shell service call notification 1 > /dev/null
  for tap in Pause Open; do
    adb -s "$serial" logcat -c
    adb -s "$serial" shell am start -S -n $main --es demo notices --es post 1 --es tap $tap > /dev/null || return 1
    $CHECKS android-wait "$serial" "$LOGS/android-notices-$tap.log" --pattern "notices: tapped|notices: no |uncaught|FATAL" --timeout 60
    sleep 3
    adb -s "$serial" logcat -d -s everyui:I AndroidRuntime:E > "$LOGS/android-notices-$tap.log"
    adb -s "$serial" shell dumpsys notification --noredact > "$LOGS/android-notices-$tap-dump.txt"
    if grep -q "FATAL" "$LOGS/android-notices-$tap.log"; then echo "the app crashed"; status=1; fi
    grep -q "notices: posted" "$LOGS/android-notices-$tap.log" || { echo "$tap: the notices were not posted"; status=1; }
    grep -q "notices: tapped $tap" "$LOGS/android-notices-$tap.log" || { echo "$tap: not tapped"; status=1; }
    if [ $tap = Pause ]; then
      grep -q "example background: notice n-high action pause" "$LOGS/android-notices-$tap.log" ||
        { echo "Pause did not run ExampleBackground's onNoticeAction"; status=1; }
    else
      grep -q "notices: opened at /notices/opened" "$LOGS/android-notices-$tap.log" ||
        { echo "Open did not take the app to /notices/opened"; status=1; }
    fi
    # the urgent one taken away by its button; the other three still there
    grep -q 'tag=tag:n-high' "$LOGS/android-notices-$tap-dump.txt" && { echo "$tap left the urgent notice up"; status=1; }
    for t in n-default n-low n-min; do
      grep -q "tag=tag:$t" "$LOGS/android-notices-$tap-dump.txt" || { echo "$tap: $t not shown"; status=1; }
    done
  done
  # the channels, each at its importance (NotificationManager.IMPORTANCE_: MIN 1, LOW 2, DEFAULT 3, HIGH 4)
  local dump="$LOGS/android-notices-Open-dump.txt"
  for c in "everyui.push:3" "everyui.push.low:2" "everyui.push.min:1" "everyui.push.high:4"; do
    local id=${c%:*} level=${c#*:}
    grep -E "NotificationChannel\{mId='$id'" "$dump" | grep -q "mImportance=$level" ||
      { echo "channel $id is not at importance $level"; status=1; }
  done
  # the urgent one, posted again by the second launch before Open was tapped, had both buttons
  adb -s "$serial" logcat -c
  adb -s "$serial" shell am start -S -n $main --es demo notices --es post 1 > /dev/null || return 1
  $CHECKS android-wait "$serial" "$LOGS/android-notices-shown.log" --pattern "notices: posted|uncaught|FATAL" --timeout 60
  sleep 2
  adb -s "$serial" shell dumpsys notification --noredact > "$LOGS/android-notices-shown-dump.txt"
  awk '/tag=tag:n-high/,/mAdjustments|NotificationRecord\(0x[0-9a-f]+: pkg=.*tag=tag:n-[dlm]/' "$LOGS/android-notices-shown-dump.txt" \
    > "$LOGS/android-notices-high.txt"
  grep -q '"Open"' "$LOGS/android-notices-high.txt" && grep -q '"Pause"' "$LOGS/android-notices-high.txt" ||
    { echo "the urgent notice has no Open and Pause"; status=1; }
  adb -s "$serial" shell am force-stop $app
  adb -s "$serial" shell cmd notification cancel-all > /dev/null 2>&1 || true
  [ $status = 0 ] && echo "each importance on its channel; Pause ran the BackgroundApp's action, Open went to its path, each taking the notice away"
  return $status
}

acceptance() { tools/roku-acceptance.sh; }

roku_frame() {
  $CHECKS roku-install roku/out-roku --add "freeze.txt=$FREEZE" --add "viewport.txt=1920x1080" &&
    $CHECKS roku-console 35 "$LOGS/roku-frame-console.log" &&
    frame roku "$LOGS/roku-frame-console.log"
}

# roku_shot OUT: the device's screen right now (the developer web page's screenshot)
roku_shot() {
  curl -s --digest -u "rokudev:$ROKU_PASS" -F mysubmit=Screenshot -F archive= -F passwd= "http://${ROKU_IP:-192.168.1.112}/plugin_inspect" > /dev/null &&
    curl -s --digest -u "rokudev:$ROKU_PASS" -o "$1" "http://${ROKU_IP:-192.168.1.112}/pkgs/dev.jpg"
}

# the live build stays on the device afterwards; two screenshots a second apart must differ (the animation moves). The
# channel is launched again with fps=1, the frame-rate measurement, under which the example's animations keep going (a
# launch without it runs them once and rests)
roku_fps() {
  $CHECKS roku-install roku/out-roku &&
    curl -s -o /dev/null -X POST "http://${ROKU_IP:-192.168.1.112}:8060/keypress/Home" && sleep 2 &&
    curl -s -o /dev/null -X POST "http://${ROKU_IP:-192.168.1.112}:8060/launch/dev?fps=1" &&
    $CHECKS roku-console "${FPS_SECONDS:-60}" "$LOGS/roku-fps-console.log" &&
    $CHECKS fps "$LOGS/roku-fps-console.log" --median-min "${FPS_MEDIAN_MIN:-59.5}" --min "${FPS_MIN:-58.5}" &&
    roku_shot "$LOGS/roku-live-1.jpg" && sleep 1 && roku_shot "$LOGS/roku-live-2.jpg" &&
    $CHECKS motion "$LOGS/roku-live-1.jpg" "$LOGS/roku-live-2.jpg"
}

# ── run ──────────────────────────────────────────────────────────────────────

if run "build: JVM suite, Roku channels, desktop" build.log build; then
  checks_cli
  run "fonts: shared table matches assets/fonts" faces.log faces
  run "reactify on the JVM matches its golden" jvm-suite.log jvm_suite
  run "network probe on the JVM matches its golden" jvm-probe.log jvm_probe
  run "Roku channels: no emit gaps" gaps.log gaps
  run "Roku channels: brighterscript clean" brighterscript.log brighterscript
  BUILT=1
else
  for s in "fonts: shared table matches assets/fonts" "reactify on the JVM matches its golden" "network probe on the JVM matches its golden" "Roku channels: no emit gaps" "Roku channels: brighterscript clean"; do
    skip "$s" "build failed"
  done
  BUILT=0
fi

if run "web bundle builds" web-build.log web_build; then
  run "web: AnimationExample frame" web-frame.log web_frame
  run "web: sizes made in a hidden panel" web-hidden.log web_hidden
  WEB_BUILT=1
else
  skip "web: AnimationExample frame" "web bundle did not build"
  skip "web: sizes made in a hidden panel" "web bundle did not build"
  WEB_BUILT=0
fi

if [ $LIVE = 1 ]; then
  if [ $BUILT = 1 ] && [ $WEB_BUILT = 1 ]; then
    run "web: live frame rate (RoboBrowser)" web-live.log web_live
  else
    skip "web: live frame rate (RoboBrowser)" "build failed"
  fi
fi

if [ $BUILT = 1 ]; then
  run "desktop: AnimationExample frame" desktop-frame.log desktop_frame
else
  skip "desktop: AnimationExample frame" "build failed"
fi

if [ $BUILT = 1 ] && [ $WEB_BUILT = 1 ]; then
  run "input: web (probe, then real DOM events)" input-web.log input_web
  run "input: desktop (probe)" input-desktop.log input_desktop
  run "web: forms as autofill and password managers see them" web-autofill.log web_autofill
  run "web: a right-to-left rail in the browser's own scroll" web-rtl-scroll.log web_rtl_scroll
  run "web: notices with an importance and buttons (demo=notices)" web-notices.log web_notices
  run "web: the service worker's push module (decrypted pushes)" web-push-module.log web_push_module
else
  skip "input: web (probe, then real DOM events)" "build failed"
  skip "input: desktop (probe)" "build failed"
  skip "web: forms as autofill and password managers see them" "build failed"
  skip "web: a right-to-left rail in the browser's own scroll" "build failed"
  skip "web: notices with an importance and buttons (demo=notices)" "build failed"
fi

if [ $NATIVE = 1 ]; then
  run "desktop: native image builds, frame, frame rate" desktop-native.log desktop_native
fi

# ── the network module: DurableDemo on every backend, against server/ (tools/durable.sh) ──
if [ $BUILT = 1 ] && [ $WEB_BUILT = 1 ] && run "durable: server up" server-start.log server_start; then
  trap server_stop EXIT
  run "durable: web (Chrome via RoboBrowser)" durable-web.log durable_web
  run "durable: desktop (JavaFX)" durable-desktop.log durable_desktop
  DURABLE_SERVER=1
else
  for s in "durable: web (Chrome via RoboBrowser)" "durable: desktop (JavaFX)"; do skip "$s" "no server"; done
  DURABLE_SERVER=0
fi

if [ $ANDROID = 1 ]; then
  if run "Android: APK builds" android-build.log android_build; then
    run "Android: AnimationExample frame" android-frame.log android_frame
    run "Android: live frame rate and motion" android-live.log android_live
    run "Android: hung pies (demo=rings hung=1)" android-rings.log android_rings
    run "Android: boxes of lines under a finger and the wheel (demo=textscroll)" android-textscroll.log android_textscroll
    run "input: Android (probe, D-pad and a tap)" input-android.log input_android
    run "Android: notices with an importance and buttons (demo=notices)" android-notices.log android_notices
    run "Android: the terminal's context menu under a finger" android-terminal-menu.log android_terminal_menu
    if [ $DURABLE_SERVER = 1 ]; then run "durable: Android emulator" durable-android.log durable_android; else skip "durable: Android emulator" "no server"; fi
  else
    skip "Android: AnimationExample frame" "APK did not build"
  fi
fi

if [ $TVOS = 1 ]; then
  run "tvOS: AnimationExample frame (simulator)" tvos-frame.log tvos_frame
  run "tvOS: live frame rate (simulator)" tvos-fps.log tvos_fps
  if [ $DURABLE_SERVER = 1 ]; then run "durable: tvOS (simulator)" durable-tvos.log durable_tvos; else skip "durable: tvOS (simulator)" "no server"; fi
fi

if [ $DEVICE = 1 ]; then
  if [ -z "${ROKU_PASS:-}" ]; then
    for s in "Roku: reactify acceptance" "Roku: AnimationExample frame" "Roku: live frame rate"; do
      skip "$s" "ROKU_PASS not set"
    done
    FAILED=1
  elif [ $BUILT = 1 ]; then
    run "Roku: reactify acceptance" acceptance.log acceptance
    run "Roku: AnimationExample frame" roku-frame.log roku_frame
    run "Roku: live frame rate" roku-fps.log roku_fps
    if [ $DURABLE_SERVER = 1 ]; then run "durable: Roku" durable-roku.log durable_roku; else skip "durable: Roku" "no server"; fi
  else
    for s in "Roku: reactify acceptance" "Roku: AnimationExample frame" "Roku: live frame rate"; do
      skip "$s" "build failed"
    done
  fi
fi

echo
echo "── summary ($(( $(date +%s) - STARTED ))s) ──"
printf '%s\n' "${RESULTS[@]}"
[ $UPDATE = 1 ] && echo "(the golden was rewritten from the web's frame: review tools/golden/ before committing)"
exit $FAILED
