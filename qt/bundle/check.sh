#!/bin/bash
# The Qt bundle's check, run in the check container (check.Containerfile) by project/QtBundleCheck.scala, once for each
# edition: check.sh <out> <label> <example> <monaco> <assets>, the example's and the Monaco gallery's bundles' launchers.
# Everything runs on buses, displays and runtime directories of its own; each check says "ok <name>" or
# "FAILED <name>: why" on a line of <out>/<label>.results, and its programs' output goes to <out>/<label>-<name>.log.
set -u
out=$1 label=$2 example=$3 monaco=$4 assets=$5
results=$out/$label.results
: > "$results"
ok() { echo "ok $1" >> "$results"; }
failed() { echo "FAILED $1: $2" >> "$results"; }
pids=()
stop() { for p in "${pids[@]}"; do kill "$p" 2>/dev/null; done; sleep 0.5; for p in "${pids[@]}"; do kill -9 "$p" 2>/dev/null; done; pids=(); }
trap stop EXIT

export XDG_RUNTIME_DIR=/run/check-$label HOME=/root/check-$label
rm -rf "$XDG_RUNTIME_DIR" "$HOME"; mkdir -p -m 0700 "$XDG_RUNTIME_DIR"; mkdir -p "$HOME/.config/xdg-desktop-portal"
printf '[preferred]\ndefault=gtk\n' > "$HOME/.config/xdg-desktop-portal/portals.conf"
# Chromium's sandbox needs user namespaces, which a rootless container does not give its processes
export QTWEBENGINE_DISABLE_SANDBOX=1 LIBGL_ALWAYS_SOFTWARE=1 NO_AT_BRIDGE=1

# no Qt of the system's: the bundle's or nothing
if [ -n "$(ls /usr/lib/libQt* /usr/lib64/libQt* 2>/dev/null)" ] || pacman -Qq | grep -qi '^qt[56]-'; then
  failed no-system-qt "the container has a Qt: $(pacman -Qq | grep -i '^qt' | tr '\n' ' ')"
else ok no-system-qt; fi

bus() {   # a session bus of its own, its address in $DBUS_SESSION_BUS_ADDRESS
  local path=$XDG_RUNTIME_DIR/bus-$1
  dbus-daemon --session --nofork --nopidfile --address=unix:path=$path > "$out/$label-$1-bus.log" 2>&1 &
  pids+=($!)
  for _ in $(seq 100); do [ -S "$path" ] && break; sleep 0.05; done
  export DBUS_SESSION_BUS_ADDRESS=unix:path=$path
}
display() {   # Xvfb of its own
  Xvfb :$1 -screen 0 1920x1080x24 -nolisten tcp > "$out/$label-xvfb-$1.log" 2>&1 &
  pids+=($!)
  for _ in $(seq 100); do [ -S /tmp/.X11-unix/X$1 ] && break; sleep 0.05; done
  export DISPLAY=:$1
}
# whether the process `pid` mapped Qt's Core from `dir`, and not from anywhere else
from() { grep -q "$2/lib/libQt6Core.so.6" /proc/$1/maps 2>/dev/null && ! grep "libQt6Core" /proc/$1/maps | grep -qv "$2/lib/"; }

bundle=$(dirname "$example")

# 0. the bundle's libraries that are not Qt's (the JVM's Qt layer, libeveryui_qt*.so, and the app's own native
# libraries, everyuiNativeLibraries) find all they need in the bundle or in the base system, and nothing of Qt's from
# outside it; with any of the app's own, the JVM's launcher puts lib/ on java.library.path, where NativeLibrary finds them
libraries() {   # libraries <name> <launcher>
  local name=$1 launcher=$2 b bad= own=
  b=$(dirname "$launcher")
  for f in "$b"/lib/*.so*; do
    [ -f "$f" ] || continue
    local n
    n=$(basename "$f")
    # Qt's own, taken from its prefix as LICENSES/INDEX.txt lists them (their real names, which start with the soname)
    grep -q "^lib/$n" "$b/LICENSES/INDEX.txt" && continue
    case "$n" in libeveryui_qt*) ;; *) own="$own $n";; esac
    local resolved outside
    resolved=$(ldd "$f" 2>&1)
    outside=$(echo "$resolved" | grep "=> /" | grep -v "=> $b/lib/" | grep -vE "=> (/usr)?/lib(64)?/")
    if echo "$resolved" | grep -q "not found"; then
      bad="$bad $n needs what is not there: $(echo "$resolved" | grep "not found" | head -2 | tr '\n' ' ');"
    elif echo "$resolved" | grep "libQt6" | grep -qv "=> $b/lib/"; then
      bad="$bad $n takes Qt from outside the bundle;"
    elif [ -n "$outside" ]; then
      bad="$bad $n takes from outside the bundle and the system: $(echo "$outside" | head -2 | tr '\n' ' ');"
    fi
  done
  if [ -n "$own" ] && [ "$label" = jvm ] && ! grep -q -- '-Djava.library.path=$here/lib' "$launcher"; then
    bad="$bad the launcher puts no lib/ on java.library.path for the app's own:$own;"
  fi
  if [ -n "$bad" ]; then failed "$name" "$bad"; else ok "$name"; fi
}
libraries libraries-example "$example"
libraries libraries-monaco "$monaco"

# 1. it starts on X11 (xcb), its web guest in Qt WebEngine (the airspace demo), every library of Qt's from the bundle,
# drawn by raster, the fallback, asked for by name
display 11; bus start
log=$out/$label-start-xcb.log
QT_QPA_PLATFORM=xcb EVERYUI_QT_RENDERER=raster "$example" --demo=airspace --auto=1 --assets="$assets" > "$log" 2>&1 &
app=$!
pids+=($app)
seen=
for _ in $(seq 600); do grep -q "airspace guest ready" "$log" && { seen=1; break; }; kill -0 $app 2>/dev/null || break; sleep 0.1; done
if [ -n "$seen" ]; then
  web=$(pgrep -f QtWebEngineProcess | head -1)
  webexe=$(readlink /proc/$web/exe 2>/dev/null)
  if ! from $app "$bundle"; then failed start-xcb "Qt's Core is not the bundle's: $(grep libQt6Core /proc/$app/maps | head -1)"
  elif ! grep -q "$bundle/plugins/platforms/libqxcb.so" /proc/$app/maps; then failed start-xcb "the xcb platform is not the bundle's"
  elif [ "$webexe" != "$bundle/libexec/QtWebEngineProcess" ]; then failed start-xcb "QtWebEngineProcess is $webexe"
  else ok start-xcb; fi
else failed start-xcb "no 'airspace guest ready': $(tail -3 "$log" | tr '\n' ' ')"; fi
wait $app 2>/dev/null
stop

# 1b. the same drawn by the quick renderer, the default (no EVERYUI_QT_RENDERER), not fallen back to raster, its web
# guest a WebEngineView whose QML modules (Qt WebEngine's, Qt Quick's and its Controls', QtPackages.webQml) are the
# bundle's: its plugin loaded from it, and no module missing
display 13; bus quick
log=$out/$label-start-quick.log
QT_QPA_PLATFORM=xcb "$example" --demo=airspace --auto=1 --assets="$assets" > "$log" 2>&1 &
app=$!
pids+=($app)
seen=
for _ in $(seq 600); do grep -q "airspace guest ready" "$log" && { seen=1; break; }; kill -0 $app 2>/dev/null || break; sleep 0.1; done
if [ -n "$seen" ]; then
  if grep -q "the quick renderer cannot draw here" "$log"; then
    failed start-quick "quick fell back to raster: $(grep -o "cannot draw here ([^)]*)" "$log" | head -1)"
  elif ! grep -q "$bundle/qml/QtWebEngine/libqtwebenginequickplugin.so" /proc/$app/maps; then
    failed start-quick "Qt WebEngine's QML plugin is not the bundle's: $(grep -o '[^ ]*libqtwebenginequickplugin.so' /proc/$app/maps | head -1)"
  elif grep -qiE "is not installed|module .* not found|failed to load component" "$log"; then
    failed start-quick "a QML module is missing: $(grep -iE 'is not installed|not found|failed to load' "$log" | head -2 | tr '\n' ' ')"
  else ok start-quick; fi
else failed start-quick "no 'airspace guest ready': $(tail -3 "$log" | tr '\n' ' ')"; fi
wait $app 2>/dev/null
stop

# 2. it starts on Wayland (a headless Weston), and draws
bus wayland
weston --backend=headless --socket=wayland-check --width=1280 --height=800 --idle-time=0 > "$out/$label-weston.log" 2>&1 &
pids+=($!)
for _ in $(seq 100); do [ -S "$XDG_RUNTIME_DIR/wayland-check" ] && break; sleep 0.05; done
log=$out/$label-start-wayland.log
shot=$out/$label-wayland.png
rm -f "$shot"
WAYLAND_DISPLAY=wayland-check QT_QPA_PLATFORM=wayland QT_DEBUG_PLUGINS=1 timeout 120 "$example" --demo=widgets --assets="$assets" \
  --size=1024x700 --walk="wait:1.5;shot:$shot;quit" > "$log" 2>&1
code=$?
if [ $code -eq 0 ] && [ -s "$shot" ] && grep -q "$bundle/plugins/platforms/libqwayland.so" "$log"; then ok start-wayland
else failed start-wayland "exit $code, shot $( [ -s "$shot" ] && echo saved || echo missing): $(tail -3 "$log" | tr '\n' ' ')"; fi
stop

# 3. the file chooser is the desktop portal's (xdg-desktop-portal, its GTK backend), and the portal's theme reads its
# settings
display 12; bus portal   # the display first: what the bus starts (the portal's backend) has it
dbus-monitor --address "$DBUS_SESSION_BUS_ADDRESS" "type='method_call',interface='org.freedesktop.portal.FileChooser'" \
  "type='method_call',interface='org.freedesktop.impl.portal.FileChooser'" \
  "type='method_call',interface='org.freedesktop.portal.Settings'" > "$out/$label-portal-monitor.log" 2>&1 &
pids+=($!)
sleep 0.5
log=$out/$label-portal.log
QT_QPA_PLATFORM=xcb timeout 120 "$example" --demo=widgets --assets="$assets" --size=1024x700 \
  --walk="wait:1;pick;wait:6;quit" > "$log" 2>&1
code=$?
m=$out/$label-portal-monitor.log
if ! grep -q "interface=org.freedesktop.portal.FileChooser; member=OpenFile" "$m"; then
  failed portal-file-chooser "no OpenFile on the portal (exit $code): $(tail -3 "$log" | tr '\n' ' ')"
elif ! grep -q "interface=org.freedesktop.impl.portal.FileChooser; member=OpenFile" "$m"; then
  failed portal-file-chooser "the portal did not hand the chooser to its backend"
else ok portal-file-chooser; fi
if grep -q "interface=org.freedesktop.portal.Settings" "$m"; then ok portal-theme
else failed portal-theme "the portal's theme read no settings from the portal"; fi
stop

# 4. typing goes through an input method: words typed on the keyboard (XTEST, into this Xvfb alone) reach Monaco's
# editor in the web guest by way of IBus, then fcitx5, each seen handling the keys on its bus
typing() {   # typing <name> <im module> <bus address> <monitor rule> <plugin>
  local name=$1 module=$2 address=$3 rule=$4
  local log=$out/$label-$name.log mon=$out/$label-$name-monitor.log
  dbus-monitor --address "$address" "$rule" > "$mon" 2>&1 &
  pids+=($!)
  QT_QPA_PLATFORM=xcb QT_IM_MODULE=$module "$monaco" --check=input > "$log" 2>&1 &
  local app=$!
  pids+=($app)
  local ready=
  for _ in $(seq 600); do grep -q "monaco ready" "$log" && { ready=1; break; }; kill -0 $app 2>/dev/null || break; sleep 0.1; done
  if [ -z "$ready" ]; then failed "$name" "no 'monaco ready': $(tail -3 "$log" | tr '\n' ' ')"; return; fi
  sleep 2
  local win
  win=$(xdotool search --onlyvisible --pid $app 2>/dev/null | head -1)
  [ -z "$win" ] && win=$(xdotool search --onlyvisible --name "everyui" 2>/dev/null | head -1)
  xdotool windowfocus --sync "$win" 2>/dev/null
  xdotool mousemove --window "$win" 700 450 click 1
  sleep 1
  local before
  before=$(grep -c "monaco value" "$log")
  xdotool type --delay 80 "typed"
  sleep 2
  local after
  after=$(grep -c "monaco value" "$log")
  local keys
  keys=$(grep -c "member=ProcessKeyEvent" "$mon")
  local plugin=$5
  if ! grep -q "$(dirname "$monaco")/plugins/platforminputcontexts/$plugin" /proc/$app/maps; then failed "$name" "$plugin is not loaded from the bundle"
  elif [ "$keys" -lt 5 ]; then failed "$name" "the input method saw $keys keys (QT_IM_MODULE=$module): $(tail -2 "$log" | tr '\n' ' ')"
  elif [ "$after" -le "$before" ]; then failed "$name" "the input method saw the keys, the editor no words"
  else ok "$name"; fi
  kill $app 2>/dev/null
}

display 13; bus ibus
ibus-daemon --daemonize --replace --panel=disable --xim > "$out/$label-ibus-daemon.log" 2>&1
for _ in $(seq 100); do ibus address >/dev/null 2>&1 && [ "$(ibus address)" != "(null)" ] && break; sleep 0.1; done
sleep 1
ibus engine xkb:us::eng 2>/dev/null
typing typing-ibus ibus "$(ibus address)" "type='method_call',interface='org.freedesktop.IBus.InputContext'" \
  libibusplatforminputcontextplugin.so
ibus exit 2>/dev/null
stop

display 14; bus fcitx5
fcitx5 --replace -d > "$out/$label-fcitx5-daemon.log" 2>&1
for _ in $(seq 100); do dbus-send --session --print-reply --dest=org.freedesktop.DBus / org.freedesktop.DBus.NameHasOwner \
  string:org.fcitx.Fcitx5 2>/dev/null | grep -q true && break; sleep 0.1; done
typing typing-fcitx5 fcitx "$DBUS_SESSION_BUS_ADDRESS" "type='method_call',interface='org.fcitx.Fcitx.InputContext1'" \
  libfcitx5platforminputcontextplugin.so
pkill -x fcitx5
stop
exit 0
