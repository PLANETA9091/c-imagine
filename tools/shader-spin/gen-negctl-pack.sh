#!/usr/bin/env bash
# Builds negctl-pack/: the production pack plus the negative-control shader (0xE6 decoded with
# the corner map shifted) and the spin_y_neg item. Test pack only; never the production pack.
# usage: gen-negctl-pack.sh CLASS_DIR
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
C=${1:?class dir}
rm -rf "$HERE/negctl-pack"
cp -r "$HERE/pack" "$HERE/negctl-pack"
python3 -I "$HERE/make_negctl_shader.py" "$HERE/pack/assets/minecraft/shaders/core/item.vsh" \
    "$HERE/negctl-pack/assets/minecraft/shaders/core/item.vsh"
WOOL="north=minecraft:block/red_wool,south=minecraft:block/green_wool,east=minecraft:block/blue_wool,west=minecraft:block/yellow_wool"
java -XX:-UsePerfData -cp "$C" SpinModelGen --pack "$HERE/negctl-pack" --name spin_y_neg --axis y --rpm 0 \
    --variant negative --box 2,0,6,14,16,10 --tex "$WOOL"
