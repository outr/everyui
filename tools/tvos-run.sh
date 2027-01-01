#!/usr/bin/env bash
# everyui on an Apple simulator: emit the app as Swift, build it into an app bundle on the Mac with Xcode's
# toolchain (no Xcode project), install and launch it on the simulator, and read its console.
#
#   tools/tvos-run.sh                 run live for LIVE_SECONDS (30), report the frame rate
#   tools/tvos-run.sh --freeze        freeze the frame at 0.434s, compare it with tools/golden/animation-tree.txt
#                                     (on a phone, laid out at a 1920x1080 viewport)
#   tools/tvos-run.sh --console       run for LIVE_SECONDS with EXTRA_ARGS on the launch and print the console
#   tools/tvos-run.sh --show          also open the Simulator window on the Mac
#   tools/tvos-run.sh --ios           an iPhone simulator instead of the Apple TV
#   tools/tvos-run.sh --drive         launch it to take a test's input on the Mac's 127.0.0.1:$DRIVE_PORT (the
#                                     simulator's own, 47100 to 47899 from its UDID, as tools/apple-drive.sh finds it),
#                                     and leave it running, for tools/apple-drive.sh (this build is always compiled to
#                                     be driven, -D EVERYUI_DRIVE; an app's release build is not, and has none of it)
#
# Environment: MAC (ssh host, default mbp), MAC_DIR (default ~/everyui-spike), TVOS_DEVICE (default
# "Apple TV 4K (3rd generation) (at 1080p)"), IOS_DEVICE (default "iPhone 17 Pro"), LIVE_SECONDS, and PROJECT, the sbt
# project (default tvos, the example; monacoTvos and terminalTvos are the embeds'). Logs and the
# screenshot go to target/tvos/ (target/ios/ with --ios).
#
# Everything AppleApp.assemble put beside the Swift but the Info.plist and the icons goes into the bundle as it lies:
# the images, the fonts, the web view's pages and the app's own files (l10n/app_en.arb), where Platform.readText
# finds them.
#
# An app that plays (App.swift calls uiMedia) is linked with VLCKit (tools/vlckit.sh, fetched and checked on the Mac),
# its framework embedded in the bundle's Frameworks folder, any bitcode stripped, and signed with the app.
set -uo pipefail

ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$ROOT"
MAC=${MAC:-mbp}
MAC_DIR=${MAC_DIR:-everyui-spike}
TVOS_DEVICE=${TVOS_DEVICE:-"Apple TV 4K (3rd generation) (at 1080p)"}
IOS_DEVICE=${IOS_DEVICE:-"iPhone 17 Pro"}
LIVE_SECONDS=${LIVE_SECONDS:-30}
# the sbt project emitted: the example, or the Monaco gallery or the terminal demo (iPhone and iPad)
PROJECT=${PROJECT:-tvos}
case "$PROJECT" in
  tvos) OUT=tvos/out-swift ;;
  monacoTvos) OUT=monaco/tvos/out-swift ;;
  terminalTvos) OUT=terminal/tvos/out-swift ;;
  *) echo "no such project: $PROJECT" >&2; exit 2 ;;
esac
SBT=${SBT:-$(command -v sbt || echo "$HOME/.local/share/coursier/bin/sbt")}
CHECKS="java -cp $(cat $ROOT/checks/out/classpath.txt 2>/dev/null) everyui.checks.Checks"   # staged by the sbt step below
SSH="ssh -o VisualHostKey=no"
BUNDLE=com.outr.everyui
FREEZE=0.434
MODE=live
SHOW=0
PLATFORM=tvos
for arg in "$@"; do
  case "$arg" in
    --freeze) MODE=freeze ;;
    --console) MODE=console ;;   # run for LIVE_SECONDS with EXTRA_ARGS on the launch and print the console (the durable demo)
    --show) SHOW=1 ;;
    --ios) PLATFORM=ios ;;
    --drive) MODE=drive ;;
    *) echo "unknown option: $arg" >&2; exit 2 ;;
  esac
done
# per platform: the simulator SDK, the target triple's OS, the device, the app's device family (1 iPhone, 2 iPad, 3 TV)
# and the app icon set in swift/app/Assets.xcassets (sbt makeIcons), compiled into the bundle by actool
if [ $PLATFORM = ios ]; then SDK=iphonesimulator; OS=ios; DEVICE=$IOS_DEVICE; FAMILY='[1,2]'; APPICON=AppIcon; TARGETS="--target-device iphone --target-device ipad"
else SDK=appletvsimulator; OS=tvos; DEVICE=$TVOS_DEVICE; FAMILY='[3]'; APPICON='App Icon & Top Shelf Image'; TARGETS="--target-device tv"; fi
# an Apple TV has no web engine to run an embed's guest: its files stay out
if [ $PLATFORM = tvos ]; then GUESTS="--exclude '/everyui-*'"; else GUESTS=""; fi
LOGS="$ROOT/target/$PLATFORM"
rm -rf "$LOGS"
mkdir -p "$LOGS"

step() { printf '%-46s ' "$1"; }
pass() { echo "PASS  ${1:-}"; }
fail() { echo "FAIL  ${1:-}"; FAILED=1; }
FAILED=0

step "emit: everyui → Swift"
if "$SBT" "checks/checksClasspath; $PROJECT/emitSwift" > "$LOGS/emit.log" 2>&1 && [ -f $OUT/App.swift ]; then
  todos=$(cat $OUT/App*.swift | grep -c 'RtTodo(' || true)
  pass "$(cat $OUT/App*.swift | wc -l) lines, $todos todo(s)"
else
  fail "(target/tvos/emit.log)"; tail -n 20 "$LOGS/emit.log"; exit 1
fi

# VLCKit where the app plays: TVVLCKit or MobileVLCKit, its simulator slice (swift/runtime/MediaRuntime.swift)
LINK=""
EMBED="true"
if grep -q 'uiMedia(' $OUT/App*.swift; then
  if [ $PLATFORM = ios ]; then FW=MobileVLCKit SLICE=ios-arm64_x86_64-simulator
  else FW=TVVLCKit SLICE=tvos-arm64_x86_64-simulator; fi
  step "vlckit: $FW on $MAC"
  if XCF=$($SSH "$MAC" "bash -s -- $PLATFORM" < tools/vlckit.sh 2> "$LOGS/vlckit.log"); then pass "$XCF"
  else fail "(target/$PLATFORM/vlckit.log)"; exit 1; fi
  LINK="-F $XCF/$SLICE -framework $FW -Xlinker -rpath -Xlinker @executable_path/Frameworks"
  # the framework copied in without its headers, its bitcode stripped where it has any, thinned to arm64, signed
  B="EveryUI.app/Frameworks/$FW.framework"
  EMBED="mkdir -p EveryUI.app/Frameworks && cp -R $XCF/$SLICE/$FW.framework EveryUI.app/Frameworks/ && \
    rm -rf $B/Headers $B/PrivateHeaders $B/Modules && \
    { if otool -l $B/$FW | grep -q __LLVM; then xcrun bitcode_strip -r $B/$FW -o $B/$FW; fi; true; } && \
    { lipo $B/$FW -thin arm64 -output $B/$FW.thin 2>/dev/null && mv $B/$FW.thin $B/$FW; true; } && \
    codesign --force --sign - $B > /dev/null 2>&1"
fi

# an iPhone's or an iPad's notification service extension, where the app has one (AppleApp.noticeExtension)
NOTICES="true"
NOTICED=""
[ $PLATFORM = ios ] && [ -d $OUT/extension ] && \
  NOTICES="bash src/extension/notice-extension.sh EveryUI.app src/extension $SDK arm64-apple-ios15.0-simulator" && \
  NOTICED="&& test -x EveryUI.app/PlugIns/Notices.appex/Notices"

APP="$MAC_DIR/app-$PLATFORM"
[ -d $OUT/extension ] && cp tools/notice-extension.sh $OUT/extension/
step "ship to $MAC:$APP"
$SSH "$MAC" "mkdir -p $APP" > /dev/null 2>&1
if rsync -a --delete $OUT/ "$MAC:$APP/src/" > "$LOGS/ship.log" 2>&1; then pass; else fail; exit 1; fi

step "build: EveryUI.app ($OS simulator, arm64)"
SDK_VERSION=$($SSH "$MAC" "xcrun --sdk $SDK --show-sdk-version" | tr -d '\r')
# the entitlements a simulator build carries in its binary, as Xcode writes them (no profile is checked there), so the
# Keychain keeps the app's secrets (Platform.secret) as it does for an app signed with its team
XCENT="rm -f sim.xcent && plutil -create xml1 sim.xcent && \
  plutil -insert application-identifier -string EVERYUI.$BUNDLE sim.xcent && \
  plutil -insert keychain-access-groups -json '[\"EVERYUI.$BUNDLE\"]' sim.xcent"
$SSH "$MAC" "cd $APP && rm -rf EveryUI.app && mkdir -p EveryUI.app && \
  $XCENT && \
  xcrun -sdk $SDK swiftc -O -j\$(sysctl -n hw.ncpu) -suppress-warnings -D EVERYUI_DRIVE -target arm64-apple-${OS}15.0-simulator \
    -framework UIKit -framework CoreText -framework QuartzCore -Xlinker -weak_framework -Xlinker PDFKit \
    -Xlinker -sectcreate -Xlinker __TEXT -Xlinker __entitlements -Xlinker sim.xcent \
    $LINK src/*Runtime.swift \
    src/App*.swift src/main.swift -o EveryUI.app/EveryUI 2>&1 | grep -v '^\$'; \
  test -x EveryUI.app/EveryUI && cp src/Info.plist EveryUI.app/ && \
  rsync -a --exclude '*.swift' --exclude Info.plist --exclude Assets.xcassets --exclude /extension $GUESTS src/ EveryUI.app/ && \
  plutil -replace UIDeviceFamily -json '$FAMILY' EveryUI.app/Info.plist && \
  xcrun actool src/Assets.xcassets --compile EveryUI.app --platform $SDK $TARGETS --minimum-deployment-target 15.0 \
    --app-icon '$APPICON' --output-partial-info-plist icons.plist > actool.log 2>&1 && \
  /usr/libexec/PlistBuddy -c 'Merge icons.plist' EveryUI.app/Info.plist && \
  $EMBED && $NOTICES && \
  codesign --force --sign - EveryUI.app > /dev/null 2>&1; test -x EveryUI.app/EveryUI $NOTICED" > "$LOGS/build.log" 2>&1
if [ $? = 0 ]; then pass "$OS $SDK_VERSION"; else fail "(target/$PLATFORM/build.log)"; grep -E "error:" "$LOGS/build.log" | head -n 20; exit 1; fi

step "boot: $DEVICE"
UDID=$($SSH "$MAC" "xcrun simctl list devices available" | grep -F "$DEVICE (" | grep -oE '[0-9A-F-]{36}' | head -n 1)
[ -n "$UDID" ] || { fail "no such simulator"; exit 1; }
$SSH "$MAC" "xcrun simctl boot $UDID" > /dev/null 2>&1 || true
if [ $SHOW = 1 ]; then $SSH "$MAC" "open -a Simulator --args -CurrentDeviceUDID $UDID" > /dev/null 2>&1 || true; fi
if $SSH "$MAC" "xcrun simctl list devices" | grep -F "$UDID" | grep -q Booted; then pass "$UDID"; else fail; exit 1; fi

step "install + launch ($MODE)"
ARGS=""
[ $MODE = freeze ] && ARGS="--freeze=$FREEZE --viewport=1920x1080"
# live, the frame-rate measurement: the example's animations keep going under it (without, they run once and rest)
[ $MODE = live ] && ARGS="--fps=1"
[ -n "${EXTRA_ARGS:-}" ] && ARGS="$ARGS $EXTRA_ARGS"
SECONDS_TO_RUN=$LIVE_SECONDS
[ $MODE = freeze ] && SECONDS_TO_RUN=12
# a port of the simulator's own, from its UDID, as tools/apple-drive.sh finds it, so two driven at once each have one
DRIVE_PORT=${DRIVE_PORT:-$((47100 + $(printf '%s' "$UDID" | cksum | cut -d' ' -f1) % 800))}
[ $MODE = drive ] && SECONDS_TO_RUN=10 && ARGS="$ARGS --drive=$DRIVE_PORT"
# macOS has no `timeout`: the launch (which stays attached to the app's console) runs in the background for
# SECONDS_TO_RUN; with --show the app is left running on the simulator afterwards.
STOP="xcrun simctl terminate $UDID $BUNDLE > /dev/null 2>&1"
[ $SHOW = 1 ] && [ $MODE = live ] && STOP="true"
[ $MODE = drive ] && STOP="true"
$SSH "$MAC" "cd $APP && xcrun simctl terminate $UDID $BUNDLE > /dev/null 2>&1; xcrun simctl install $UDID EveryUI.app && \
  (nohup xcrun simctl launch --console-pty $UDID $BUNDLE $ARGS > console.log 2>&1 &) ; sleep $SECONDS_TO_RUN; \
  xcrun simctl io $UDID screenshot screen.png > /dev/null 2>&1; sleep 1; xcrun simctl io $UDID screenshot screen2.png > /dev/null 2>&1; $STOP; \
  cat console.log" > "$LOGS/console.log" 2>&1
scp -q "$MAC:$APP/screen.png" "$LOGS/screen.png" 2>/dev/null; scp -q "$MAC:$APP/screen2.png" "$LOGS/screen2.png" 2>/dev/null
if grep -aq '\[ui\] root' "$LOGS/console.log"; then pass "$(grep -aoE '\[ui\] root .*' "$LOGS/console.log")"; else fail "(target/$PLATFORM/console.log)"; tail -n 15 "$LOGS/console.log"; exit 1; fi
if [ $MODE = console ]; then grep -a '\[ui\]' "$LOGS/console.log"; exit 0; fi
if [ $MODE = drive ]; then
  echo "driven on 127.0.0.1:$DRIVE_PORT: DEVICE=$UDID tools/apple-drive.sh ping; the console is $MAC:$APP/console.log"
  grep -a "\[ui\] drive:" "$LOGS/console.log" | sed 's/^/    /'
  exit 0
fi

if [ $MODE = freeze ]; then
  step "frame vs golden"
  if $CHECKS extract-tree "$LOGS/console.log" "$LOGS/tvos-tree.txt" > "$LOGS/frame.log" 2>&1 &&
     $CHECKS compare-tree tools/golden/animation-tree.txt "$LOGS/tvos-tree.txt" >> "$LOGS/frame.log" 2>&1; then
    pass "$(tail -n 1 "$LOGS/frame.log")"
  else
    fail "(target/$PLATFORM/frame.log)"; tail -n 20 "$LOGS/frame.log"
  fi
else
  step "live frame rate"
  if $CHECKS fps "$LOGS/console.log" --samples-min 12 --median-min 59 --min 55 > "$LOGS/fps.log" 2>&1; then
    pass "$(tail -n 1 "$LOGS/fps.log")"
  else
    fail "(target/$PLATFORM/fps.log)"; tail -n 5 "$LOGS/fps.log"
  fi
  step "motion (two screenshots a second apart)"
  if $CHECKS motion "$LOGS/screen.png" "$LOGS/screen2.png" > "$LOGS/motion.log" 2>&1; then pass "$(tail -n 1 "$LOGS/motion.log")"; else fail "(target/$PLATFORM/motion.log)"; tail -n 2 "$LOGS/motion.log"; fi
  grep -aE '\[ui\] collect' "$LOGS/console.log" | tail -n 3 | sed 's/^/    /'
fi
grep -aE 'uncaught|not found|todo' "$LOGS/console.log" | head -n 5 | sed 's/^/    /'
echo "screenshot: target/$PLATFORM/screen.png"
exit $FAILED
