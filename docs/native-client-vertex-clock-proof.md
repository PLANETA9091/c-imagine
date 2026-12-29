# CIM native-client vertex clock experiment

This experimental lane is **not deployed**. It tests a native vanilla 26.3 resource-pack vertex shader, not a screen-space image replay or client mod. Its input is an actual original registered source instance mesh and source instance payload. The current proof accepts only the observed rotating GLSL schema, not arbitrary scripts or shaders.

## Transport

- Retain the source-derived native baked model and original texture pixels.
- Obtain each actual native target corner with `NativeClientVertexMetadata.java` (26.3 `FaceInfo` and `CuboidRotation`).
- Write a separate data area alongside the unchanged original atlas sheet. Each vertex receives a two-signature record containing its native local offset, original UV and source axis. Vertex shader texture fetch restores the actual UV; the fragment shader still samples original texture pixels.
- Source quaternion is applied by the ordinary static native display transform; per-instance speed and phase use native `custom_model_data.colors`. The bounded codec refuses unrepresentable source states. No fixed world coordinates or source block IDs are necessary for the vertex math.
- Use the original vanilla `Globals.GameTime` for local time, and transform both position and normal before projection and vanilla light mixing. Other item and CIM cracking paths remain untouched by the data branch.

## Actual private fixture evidence, 2026-12-29

- Original submitted source `create:instance/rotating.vert` receipt, native mesh `a95790be49a96081cf60b8d8ef22669acf79ea1c750fcc37b19d5ec1825edd46`, source instance raw hash `44e882d372b00ed153eda60b3b2195b63a2f620acf42ea6b08c7912c97f27020`. 1,276 actual original faces, 5,104 per-corner records, original 1024² texture sheet preserved byte-for-byte in a 2048×1024 data sprite. Source speed −48 degrees/second, phase 22.5 degrees, original axis and quaternion.
- Actual unmodified vanilla 26.3 on a private stock Paper server (zero plugins); two native display entities created once with original model and different native tint state. Four actual frames recorded with no repeated state mutation. Moving ROI changed 7,557, 6,862 and 7,893 pixels; independent stationary control ROI and background ROI changed zero pixels. Before/after server item and transform readbacks identical. No source/server GPU required. These are counts of changed image pixels, not original fidelity metrics.
- Experimental target pack SHA1 `1b38fac9fcded414ffc7d63d7872838093efe52e`. No original mod assets or third-party recordings are committed with this experiment. Native source and real-client fixture input must be generated locally from the authorized installation.

## Open gates

1. Source renderer clock is not the same as world game time in every frame under lag. Establish authoritative synchronization; do not silently approximate source phase. Native `GameTime` wraps after 24,000 ticks. Derive and verify wrap handling and representable source states.
2. Compare the exact same target pose rendered by vertex shader vs native CPU transform, including UV, depth, normals and lighting. Original source-specific material/light behavior is not established by this proof.
3. Source dynamic shader/state translation must be driven by authenticated source shader schema, with exact representability certificates and CPU fallback. Unknown material, deformation, custom shaders or dynamic topology remain explicit gaps. A finite native resource-pack data channel cannot be assumed capable of arbitrary mod code.
4. Only use the live authoritative state, not the independent proof fixture, for real gameplay. Measure server bandwidth, CPU/TPS and actual client performance for large contraptions. Do not equate absence of per-frame transform packets with a proven performance number.

## Follow-up: eliminate cuboid conversion approximation

A direct comparison of native target baked vertices to the source vertex buffer showed the earlier rectangular model conversion enlarged irregular triangles (nearest-source-vertex max residual 0.345 blocks, model extents wider than native source). This is a material limitation of the first clock proof; the moving object is source-derived, not exact source topology.

`stage-client-exact-triangle-proof.py` transports true indexed original source corner positions and original normals directly, using native model faces only as a vertex submission carrier. Source winding and degenerate second triangles are preserved (1,276 nondegenerate plus 1,276 degenerate triangles in this observed mesh). Five original static source sprites are copied pixel-exact with edge padding; UVs derive directly from authenticated native original atlas bounds rather than approximated JSON rectangles. It includes the actual observed source block/sky light coordinates with the original vertex normal and color for this bounded proof. The data atlas float roundtrip is ≤5.35e-8 block units, zero UV texel residual. Actual client visual proof is pending; normal/light material parity and source-time synchronization remain open. No gameplay deployment.

### Exact triangle test results

On the private actual stock Paper + unmodified vanilla 26.3 client, the exact triangle shader (pack SHA1 `52119641bc97b916dbec6328db5b1403e6623347`) rendered two copies of the original source geometry. Four frames: moving ROI changes 7979/7827/7417 pixels; stationary and scene controls 0/0/0; server item/transform readback matched. Original raw source shader executed independently on CPU Mesa llvmpipe over 7 real original clock samples and compared against decoded target metadata/math: 35,728 vertex positions, maximum 3.93e-6 block units, max normal error 3.02e-6, exact source light coordinates. This is native source math evidence plus real vanilla visual motion, not full source/target pixel equality. The source clock was not synchronized in this private fixture. No continuous server updates during the target visual proof.

### Batched native display proof

`stage-client-batch-proof.py` combines two instances (2,552 original source faces) into one ordinary display model. Both refer to the same exact geometry-data texture. Per-part native tint indices read distinct `custom_model_data.colors` entries. The carrier's placement offset stays in the incoming vertex position and the original source local geometry is reconstructed by the shader. Actual stock Paper + vanilla client proof: one native display created, four captures, moving ROI 6,349/7,562/7,143 changed pixels, other part and scene controls zero. Fixed native item/transform readback matches. This establishes independent animations sharing one native entity; arbitrary assembly layout, large-group culling and TPS/FPS still need tests. Pack SHA1 `2a83d3268d77402485f40f4689099d0160e4b11a`.

### Live source native state delta proof

Actual NeoForge source renderer snapshots and actual vanilla target client, independently staged private worlds. The first attempt showed real source state updates but the UI command intended to start motion did not execute while both clients were busy, so it was not a visual transition pass. The second fixture uses a strictly allowlisted, isolated source-client input (`NativeClockFixtureInput.java`) and verifies genuine raw native instance bytes after the real source water commands. `live-client-vertex-state-proof.py` authenticates fresh source session/sequence/payload, matches all static baked state, refuses unrepresentable source speed/phase and sends only native item tint changes to stock Paper over private RCON. Actual 244 fresh source frame receipts, three state observations (initial unchanged, −48°/sec, 0), **two actual target mutations**. Idle screenshot pair changed 0 pixels; powered screenshots changed 7,909 and 7,723 pixels in the right wheel ROI, independent left and entire remaining world unchanged; stopped screenshot pair and final-versus-original idle changed 0 pixels, same initial/final native target readback. The target's own clock computes animation; no continuous matrix stream or backend GPU. This is a private real live transport test, not yet an authoritative shared-world or globally phase-synchronized production deployment.

### Original direct geometry and native chunk draw

`NativeDirectRendererProbe` observes the registered original block entity renderer through real native `BufferBuilder`, preserving raw original BLOCK 32-byte positions, UVs, colors, normals and per-vertex light rather than rounded text. It also optionally observes original `renderBatched` base geometry with actual model data, native material layer and world context. Actual source v3: toolbox base6+direct30 faces, burner base37 plus direct6 smouldering or direct54 kindled, lever base5 and wheel base26; exact source texture atlas ownership for these observed layers. `stage-client-exact-direct-mesh.py` emits coherent actual source snapshot groups, reconstructs exact native positions, original UVs/shading and source 1.21.1 lightmap coordinate sampling (without 26.3's extra half texel). The actual stock vanilla target rendered toolbox, idle burner and active burner snapshots, pack SHA1 `a1e4b1ef7da13f80510fd69dad85547ed42e069e`. Toolbox still needs separate instanced parts; dynamic burner animation and exact source lightmap texture/pixel parity are separate gates, not claimed.

`analyze-native-direct-rigid-parts.py` found 3 rigid groups (6/24/24 faces) in 18 actual source kindled burner meshes, worst position error 6.15e-8 blocks; source UV and light bytes unchanged, normals and colors can change. One rigid group for smouldering over 28 actual unique meshes. This permits fewer source transform updates rather than per-face traffic, but does not yet establish native client-side direct animation.

### Dynamic rigid proof status (not shipped)

Actual three-group active burner rigid analysis is promising, but the first target grid/yaw reconstruction experiment was **rejected**: original raw reference versus split target changed 27,631 pixels while both same-engine repeats changed zero. The head was visibly distorted. Do not deploy that candidate. A replacement explicit 16-bit yaw / 8-bit original uniform grayscale face state, scoped by a double native data-texture signature, retains native translation and reconstructs source geometry locally; proof pack staged, actual vanilla reference comparison pending. User's separate 25589 visual fixture stays on the earlier verified pack (not this failed candidate).

### Native terrain: first actual zero-display proof

The private terrain proof `stage-native-terrain-proof.py` reconstructs
43 actual source burner faces directly in the native 26.3 chunk vertex
shader. Real server receipt verifies the terrain block and absence of
all item displays. The initial note-block carrier was rejected because
native face occlusion hid floor geometry. A private glass carrier
avoids that particular occlusion; **it does not establish correct
collision, transparency layer semantics, or production carrier choice**.
In the V3 test, fixed noon, identical camera, and correct reference
translation (0, 0.5, 0) produced a 720×405 actual target render:
whole-image mean absolute RGB error 0.055377 / 255 against the independent
source-derived item model, burner ROI 0.484925 / 255. Terrain and
reference repeat errors 0.002718 and 0.002924 whole image respectively.
Raw source-to-metadata numerical audit: 172 original vertices, zero
position error, max normal error 2.35e-8, exact light and color bytes.
This is geometry transport and same-target comparison, not direct
native modded-to-vanilla lighting equivalence, dynamic states,
performance, or universal coverage. Optimized terrain shader fetches
11 distinct payload texels; actual target verification of the optimized
candidate is still pending. Do not deploy the QA carrier override.

### Five-state terrain candidate (staged, actual target test pending)

The terrain pack stager accepts an explicit private mapping from original
source states to verified single-state glass block IDs. It refuses
duplicate carriers, unsupported carriers and incomplete source groups.
Five captured states now stage in one pack with 201 genuine raw source
faces: toolbox 36, kindled burner 91, lever base 5, water-wheel base 26,
smouldering burner 43. The lever and wheel still need their separate
dynamic parts; the toolbox may require additional instanced contributions.
This does not make those blocks complete. Actual target comparison is
staged. A standalone PNG scan of actual stock item/block/UI textures and
the candidate pack (3,964 + 3,681 images) found zero unintended
two-marker RGB matches and zero decoding failures; 804 intended
metadata pairs. Actual baked atlas cross-sprite boundaries and sampled
vertex coordinates are additional verification gates.

### Source-era light transfer and native world light (Dec 29)

Actual source 1.21.1 client captured same-camera noon, midnight, and
midnight with a torch, plus native 16×16 RGBA lightmap bytes and original
raw source renderer buffers. The independent ordinary Overworld transfer
evaluation matched all 59 captured lightmaps byte-for-byte (45,312 RGB
channels). Target 26.3 uses a changed GPU lightmap algorithm; candidate
compatibility pass keeps the target's actual per-frame lightmap uniforms,
uses the source-era channel transfer, and is restricted to private
Overworld QA pending exact dimension/weather/status-effect tests.
Actual target stock vs candidate near-floor RGB error against source at
midnight improved 5.81→2.92/255. Other regions mixed; candidate HUD was
visible, so full-frame comparison is not equivalent. Torch still exposed
static vertex light: source burner base all 148 vertices actually track
native center light precisely 128→192; emissive direct 24 vertices stay
full-bright 240. This is measured across 54 native source observations
with identical non-light geometry; new source-center certificate and
target item shader branch are staged, live validation pending.
Source per-section light export and native 26.3 packet proof compile:
actual native 2048-byte nibble layers, no guessed propagation. Source
capture and target chunk rebuild still pending. Do not deploy the QA
light emitter/display/packet fixtures to real worlds. Broad 15-state
terrain run loaded and rendered first state, but terminated due a native
LLVM/llvmpipe SIGSEGV; no full 15-state target pass claimed.

### Actual center-light and native source section follow-up

The same-camera actual target center-light branch now changes with
the torch, without changing its item model. Source side ROI brightness
rose 16.775 RGB levels, target original 7.040, fixed-light compatibility
7.138, center-light 17.730. The torch-lit side source-vs-target error fell
10.937→2.003/255; source smoke is still absent and broader floor error
remains. Independently observed true source light engine exported nine
columns, 26 sections each per sky/block layer: 168 byte-bearing native
2048-byte layers, 156 zero, 144 absent. Source center nibble decode agrees
with actual original reported block/sky values 8/15 and 12/15 under torch;
noon/midnight identical section hash, torch changed. The packet candidate
preserves the target's actual chunk data; actual native client packet test
is in progress. A separate QA switch restores source-era terrain light
lookup coordinates only, leaving ordinary item/UI pipelines untouched.

### Native CPU light solve, delta transport and actual particle observation

Actual unmodified target 26.3 with both local substitute emitters absent
accepted source-native light fields: midnight near-floor error 33.12→0.39,
torch 55.21→0.66 /255 after native chunk+light proof. A separate actual
light-only update test used native 26.3 dirty-section handling, with no
chunk resends: initial 324 sections / 344,064 raw bytes, then changed
source torch field only 8 sections across 6 columns / 16,384 raw bytes.
Actual torch near-floor error 56.86→0.93/255. No substitute light source
was present; only original source arrays arrived. This is a private
transport proof, not integrated into live server.

The original native 1.21.1 CPU `LevelLightEngine` was instantiated anew
on source world states (no original light array copies, no GPU). Original
and independent source recomputation matched all 4,096 block + 4,096 sky
cells at two distinct source light contexts: 16,384/16,384, actual center
8→12 block light and sky 15. Full 3x3 source-column recomputation took
~29–203ms in actual measured fixtures; production needs incremental
updates and authoritative complete state-column input, not a per-tick
whole-world solve. Actual original state snapshots exported 216 sections
(884,736 cells) for the headless engine handoff, zero dynamic-emission
cells in these particular snapshots. Headless backend solve staged,
native dedicated server test pending.

Actual original particles observed using native source ParticleEngine
creation hook: Create BlazeBurnerBlockEntity.spawnParticles created
genuine minecraft:large_smoke (original options, actual provider and
atlas sprite). TorchBlock.animateTick created genuine native smoke and
flame; do not attribute torch particles to burner. Source event/type and
actual age-state receipts, not an invented replay or hardcoded source
effect. General client-native visual tick adapter and live target
delivery remain open. Source visual parity still incomplete.

### Real source wire boundary (Dec 29 13:37)

Actual dedicated source server, actual strict original palette input,
actual CIM frontend binary wire and native engine source bridge.
Initial, torch delta, and unchanged each returned all 147,456 comparable
native source light cells exact. One changed input section / one state,
1,607 native updates, 2.601 ms; unchanged zero updates, 0.388 ms.
Stale source revision rejected. Paper frontend immutable authoritative
chunk/PDC snapshot encoder compiles against the actual 26.3 plugin API;
its live snapshot and per-player packet/revision integration still
require an isolated actual Paper test. No production activation.

Dedicated source visual callback attempt on isolated replica reported
NoSuchMethodError for Create's client-only shouldTickAnimation; the
server distribution stripped it. Zero particle success claimed. Source
original particle observations remain valid; CPU client-distribution
visual callback execution remains a separate requirement.
