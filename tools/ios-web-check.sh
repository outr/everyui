#!/usr/bin/env bash
# The Mac's half of tvos/iosWebCheck (project/IosWebCheck.scala): run ON the Mac, in the directory the check shipped,
#
#   src/                    the emitted app (tvos/emitSwift's out-swift: the Swift, the runtime, Info.plist, assets and
#                           the web view's pages, sandbox.html among them)
#   ios-web-check.sh        this
#   vlckit.sh               tools/vlckit.sh
#
# with Xcode's command line tools only (swiftc, actool, simctl), at low priority, and a headless iPhone simulator of its
# own ("everyui-ios-check", made once and booted without Simulator.app), so nothing opens on the Mac's screen.
# Everything stays under this directory, VLCKit's download in ../vlckit.
#
#   bash ios-web-check.sh <seconds>
#
# It builds the app for the iPhone simulator as tools/tvos-run.sh --ios does (swiftc -O, MobileVLCKit where it plays),
# reusing the last binary where nothing changed, and runs demo=webview's sandboxed page heard (`--hear=1`,
# hearSandboxed), which iOS frames in a document of EveryUI's own (WebFramed, `everyui-page://frame/<n>`) holding the
# page in an iframe whose sandbox is the app's flags (6c5730f8). The page says what it reached (`{sandboxProbe: …}`,
# web/sandbox.html), handed on by the framing document and logged as `webview heard …`; the app's own sandbox.html, and
# the same served as a page of the web on the Mac's 127.0.0.1 with a cookie (`--src=http://…`):
#   - with "allow-scripts" alone: its origin `null`, and its parent and its local and session storage blocked; the web
#     page's cookies blocked (SecurityError), the app's page's "" (WebKit keeps no cookies for `everyui-page:`);
#   - with "allow-same-origin" beside it: an origin of its address's (not `null`), and its parent still out of reach.
# Each step prints "ok <what>" or "FAILED <what>: <why>"; the last line is "iosWebCheck: <n> failed".
set -uo pipefail

# The newest Xcode on this Mac, whichever is its default (an Xcode older than the Mac's macOS cannot run a UI test);
# DEVELOPER_DIR names another
if [ -z "${DEVELOPER_DIR:-}" ]; then
  newest=$(for x in /Applications/Xcode*.app; do
    v=$(plutil -extract CFBundleShortVersionString raw "$x/Contents/Info.plist" 2> /dev/null) && echo "$v $x"
  done | sort -V | tail -1 | cut -d' ' -f2-)
  [ -n "$newest" ] && export DEVELOPER_DIR="$newest/Contents/Developer"
fi

SECONDS_EACH=${1:-60}
HERE=$(pwd)
BUNDLE=com.outr.everyui
SIM_NAME=everyui-ios-check
SIM_TYPE=com.apple.CoreSimulator.SimDeviceType.iPhone-17-Pro
OPT=${EVERYUI_SWIFT_OPT:--O}
LOW="nice -n 15"
FAILED=0
LOGS="$HERE/logs"
rm -rf "$LOGS"
mkdir -p "$LOGS"

ok() { echo "ok     $1"; }
bad() { echo "FAILED $1: $2"; FAILED=$((FAILED + 1)); }
finish() { echo "iosWebCheck: $FAILED failed"; exit $([ $FAILED = 0 ] && echo 0 || echo 1); }

SDK=iphonesimulator
SDK_VERSION=$(xcrun --sdk $SDK --show-sdk-version)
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
# compiled again only where the Swift, the options or Xcode changed since the last build that passed
INPUTS=$( (cat src/*Runtime.swift src/App*.swift src/main.swift sim.xcent; echo "$OPT $TARGET $SDK_VERSION ${LINK[*]:-}"; \
  xcodebuild -version) | shasum -a 256 | cut -d' ' -f1)
if [ -x built/EveryUI ] && [ "$(cat built/inputs 2> /dev/null)" = "$INPUTS" ]; then
  reused=", the last build's binary: nothing changed"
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
if [ -f EveryUI.app/Info.plist ] && [ -f EveryUI.app/sandbox.html ] && codesign -v EveryUI.app 2> /dev/null; then
  ok "build: EveryUI.app (swiftc $OPT, iOS $SDK_VERSION simulator, $(( $(date +%s) - started )) s$([ $EMBED = 1 ] && echo ', MobileVLCKit')$reused)"
else
  bad "bundle" "EveryUI.app is not complete (its Info.plist, sandbox.html, its signature)"
  finish
fi

# --- the simulator: its own, headless ------------------------------------------------------------------------------
RUNTIME=$(xcrun simctl list runtimes | grep -oE 'com\.apple\.CoreSimulator\.SimRuntime\.iOS-[0-9-]+' | tail -n 1)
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
# Whether `log` came to have `line` within `seconds`
heard() {
  local log=$1 line=$2 end=$(( $(date +%s) + $3 ))
  while [ "$(date +%s)" -le $end ]; do grep -aqF -- "$line" "$log" && return 0; sleep 1; done
  return 1
}
crashes() { find "$REPORTS" -maxdepth 1 -name 'EveryUI*' -newer "$1" 2> /dev/null; }
# What the probe found (its `webview heard {"sandboxProbe":…}` line), and whether it has each of the fields after it
probe() { grep -a 'webview heard {"sandboxProbe"' "$1" | head -n 1; }
lacks() {
  local found=$1; shift
  for want in "$@"; do grep -qF -- "$want" <<< "$found" || { echo "$want"; return 0; }; done
  return 1
}

# A page of the web, for the cookies: sandbox.html served on the Mac's 127.0.0.1 (the simulator's too) with a cookie of
# its own, by perl, each connection in a process of its own: WebKit may open one it asks nothing on, and a server that
# took one at a time (nc) then never answered the page (the app's own pages are of `everyui-page:`, a scheme WebKit keeps
# no cookies for: `document.cookie` is "" there, sandboxed or not, which WebKit's "cookie-averse" documents answer before
# it looks at the origin)
PORT=$((18000 + $$ % 1000))
serve() {
  PORT=$PORT exec perl -MIO::Socket::INET -e '
    $SIG{CHLD} = "IGNORE"; $SIG{PIPE} = "IGNORE";
    open(my $f, "<", "src/sandbox.html") or die "no page: $!"; binmode $f; local $/; my $page = <$f>; $/ = "\n";
    my $s = IO::Socket::INET->new(LocalAddr => "127.0.0.1", LocalPort => $ENV{PORT}, Listen => 16, ReuseAddr => 1)
      or die "no server: $!";
    while (1) {
      my $c = $s->accept or next;
      if (fork) { close $c; next; }
      my $asked = 0;
      while (my $line = <$c>) { $asked = 1; last if $line =~ /^\r?\n$/; }
      print $c "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n",
        "Set-Cookie: everyui-sandbox-secret=seen; Path=/\r\nContent-Length: ", length($page), "\r\nConnection: close\r\n\r\n", $page if $asked;
      close $c;
      exit;
    }'
}
serve &
SERVER=$!
stop_server() { kill $SERVER 2> /dev/null; }
trap stop_server EXIT

# --- the sandboxed page: the app's own with allow-scripts alone, then with allow-same-origin; the web's with
# allow-scripts alone, then with allow-same-origin ---------------------------------------------------------------------
for run in own:scripts own:allow-scripts,allow-same-origin web:scripts web:allow-scripts,allow-same-origin; do
  where=${run%%:*}
  flags=${run#*:}
  log="$LOGS/webview-$where-$flags.log"
  args=(--demo=webview --sandbox=$flags --hear=1)
  [ $where = web ] && args+=(--src=http://127.0.0.1:$PORT/sandbox.html)
  touch "$LOGS/mark"
  launch "$log" "${args[@]}"
  heard "$log" 'webview heard {"sandboxProbe"' "$SECONDS_EACH"
  xcrun simctl io "$UDID" screenshot "$LOGS/webview-$where-$flags.png" > /dev/null 2>&1
  xcrun simctl terminate "$UDID" $BUNDLE > /dev/null 2>&1
  sleep 1
  found=$(probe "$log")
  crash=$(crashes "$LOGS/mark" | head -n 1)
  page=$([ $where = own ] && echo "the app's own page" || echo "a page of the web")
  if [ "$flags" = scripts ]; then
    what="$page sandboxed with allow-scripts: origin null; parent, cookies and storage blocked"
    missing=$(lacks "$found" '"script":"ran"' '"origin":"null"' '"parentOrigin":"blocked: ' '"parentTitle":"blocked: ' \
      '"localStorage":"blocked: ' '"sessionStorage":"blocked: ')
    # (the web's cookies refused outright; the app's page has none to reach, its `everyui-page:` cookie-averse)
    if [ -z "$missing" ]; then
      if [ $where = web ]; then missing=$(lacks "$found" '"cookie":"blocked: ')
      else grep -qE '"cookie":"(blocked: [A-Za-z]+)?"' <<< "$found" || missing='a cookie of nothing (blocked, or "")'; fi
    fi
  else
    what="$page sandboxed with allow-scripts and allow-same-origin: its address's origin, its parent still blocked"
    missing=$(lacks "$found" '"script":"ran"' '"parentOrigin":"blocked: ' '"parentTitle":"blocked: ')
    grep -qF '"origin":"null"' <<< "$found" && missing='an origin other than null'
  fi
  if [ -n "$crash" ]; then bad "$what" "crashed ($crash)"; cp "$crash" "$LOGS/" 2> /dev/null
  elif [ -z "$found" ]; then bad "$what" "the page was never heard in $SECONDS_EACH s: $(grep -a 'webview\|\[error\]' "$log" | tail -n 3 | tr '\n' '|')"
  elif [ -n "$missing" ]; then bad "$what" "the probe lacks $missing: $found"
  else ok "$what: ${found#*webview heard }"; fi
done

finish
