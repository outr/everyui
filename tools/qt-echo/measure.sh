#!/bin/bash
# How well the Qt desktop's canceller (`desktopCanceller`) works on Linux: the very code of everyui_qt_media.cpp (its
# "echo cancelling" section, cut out of it) on a sound of its own (qt/src/test/resources/everyui-echo-stage.sh: no
# device, bus or sound server of the person's, and nothing is heard), beside a plain recording of the same microphone.
#
#   tools/qt-echo/measure.sh <dir> <played> <spoken> [<echo dB>] [<rate>]
#
# <played> and <spoken> are recordings of two people speaking, 45 s and more of each, of any kind ffmpeg reads: the first
# is played to the default speakers and heard by the microphone through a room (30 ms away, 250 ms of reverberation), the
# second is said into the microphone. Both come to it at about -26 dB; <echo dB> makes the echo louder or quieter than
# that (0). <rate> is what is asked of the capture (16000). For 25 s the voice is played alone, for 16 s the person
# speaks alone, for 16 s both at once.
#
# AEC="webrtc.noise_suppression = false": the canceller's settings (aec.args) in place of the ones in the code.
# QUANTUM=1024: the sound server made to work in blocks of that many samples. SWITCH=1: headphones, heard by the
# microphone too, plugged in after 13 s, and the default speakers from then on.
#
# It says what measure.cpp works out, and leaves raw.wav (the microphone) and cancelled.wav in <dir>. Needs PipeWire with
# its headers, WirePlumber, pipewire-pulse, ffmpeg and g++.
[ $# -ge 3 ] || { sed -n '2,21p' "$0"; exit 2; }
here=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$here/../.." && pwd)
mkdir -p "$1"
dir=$(cd "$1" && pwd)
played=$(realpath "$2")
spoken=$(realpath "$3")
echo_db=${4:-0}
rate=${5:-16000}
cd "$dir" || exit 1
rm -rf stage
mkdir stage
sed '/==== echo cancelling ====/,/==== echo cancelling ends ====/!d' \
  "$root/qt/media/src/main/resources/scala-native/everyui_qt_media.cpp" > echo.h
if [ -n "$AEC" ]; then
  sed -i "s|aec.args = {[^}]*}|aec.args = { $AEC }|" echo.h
  grep -qF "aec.args = { $AEC }" echo.h || { echo "the canceller's settings are not where they were"; exit 1; }
fi
g++ -std=c++17 -O2 -I. "$here/measure.cpp" -o measure $(pkg-config --cflags --libs libpipewire-0.3) -ldl -lpthread || exit 1

# the two voices, each at one loudness, laid out in time
even() { ffmpeg -v error -y -i "$1" -af "loudnorm=I=-26:TP=-6,aresample=48000,volume=$2dB" -ar 48000 -ac 1 "$3"; }
even "$played" 6 played.wav && even "$spoken" 0 spoken.wav || exit 1
silent() { echo "-f lavfi -t $1 -i anullsrc=r=48000:cl=mono"; }
ffmpeg -v error -y $(silent 1) -i played.wav $(silent 16) -filter_complex \
  "[1]asplit[a][b];[a]atrim=0:25[c];[b]atrim=0:18[d];[0][c][2][d]concat=n=4:v=0:a=1" far.wav || exit 1
ffmpeg -v error -y $(silent 26) -i spoken.wav -filter_complex \
  "[1]atrim=0:32[a];[0][a]concat=n=2:v=0:a=1,apad=pad_dur=2" near.wav || exit 1
./measure room room.wav 30 250 $((echo_db - 6)) || exit 1

bash "$root/qt/src/test/resources/everyui-echo-stage.sh" stage > stage.log 2>&1 &
stage=$!
trap 'kill $stage 2> /dev/null; wait' EXIT
until grep -q "^stage " stage.log; do kill -0 $stage 2> /dev/null || break; sleep 0.1; done
grep -q "^stage ready" stage.log || { cat stage.log; exit 1; }
run=$(sed -n 's/^stage ready //p' stage.log)
asked=0
ask() {
  asked=$((asked + 1))
  echo "$1" > stage/asking
  mv stage/asking "stage/do-$asked"
  until [ -f "stage/said-$asked" ]; do kill -0 $stage 2> /dev/null || exit 1; sleep 0.02; done
  cat "stage/said-$asked"
}
# hall <speakers>: what they play through room.wav into the microphone, by PipeWire's convolver
cat > stage/hall <<HALL
hall() {
  cat > "hall-\$1.conf" <<CONF
context.spa-libs = { audio.convert.* = audioconvert/libspa-audioconvert support.* = support/libspa-support }
context.modules = [
  { name = libpipewire-module-protocol-native } { name = libpipewire-module-client-node } { name = libpipewire-module-adapter }
  { name = libpipewire-module-filter-chain args = {
    filter.graph = { nodes = [ { type = builtin name = c label = convolver config = { filename = "$dir/room.wav" } } ] }
    audio.channels = 1 audio.position = [ MONO ]
    capture.props = { node.name = hall-\$1 node.autoconnect = false node.passive = true }
    playback.props = { node.name = hall-\$1-out node.autoconnect = false } } }
]
CONF
  pipewire -c "\$PWD/hall-\$1.conf" > "hall-\$1.log" 2>&1 &
  for i in \$(seq 200); do pw-link "\$1:monitor_FL" "hall-\$1:input_MONO" 2> /dev/null && break; sleep 0.05; done
  into "hall-\$1-out:output_MONO"
}
HALL
ask ". ./hall; hall speakers"
[ -z "$QUANTUM" ] || ask "pw-metadata -n settings 0 clock.force-quantum $QUANTUM > /dev/null"
ask "say '$dir/near.wav' near; pw-cat -p '$dir/far.wav' > /dev/null 2>&1 &"
if [ -n "$SWITCH" ]; then (sleep 13; ask "device headphones Audio/Sink FL,FR 2000; hall headphones") & fi
env -i PATH=/usr/bin:/bin HOME="$dir" XDG_RUNTIME_DIR="$run" PIPEWIRE_REMOTE="$run/pipewire-0" \
  DBUS_SESSION_BUS_ADDRESS=unix:path=/nonexistent/bus DBUS_SYSTEM_BUS_ADDRESS=unix:path=/nonexistent/bus \
  ./measure run "$rate" 60 near.wav
