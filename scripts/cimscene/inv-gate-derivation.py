#!/usr/bin/env python3
"""THE 91752 SLOT-GATE RE-DERIVATION tool (offline; e299's receipt generator).

Usage: inv-gate-derivation.py [run-dir]  (the dir with report0/ report1/
truthmeta0/ truthmeta1/ as pulled from a gallery run's gallery-report-* and
wall-truth-meta-* artifacts). The default points at the run-46184375011
extraction this receipt was generated from.

Cross-references, per diag-inv page of run 46184375011 (the post gui-light-fix
run):
  * the truth manifest  gallery-inv-<ns>-p<p>.tsv  (the fill state per slot —
    the gate story never modeled it: 91752 = the run-623 EMPTY-slot floor
    73296 x 1.25, applied to EVERY slot),
  * the diag-inv-<ns>-p<p>.json per-slot ae + the calibrated columns
    (ae_identity / ae_rb / swap_ratio / ae_best_shift),
  * the item-lane join-item-<ns>-p<p>.json (the same items measured on the
    wall, the cross-lane scale reference).

Distributions it must name (e297's instruction: measure the slot GEOMETRY and
the manifest fill FIRST, not just re-scale the floor):
  FILL x AE bands for filled slots; the empty-slot families (the 73296
  texture-delta floor vs the content-bearing empties = the stale turn-over
  defect); the ae=0 matching family; whether 91752 sits inside a good-render
  band (misgating) or below the whole disease band (correctly honest).

Prints a per-class table + writes the JSON receipt. READ-ONLY analysis: no
gate is changed here; the gate change lands only if a clean separation
exists, with its own test.
"""
import json
import pathlib
import statistics
import sys

RUN = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "/home/z/my-project/scratch/run75011")
SHARDS = {"0": RUN / "report0", "1": RUN / "report1"}
META = {"0": RUN / "truthmeta0", "1": RUN / "truthmeta1"}
SLOT_GATE = 91752
# bands chosen around the measured anchors: the 73296 empty floor x1.25 =
# 91620, the e287 wall-quality physical floor ~134000 in a 44x44 slot, the
# e287 disease median 216966, the e297 content-bearing empty 260869
BANDS = [0, 40000, 91752, 134000, 170000, 216966, 260869, 10**9]
BAND_NAMES = ["0-40k", "40k-91.7k", "91.7k-134k", "134k-170k",
              "170k-217k", "217k-261k", ">261k"]


def band_of(ae):
    for i in range(len(BANDS) - 1):
        if BANDS[i] <= ae < BANDS[i + 1]:
            return i
    return len(BAND_NAMES) - 1


def load_manifest(shard, ns, page):
    p = META[shard] / "srv-wall" / "c-imagine" / "scenes" / f"gallery-inv-{ns}-p{page}.tsv"
    if not p.exists():
        return None
    fill = {}
    for line in p.read_text().splitlines()[1:]:
        if not line.strip():
            continue
        slot, item = line.split("\t")[:2]
        fill[slot] = item
    return fill


def pct(sorted_vals, q):
    if not sorted_vals:
        return None
    k = max(0, min(len(sorted_vals) - 1, int(round(q / 100 * (len(sorted_vals) - 1)))))
    return sorted_vals[k]


def main():
    rows = []
    for shard, rep in SHARDS.items():
        for f in sorted(rep.glob("diag-inv-*.json")):
            stem = f.stem[len("diag-inv-"):]
            ns, page = stem.rsplit("-p", 1)
            fill = load_manifest(shard, ns, page)
            if fill is None:
                print(f"MISSING manifest for {ns} p{page} (shard {shard})")
                continue
            d = json.loads(f.read_text())
            for s in d["slots"]:
                cal = s.get("calibration", {})
                rows.append({
                    "shard": shard, "ns": ns, "page": page,
                    "slot": s["slot"], "ae": s["ae"],
                    "filled": s["slot"] in fill,
                    "item": fill.get(s["slot"], ""),
                    "ae_identity": cal.get("ae_identity", s["ae"]),
                    "ae_rb": cal.get("ae_rb"),
                    "swap_ratio": cal.get("swap_ratio"),
                    "ae_best_shift": cal.get("ae_best_shift"),
                    "best_shift": cal.get("best_shift"),
                })

    filled = [r for r in rows if r["filled"]]
    empty = [r for r in rows if not r["filled"]]
    print(f"pages: {len(set((r['ns'], r['page']) for r in rows))}  "
          f"slots: {len(rows)}  filled: {len(filled)}  empty: {len(empty)}")

    # 1. the band census
    def census(rs, label):
        counts = [0] * len(BAND_NAMES)
        for r in rs:
            counts[band_of(r["ae"])] += 1
        print(f"--- {label} (n={len(rs)}) ae bands:")
        for n, c in zip(BAND_NAMES, counts):
            if c:
                print(f"    {n:>12}: {c}")
        return counts

    cf = census(filled, "FILLED slots")
    ce = census(empty, "EMPTY slots")

    # 2. the filled percentiles + the identity-vs-shift collapse
    fae = sorted(r["ae"] for r in filled)
    fsh = sorted(r["ae_best_shift"] for r in filled if r["ae_best_shift"] is not None)
    print("--- filled percentiles ae / ae_best_shift (p5/p25/p50/p75/p95):")
    for q in (5, 25, 50, 75, 95):
        print(f"    p{q}: {pct(fae, q)} / {pct(fsh, q)}")

    # 3. the ae=0 matching family + the swap collapse
    zero = [r for r in filled if r["ae"] == 0]
    swap_collapse = [r for r in filled if r["swap_ratio"] is not None and r["swap_ratio"] < 0.9]
    shift_collapse = [r for r in filled if r["ae_best_shift"] is not None
                      and r["ae"] > 0 and r["ae_best_shift"] < 0.5 * r["ae"]]
    print(f"--- filled ae=0 (the matching family): {len(zero)} / {len(filled)}")
    print(f"--- filled swap-collapse (swap_ratio<0.9): {len(swap_collapse)}")
    print(f"--- filled shift-collapse (best_shift < 0.5x identity): {len(shift_collapse)}")

    # 4. the empty-slot families
    ef = [r for r in empty if 0 < r["ae"] <= 91752]
    ec = [r for r in empty if r["ae"] > 91752]
    z = [r for r in empty if r["ae"] == 0]
    print(f"--- empty: ae=0 {len(z)}, floor-band (0<ae<=91752) {len(ef)}, "
          f"content-bearing (>91752) {len(ec)}")
    for r in ec:
        print(f"    CONTENT empty {r['ns']} p{r['page']} {r['slot']} ae={r['ae']} "
              f"best_shift={r['best_shift']}")

    # 5. the stale-inventory signature: the same (slot, ae) across DIFFERENT ns
    seen = {}
    for r in empty:
        if r["ae"] > 0:
            seen.setdefault((r["slot"], r["ae"]), set()).add(r["ns"] + "/p" + r["page"])
    dups = {k: v for k, v in seen.items() if len(v) > 1}
    if dups:
        print("--- STALE signature (same slot+ae on multiple pages):")
        for k, v in sorted(dups.items()):
            print(f"    {k[0]} ae={k[1]}: {sorted(v)}")
    else:
        print("--- stale signature: none within this sample")

    # 6. the 91752 straddle check on the filled band the gate splits
    inside = [r for r in filled if 0 < r["ae"] <= 91752]
    print(f"--- filled 0<ae<=91752 (the gate's GREEN band): {len(inside)}")
    e297 = [r for r in rows if r["ns"] == "dynamictrees" and r["page"] == "0"
            and (r["slot"].startswith("hotbar.4") or r["slot"].startswith("hotbar.5")
                 or r["slot"].startswith("hotbar.6") or r["slot"].startswith("hotbar.7")
                 or r["slot"].startswith("hotbar.8"))]
    print("--- e297 straddle re-measure (dynamictrees p0 hotbar.4-8):")
    for r in e297:
        print(f"    {r['slot']} filled={r['filled']} ae={r['ae']}")

    # 7. THE CROSS-LANE PAIR (by item NAME, not rank): the same item measured
    #    on the wall (join-item, the sprite translation lane) vs in the GUI
    #    slot (diag-inv). The area factor 1936/4096 = 0.472 is the NULL
    #    hypothesis (the same per-px delta at the slot's smaller crop); the
    #    measured ratio names the GUI-owned delta (the e294 render-context
    #    law's own scale).
    def item_rows(shard, ns, page):
        p = SHARDS[shard] / f"join-item-{ns}-p{page}.json"
        if not p.exists():
            return None
        return json.loads(p.read_text())["rows"]

    pair_by_name = {}
    pair_by_rank_ok = 0
    pair_by_rank_bad = 0
    for (ns, page) in sorted(set((r["ns"], r["page"]) for r in rows)):
        shard = next(r["shard"] for r in rows if r["ns"] == ns and r["page"] == page)
        irows = item_rows(shard, ns, page)
        if irows is None:
            continue
        page_rows = [r for r in rows if r["ns"] == ns and r["page"] == page]
        for k, r in enumerate(page_rows):
            if k < len(irows):
                if irows[k].get("state") == r["item"]:
                    pair_by_rank_ok += 1
                else:
                    pair_by_rank_bad += 1
            pair_by_name.setdefault(r["item"], {"slot_ae": r["ae"], "ns": ns})
            # first occurrence wins; the wall lane may repeat the item? keep min
            for ir in irows:
                if ir.get("state") == r["item"]:
                    pair_by_name[r["item"]]["wall_ae"] = ir["ae"]
                    break
    pairs = {k: v for k, v in pair_by_name.items() if "wall_ae" in v}
    print(f"--- cross-lane: rank-aligned names ok={pair_by_rank_ok} bad={pair_by_rank_bad}; "
          f"by-name pairs={len(pairs)}")
    ratios = []
    for k, v in sorted(pairs.items(), key=lambda kv: kv[1]["slot_ae"]):
        if v["wall_ae"] > 0:
            ratios.append((k, v["ns"], v["slot_ae"], v["wall_ae"],
                           round(v["slot_ae"] / v["wall_ae"], 1)))
    rs = sorted(x[4] for x in ratios)
    print(f"--- slot_ae/wall_ae ratio (n={len(rs)}): "
          f"p5={pct(rs,5)} p25={pct(rs,25)} p50={pct(rs,50)} p75={pct(rs,75)} p95={pct(rs,95)} "
          f"(area-factor null = 0.472)")
    print("--- the 10 smallest-ratio pairs:")
    for x in sorted(ratios, key=lambda t: t[4])[:10]:
        print(f"    {x[0]} [{x[1]}] slot={x[2]} wall={x[3]} ratio={x[4]}")
    print("--- the 10 largest-ratio pairs:")
    for x in sorted(ratios, key=lambda t: t[4])[-10:]:
        print(f"    {x[0]} [{x[1]}] slot={x[2]} wall={x[3]} ratio={x[4]}")
    # Spearman rho per ns on the by-name pairs (the e296 reproduction, on the
    # corrected fill state)
    def spearman(xs, ys):
        n = len(xs)
        if n < 3:
            return None
        rx = {v: i for i, v in enumerate(sorted(xs))}
        ry = {v: i for i, v in enumerate(sorted(ys))}
        dx = [rx[a] - ry[b] for a, b in zip(xs, ys)]
        dsq = sum(d * d for d in dx)
        return 1 - 6 * dsq / (n * (n * n - 1))
    print("--- Spearman rho(slot_ae, wall_ae) per ns (by-name pairs):")
    rho_all = {}
    for ns in sorted(set(r["ns"] for r in rows)):
        ks = [k for k, v in pairs.items() if v["ns"] == ns]
        sa = [pairs[k]["slot_ae"] for k in ks]
        wa = [pairs[k]["wall_ae"] for k in ks]
        rho = spearman(sa, wa)
        rho_all[ns] = rho
        print(f"    {ns}: rho={rho} (n={len(ks)})")

    out = RUN / "gate-derivation-receipt.json"
    out.write_text(json.dumps({
        "run": 46184375011, "slot_gate_measured": SLOT_GATE,
        "bands": BAND_NAMES, "filled_bands": cf, "empty_bands": ce,
        "filled_pct": {f"p{q}": pct(fae, q) for q in (5, 25, 50, 75, 95)},
        "filled_pct_shift": {f"p{q}": pct(fsh, q) for q in (5, 25, 50, 75, 95)},
        "zero_filled": len(zero), "swap_collapse": len(swap_collapse),
        "shift_collapse": len(shift_collapse),
        "empty_zero": len(z), "empty_floor": len(ef), "empty_content": len(ec),
        "content_empties": [
            {"ns": r["ns"], "page": r["page"], "slot": r["slot"], "ae": r["ae"]}
            for r in ec],
        "n_filled": len(filled), "n_empty": len(empty),
        "cross_lane_rank_ok": pair_by_rank_ok, "cross_lane_rank_bad": pair_by_rank_bad,
        "cross_lane_pairs": len(pairs),
        "ratio_pct": {f"p{q}": pct(rs, q) for q in (5, 25, 50, 75, 95)},
        "spearman_by_ns": rho_all,
    }, indent=1))
    print(f"receipt -> {out}")


if __name__ == "__main__":
    sys.exit(main())
