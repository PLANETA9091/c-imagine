# Further native renderer hot-path data caching and final composition prune

This source-only follow-up retains the same native source map packet ABI
and existing stock text varying locations as the common aggregate
optimizer. No original mod source/assets, source shader files, pack
binary, generated renderer data, private captures or logs are included.

## Native original Voxy local face-bank cache

Source Voxy geometry and original source material/mip data remain
authoritative. The actual compact face bank fits <=15 material descriptors
on all 121 captured source pages (869 exact descriptors). At the source
vertex prepass, validate the original local sorted native bank directory and
the existing exact body headers. Cache model/face key, source body offset,
palette count and radix fields in 50 bits per original material (up to 24
existing unused flat uint words). Fragment native binary search then
retrieves exact validated raw descriptor metadata, without repeating
directory and native material-header map symbol reads. Original raw mip
pixels and geometry reads are unchanged. Invalid/oversized banks and small
projected source pages retain the old exact lookup path. The projected
threshold (64 pixels/material) is only a choice between identical data
lookup methods, not a graphics/detail reduction.

## Moving source renderer

For a single actual moving resident instance, cache the original vertex-
validated native geometry directory, relative source position and exact
source BVH root in ten otherwise unused flat words. Multiple instances
continue the original path. Source native state and sourceHash were
validated in the vertex; neither is consumed by the remaining fragment
geometry/material/light functions. Current source optical reads for AO are
unchanged. Fragment source environment reuses the already validated native
vertex mode and rereads only the 16 required original source parameters,
with source-known input validation. For equal final raw UV2 corners only,
reuse the identical source lightmap recipe result. The ordinary target
texture-light fallback is unchanged.

## Reproduce

    python optimize_voxy_moving_handoff.py --base OPTIMIZED_A900.zip --linked-dir EXPANDED_VARIANTS --out CANDIDATE
    python verify_voxy_moving_handoff.py --qa PRIVATE_SOURCE_EVIDENCE_ROOT --out PROOF.json

Source-only input pack a900a4401bb58dd7d77dc9cd0aa89459ca4ea1d4.
The private continuation candidate 9c60736aeccf5ba915c0d9c128d202692a51ce92
linked all eight expanded variants; all 29,651 non-text resources exact.
Source semantic/packing proof: 121 original Voxy maps, 869 actual native
face descriptors, 1,500 packed cross-word controls; 16 actual original
single moving resident pages / 16 source program descriptors exact, eight
multi-resident fallback pages. Native Voxy source material lookup avoids
45--54 map symbol reads/candidate when the cache route is selected; native
moving single instance avoids approximately 168--169 repeated source
map symbol reads per candidate pixel. These are source operation counts, not
an actual GPU benchmark. Actual original source GPU renderer/stock target
visual parity and driver compilation/runtime speed remain explicit gates.

## Final composition only: dead private helper pruning

    python prune_dead_common_helpers.py --base FINAL.zip --expect-sha1 EXACT_FINAL_SHA1 --linked-dir EXPANDED_NATIVE_VARIANTS --out PRUNED

Do this AFTER merging all renderer capability branches. Later features
may use currently uncalled helpers. A private CIM shader function is
removed only when its definition is the sole identifier occurrence
(excluding comments) in the raw text AND every one of eight actual expanded
variants; exact normalized function body must agree in all representations.
Iterate to remove only newly unreferenced private routines. Refuse token
concatenation and ambiguous source scope. Native main and legacy HUD source
are byte-identical across raw and expanded variants; all non-text ZIP
entries and varying interfaces must be exact, and all eight expanded text
variants must link.

Private proof on preceding candidate 9c60736a removed 23 vertex and 25
fragment uncalled private helpers (221,433 -> 212,621 and 152,383 -> 142,299
bytes respectively). Final private pack SHA1
8a0950312965a81c06a5e06f9f09cc513cc25306. Dead-code pruning removes
source parser/IR surface, but driver cold-link improvement is not asserted
until measured. Do not deploy the private proof pack on owner server.
