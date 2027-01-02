#!/data/storage/everyui-scratch/scripts/bin/lowsh
# Every check before a release, its parts at once: one compile and one link of the clone it is given, the specs cut into
# shards of a process each (shard.sh) taken longest first by `jobs` workers, and the platforms' builds and checks among
# them: three lanes of steps, an sbt each in a box of its own as a shard has (`lanes`), once the clone's own sbt has
# compiled the specs and ended.
#
#   full.sh <clone> <run dir> [<commit>]
#
# <clone>: a clone of EveryUI nothing else uses while this runs, at <commit> where one is given (checked out, detached;
# refused where the clone has changes of its own to tracked files). A clone that has built before starts sooner.
# <run dir>: a new directory for the logs; `summary.txt` in it is what this prints at its end.
#
# FULL_CPUS: the CPUs it may use (everyui.slice's own quota, read as it starts), which FULL_JOBS, the shards at once, follows
# (five for every four CPUs: a shard uses 0.8 of one on the average); FULL_TARGET (150) seconds a shard, FULL_ONLY: the parts run, of "jvm native desktop
# terminal platforms" (all), FULL_RUNS: of a Qt edition's runs, those whose names match this (.*).
#
# FULL_MAC: the Mac the lanes of `macLanes` run on over ssh (mbp; empty: none), beside what runs here (mac.sh); where it
# does not answer, or has no room, they run here as the others do, and that is said.
#
# It ends with status 0 only where every part ran and passed: a spec that did not run, a test of a cut spec that no shard
# ran, a shard that ended badly and a platform's step not reached each fail it, and each test skipped is named.
set -u
S=/data/storage/everyui-scratch; sh=$S/scripts/bin/lowsh; here=$(dirname "$(readlink -f "$0")")
if [ -z "${EVERYUI_FULL_SCOPE:-}" ]; then
  exec systemd-run --user --scope --slice=everyui.slice -q -- env EVERYUI_FULL_SCOPE=1 nice -n 19 "$sh" "$0" "$@"
fi
root=$(readlink -f "$1") || exit 2; run=$(readlink -m "$2"); commit=${3:-}
[ -e "$run" ] && { echo "full: $run is there already"; exit 2; }
[ -f "$root/build.sbt" ] || { echo "full: $root is no clone of EveryUI"; exit 2; }
target=${FULL_TARGET:-150}; only=" ${FULL_ONLY:-jvm native desktop terminal platforms} "; runs=${FULL_RUNS:-.*}
exec 8> "$root/.git/everyui-full.lock"; flock -n 8 || { echo "full: another full run has $root"; exit 2; }
if [ -n "$commit" ]; then
  git -C "$root" diff --quiet HEAD || { echo "full: $root has changes of its own"; exit 2; }
  git -C "$root" checkout -q --detach "$commit" || exit 2
fi
mkdir -p "$run/shards" "$run/box" "$run/queue"; echo "$root" > "$run/root"
# (a commit from before the runner: the build's half of it lent to the clone, and taken back at the end)
lent=()
for f in FullRunPlugin SpecRun SpecShardJvm SpecShardNative SpecNames SmokeShard; do
  [ -f "$root/project/$f.scala" ] || { cp "$here/../../project/$f.scala" "$root/project/" && lent+=("$root/project/$f.scala"); }
done
# (no more shards started while the machine has under 22 GB free, or the slice's programs hold over 40 of its 48 GB; no
# lane under 30, or over 32: its sbt and what that forks grow to some 8)
quota=$(systemctl --user show everyui.slice -p CPUQuotaPerSecUSec --value)
case $quota in *min*|infinity|"") quota=8 ;; *ms) quota=1 ;; *) quota=${quota%%[!0-9]*} ;; esac
cpus=${FULL_CPUS:-$quota}; jobs=${FULL_JOBS:-$((cpus * 5 / 4))}
slice=/sys/fs/cgroup$(systemctl --user show everyui.slice -p ControlGroup --value)
room() {   # [<GB more>]
  [ "$(awk '/^MemAvailable/ {print int($2 / 1048576)}' /proc/meminfo)" -ge $((22 + ${1:-0})) ] &&
    [ "$(awk '$1 == "anon" {print int($2 / 1073741824)}' "$slice/memory.stat")" -lt $((40 - ${1:-0})) ]
}
began=$(date +%s); clock() { local s=$(($(date +%s) - began)); printf '%d:%02d' $((s / 60)) $((s % 60)); }
say() { echo "[$(clock)] $*"; }
finish() { [ ${#lent[@]} = 0 ] || rm -f "${lent[@]}"; }
trap finish EXIT
trap 'say stopped; kill $(jobs -p) 2>/dev/null; exit 130' INT TERM
say "$root at $(git -C "$root" log -1 --format=%h), $cpus CPUs, $jobs shards at once, logs in $run"

# --- the build: each edition's specs written down as soon as they are compiled ------------------------------------
export PATH=/home/mhicks/.local/share/coursier/bin:$PATH VOIDCRAFT_MLS_WEB=/home/mhicks/voidcraft-dev/scratch/mls/out/app/web
# the platforms' steps, in lanes run at once: those of a lane follow one another on its sbt's line (it stops at the first
# that fails), and no step needs what another lane makes. Each lane is one of the `jobs`; about as long as one another
declare -A lanes=(
  [android]="android/compile android/test android/packageApk androidPublished/androidApiCheck
    healthAndroidPublished/androidApiCheck"
  [emitted]="roku/demoCheck tvos/emitSwift compiler/testFull networkJvm/testFull"
  [web]="web/fastLinkJS memory/memoryCheck switchPage/switchCheck callPage/callCheck voicePage/microphoneCheck
    richPage/richCheck workerPage/workerCheck webcheck/strictCheck webcheck/vizioCheck
    webcheck/screenshotCheck webcheck/noticeCheck webcheck/pushModuleCheck seo/testFull terminalDemo/groundCheck
    monacoDesktop/testFull"
)
# those a Mac runs as well as this machine: nothing in them is of Linux's
macLanes="android emitted"; mac=${FULL_MAC-mbp}
if [ -n "$mac" ] && ! "$sh" "$here/mac.sh" "$mac" ready > "$run/mac.log" 2>&1; then
  say "the Mac $mac cannot be used, its lanes run here: $(tail -1 "$run/mac.log")"; mac=""
fi
onMac() { [ -n "$mac" ] && case " $macLanes " in *" $1 "*) true ;; *) false ;; esac; }
editions=(); line=""
for e in jvm native desktop terminal; do
  case $only in *" $e "*) editions+=("$e"); line+="fullExport $e $run; " ;; esac
done
platforms=0; case $only in *" platforms "*) platforms=1 ;; esac
if [ $platforms = 1 ]; then
  # (the page, as build.sbt says and tools/check.sh stage beside the program, which webcheck/strictCheck opens)
  ( cd "$root" && mkdir -p web/out-js && cp web/index.html web/webview.html web/sandbox.html web/out-js/ &&
    cp -r assets/images assets/fonts web/out-js/ && nice -n 19 scala-cli --power package --server=false web --js-es-version es5_1 -o web/out-js/main.js -f \
      > "$run/web-package.log" 2>&1; echo $? > "$run/web-package.status" ) &
fi
if [ -n "$line" ]; then
  ( cd "$root" && "$S/scripts/lowsbt" -J-Xmx10g "${line}shutdown" > "$run/build.log" 2>&1; echo $? > "$run/build.status" ) &
else : > "$run/build.log"; echo 0 > "$run/build.status"; fi

# --- the shards ----------------------------------------------------------------------------------------------------
queue=$run/queue/all; : > "$queue"; : > "$run/runs"; : > "$run/names.tsv"
declare -A left=() named=() running=(); for e in "${editions[@]}"; do left[$e]=1; done
busy=0; toCome=$platforms; laned=0
# (what runs on the Mac takes no shard's place here: `away`)
away=0

start() {   # <shard>
  systemd-run --user --scope --slice=everyui.slice -q -- nice -n 19 "$sh" "$here/shard.sh" "$run" "$1" 8>&- &
  running[$!]=$1; busy=$((busy + 1))
}
# the Mac's lanes, at once: they have a clone of their own there, and wait for nothing here
if [ $platforms = 1 ] && [ -n "$mac" ]; then
  for l in $macLanes; do echo "${lanes[$l]}" > "$run/shards/platforms-$l.what"; done
  "$sh" "$here/mac.sh" "$mac" run "$root" "$run" $macLanes 8>&- & awayPid=$!; away=1
  say "on $mac: $macLanes"
fi
plan() {   # <edition>
  local e=$1 name renderer scale file
  while IFS=$'\t' read -r name renderer scale file; do
    [[ $name =~ ^($runs)$ ]] || continue
    printf '%s\t%s\t%s\n' "$e" "$name" "$run/$e/$file" >> "$run/runs"
    awk -f "$here/plan.awk" -v edition="$e" -v run="$name" -v renderer="$renderer" -v scale="$scale" -v target="$target" \
      -v out="$run/shards" "$here/times.tsv" "$run/names.tsv" "$run/$e/$file" >> "$queue"
  done < "$run/$e/runs"
  case $e in jvm|native) if [[ smoke =~ ^($runs)$ ]]; then
    printf '%s\tsmoke\t-\t1\n' "$e" > "$run/shards/$e-smoke.run"; printf '80\t%s-smoke\n' "$e" >> "$queue"
  fi ;; esac
  unset "left[$e]"; say "$e: compiled, $(awk -F'\t' -v e="^$e-" '$2 ~ e' "$queue" | wc -l) shards to run"
}
# the specs longer than a shard, their tests named by the JVM edition's (Scala Native's own cannot be listed, and its
# tests are held against these at the end)
long() { awk -F'\t' -v t="$target" 'FNR == NR { if ($4 == "" && $5 > t) l[$3]; next } $1 in l' "$here/times.tsv" "$1"; }
ready() {   # an edition compiled: its shards planned
  local e
  for e in "${!left[@]}"; do
    [ -f "$run/$e/ready" ] || continue
    case $e in
      jvm) if [ -z "${named[jvm]:-}" ]; then
          named[jvm]=1; long "$run/jvm/suites" > "$run/shards/jvm-names.what"
          if [ -s "$run/shards/jvm-names.what" ]; then
            printf 'jvm\traster\t1\t1\n' > "$run/shards/jvm-names.run"; start jvm-names; continue
          fi
        elif [ -f "$run/shards/jvm-names.run" ]; then
          [ -f "$run/shards/jvm-names.status" ] || continue
          cp "$run/shards/jvm-names.events" "$run/names.tsv" 2>/dev/null
        fi ;;
      native) case " ${!left[*]} " in *" jvm "*) continue ;; esac ;;
    esac
    plan "$e"
  done
}
# the platforms' lanes, first in the queue (the longest there are), once nothing writes in the clone any more: each has it
# as it is then under a box of its own, and the web lane opens the page packaged in it
lay() {
  [ $toCome = 1 ] && [ -f "$run/build.status" ] && [ -f "$run/web-package.status" ] || return
  toCome=0; local l t what
  local n=0
  for l in "${!lanes[@]}"; do
    onMac "$l" && continue; n=$((n + 1))
    what=""; for t in ${lanes[$l]}; do what+="$t; fullMark ${t/\//-} $run; "; done
    echo "${what}shutdown" > "$run/shards/platforms-$l.what"
    printf 'platforms\tsbt\t-\t1\n' > "$run/shards/platforms-$l.run"; printf '1000\tplatforms-%s\n' "$l" >> "$queue"
  done
  say "platforms: $n lanes to run"
}
# the longest there is room for now, in `next`: a lane 45 seconds after another (its memory is not held at once), and
# whatever room() asks of a shard where nothing else runs
pick() {
  next=""; room || return 1
  next=$(sort -rn "$queue" | head -1 | cut -f2)
  case $next in platforms-*)
    if [ $busy = 0 ] || { [ $(($(date +%s) - laned)) -ge 45 ] && room 8; }; then laned=$(date +%s)
    else next=$(grep -v $'\tplatforms-' "$queue" | sort -rn | head -1 | cut -f2); fi ;;
  esac
  [ -n "$next" ]
}
while :; do
  ready; lay
  while [ -s "$queue" ] && [ $busy -lt "$jobs" ] && pick; do
    grep -vP "\t\Q$next\E\$" "$queue" > "$queue.rest"; mv "$queue.rest" "$queue"
    start "$next"
  done
  for pid in "${!running[@]}"; do
    kill -0 "$pid" 2>/dev/null && continue
    wait "$pid"; code=$?; name=${running[$pid]}; unset "running[$pid]"; busy=$((busy - 1))
    [ -f "$run/shards/$name.status" ] || echo "$code" > "$run/shards/$name.status"
    [ $code = 0 ] || say "FAILED $name"
  done
  [ $away = 1 ] && ! kill -0 "$awayPid" 2>/dev/null && { away=0; say "the Mac is done"; }
  [ $away = 0 ] && [ $busy = 0 ] && [ ! -s "$queue" ] && [ $toCome = 0 ] && { [ ${#left[@]} = 0 ] || [ -f "$run/build.status" ]; } && break
  sleep 1
done
say "the shards are done"
wait

# --- what it came to -----------------------------------------------------------------------------------------------
{
  bad=0; fail() { echo "FAILED  $*"; bad=$((bad + 1)); }
  echo "$(git -C "$root" log -1 --format='%h %s'), $(clock) minutes"
  for e in "${!left[@]}"; do fail "$e: never compiled ($run/build.log)"; done
  [ ${#left[@]} = 0 ] || grep -hE '^\[error\]' "$run/build.log" | head -20
  if [ $platforms = 1 ]; then
    for l in "${!lanes[@]}"; do for t in ${lanes[$l]}; do
      [ -f "$run/${t/\//-}.done" ] || fail "$t: failed, or not reached ($run/shards/platforms-$l.log)"
    done; done
    [ "$(cat "$run/web-package.status")" = 0 ] || fail "the web package ($run/web-package.log)"
    grep -qs ': 0 error(s)' "$run/lint.log" || fail "the Roku lint ($run/lint.log)"
    grep -hE '\*\*\* FAILED|FAILED |^\[error\]' "$run"/shards/platforms-*.log | head -20
  fi
  for r in "$run"/shards/*.run; do
    n=$(basename "$r" .run); c=$(cat "$run/shards/$n.status" 2>/dev/null || echo "never ran")
    [ "$c" = 0 ] || fail "$n: exit $c ($run/shards/$n.log)"
  done
  # every spec there is, in each run, against those that ended; and a cut spec's tests against those that ran
  while IFS=$'\t' read -r e name file; do
    cat "$run"/shards/"$e-$name"-[0-9]*.events 2>/dev/null > "$run/queue/events"
    awk -F'\t' -v what="$e $name" -v names="$run/names.tsv" '
      BEGIN { while ((getline l < names) > 0) { split(l, a, "\t"); gsub(/[ \t]+/, " ", a[2]); want[a[1] SUBSEP a[2]] } }
      FNR == NR { if ($1 == "suite") done[$2] = 1; else { ran[$2]++; got[$2 SUBSEP $5]; k[$3]++ } next }
      { specs++; here[$1]
        if (!($1 in done)) print "FAILED  " what ": " $1 " did not run to its end"
        else if (!ran[$1]) print "FAILED  " what ": " $1 " ran no test" }
      END { for (w in want) { split(w, a, SUBSEP); if (a[1] in here && !(w in got)) print "FAILED  " what ": not run: " a[1] ": " a[2] }
        printf "ran     %s: %d specs, %d passed, %d failed, %d skipped\n", what, specs, k["Success"],
          k["Failure"] + k["Error"], k["Canceled"] + k["Ignored"] + k["Skipped"] + k["Pending"] }' \
      "$run/queue/events" "$file" > "$run/queue/said"
    cat "$run/queue/said"; bad=$((bad + $(grep -c '^FAILED' "$run/queue/said")))
  done < "$run/runs"
  echo "--- tests that failed"
  cat "$run"/shards/*.events 2>/dev/null | awk -F'\t' '$1 == "test" && ($3 == "Failure" || $3 == "Error") {print $2 ": " $5 " | " $6}' | sort | uniq -c
  echo "--- tests skipped"
  cat "$run"/shards/*.events 2>/dev/null | awk -F'\t' '$1 == "test" && $3 ~ /Canceled|Ignored|Skipped|Pending/ {print $2 ": " $5 " | " $6}' | sort | uniq -c
  echo "--- processes left running by a shard"; grep -H '^\[full\] left running' "$run"/shards/*.log | sed "s|$run/shards/||" | cut -c1-200
  echo "--- the longest shards: seconds, CPU seconds, MB"
  for c in "$run"/shards/*.cost; do printf '%s\t%s\n' "$(cat "$c")" "$(basename "$c" .cost)"; done | sort -rn > "$run/costs.tsv"
  head -8 "$run/costs.tsv"
  awk -F'\t' '{s += $1; c += $2} END {printf "all shards: %d s in a row, %d CPU seconds\n", s, c}' "$run/costs.tsv"
  part=""; [ "$only$runs" = " jvm native desktop terminal platforms .*" ] || part=" (only a part was run:$only, runs $runs)"
  [ $bad = 0 ] && echo "PASSED in $(clock)$part" || echo "FAILED: $bad, in $(clock)$part"
} > "$run/summary.txt"
# this run's times as times.tsv has them, for the next one's balance (tools/full/times.tsv, by hand)
for r in "$run"/shards/*-[0-9]*.run; do
  n=$(basename "$r" .run); awk -F'\t' -v n="$n" '{split(n, a, "-"); e = a[1]; r = n; sub(/^[a-z]*-/, "", r); sub(/-[0-9]+$/, "", r)
    if ($1 == "suite") s[$2] = $4 / 1000; else if ($4 > 0) t[$2] = t[$2] sprintf("%s\t%s\t%s\t%s\t%.3f\n", e, r, $2, $5, $4 / 1000)}
    END {for (k in s) {printf "%s\t%s\t%s\t\t%.3f\n", e, r, k, s[k]; if (s[k] > 60) printf "%s", t[k]}}' "$run/shards/$n.events" 2>/dev/null
done | awk -F'\t' '$4 == "" {w[$1 FS $2 FS $3] += $5; next} {print} END {for (k in w) if (k !~ /QtIdleSpec$/) print k "\t\t" w[k]}' | sort > "$run/times.tsv"
cat "$run/summary.txt"
tail -1 "$run/summary.txt" | grep -q '^PASSED'
