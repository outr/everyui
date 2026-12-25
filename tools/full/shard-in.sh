#!/data/storage/everyui-scratch/scripts/bin/lowsh
# What a shard runs in its box (shard.sh): its display started, the specs' environment given as sbt gives it (the
# edition's `env`, FullRunPlugin; the display and renderer as project/QtXvfb.scala), and its specs run. For a lane of the
# platforms' steps, its sbt.
set -u
run=$1; shard=$2; root=$(cat "$run/root"); at=$run/shards/$shard
IFS=$'\t' read -r edition renderer scale boxed < "$at.run"
E=$run/$edition
servers=()
# a display Xvfb picks itself: its number in `shown`
display() {
  local said; said=$(mktemp -u); mkfifo "$said"
  # (its monitor as large as its screen: WatchedStart.xvfb)
  local whole=(); Xvfb -help 2>&1 | grep -q -- -crtcs && whole=(-crtcs 1)
  Xvfb -displayfd 5 "$@" "${whole[@]}" -nolisten tcp 5> "$said" > /dev/null 2>&1 < /dev/null &
  servers+=($!)
  read -r -t 60 shown < "$said"; rm -f "$said"
  [ -n "${shown:-}" ] || { echo "[full] Xvfb started on no display"; exit 1; }
}
trap '[ ${#servers[@]} = 0 ] || kill "${servers[@]}" 2>/dev/null' EXIT

# what the box left running, said, once its displays are stopped
leftover() {
  [ "$boxed" = 1 ] || return
  kill "${servers[@]}" 2>/dev/null; wait "${servers[@]}" 2>/dev/null; servers=()
  local left; left=$(ps -eo pid=,comm=,args= | grep -vE "^ *(1|2|$$) |^ *[0-9]+ (ps|grep|cut|lowsh|bwrap|timeout) " | cut -c1-200)
  [ -z "$left" ] || echo "$left" | sed 's/^/[full] left running: /'
}

if [ "$renderer" = sbt ]; then
  # (sbt's sockets, named by the build's path, in a runtime directory of the lane's own: another sbt of the same path is
  # the same build's server to it. `boxed` first on the PATH: lowsbt as it is, its scope and its display the box's)
  export XDG_RUNTIME_DIR=/tmp/run; mkdir -m 700 -p /tmp/run
  display -screen 0 1280x1024x24; export DISPLAY=:$shown
  here=$(dirname "$(readlink -f "$0")")
  cd "$root" && PATH="$here/boxed:$PATH" /data/storage/everyui-scratch/scripts/lowsbt "$(cat "$at.what")" < /dev/null
  code=$?
  mkdir -p "$run/made"
  if [ -f "$run/roku-demoCheck.done" ] && grep -q roku/demoCheck "$at.what"; then
    /data/storage/everyui-scratch/scripts/lint.sh "$root/roku/out-roku" > "$run/lint.log" 2>&1
    cp -r "$root/roku/out-roku" "$run/made/"
  fi
  if [ -f "$run/android-packageApk.done" ] && grep -q android/packageApk "$at.what"; then
    cp -r "$root/android/out-apk" "$run/made/"
  fi
  leftover
  exit $code
fi

unset WAYLAND_DISPLAY EVERYUI_QT_SPEC_DISPLAY EVERYUI_QT_RENDERER QT_QPA_PLATFORM QT_SCALE_FACTOR
while IFS= read -r l; do [ -n "$l" ] && export "${l%%=*}=${l#*=}"; done < "$E/env"
case $renderer in
  quick) display -screen 0 2600x1700x24 -noreset
    export DISPLAY=:$shown EVERYUI_QT_SPEC_DISPLAY=:$shown QT_QPA_PLATFORM=xcb EVERYUI_QT_RENDERER=quick ;;
  raster) display -screen 0 640x480x24
    export DISPLAY=:$shown QT_QPA_PLATFORM=offscreen EVERYUI_QT_RENDERER=raster ;;
  *) display -screen 0 640x480x24; export DISPLAY=:$shown ;;   # (as xvfb-run's)
esac
[ "$scale" = - ] || export QT_SCALE_FACTOR=$scale

java=$(cat "$E/java"); build=$(paste -sd: "$E/build-classpath")
if [ "$renderer" = smoke ]; then
  if [ "$edition" = native ]; then app=("$EVERYUI_QT_EXAMPLE")
  else app=("$java" --enable-native-access=ALL-UNNAMED -XX:+UseSerialGC "$(grep '^-Deveryui.qt.lib=' "$E/options")"
    -cp "$EVERYUI_QT_EXAMPLE_CLASSPATH" everyui.qt.QtApp); fi
  command=(-Xmx512m -cp "$build" SmokeShard "$root" "$run/smoke-$edition" "$at.events" "${app[@]}")
elif [ "$edition" = native ]; then
  command=(-Xmx512m -XX:+UseSerialGC -cp "$build" SpecShardNative "$at.what" "$at.events" "$(cat "$E/binary")" "$(mktemp -d)")
else
  mapfile -t options < "$E/options"
  main=(SpecShardJvm "$at.what" "$at.events")
  [ "$renderer" = raster ] && [ "${shard##*-}" = names ] && main=(SpecNames "$at.events" $(cat "$at.what"))
  command=("${options[@]}" -cp "$(paste -sd: "$E/classpath" "$E/runner-classpath" | paste -sd:)" "${main[@]}")
fi
"$java" "${command[@]}" < /dev/null
code=$?
leftover
exit $code
