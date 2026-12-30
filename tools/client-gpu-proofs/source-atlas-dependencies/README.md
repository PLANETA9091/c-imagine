# Universal stock atlas dependency audit
The actual stock Minecraft 26.3 native client reported missing texture
resources from CIM models even though the exact PNGs already existed in
the pack. Stock SpriteSourceList loads only atlas declarations; arbitrary
source paths outside ordinary block/ and item/ need legitimate declarations.

Compile NativeAtlasMissingSpriteProof.java on JDK25 against the authorized
local stock 26.3 client+library classpath; use the local native library path
from that stock profile. Run with:
1. `--inventory STOCK_CLIENT_JAR CIM_PACK_ZIP inventory.json`
2. `python derive-missing-atlas.py CIM_PACK_ZIP inventory.json fresh-output-dir`
3. `NativeAtlasMissingSpriteProof STOCK_CLIENT_JAR CIM_PACK_ZIP fresh-output-dir/atlas-overlay.zip fresh-output-dir/observed-missing-atlas.json proof.json`

This iterates every packed model's direct texture dependency, compares
actual native stock atlas source IDs, confirms exact provided local
resource bytes, and adds only unresolved existing resources. An exclusive
item-model particle slot goes on the item atlas, other face/shared
resources on block atlas; native MaterialBaker checks items then blocks.
SpriteSourceList resource stack merges the additive declarations.

Actual V54 CIM pack e772b5c…: 10,116 model JSON files, 57 exact existing
resources omitted from the native atlas (44 item particles, 13 AE2 part
textures), 0 direct model texture IDs absent from both native inventory
and local pack. Derived declarations byte-identical to the actual stock
startup warning set. Native stock existing atlas IDs 5,399 → 5,456, no
existing ID removed, 234 checks including exact resource bytes and native
SpriteContents decode, actual MaterialBaker returns that exact decoded
sprite, SingleQuadParticle.Layer.bySprite selects the correct atlas.
This is native CPU source/decode/material resolution, not GPU atlas stitch
or live gameplay proof. 162 separate missing particle slots cannot be
fixed by guessing first-face textures; those require original source
item particle sprite observation. Preserve original pack and validate
actual visual/gameplay and compatibility before installation.
