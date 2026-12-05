#!/usr/bin/env python3
"""THE TORCH RING — the night legs' torch placement (docs/bugs.md #5's live falsifier).

Reads a scene manifest (gallery-<ns>-pN.tsv, the walk's own registry-derived page
manifest: `cell<TAB>x<TAB>y<TAB>z<TAB>state...` rows) and prints the vanilla
`setblock` commands that ring the page's cells with torches — the SAME commands
both legs run on the SAME manifest, so the torch rig is byte-identical.

The ring: eight torches two cells outside the cells' bounding box (the four
corners + the four edge midpoints, deduplicated), each standing ON the floor
level the cells share (the manifest's modal y — the torch needs the solid
floor below, the ground fill lays it). The torch at 2 cells off the edge puts
block light ~9-10 into the outer cells' face-adjacent sample cells — the
level the LiveLight override carries (the falsifier: the display lights at
a torch, at night, exactly like the truth's real block).

Output: one `setblock x y z minecraft:torch` per line, sorted. `--clear`
prints the same positions as `setblock ... minecraft:air` (the leg's restore).
"""
import argparse
import collections
import sys


def cells(path):
    out = []
    with open(path, encoding='utf-8') as f:
        for line in f:
            p = line.rstrip('\n').split('\t')
            if len(p) >= 5 and p[0] == 'cell':
                try:
                    out.append((int(p[1]), int(p[2]), int(p[3])))
                except ValueError:
                    continue
    return out


def ring(positions):
    if not positions:
        return []
    # The floor row: the LOWEST cell y — the torches stand on the ground fill
    # beside the grid's bottom row (the fill lays the floor one below it).
    floor = min(y for _, y, _ in positions)
    xs = [x for x, _, _ in positions]
    zs = [z for _, _, z in positions]
    x0, x1, z0, z1 = min(xs) - 2, max(xs) + 2, min(zs) - 2, max(zs) + 2
    cx, cz = (x0 + x1) // 2, (z0 + z1) // 2
    ring = {(x0, floor, z0), (x1, floor, z0), (x0, floor, z1), (x1, floor, z1),
            (cx, floor, z0), (cx, floor, z1), (x0, floor, cz), (x1, floor, cz)}
    return sorted(ring)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("manifest")
    ap.add_argument("--clear", action="store_true", help="emit air restores instead of torches")
    args = ap.parse_args()
    for x, y, z in ring(cells(args.manifest)):
        block = "minecraft:air" if args.clear else "minecraft:torch"
        print(f"setblock {x} {y} {z} {block}")


if __name__ == "__main__":
    main()
