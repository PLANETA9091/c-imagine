#!/usr/bin/env python3
"""THE CONTENT-CONTRACT PARITY JOIN (owner directive 2026-12-23, the
content matrices): joins two same-shaped contract TSVs — the emitter file
shape `key-col1 TAB key-col2 ... TAB payload-cols` — produced by the
cimscene content emitters on BOTH stacks (real NeoForge truth vs the
c-imagine layer) and asserts the rows carry IDENTICAL payloads.

One joiner, three contracts (the emitter files it reads):
  collision.tsv        --key-cols 3  (ns, block, state -> boxes)
  occlusion.tsv        --key-cols 3  (ns, block, state -> the transparency
                                       contract fields)
  entity-construct.tsv --key-cols 2  (ns, entity -> result)

Modes (the flip law — a channel is born REPORT-FIRST and gates only after
its datum measured stable x2, the sound/particle precedent):
  --mode report  the verdict is printed, gaps are named, exit 0 ALWAYS —
                 the run stays green and the gaps ride the artifacts
  --mode gate    the verdict reds (exit 1) on any gap

A missing row on either side is a gap: an emitter that died on one stack
must not silently compare empty-vs-empty (the coverage-gate law).

Usage:
    contract-diff.py --key-cols 3 [--mode report] truth-collision.tsv layer-collision.tsv
"""
import argparse
import sys

MAX_ROWS = 200  # bound the printed diff; the full lists live in the artifacts


def load_rows(path, label, key_cols):
    """key tuple -> payload string (the tab-joined remainder)."""
    rows = {}
    with open(path, encoding="utf-8") as f:
        header = f.readline().rstrip("\n")
        cols = header.split("\t")
        if len(cols) <= key_cols:
            sys.exit(f"{label}: header has {len(cols)} cols, need > {key_cols}: {header!r}")
        for ln, line in enumerate(f, start=2):
            line = line.rstrip("\n")
            if not line:
                continue
            parts = line.split("\t")
            if len(parts) != len(cols):
                sys.exit(f"{label}:{ln}: bad row width {len(parts)} != {len(cols)}: {line!r}")
            key = tuple(parts[:key_cols])
            payload = "\t".join(parts[key_cols:])
            if key in rows:
                sys.exit(f"{label}:{ln}: duplicate row {key}")
            rows[key] = payload
    return rows


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--key-cols", type=int, default=3)
    ap.add_argument("--mode", choices=("report", "gate"), default="report")
    ap.add_argument("truth")
    ap.add_argument("layer")
    a = ap.parse_args()

    truth = load_rows(a.truth, "truth", a.key_cols)
    layer = load_rows(a.layer, "layer", a.key_cols)

    red = False
    keys = sorted(set(truth) | set(layer))
    print(f"truth rows={len(truth)} layer rows={len(layer)} keys={len(keys)}")
    deltas = 0
    for k in keys:
        t, l = truth.get(k), layer.get(k)
        if t is None:
            print(f"MISSING-IN-TRUTH\t{'/'.join(k)}\tlayer={l!r}")
            red = True
        elif l is None:
            print(f"MISSING-IN-LAYER\t{'/'.join(k)}\ttruth={t!r}")
            red = True
        elif t != l:
            deltas += 1
            print(f"PAYLOAD-DELTA\t{'/'.join(k)}\ttruth={t!r}\tlayer={l!r}")
            red = True
        if deltas >= MAX_ROWS:
            print(f"... +{len(keys) - MAX_ROWS} more keys not printed (full join in the artifacts)")
            break

    if red:
        if a.mode == "gate":
            print("CONTRACT PARITY: RED — the stacks do not serve identical contracts")
            sys.exit(1)
        print("CONTRACT PARITY: REPORT — gaps named above (report-first, "
              "the flip law gates after measured stable x2)")
        sys.exit(0)
    print("CONTRACT PARITY: GREEN — identical contracts across stacks")


if __name__ == "__main__":
    main()
