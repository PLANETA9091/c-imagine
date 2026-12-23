#!/usr/bin/env python3
"""THE ENTITY-CONSTRUCT RECEIPT SUMMARY (the content-matrix mobs leg).

Reads the cimscene entity-construct.tsv (one row per registered entity
type: namespace TAB entity TAB result) and prints the per-namespace
receipt table the parity step summary carries. Report-only: this is the
receipt, never a gate — a non-ok construct is parity content named in the
table (the failure class rides the row), not a red by itself.

Usage: entity-construct-receipt.py <entity-construct.tsv>
"""
import sys
from collections import Counter


def main():
    if len(sys.argv) != 2:
        sys.exit("usage: entity-construct-receipt.py <entity-construct.tsv>")
    with open(sys.argv[1], encoding="utf-8") as f:
        header = f.readline().rstrip("\n")
        if header.split("\t") != ["namespace", "entity", "result"]:
            sys.exit(f"unexpected header {header!r}")
        rows = []
        for ln, line in enumerate(f, start=2):
            line = line.rstrip("\n")
            if not line:
                continue
            parts = line.split("\t")
            if len(parts) != 3:
                sys.exit(f"{sys.argv[1]}:{ln}: bad row {line!r}")
            rows.append(parts)

    per_ns = Counter()
    bad = Counter()
    kinds = Counter()
    for ns, ent, res in rows:
        per_ns[ns] += 1
        if res != "ok":
            bad[ns] += 1
            kinds[res] += 1
    print("--- entity-construct receipts (truth stack) ---")
    for ns in sorted(per_ns):
        note = f" flagged={bad[ns]}" if bad[ns] else ""
        print(f"CONSTRUCT\t{ns}\ttotal={per_ns[ns]}{note}")
    print(f"construct totals={sum(per_ns.values())} flagged={sum(bad.values())}")
    for kind, n in sorted(kinds.items()):
        print(f"flagged-kind\t{kind}\t{n}")


if __name__ == "__main__":
    main()
