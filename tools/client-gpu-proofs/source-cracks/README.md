# Original source crack projection and mask codec

Uses actual local original 1.21.1 SheetedDecalTextureGenerator CPU API and
the immutable original baked quad data from the native base geometry compiler.
No source game textures, generated model assets or source world data are
included here.

Compile NativeCrackProjectionProof.java with actual original NeoForge JDK21
source classpath. Run with general-geometry/quad-raw.bin and a fresh output
directory. Then run compile-crack-mask.py with that output directory and
the authorized local original source client jar.

Measured original native fixture:
- 107,442 actual original unique quad records / 429,768 native original decal
  vertex observations. 1,719,072 exact native input/output checks.
- Prior approximate face projection differs by >1e-5 for 13,920 vertex UVs
  and at repeated texture texel coordinates for 151,193 observations. Do not
  reuse the approximation as exact source parity.
- 24,356 distinct original local decal UV programs, exact binary identity;
  original ten destroy stages / 2,560 native mask texels packed into 160 uint
  words. 765,362 source mask/blend/projection codec checks.
- Original crumbling blend uses DST_COLOR + SRC_COLOR after alpha cutoff.
  The source geometry UV and mask can be immutable client data while a
  separate authoritative sparse mining-stage event changes per cell.
  No server-generated crack image/model or per-frame geometry is required.

Limitations: actual original source native decal generator invoked in identity
local pose with original base quads. Actual in-world transformed/contextual
geometry, source pose and raster boundaries, framebuffer blend rounding,
native stage/expiry events and owner gameplay still require real paired
render validation. No live server or current pack changes.

## Sparse native stage event wire prototype
Compile NativeCrackEventWireProof.java on JDK25 against the authorized
local stock/Paper 26.3 classpath (including Gson and Netty). Run with the
original raw native field witness JSON (1,728 rows in source order) and
an output JSON path. It selects a known original 8³ subvolume and original
Create casing wire state; the stage events and capacity stress are
controlled test inputs, **not real mining observations**.

Measured 73 native checks using actual ClientboundMapItemDataPacket
STREAM_CODEC and MapItemSavedData.MapPatch application: first stage 5
map-symbol bytes, each subsequent stage 1 byte and abort clear 1 byte,
same-state replacement header+clear bounding patch 2,394 bytes; stay on the
same native MapId. 256-byte reserved tag52 tail, versioned header, 40
six-symbol rows, stable active slots, max stage per cell. Wrong generation,
wrong raw state, stale/unprepared commit, generation mismatch, page
overflow and duplicate references fail closed. Capacity test is synthetic.
Real source mining, delivery/activation and native GPU visualization remain
unproven; renderer must clear/replace the event page in the same atomic
generation patch as actual geometry/raw-state edits and validate physical
carrier identity before preparing events.

NativeCrackSourceStageReplay.java adds an independent replay of an actual
original source mining stage receipt, not invented stage progression.
Compile alongside NativeCrackEventWireProof using the same actual stock
26.3 classpath; pass the actual native registry JSON, actual original
mining stages JSONL and output JSON. Original observed Create brass_block
position (8,-59,9), global source wire49147, cell328 in its aligned 8³
tile. 92 native codec checks, all 10 actual original stage records and
terminal abort accepted; first patch6 bytes and every following stage or
clear1 byte, exact world-coordinate header retained. The other raw cells
are a controlled replay background, not a reconstruction of the original
source world. This is native packet replay of authentic historical
gameplay, not a new live source-to-target interaction or screenshot.
