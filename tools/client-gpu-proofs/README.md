# Native source census and client GPU data proofs

Experimental source tools for CIM Render. They read an existing authorized local original
Minecraft/NeoForge 1.21.1 installation and modpack. No game assets, private worlds,
screenshots, audio recordings, credentials, or source-mod implementation code are included
in this directory. The supplied Java code is opt-in observation instrumentation only.

## Scope and evidence

Run each standalone source probe in a separate private, unmodified original source client
profile with the exact installed mod binaries. Never add these diagnostic mods to the owner's
live server or multiplayer player profile. The probes only read native registries and models.
They do not render screenshots as a serving mechanism. Actual context-dependent model data,
block entities, fluids, collision behavior, gameplay, original lighting, and shader-world
rendering need separate paired real-client evidence.

1. `atlas`: actual stitched source block/item atlas. Captures original decoded PNG sheets,
   actual animation metadata, frame dimensions/atlas bounds and native registered item/block
   counts, not screenshots. Enable `-Dcim.nativeAtlasProof=/absolute/fresh/output`.
   Optional `-Dcim.nativeAtlasProof.titleOnly=true`.
2. `state`: actual native source state IDs and canonical strings, verifies every native
   IdMapper round trip. Enable `-Dcim.nativeStateProof=/absolute/fresh/output` on title screen.
   Wire ID = native ID + 1 in the client state protocol; 0 is unknown, not air.
3. `base-model`: actual source baked MODEL data in ModelData.EMPTY with two original
   position-dependent seeds; records original packed quads, cull buckets, layers, sprite
   identities, tint/shade/AO. Enable `-Dcim.nativeBaseModelProof=/absolute/fresh/output`
   and `-Dcim.nativeBaseModelRegistry=/absolute/state/registry.json`.
   This is a title-screen base model census, never arbitrary context parity.
4. `shape`: actual default/empty-neighbor source shape, collision, selection, visual,
   occlusion and default sounds/properties. Enable `-Dcim.nativeShapeProof=/absolute/fresh/output`
   and `-Dcim.nativeShapeRegistry=/absolute/state/registry.json`.
   No fake hardness for config-dependent values; real world context and authority are required.

Build with JDK21 and the local original NeoForge compiler classpath:
```bash
JAVA_HOME=/path/to/jdk21 CIM_SOURCE_CLASSPATH='local:authorized:source:jars' \
  ./compile-source-probes.sh /path/to/private-output
```

The Python tools require Python 3, Pillow (texture analysis), and NumPy (ray oracle).
Use --help for explicit paths. A complete native probe writes a complete.json receipt;
a partial or failed run must not count as complete. Generated data stays outside Git.

## Measured original installed source scope, December 30, 2026

- 77,600 native source state IDs / 2,524 blocks / 3,243 items; 4,622 native stitched sprites,
  145 animated, zero sprite-capture gaps.
- 72,466 native title-screen base MODEL states, 4,974 non-MODEL, 160 explicit
  native tripwire weather-layer gaps; 30,001 immutable source base geometry programs,
  485,089 original quads, no missing original sprite identity.
- Full-cube source data: 3,878 two-seed candidates, 1,291 exact face programs, 2,251
  simple untinted/solid/no-baked-light candidates, 820 compact programs/12 UV transforms.
  2,134 also pass native empty-neighbor full collision/occlusion/no-offset/no-emission
  gates; actual world/context validation remains required.
- General immutable base quad encoding: 107,442 unique complete records, 11,207 raw
  attribute words, 4,997,653 exact attribute/reference checks. These are source assets,
  not a server-generated per-block mesh.
- Source native base shapes: all state shape fields captured, 2,190 distinct shape programs,
  10,223 exact AABBs and 116 original default sound profiles; 2,144 explicit hardness
  fields require source config. No claim contextual collision or mining equivalence.
- Partial geometry CPU proof uses original ladder, stair, slab, wall torch and lever,
  a one-cell geometry halo, 4,096 independent ray comparisons. Own-cell-only traversal
  misses source overhanging geometry. This is a two-sided geometry proof, not alpha,
  lighting, dynamic or stock-world parity.

All figures identify actual local proof denominators; do not imply full mod rendering.
