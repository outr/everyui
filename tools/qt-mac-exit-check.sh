#!/usr/bin/env bash
# The Mac's half of qt/macExitCheck (project/QtMacExitCheck.scala): run ON the Mac, in the directory the check shipped,
#
#   probe/                  the probe's build (qt/mac-exit): build.sbt, its Scala and C++, the layer's exit beside its
#                           C++ (everyui_exit.cpp, everyui_exit.h, everyui.h), and project/ with the versions and the exit
#                           options EveryUIQtPlugin gives a Scala Native program on macOS (Probe.scala)
#   qt-mac-exit-check.sh    this
#
# with Homebrew's sbt, pkg-config and Qt (qtbase: Qt Widgets) and Xcode's clang, at low priority. Nothing is shown on the
# Mac's screen (Qt's offscreen platform; no NSApplication is made) and nothing plays. sbt's and Coursier's files stay
# under ../sbt-home, the rest under this directory.
#
#   bash qt-mac-exit-check.sh
#
# It links both probes (`built`: the one with the exit options, everyui-exit-probe, and one without, as a program was
# linked before them, everyui-exit-probe-unwrapped) and runs each of QtExitSpec's cases with both: quit, exit (System.exit
# on another thread while the loop runs), handler (System.exit in a handler in the loop), early (System.exit before the
# loop), throw (an exception out of main before the loop), main (main's return, Qt up), and atexit-early and atexit-init
# (System.exit before the loop with a handler of C's exit that lets Qt go, registered before Qt starts as Scala Native
# registers its hooks', or as Qt starts, before its window is drawn: the way out weighed against). With the options
# each must end with its status (1 for throw, else 0), with no signal heard (Scala Native's "Unhandled signal") and no
# crash report (~/Library/Logs/DiagnosticReports), and guard its exit only for handler (`ended without Qt's own
# teardown`), Qt let go everywhere else (`probe: Qt let go`). Each prints "ok <what>" or "FAILED <what>: <why>"; what
# the probe without them did is said as "before <what>: ...", never failing; the last line is "macExitCheck: <n> failed".
set -uo pipefail

HERE=$(pwd)
SH="$HERE/../sbt-home"
LOW="nice -n 19 taskpolicy -b"
FAILED=0
LOGS="$HERE/logs"
REPORTS="$HOME/Library/Logs/DiagnosticReports"
rm -rf "$LOGS"
mkdir -p "$LOGS" "$SH"

ok() { echo "ok     $1"; }
bad() { echo "FAILED $1: $2"; FAILED=$((FAILED + 1)); }
finish() { echo "macExitCheck: $FAILED failed"; exit $([ $FAILED = 0 ] && echo 0 || echo 1); }

# --- the probes -----------------------------------------------------------------------------------------------------
export JAVA_HOME=/opt/homebrew/opt/openjdk
export COURSIER_CACHE="$SH/coursier"
export PATH="/opt/homebrew/bin:$PATH"
SBT_DIRS=(-Dsbt.global.base="$SH/global" -Dsbt.boot.directory="$SH/boot" -Dsbt.ivy.home="$SH/ivy"
  -Dsbt.coursier.home="$SH/coursier" -Dsbt.supershell=false -Dsbt.color=false)
started=$(date +%s)
(cd probe && $LOW sbt --server -batch "${SBT_DIRS[@]}" -J-Xmx2g built) > "$LOGS/build.log" 2>&1
if [ ! -x probe/built/everyui-exit-probe ] || [ ! -x probe/built/everyui-exit-probe-unwrapped ]; then
  bad "build (Scala Native, Homebrew's Qt $(pkg-config --modversion Qt6Widgets))" \
    "$(grep -E 'error|Error' "$LOGS/build.log" | tail -n 5 | tr '\n' ' ')"
  finish
fi
ok "build: both probes linked against Homebrew's Qt $(pkg-config --modversion Qt6Widgets) in $(( $(date +%s) - started )) s"
BIN=probe/built/everyui-exit-probe
# (to a file first: grep -q ending the pipe early fails nm's half of it, under pipefail)
nm -m $BIN > "$LOGS/symbols.txt"
if grep -q '(__TEXT,__text) .*_exit$' "$LOGS/symbols.txt"; then
  ok "the probe defines exit (the program's own calls bound to the layer's)"
else
  bad "exit" "the probe does not define exit: its calls go to libSystem's"
fi
# the entry LC_MAIN names, from __TEXT's start (0x100000000), is eui_entry's
entry=$(otool -l $BIN | awk '/LC_MAIN/ { f = 1 } f && /entryoff/ { print $2; exit }')
at=$(nm $BIN | awk '$3 == "_eui_entry" { print $1 }')
if [ -n "$at" ] && [ -n "$entry" ] && [ $((16#$at - 0x100000000)) = "$entry" ]; then
  ok "the probe's entry is eui_entry (main's return comes to the layer's exit)"
else
  bad "entry" "LC_MAIN's entry ${entry:-none} is not eui_entry's (${at:-not defined})"
fi

# --- the cases ------------------------------------------------------------------------------------------------------
# one run of `bin` ended `how`: its status, what it said (logs/<bin>-<how>.log) and the crash reports it left
STATUS=0
NEW_REPORTS=""
run() {
  local bin=$1 how=$2 log="$LOGS/$1-$2.log"
  local before
  before=$(ls "$REPORTS" 2> /dev/null | grep -c "^$bin-" || true)
  env -i HOME="$HOME" PATH=/usr/bin:/bin TMPDIR="${TMPDIR:-/tmp}" QT_QPA_PLATFORM=offscreen \
    "probe/built/$bin" "$how" > "$log" 2>&1 &
  local pid=$! waited=0
  while kill -0 $pid 2> /dev/null && [ $waited -lt 600 ]; do sleep 0.1; waited=$((waited + 1)); done
  if kill -0 $pid 2> /dev/null; then
    kill -9 $pid 2> /dev/null
    wait $pid 2> /dev/null
    STATUS=timeout
  else
    wait $pid
    STATUS=$?
  fi
  # (a crash report is written by the system a moment after the process ends)
  sleep 1
  local after
  after=$(ls "$REPORTS" 2> /dev/null | grep -c "^$bin-" || true)
  NEW_REPORTS=""
  [ "$after" -gt "$before" ] && NEW_REPORTS=$(ls -t "$REPORTS" | grep "^$bin-" | head -n $((after - before)) | tr '\n' ' ')
}

for how in quit exit handler early throw main atexit-early atexit-init; do
  case $how in
    throw) want=1 ;;
    *) want=0 ;;
  esac
  case $how in
    handler) guard=yes ;;
    *) guard=no ;;
  esac

  run everyui-exit-probe-unwrapped $how
  log="$LOGS/everyui-exit-probe-unwrapped-$how.log"
  signal=$(grep -E -o 'Unhandled signal [0-9]+|SIGSEGV|SIGBUS|SIGABRT' "$log" | head -n 1)
  if grep -q "probe: Qt let go" "$log"; then went="Qt let go"; else went="Qt never let go"; fi
  grep -q "ended without Qt's own teardown" "$log" && went="$went, guarded"
  echo "before $how: status $STATUS${signal:+, $signal}${NEW_REPORTS:+, crash report $NEW_REPORTS}, $went"

  run everyui-exit-probe $how
  log="$LOGS/everyui-exit-probe-$how.log"
  why=""
  grep -q "probe ending $how" "$log" || why="$why never said it was ending;"
  [ "$STATUS" = "$want" ] || why="$why status $STATUS, not $want;"
  signal=$(grep -E -o 'Unhandled signal [0-9]+|SIGSEGV|SIGBUS|SIGABRT' "$log" | head -n 1)
  [ -z "$signal" ] || why="$why $signal heard;"
  [ -z "$NEW_REPORTS" ] || why="$why crash report $NEW_REPORTS;"
  if grep -q "ended without Qt's own teardown" "$log"; then said=yes; else said=no; fi
  [ "$said" = "$guard" ] || why="$why guarded: $said, not $guard;"
  # (Qt let go wherever the exit was not guarded: before C's handlers, as nothing else lets it go)
  if grep -q "probe: Qt let go" "$log"; then went=yes; else went=no; fi
  [ "$went" != "$guard" ] || why="$why Qt let go: $went;"
  if [ -z "$why" ]; then
    ok "$how: status $STATUS, no signal, no crash report, $([ $guard = yes ] && echo 'guarded' || echo 'Qt let go first')"
  else
    bad "$how" "$why (logs/everyui-exit-probe-$how.log: $(tail -n 3 "$log" | tr '\n' ' '))"
  fi
done

finish
