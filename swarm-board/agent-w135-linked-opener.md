# agent-w135 — create:linked_controller specialized opener (IMPLEMENTED, local only)

Worker 135 (implementation), lane `worker:linked-controller-opener`.
Base: `origin/integration/workers-81-87-20261214` @ `3ca25318`
(worktree `/home/btw/cimwork/work135`, branch `feat/linked-opener-135`).

Protocol (in order, shell `/home/btw/cimwork/solo-20261214`):
`register --agent w135 --lane worker:linked-controller-opener` ok;
`claim` → claimed:true owner w135 (no conflict);
`read` + `inbox --agent w135` done (flood, no directed DM to w135).
Isolation: `git fetch origin integration/workers-81-87-20261214` +
`git worktree add -b feat/linked-opener-135 /home/btw/cimwork/work135
origin/integration/workers-81-87-20261214`. Worked only there.
Root-cause source read in full: `swarm-board/agent-w133-linked-glyph.md`
(w133 STOP B2) + `swarm-board/agent-208-create-linked-glyph.md`.

## Root cause (w133 receipt, re-verified in code)

Truth walk page=4 `create:linked_controller`: manifest opener
`sneak+item:create:linked_controller` does not open for the real viewer
in `finishGuiPage`, so the walk falls to the generic rung
`CimSceneMod.java` `type.create(windowId, inv, emptyBuf)` (~6056 at
3ca25318 numbering) which throws
`NoSuchMethodError MenuBase.createOnClient(RegistryFriendlyByteBuf)`
(log ~6068) → `open-failed`, no screen art, no
`icons/create__linked_controller_s*.png` in seed-truth (w133 S0-1,
triple-confirmed runs 49173357434/49491003299/49512423523).
Consequence chain (208 §1-2): no captured icon ⇒ seed-pack bake keeps
the flat `create:item/linked_controller.png` adv16 fallback ⇒ gallery
row RED ae1575 (one inventory slot, block-face glyph vs isometric).
This lane fixes the FIRST break (walk-open); the 208 §4 fail-loud
icons-restore hunk + §7 R0-R5 flight remain coordinator's next step
once seed-truth carries the icon.

## Jar verification (create-1.21.1-6.0.10.jar, javap) — DEVIATION from task wording

Jar: `/home/btw/cimwork/work/lmods/create-1.21.1-6.0.10.jar`.

- **DEVIATION 1 — no block to place.** `create:linked_controller` is an
  ITEM, not a block: `LinkedControllerItem extends Item implements
  MenuProvider`; jar carries `assets/create/textures/item/linked_controller.png`
  (+`_powered`), `assets/create/models/item/linked_controller*.json`,
  and NO `linked_controller` block model/block class (the lectern block
  is the separate `LECTERN_CONTROLLER`). Task phrase "placement rig for
  linked controller block" therefore implemented as an ITEM rig: hand
  seed in `place()` (seismic_reader pattern), no `setBlock`.
- **DEVIATION 2 — no MenuLocators/MenuOpener (that's AE2).** Create has
  no locator API; its own factory is the item-as-MenuProvider path.
  Implemented THAT (task instruction: if jar shows a different correct
  open path, implement that and document deviation).
- `LinkedControllerItem.createMenu(id, inv, player)` →
  `LinkedControllerMenu.create(id, inv, player.getMainHandItem())` →
  ctor `(MenuType,int,Inventory,ItemStack)` (`AllMenuTypes.LINKED_CONTROLLER.get()`).
  This ctor never touches the buf path.
- The broken buf path: `MenuBase(MenuType,int,Inventory,RegistryFriendlyByteBuf)`
  ctor calls `createOnClient(buf)`; `HeldItemGhostItemMenu.createOnClient`
  decodes an `ItemStack` via `ItemStack.STREAM_CODEC.decode`. The generic
  walk rung supplies an EMPTY buf and constructs server-side, hence the
  throw (surfaced as NoSuchMethodError on the walk's server linkage).
- `LinkedControllerItem.use`: opens ONLY if shift && MAIN_HAND &&
  !clientSide && ServerPlayer && mayBuild, via
  `player.openMenu(this, buf -> ItemStack.STREAM_CODEC.encode(buf, stack))`
  (javap `lambda$use$3`). This is Create's own server-side open contract.
- Hierarchy check: `LinkedControllerMenu extends HeldItemGhostItemMenu
  extends GhostItemMenu<ItemStack> extends MenuBase<ItemStack>`;
  `createGhostInventory()` = `LinkedControllerItem.getFrequencyItems(stack)`
  (12 slots from `LINKED_CONTROLLER_ITEMS` component, empty-safe).

## Implementation (1 file, following stock_keeper / seismic patterns)

`scene-mod/src/main/java/dev/cim/scenemod/SpecializedOpeners.java` only:

1. `MENUS` += `"create:linked_controller"` (Create group, w133 comment).
   Existing plumbing then applies with NO CimSceneMod change:
   `guiCandidates` appends `specialized:create:linked_controller` to the
   probe (GuiProbe path: place seeds hand → act → probe.record →
   provider.createMenu ItemStack-ctor path), `galleryGui` treats
   specialized as opener when no manifest opener, and
   `finishGuiPage` specialized fallback (place+act, verify
   `guiOpenMenu(viewer)`) catches the planned `sneak+item` manifest
   opener failing for the real viewer — exactly today's failure shape.
2. `place()`: seed main hand with a fresh `create:linked_controller`
   stack + `inventoryMenu.broadcastChanges()` (seismic_reader/qio-item
   pattern; rig unused — there is no block). Ensures the stack reaches
   the client before the open; the menu's content holder IS the
   main-hand stack (`HeldItemGhostItemMenu.stillValid` compares
   `getSelected() == contentHolder` by reference server-side).
3. `act()`: ensure correct item in main hand (reseed + broadcast if
   not), require `instanceof MenuProvider` (honest false + log
   otherwise), then
   `player.openMenu(provider, buf -> ItemStack.STREAM_CODEC.encode(buf, held))`
   — byte-for-byte Create's own `Item.use` extra-data contract — log
   the open, return true (caller verifies `guiOpenMenu != null`, as
   stock_keeper_category does at :536-543).
   `stack.use()` is deliberately NOT reused: the manifest `sneak+item`
   opener already fell through for the real viewer (w133 boot-walk),
   so its use() guards are bypassed in favour of the provider contract.
   (Why sneak+item opens for GuiProbe but not the real viewer is not
   settled here — probe.record calls createMenu directly; flight
   bootlog will show which rung opened via `opened-by:specialized:` /
   `opened-by:sneak+item:` in the page manifest.)

No `replay` set: nothing is consumed/placed (contrast factory_panel),
so the manifest opener rows suffice for crawl reopen.

Explicit non-goals held: no CimSceneMod change, no gallery.yml change
(208 §4 hunk is coordinator's, gated on seed-truth icon receipt), no
Cream/generic-rung change (other menus keep today's honest open-failed
rows; widening the generic rung to encode a stack would be a second lane).

## Tests (run in work135)

- `gradle build --no-daemon -p scene-mod` → **BUILD SUCCESSFUL in 35s**
  (14 tasks): compileJava OK (STREAM_CODEC encode + MenuProvider
  pattern-member compile), captureBlockEntityData/Buffer/Color(36)/
  LightData/ModelData ALL OK, captureTextureTest ALL OK (17 cases),
  entityProbe/sceneSetupBarrier/sceneStateNames ALL OK, :test NO-SOURCE.
- `python3 scripts/cimscene/test-menu-sheet.py` → exit 0 (17 ok lines:
  GREEN/RED/ANIMATED/OPEN-FAILED verdict law unchanged).
- `python3 scripts/cimscene/test-flip-report.py` → exit 0 (16 tests OK).
- `git diff --stat` pre-report = exactly
  `SpecializedOpeners.java` (+50 lines). No other code touched.

## Flight arbiters for coordinator (menus ns=create + seed-truth icons receipt)

Push `feat/linked-opener-135` → integration, land 208 §4 hunk in the
same or follow-up commit (fail-loud, per 208 Q1 ruling), then:

1. **Truth walk (seed-truth rebuild):** boot-walk.log page=4 has NO
   `open-failed create:linked_controller` line; manifest row reads
   `opened-by:specialized:create:linked_controller` (or sneak+item if
   that rung now opens); seed-truth carries
   `screens/icons/create__linked_controller_s3.png` (≥48×48)
   AND `screens/create_linked_controller.*`.
2. **208 R0-R5 verbatim:** seed STALE + `ls` receipt; `icons.tsv` =
   `create:linked_controller  cimhud:font/icon/create_linked_controller.png  17`;
   pack.zip entry present; linked GREEN ae0 + menu-create 14eff/11G/3R
   held ×2; movers ⊆ {linked} ∪ {filter cluster} — any other mover STOP.
3. **Menus lane `gh workflow run menus.yml --ref integration/... -f ns=create`:**
   linked opening row GREEN (was GREEN ae0 historically in 4266 menus
   lane per 208 §2.10) and guiw residual-proof per agent-219 (move/w0
   RED ae437 margin is a separate, pre-named residue — not this lane).

Failure branches: open still fails ⇒ bootlog `[cimscene] linked
controller opener:` line names provider/placement failure; if act logs
opened but `guiOpenMenu` null, the rung is client-side buf decode
(server/client Create skew) — STOP and name it, do not widen to the
generic rung. If icon now captured but gallery ae≠0, re-measure diff
bbox vs (399,594)–(444,642) per 208 §7 table (crop/scale sub-lane).

## Unknowns

- U1: why `sneak+item` opens under GuiProbe but fell through for the
  real viewer (mayBuild/shift/Forge item-use hook) — bypassed, not
  diagnosed; flight `opened-by:` row settles which rung fires.
- U2: client-side `createOnClient` decode on the flight's exact
  server/client Create pairing — compile+jar proof only here; the
  provider extra-data is byte-identical to a real player's sneak-use,
  so a failure there indicts pairing, not this opener.
- U3: 4917 keeper locality / 13-eff shape (208 U1/U3) untouched.
- U4: filter cluster (attribute_filter/filter/package_filter ae1332/
  1368) may share the glyph class — 208 R3 Counter settles; agent-03 owns.

## Diff / commit

Local-only branch `feat/linked-opener-135`, base `3ca25318`, never
pushed (coordinator pushes), never main. Code diff = 1 file
(`SpecializedOpeners.java`); this report added under `swarm-board/`.
