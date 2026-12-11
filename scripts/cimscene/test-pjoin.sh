#!/usr/bin/env bash
# THE PJOIN LIB SELFTEST (15-e1): the deadline law's own receipts.
# 1. rc passthrough + the gate law on the gated drain;
# 2. THE DEADLINE LAW: a hung worker is killed at the ceiling, names itself,
#    and the pool CONCLUDES (the healthy sibling is not hostage);
# 3. more jobs than workers: the drain loop recycles the slots;
# 4. a gated hung worker reds the shard.
# Exit nonzero on any failure. No JDK, no network — fixtures are hand-assembled.
set -uo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=pjoin-lib.sh
source "$HERE/pjoin-lib.sh"

fails=0
ok()  { echo "PASS: $1"; }
bad() { echo "FAIL: $1"; fails=$((fails+1)); }

# --- 1. rc passthrough + the gate law ---
GATE=0
PJ_DIR=$(mktemp -d); PJ_MAX=2; PJ_TIMEOUT=60
pjoin_init "$PJ_DIR"
pjoin 1 true
pjoin 0 false
pjoin 1 bash -c 'exit 7'
pjoin_wait
rc1=$(cat "$PJ_DIR/00001.rc"); rc2=$(cat "$PJ_DIR/00002.rc"); rc3=$(cat "$PJ_DIR/00003.rc")
[ "$rc1" = "0" ] && ok "rc passthrough (true -> 0)" || bad "rc1=$rc1"
[ "$rc2" = "1" ] && ok "rc passthrough (false -> 1)" || bad "rc2=$rc2"
[ "$rc3" = "7" ] && ok "rc passthrough (exit 7 -> 7)" || bad "rc3=$rc3"
[ "$GATE" = "1" ] && ok "gate law: gated rc!=0 reds the shard" || bad "GATE=$GATE"

# --- 2. THE DEADLINE LAW (the 14-e354 class) ---
GATE=0
PJ_DIR=$(mktemp -d); PJ_MAX=2; PJ_TIMEOUT=3; PJ_KILL_GRACE=1
pjoin_init "$PJ_DIR"
T0=$(date +%s)
pjoin 0 sleep 300          # the hung join (the no-ceiling class that held the stride hostage)
pjoin 0 true               # the healthy sibling
pjoin_diag_wait
T1=$(date +%s)
D=$((T1-T0))
# each pool counts its own ids (pjoin_init resets PJ_SEQ): the hung one is 00001
[ "$D" -le 15 ] && ok "pool concluded in ${D}s (no hostage, the deadline held)" || bad "pool took ${D}s — the hostage law regressed"
rc=$(cat "$PJ_DIR/00001.rc")
[ "$rc" = "124" ] && ok "hung worker rc=124" || bad "hung rc=$rc"
[ -f "$PJ_DIR/00001.hung" ] && ok "hung receipt exists" || bad "no hung receipt"
grep -q "hung — killed at" "$PJ_DIR/00001.hung" 2>/dev/null && ok "hung receipt names itself (killed at T)" || bad "receipt text missing the law"
grep -q "00001" "$PJ_DIR/00001.hung" 2>/dev/null && ok "receipt names the join id" || bad "receipt misses the id"
grep -q "deadline 3s" "$PJ_DIR/00001.hung" 2>/dev/null && ok "receipt names the deadline" || bad "receipt misses the deadline"
[ "$PJ_HUNG" = "1" ] && ok "hung counter = 1" || bad "PJ_HUNG=$PJ_HUNG"
[ "$(cat "$PJ_DIR/00002.rc")" = "0" ] && ok "healthy sibling unaffected (rc=0)" || bad "sibling rc=$(cat "$PJ_DIR/00002.rc")"

# --- 3. more jobs than workers: the drain loop ---
GATE=0
PJ_DIR=$(mktemp -d); PJ_MAX=2; PJ_TIMEOUT=60
pjoin_init "$PJ_DIR"
for i in 1 2 3 4 5; do pjoin 0 sleep 0.2; done
pjoin_diag_wait
n=$(ls "$PJ_DIR"/*.rc 2>/dev/null | wc -l)
[ "$n" = "5" ] && ok "pool drained 5 jobs on 2 workers" || bad "rc files=$n"

# --- 4. the gated hung worker reds the shard ---
GATE=0
PJ_DIR=$(mktemp -d); PJ_MAX=2; PJ_TIMEOUT=3; PJ_KILL_GRACE=1
pjoin_init "$PJ_DIR"
pjoin 1 sleep 300
pjoin_wait
[ "$GATE" = "1" ] && ok "gated hung worker reds the shard" || bad "GATE=$GATE"
[ "$PJ_HUNG" = "1" ] && ok "gated hang counted" || bad "PJ_HUNG=$PJ_HUNG"

# --- 5. the summary line's grep contract ---
GATE=0
PJ_DIR=$(mktemp -d); PJ_MAX=3; PJ_TIMEOUT=42
pjoin_init "$PJ_DIR"
pjoin 0 true
pjoin_diag_wait | grep -q "parallel join: 1 calls, 3 workers, hung=0 (deadline 42s)" \
  && ok "summary line contract (prefix preserved, hung/deadline named)" || bad "summary line drifted"

# --- 6. THE POOL'S OWN WAIT CEILING (15-e9, the D-state class): the worker
# whose rc never lands (the live 480bd49 night-step hold: the diffs completed
# their reports, the processes never returned, the deadline kill's SIGKILL
# cannot preempt the exit hang) — the drain's ceiling fires, the session
# group dies hard, the .stuck receipt names the hole, the pool CONCLUDES.
GATE=0
PJ_DIR=$(mktemp -d); PJ_MAX=2; PJ_TIMEOUT=3000; PJ_WAIT_CEILING=3
pjoin_init "$PJ_DIR"
T0=$(date +%s)
pjoin 0 sleep 300          # the rc-less worker (the ceiling is the only law left)
pjoin 0 true               # the healthy sibling must not be hostage
pjoin_diag_wait > "$PJ_DIR/drain.out" 2>&1   # bare call: a pipeline would subshell the job table away
grep -q "the wait ceiling fired" "$PJ_DIR/drain.out" && ok "the ceiling names itself" || bad "no ceiling receipt"
T1=$(date +%s)
D=$((T1-T0))
[ "$D" -le 15 ] && ok "pool concluded at the ceiling (${D}s, no hostage)" || bad "pool took ${D}s — the ceiling law regressed"
[ ! -f "$PJ_DIR/00001.rc" ] && ok "stuck worker carries no rc (the honest shape)" || bad "stuck worker wrote an rc"
[ -f "$PJ_DIR/00001.stuck" ] && ok "stuck receipt exists" || bad "no stuck receipt"
grep -q "stuck — the pool's wait ceiling" "$PJ_DIR/00001.stuck" 2>/dev/null && ok "stuck receipt names itself + the deadline" || bad "stuck receipt text missing"
grep -q "log tail" "$PJ_DIR/00001.stuck" 2>/dev/null && ok "stuck receipt carries the worker's log tail" || bad "no log tail in the stuck receipt"
[ "$(cat "$PJ_DIR/00002.rc" 2>/dev/null)" = "0" ] && ok "healthy sibling unaffected (rc=0)" || bad "sibling rc=$(cat "$PJ_DIR/00002.rc" 2>/dev/null)"

# --- 7. THE RC-IS-DATA LAW (15-e11): the step shells run `set -euo pipefail`;
# the old worker subshell inherited errexit and DIED AT THE LAUNCH LINE
# whenever the worker exited nonzero — the measured 2620f0b night pools: an
# instant-death worker's rc never landed, the join sat rc-less for the whole
# ceiling, the .stuck receipt named a hole the worker had filled milliseconds
# after launch, and (the GATE HOLE) a gated rc!=0 could never red the shard.
# The set +e law: the rc lands whatever it is, the gate reads it.
PJ_DIR=$(mktemp -d)
cat > "$PJ_DIR/leg7.sh" <<EOF
set -euo pipefail
source "$HERE/pjoin-lib.sh"
GATE=0
PJ_MAX=2; PJ_TIMEOUT=60
pjoin_init "$PJ_DIR"
pjoin 1 bash -c 'exit 7'
pjoin 0 true
pjoin_wait
echo "LEG7_GATE=\$GATE"
EOF
T0=$(date +%s)
bash "$PJ_DIR/leg7.sh" > "$PJ_DIR/leg7.out" 2>&1
T1=$(date +%s)
D=$((T1-T0))
[ "$D" -le 10 ] && ok "leg7 concluded in ${D}s (rc landed, no ceiling burn)" || bad "leg7 took ${D}s — the rc-is-data law regressed"
[ "$(cat "$PJ_DIR/00001.rc" 2>/dev/null)" = "7" ] && ok "instant-death worker's rc LANDED (exit 7 -> 7)" || bad "rc missing: $(cat "$PJ_DIR/00001.rc" 2>/dev/null)"
[ ! -f "$PJ_DIR/00001.stuck" ] && ok "no stuck receipt (the hole was filled, not made)" || bad "stuck receipt written for a landed rc"
grep -q "LEG7_GATE=1" "$PJ_DIR/leg7.out" && ok "the gate hole is CLOSED (gated rc=7 reds the shard)" || bad "gate law blind to the landed rc"
grep -q "exited rc=7 (gated=1)" "$PJ_DIR/leg7.out" && ok "pjoin_wait names the failure + the tail" || bad "pjoin_wait swallowed the failure"
[ "$(cat "$PJ_DIR/00002.rc" 2>/dev/null)" = "0" ] && ok "healthy sibling unaffected (rc=0)" || bad "sibling rc=$(cat "$PJ_DIR/00002.rc" 2>/dev/null)"

# --- 8. THE POOL'S OWN BOOKKEEPING (15-e11): a step carrying its own long-lived
# job (the RCON coproc) must not hold the drain to the ceiling (the measured
# 2620f0b: 16 night pools burned their full 1320s ceiling each on a HEALTHY
# pool because `jobs -rp` counted the coproc) and the ceiling's kill must
# never murder the coproc ("11162 Killed coproc RCON" — the driver the next
# rcon() call needed). The drain polls/kills/waits the pool's own pids only.
PJ_DIR=$(mktemp -d)
cat > "$PJ_DIR/leg8.sh" <<EOF
set -uo pipefail
coproc RCON { sleep 120; }
source "$HERE/pjoin-lib.sh"
GATE=0
PJ_MAX=2; PJ_TIMEOUT=60; PJ_WAIT_CEILING=6
pjoin_init "$PJ_DIR"
pjoin 0 true
pjoin_diag_wait
if kill -0 "\$RCON_PID" 2>/dev/null; then echo "LEG8_COPROC_ALIVE"; else echo "LEG8_COPROC_DEAD"; fi
kill -9 "\$RCON_PID" 2>/dev/null || true
EOF
T0=$(date +%s)
bash "$PJ_DIR/leg8.sh" > "$PJ_DIR/leg8.out" 2>&1
T1=$(date +%s)
D=$((T1-T0))
[ "$D" -le 4 ] && ok "leg8 drain concluded immediately (${D}s, the coproc owns no seat)" || bad "leg8 took ${D}s — the bookkeeping law regressed (the coproc held the ceiling)"
grep -q "LEG8_COPROC_ALIVE" "$PJ_DIR/leg8.out" && ok "the step's own coproc SURVIVES the drain" || bad "the drain killed the step's coproc"
[ ! -f "$PJ_DIR/00001.stuck" ] && ok "no stuck receipt (the healthy pool is not hostage)" || bad "stuck receipt on a healthy pool"
[ "$(cat "$PJ_DIR/00001.rc" 2>/dev/null)" = "0" ] && ok "worker rc landed (0)" || bad "worker rc missing"
grep -q "hung=0" "$PJ_DIR/leg8.out" && ok "hung counter clean" || bad "hung counter polluted"

# --- 9. THE GREEN WALK LAW (15-e32): mode 2 = the measured mass — rc=2
# (gallery-diff's RED verdict, the standing pixel residual) is DATA and
# NEVER reds the shard; the receipts still name every nonzero rc.
GATE=0
PJ_DIR=$(mktemp -d); PJ_MAX=2; PJ_TIMEOUT=60
pjoin_init "$PJ_DIR"
pjoin 2 bash -c 'exit 2'    # the measured red mass (the diff's RED verdict)
pjoin 2 true                # the green join
pjoin_wait
[ "$(cat "$PJ_DIR/00001.rc" 2>/dev/null)" = "2" ] && ok "measure rc passthrough (exit 2 -> 2)" || bad "measure rc=$(cat "$PJ_DIR/00001.rc" 2>/dev/null)"
[ "$GATE" = "0" ] && ok "green walk law: mode 2 rc=2 (the measured reds) never reds the shard" || bad "GATE=$GATE (the measured mass leaked into the CI conclusion)"

# --- 10. THE GREEN WALK LAW's structural hold: a DEAD diff (rc=1/3) under
# mode 2 still reds the shard — a broken flight can never hide as green.
GATE=0
PJ_DIR=$(mktemp -d); PJ_MAX=2; PJ_TIMEOUT=60
pjoin_init "$PJ_DIR"
pjoin 2 bash -c 'exit 1'    # the diff tool crashed
pjoin 2 bash -c 'exit 3'    # the diff tool's hard-error path
pjoin_wait
[ "$GATE" = "1" ] && ok "green walk law: mode 2 dead diff (rc=1/3) reds the shard" || bad "GATE=$GATE (a dead diff hid as green)"

# --- 11. the mixed pool: the measured mass rides beside a gated failure —
# the mode-1 leg reds, the mode-2 leg rides, both receipted.
GATE=0
PJ_DIR=$(mktemp -d); PJ_MAX=2; PJ_TIMEOUT=60
pjoin_init "$PJ_DIR"
pjoin 2 bash -c 'exit 2'    # the measured reds (data)
pjoin 1 bash -c 'exit 9'    # a structural join failure (the sound lane's law)
pjoin_wait
[ "$GATE" = "1" ] && ok "mixed pool: the mode-1 failure reds while the mode-2 mass rides" || bad "GATE=$GATE (the mixed pool lost the mode-1 law)"
[ "$(cat "$PJ_DIR/00001.rc" 2>/dev/null)" = "2" ] && [ "$(cat "$PJ_DIR/00002.rc" 2>/dev/null)" = "9" ] \
  && ok "mixed pool: both rcs landed as data" || bad "mixed pool rcs: $(cat "$PJ_DIR/00001.rc" 2>/dev/null)/$(cat "$PJ_DIR/00002.rc" 2>/dev/null)"

echo "---"
if [ "$fails" = "0" ]; then echo "pjoin selftest: ALL OK"; exit 0; else echo "pjoin selftest: $fails FAILURES"; exit 1; fi
