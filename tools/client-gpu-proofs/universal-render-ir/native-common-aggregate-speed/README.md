# Source-only exact common native text optimization

This authored transform is pinned to source common aggregate pack SHA1
5932f2322fa1280fd2e7d623ea1f13c6951d3d9f. It does not contain any
source/target pack binary, original third-party code or assets, user
world, source screenshot, native captures or private runtime logs.

## Changes

- Original stock optical symbol decoder remains the same. The source radix
  accumulator starts at zero and the alphabet is 0..191. Four base192
  digits cannot overflow uint32. Replace repeated integer overflow division
  checks with exact final-digit quotient/remainder comparison (22369621,63).
- Vertex dispatch probes the five native page prefix texels once, retains
  native RGB conversion, independent GUI clamp path and stricter particle
  alpha gate, and reuses the already validated capability marker. Existing
  CIME/CIMI/CIMG/CIMP/CIMF/CIMC/CIVX routes remain distinct.
- Deduplicate six token-identical Sable/common source-context DAG functions.
  Source physical payload range is set at each mutually exclusive context
  entry. No other Sable moving/geometry/material state is merged.
- CIME entity vertex prepass consumes one exact source raw state instead of
  two. The fragment retains the exact raw zero-word runtime math barrier
  and geometry/material validations. Existing unused CIME flat locations
  carry validated original header-derived offsets, source fog bits/shape,
  native directional float bits and source LightTexture RGB bytes.
  Source map state/data is immutable during one native draw, so it need not
  repeat the same full header/state/light validation in each fragment.
  Existing native map packet ABI unchanged. No new varying locations.
- All existing HUD and non-text resources preserved byte-for-byte.

## Reproduce

    python optimize_common_aggregate.py --base BASE.zip --linked-dir EXPANDED_NATIVE_VARIANTS --out CANDIDATE

The source pack and native expanded shader variants are authorized external
inputs, not part of this source-only repo. The exact base digest is verified
before any transform. All 8 expanded native text variants must link with
glslangValidator. Unchanged non-text ZIP entry content is verified.

    python verify_common_aggregate.py --qa PRIVATE_SOURCE_EVIDENCE_ROOT --out PROOF.json

The verification utility reads original authorized source data captures and
their native packet palette, not synthetic final screenshots. Its optional
light-recipe-dir and light-ops-dir parameters locate the authored original
source-light numerical recipe and helpers. Default locations follow the
existing source evidence tree. Actual source data is not committed.

## Verified source-level controls

- Optimized private candidate SHA1 a900a4401bb58dd7d77dc9cd0aa89459ca4ea1d4.
- All 8 offline native shader variants linked. All 29,651 non-text resource
  entries and existing varying locations unchanged.
- 411,408 radix arithmetic boundary/random comparisons, 22,880 marker
  controls; 186 actual source native page prefixes across world,
  moving scene, rotating instance, Voxy, entity, item, GUI and particle.
- All twelve actual source native CIME map phases, 240 header/direction/
  fog/light handoff field comparisons, and all 256 RGB byte roundtrips.
- Removed repeating 231 checked words (1,155 native map texel reads) from
  each CIME fragment before geometry intersection and 81 repeated source
  words from each CIME vertex prepass. Counts are source-work evidence,
  not GPU timing or FPS.
- Common source vertex bytes 223,536 to 216,404; fragment 152,575 to
  149,838. Exact algebraic/source equivalence does not replace actual
  stock/native framebuffer proof, driver cold-link timing or in-world
  gameplay latency gate. No production pack changed.
