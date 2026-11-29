#!/usr/bin/env python3
"""THE ITEM TINT-BAKE ROW GENERATOR (the 14-e307 calibrator tail).

Turns inv-tint-measure.py's output JSON into visual-tints-items.tsv rows —
the per-ITEM multiplies the F2vPack item channel bakes onto its hosted
sprites. The guards mirror tint-calibrate.py's documented contracts:

  - a solved slot row needs n >= MIN_CONTENT_PX and a finite ratio in
    [0.35, 2.0] on every channel (the sane window);
  - an item's rows must AGREE within TOLERANCE per channel — the median
    across the item's pages rides, a disagreement beyond the tolerance
    REFUSES the item (a per-item bake must never average two different
    lightings — the honest answer for a contested item is no row);
  - a solved median within EPSILON of (1,1,1) is dropped (no measured
    tint — the near-1 class is geometry/AA, never a color lever);
  - mad <= MAD_MAX keeps only the tight clusters (the geometry class
    carries a wide per-pixel MAD spread — measured 0.11-0.45 on the
    configator/minced_beef survivors).

Usage: inv-tint-rows.py <measure.json> [--out visual-tints-items.tsv]
"""
import argparse, json, sys
from collections import defaultdict

import numpy as np

TOLERANCE = 0.06   # tint-calibrate.py's per-channel agreement band
EPSILON = 0.02     # a median this close to 1 = no measured tint
MAD_MAX = 0.06     # the tight-cluster bound (the geometry class spreads 0.11+)
RATIO_MIN, RATIO_MAX = 0.35, 2.0
MIN_N = 40


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("measure", type=str)
    ap.add_argument("--out", default="visual-tints-items.tsv")
    args = ap.parse_args()
    rows = json.load(open(args.measure))
    by_item = defaultdict(list)
    for r in rows:
        if not r.get("ratio"):
            continue
        by_item[(r["ns"], r["item"])].append(r)
    solved, refused, dropped = 0, 0, 0
    lines = [
        "# visual-tints-items.tsv — the ITEM TINT-BAKE channel"
        " (scripts/f2v/inv-tint-rows.py)",
        "# itemId\\tr\\tg\\tb\\tevidence — multiply the item's hosted sprites'"
        " RGB by (r,g,b) at pack build; alpha preserved.",
        "# solved from the inv lane's truth/ours slot medians; the per-texture"
        " row wins over the per-item row (one multiply per pixel).",
    ]
    for (ns, item), rs in sorted(by_item.items()):
        arr = np.array([r["ratio"] for r in rs], dtype=float)
        med = np.median(arr, axis=0)
        med = [round(float(x), 4) for x in med]
        # the sane window on the median
        if not all(RATIO_MIN <= x <= RATIO_MAX for x in med):
            refused += 1
            print(f"REFUSED (window) {item}: {med}")
            continue
        # the near-1 drop
        if all(abs(x - 1.0) <= EPSILON for x in med):
            dropped += 1
            print(f"DROPPED (~1) {item}: {med}")
            continue
        # the per-item agreement: every page's ratio within the tolerance of
        # the median on EVERY channel
        ok = all(all(abs(arr[i][c] - med[c]) <= TOLERANCE for c in range(3))
                 for i in range(len(rs)))
        if not ok:
            refused += 1
            print(f"REFUSED (disagree) {item}: {med} rows={len(rs)}")
            continue
        # the tight-cluster bound: the worst page's mad
        worst_mad = max(r["mad"] for r in rs if r.get("mad") is not None)
        if worst_mad > MAD_MAX:
            refused += 1
            print(f"REFUSED (mad {worst_mad}) {item}: {med}")
            continue
        n_ok = all(r.get("n", 0) >= MIN_N for r in rs)
        if not n_ok:
            refused += 1
            print(f"REFUSED (n) {item}: {med} n={[r.get('n') for r in rs]}")
            continue
        ev = ";".join(f"{item}@diag-inv-{r['ns']}-p{r['page']}:{r['slot']}"
                      f"|n={r.get('n', 0)}|mad={r.get('mad')}" for r in rs)
        lines.append(f"{item}\t{med[0]}\t{med[1]}\t{med[2]}\t{ev}")
        solved += 1
        print(f"SOLVED {item}: {med} pages={len(rs)} mad={worst_mad}")
    out = args.out
    with open(out, "w") as f:
        f.write("\n".join(lines) + "\n")
    print(f"\n{solved} solved, {refused} refused, {dropped} dropped -> {out}")


if __name__ == "__main__":
    main()
