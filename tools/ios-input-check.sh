#!/usr/bin/env bash
# The Mac's half of tvos/iosInputCheck (project/IosInputCheck.scala): run ON the Mac, in the directory the check shipped,
#
#   src/                    the emitted app (tvos/emitSwift's out-swift: the Swift, the runtime, Info.plist, assets)
#   uitest-ios/             swift/uitest-ios's XCTest UI tests (EveryUIInputTests)
#   ios-input-check.sh      this
#   vlckit.sh               tools/vlckit.sh
#
# with Xcode's command line tools only (swiftc, actool, simctl, xcodebuild), at low priority, and a headless iPhone
# simulator of its own ("everyui-ios-input", made once and booted without Simulator.app), so nothing opens on the Mac's
# screen and nothing of the Mac's own keyboard settings is touched (the simulator's are set inside it). Everything stays
# under this directory, VLCKit's download in ../vlckit.
#
#   bash ios-input-check.sh <seconds>
#
# It builds the app for the iPhone simulator as tools/ios-web-check.sh does (swiftc -O -D EVERYUI_DRIVE, MobileVLCKit
# where it plays; tvos/iosWebCheck's binary taken where it was built from the same Swift, else the last one here while
# nothing changed), and a UI test runner from uitest-ios/ (XCTest's XCTRunner, the test bundle in its PlugIns, an
# .xctestrun naming both: no Xcode project), then launches demo=fields (FieldsDemo) with its drive listening and walks
# it, a UI test a step, the app's console read after each, in order:
#   - the app says it has fields of its own (`Platform.nativeInput` true on an iPhone);
#   - the name (a TextInput): tapped, the keyboard up and in it, its return key Done, "Ann" typed and reaching the app,
#     the caret after it (`selected 3-3`), Return heard as Enter: the keyboard put away and the words submitted;
#   - the email address: its keyboard's @ key, typed, and the keyboard taken away by the focus moving off;
#   - the PIN: a secure text field, on the number pad (digits, no letters), its digits reaching the app;
#   - the search box made as NaboTV's DeviceField is: its return key Search, heard as its action after the keyboard is
#     put away (onInputDone, then onInputAction), as Android's action key is;
#   - "Edit name": the app giving the field the keyboard (`focusInput(true)`), "!" typed after its words; then an input
#     method's marked words put in through the drive (`mark にほ`: the app told them, and they stay marked through its
#     round trip, so nothing it set again ended them), finished (`unmark`), and typed after (`type ん`);
#   - "Stop typing": the keyboard taken away (`focusInput(false)`);
#   - the notes, a box of lines at the foot of the screen: tapped, the page laid out above the keyboard and scrolled to
#     it (its frame above the keyboard's), five lines typed with Return as line breaks (the keyboard stays), the box
#     grown and still above the keyboard.
# Then demo=holdmenu (HoldMenuDemo), its drive pressing: a finger held on something with no menu of its own; and
# demo=taps (TapsDemo): what one tap does while the keyboard is up.
# Each step prints "ok <what>" or "FAILED <what>: <why>"; the last line is "iosInputCheck: <n> failed".
set -uo pipefail

# The newest Xcode on this Mac, whichever is its default (an Xcode older than the Mac's macOS cannot run a UI test);
# DEVELOPER_DIR names another
if [ -z "${DEVELOPER_DIR:-}" ]; then
  newest=$(for x in /Applications/Xcode*.app; do
    v=$(plutil -extract CFBundleShortVersionString raw "$x/Contents/Info.plist" 2> /dev/null) && echo "$v $x"
  done | sort -V | tail -1 | cut -d' ' -f2-)
  [ -n "$newest" ] && export DEVELOPER_DIR="$newest/Contents/Developer"
fi

SECONDS_EACH=${1:-30}
HERE=$(pwd)
BUNDLE=com.outr.everyui
SIM_NAME=everyui-ios-input
SIM_TYPE=com.apple.CoreSimulator.SimDeviceType.iPhone-17-Pro
OPT=${EVERYUI_SWIFT_OPT:--O}
LOW="nice -n 15"
FAILED=0
LOGS="$HERE/logs"
rm -rf "$LOGS"
mkdir -p "$LOGS"

ok() { echo "ok     $1"; }
bad() { echo "FAILED $1: $2"; FAILED=$((FAILED + 1)); }
finish() { echo "iosInputCheck: $FAILED failed"; exit $([ $FAILED = 0 ] && echo 0 || echo 1); }

SDK=iphonesimulator
SDK_VERSION=$(xcrun --sdk $SDK --show-sdk-version)
PLATFORM_DEV=$(xcrun --sdk $SDK --show-sdk-platform-path)/Developer
TARGET=arm64-apple-ios15.0-simulator   # (the oldest an app of ours runs on: Info.plist)

# --- the app ------------------------------------------------------------------------------------------------------
LINK=()
EMBED=0
if grep -q 'uiMedia(' src/App*.swift; then
  if XCF=$(VLCKIT_DIR="$HERE/../vlckit" bash vlckit.sh ios 2> "$LOGS/vlckit.log"); then
    ok "vlckit: $XCF"
    SLICE=ios-arm64_x86_64-simulator
    LINK=(-F "$XCF/$SLICE" -framework MobileVLCKit -Xlinker -rpath -Xlinker @executable_path/Frameworks)
    EMBED=1
  else
    bad vlckit "$(tail -n 3 "$LOGS/vlckit.log" | tr '\n' ' ')"
    finish
  fi
fi

rm -f sim.xcent && plutil -create xml1 sim.xcent && \
  plutil -insert application-identifier -string EVERYUI.$BUNDLE sim.xcent && \
  plutil -insert keychain-access-groups -json "[\"EVERYUI.$BUNDLE\"]" sim.xcent
started=$(date +%s)
# compiled again only where the Swift, the options or Xcode changed since the last build that passed: tvos/iosWebCheck's
# (../ios-web-check), built the same way, is taken where it was built from the same inputs (an -O build is some 17
# minutes at low priority)
INPUTS=$( (cat src/*Runtime.swift src/App*.swift src/main.swift sim.xcent; echo "$OPT $TARGET $SDK_VERSION ${LINK[*]:-}"; \
  xcodebuild -version) | shasum -a 256 | cut -d' ' -f1)
WEB_BUILT="$HERE/../ios-web-check/built"
if [ -x built/EveryUI ] && [ "$(cat built/inputs 2> /dev/null)" = "$INPUTS" ]; then
  reused=", the last build's binary: nothing changed"
elif [ -x "$WEB_BUILT/EveryUI" ] && [ "$(cat "$WEB_BUILT/inputs" 2> /dev/null)" = "$INPUTS" ]; then
  rm -rf built && mkdir -p built && cp "$WEB_BUILT/EveryUI" "$WEB_BUILT/inputs" built/
  reused=", tvos/iosWebCheck's binary: built from the same Swift"
else
  reused=""
  rm -rf built && mkdir -p built
  $LOW xcrun -sdk $SDK swiftc $OPT -j4 -suppress-warnings -D EVERYUI_DRIVE -target "$TARGET" \
    -framework UIKit -framework CoreText -framework QuartzCore -Xlinker -weak_framework -Xlinker PDFKit \
    -Xlinker -sectcreate -Xlinker __TEXT -Xlinker __entitlements -Xlinker sim.xcent \
    ${LINK[@]+"${LINK[@]}"} src/*Runtime.swift src/App*.swift src/main.swift \
    -o built/EveryUI > "$LOGS/build.log" 2>&1
  if [ ! -x built/EveryUI ]; then
    bad "build (swiftc $OPT, iOS $SDK_VERSION simulator)" "$(grep -c 'error:' "$LOGS/build.log") error(s)"
    grep -E 'error:' "$LOGS/build.log" | sort -u | head -n 40 | sed 's/^/       /'
    finish
  fi
  echo "$INPUTS" > built/inputs
fi
rm -rf EveryUI.app && mkdir -p EveryUI.app && cp built/EveryUI EveryUI.app/
cp src/Info.plist EveryUI.app/ && \
  rsync -a --exclude '*.swift' --exclude Info.plist --exclude Assets.xcassets --exclude /extension src/ EveryUI.app/ && \
  plutil -replace UIDeviceFamily -json '[1,2]' EveryUI.app/Info.plist && \
  xcrun actool src/Assets.xcassets --compile EveryUI.app --platform $SDK --target-device iphone --target-device ipad \
    --minimum-deployment-target 15.0 --app-icon AppIcon \
    --output-partial-info-plist icons.plist > "$LOGS/actool.log" 2>&1 && \
  /usr/libexec/PlistBuddy -c 'Merge icons.plist' EveryUI.app/Info.plist > /dev/null
if [ $EMBED = 1 ]; then
  B=EveryUI.app/Frameworks/MobileVLCKit.framework
  mkdir -p EveryUI.app/Frameworks && cp -R "$XCF/$SLICE/MobileVLCKit.framework" EveryUI.app/Frameworks/ && \
    rm -rf $B/Headers $B/PrivateHeaders $B/Modules
  if otool -l $B/MobileVLCKit | grep -q __LLVM; then xcrun bitcode_strip -r $B/MobileVLCKit -o $B/MobileVLCKit; fi
  lipo $B/MobileVLCKit -thin arm64 -output $B/MobileVLCKit.thin 2> /dev/null && mv $B/MobileVLCKit.thin $B/MobileVLCKit
  codesign --force --sign - $B > /dev/null 2>&1
fi
codesign --force --sign - EveryUI.app > /dev/null 2>&1
if [ -f EveryUI.app/Info.plist ] && codesign -v EveryUI.app 2> /dev/null; then
  ok "build: EveryUI.app (swiftc $OPT, iOS $SDK_VERSION simulator, $(( $(date +%s) - started )) s$([ $EMBED = 1 ] && echo ', MobileVLCKit')$reused)"
else
  bad "bundle" "EveryUI.app is not complete (its Info.plist, its signature)"
  finish
fi

# --- the UI test runner: XCTRunner with the test bundle in its PlugIns, and an .xctestrun naming both -----------------
R=uitest-build/EveryUIInputTests-Runner.app
T=$R/PlugIns/EveryUIInputTests.xctest
rm -rf uitest-build && mkdir -p uitest-build
cp -R "$PLATFORM_DEV/Library/Xcode/Agents/XCTRunner.app" $R
plutil -replace CFBundleIdentifier -string $BUNDLE.inputtests.xctrunner $R/Info.plist
plutil -replace CFBundleExecutable -string XCTRunner $R/Info.plist
plutil -replace CFBundleName -string EveryUIInputTests-Runner $R/Info.plist
mkdir -p $T $R/Frameworks
# (for 17.0, the oldest simulator Xcode 27 runs: xcodebuild refuses a bundle newer than its simulator)
$LOW xcrun -sdk $SDK swiftc -target arm64-apple-ios17.0-simulator -F "$PLATFORM_DEV/Library/Frameworks" -I "$PLATFORM_DEV/usr/lib" \
  -L "$PLATFORM_DEV/usr/lib" -module-name EveryUIInputTests -parse-as-library -emit-library -Xlinker -bundle \
  -Xlinker -rpath -Xlinker @executable_path/Frameworks -framework XCTest \
  uitest-ios/*.swift -o $T/EveryUIInputTests > "$LOGS/uitest-build.log" 2>&1
if [ ! -f $T/EveryUIInputTests ]; then
  bad "build: the UI tests" "$(grep -E 'error:' "$LOGS/uitest-build.log" | head -n 5 | tr '\n' ' ')"
  finish
fi
plutil -create xml1 $T/Info.plist
plutil -insert CFBundleExecutable -string EveryUIInputTests $T/Info.plist
plutil -insert CFBundleIdentifier -string $BUNDLE.inputtests $T/Info.plist
plutil -insert CFBundlePackageType -string BNDL $T/Info.plist
plutil -insert CFBundleName -string EveryUIInputTests $T/Info.plist
plutil -insert CFBundleSupportedPlatforms -json '["iPhoneSimulator"]' $T/Info.plist
for f in XCTest XCUIAutomation Testing _Testing_Foundation; do
  [ -d "$PLATFORM_DEV/Library/Frameworks/$f.framework" ] && cp -R "$PLATFORM_DEV/Library/Frameworks/$f.framework" $R/Frameworks/
done
for f in XCTestCore XCTAutomationSupport XCUnit XCTestSupport; do
  [ -d "$PLATFORM_DEV/Library/PrivateFrameworks/$f.framework" ] && \
    cp -R "$PLATFORM_DEV/Library/PrivateFrameworks/$f.framework" $R/Frameworks/
done
cp "$PLATFORM_DEV/usr/lib/libXCTestSwiftSupport.dylib" $R/Frameworks/
codesign --force --sign - $T > /dev/null 2>&1
for f in $R/Frameworks/*; do codesign --force --sign - "$f" > /dev/null 2>&1; done
codesign --force --sign - --entitlements $R/RunnerEntitlements.plist $R > /dev/null 2>&1
cat > uitest-build/EveryUIInputTests.xctestrun <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>EveryUIInputTests</key>
  <dict>
    <key>TestHostPath</key><string>__TESTROOT__/EveryUIInputTests-Runner.app</string>
    <key>TestBundlePath</key><string>__TESTHOST__/PlugIns/EveryUIInputTests.xctest</string>
    <key>IsUITestBundle</key><true/>
    <key>IsXCTRunnerHostedTestBundle</key><true/>
    <key>UITargetAppPath</key><string>__TESTROOT__/EveryUIInputTests-Runner.app</string>
    <key>TestingEnvironmentVariables</key>
    <dict>
      <key>DYLD_FRAMEWORK_PATH</key><string>__PLATFORMS__/iPhoneSimulator.platform/Developer/Library/Frameworks</string>
      <key>DYLD_LIBRARY_PATH</key><string>__PLATFORMS__/iPhoneSimulator.platform/Developer/usr/lib</string>
    </dict>
  </dict>
</dict>
</plist>
EOF
ok "build: the UI test runner (XCTest, $(ls uitest-ios/*.swift | wc -l | tr -d ' ') file(s))"

# --- the simulator: its own, headless, its keyboard as a person's with nothing in the way ---------------------------
RUNTIME=$(xcrun simctl list runtimes | grep -oE 'com\.apple\.CoreSimulator\.SimRuntime\.iOS-[0-9-]+' | tail -n 1)
UDID=$(xcrun simctl list devices | grep -F "    $SIM_NAME (" | grep -oE '[0-9A-F-]{36}' | head -n 1)
[ -n "$UDID" ] || UDID=$(xcrun simctl create $SIM_NAME $SIM_TYPE "$RUNTIME" 2> "$LOGS/sim.log")
if [ -z "$UDID" ]; then bad simulator "could not make one ($(cat "$LOGS/sim.log"))"; finish; fi
xcrun simctl boot "$UDID" > /dev/null 2>&1
xcrun simctl bootstatus "$UDID" -b > /dev/null 2>&1
if ! xcrun simctl list devices | grep -F "$UDID" | grep -q Booted; then bad simulator "$UDID would not boot"; finish; fi
# inside the simulator alone (its own preferences, not the Mac's): no autocorrection or predictions changing what XCTest
# types, and the keyboard's first-use introduction (slide to type) shown already, so nothing covers the keys
for pref in KeyboardAutocorrection KeyboardPrediction KeyboardCheckSpelling KeyboardShowPredictionBar; do
  xcrun simctl spawn "$UDID" defaults write com.apple.Preferences $pref -bool false > /dev/null 2>&1
done
for pref in DidShowContinuousPathIntroduction DidShowGestureKeyboardIntroduction; do
  xcrun simctl spawn "$UDID" defaults write com.apple.Preferences $pref -bool true > /dev/null 2>&1
  xcrun simctl spawn "$UDID" defaults write com.apple.keyboard.preferences $pref -bool true > /dev/null 2>&1
done
xcrun simctl terminate "$UDID" $BUNDLE > /dev/null 2>&1
xcrun simctl uninstall "$UDID" $BUNDLE > /dev/null 2>&1
if xcrun simctl install "$UDID" EveryUI.app 2> "$LOGS/install.log"; then ok "simulator: $SIM_NAME $UDID ($RUNTIME), installed"
else bad install "$(cat "$LOGS/install.log")"; finish; fi
REPORTS="$HOME/Library/Logs/DiagnosticReports"

# The app launched with `args`, its console to `log` (the launch stays attached to it, in the background)
launch() {
  local log=$1; shift
  : > "$log"
  (nohup xcrun simctl launch --console-pty --terminate-running-process "$UDID" $BUNDLE "$@" >> "$log" 2>&1 &)
}
# Whether `log` came to have `line` within `seconds`
heard() {
  local log=$1 line=$2 end=$(( $(date +%s) + $3 ))
  while [ "$(date +%s)" -le $end ]; do grep -aqF -- "$line" "$log" && return 0; sleep 1; done
  return 1
}
crashes() { find "$REPORTS" -maxdepth 1 -name 'EveryUI*' -newer "$1" 2> /dev/null; }
# Whether `log` has each of the lines after the first, in order (others between them), past its first `FROM` lines;
# the first missing said where one is. A line marked with a leading "~" is wanted anywhere past `FROM`, in no order with
# the others: the keyboard taken away as a press moves the app's focus off the field, which comes before the press's
# click is heard (its action's line) or after it, as the press lands
FROM=0
in_order() {
  local log=$1; shift
  local from=$((FROM + 1)) at
  for want in "$@"; do
    if [ "${want#\~}" != "$want" ]; then
      tail -n +$((FROM + 1)) "$log" | grep -aqF -- "${want#\~}" || { echo "${want#\~}"; return 1; }
      continue
    fi
    at=$(tail -n +$from "$log" | grep -anF -- "$want" | head -n 1 | cut -d: -f1)
    if [ -z "$at" ]; then echo "$want"; return 1; fi
    from=$((from + at))
  done
  return 0
}
# One UI test, its log kept: whether it passed. None after one Xcode's test runner hung in, some six minutes each
uitest() {
  if grep -aqs "test runner hung before establishing connection" "$LOGS"/uitest-*.log; then
    echo "error: not run, Xcode's test runner hung in an earlier UI test on this Mac" > "$LOGS/uitest-$1.log"; return 1
  fi
  $LOW xcodebuild test-without-building -xctestrun uitest-build/EveryUIInputTests.xctestrun -destination "id=$UDID" \
    -only-testing:EveryUIInputTests/EveryUIInputTests/$1 > "$LOGS/uitest-$1.log" 2>&1
}
# Why a UI test failed, off its log
why() { grep -aE 'error:|XCTAssert' "$LOGS/uitest-$1.log" | sed 's/.*error: //' | head -n 3 | tr '\n' '|'; }
# A line to the app's drive (its test input, on the Mac's 127.0.0.1, which the simulator shares), its reply
PORT=$((47900 + $$ % 90))
drive() { printf '%s\n' "$1" | nc -w 3 127.0.0.1 $PORT 2> /dev/null | head -n 1; }

# A step: the UI test `test`, then the app's console holding `lines` in order, among what it logged since the step began,
# as `what`
log="$LOGS/fields.log"
step() {
  local what=$1 test=$2; shift 2
  local missing
  FROM=$(wc -l < "$log" | tr -d ' ')
  uitest "$test"
  local tested=$?
  sleep 1
  missing=$(in_order "$log" "$@")
  if [ $tested != 0 ]; then bad "$what" "the UI test failed: $(why "$test")"
  elif [ -n "$missing" ]; then bad "$what" "the app never logged \"$missing\""
  else ok "$what"; fi
}

touch "$LOGS/mark"
launch "$log" --demo=fields --drive=$PORT
if ! heard "$log" "[ui] fields: native true on IOS" "$SECONDS_EACH"; then
  bad "an iPhone's fields are its own (nativeInput true)" "$(grep -a 'fields:\|\[error\]' "$log" | head -n 3 | tr '\n' '|')"
  finish
fi
ok "an iPhone's fields are its own (nativeInput true)"
heard "$log" "[ui] drive: listening" 10 || bad "the drive" "the app never listened on 127.0.0.1:$PORT"
sleep 2

step "the name: tapped, the keyboard up, typed, Return puts the keyboard away and submits" testName \
  "[ui] fields: name editing true" "[ui] fields: name=Ann" "[ui] fields: name editing false" "[ui] fields: name submitted Ann"
# (the caret, told as it moved, whichever of the words and the caret UIKit tells first)
if missing=$(in_order "$log" "[ui] fields: name selected 3-3"); then ok "the name: the caret after its words (selected 3-3)"
else bad "the name: the caret after its words" "the app never logged \"$missing\""; fi
step "the email address: its keyboard's @, typed, the keyboard taken away as the focus moves off" testEmail \
  "[ui] fields: email=ann@example.com" "[ui] fields: stop"
step "the email address's Next: nothing submitted, the PIN typed in next, the keyboard kept up" testNext \
  "[ui] fields: pin editing true" "~[ui] fields: stop" "~[ui] fields: pin editing false"
if grep -aqF "[ui] fields: email submitted" "$log"; then bad "the email address's Next" "Next submitted the field"; fi
step "the PIN: hidden, on the number pad, its digits the app's" testPin \
  "[ui] fields: pin editing true" "[ui] fields: pin=1234" "[ui] fields: pin editing false"
step "the search box (DeviceField's): its Search key heard as its action, after the keyboard is put away" testSearch \
  "[ui] fields: search done" "[ui] fields: search action dune"
step "Edit name: the app gives the field the keyboard (focusInput true), typed after its words" testEditName \
  "[ui] fields: name editing true" "[ui] fields: name=Ann!"

# an input method's words, as a Japanese keyboard composes them before they are chosen: marked in the field, told to
# the app, and still marked once the app has had them (its value set back would end them); finished as they are; and
# typed after
marked=$(drive "mark にほ")
sleep 1
if [[ "$marked" != *"marked=2"* ]]; then bad "an input method's marked words" "the drive said \"$marked\" (marked=2 wanted)"
elif missing=$(in_order "$log" "[ui] fields: name=Ann!にほ") ; [ -n "$missing" ]; then
  bad "an input method's marked words" "the app never logged \"$missing\""
else ok "an input method's marked words: told to the app, and still marked after (${marked#ok })"; fi
finished=$(drive "unmark")
typed=$(drive "type ん")
sleep 1
if [[ "$finished" != *"marked=0"* ]]; then bad "an input method's words finished" "the drive said \"$finished\""
elif missing=$(in_order "$log" "[ui] fields: name=Ann!にほん") ; [ -n "$missing" ]; then
  bad "an input method's words finished, and typed after" "the app never logged \"$missing\" (typed: $typed)"
else ok "an input method's words finished, and typed after"; fi

step "Stop typing: the keyboard taken away (focusInput false)" testStop \
  "~[ui] fields: stop" "~[ui] fields: name editing false"
step "the notes: at the foot of the screen, scrolled above the keyboard, five lines, the keyboard kept, grown and in sight" \
  testNotes "[ui] fields: notes editing true" "[ui] fields: notes=one|two|three|four|five"
if grep -aqF "[ui] fields: notes editing false" "$log"; then bad "the notes" "Return in the box of lines ended its editing"; fi

xcrun simctl io "$UDID" screenshot "$LOGS/fields.png" > /dev/null 2>&1
xcrun simctl terminate "$UDID" $BUNDLE > /dev/null 2>&1
sleep 1
crash=$(crashes "$LOGS/mark" | head -n 1)
if [ -n "$crash" ]; then bad "demo=fields" "crashed ($crash)"; cp "$crash" "$LOGS/" 2> /dev/null; fi
if grep -aq '^\[error\]' "$log"; then bad "demo=fields" "$(grep -a '^\[error\]' "$log" | head -n 1)"; fi
# a finger held on something pressable (demo=holdmenu), by the drive's own presses: it opens the menu of the message it is
# in where it has none of its own, and is no click; its own menu where it has one; and a click as it lifts where the
# message puts no menu up
log="$LOGS/holdmenu.log"
launch "$log" --demo=holdmenu --drive=$PORT
heard "$log" "[ui] drive: listening" "$SECONDS_EACH" || bad "a finger held" "the app never listened on 127.0.0.1:$PORT"
sleep 2
held() {
  local what=$1 press=$2 on=$3 want=$4 menu=$5 ms=$6 said shows at
  # just inside the words, wherever they are on this phone's screen
  at=$(drive "find $on" | grep -oE '[0-9.]+,[0-9.]+' | head -n 1 |
    awk -F, '{ print $1 + 10 " " $2 + 10 }')
  FROM=$(wc -l < "$log" | tr -d ' ')
  drive "$press $at $ms" > /dev/null
  sleep 1
  said=$(tail -n +$((FROM + 1)) "$log" | grep -ao 'hold: .*' | tr -d '\r' | tr '\n' '|')
  shows=$([ -z "$menu" ] || drive "find $menu")
  xcrun simctl io "$UDID" screenshot "$LOGS/holdmenu-$press-${on// /-}.png" > /dev/null 2>&1
  if [ "$said" != "$want" ]; then bad "$what" "the app logged \"$said\" (\"$want\" wanted), pressed at ${at:-nowhere}"
  elif [ -n "$menu" ] && [[ "$shows" != ok* ]]; then bad "$what" "no \"$menu\" showing: $shows"
  else ok "$what"; fi
  drive "key escape" > /dev/null
  sleep 1
}
held "a link tapped clicks" tap "message link" "hold: message link clicked|" "" ""
held "a finger held on a link opens its message's menu, and is no click" hold "message link" \
  "hold: message asked|" "Of the message" 900
held "a finger held on what has a menu of its own opens that" hold "message chip" "" "Of the chip" 900
held "a finger held where no menu is put up clicks as it lifts" hold "bare link" \
  "hold: bare asked|hold: bare link clicked|" "" 900
xcrun simctl terminate "$UDID" $BUNDLE > /dev/null 2>&1

# one tap with the keyboard up (demo=taps), which goes only once the tap has been told: a row of the list under the field
# chosen by the first, though everything moves as the keyboard goes; and a rich editor given the keyboard by one
log="$LOGS/taps.log"
launch "$log" --demo=taps --drive=$PORT
heard "$log" "[ui] drive: listening" "$SECONDS_EACH" || bad "a tap with the keyboard up" "the app never listened on 127.0.0.1:$PORT"
sleep 3
# `name`'s middle, or so, and `down` points under it
at() { drive "find $1" | grep -oE '[0-9.]+,[0-9.]+' | head -n 1 | awk -F, -v d="${2:-0}" '{ print $1 + 10 " " $2 + 8 + d }'; }
tapped() {
  local what=$1 name=$2 down=$3 want=$4 said
  FROM=$(wc -l < "$log" | tr -d ' ')
  drive "tap $(at "$name" "$down")" > /dev/null
  sleep 2
  xcrun simctl io "$UDID" screenshot "$LOGS/taps-${name// /-}-$down.png" > /dev/null 2>&1
  said=$(tail -n +$((FROM + 1)) "$log" | grep -ao 'taps .*' | tr -d '\r' | tr '\n' '|')
  if [[ "$said" == *"$want"* ]]; then ok "$what"; else bad "$what" "the app logged \"$said\" (\"$want\" wanted)"; fi
}
up=$(at "Row 0")
tapped "the field tapped, the keyboard up" "Row 0" -44 ""
if [ "$(at "Row 0")" = "$up" ]; then bad "the keyboard up" "nothing moved as it came ($up)"; fi
tapped "a row tapped with the keyboard up is chosen at once" "Row 1" 0 "taps chose Row 1"
tapped "a rich editor tapped has the keyboard" "Row 4" 48 "taps writing true"
drive "type Hi" > /dev/null
tapped "a row tapped while it is written in is chosen at once" "Row 3" 0 "taps chose Row 3"
if grep -aq '\[error\]' "$log"; then bad "demo=taps" "$(grep -a '\[error\]' "$log" | head -n 1)"; fi
xcrun simctl terminate "$UDID" $BUNDLE > /dev/null 2>&1

# a row of a picker that has a tip (its words cut short; demo=picker), which only watches a press and a hold: a tap on it is
# the list's, which chooses it, and a finger held on it asks the list for its menu
log="$LOGS/picker.log"
picked() {
  local what=$1 want=$2 said; shift 2
  launch "$log" --demo=picker --switch=1 --badge=vc --drive=$PORT
  heard "$log" "[ui] drive: listening" "$SECONDS_EACH" || bad "$what" "the app never listened on 127.0.0.1:$PORT"
  sleep 3
  FROM=$(wc -l < "$log" | tr -d ' ')
  drive "$*" > /dev/null
  sleep 2
  xcrun simctl io "$UDID" screenshot "$LOGS/picker-$1.png" > /dev/null 2>&1
  said=$(tail -n +$((FROM + 1)) "$log" | grep -ao 'picker .*' | tr -d '\r' | tr '\n' '|')
  if [[ "$said" == *"$want"* ]]; then ok "$what"; else bad "$what" "the app logged \"$said\" (\"$want\" wanted)"; fi
}
picked "a picker's row with a tip is chosen by a tap" "picker chose NaboTV" tap 90 290
picked "a finger held on it has the list's menu" "picker menu NaboTV" hold 90 290 900
xcrun simctl terminate "$UDID" $BUNDLE > /dev/null 2>&1

# what a demo says of itself, with "ok" or what was wrong: `said <what> <demo> <the line wanted> <seconds>`
said() {
  local what=$1 demo=$2 want=$3 seconds=$4; shift 4
  log="$LOGS/$demo-$(echo "$what" | tr -c 'a-zA-Z0-9\n' -).log"
  launch "$log" --demo=$demo "$@"
  if heard "$log" "$want" "$seconds" && ! grep -aq '\[error\]' "$log"; then ok "$what"
  else bad "$what" "$(grep -a "FAILED\|WRONG\|\[error\]" "$log" | head -n 2 | tr '\n' ' ')never \"$want\": $(tail -n 1 "$log")"; fi
  xcrun simctl terminate "$UDID" $BUNDLE > /dev/null 2>&1
}
# a very long message made over frames, and a thousand before it scrolled through (demo=longchat); pictures that move among
# words (demo=movingwords); and one window on an iPhone, whatever the build says
said "a long message and a thousand before it" longchat "[ui] longchat ok" 120
said "pictures that move among words" movingwords "[ui] movingwords ok" 30
# work put off of some seconds, which holds no frame up, and a while of it with as much done on the main thread (demo=work)
said "work put off holds no frame up" work "[ui] work ok" 90
gap=$(grep -ao 'work off .*longest gap [0-9]*' "$log" | grep -oE '[0-9]+$')
if [ -n "$gap" ] && [ "$gap" -lt 500 ]; then ok "the longest gap between frames meanwhile: $gap ms"
else bad "the longest gap between frames meanwhile" "${gap:-none said} ms"; fi
said "work put off and work here at once" work "[ui] work stress ok" 60 --stress=20
said "an iPhone has one window" windows "[ui] windows ok: one window here" 30 --auto=1
xcrun simctl shutdown "$UDID" > /dev/null 2>&1

# the same build on an iPad, where its Info.plist (AppleApp.windows) lets it have several windows (demo=windows)
IPAD_NAME=everyui-ipad
UDID=$(xcrun simctl list devices available | grep "$IPAD_NAME (" | head -n 1 | grep -oE '[0-9A-F-]{36}')
[ -n "$UDID" ] || UDID=$(xcrun simctl create "$IPAD_NAME" \
  "$(xcrun simctl list devicetypes | grep -oE 'com.apple.CoreSimulator.SimDeviceType.iPad-Pro-11[^)]*' | tail -n 1)")
if [ -z "$UDID" ]; then bad "windows on an iPad" "no iPad simulator here"
else
  xcrun simctl boot "$UDID" > /dev/null 2>&1
  xcrun simctl bootstatus "$UDID" -b > /dev/null 2>&1
  xcrun simctl uninstall "$UDID" $BUNDLE > /dev/null 2>&1
  xcrun simctl install "$UDID" EveryUI.app
  said "windows on an iPad" windows "[ui] windows ok" 60 --auto=1
  grep -aq "one window here" "$log" && bad "a second window on an iPad" "it was not let have one"
  xcrun simctl shutdown "$UDID" > /dev/null 2>&1
fi

finish
