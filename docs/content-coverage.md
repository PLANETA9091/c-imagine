# The content coverage ledger (owner directive 2026-12-23)

"Переделай CI так, чтобы вместо одного матрикса было несколько — например
с группами Blocks, Items, Mobs, Particles, Semi-transparent, Collision,
Sound — вообще всё; всё проверяется против оригинального NeoForge; проанализируй
каждый мод: какой контент, какие интеракции, какие действия не проверяются
автоматически — и сделай так, чтобы всё тестировалось."

This ledger answers that directive per mod and per content class, names what
was NOT auto-tested before 2026-12-23, what the new `content-matrix.yml`
measures from now on, and what remains honestly open.

## 1. The new CI shape: one matrix became eleven

`content-matrix.yml` boots BOTH stacks ONCE each (real NeoForge 21.1.265
server + the full locked ladder on one side; the shadow-space M2 harness with
the same mods on the other), lets the cimscene content emitters dump every
content dimension of every loaded mod, and runs ELEVEN per-group parity jobs
over those artifacts:

| Group | Instrument | What it measures vs original NeoForge |
|---|---|---|
| `blocks` | census-diff `--registry block` | every block every mod registers, exact id sets |
| `items` | census-diff `--registry item` | every item, exact id sets |
| `mobs` | census-diff `--registry entity` + entity-construct receipts | every entity type registered AND its `EntityType.create(level)` factory result |
| `particles` | census-diff `--registry particle` | every particle type |
| `sounds` | census-diff `--registry sound` | every sound event |
| `blockentities` | census-diff `--registry block_entity` | every block-entity type |
| `menus` | census-diff `--registry menu` | every menu/screen type |
| `fluids` | census-diff `--registry fluid` (ext census) | every fluid |
| `worldgen` | census-diff (ext census, whole file) + the datapack receipts | the level-free ext registries (mob effect, attribute, game event, data component, recipe type/serializer, creative tab, profession, cat/frog variants) joined cross-stack; the datapack registries (biome, enchantment, damage type, POI, painting variants — read through the RegistryAccess at ServerStarted, the compile receipt's own finding, flight 51325609870) print as the truth-stack receipts and flip cross-stack the day the layer leg gains a world |
| `collision` | contract-diff `collision.tsv` | per blockstate: the exact collision boxes (`getCollisionShape().toAabbs()`), all mods |
| `transparent` | contract-diff `occlusion.tsv` | per blockstate: the semi-transparent contract — renderShape, canOcclude, lightBlock, skylight, solidRender, viewBlocking, fluid |

Structure gates are HARD from day one: both boots, every emitter marker, the
truth-side census rows for every ladder namespace (the measured MODPACK
facts), the collision/occlusion volume sanity, the layer's honest
entity-construct absence.

## 2. The flip law (gate strength)

Every cross-stack join is born REPORT-FIRST — the verdict table and the named
gaps print into the step summary and the artifacts, the run stays green. A
group flips to a hard gate by setting `CONTENT_FLIP: "gate"` (one line) after
(a) its datum measured stable on two consecutive full runs AND (b) its named
gaps are fixed. This is the repo's established channel law (the SOUND_FLIP /
particle-flip precedent, AGENTS.md "census-driven coverage"). It exists so a
first honest measurement cannot silently red the whole ladder while the fix
backlog is being worked; it also exists so a green report can never be
confused with a closed gap — every report names its gaps.

**FLIPPED 2026-12-24** — all eleven groups now run `--mode gate`. Receipts:
(a) stability — five consecutive full flights with the same verdicts
(51335886897, 51342154053, 51384000572, 51418690706, 51418701512); (b) gaps —
the last named gaps (the dynamictrees rooty family, §5) were closed by the
15-e78 legs and the two post-fix flights (51418690706 push, 51418701512
dispatch) measured **0 deltas** on collision and transparent, verified by
re-reading the artifacts by hand (99,763 keys both stacks, rooty_mud
`[0.875]`/15/false byte-identical). The honest absences that stay named, not
gated: the mobs construct receipts' one null (no `minecraft:player` factory on
a dedicated server) and the worldgen datapack receipts riding the truth stack
alone (both pre-registered in §4.6/§3; they are receipts, not gaps).

The already-proven exception rides unchanged: Create's registration parity
stays HARD-gated by `mod-matrix.yml` `create-census-diff` (the law's first
gate), and the gallery pixel gates stay exactly as hard as they were.

## 3. Per-mod analysis: what was NOT auto-tested before this leg

Ladder namespaces (registry namespaces verified from each jar's
`neoforge.mods.toml`; pins in `scripts/cimscene/mods.lock`):

| Mod (ns) | Registered content (measured) | Auto-tested before 2026-12-23 | NOT auto-tested before → what this leg adds |
|---|---|---|---|
| Create (`create`) | 643 blocks / 31,389 blockstates, items, entities, particles, sounds, fluids, menus, BEs | census parity HARD (layer vs truth); blockstate gallery sweep; native entity spawn+live selftests (11 kinetic subjects); particle spawn (pjoin); sound stream; GUI walk; anim class | collision shapes (none), occlusion contract (none), construct receipts for ALL entities (only 11 selftest subjects), ext registries (none) → all four now measured every push |
| Biomes O' Plenty (`biomesoplenty`) | blocks (16.4% page-gated at #114), items, ~69 biomes, sounds | gallery walk dual-stack; biome-tint DIAGNOSTIC | layer registration parity (never diffed), biomes census (never counted), collision, occlusion, ext registries → all measured now (report-first) |
| Dynamic Trees (`dynamictrees`) | blocks 13.7% gated (tree mass rides the DYNAMIC class), items, BEs | gallery walk dual-stack | same gaps as BOP → all measured now |
| Combat Roll (`combat_roll`) | NO blocks/items/entities; 2 sound events | sound class walked; boot proof | registration parity join (sound registry), collision/occlusion receipts ride the mod set (it registers none) → measured now |
| AE2 (`ae2`) | registries, custom menus, networking breadth; rides guideme | tier2-truth census leg ONLY (real server; green since `fa70f92f`) | LAYER registration parity (never measured — the tier2 legs have no layer leg), menus/entity/particle joins, collision, occlusion, ext registries → the layer parity gap is closed by this workflow |
| Mekanism (`mekanism`) | capabilities, particles, fluids, GUIs, machines | tier2-truth census leg ONLY | same as AE2 → closed |
| Sophisticated Backpacks (`sophisticatedbackpacks`) | menus, upgrades; rides sophisticated-core | tier2-truth census leg ONLY | same as AE2 → closed |
| Jade (`jade`) | HUD data providers — no server content | tier2-truth boot + census file (honestly no rows) | nothing to census (metadata-honest exclusion, kept); its boot rides both legs now |
| Supplementaries (`supplementaries`) | 274 blockstates, 305 item models; rides moonlight | gallery walk (14-dq rungs) | layer registration parity, collision, occlusion, ext registries → measured now |
| Farmer's Delight (`farmersdelight`) | 132 blockstates, 187 item models | gallery walk (14-dq rungs) | same as Supplementaries → measured now |

Vanilla (`minecraft`) rides every join as the control group — it was never
joined against the ext registries or the contracts before.

## 4. Interaction / action dimensions: the honest remainders

What the harness EXECUTES today (auto-tested): command-driven placement and
settling of every blockstate; entity spawn + settle + tick with the freeze
contract; programmatic particle spawn (`ServerLevel.sendParticles`); ordered
sound playback streams; menu open walks (`openMenu`, context menus named
`open-failed` honestly); inventory staging + open/close; the Create kinetic
selftests (bearing/glue/seat/gantry/carriage live ticks).

What is NOT auto-tested yet — named, not hidden (closing these is future
legs, each pre-registered before landing):

1. **Player-input interactions** — break/place/use through real client input.
   The walks place via commands; the menus walk presses E/ESC only. The
   survival workflow covers a hand-picked action set; a per-mod
   "right-click every item" walk does not exist yet.
2. **Mob AI / combat behavior** — the gallery freezes subjects (NoAI+
   NoGravity+Invulnerable) for pixel stability; AI ticks are measured only
   through the Create selftests' own subjects.
3. **Event-triggered sound playback** — the sound channel receipts ordered
   playback streams; sounds triggered by world events (door open, footsteps)
   are not joined yet.
4. **Fluid flow dynamics** — the fluid surfaces receipt settled states
   (placeable case, bucket rig, tank capability fill); flow propagation
   parity is not joined.
5. **Redstone / kinetic power propagation** — Create's kinetic network rides
   the anim class (frame deltas 2 s apart) + selftests; full power-graph
   parity does not exist.
6. **Cross-stack entity-construct receipts** — the truth side emits them;
   the M2 harness has no world, so the layer side cannot (the mobs join
   names this absence instead of faking it). Closes the day the layer leg
   gains a world (the engine boot route).

## 5. The first measured datum (flight 51335886897, commit fdf3e178, attempt 1)

Both boots green, all eleven group jobs green (report-first), the emitters
measured:

| Dimension | Measured | Verdict |
|---|---|---|
| block registry join | 2,910 ids, 11 namespace rows | SET-OK — exact parity |
| item registry join | 3,778 ids, 13 rows | SET-OK |
| entity registry join | 165 ids, 10 rows | SET-OK |
| particle registry join | 181 ids, 8 rows | SET-OK |
| sound registry join | 1,860 ids, 9 rows | SET-OK |
| block_entity registry join | 409 ids, 11 rows | SET-OK |
| menu registry join | 162 ids, 7 rows | SET-OK |
| fluid registry join | 58 ids, 6 rows | SET-OK |
| ext census join | 53 rows (attribute/cat variant/creative tab/data component/recipe/profession) | SET-OK |
| datapack census receipts (truth) | 5 registries, 334 ids (biome/enchantment/damage/POI/painting) | receipted |
| entity-construct receipts (truth) | 165 constructs, 1 honest null (minecraft `player` — no factory on a dedicated server) | receipted |
| collision contract join | 99,763 states, **80 deltas — ALL dynamictrees**: `mangrove_roots`/`rooty_mud` serve top 1.0 in the layer vs 0.875 on real NeoForge | REPORT — the layer's rooty-soil collision is a full cube where the original is 7/8 |
| occlusion contract join | 99,763 states, ≥200 deltas (bounded print) — the SAME `dynamictrees:rooty_*` family: the layer serves `lightBlock=0/skylightDown=true` where real NeoForge serves `lightBlock=15/skylightDown=false` | REPORT — the layer's rooty-soil light contract is see-through where the original blocks light |

The named fix leg (pre-registered as the engine's "block-state translation";
the 15-e78 dig measured the REAL mechanism and re-pointed the fix): the deltas
come from the block-state CACHE, not from a translation loss. The dig chain,
all primary sources: DynamicTrees 1.7.2 decompile — `SoilBlock` delegates
`getCollisionShape` / `getLightBlock` / `propagatesSkylightDown` to its
`SoilProperties.primitiveSoilBlock` (resolved from the treepack JSONs'
`primitive_soil` field at common setup via `MANAGER.setup()`); vanilla
`BlockStateBase` decompile — collision, lightBlock and skylightDown ALL return
the freeze-time `Cache` when present; NeoForge's
`NeoForgeRegistryCallbacks$BlockCallbacks.onBake` — `initCache()` runs at
freeze, BEFORE the setup resolves the primitives (the cache bakes the AIR-era
contract: full cube / 0 / true); `ReloadableServerResources.updateRegistryTags`
→ `Blocks.rebuildCache()` — the REAL server re-bakes every state's cache during
the datapack reload, AFTER the setup, so the truth stack reaches the correct
contract (7/8 / 15 / false) by `ServerStarted`. The layer never runs a datapack
reload — its cache stayed frozen at the AIR-era values; the local M2 harness
probe measured it end to end (common setup: 34/34 primitives AIR; load-complete:
primitive=mud yet values STILL 1.0/0/true — the emit-point race alone was never
the whole story; after the fix: 0.875/15/false, byte-identical to truth).

The landed fix, two honest legs (2026-12-24): (1) engine `c-neopaper`
74c3da0 — the M2 harness calls the REAL `Blocks.rebuildCache()` after every
mod's common setup drained and before finish delivers LoadComplete (the layer's
reload-equivalent point; never a hand-written cache); (2) lab — cimscene's
level-free content emitters moved from common setup to `FMLLoadCompleteEvent`
(deterministic post-setup on both stacks; the truth stack's LoadComplete emit
is stale and last-wins-overwritten by ServerStarted, whose values equal the
post-setup contract the layer now serves). Until the next flight measures it,
the joins stay REPORT-FIRST; the flip to hard gates happens per the flip law
after the fix is measured stable x2.

## 6. Where the artifacts live

Every content-matrix run uploads `content-truth` / `content-layer` (the raw
emitter TSVs + boot logs) and `parity-report-<group>` (the join verdicts).
The receipts the flip decisions read are those artifacts; nothing in this
ledger substitutes for them.
