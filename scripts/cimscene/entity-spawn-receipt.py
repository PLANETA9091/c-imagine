#!/usr/bin/env python3
"""THE ENTITY SPAWN/TICK RECEIPT SUMMARY (the content-matrix mobs third leg).

Reads the cimscene entity-spawn.tsv (one row per registered entity type:
namespace TAB entity TAB spawn TAB after) and prints the per-namespace
receipt table plus the after-state breakdown. This is the mobs group's
ACTIONS leg: the construct receipt stops at EntityType.create(level); the
spawn receipt proves the type JOINED the real overworld and TICKED its
window on the server's own tick loop.

Report-first (the flip law): self-removals are real vanilla lifespan
behavior in the window and are REPORTED per reason — never hidden. The
hard classes, pre-registered the day the leg was born:
  - spawn column must not be "not-added"   (constructs ok -> joins the world)
  - after column must not be "error:..."   (an escaping exception is a finding)
A violation exits 1 and the mobs parity job goes red — the honest answer.

Usage: entity-spawn-receipt.py <entity-spawn.tsv>
"""
import sys
from collections import Counter


def main():
    if len(sys.argv) != 2:
        sys.exit("usage: entity-spawn-receipt.py <entity-spawn.tsv>")
    with open(sys.argv[1], encoding="utf-8") as f:
        header = f.readline().rstrip("\n")
        if header.split("\t") != ["namespace", "entity", "spawn", "after"]:
            sys.exit(f"unexpected header {header!r}")
        rows = []
        for ln, line in enumerate(f, start=2):
            line = line.rstrip("\n")
            if not line:
                continue
            parts = line.split("\t")
            if len(parts) != 4:
                sys.exit(f"{sys.argv[1]}:{ln}: bad row {line!r}")
            rows.append(parts)

    per_ns = Counter()
    per_ns_added = Counter()
    spawn_kinds = Counter()
    after_kinds = Counter()
    removed_reasons = Counter()
    removed_ns = Counter()
    hard_not_added = []
    hard_errors = []
    for ns, ent, spawn, after in rows:
        per_ns[ns] += 1
        if spawn.startswith("added"):
            per_ns_added[ns] += 1
        elif spawn.startswith("not-added"):
            hard_not_added.append(f"{ns}:{ent}")
        spawn_kinds["added" if spawn == "added" else
                    "not-added" if spawn.startswith("not-added") else spawn] += 1
        if after.startswith("removed:"):
            reason = after[len("removed:"):]
            removed_reasons[reason] += 1
            removed_ns[ns] += 1
        elif after.startswith("error:"):
            hard_errors.append(f"{ns}:{ent}:{after}")
        after_kinds[after.split(":")[0] if not after.startswith("removed:")
                    else "removed"] += 1

    print("--- entity spawn/tick receipts (truth stack, 20 real ticks) ---")
    for ns in sorted(per_ns):
        print(f"SPAWN\t{ns}\ttotal={per_ns[ns]} added={per_ns_added[ns]}")
    print(f"spawn totals={len(rows)} "
          + " ".join(f"{k}={v}" for k, v in sorted(spawn_kinds.items())))
    print(f"after totals=" + " ".join(f"{k}={v}" for k, v in sorted(after_kinds.items())))
    for reason, n in sorted(removed_reasons.items()):
        print(f"removed-reason\t{reason}\t{n}")
    if removed_ns:
        print("removed-by-ns\t" + " ".join(f"{ns}={n}" for ns, n in sorted(removed_ns.items())))
    verdict = "SPAWN PARITY: GREEN — every constructed type joined the world and ticked clean"
    red = False
    if hard_not_added:
        print("HARD not-added (" + str(len(hard_not_added)) + "): " + " ".join(hard_not_added))
        red = True
    if hard_errors:
        print("HARD errors (" + str(len(hard_errors)) + "): " + " ".join(hard_errors))
        red = True
    if red:
        verdict = "SPAWN PARITY: RED — the hard classes above are the findings"
    print(verdict)
    if red:
        sys.exit(1)


if __name__ == "__main__":
    main()
