#!/usr/bin/env bash
# Regenerates the production test items in pack/ with SpinModelGen (stage 3, live check 4).
# Every spin item is shown with a translation-only display (identity rotation and scale).
# Orientation and size are baked into separate generated models (--rot-y, --scale).
# usage: gen-pack.sh CLASS_DIR   (CLASS_DIR holds the javac output of SpinModelGen.java)
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
C=${1:?class dir}
P="$HERE/pack"
WOOL="north=minecraft:block/red_wool,south=minecraft:block/green_wool,east=minecraft:block/blue_wool,west=minecraft:block/yellow_wool"
BRICKS="north=minecraft:block/bricks,south=minecraft:block/bricks,east=minecraft:block/bricks,west=minecraft:block/bricks"
rm -f "$P/assets/cimtest/models/item/spin_y_neg.json" "$P/assets/cimtest/items/spin_y_neg.json"
G=(java -XX:-UsePerfData -cp "$C" SpinModelGen --pack "$P")
"${G[@]}" --name spin_y_a --axis y --rpm 0 --box 2,0,6,14,16,10 --tex "$WOOL"
"${G[@]}" --name spin_y_big --axis y --rpm 2 --box 3,0,3,13,16,13 --tex "$BRICKS"
"${G[@]}" --name spin_x_rod --axis x --rpm 3 --box 0,6,6,16,10,10 --tex "$WOOL"
"${G[@]}" --name spin_y_a_r90 --axis y --rpm 0 --rot-y 1 --box 2,0,6,14,16,10 --tex "$WOOL"
"${G[@]}" --name spin_y_a_s50 --axis y --rpm 0 --scale 0.5 --box 2,0,6,14,16,10 --tex "$WOOL"
"${G[@]}" --name control_y --unmarked --box 2,0,6,14,16,10 --tex "$WOOL"
