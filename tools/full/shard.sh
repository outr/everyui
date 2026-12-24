#!/data/storage/everyui-scratch/scripts/bin/lowsh
# One shard of a full run (full.sh starts it): `shard.sh <run dir> <shard>`, its status 0 where every spec passed.
#
# A shard has everything of its own: the build's directory as it is, what the shard writes there kept apart (an overlay:
# two shards of one clone never see each other's files, and the clone is left as it was); /tmp and the specs' other
# directories; its processes (what it leaves running ends with it, and is said); an X display; its settings. podman is
# not to be had inside (its pause process would hold this /tmp for good), so the specs that run it (QtFloor*) have
# none of this but the display, one shard of them at a time.
#
# A lane of the platforms' steps (full.sh: `lanes`) is one as well, an sbt over the clone in the same box: what it builds
# goes with the box, but for what shard-in.sh takes out of it (`made`).
#
# Writes shards/<shard>.log, .events (project/SpecRun.scala), .status, .cost (seconds, CPU seconds, most memory in MB).
set -u
run=$1; shard=$2; here=$(dirname "$(readlink -f "$0")")
root=$(cat "$run/root"); at=$run/shards/$shard; box=$run/box/$shard; S=/data/storage/everyui-scratch
IFS=$'\t' read -r edition renderer scale boxed < "$at.run"
began=$(date +%s)
sh=$S/scripts/bin/lowsh
limit=1500; [ "$renderer" = sbt ] && limit=3600
if [ "$boxed" = 1 ]; then
  mkdir -p "$box"/{up,work,tray,secure,restore} "$box/tmp/.X11-unix"; chmod 1777 "$box/tmp" "$box/tmp/.X11-unix"
  mkdir -p "$S"/{tray,secure,restore}
  timeout -k 10 $limit bwrap --dev-bind / / --tmpfs /dev/shm --overlay-src "$root" --overlay "$box/up" "$box/work" "$root" \
    --bind "$box/tmp" /tmp --bind "$box/tray" "$S/tray" --bind "$box/secure" "$S/secure" --bind "$box/restore" "$S/restore" \
    --ro-bind /usr/bin/false /usr/bin/podman --unshare-pid --proc /proc --die-with-parent --chdir "$root" \
    "$sh" "$here/shard-in.sh" "$run" "$shard" > "$at.log" 2>&1
  code=$?
else
  ( flock 9; cd "$root" && timeout -k 10 $limit "$sh" "$here/shard-in.sh" "$run" "$shard" ) 9> "$run/floor.lock" > "$at.log" 2>&1
  code=$?
fi
[ $code = 124 ] && echo "[full] the shard was stopped after $((limit / 60)) minutes" >> "$at.log"
group=/sys/fs/cgroup$(cut -d: -f3 /proc/self/cgroup)
cpu=$(awk '/^usage_usec/ {printf "%d", $2 / 1000000}' "$group/cpu.stat" 2>/dev/null)
mem=$(awk '{printf "%d", $1 / 1048576}' "$group/memory.peak" 2>/dev/null)
printf '%s\t%s\t%s\n' $(($(date +%s) - began)) "${cpu:-?}" "${mem:-?}" > "$at.cost"
# (kept where it failed: its apps' logs are in the box, up/target)
if [ $code = 0 ] && [ -d "$box" ]; then chmod -R u+rwX "$box/work"; rm -rf "$box"; fi
echo $code > "$at.status"
exit $code
