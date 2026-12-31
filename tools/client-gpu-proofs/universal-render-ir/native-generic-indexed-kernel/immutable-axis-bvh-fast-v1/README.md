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
