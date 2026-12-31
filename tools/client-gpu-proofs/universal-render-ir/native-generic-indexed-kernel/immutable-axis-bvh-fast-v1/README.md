# Exact original native endpoint BVH record capability (CIJ1 ABI2)

The immutable source CIJ1 BVH is frequently a set of exact root-bound endpoints,
particularly when the source native model is an ordinary closed rectangular
solid. Rather than infer a ray hit, skip a source face, introduce a second ray
kernel, or modify source geometry, compact the **actual original seven u32 node
words**. A six-bit endpoint selector and the existing branch/leaf metadata fit
in one three-digit base192 word. Each visited node reads 3 rather than 35 source
map symbols. The source original slab tests, node/triangle visitation, alpha,
material, visibility, tie/depth/lighting operations remain shared and unchanged.
Do not interpret the read count as FPS or as whole-render speed.

CIJ1 header word1 becomes 2; word11 remains actual bounded node count. The vertex
handoff uses bit15 of the existing 16-bit count, consumed and masked inside the
shared fragment BVH traversal. No extra varying. The physical node-address span
is intentionally unchanged; condensed exact records occupy the first 3*n
symbols, remaining 32*n symbols zero. Source material/vertex/index/ordinal and
all contextual/actor/pose sidecar offsets and raw bytes remain unchanged. The
full original native endpoint bound float bit pattern, including signed zero,
comes from the original CIJ1 root AABB. Any original bounding word outside its
root low/high pair is explicitly unqualified and retains the original ABI1.
A separate actor forest with another count consumer must be explicitly adapted
before using ABI2. Do not mix this ABI with an unreviewed alternate traversal.

The immutable bank authentication is mandatory. A compressed page is a new
immutable raw-map identity, never an update patch to an existing presented
bank. `compact_native_axis_bvh.py` requires the original source receipt SHA256;
its resulting native map and immutable bank SHA256 must be repinned in the
source catalog, with the exact candidate shader pack. Header and node encoding
bounds refuse malformed input. A syntactically valid yet unauthorized changed
node is not independently cryptographically authenticated in shader; do not
claim this. Source family-specific selection programs and pose authority are
unchanged. No protected original source files, images, textures, native bank
contents, private scene captures, or generated ZIP are included in source.

CPU proof on actual source corpus: 954 original hash-pinned maps, 476 qualified
(275 strict outward closed six-face boxes), 478 arbitrary fallback. 2,746 nodes,
19,222 original node words exactly reconstructed, 4,600 original triangles
unchanged. 19,040 paired synthetic ray controls, all depth/source triangle/UV/
material and ordered node/triangle visits exact under original source ray
math, including 9,520 backface and 6,588 arbitrary visibility predicate
controls; 39 malformed header or compact code refusals. Original CT selection/
source lighting are unchanged source operations, not rerun by this CPU ray
proof. On 102,790 visited nodes, source node-read symbols 3,597,650 -> 308,370.
Result proof SHA256 1b4ad6e4428e9a044e99e249ee59f877ba7ee86b99f8299a7ce6b132bb522a3b.

`stage_generic_native_axis_bvh_fast.py STOCK26.3.jar BASE_SOURCE_PACK.zip OUT`
strictly composes the optional node encoding on the shared original GIK vertex
and nearest-fragment anchors. Refuses new independent node-count consumers.
Verified 13 offline links, all unrelated native GUI/gray/see-through variants
unchanged, all non-shader entries untouched, on prior working lit GKL33f base
(new candidate SHA1 3df17ff78cd0ed12102552d1d64cf343060082ec) and separate CT
scheduled opaque source base cc0a953b (new candidate 12fcd5c3e1efa505ca2c8699d182a2ce2bac5364).
No actual NVIDIA link/draw or stock native display measurement of this new
candidate yet. Keep previous actual proven packs and original server unchanged.

`verify_native_axis_bvh_fast.py QA_SOURCE_ROOT OUT` expects the existing five
actual source corpus receipts and native map palette, not synthetic substitutes.
It uses the independent original bank ray oracle and compares exact per-ray
trace/output with original/compact immutable records. CT shifted-sheet material
qualification remains external. An output report is local evidence only.

## Optional exact endpoint vertex capability (CIJ1 ABI3)

All 476 previously admitted original endpoint-node banks also have each actual
original vertex XYZ word exactly equal to a root-axis endpoint. ABI3, separate
from the GIK rendering/actor mode3 footer, preserves ABI2 compact nodes and
stores one three-bit selector per source vertex in the already unused original
node span. Absolute start `h.nodes + 3*actualNodeCount`; original vertex count
must fit `32*actualNodeCount`. All original complete position attributes remain
stored intact, and every original position is independently reconstructed
bit-for-bit. The existing 16-bit vertex-validated node-count varying carries
flags `0x8000` compact nodes and `0x4000` endpoint vertices; masks actual count
`0x3fff`. ABI1/2 stay distinct and supported. No new varying, source mesh
approximation, UV substitution, selected geometry output or source pose result.
All geometry-bank identities repinned, exact original source authority remains.

The native shared fragment position read, used by the same original triangle
ray and terrain source-lighting operation, now reads one native symbol instead
of 3*(attribute index width+5); all eligible sources use width1, so 18 -> 1.
The original source UV/tint/material/ordinal/visibility and hit tie policies
continue unchanged. Independent original source corpus: 9,200 exact source
vertices, 27,600 XYZ binary32 words, 19,222 native BVH words, 4,600 original
triangles, 19,040 paired rays exact, 8 explicit signed-zero controls, 8 malformed
selector/index refusals. 478 arbitrary original banks untouched; no source
vertex interpolation approximations. The same 438,684 synthetic-ray original
position queries 7,896,312 -> 438,684 native symbol reads. Combined node and
position reads 11,493,962 -> 747,054 (93.50% fewer for these exact gathers, **not**
total frame workload/FPS). Source proof SHA256
10ca2ecdbc4ea683cd6562ccd691dc64f6ca000f7b74ffd999e9be409660401f.

`compact_native_axis_vertex.py SOURCE_ABI1.map PALETTE.json OUT
--expected-input-sha256 ORIGINAL_AUTHENTICATED_HASH` emits the qualified ABI3,
ABI2 or unchanged ABI1 plus new native immutable/full map SHA receipts.
`stage_generic_native_axis_vertex_fast.py STOCK.jar ABI2_PACK.zip OUT` is a
strict incremental transform of the previous ABI2 shader candidate. Prior
GKL33f+endpoint vertices candidate SHA1 de3bdbba6e66965621fcb4a5795c558da84be527;
separate scheduled CT source candidate f40ed02722a50c346faf7348fe5d29eeb523c931;
both 13 offline links, all unaffected native variants/resources unchanged.
`verify_native_axis_vertex_fast.py QA_SOURCE_ROOT OUT` performs independent
actual source raw XYZ and per-ray original vs reconstructed geometry proof.
No NVIDIA driver link or stock gameplay draw of this optional variant has yet
been measured; original proven packs remain frozen. No native data/pack
assets are committed.

## Shared source-rank GKL/CT/actor candidate

`compose_generic_native_unified_source_modes.py STOCK.jar RANK_GKL_CT_BASE.zip
ACTOR6_LIT_BASE.zip OUT` composes exact source-only current root GKL33f+scheduled
opaque CT4 rank candidate c187d71b with isolated exact actor mode3/6 light source
candidate d9c067fd, then optional ABI2/3 geometry. Both exact input SHA1 pinned.
Result SHA1 9ade9d6a01812146adf4655248d4e7e8b94e131e, SHA256
e47bae4b1ee76cbf7f8f093bfe68da3bdd61af80d989ff794ac82443aeaf6dab. All 13 native
source variants link offline; exact same GKL/CT/rank original source rule
functions, exact actor3/6 local source pose transforms, exact common original
triangle and actor light-hit functions. GKL mode2 uses fragment mode1 with
source light metadata; CT4 uses mode4; actor source mode3/6 material-only keeps
mode1, optional source actor light uses dedicated fragment mode2. Sideband
interpretation gated by exact mode. No duplicate geometry ray or rank decoder,
no added varying; one original source LightTexture input schema/validation per
stage. Authored actor light local `packed` variable renamed lexically to avoid
known NVIDIA reserved-token syntax failure. Existing non-source GUI/gray/
see-through preprocessor outputs identical and all nonshader entries unchanged.
Actual native source GPU link/gameplay/production compatibility are still not
proved for this **merged** renderer. Existing ABI1 maps remain supported;
ABI2/3 optimized maps require strict source immutable bank/catalog repins and
host transport/admission support before publication. Source original actor
rank transport remaps base192 symbol values losslessly, not arbitrary RGB or
source outputs. CT source remains scheduled opaque; arbitrary translucent
ordered source effects continue explicitly unqualified in this combined lane.

## Native compiler scalar-out correction and host reversible rank wire

The first real NVIDIA legacy merged shader2985175d compiled both stages but
failed actual program link `C1011` at actor VM dynamically indexed uvec4 out
argument. `stage_generic_native_actor_stream_scalar.py BASE_PACK EXPANDED_BASE OUT`
replaces that exact call with scalar out + four ordered explicit component
writes, same original FNV/VM semantic. 4,096 arbitrary u32 original word/FNV
controls exact,13 offline variants link, fragment/all other resources byte
identical. Corrected nonlegacy shared source SHA1
46c73282af871a4ddcdda641da5ee43edc1b03dc, corrected legacy SHA1
ae323e1b5de63ffe418c55604505bfe4a9bfcb24. Actual NVIDIA RTX4050 driver shader-only
legacy corrected link PASS, 38.742 seconds link/38.878 total, peak1,752,272KiB,
minimum host MemAvailable6,905,800KiB; exact private proof SHA256
8ad5c3aeea75f61dd8b2307d066ad1cf213ccc1ace8bfe4a82644129e8171e63.
This is one real active pipeline, not whole-pack cold time, FPS or gameplay.

Production source helper `gallery-plugin/src/main/java/dev/cim/f2v/NativeGikEndpointGeometryAdmission.java`
implements canonical original source ABI1 SHA authentication and reversible
immutable endpoint encoding. It deliberately does not widen existing source
CT/actor/pose/material semantic admission or replace original source geometry.
Existing root rank palette generation must still qualify exact native RGB and
its immutable table. Optional `stage_endpoint_rank_transport_adapter.py ROOT_ORIGINAL_JAVA OUT`
strictly pins original `NativeGikRankPaletteTransport.java` SHA256
f9254bcf3054019f96e02f7ca456284cee63a4d0b09741e58ad781d3eebc0eb4 and emits
private optional source adapter SHA256 d832e97ec43f976e46d2d258b357be41e0d3503fd63e620a6982aaf409ee8da3.
No live patch or generated transformed root class committed. The new
`Generation.transcodeEndpoint(byte[], String)` authenticates canonical source
and old original source identity, `Generation.reverseEndpoint(byte[],String)`
restores exact full original native SHA, `Page.geometryABI()` identifies wire,
`Page.transcodePatch(NativeRenderPageSession.Patch)` is **mandatory** for this
page and keeps original immutable encoded geometry/right rank table bytes even
when a dirty rectangle spans them. Original Generation.transcode/reverse/
transcodePatch old ABI1 behavior unchanged. Source cohorts continue canonical
ABI1 before any optional rank wire conversion. Source resource/geometry identity
changes require new immutable bank, not same-map dynamic patch.

Actual installed JVM25 proof: 1,502 hash-pinned original source maps incl full
fresh mode3/6 actor material/optional source light, active source CT contexts,
actual prior GKL/Burner and redstone native source pair. 935 ABI3 wire / 567
exact ABI1 fallback. Java rank bytes match independent Python on all1,502,
24,608,768 canonical source bytes exact reverse,1,502 full dirty rectangle
crossings exact,13 malformed/immutable mutation refusals and one separately
labeled synthetic mutable wire roundtrip. Actual rank adapter with real stock
MapColor 256-entry original native RGB oracle and original NativeRenderPageSession
entry point:42 actual original actor frame0→5 same-geometry pairs/306 dirty
native rectangles,4 actual casing source context phase transitions/17 native
rectangles all exact final same-map rank bytes; no source semantic widening.
No GPU/native client or throughput claim for new host endpoint wire itself.

Proof prep: `host-endpoint-transport-v1/prepare_host_endpoint_rank_proof.py QA_SOURCE_ROOT OUT`.
Compile helper and `NativeGikEndpointGeometryProof.java` against installed Java;
run with manifest.tsv, original-palette.bin, rank-palette.bin, fixed-rank-tail.bin.
For exact optional adapter proof, stage root original Java source with strict
adapter script; compile with the actual original `NativeRenderPageSession.java`
plus helper and `NativeGikEndpointRankAdapterProof.java`. Arguments are the same
four files + original actual native MapColor log at `QA_SOURCE_ROOT/client-native-page-runtime-proof/palette-factors/native-map-colors.log`
+ rank-params.txt + ct-native-phase-rank.tsv emitted by prep. All native packet
source files and original assets stay local.
