#!/usr/bin/env bash
# 15-e30 the atlas census selftest: synthetic boot dumps -> the verdict
# contract (BYTE-IDENTICAL / TXT-DIFFERS + MOVED cells / ABSENT never gates).
set -euo pipefail
cd "$(dirname "$0")"
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT

mk_row() { printf '%s\tx=%d\ty=%d\tw=%d\th=%d\n' "$1" "$2" "$3" "$4" "$5"; }

# boot A and B: byte-identical dumps (two atlases, the belt family inside)
for b in a b; do
  mkdir -p "$TMP/same-$b"
  {
    mk_row "create:andesite_belt_funnel" 296 448 16 16
    mk_row "create:andesite_tunnel[none]" 312 448 16 16
    mk_row "minecraft:block/bamboo_stage0" 0 496 16 16
    mk_row "minecraft:block/bricks" 16 496 16 16
  } > "$TMP/same-$b/minecraft_textures_atlas_blocks.png.txt"
  {
    mk_row "minecraft:item/stick" 0 240 16 16
  } > "$TMP/same-$b/minecraft_textures_atlas_items.png.txt"
done

echo "=== leg 1: byte-identical boots ==="
python3 atlas-census.py "$TMP/same-a" "$TMP/same-b" --json "$TMP/ab1.json" > "$TMP/out1.txt"
grep -q "BYTE-IDENTICAL across 2 boots" "$TMP/out1.txt" || { cat "$TMP/out1.txt"; exit 1; }
python3 - "$TMP/ab1.json" <<'PY' || exit 1
import json, sys
d = json.load(open(sys.argv[1]))
assert d["verdict"].startswith("BYTE-IDENTICAL"), d["verdict"]
assert d["movers"] == {}, d["movers"]
f = d["belt_family"]
assert "create:andesite_belt_funnel" in f, sorted(f)
cells = {(296, 448, 16, 16)}
for c in f["create:andesite_belt_funnel"].values():
    assert tuple(c) in cells, c
print("fixture leg 1 OK")
PY

echo "=== leg 2: a moved belt cell across boots ==="
# boot C: the belt_funnel moved to a different cell (the reshuffle signature)
mkdir -p "$TMP/moved-c"
{
  mk_row "create:andesite_belt_funnel" 480 320 16 16
  mk_row "create:andesite_tunnel[none]" 312 448 16 16
  mk_row "minecraft:block/bamboo_stage0" 0 496 16 16
  mk_row "minecraft:block/bricks" 16 496 16 16
} > "$TMP/moved-c/minecraft_textures_atlas_blocks.png.txt"
{
  mk_row "minecraft:item/stick" 0 240 16 16
} > "$TMP/moved-c/minecraft_textures_atlas_items.png.txt"

python3 atlas-census.py "$TMP/same-a" "$TMP/moved-c" --json "$TMP/ab2.json" > "$TMP/out2.txt"
grep -q "TXT-DIFFERS across 2 boots" "$TMP/out2.txt" || { cat "$TMP/out2.txt"; exit 1; }
grep -q "MOVED" "$TMP/out2.txt" || { cat "$TMP/out2.txt"; exit 1; }
grep -q "1 atlas(es) with moved/absent sprites" "$TMP/out2.txt" || { cat "$TMP/out2.txt"; exit 1; }
python3 - "$TMP/ab2.json" <<'PY' || exit 1
import json, sys
d = json.load(open(sys.argv[1]))
m = d["movers"].get("minecraft_textures_atlas_blocks.png", {})
assert "create:andesite_belt_funnel" in m, sorted(m)
assert m["create:andesite_belt_funnel"]["kind"] == "moved", m
f = d["belt_family"]["create:andesite_belt_funnel"]
vals = {tuple(c) for c in f.values() if c is not None}
assert len(vals) == 2, f
print("fixture leg 2 OK")
PY

echo "=== leg 3: ABSENT never gates (no dirs, no txts) ==="
python3 atlas-census.py --json "$TMP/ab3.json" > "$TMP/out3.txt"
grep -q "ABSENT" "$TMP/out3.txt" || { cat "$TMP/out3.txt"; exit 1; }
mkdir -p "$TMP/empty-x"   # a dir without any txt
python3 atlas-census.py "$TMP/empty-x" --json "$TMP/ab4.json" > "$TMP/out4.txt"
grep -q "ABSENT" "$TMP/out4.txt" || { cat "$TMP/out4.txt"; exit 1; }
python3 - "$TMP" <<'PY' || exit 1
import json, sys, os
assert json.load(open(os.path.join(sys.argv[1], "ab3.json")))["verdict"] == "ABSENT"
assert json.load(open(os.path.join(sys.argv[1], "ab4.json")))["verdict"] == "ABSENT"
print("fixture leg 3 OK")
PY

echo "ALL ATLAS-CENSUS FIXTURE LEGS OK"
