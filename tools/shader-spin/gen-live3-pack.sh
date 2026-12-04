#!/usr/bin/env bash
# Regenerates the stage 3 live check 3 item models and definitions in pack/ with SpinModelGen.
# usage: gen-live3-pack.sh CLASS_DIR   (CLASS_DIR holds the javac output of SpinModelGen.java)
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
C=${1:?class dir}
P="$HERE/pack"
WOOL="north=minecraft:block/red_wool,south=minecraft:block/green_wool,east=minecraft:block/blue_wool,west=minecraft:block/yellow_wool"
rm -f "$P/assets/cimtest/models/item/spin_shaft.json" "$P/assets/cimtest/items/spin_shaft.json" "$P/assets/cimtest/items/control_shaft.json"
java -XX:-UsePerfData -cp "$C" SpinModelGen --pack "$P" --name spin_y_a --axis y --rpm 0 --box 2,0,6,14,16,10 --tex "$WOOL"
java -XX:-UsePerfData -cp "$C" SpinModelGen --pack "$P" --name spin_y_big --axis y --rpm 2 --box 3,0,3,13,16,13 --tex "north=minecraft:block/bricks,south=minecraft:block/bricks,east=minecraft:block/bricks,west=minecraft:block/bricks"
java -XX:-UsePerfData -cp "$C" SpinModelGen --pack "$P" --name spin_x_rod --axis x --rpm 3 --box 0,6,6,16,10,10 --tex "$WOOL"
java -XX:-UsePerfData -cp "$C" SpinModelGen --pack "$P" --name spin_y_neg --axis y --rpm 0 --variant negative --box 2,0,6,14,16,10 --tex "$WOOL"
java -XX:-UsePerfData -cp "$C" SpinModelGen --pack "$P" --name control_y --unmarked --box 2,0,6,14,16,10 --tex "$WOOL"
