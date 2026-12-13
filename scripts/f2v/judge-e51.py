#!/usr/bin/env python3
"""15-e51 judge read: the palm door's texel-grid widening flight vs the e50 base.

Inputs:
  --verdict51  the e51 flight's verdict-summary.json
  --verdict50  the e50 flight's verdict-summary.json (the byte base)

Reads:
  1. the ledger: total_red_rows, the by_block family deltas (no new families
     beyond the churn band; palm_door must move DOWN or park per the ladder);
  2. the gates: all 16 shards gate=0;
  3. the palm rows: per-state ae deltas (the 36 e50 RED states), the flips
     (RED->GREEN = the state absent from the e51 reds; GREEN->RED = a palm
     state new in the e51 reds);
  4. the non-palm rows: the per-state ae deltas (the churn band check —
     no row crossing the 60k gate either direction, no new class).
"""
import argparse, json, re, sys

def load(path):
    d = json.load(open(path))
    shards = d["shards"]
    reds = {}
    gates = {}
    for sk, sv in shards.items():
        gates[sk] = sv["gate"]
        for r in sv["reds"]:
            m = re.match(r"^(.*?) ae=(\d+)$", r)
            if not m:
                continue
            state, ae = m.group(1), int(m.group(2))
            reds[state] = ae  # a state's row appears once
    fams = d["join_census"]["by_block"]
    total = d["join_census"]["total_red_rows"]
    return total, fams, reds, gates

def fam_of(state):
    return state.split("[")[0] if "[" in state else state

ap = argparse.ArgumentParser()
ap.add_argument("--verdict50", required=True)
ap.add_argument("--verdict51", required=True)
a = ap.parse_args()

t50, f50, r50, g50 = load(a.verdict50)
t51, f51, r51, g51 = load(a.verdict51)

print("== 1. the ledger ==")
print(f"total_red_rows: {t50} -> {t51}  delta {t51 - t50:+d}")
allf = sorted(set(f50) | set(f51))
newf = [f for f in allf if f not in f50]
gadf = [f for f in allf if f not in f51]
print("NEW families in e51:", newf if newf else "none")
print("families GONE in e51:", gadf if gadf else "none")
moved = [(f, f50.get(f, 0), f51.get(f, 0)) for f in allf
         if f in f50 and f in f51 and f50[f] != f51[f]]
for f, x, y in sorted(moved, key=lambda t: -(t[1] - t[2])):
    print(f"  {f:44s} {x:3d} -> {y:3d}  delta {y - x:+d}")

print("\n== 2. the gates ==")
bad = {k: v for k, v in g51.items() if v != 0}
print(f"shards: {len(g51)}, gate!=0: {bad if bad else 'none — all 16 gate=0'}")

print("\n== 3. the palm door rows ==")
p50 = {s: v for s, v in r50.items() if s.startswith("biomesoplenty:palm_door")}
p51 = {s: v for s, v in r51.items() if s.startswith("biomesoplenty:palm_door")}
rg = [s for s in p50 if s not in p51]
gr = [s for s in p51 if s not in p50]
print(f"RED->GREEN (left the ledger): {len(rg)}")
for s in rg:
    print(f"  {s} (was ae={p50[s]})")
print(f"GREEN->RED (joined the ledger): {len(gr)}")
for s in gr:
    print(f"  {s} (now ae={p51[s]})")
both = [s for s in p50 if s in p51]
if both:
    ds = [(s, p51[s] - p50[s]) for s in both]
    better = [x for x in ds if x[1] < 0]
    worse = [x for x in ds if x[1] > 0]
    mean_b = sum(x[1] for x in better) / len(better) if better else 0.0
    mean_w = sum(x[1] for x in worse) / len(worse) if worse else 0.0
    print(f"still-RED: {len(both)} (better {len(better)} mean {mean_b:+.0f} | "
          f"worse {len(worse)} mean {mean_w:+.0f})")
    for s, d in sorted(ds, key=lambda t: t[1])[:8]:
        print(f"  {d:+7d}  {s}")
    if len(ds) > 8:
        print(f"  ... ({len(ds) - 8} more, worst):")
        for s, d in sorted(ds, key=lambda t: -t[1])[:4]:
            print(f"  {d:+7d}  {s}")

print("\n== 4. the non-palm rows (the churn band) ==")
o50 = {s: v for s, v in r50.items() if not s.startswith("biomesoplenty:palm_door")}
o51 = {s: v for s, v in r51.items() if not s.startswith("biomesoplenty:palm_door")}
gone = [s for s in o50 if s not in o51]
new = [s for s in o51 if s not in o50]
print(f"left the ledger: {len(gone)}, joined: {len(new)}")
for s in gone[:6]:
    print(f"  GONE {s} (was ae={o50[s]})")
for s in new[:6]:
    print(f"  NEW {s} (now ae={o51[s]})")
od = [(s, o51[s] - o50[s]) for s in o50 if s in o51]
big = [x for x in od if abs(x[1]) >= 60000]
crossed = [x for x in od if (x[1] >= 60000 and o50[x[0]] < 60000)
           or (x[1] <= -60000 and o50[x[0]] >= 60000)]
print(f"changed rows: {len(od)}, |delta| >= 60000: {len(big)}, gate-crossings: {len(crossed)}")
for s, d in sorted(od, key=lambda t: -abs(t[1]))[:12]:
    print(f"  {d:+7d}  {s}")
