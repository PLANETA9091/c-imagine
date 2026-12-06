# 15-e9 — THE VERDICT DELTA (the same-rows law receipt): the fresh flight's
# verdict-summary vs the #687 baseline. Names: the per-family red deltas, the
# byte-identical class (the rows both flights carry with the same ae), the
# dropped rows (the fixes' wins), the NEW rows (a regression's honest name).
import json, re, sys
from collections import defaultdict

def load(path):
    d = json.load(open(path))
    rows = {}  # state -> (shards, ae set)
    for sid, s in d['shards'].items():
        for r in s.get('reds', []):
            m = re.match(r'([\w:-]+(?:\[[^\]]*\])?)\s+ae=(\d+)', r)
            if not m:
                continue
            st, ae = m.group(1), int(m.group(2))
            e = rows.setdefault(st, [set(), set()])
            e[0].add(sid)
            e[1].add(ae)
    return d.get('shards', {}), rows

def fam(st):
    return st.split('[')[0]

new_path = sys.argv[1] if len(sys.argv) > 1 else '/tmp/fresh/verdict-summary.json'
old_path = sys.argv[2] if len(sys.argv) > 2 else '/tmp/flight687/gallery-verdict/verdict-summary.json'
_, new_rows = load(new_path)
_, old_rows = load(old_path)

same, dropped, added = [], [], []
for st, e in new_rows.items():
    if st in old_rows:
        if e[1] & old_rows[st][1]:
            same.append(st)
        else:
            added.append((st, 'ae-changed'))
    else:
        added.append((st, 'new'))
for st, e in old_rows.items():
    if st not in new_rows:
        dropped.append(st)

print(f"rows: new-flight {len(new_rows)}, #687 {len(old_rows)}")
print(f"byte-identical (same ae): {len(same)}")
print(f"dropped (the wins): {len(dropped)}")
print(f"added (the regressions + ae-moved): {len(added)}")

famdelta = defaultdict(lambda: [0, 0])
for st in new_rows:
    famdelta[fam(st)][0] += len(new_rows[st][0])
for st in old_rows:
    famdelta[fam(st)][1] += len(old_rows[st][1])
print("--- per-family shard-row delta (new vs #687, top movers) ---")
delta = sorted(famdelta.items(), key=lambda kv: kv[1][1] - kv[1][0])
for k, v in delta[:14]:
    print(f"{k:60} new {v[0]:4}  old {v[1]:4}  delta {v[0]-v[1]:+5}")
