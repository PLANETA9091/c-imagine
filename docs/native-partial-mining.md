# Partial-block survival input transport (opt-in)

The mod's actual shape owns server collision, and its original NeoForge mining code owns break progress, harvest and loot. Never turn partial collision into a barrier just to get native held input. The existing level-zero LIGHT carrier and source-shape collision shells stay unchanged.

Vanilla 26.3 cannot generate a held/released block-mining action when targeting an interaction entity or an ordinary LIGHT holder. In the opt-in lane, the server sends a **private per-view** zero-face multiface block state (sculk vein) only while the original source selection geometry is the nearest hit. This reserved naturally unsustainable state is made visually empty in the pack. Its original vanilla collision is empty, while vanilla selection can send genuine START/ABORT actions. The native source ray, state, carrier identity, slot, tool, mode, cooldown and single-use completion permit are authoritative. No synthetic hold timer starts on an entity click. The client prediction attribute is temporarily zeroed independently of the server's real attribute and restored on exit; the state sync is scoped to the current target. Right-click uses original selected face/hit position rather than the input carrier's face. Other legal vanilla sculk vein face configurations and normal vanilla blocks are unchanged.

To add the reserved state to the exact existing resource pack:
```
python scripts/cimscene/native-partial-input-pack.py <vanilla-26.3-client.jar> <base-pack.zip> <output-pack.zip>
```
The script verifies all 63 valid nonempty face combinations against the source asset, preserves all prior pack entries, and adds four assets. Start with `-Dcim.f2v.partialMining=true`; without the reserved input pack, the feature refuses to activate.

Actual unmodified vanilla 26.3 + NeoForge Create 6.0.10 private instance, 2026-12-28:
* bottom cut andesite slab at y=-60: player stands at y=-59.5, carrier LIGHT level zero, server break-speed attribute remains 1.
* released after 3 genuine ticks: block remains. Real held attack: 8 source ticks at .13333334/tick. Two adjacent slabs mined with one held mouse, both 8 ticks, both correct loot and total two durability damage.
* ordinary vanilla stone immediately afterward broke and increased durability by one; real server break-speed attribute remained 1.
* Create depot: actual top interaction transfers/returns original diamond, then original 8-tick survival break returns its drop.
* 18,806 prior pack entries verified byte-identical; only 4 additions.
* Current limitation: stock client highlights the reserved state's full selection extent, not the exact partial shape. This is purely visual; no full collision. Original source crack overlays for arbitrary partial meshes, exact client-side hit audio, empty-collision shape coverage, and the complete mod/state census remain unverified/unimplemented. This is a functional opt-in milestone, not complete visual parity.

## Partial crack material milestone

`native-partial-crack-pack.py` extends the existing source-native material shader to the subset of original partial faces whose UVs exactly equal native block-coordinate projection. It retains source geometry, UV margins, textures, material shader, and previous mappings. The real vanilla test verified hold stage 0–4, visible source texture cracks and particle feedback; an interior 250×80 pixel ROI changed 3,452 pixels during hold, then returned byte-exact on release. Wrong-tool abort left the block; a real iron pickaxe then broke it in 8 source ticks with one durability cost. Generator found 169 additional native item looks, for 501 total; only the tested slab is runtime-proven here. The full stock outline remains oversized and broader independent UV / animated / dynamic geometry is still pending.

## Unified source/vanilla selection geometry

Opt-in `native-unified-outline-pack.py <base> <26.3-client.jar> <output>` plus `-Dcim.f2v.unifiedOutlines=true`. The client line shader discards the normal vanilla stock selection color only (black, alpha 102/255); prior pack entries remain unchanged. The server independently renders the original source voxel edges or, for ordinary vanilla blocks, the actual Paper native ray and player-context VoxelShape edges. Native vanilla clip excludes known source carrier cells and compares its hit distance to the true source shape. No per-block outline table, full-cell outline approximation, or collision changes. A per-view pool reuses line displays across targets; when a vanilla state changes on the same cell, actual edges are compared and updated rather than relying on edge count.

Actual vanilla 26.3 private checks: oversized duplicate outline removed on Create cut andesite slab; ordinary stone and native oak stairs have their own geometry-conforming outlines, including same-cell replacement stone→stairs. Actual half-height player landing and native source survival mining unchanged, real oak-stair mining unchanged, partial crack stages survived, no native shape-query errors. Existing absence of full arbitrary-state/visual parity remains; in particular this replaces the default black stock outline, and accessibility high-contrast variants/other debug lines and precise pixel-width parity need further testing. This is a geometry-based replacement, not a change to the actual block's collision or source interaction system.

## Atomic selection snapshots

Client-only outline displays share a local world anchor. A target transition changes the edge center and scale in one metadata record per edge, and combines all metadata/spawn/remove operations into one native 26.3 bundle. Native client bundle handling runs all subpacket handlers together on its main packet thread. No per-edge independent teleport, tracked line entities, or intermediate old-scale/new-position shape. Near targets retain native allocated IDs, growing/shrinking the pool only for edge-count changes. Source slab → native oak stairs → stone via actual vanilla strafe verified 12 → 18 → 12 edges, 12 reused IDs on each transition and actual shapes visible. This does not claim client-perfect selection latency or a frame-by-frame guarantee for every network condition.

## Independent geometric crack projection

The authored source face UV no longer has to coincide with the destroy UV. For static opaque/binary-cutout original textures (power-of-two dimensions up to 256, unanimated, no source tint/custom loader), an atlas lane retains exact original base texels and UV rotation; a separate per-texel coordinate receipt locates the stage material. The vertex shader passes camera-relative world position minus native camera offset and transformed normal. The fragment shader selects the dominant face and repeats the original crack decal from geometric coordinates, independent of the original base UV; marker and atlas receipt are validated before applying the source crumbling RGB blend. Existing 501 variants keep their prior shader path. New candidates permit rotated fixed item displays; this does not handle arbitrary custom BERs, animated textures or semitransparency.

Actual vanilla 26.3 schematic table test: 449 additional candidate looks (950 total), table model stages 0–3 from a genuine survival hit and abort25, visible cracks on original tabletop and pedestal, 1,479 tabletop ROI pixels changed during hold, zero changed after release. All seven shader variant configurations compiled/link offline, actual vanilla resource pack loaded. Pixel-equivalent world projection against native modded source from every orientation has not been established; the tested table visual is real, not a full registry parity claim.
