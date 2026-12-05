# bugs.md triage (14-e337 campaign, 2026-12-05)

Every owner-reported bug (docs/bugs.md) mapped to its subsystem, the code-level
root cause where the code names it, the fix, and the test. Statuses:
FIXED (shipped, tested), OPEN (the plan rides a later flight), NEEDS-STAND
(the root cause needs the live repro the sandbox cannot boot).

| # | bug | subsystem | root cause / plan | status |
|---|-----|-----------|-------------------|--------|
| 1 | custom menus: no inventory background | hud (ScreenPack/menus) | the menu surface draws over the world; the inventory-panel art must ride the pack's menu layer (the ScreenPack's panel sprites). Plan: the menu-JSON background layer + the pack art | OPEN |
| 2 | custom menus: interactions dead | hud (ScreenWidgetEvent/LiveButtons) | the click mapping rides the pointer calibration (the same subsystem #14/#15 rides); triage with #14/#15 | OPEN |
| 3 | custom armor not rendering on a player | f2v (the equipment channel) | the armor slots replay through the equipment channel — the visual-equipment.tsv route exists; the player-attached model needs the equipment CMD route verified end-to-end | OPEN |
| 4 | custom item in inventory: bad preview | f2v (the item channel) | the inv lane's remaining floor (the e313-family texture-space law, the e328 named classes: the ae2 no-display family, the create machines, the meka_tool mesh shading) — the campaign already drives it | OPEN (the campaign rides) |
| 5 | custom blocks glow (neon) in the dark | f2v (the captured-light pin) | the captured-colors identity law (the #649 lever) rode the DISPLAY route too: every synthesizeItemComposite wrapper carried light_emission=15, the client's lightmap never reached the gameplay blocks. FIXED (14-e342): (a) the worldLit route — the _display composites ride no emission floor (the GUI/inv lanes keep the identity); (b) the live-brightness law — the plugin's LiveLight samples the six face-adjacent cells (the 14-e10 front-air law generalized), the mean rides the display's Brightness override, the 10-tick refresh loop writes only on change | FIXED (the selftests; the live visual check rides the next flight) |
| 6 | custom non-full blocks have "xray" | f2v (the mesh transparency) | the cutout layer discards alpha<0.1 (the 14-bs law) — the see-through class renders the world behind; the honest fix = the translucent-material rows for the see-through families (the 14-dv material route exists), per-family census first | OPEN |
| 7 | not all parts render (analog lever, bop blood, fir_sign) | f2v (the BER/dynamic parts) | the analog lever = the dynamic BER parts (the static-only replay); the fir_sign = the sign/BER class (the e330-e336 campaign: the pack faithful, the bake faithful 1:1 — the loss = the render/replay side, the probe rides); the bop blood = the fluid/BER family | OPEN (the campaign rides) |
| 8 | a block update near a custom block turns it into a noteblock | paper (ScreenHud.onCarrierPhysics) | the note_block's instrument re-derives from the block BELOW on any shape update; the physics guard cancels only when the live state string still matches blockCarriers — a drifted state (or a placement the map missed) re-derives the instrument and the pack's state mapping misses it. Fix: the position-keyed guard (the bs_x_y_z placed-state PDC) + the reapply on drift | NEEDS-STAND (the repro) |
| 9 | custom slabs/seats/doors: no collision/hitbox (dead_door) | paper (DoorCollision + the shape route) | the display family's carrier = a BARRIER (full-cell collision); the per-shape collision = the DoorCollision route generalized: the part shapes' voxel outlines ride a collision table per look | OPEN (the DoorCollision generalization) |
| 10 | custom blocks not interactive (seats) | paper (the interaction route) | the carrier right-click is DENIED (ScreenHud.onCarrierUse); the seats need the interaction table: the block id -> the action (the sit route = the mount a display entity at the seat offset) | OPEN |
| 11 | connecting blocks blink when updating | hud (PartPlan) | the pass-1/pass-2 matching keyed the variant key — a fence connecting changes every part's variant key at once, the plan removed-and-respawned the whole block (the client despawned every display). FIXED: the smooth-update law — any leftover display is reused in place (the retune swaps the item/transform on the live entity); the removals shrink to the true leftovers, the spawns to the wants beyond the have count | FIXED (the selftest: PartPlan ALL OK) |
| 12 | no particles when a custom block breaks | hud (ScreenHud) | the display family's carrier = a barrier: a position with no client model generates no break burst. FIXED: on the display break the display's own item (the CMD model the client bakes) rides the ITEM particle — the burst renders the modded block's own art. The note family already bursts from its CMD model | FIXED (compiles; the live visual check rides the next flight) |
| 13 | nature blocks don't change tint (clover) | scene-mod + f2v | the capture records the FINAL RGB (the truth's biome tint baked in) — the replay = the frozen tint. The fix = the tintindex route: the capture must flag the biome-tinted quads (the flags' tintindex column exists — the parse rides flags[1] >= 0), the client applies the live biome color at the display position. Cross-stack: the QuadDump flag + the pack emission | OPEN (cross-stack) |
| 14 | /keyboard: clicking does nothing | hud (VirtualKeyboard + CameraLock) | the click = the cap hit-test at the pointer x/y — the pointer rides the look; if the camera lock's pointer calibration (the yaw/pitch -> pixel mapping) drifts, every click lands on no cap and the handler silently returns. The plan: the aim selftest rides the harness (the aim() hook exists) — verify the calibration on the live stand; the silent-return should log the miss once per session | OPEN (needs the live repro) |
| 15 | mouse in menus//keyboard not smooth | hud (CameraLock) | the same subsystem as #14: the look->pointer mapping's granularity/lerp. Plan: the pointer smoothing + the sensitivity table | OPEN |
| 16 | placing a sign doesn't ask for text; clicking signs doesn't open the editor | f2v net hooks + hud | the vanilla flow = the ClientboundOpenSignEditorPacket (the client's own sign UI); the modded sign = the carrier (not a Sign block) so Paper's openSign cannot target it. The fix = the layer's net hook sends the open-sign-editor packet for the sign carriers, the text lands via the sign NBT rewrite (the benbt route exists). Cross-stack | OPEN (cross-stack) |
| 17 | breaking a multipart block breaks only one block | paper (the multipart break) | the multipart block = the barrier + the part displays; the vanilla break removes ONE barrier. The fix: the break handler removes the block's whole multipart footprint (the BlockParts.active table) + the layer drops the real blocks | OPEN |
| 18 | custom world generation not 100% done | worldgen (ModWorldgen/Backfill) | the module's worldgen = the feature backfill route; the 100% = the BiomeModifier/feature placement coverage the layer's registry exposes. The census first: every modded feature vs the backfilled count, then the gaps | OPEN (the census first) |

## The campaign order (the impact x feasibility)

1. The chain-slot class (the e336 receipt: 816 wrappers, 52 rows, 4.89M ae) —
   the pack-side fix, the #686 flight carries it.
2. #11 (FIXED here), #12 (FIXED here) — the plugin-side, the live visual check
   rides the next flight's ours legs.
3. #5 (the live brightness) — the LightPoke route.
4. #9/#10/#17 (the collision + the interactions + the multipart break) — the
   Paper-side family, one system.
5. #14/#15 (the pointer calibration) — the live stand.
6. #1/#2/#16 (the menus + the sign editor) — the cross-stack.
7. #13 (the tintindex) — the cross-stack (the capture + the pack).
8. #18 (the worldgen census).
