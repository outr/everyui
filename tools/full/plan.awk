# One run of an edition's specs cut into shards of about `target` seconds, each a process of its own (tools/full/full.sh).
#
#   awk -f plan.awk -v edition=jvm -v run=quick -v renderer=quick -v scale=- -v target=150 -v out=<dir> \
#     times.tsv names.tsv <the run's specs>
#
# times.tsv: edition, run, spec, test (none: the whole spec), seconds. names.tsv: spec, test, for each spec long enough
# to be cut (over `target`, and more than one subject: the words before its first " should "), a subject's tests kept in
# one shard, since they share what the first of them ran. A spec's time is this run's own, else the other renderer's or
# edition's of it, else 3 seconds; one it knows nothing of is run like any other.
#
# The specs keep sbt's order within a shard, and QtIdleSpec, where the run has it, ends every one: it hears what the
# specs before it left running. The specs that run podman (QtFloor*) are a shard apart, outside the box.
#
# Writes <out>/<shard>.what (SpecRun.asked) and <out>/<shard>.run (edition, renderer, scale, boxed), and prints each
# shard's seconds and name.
BEGIN { FS = "\t"; n = 0; nspecs = 0 }
FILENAME ~ /times\.tsv$/ {
  k = $1 SUBSEP $2 SUBSEP $3 SUBSEP $4; t[k] = $5
  if (!($3 SUBSEP $4 in any) || $5 > any[$3, $4]) any[$3, $4] = $5
  next
}
FILENAME ~ /names\.tsv$/ { tests[$1, ++count[$1]] = $2; next }
{ specs[++nspecs] = $1 }

function seconds(spec, test) {
  if ((edition, run, spec, test) in t) return t[edition, run, spec, test]
  if ((edition, "quick", spec, test) in t) return t[edition, "quick", spec, test]
  if ((spec, test) in any) return any[spec, test]
  return test == "" ? 3 : 0
}
function open_shard() { n++; body = ""; total = 0 }
function close_shard(boxed,    name) {
  if (body == "") return
  name = sprintf("%s-%s-%02d", edition, run, n)
  if (idle != "" && boxed) { body = body idle "\n"; total += seconds(idle, "") }
  printf "%s", body > (out "/" name ".what"); close(out "/" name ".what")
  printf "%s\t%s\t%s\t%d\n", edition, renderer, scale, boxed > (out "/" name ".run"); close(out "/" name ".run")
  printf "%d\t%s\n", total + 0.5, name
  open_shard()
}
function subject(test,    i) { i = index(test, " should "); return i ? substr(test, 1, i - 1) : test }

END {
  open_shard()
  for (i = 1; i <= nspecs; i++) if (specs[i] ~ /\.QtIdleSpec$/) idle = specs[i]
  for (i = 1; i <= nspecs; i++) {
    s = specs[i]
    if (s == idle) continue
    if (s ~ /\.QtFloor/) { floors = floors s "\n"; continue }
    d = seconds(s, "")
    if (d > target && count[s] > 1) {
      # its subjects, each with its tests, cut where a shard is full
      close_shard(1)
      was = ""; group = ""; gsec = 0
      delete gbody; delete gtime; g = 0
      for (j = 1; j <= count[s]; j++) {
        sub_ = subject(tests[s, j])
        if (!((s, sub_) in at)) { at[s, sub_] = ++g }
        gbody[at[s, sub_]] = gbody[at[s, sub_]] s "\t" tests[s, j] "\n"
        gtime[at[s, sub_]] += seconds(s, tests[s, j])
      }
      for (j = 1; j <= g; j++) {
        if (body != "" && total + gtime[j] > target) close_shard(1)
        body = body gbody[j]; total += gtime[j]
      }
      close_shard(1)
      continue
    }
    if (body != "" && total + d > target) close_shard(1)
    body = body s "\n"; total += d
  }
  close_shard(1)
  if (floors != "") { body = floors; total = 60; close_shard(0) }
}
