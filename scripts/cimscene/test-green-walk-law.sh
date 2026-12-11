#!/usr/bin/env bash
# THE GREEN WALK LAW FIXTURE (15-e32): the INLINE join step's menu-gate
# reshape, exercised against stubbed menu-sheet.py outputs. The law:
#   - the measured menu reds (the sheet's rc=1 on RED rows) ride the
#     sheet + the join-menu-*.json census — data, never a gate flip;
#   - a sheet that died MID-RUN (no menus.md — the md is written last)
#     reds the shard;
#   - a sheet that produced NO join JSONs (the empty catalog — "no rows
#     proves nothing") reds the shard.
# Exit nonzero on any failure. No JDK, no network — stubs are hand-made.
set -uo pipefail

fails=0
ok()  { echo "PASS: $1"; }
bad() { echo "FAIL: $1"; fails=$((fails+1)); }

# the reshape VERBATIM from .github/workflows/gallery.yml (the INLINE
# pixel join step's menu section), parameterized by $MENU_DIR
menu_gate() {
  set -euo pipefail
  local MODE="$1" MENU_DIR="$2" ROOT="$3"
  cd "$ROOT"
  local MENUS_RC=0
  python3 "$MENU_DIR/stub-sheet.py" "$MODE" \
    --out "$MENU_DIR/menus" --report "$MENU_DIR" || MENUS_RC=$?
  local MENUS_N
  # find, not ls: under pipefail a no-match ls exits 2 and set -e would
  # kill the step BEFORE its own named receipt (the fixture's own catch)
  MENUS_N=$(find "$MENU_DIR" -maxdepth 1 -name 'join-menu-*.json' 2>/dev/null | wc -l)
  echo "menus rc=$MENUS_RC, join JSONs=$MENUS_N"
  local GATE=0
  [ -f "$MENU_DIR/menus/menus.md" ] || { echo "ERR: died before its summary"; GATE=1; }
  [ "$MENUS_N" -gt 0 ] || { echo "ERR: no join JSONs"; GATE=1; }
  echo "GATE=$GATE"
}

# the stub: "reds" = writes two RED menus + menus.md + exits 1 (the
# measured-reds shape); "crash" = dies mid-run (no menus.md, some JSONs);
# "empty" = the empty catalog (menus.md "0 of 0", no JSONs, exit 1)
make_stub() { # $1 = dir
  mkdir -p "$1" && cat > "$1/stub-sheet.py" <<'PY'
import os, sys, argparse, json
mode = sys.argv[1]
ap = argparse.ArgumentParser(); ap.add_argument("--out"); ap.add_argument("--report")
a = ap.parse_args(sys.argv[2:])
os.makedirs(a.out, exist_ok=True)
if mode == "reds":
    for name in ("menu_a", "menu_b"):
        json.dump({"verdict": "RED", "cells": 1, "red": 1, "dynamic": 0, "skipped": 0,
                   "rows": [{"verdict": "RED", "state": name, "ae": 1234}]},
                  open(os.path.join(a.report, f"join-menu-{name}.json"), "w"))
    open(os.path.join(a.out, "menus.md"), "w").write("### Menus: 0 of 2 GREEN, 2 RED, 0 OPEN-FAILED\n")
    print("menus: 0/2 GREEN, 2 RED, 0 OPEN-FAILED"); sys.exit(1)
if mode == "crash":
    json.dump({"verdict": "GREEN", "cells": 1, "red": 0, "dynamic": 0, "skipped": 0,
               "rows": []}, open(os.path.join(a.report, "join-menu-partial.json"), "w"))
    print("stub dies mid-run - no menus.md ever written"); sys.exit(1)
if mode == "empty":
    open(os.path.join(a.out, "menus.md"), "w").write("### Menus: 0 of 0 GREEN, 0 RED, 0 OPEN-FAILED\n")
    print("menus: 0/0 GREEN, 0 RED, 0 OPEN-FAILED"); sys.exit(1)
PY
}

R=$(mktemp -d); make_stub "$R"; mkdir -p "$R/root"
out=$(menu_gate reds "$R" "$R/root" 2>&1)
grep -q "menus rc=1" <<<"$out" && ok "the sheet's rc=1 (the measured reds) is captured, not fatal" || bad "rc shape: $out"
grep -q "GATE=0" <<<"$out" && ok "measured menu reds ride (GATE=0)" || bad "the measured mass gated: $out"

R=$(mktemp -d); make_stub "$R"; mkdir -p "$R/root"
out=$(menu_gate crash "$R" "$R/root" 2>&1)
grep -q "ERR: died before its summary" <<<"$out" && ok "a mid-run crash names itself" || bad "the crash was silent: $out"
grep -q "GATE=1" <<<"$out" && ok "a dead sheet reds the shard (GATE=1)" || bad "a dead sheet hid as green: $out"

R=$(mktemp -d); make_stub "$R"; mkdir -p "$R/root"
out=$(menu_gate empty "$R" "$R/root" 2>&1)
grep -q "ERR: no join JSONs" <<<"$out" && ok "the empty catalog names itself" || bad "the empty catalog was silent: $out"
grep -q "GATE=1" <<<"$out" && ok "the empty catalog reds the shard (GATE=1)" || bad "an absent surface hid as green: $out"

echo "---"
if [ "$fails" = "0" ]; then echo "green walk law fixture: ALL OK"; exit 0; else echo "green walk law fixture: $fails FAILURES"; exit 1; fi
