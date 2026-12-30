# A desktop's sound of a check's own, and nothing of the person's: a PipeWire, its session manager (WirePlumber, with its
# policy alone: it opens no sound card, camera or Bluetooth) and its PulseAudio door (pipewire-pulse), with speakers and
# a microphone that are PipeWire's null devices, on no bus. What is linked into the microphone is what it hears.
#
#   bash everyui-echo-stage.sh <dir>
#
# It says "stage ready <runtime dir>" (PIPEWIRE_REMOTE is <runtime dir>/pipewire-0, PULSE_SERVER
# unix:<runtime dir>/pulse/native) or "stage unavailable: <why>", then runs each command put in <dir>/do-<n> (a file
# moved there whole), its output in <dir>/said-<n>, there once it is done; and ends everything it started as it is ended.
# Used by QtEchoSpec and tools/qt-echo.
dir=$(cd "$1" && pwd)
cd "$dir" || exit 1
run=$(mktemp -d /tmp/eui-echo.XXXXXX)
fail() { echo "stage unavailable: $1"; exit 1; }
# (PipeWire killed: it asserts as it is asked to end, and would leave a core)
trap 'trap - EXIT; kill $(jobs -p) 2>/dev/null; kill -9 $wp $pulse $pw 2>/dev/null; rm -rf "$run"; exit 0' TERM INT EXIT
for tool in pipewire wireplumber pipewire-pulse pw-cli pw-loopback pw-link pw-cat pw-metadata; do
  command -v $tool > /dev/null || fail "no $tool"
done
mkdir -p state config cache
export HOME="$dir" XDG_RUNTIME_DIR="$run" XDG_STATE_HOME="$dir/state" XDG_CONFIG_HOME="$dir/config" XDG_CACHE_HOME="$dir/cache"
export DBUS_SESSION_BUS_ADDRESS="unix:path=$run/no-bus" DBUS_SYSTEM_BUS_ADDRESS="unix:path=$run/no-bus"
export PIPEWIRE_REMOTE="$run/pipewire-0" PULSE_SERVER="unix:$run/pulse/native" ALSA_CONFIG_PATH=/dev/null
unset DISPLAY WAYLAND_DISPLAY PIPEWIRE_RUNTIME_DIR PULSE_RUNTIME_PATH
cat > pipewire.conf <<'CONF'
context.properties = {
  core.daemon = true
  core.name = pipewire-0
  support.dbus = false
  mem.allow-mlock = false
}
context.spa-libs = {
  audio.convert.* = audioconvert/libspa-audioconvert
  support.* = support/libspa-support
}
context.modules = [
  { name = libpipewire-module-protocol-native }
  { name = libpipewire-module-metadata }
  { name = libpipewire-module-spa-node-factory }
  { name = libpipewire-module-client-node }
  { name = libpipewire-module-access args = { } }
  { name = libpipewire-module-adapter }
  { name = libpipewire-module-link-factory }
  { name = libpipewire-module-session-manager }
]
context.objects = [
  { factory = spa-node-factory
    args = { factory.name = support.node.driver node.name = Dummy-Driver node.group = pipewire.dummy priority.driver = 20000 } }
]
CONF
# device <name> <Audio/Sink or Audio/Source/Virtual> <channels> <priority>: a null device, the default one of its kind
# where its priority is the highest
device() {
  pw-cli create-node adapter "{ factory.name=support.null-audio-sink node.name=$1 node.description=$1 media.class=$2 \
    object.linger=true audio.position=[$3] monitor.channel-volumes=true priority.session=$4 priority.driver=$4 }" > /dev/null
}
# unplug <name>: a device taken away
unplug() { pw-cli destroy "$1" > /dev/null; }
# again <file>: a WAV of 48 kHz, 16 bit and one channel (EchoStage.voice, its header 44 bytes), its samples over and over
again() { while tail -c +45 "$1"; do :; done 2> /dev/null; }
# said <file> <what pw-cat takes>...: a file played once, or over and over until hush where `on` is set: what waits for
# something to be heard of it waits as long as a busy machine needs, and a sound that ended meanwhile is never heard
said() {
  if [ -n "${on:-}" ]; then again "$1" | pw-cat -p --raw --rate 48000 --channels 1 --format s16 "${@:2}" - > /dev/null 2>&1 &
  else pw-cat -p "${@:2}" "$1" > /dev/null 2>&1 &
  fi
}
# say <file> <name>: a sound played into the microphone alone, as a person speaks into it
say() {
  said "$1" --target 0 -P "{ node.name=$2 }"
  into "$2:output_MONO"
}
# into <port>: a port heard by the microphone, once both are there
into() { for i in $(seq 200); do pw-link "$1" mic:input_MONO 2> /dev/null && return; sleep 0.05; done; echo "not linked: $1"; }
# room <speakers>: what they play heard by the microphone 30 ms on, as across a desk (no sound is heard before it is
# played, which one linked straight to the microphone would be)
room() {
  pw-loopback -c 1 -m "[ MONO ]" -d 0.03 -i "{ node.name=room-$1 node.autoconnect=false }" \
    -o "{ node.name=room-$1-out node.autoconnect=false }" > "room-$1.log" 2>&1 &
  for i in $(seq 200); do pw-link "$1:monitor_FL" "room-$1:input_MONO" 2> /dev/null && break; sleep 0.05; done
  into "room-$1-out:output_MONO"
}
# play <file>: a sound played to the default speakers, as an app plays a voice
play() {
  said "$1" -P "{ node.name=voice }"
  for i in $(seq 200); do pw-link -l | grep -A1 "^voice:output" | grep -q "|->" && return; sleep 0.05; done
  echo "not played: $1"
}

# hush: every sound stopped
hush() {
  for p in $$ $(pgrep -P $$); do pkill -P $p -x pw-cat; done
  true
}
pipewire -c "$dir/pipewire.conf" > pipewire.log 2>&1 &
pw=$!
for i in $(seq 200); do [ -S "$run/pipewire-0" ] && break; sleep 0.05; done
[ -S "$run/pipewire-0" ] || fail "no PipeWire"
wireplumber -p policy > wireplumber.log 2>&1 &
wp=$!
pipewire-pulse > pulse.log 2>&1 &
pulse=$!
for i in $(seq 200); do pw-metadata 2> /dev/null | grep -q '"default" metadata' && [ -S "$run/pulse/native" ] && break; sleep 0.05; done
[ -S "$run/pulse/native" ] || fail "no pipewire-pulse"
device speakers Audio/Sink FL,FR 1000
device mic Audio/Source/Virtual MONO 1000
# (each seen once is there: pw-metadata, asked again, may go before the session manager has answered it, and say none)
sink= source=
for i in $(seq 200); do
  told=$(pw-metadata)
  case $told in *default.audio.sink*) sink=1 ;; esac
  case $told in *default.audio.source*) source=1 ;; esac
  [ -n "$sink" ] && [ -n "$source" ] && break
  sleep 0.05
done
[ -n "$source" ] || fail "no session manager"
echo "stage ready $run"
n=1
while kill -0 $pw 2> /dev/null; do
  if [ -f "do-$n" ]; then
    . "./do-$n" > "saying-$n" 2>&1
    mv "saying-$n" "said-$n"
    n=$((n + 1))
  else sleep 0.05; fi
done
