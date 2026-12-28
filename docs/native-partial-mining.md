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
