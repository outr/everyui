#!/usr/bin/env bash
# The Mac's half of tvos/macCheck (project/TvosMacCheck.scala): run ON the Mac, in the directory the check shipped,
#
#   src/                    the emitted app (tvos/emitSwift's out-swift: the Swift, the runtime, Info.plist, assets)
#   uitest/                 swift/uitest's XCTest UI tests
#   tvos-mac-check.sh       this
#   vlckit.sh               tools/vlckit.sh
#
# with Xcode's command line tools only (swiftc, actool, simctl, xcodebuild), at low priority, and a headless
# simulator of its own ("everyui-check", an Apple TV 4K at 1080p, made once and booted without Simulator.app), so
# nothing opens on the Mac's screen. Everything stays under this directory, VLCKit's download in ../vlckit.
#
#   bash tvos-mac-check.sh <seconds> <demo>...    ("default": the example with no demo named)
#
# It builds the app as tools/tvos-run.sh does (swiftc -O, the app linked with TVVLCKit where it plays), and a UI test
# runner from uitest/ (XCTest's XCTRunner, the test bundle in its PlugIns, an .xctestrun naming both: no Xcode project),
# then on the simulator:
#   - each demo launched (`--demo=<name>`), left `seconds` to run, and its console read: it fails on "[error]", on a
#     crash (the app gone before it was stopped, a crash report, a signal noted by the runtime), or where it never
#     drew its root;
#   - an Apple TV's fields still the platform's keyboard's: demo=fields says `nativeInput` is false there;
#   - the lifecycle (uiOnLifecycle; LifecycleDemo logs each away and resumed): the app hands an address to another
#     app (`--open=App-prefs:`, Platform.openUrl: Settings comes in front) and is brought back (simctl launch), then
#     the UI test presses the TV button (Home) and comes back, and opens the app switcher and comes back;
#   - the remote (demo=input): its arrows and its middle pressed by the UI test, and again once the platform's keyboard
#     has been up and gone; and swipes over its touch surface, told by the drive as XCTest has none (RemoteSwipe);
#   - VoiceOver (uiAccess, uiReaderFocus): demo=speech, its elements read through the accessibility tree by the UI
#     test (labels, traits, values), with VoiceOver off and then as it would be told (`--voiceover=heard`, which a
#     driven build takes for VoiceOver on, saying on its console what VoiceOver is given: no VoiceOver speaks on the
#     Mac), its names, hints and announcement read off the console in order; and under a dialog (uiReaderHidden:
#     `--dialog=1`), the parts it covers gone from the tree while it is up, and there again once its button is pressed.
# Each step prints "ok <what>" or "FAILED <what>: <why>"; the last line is "macCheck: <n> failed".
set -uo pipefail

SECONDS_EACH=${1:-15}
shift || true
DEMOS=("$@")
HERE=$(pwd)
BUNDLE=com.outr.everyui
SIM_NAME=everyui-check
SIM_TYPE=com.apple.CoreSimulator.SimDeviceType.Apple-TV-4K-3rd-generation-1080p
OPT=${EVERYUI_SWIFT_OPT:--O}
LOW="nice -n 15"
FAILED=0
LOGS="$HERE/logs"
rm -rf "$LOGS"
mkdir -p "$LOGS"

ok() { echo "ok     $1"; }
bad() { echo "FAILED $1: $2"; FAILED=$((FAILED + 1)); }
finish() { echo "macCheck: $FAILED failed"; exit $([ $FAILED = 0 ] && echo 0 || echo 1); }

SDK=appletvsimulator
SDK_VERSION=$(xcrun --sdk $SDK --show-sdk-version)
PLATFORM_DEV=$(xcrun --sdk $SDK --show-sdk-platform-path)/Developer
TARGET=arm64-apple-tvos$SDK_VERSION-simulator

# --- the app ------------------------------------------------------------------------------------------------------
LINK=()
EMBED=0
if grep -q 'uiMedia(' src/App*.swift; then
  if XCF=$(VLCKIT_DIR="$HERE/../vlckit" bash vlckit.sh tvos 2> "$LOGS/vlckit.log"); then
    ok "vlckit: $XCF"
    SLICE=tvos-arm64_x86_64-simulator
    LINK=(-F "$XCF/$SLICE" -framework TVVLCKit -Xlinker -rpath -Xlinker @executable_path/Frameworks)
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
# the binary is compiled again only where the Swift, the options or Xcode changed since the last build that passed
# (an -O build of the example takes some 20 minutes at low priority)
INPUTS=$( (cat src/*Runtime.swift src/App*.swift src/main.swift sim.xcent; echo "$OPT $SDK_VERSION ${LINK[*]:-}"; \
  xcodebuild -version) | shasum -a 256 | cut -d' ' -f1)
if [ -x built/EveryUI ] && [ "$(cat built/inputs 2> /dev/null)" = "$INPUTS" ]; then
  reused=", the last build's binary: nothing changed"
else
  reused=""
  rm -rf built && mkdir -p built
  $LOW xcrun -sdk $SDK swiftc $OPT -j4 -suppress-warnings -D EVERYUI_DRIVE -target "$TARGET" \
    -framework UIKit -framework CoreText -framework QuartzCore \
    -Xlinker -sectcreate -Xlinker __TEXT -Xlinker __entitlements -Xlinker sim.xcent \
    ${LINK[@]+"${LINK[@]}"} src/*Runtime.swift src/App*.swift src/main.swift \
    -o built/EveryUI > "$LOGS/build.log" 2>&1
  if [ ! -x built/EveryUI ]; then
    bad "build (swiftc $OPT, tvOS $SDK_VERSION simulator)" "$(grep -c 'error:' "$LOGS/build.log") error(s)"
    grep -E 'error:' "$LOGS/build.log" | sort -u | head -n 40 | sed 's/^/       /'
    finish
  fi
  echo "$INPUTS" > built/inputs
fi
rm -rf EveryUI.app && mkdir -p EveryUI.app && cp built/EveryUI EveryUI.app/
cp src/Info.plist EveryUI.app/ && \
  rsync -a --exclude '*.swift' --exclude Info.plist --exclude Assets.xcassets src/ EveryUI.app/ && \
  plutil -replace UIDeviceFamily -json '[3]' EveryUI.app/Info.plist && \
  xcrun actool src/Assets.xcassets --compile EveryUI.app --platform $SDK --target-device tv \
    --minimum-deployment-target 15.0 --app-icon 'App Icon & Top Shelf Image' \
    --output-partial-info-plist icons.plist > "$LOGS/actool.log" 2>&1 && \
  /usr/libexec/PlistBuddy -c 'Merge icons.plist' EveryUI.app/Info.plist > /dev/null
if [ $EMBED = 1 ]; then
  B=EveryUI.app/Frameworks/TVVLCKit.framework
  mkdir -p EveryUI.app/Frameworks && cp -R "$XCF/$SLICE/TVVLCKit.framework" EveryUI.app/Frameworks/ && \
    rm -rf $B/Headers $B/PrivateHeaders $B/Modules
  if otool -l $B/TVVLCKit | grep -q __LLVM; then xcrun bitcode_strip -r $B/TVVLCKit -o $B/TVVLCKit; fi
  lipo $B/TVVLCKit -thin arm64 -output $B/TVVLCKit.thin 2> /dev/null && mv $B/TVVLCKit.thin $B/TVVLCKit
  codesign --force --sign - $B > /dev/null 2>&1
fi
codesign --force --sign - EveryUI.app > /dev/null 2>&1
if [ -f EveryUI.app/Info.plist ] && codesign -v EveryUI.app 2> /dev/null; then
  ok "build: EveryUI.app (swiftc $OPT, tvOS $SDK_VERSION simulator, $(( $(date +%s) - started )) s$([ $EMBED = 1 ] && echo ', TVVLCKit')$reused)"
else
  bad "bundle" "EveryUI.app is not complete"
  finish
fi

# --- the UI test runner: XCTRunner with the test bundle in its PlugIns, and an .xctestrun naming both -----------------
R=uitest-build/EveryUIUITests-Runner.app
T=$R/PlugIns/EveryUIUITests.xctest
rm -rf uitest-build && mkdir -p uitest-build
cp -R "$PLATFORM_DEV/Library/Xcode/Agents/XCTRunner.app" $R
plutil -replace CFBundleIdentifier -string $BUNDLE.uitests.xctrunner $R/Info.plist
plutil -replace CFBundleExecutable -string XCTRunner $R/Info.plist
plutil -replace CFBundleName -string EveryUIUITests-Runner $R/Info.plist
mkdir -p $T $R/Frameworks
$LOW xcrun -sdk $SDK swiftc -target "$TARGET" -F "$PLATFORM_DEV/Library/Frameworks" -I "$PLATFORM_DEV/usr/lib" \
  -L "$PLATFORM_DEV/usr/lib" -module-name EveryUIUITests -parse-as-library -emit-library -Xlinker -bundle \
  -Xlinker -rpath -Xlinker @executable_path/Frameworks -framework XCTest \
  uitest/*.swift -o $T/EveryUIUITests > "$LOGS/uitest-build.log" 2>&1
if [ ! -f $T/EveryUIUITests ]; then
  bad "build: the UI tests" "$(grep -E 'error:' "$LOGS/uitest-build.log" | head -n 5 | tr '\n' ' ')"
  finish
fi
plutil -create xml1 $T/Info.plist
plutil -insert CFBundleExecutable -string EveryUIUITests $T/Info.plist
plutil -insert CFBundleIdentifier -string $BUNDLE.uitests $T/Info.plist
plutil -insert CFBundlePackageType -string BNDL $T/Info.plist
plutil -insert CFBundleName -string EveryUIUITests $T/Info.plist
plutil -insert CFBundleSupportedPlatforms -json '["AppleTVSimulator"]' $T/Info.plist
for f in XCTest XCUIAutomation Testing _Testing_Foundation; do cp -R "$PLATFORM_DEV/Library/Frameworks/$f.framework" $R/Frameworks/; done
for f in XCTestCore XCTAutomationSupport XCUnit XCTestSupport; do cp -R "$PLATFORM_DEV/Library/PrivateFrameworks/$f.framework" $R/Frameworks/; done
cp "$PLATFORM_DEV/usr/lib/libXCTestSwiftSupport.dylib" $R/Frameworks/
codesign --force --sign - $T > /dev/null 2>&1
for f in $R/Frameworks/*; do codesign --force --sign - "$f" > /dev/null 2>&1; done
codesign --force --sign - --entitlements $R/RunnerEntitlements.plist $R > /dev/null 2>&1
# the tests run with the environment named here; EVERYUI_VOICEOVER=1 for the run as VoiceOver would be told
xctestrun() {
  cat > uitest-build/EveryUIUITests.xctestrun <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>EveryUIUITests</key>
  <dict>
    <key>TestHostPath</key><string>__TESTROOT__/EveryUIUITests-Runner.app</string>
    <key>TestBundlePath</key><string>__TESTHOST__/PlugIns/EveryUIUITests.xctest</string>
    <key>IsUITestBundle</key><true/>
    <key>IsXCTRunnerHostedTestBundle</key><true/>
    <key>UITargetAppPath</key><string>__TESTROOT__/EveryUIUITests-Runner.app</string>
    <key>TestingEnvironmentVariables</key>
    <dict>
      <key>DYLD_FRAMEWORK_PATH</key><string>__PLATFORMS__/AppleTVSimulator.platform/Developer/Library/Frameworks</string>
      <key>DYLD_LIBRARY_PATH</key><string>__PLATFORMS__/AppleTVSimulator.platform/Developer/usr/lib</string>
      <key>EVERYUI_VOICEOVER</key><string>$1</string>
    </dict>
  </dict>
</dict>
</plist>
EOF
}
ok "build: the UI test runner (XCTest, $(ls uitest/*.swift | wc -l | tr -d ' ') file(s))"

# --- the simulator: its own, headless ------------------------------------------------------------------------------
RUNTIME=$(xcrun simctl list runtimes | grep -oE 'com\.apple\.CoreSimulator\.SimRuntime\.tvOS-[0-9-]+' | tail -n 1)
UDID=$(xcrun simctl list devices | grep -F "    $SIM_NAME (" | grep -oE '[0-9A-F-]{36}' | head -n 1)
[ -n "$UDID" ] || UDID=$(xcrun simctl create $SIM_NAME $SIM_TYPE "$RUNTIME" 2> "$LOGS/sim.log")
if [ -z "$UDID" ]; then bad simulator "could not make one ($(cat "$LOGS/sim.log"))"; finish; fi
xcrun simctl boot "$UDID" > /dev/null 2>&1
xcrun simctl bootstatus "$UDID" -b > /dev/null 2>&1
if ! xcrun simctl list devices | grep -F "$UDID" | grep -q Booted; then bad simulator "$UDID would not boot"; finish; fi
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
# `$@` run for at most `seconds` (macOS has no `timeout`: perl's alarm ends it), its status 142 where it was ended. A
# simctl call can wait without end on a busy simulator (a macCheck sat an hour on demo=bench after `ok demo hello`, the
# app still running), which is then a step failed and named (`hung`), and the demos after it still run.
bounded() {
  local seconds=$1; shift
  perl -e 'alarm shift; exec @ARGV or exit 127' "$seconds" "$@"
}
# Whether the app is running on the simulator (the list read whole first: `grep -q` ending the pipe early fails it
# under pipefail, as the list is cut short); `hung` said where the list never came
running() {
  local listed
  listed=$(bounded 30 xcrun simctl spawn "$UDID" launchctl list 2> /dev/null)
  [ $? = 142 ] && hung="simctl spawn launchctl list did not return in 30 s"
  grep -q "UIKitApplication:$BUNDLE\[" <<< "$listed"
}
# Crash reports of the app's newer than the marker file
crashes() { find "$REPORTS" -maxdepth 1 -name 'EveryUI*' -newer "$1" 2> /dev/null; }
# What is wrong with a console: an error the runtime reported, a crash it noted, or no root drawn
console_trouble() {
  local log=$1
  if grep -aq '^\[error\]' "$log"; then grep -a '^\[error\]' "$log" | head -n 1
  elif grep -aqE 'the app ended on signal|Fatal error|fatal error' "$log"; then grep -aE 'the app ended on|atal error' "$log" | head -n 1
  elif ! grep -aq '\[ui\] root ' "$log"; then echo "never drew its root: $(tail -n 3 "$log" | tr '\n' '|')"
  fi
}
# Whether `log` has each of the lines after the first, in order (others between them)
in_order() {
  local log=$1; shift
  local from=1 at
  for want in "$@"; do
    at=$(tail -n +$from "$log" | grep -anF -- "$want" | head -n 1 | cut -d: -f1)
    if [ -z "$at" ]; then echo "$want"; return 1; fi
    from=$((from + at))
  done
  return 0
}

# --- the demos -----------------------------------------------------------------------------------------------------
for demo in "${DEMOS[@]}"; do
  name=$demo
  log="$LOGS/demo-$name.log"
  args=()
  [ "$demo" != default ] && args=("--demo=$demo")
  touch "$LOGS/mark"
  launch "$log" ${args[@]+"${args[@]}"}
  sleep "$SECONDS_EACH"
  hung=""
  alive=1
  running || alive=0
  bounded 30 xcrun simctl terminate "$UDID" $BUNDLE > /dev/null 2>&1
  [ $? = 142 ] && hung="simctl terminate did not return in 30 s"
  sleep 1
  trouble=$(console_trouble "$log")
  crash=$(crashes "$LOGS/mark" | head -n 1)
  if [ -n "$hung" ]; then bad "demo $name" "$hung (alive $alive): $(tail -n 2 "$log" | tr '\n' '|')"
  elif [ -n "$crash" ]; then bad "demo $name" "crashed ($crash)"; cp "$crash" "$LOGS/" 2> /dev/null
  elif [ $alive = 0 ]; then bad "demo $name" "the app was gone before it was stopped: $(tail -n 2 "$log" | tr '\n' '|')"
  elif [ -n "$trouble" ]; then bad "demo $name" "$trouble"
  else ok "demo $name"; fi
done

# --- an Apple TV has no field of its own: demo=fields says so as it starts (Platform.nativeInput false, its fields
# asking the platform's keyboard for their words), where it ran among the demos; an iPhone's are tvos/iosInputCheck's
if [ -f "$LOGS/demo-fields.log" ]; then
  if grep -aqF "[ui] fields: native false on TvOS" "$LOGS/demo-fields.log"; then
    ok "Apple TV: no field of its own (nativeInput false), the platform's keyboard asked instead"
  else
    bad "Apple TV: no field of its own" \
      "demo=fields never said \"native false on TvOS\": $(grep -a 'fields:' "$LOGS/demo-fields.log" | head -n 1)"
  fi
fi

# --- the lifecycle: an address handed to another app, Home, the app switcher ---------------------------------------
# One UI test a step (the remote's presses), the app's console read after each: LifecycleDemo counts each away and
# resumed it hears, so each step must bring the next count.
uitest() {
  $LOW xcodebuild test-without-building -xctestrun uitest-build/EveryUIUITests.xctestrun -destination "id=$UDID" \
    -only-testing:EveryUIUITests/EveryUIUITests/$1 >> "$LOGS/uitest-lifecycle.log" 2>&1
}
# Whether `log` came to have `line` within `seconds`
heard() {
  local log=$1 line=$2 end=$(( $(date +%s) + $3 ))
  while [ "$(date +%s)" -le $end ]; do grep -aqF -- "$line" "$log" && return 0; sleep 1; done
  return 1
}
log="$LOGS/lifecycle.log"
: > "$LOGS/uitest-lifecycle.log"
xctestrun 0
touch "$LOGS/mark"
launch "$log" --demo=lifecycle --open=App-prefs:
# two seconds in it hands Settings an address, and Settings comes in front; then it is opened again
if heard "$log" "[ui] lifecycle: opened App-prefs: true" 15 && heard "$log" "[ui] lifecycle: away 1" 5; then
  xcrun simctl launch "$UDID" $BUNDLE > /dev/null 2>&1
  if heard "$log" "[ui] lifecycle: resumed 1" 15; then ok "lifecycle: an address handed to Settings and back (away 1, resumed 1)"
  else bad "lifecycle: an address handed to Settings and back" "never resumed once Settings had it"; fi
else
  bad "lifecycle: an address handed to Settings" "$(grep -a 'lifecycle\|openUrl' "$log" | tail -n 3 | tr '\n' '|')"
fi
sleep 2
uitest testHome
if heard "$log" "[ui] lifecycle: away 2" 15; then
  uitest testBack
  if heard "$log" "[ui] lifecycle: resumed 2" 15; then ok "lifecycle: Home and back (away 2, resumed 2)"
  else bad "lifecycle: back from Home" "never resumed"; fi
else bad "lifecycle: Home" "the app never went away ($(grep -a 'lifecycle' "$log" | tail -n 1))"; fi
sleep 2
uitest testSwitcher
if heard "$log" "[ui] lifecycle: away 3" 15; then
  xcrun simctl io "$UDID" screenshot "$LOGS/switcher.png" > /dev/null 2>&1
  uitest testBack
  if heard "$log" "[ui] lifecycle: resumed 3" 15; then ok "lifecycle: the app switcher and back (away 3, resumed 3)"
  else bad "lifecycle: back from the app switcher" "never resumed"; fi
else bad "lifecycle: the app switcher" "the app never went away ($(grep -a 'lifecycle' "$log" | tail -n 1))"; fi
sleep 1
trouble=$(console_trouble "$log")
crash=$(crashes "$LOGS/mark" | head -n 1)
[ -n "$crash" ] && bad lifecycle "crashed ($crash)"
[ -n "$trouble" ] && bad lifecycle "$trouble"
grep -aq ' failed (' "$LOGS/uitest-lifecycle.log" && bad lifecycle "a UI test step failed ($LOGS/uitest-lifecycle.log)"
xcrun simctl terminate "$UDID" $BUNDLE > /dev/null 2>&1

# --- the remote: its arrows and its middle pressed (XCUIRemote), before and after the platform's keyboard has been up ---
log="$LOGS/remote.log"
touch "$LOGS/mark"
launch "$log" --demo=input --edit=1 --drive=47990
heard "$log" "[ui] focus=a" 15
xctestrun 0
$LOW xcodebuild test-without-building -xctestrun uitest-build/EveryUIUITests.xctestrun -destination "id=$UDID" \
  -only-testing:EveryUIUITests/EveryUIUITests/testRemote > "$LOGS/uitest-remote.log" 2>&1
tested=$?
missing=$(in_order "$log" "[ui] focus=a" "[ui] focus=b" "[ui] click=b" "[ui] focus=c" "[ui] click=c")
if [ -n "$missing" ]; then bad "remote: arrows and select" "never logged \"$missing\""
elif [ $tested != 0 ]; then bad "remote: arrows and select" "the UI test failed ($LOGS/uitest-remote.log)"
else ok "remote: arrows and select"; fi
missing=$(in_order "$log" "[ui] click=c" "[ui] focus=b" "[ui] focus=a" "[ui] click=a")
if [ -n "$missing" ]; then bad "remote: after the platform's keyboard" "never logged \"$missing\""
else ok "remote: after the platform's keyboard"; fi

# --- the remote's touch surface (RemoteSwipe): XCUIRemote has no swipe, so a gesture's way over it is told by the drive:
# half the surface to the right (two arrows), a short quick flick back (one, and one more it goes on by), a short slow
# one down (one arrow, no box there) and a slide too short to be meant (none)
at=$(wc -l < "$log")
for line in "swipe 480 540 1440 540 300" "swipe 1400 540 920 540 40" "swipe 960 200 960 380 300" "swipe 960 540 1160 540 100"; do
  printf '%s\n' "$line" | nc -w 2 127.0.0.1 47990 >> "$LOGS/remote-swipes.log" 2>&1
  sleep 1
done
went=$(tail -n +$((at + 1)) "$log" | grep -aoE 'focus=[abc]' | tr '\n' ' ')
if [ "$went" = "focus=b focus=c focus=b focus=a " ]; then ok "remote: swipes"
else bad "remote: swipes" "the focus went \"$went\" ($(tail -n 1 "$LOGS/remote-swipes.log"))"; fi
trouble=$(console_trouble "$log")
crash=$(crashes "$LOGS/mark" | head -n 1)
[ -n "$crash" ] && bad remote "crashed ($crash)"
[ -n "$trouble" ] && bad remote "$trouble"
xcrun simctl terminate "$UDID" $BUNDLE > /dev/null 2>&1

# --- VoiceOver: what the accessibility tree reads of demo=speech, and what VoiceOver is given as the focus moves ------
# Off, the views' labels, traits and values (uiAccess); then as VoiceOver would have it (`--voiceover=heard`, a driven
# build's: the app takes VoiceOver to be on and says on its console what it is given, so no VoiceOver speaks on the
# Mac), the names, hints and announcement uiReaderFocus and uiAnnounce give it, read on the console and in the tree.
for vo in off heard; do
  log="$LOGS/speech-voiceover-$vo.log"
  touch "$LOGS/mark"
  if [ $vo = off ]; then launch "$log" --demo=speech; else launch "$log" --demo=speech --voiceover=heard; fi
  sleep 2
  xctestrun $([ $vo = heard ] && echo 1 || echo 0)
  $LOW xcodebuild test-without-building -xctestrun uitest-build/EveryUIUITests.xctestrun -destination "id=$UDID" \
    -only-testing:EveryUIUITests/EveryUIUITests/testSpeech > "$LOGS/uitest-speech-$vo.log" 2>&1
  tested=$?
  xcrun simctl terminate "$UDID" $BUNDLE > /dev/null 2>&1
  sleep 1
  what="VoiceOver $vo: demo=speech's labels, traits and values"
  missing=""
  if [ $vo = heard ]; then
    what="VoiceOver heard: demo=speech's names, hints, traits and announcement"
    missing=$(in_order "$log" "[voiceover] focus Speech check" "[voiceover] focus Save | Saves your changes" \
      "[voiceover] focus Remember me" "[voiceover] focus Volume" "[voiceover] announce Saved" "[ui] speech done")
  elif grep -aq '^\[voiceover\]' "$log"; then missing="nothing given to VoiceOver while it is off"
  fi
  trouble=$(console_trouble "$log")
  crash=$(crashes "$LOGS/mark" | head -n 1)
  if [ -n "$crash" ]; then bad "$what" "crashed ($crash)"
  elif [ -n "$trouble" ]; then bad "$what" "$trouble"
  elif [ -n "$missing" ]; then bad "$what" "never logged \"$missing\""
  elif [ $tested != 0 ]; then
    bad "$what" "$(grep -aE 'error:' "$LOGS/uitest-speech-$vo.log" | sed 's/.*error: //' | head -n 4 | tr '\n' '|')"
  else ok "$what ($(grep -ac '^\[uitest\] .*: ' "$LOGS/uitest-speech-$vo.log") traits read)"; fi
done

# --- VoiceOver under a dialog: what a dialog covers is hidden from it (uiReaderHidden) ---------------------------------
# demo=speech with `dialog=1`: a dialog goes up over its parts once the focus walk is done; the UI test reads the tree
# with it up (its button there, none of the parts under it) and again once its button is pressed and it is down.
log="$LOGS/speech-dialog.log"
touch "$LOGS/mark"
launch "$log" --demo=speech --dialog=1
sleep 2
xctestrun 0
$LOW xcodebuild test-without-building -xctestrun uitest-build/EveryUIUITests.xctestrun -destination "id=$UDID" \
  -only-testing:EveryUIUITests/EveryUIUITests/testSpeechDialog > "$LOGS/uitest-speech-dialog.log" 2>&1
tested=$?
xcrun simctl terminate "$UDID" $BUNDLE > /dev/null 2>&1
sleep 1
what="VoiceOver under a dialog: what it covers hidden (uiReaderHidden), read again once it is down"
missing=$(in_order "$log" "[ui] speech dialog up" "[ui] speech dialog down")
trouble=$(console_trouble "$log")
crash=$(crashes "$LOGS/mark" | head -n 1)
if [ -n "$crash" ]; then bad "$what" "crashed ($crash)"
elif [ -n "$trouble" ]; then bad "$what" "$trouble"
elif [ -n "$missing" ]; then bad "$what" "never logged \"$missing\""
elif [ $tested != 0 ]; then
  bad "$what" "$(grep -aE 'error:' "$LOGS/uitest-speech-dialog.log" | sed 's/.*error: //' | head -n 4 | tr '\n' '|')"
elif ! grep -aq '^\[uitest\] covered hidden' "$LOGS/uitest-speech-dialog.log" || \
     ! grep -aq '^\[uitest\] uncovered read' "$LOGS/uitest-speech-dialog.log"; then bad "$what" "the UI test did not get through"
else ok "$what"; fi

finish
