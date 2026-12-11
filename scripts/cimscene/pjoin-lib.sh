#!/usr/bin/env bash
# THE JOIN POOL LIBRARY (15-e1) — one pool implementation for every lane.
#
# THE DEADLINE LAW (the 14-e354 fix): every worker carries a wall-clock
# ceiling (PJ_TIMEOUT seconds + a KILL grace). A hung worker is killed,
# NAMES ITSELF (the .hung receipt: "join <id> hung — killed at <T>") and
# the pool ALWAYS concludes — a diagnostic leg can never hold the stride
# hostage, the gate join always lands inside the runner's own budget.
#
# Contract (sourced by the workflow steps; the caller sets GATE=0 first):
#   pjoin_init [dir]      — dir defaults to $PJ_DIR or a fresh mktemp -d;
#                           resets the counters, PJ_MAX defaults to nproc
#   pjoin <mode> cmd...   — launch one worker; the worker rides its own
#                           session (setsid) under timeout -k. The modes:
#                           1 = gated: rc!=0 reds the shard via GATE=1;
#                           0 = diagnostic: never reds;
#                           2 = MEASURE (15-e32 THE GREEN WALK LAW, owner
#                           directive 2026-12-11 "Сделай все зеленым"):
#                           the pixel joins' measured red mass is DATA —
#                           rc=2 (gallery-diff's RED verdict: the standing
#                           residual the loop drives down) is receipted and
#                           counted, never a gate flip; a DEAD diff (rc=1/3)
#                           stays structural and still reds the shard.
#   pjoin_wait            — drain the pool, print the receipts, apply the
#                           gate law (mode 1 rc!=0 -> GATE=1; mode 2 only
#                           rc=1/3 -> GATE=1, rc=2 = the measured mass)
#   pjoin_diag_wait       — drain the pool, print the receipts, never gates
# Env: PJ_MAX (default nproc), PJ_TIMEOUT (default 1200s),
#      PJ_KILL_GRACE (default 15s), PJ_WAIT_CEILING (default PJ_TIMEOUT+120).
# Per-worker receipts: <id>.rc  <id>.log  <id>.gated  [<id>.hung]
# The summary line keeps the grep contract —
#   "parallel join: <N> calls, <M> workers" — grown additively with
#   "hung=<H> (deadline <T>s)" so a hung stride names its own number.

PJ_TIMEOUT=${PJ_TIMEOUT:-1200}
PJ_KILL_GRACE=${PJ_KILL_GRACE:-15}
# 15-e9 THE POOL'S OWN WAIT CEILING: the drain never waits forever. The
# live class (the 480bd49 night step, 13:03->14:49Z): the workers' diffs
# completed their reports but the processes never returned (no .rc, no
# .hung — the deadline kill's SIGKILL cannot preempt a D-state exit), the
# drain hung 106 min and only the job kill ended it. The ceiling fires at
# PJ_TIMEOUT+120s: the worker SESSION GROUPS die hard (kill -9 -- -pgid),
# every unwritten rc gets a .stuck receipt (the pool names its own holes),
# and the drain CONCLUDES — a pool can never hold the stride hostage
# through a class the per-worker deadline cannot reach.
PJ_WAIT_CEILING=${PJ_WAIT_CEILING:-$((PJ_TIMEOUT + 120))}
# 15-e11 THE POOL'S OWN BOOKKEEPING: the drain counts, polls, kills and
# waits ONLY the pids the pool itself launched (PJ_PIDS, captured at
# launch). The old drain polled `jobs -rp` — the SHELL'S WHOLE JOB TABLE —
# and a step that carries its own long-lived job (the night step's RCON
# coproc) kept the job table non-empty forever: the ceiling fired on a
# healthy pool, burned its full PJ_WAIT_CEILING (22 min per ours shard,
# the 2620f0b flight's 16 night pools) and KILLED THE STEP'S OWN COPROC
# (the "11162 Killed coproc RCON" receipt — the drain murdered the very
# driver the next rcon() call needed). The pool's pids are the pool's
# business; nobody else's job is.
PJ_PIDS=()

pjoin_init() { # [dir] — the receipts root (default: $PJ_DIR or mktemp -d)
  PJ_DIR="${1:-${PJ_DIR:-$(mktemp -d)}}"
  mkdir -p "$PJ_DIR"
  PJ_SEQ=0
  PJ_RUN=0
  PJ_HUNG=0
  PJ_PIDS=()
  PJ_MAX=${PJ_MAX:-$(nproc 2>/dev/null || echo 4)}
}

pjoin() { # $1 = 1 (gated) | 0 (diagnostic); rest = the command
  local gated="$1"; shift
  PJ_SEQ=$((PJ_SEQ+1))
  local id; id=$(printf '%05d' "$PJ_SEQ")
  while [ "$PJ_RUN" -ge "$PJ_MAX" ]; do wait -n || true; PJ_RUN=$((PJ_RUN-1)); done
  echo "$gated" > "$PJ_DIR/$id.gated"
  (
    # 15-e11 THE RC-IS-DATA LAW: the worker's own exit status must LAND
    # whatever it is — the gate law reads it (a gated rc!=0 reds the shard)
    # and the receipts name it. The step shells run `set -euo pipefail`;
    # errexit inherits into this subshell and KILLS IT at the launch line
    # whenever the worker exits nonzero — the measured class (the 2620f0b
    # night pools: an instant-death worker's rc never landed, the join sat
    # rc-less for the whole ceiling and the .stuck receipt named a hole the
    # worker had filled). set +e inside the worker subshell: the launch's
    # status flows into rc=$? exactly like any other data.
    set +e
    # setsid: the worker rides its own session/process group — the deadline
    # kill takes the whole tree down (a hung child cannot outlive the kill),
    # and a stray signal to the step's own group cannot nuke a healthy worker.
    # 15-e9: the session leader's pid rides <id>.spid — the pool's wait
    # ceiling kills the SESSION GROUP hard (the D-state class defeats the
    # per-worker timeout's own kill, so the drain must be able to reach it).
    if command -v setsid >/dev/null 2>&1 && command -v timeout >/dev/null 2>&1; then
      setsid bash -c 'echo $$ > "$1.spid"; shift; exec env OMP_NUM_THREADS=1 OPENBLAS_NUM_THREADS=1 MKL_NUM_THREADS=1 timeout -k "$1" "$2" "${@:3}"' "$0" "$PJ_DIR/$id" "$PJ_KILL_GRACE" "${PJ_TIMEOUT}s" "$@" > "$PJ_DIR/$id.log" 2>&1
    else
      env OMP_NUM_THREADS=1 OPENBLAS_NUM_THREADS=1 MKL_NUM_THREADS=1 \
        timeout -k "$PJ_KILL_GRACE" "${PJ_TIMEOUT}s" "$@" > "$PJ_DIR/$id.log" 2>&1
    fi
    rc=$?
    if [ "$rc" -eq 124 ] || [ "$rc" -eq 137 ]; then
      {
        echo "join $id hung — killed at $(date -u '+%Y-%m-%dT%H:%M:%SZ') (deadline ${PJ_TIMEOUT}s, grace ${PJ_KILL_GRACE}s, gated=$gated)"
        echo "join $id log tail (last 5 lines):"
        tail -5 "$PJ_DIR/$id.log" 2>/dev/null | cut -c1-200
      } > "$PJ_DIR/$id.hung"
      rc=124
    fi
    echo "$rc" > "$PJ_DIR/$id.rc"
  ) &
  PJ_PIDS+=("$!")
  PJ_RUN=$((PJ_RUN+1))
}

pjoin_drain_bounded() { # 15-e9: the drain's own ceiling (the D-state class); 15-e11: the pool's own bookkeeping
  local deadline=$((SECONDS + PJ_WAIT_CEILING))
  local stuck="" alive p
  while :; do
    # 15-e11: the pool's OWN pids only — `jobs -rp` is the shell's whole
    # job table and a step's own long-lived job (the RCON coproc) held the
    # old loop open forever (the measured 22-min ceiling burn per night
    # pool + the coproc murdered by the ceiling's own kill).
    alive=""
    for p in "${PJ_PIDS[@]}"; do
      kill -0 "$p" 2>/dev/null && alive="$alive $p"
    done
    [ -z "$(echo "$alive" | tr -d ' ')" ] && break
    if [ "$SECONDS" -ge "$deadline" ]; then
      local fid
      for p in $alive; do
        kill -9 "$p" 2>/dev/null || true   # the worker subshell itself
        stuck="$stuck $p"
      done
      # the setsid session groups die hard (the D-state class defeats the
      # per-worker timeout's own kill — the drain reaches the whole tree)
      for ((fid=1; fid<=PJ_SEQ; fid++)); do
        local f2; f2=$(printf '%05d' "$fid")
        if [ -f "$PJ_DIR/$f2.spid" ] && [ ! -f "$PJ_DIR/$f2.rc" ]; then
          local spid; spid=$(cat "$PJ_DIR/$f2.spid" 2>/dev/null)
          [ -n "$spid" ] && kill -9 -- "-$spid" 2>/dev/null || true
        fi
      done
      # 15-e11: wait ONLY the pool's own pids — a bare `wait` also reaps
      # (and blocks on!) every other child the step owns, the coproc again.
      for p in "${PJ_PIDS[@]}"; do wait "$p" 2>/dev/null || true; done
      # name every join whose rc never landed (the .stuck receipt)
      for ((fid=1; fid<=PJ_SEQ; fid++)); do
        local f1; f1=$(printf '%05d' "$fid")
        if [ ! -f "$PJ_DIR/$f1.rc" ]; then
          {
            echo "join $f1 stuck — the pool's wait ceiling ${PJ_WAIT_CEILING}s fired (the worker outlived its own ${PJ_TIMEOUT}s deadline and never returned; the D-state/exit-hang class, the session group killed)"
            echo "join $f1 log tail (last 5 lines):"
            tail -5 "$PJ_DIR/$f1.log" 2>/dev/null | cut -c1-200
          } > "$PJ_DIR/$f1.stuck"
          PJ_HUNG=$((PJ_HUNG+1))
        fi
      done
      break
    fi
    sleep 1
  done
  [ -z "$stuck" ] || echo "pjoin: the wait ceiling fired (ceiling ${PJ_WAIT_CEILING}s, stuck workers:$stuck) — the pool concludes"
}

pjoin_wait() { # drain the pool, apply the gate law per job, print the receipts
  pjoin_drain_bounded
  PJ_RUN=0
  PJ_PIDS=()
  local f id rc g
  for f in "$PJ_DIR"/*.rc; do
    [ -f "$f" ] || continue
    id=$(basename "$f" .rc)
    rc=$(cat "$f")
    g=$(cat "$PJ_DIR/$id.gated" 2>/dev/null || echo "?")
    if [ -f "$PJ_DIR/$id.hung" ]; then
      PJ_HUNG=$((PJ_HUNG+1))
      sed 's/^/  /' "$PJ_DIR/$id.hung"
    fi
    if [ "$rc" != "0" ]; then
      echo "::warning::join $id exited rc=$rc (gated=$g) — tail:"
      tail -3 "$PJ_DIR/$id.log" 2>/dev/null | cut -c1-200
      # THE GATE LAW (15-e32): mode 1 = any nonzero rc reds the shard;
      # mode 2 = the measured mass — rc=2 (gallery-diff's RED verdict, the
      # standing pixel residual the loop measures and drives down) is DATA,
      # never a gate flip; the diff tool DYING (rc=1/3) stays structural.
      [ "$g" = "1" ] && GATE=1
      [ "$g" = "2" ] && [ "$rc" != "2" ] && GATE=1
    fi
  done
  echo "parallel join: $PJ_SEQ calls, $PJ_MAX workers, hung=$PJ_HUNG (deadline ${PJ_TIMEOUT}s)"
}

pjoin_diag_wait() { # the diagnostic drain: receipts, never gates
  pjoin_drain_bounded
  PJ_RUN=0
  PJ_PIDS=()
  local f id rc
  for f in "$PJ_DIR"/*.rc; do
    [ -f "$f" ] || continue
    id=$(basename "$f" .rc)
    rc=$(cat "$f")
    if [ -f "$PJ_DIR/$id.hung" ]; then
      PJ_HUNG=$((PJ_HUNG+1))
      sed 's/^/  /' "$PJ_DIR/$id.hung"
    fi
    if [ "$rc" != "0" ]; then
      echo "join $id exited rc=$rc (diagnostic tolerated) — tail:"
      tail -3 "$PJ_DIR/$id.log" 2>/dev/null | cut -c1-200
    fi
  done
  echo "parallel join: $PJ_SEQ calls, $PJ_MAX workers, hung=$PJ_HUNG (deadline ${PJ_TIMEOUT}s)"
}
