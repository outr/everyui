#!/data/storage/everyui-scratch/scripts/bin/lowsh
# The lanes of a full run that a Mac runs (full.sh: `macLanes`), over ssh, at low priority, the Mac kept awake meanwhile:
#
#   mac.sh <host> ready                          status 0 where the Mac can run them, else why not
#   mac.sh <host> run <clone> <run dir> <lane>…  each lane's steps (shards/platforms-<lane>.what), a lane after another
#
# The Mac has a clone of its own in ~/everyui-builds/full (`repo.git` pushed to, `clone` built in, sbt's disk cache beside
# them), the Android SDK's platform and build tools in ~/everyui-builds/android-sdk and brs-cli in ~/everyui-builds/brsx.
# The local snapshots the build names are copied to its ~/.ivy2/local first.
#
# Writes what a lane here writes: shards/platforms-<lane>.log, .status and .cost, and <step>.done for each step passed.
set -u
host=$1; shift
ssh=(ssh -T -o BatchMode=yes -o ConnectTimeout=8 -o VisualHostKey=no -o ServerAliveInterval=20 -o ServerAliveCountMax=6)
if [ "$1" = ready ]; then
  "${ssh[@]}" "$host" 'cd ~/everyui-builds && ls full/clone/build.sbt android-sdk/build-tools brsx/node_modules/.bin/brs-cli \
    /opt/homebrew/opt/openjdk/bin/java /opt/homebrew/bin/sbt > /dev/null || exit 1
    free=$(df -g . | awk "END {print \$4}"); [ "$free" -ge 20 ] || { echo "$free GB free"; exit 1; }
    pmset -g batt | grep -q "AC Power" || { echo "on its battery"; exit 1; }'
  exit
fi
root=$2; run=$3; shift 3
commit=$(git -C "$root" rev-parse HEAD)
fail() { for l in "$@"; do echo 1 > "$run/shards/platforms-$l.status"; done; exit 1; }
{
  # (the local snapshots the build names, and those they name)
  cd ~/.ivy2/local && declare -A seen=() && todo=()
  while read -r at; do todo+=("$at"); done < <(
    grep -ohE '"[0-9][0-9.]*-SNAPSHOT[0-9]*"' "$root/build.sbt" "$root"/project/*.scala | tr -d '"' | sort -u |
      while read -r v; do ls -d com.outr/*/"$v" 2>/dev/null; done | grep -v /everyui)
  while [ ${#todo[@]} -gt 0 ]; do
    d=${todo[0]}; todo=("${todo[@]:1}"); [ -n "${seen[$d]:-}" ] && continue; seen[$d]=1
    while read -r at; do [ -d "$at" ] && [ -z "${seen[$at]:-}" ] && todo+=("$at"); done < <(
      grep -oE '<dependency [^>]*' "$d/ivys/ivy.xml" 2>/dev/null |
        sed -E 's/.*org="([^"]*)".*name="([^"]*)".*rev="([^"]*)".*/\1\/\2\/\3/')
  done
  { [ ${#seen[@]} = 0 ] || rsync -aR -e "${ssh[*]}" "${!seen[@]}" "$host:.ivy2/local/"; } &&
    git -C "$root" push -qf "ssh://$host/~/everyui-builds/full/repo.git" "$commit:refs/heads/run"
} >> "$run/mac.log" 2>&1 || { echo "[full] the code did not reach $host ($run/mac.log)"; fail "$@"; }
all=0
for l in "$@"; do
  at=$run/shards/platforms-$l; began=$(date +%s)
  # each step by itself on sbt's line, which stops at the first that fails; `fullMark` says those that passed
  line=""; for t in $(cat "$at.what"); do line+="$t; fullMark ${t/\//-} MARKS; "; done
  printf '%s\n' "$line" | "${ssh[@]}" "$host" 'IFS= read -r line; b=$HOME/everyui-builds
    export PATH=/opt/homebrew/bin:$PATH JAVA_HOME=/opt/homebrew/opt/openjdk/libexec/openjdk.jdk/Contents/Home
    export ANDROID_HOME=$b/android-sdk EVERYUI_BRS_CLI=$b/brsx/node_modules/.bin/brs-cli SBT_LOCAL_CACHE=$b/full/sbt-cache
    export EVERYUI_TOOL_JAVA_OPTIONS=-Xmx3g
    cd $b/full/clone && git fetch -q origin && git checkout -qf --detach '"$commit"' || exit 1
    rm -rf ../marks; mkdir ../marks
    caffeinate -i nice -n 15 sbt --server -J-Xss8m -J-Xmx6g "${line//MARKS/$b/full/marks}shutdown"' > "$at.log" 2>&1
  code=$?
  "${ssh[@]}" "$host" 'ls ~/everyui-builds/full/marks' 2>/dev/null | grep '\.done$' | while read -r f; do : > "$run/$f"; done
  mkdir -p "$run/made"
  if [ -f "$run/roku-demoCheck.done" ] && [ "$l" = emitted ]; then
    rsync -a -e "${ssh[*]}" "$host:everyui-builds/full/clone/roku/out-roku" "$run/made/" &&
      /data/storage/everyui-scratch/scripts/lint.sh "$run/made/out-roku" > "$run/lint.log" 2>&1
  fi
  if [ -f "$run/android-packageApk.done" ] && [ "$l" = android ]; then
    rsync -a -e "${ssh[*]}" "$host:everyui-builds/full/clone/android/out-apk" "$run/made/"
  fi
  printf '%s\t0\t0\n' $(($(date +%s) - began)) > "$at.cost"; echo $code > "$at.status"; [ $code = 0 ] || all=1
done
exit $all
