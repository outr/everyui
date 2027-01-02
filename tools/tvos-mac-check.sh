#!/usr/bin/env bash
# The Mac's half of tvos/macCheck (project/TvosMacCheck.scala): run ON the Mac, in the directory the check shipped,
#
#   src/                    the emitted app (tvos/emitSwift's out-swift: the Swift, the runtime, Info.plist, assets)
#   uitest/                 swift/uitest's XCTest UI tests
#   pincheck/               swift/pincheck: the checks of what is pinned and what is kept sealed, and their server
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
#   - servers held to a key (Network.origins) and what is kept sealed (SealedStore): swift/pincheck, a program of
#     PinRuntime.swift, RelayRuntime.swift and SealRuntime.swift alone, over its certificates and against two servers of
#     its own on this Mac's 127.0.0.1 (server.pl, macOS's perl); then in the app, demo=pinned (a call and a picture had, a
#     film with no sound played from a file and from HLS, and one refused) and demo=sealed twice, the second finding what
#     the first kept;
#   - signing in: demo=passkeys, whose three requests with options that cannot be asked with are refused, and why;
#   - the remote (demo=input): its arrows and its middle pressed by the UI test, and again once the platform's keyboard
#     has been up and gone; and swipes over its touch surface, told by the drive as XCTest has none (RemoteSwipe);
#   - VoiceOver (uiAccess, uiReaderFocus): demo=speech, its elements read through the accessibility tree by the UI
#     test (labels, traits, values), with VoiceOver off and then as it would be told (`--voiceover=heard`, which a
#     driven build takes for VoiceOver on, saying on its console what VoiceOver is given: no VoiceOver speaks on the
#     Mac), its names, hints and announcement read off the console in order; and under a dialog (uiReaderHidden:
#     `--dialog=1`), the parts it covers gone from the tree while it is up, and there again once its button is pressed.
# Each step prints "ok <what>" or "FAILED <what>: <why>"; the last line is "macCheck: <n> failed".
set -uo pipefail

# The newest Xcode on this Mac, whichever is its default (an Xcode older than the Mac's macOS cannot run a UI test);
# DEVELOPER_DIR names another
if [ -z "${DEVELOPER_DIR:-}" ]; then
  newest=$(for x in /Applications/Xcode*.app; do
    v=$(plutil -extract CFBundleShortVersionString raw "$x/Contents/Info.plist" 2> /dev/null) && echo "$v $x"
  done | sort -V | tail -1 | cut -d' ' -f2-)
  [ -n "$newest" ] && export DEVELOPER_DIR="$newest/Contents/Developer"
fi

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
finish() {
  [ -f "$LOGS/runner-hung" ] && bad "the UI tests" "Xcode's test runner never connected on this Mac; those after the first were not run"
  echo "macCheck: $FAILED failed"; exit $([ $FAILED = 0 ] && echo 0 || echo 1)
}

# The UI tests need the Mac's Developer mode: with it off each one hangs for minutes before the test runner gives up, so
# it is asked once, and where it is off each UI test fails at once, its reason in its log.
DEVMODE=on
if DevToolsSecurity -status 2>&1 | grep -qi disabled; then
  DEVMODE=off
  bad "the UI tests (the remote, Home, the app switcher, VoiceOver)" \
    "cannot run while this Mac's Developer mode is off (sudo DevToolsSecurity -enable); the steps that need them fail below"
fi
xctests() {
  if [ $DEVMODE = off ]; then echo "error: not run, Developer mode is off on this Mac"; return 1; fi
  if [ -f "$LOGS/runner-hung" ]; then
    echo "error: not run, Xcode's test runner hung in the first UI test on this Mac"; return 1
  fi
  local said="$LOGS/uitest-now.log" status
  $LOW xcodebuild test-without-building "$@" 2>&1 | tee "$said"
  status=${PIPESTATUS[0]}
  # (some six minutes each before it gives up: once is enough, and it is the Mac's fault and no test's)
  if grep -q "test runner hung before establishing connection" "$said"; then
    touch "$LOGS/runner-hung"   # (said as the check ends: what is printed here is a log's)
  fi
  return $status
}

SDK=appletvsimulator
SDK_VERSION=$(xcrun --sdk $SDK --show-sdk-version)
PLATFORM_DEV=$(xcrun --sdk $SDK --show-sdk-platform-path)/Developer
TARGET=arm64-apple-tvos15.0-simulator   # (the oldest an app of ours runs on: Info.plist)

# --- what is pinned and what is sealed: a program of their three runtime files alone, first, as it builds in seconds -----
PINS="$LOGS/pins"
mkdir -p "$PINS"
# <name> <the entries of its NSAppTransportSecurity>
pincheck_build() {
  cat > "$PINS/$1.plist" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
  <key>CFBundleIdentifier</key><string>com.outr.everyui.$1</string>
  <key>CFBundleExecutable</key><string>$1</string>
  <key>NSAppTransportSecurity</key><dict>$2</dict>
</dict></plist>
EOF
  $LOW xcrun -sdk $SDK swiftc -suppress-warnings -target "$TARGET" -Xlinker -sectcreate -Xlinker __TEXT \
    -Xlinker __info_plist -Xlinker "$PINS/$1.plist" src/PinRuntime.swift src/RelayRuntime.swift \
    src/SealRuntime.swift pincheck/main.swift pincheck/relay.swift -o "$PINS/$1" > "$LOGS/build-$1.log" 2>&1
  [ -x "$PINS/$1" ]
}
PINCHECK=0
if pincheck_build pincheck '<key>NSAllowsLocalNetworking</key><true/>' && pincheck_build pinplain ''; then
  PINCHECK=1
  ok "build: swift/pincheck"
else
  bad "build: swift/pincheck" "$(cat "$LOGS"/build-pin*.log | grep -E 'error:' | sort -u | head -n 5 | tr '\n' '|')"
fi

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
INPUTS=$( (cat src/*Runtime.swift src/App*.swift src/main.swift sim.xcent; echo "$OPT $TARGET $SDK_VERSION ${LINK[*]:-}"; \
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
  rsync -a --exclude '*.swift' --exclude Info.plist --exclude Assets.xcassets --exclude /extension src/ EveryUI.app/ && \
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
# (for 17.0, the oldest simulator Xcode 27 runs: xcodebuild refuses a bundle newer than its simulator)
$LOW xcrun -sdk $SDK swiftc -target arm64-apple-tvos17.0-simulator -F "$PLATFORM_DEV/Library/Frameworks" -I "$PLATFORM_DEV/usr/lib" \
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
for f in XCTestCore XCTAutomationSupport XCUnit XCTestSupport; do   # (XCUnit: not in Xcode 27)
  [ -d "$PLATFORM_DEV/Library/PrivateFrameworks/$f.framework" ] && \
    cp -R "$PLATFORM_DEV/Library/PrivateFrameworks/$f.framework" $R/Frameworks/
done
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
  [ "$demo" = net ] && args+=(--public=0)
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

# --- bytes in a `data:` address and JSON merged, as the Swift has them: demo=net's own checks, with no server ----------
if [ -f "$LOGS/demo-net.log" ]; then
  if grep -aqF "[ui] net done ok=5 fail=0" "$LOGS/demo-net.log"; then ok "demo net: a data: address, and JSON merged"
  else bad "demo net" "$(grep -a 'net .* FAIL\|net done' "$LOGS/demo-net.log" | tr '\n' '|')"; fi
fi

# --- the lifecycle: an address handed to another app, Home, the app switcher ---------------------------------------
# One UI test a step (the remote's presses), the app's console read after each: LifecycleDemo counts each away and
# resumed it hears, so each step must bring the next count.
uitest() {
  xctests -xctestrun uitest-build/EveryUIUITests.xctestrun -destination "id=$UDID" \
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

# --- servers held to a key, and what is kept sealed ---------------------------------------------------------------------
# swift/pincheck run as $1 of its programs with the rest: its lines "ok" and "FAILED" are this check's own, "note" passed on
pincheck() {
  local what=$1 program=$2 log="$LOGS/pincheck-$1.log" ended
  shift 2
  bounded 180 xcrun simctl spawn "$UDID" "$PINS/$program" "$@" > "$log" 2>&1
  ended=$?
  grep -aE '^(ok|FAILED|note) ' "$log"
  FAILED=$((FAILED + $(grep -ac '^FAILED ' "$log")))
  grep -aq '^pincheck: ' "$log" || bad "pincheck $what" "it ended early (exit $ended): $(tail -n 3 "$log" | tr '\n' '|')"
}
# The servers are stopped as the check ends, however it does
PIN_SERVERS=()
trap '[ ${#PIN_SERVERS[@]} = 0 ] || kill "${PIN_SERVERS[@]}" 2> /dev/null' EXIT
# A server of pincheck's named $1, with a certificate made for it: its port in $PORT, "" where it never listened
pin_server() {
  local at="$PINS/$1" said="$LOGS/pinserver-$1.log"
  PORT=""
  mkdir -p "$at"
  printf '[req]\ndistinguished_name=dn\nprompt=no\n[dn]\nCN=pincheck %s\n[ext]\n%s\n%s\n' "$1" \
    'subjectAltName=IP:127.0.0.1' 'extendedKeyUsage=serverAuth' > "$at/cert.cnf"
  openssl ecparam -name prime256v1 -genkey -noout -out "$at/key.pem" 2> "$said" && \
    openssl req -new -x509 -key "$at/key.pem" -config "$at/cert.cnf" -extensions ext -sha256 -days 30 \
      -out "$at/cert.pem" 2>> "$said" && \
    openssl x509 -in "$at/cert.pem" -outform DER -out "$at/cert.der" 2>> "$said" || return 1
  touch "$at/heard" "$at/port"
  perl pincheck/server.pl "$at/cert.pem" "$at/key.pem" "$at/heard" > "$at/port" 2>> "$said" &
  PIN_SERVERS+=($!)
  for _ in 1 2 3 4 5 6 7 8 9 10; do
    PORT=$(sed -n 's/^port //p' "$at/port")
    [ -n "$PORT" ] && return 0
    sleep 0.5
  done
  return 1
}
OURS=""
OTHER=""
pin_server ours && OURS=$PORT
[ -n "$OURS" ] && pin_server other && OTHER=$PORT
[ -n "$OTHER" ] || bad "pincheck's servers" "$(cat "$LOGS"/pinserver-*.log | tail -n 3 | tr '\n' '|')"
if [ $PINCHECK = 1 ]; then
  pincheck still pincheck "$HERE/pincheck/certs.txt"
  if [ -n "$OTHER" ]; then
    pincheck live pincheck live "$PINS/ours/cert.der" "$PINS/other/cert.der" "$OURS" "$OTHER" "$PINS/ours/heard" \
      "$PINS/other/heard"
    pincheck relay pincheck relay "$PINS/ours/cert.der" "$PINS/other/cert.der" "$OURS" "$OTHER" "$PINS/ours/heard" \
      "$PINS/other/heard"
    pincheck plain pinplain ats "$PINS/ours/cert.der" "$OURS"
  fi
fi
# <what> <log> <a line it must have>...: in order, with no trouble on the console
demo_said() {
  local what=$1 log=$2 missing trouble
  shift 2
  missing=$(in_order "$log" "$@")
  trouble=$(console_trouble "$log")
  if [ -n "$trouble" ]; then bad "$what" "$trouble"
  elif [ -n "$missing" ]; then
    bad "$what" "never logged \"$missing\": $(grep -aE 'pinned:|sealed:|passkeys:' "$log" | tail -n 6 | tr '\n' '|')"
  else ok "$what"; fi
}
if [ -n "$OURS" ]; then
  log="$LOGS/pinned.log"
  PIN=$(openssl x509 -in "$PINS/ours/cert.pem" -noout -pubkey | openssl pkey -pubin -outform DER | \
    openssl dgst -sha256 -binary | openssl base64 -A)
  launch "$log" --demo=pinned "--origin=https://127.0.0.1:$OURS" "--key=$PIN" --auth=old --fresh=new --strict=true \
    --call=/locked --picture=/picture.png --video=/media/film.mp4
  heard "$log" "[ui] pinned: call " 15
  heard "$log" "[ui] pinned: picture " 15
  if [ $EMBED = 1 ]; then heard "$log" "[ui] pinned: video ended" 25; else heard "$log" "[ui] pinned: video error" 5; fi
  demo_said "demo pinned: a call, once more after its 401" "$log" "[ui] pinned: pins true" \
    "[ui] pinned: asked for new headers" "[ui] pinned: call 200"
  demo_said "demo pinned: a picture" "$log" "[ui] pinned: picture ok"
  if [ $EMBED = 1 ]; then
    # (the demo is muted, and the film has no sound)
    demo_said "demo pinned: a film played" "$log" "[ui] pinned: video ready" "[ui] pinned: video ended"
    grep -q '^/media/film.mp4 old' "$PINS/ours/heard" || bad "demo pinned: a film played" "not asked for with its headers"
    # (the app before it ended first: launched over a running one, VLC's decoder can be given no pictures by the
    # simulator, for a film from anywhere, and the film never ends)
    bounded 30 xcrun simctl terminate "$UDID" $BUNDLE > /dev/null 2>&1
    sleep 1
    log="$LOGS/pinned-hls.log"
    launch "$log" --demo=pinned "--origin=https://127.0.0.1:$OURS" "--key=$PIN" --auth=old --session=new --strict=true \
      --call=/ok --reach=/media/ --video=/media/film.m3u8
    heard "$log" "[ui] pinned: video ended" 30
    demo_said "demo pinned: a film played from HLS" "$log" "[ui] pinned: video ready" "[ui] pinned: video ended"
    grep -q '^/media/film0.ts new' "$PINS/ours/heard" || \
      bad "demo pinned: a film played from HLS" "its segment not asked for with its own headers"
    bounded 30 xcrun simctl terminate "$UDID" $BUNDLE > /dev/null 2>&1
    sleep 1
    log="$LOGS/pinned-refused.log"
    launch "$log" --demo=pinned "--origin=https://127.0.0.1:$OURS" "--key=$PIN" --auth=old --strict=true --call=/ok \
      --video=/locked
    heard "$log" "[ui] pinned: video error" 20
    demo_said "demo pinned: a video refused" "$log" "[ui] pinned: video error (answered with status 401)"
  else
    demo_said "demo pinned: a video refused" "$log" "[ui] pinned: video error (it cannot be pinned here)"
    grep -q '^/media/' "$PINS/ours/heard" && bad "demo pinned: a video refused" "the server was asked for it"
  fi
  bounded 30 xcrun simctl terminate "$UDID" $BUNDLE > /dev/null 2>&1
  sleep 1
fi
for run in first second; do
  log="$LOGS/sealed-$run.log"
  launch "$log" --demo=sealed
  heard "$log" "[ui] sealed: written" 20
  steps=("[ui] sealed: small ok" "[ui] sealed: large ok" "[ui] sealed: ids ok" "[ui] sealed: none ok" \
    "[ui] sealed: deleted ok" "[ui] sealed: other key ok" "[ui] sealed: written ok")
  [ $run = second ] && steps=("[ui] sealed: kept ok" "${steps[@]}")
  demo_said "demo sealed, its $run launch" "$log" "[ui] sealed: kind Os" "${steps[@]}"
  bounded 30 xcrun simctl terminate "$UDID" $BUNDLE > /dev/null 2>&1
  sleep 1
done

# --- passkeys: options that cannot be asked with are refused, with their reasons, before the system is asked --------------
log="$LOGS/passkeys.log"
launch "$log" --demo=passkeys
heard "$log" "[ui] passkeys: refused no key it has" 20
demo_said "demo passkeys: what is refused" "$log" "[ui] passkeys: supported true signin false" \
  "[ui] passkeys: refused no site ok" "[ui] passkeys: refused no JSON ok" "[ui] passkeys: refused no key it has ok"
bounded 30 xcrun simctl terminate "$UDID" $BUNDLE > /dev/null 2>&1
sleep 1

# --- the remote: its arrows and its middle pressed (XCUIRemote), before and after the platform's keyboard has been up ---
log="$LOGS/remote.log"
touch "$LOGS/mark"
launch "$log" --demo=input --edit=1 --drive=47990
heard "$log" "[ui] focus=a" 15
xctestrun 0
xctests -xctestrun uitest-build/EveryUIUITests.xctestrun -destination "id=$UDID" \
  -only-testing:EveryUIUITests/EveryUIUITests/testRemote > "$LOGS/uitest-remote.log" 2>&1
tested=$?
missing=$(in_order "$log" "[ui] focus=a" "[ui] focus=b" "[ui] click=b" "[ui] focus=c" "[ui] click=c")
if [ -n "$missing" ]; then bad "remote: arrows and select" "never logged \"$missing\""
elif [ $tested != 0 ]; then bad "remote: arrows and select" "the UI test failed ($LOGS/uitest-remote.log)"
else ok "remote: arrows and select"; fi
missing=$(in_order "$log" "[ui] click=c" "[ui] focus=b" "[ui] focus=a" "[ui] click=a")
if [ -n "$missing" ]; then bad "remote: after the platform's keyboard" "never logged \"$missing\""
else ok "remote: after the platform's keyboard"; fi
# (Menu closed the keyboard's dialog: heard by the app as well, it would go back a page behind it)
if grep -q "Back left to the platform" "$log"; then bad "remote: Menu on the keyboard's dialog" "the app behind it heard it too"
else ok "remote: Menu on the keyboard's dialog is the dialog's alone"; fi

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

# --- a screen laid out 540 tall, as every other TV's (AppleApp.tvHeight), and in its own points without it --------------
for tall in 540 0; do
  log="$LOGS/tv-height-$tall.log"
  touch "$LOGS/mark"
  launch "$log" --demo=tv "--tv-height=$tall" --drive=47990
  [ $tall = 540 ] && want="[ui] tv: screen 960x540 at 2" || want="[ui] tv: screen 1920x1080 at 1"
  heard "$log" "$want" 15
  printf 'key Down\n' | nc -w 2 127.0.0.1 47990 > /dev/null 2>&1
  sleep 1
  missing=$(in_order "$log" "$want" "[ui] tv: focus" "[ui] tv: focus")
  trouble=$(console_trouble "$log")
  crash=$(crashes "$LOGS/mark" | head -n 1)
  if [ -n "$crash" ]; then bad "screen height $tall" "crashed ($crash)"
  elif [ -n "$trouble" ]; then bad "screen height $tall" "$trouble"
  elif [ -n "$missing" ]; then bad "screen height $tall" "never logged \"$missing\": $(grep -a 'tv: screen' "$log" | head -n 1)"
  else ok "screen height $tall: ${want#*tv: }, and the remote moves the focus"; fi
  xcrun simctl terminate "$UDID" $BUNDLE > /dev/null 2>&1
done

# --- work put off (Platform.offThread) of some seconds: what it makes is right, and the frames go on (demo=work) --------
log="$LOGS/work.log"
touch "$LOGS/mark"
launch "$log" --demo=work
heard "$log" "[ui] work ok" 90
trouble=$(console_trouble "$log")
crash=$(crashes "$LOGS/mark" | head -n 1)
if [ -n "$crash" ]; then bad "work put off" "crashed ($crash)"
elif [ -n "$trouble" ]; then bad "work put off" "$trouble"
elif ! grep -aqF "[ui] work ok" "$log"; then bad "work put off" "never ok: $(grep -a '\[ui\] work' "$log" | tail -n 1)"
else ok "work put off: $(grep -ao 'work off .*' "$log" | head -n 1 | tr -d '\r')"; fi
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
  xctests -xctestrun uitest-build/EveryUIUITests.xctestrun -destination "id=$UDID" \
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
xctests -xctestrun uitest-build/EveryUIUITests.xctestrun -destination "id=$UDID" \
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
