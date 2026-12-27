# c-imagine repo conventions (for humans and agents)

## Language / commits
- Repo language: **EN**. Code, docs, logs, commit messages.
- Commits: conventional (`feat:`, `fix:`, `docs:`, `ci:`, `test:`, `perf:`, `refactor:`).
- Author: `PLANETA9091 <247359227+PLANETA9091@users.noreply.github.com>` (noreply).
- Do not publish tokens, do not commit server logs or world data.

## Scope (2026-12-17 repo split)
- This repo is the **CIM Render visual-parity lab**: our translation layer
  (`crates/cim-f2v`), the real-mod parity program (MODPACK ladder, gallery,
  orbit instruments) and the upstream analysis corpus.
- The **mod-launching engine** — mini NeoForge 1.21.1 runtime inside Paper 26.3
  (CRUSSTY module, Java bootstrap, Paper bridge plugin, cimtest/cimlive mods,
  packaging) — lives in `PLANETA9091/c-neopaper` (extracted at `f4271e7f`).
  Engine work goes there; this lab consumes the engine.

- Public branding is **CIM Render** (c-imagine). Original F2V attribution
  stays intact; legacy internal identifiers remain for compatibility.

## The working loop (mandatory)
1. **Analyze first** — before writing: read the relevant docs + code, re-check
   upstream NeoForge behavior, write down the expected observable behavior.
2. **Implement** the smallest correct slice.
3. **Test** — unit + the CI matrix; visual changes need the visual pipeline, not eyeballs.
4. **Re-analyze** — what regressed, what the run evidence shows; fix before moving on.
5. Nothing advances while the matrix is red. A bug found in any subsystem blocks all
   forward progress until fixed (project rule from the owner).

## Real-mod parity law (owner directive 2026-10-29)

- First-party rigs are scaffolding, **not proof**: a self-built rig can
  unconsciously encode c-imagine-friendly assumptions that diverge on real
  NeoForge. Features are proven on REAL mods — Tier 0 of `docs/MODPACK.md`:
  Create first (**100% identical is the top priority**), then Biomes O' Plenty,
  Dynamic Trees, Combat Roll, then the full Aged modpack. Every mod is supported
  in the end state.
- Every comparison is **dual-stack**: real NeoForge 1.21.1 client (screenshot +
  profile everything) vs the engine's layer on the vanilla 26.3 client (same
  scenes, same captures). Judged by profile numbers **AND by eye** — both
  screenshot sets ship in every run summary for the owner's review; a green gate
  is necessary but not sufficient.
- Per-mod coverage is **census-driven**: every block/item/entity/particle/sound
  a mod registers gets an automated `cimscene` scene on both stacks; the
  coverage artifact reports exercised vs registered per registry.
- CI budget is not a constraint (owner, 2026-10-29) — runs are not rationed.
  Still: a red matrix blocks all forward progress (law above).

## GOAL — honest models under ANY angle (owner directive 2026-12-14)

- **The goal is honest models under any viewing angle.** The served content
  must be a real 3D model that is correct from arbitrary camera positions,
  through state changes and motion — not a flat picture of the truth.
- The pixel-capture route (15-e52, `scripts/f2v/pixelroute-e52.py`) replays
  truth-client screenshots as flat tiles in gallery scenes only. It closes
  the gallery pixel ledger, but it is **not** model parity and must never be
  reported or counted as a lane/mod being done. Gallery GREEN via a pixel
  tile is a necessary instrument reading, never a sufficient one.
- Per-lane 100% therefore means: live dual-stack parity of the actual model
  (geometry, textures, lighting, state/motion behavior) under arbitrary
  camera — gallery pixel green alone does not satisfy it. Pixelroute
  harvests stay useful as ledger/interim instruments and as reference
  crops, labelled as exactly that.
- Any report, receipt or handoff that claims progress toward 100% must
  state which of the two it measured: gallery pixels, or honest models.
- **The PNG-tile route is rejected as the served architecture (owner,
  2026-12-14): do not extend it.** Rebuild the capture as MODEL-SPACE
  capture: capture the truth's actual geometry per cell — quads with
  positions, UVs into atlas sprites, per-face tintindex and light
  (e.g. via the scene-mod's client quad/model dump of the real baked
  models) — and rebuild a real 3D model in the pack from that capture.
  Screenshot crops remain diagnostics/reference only, never served
  tiles. Acceptance for a rebuilt lane = the same served model judged
  from multiple angles (orbit set), never one fixed camera. Existing
  pixelroute harvest specs are gallery-ledger references for which
  cells fail; their fix target is the rebuilt model, not a PNG per cell.

## Engine-side laws (live in c-neopaper now)
- The performance law (the module must not charge Paper extra; budgets in
  c-neopaper's `docs/ARCHITECTURE.md` §4.6, enforced by its `profiling.yml`)
  and the engine code style (Rust `-D warnings`, Java `-release 21`,
  test-mod markers) are owned by `PLANETA9091/c-neopaper` — see its AGENTS.md.
- `cim-f2v` here follows the same Rust bar: clippy clean at `-D warnings`,
  tests must not require a JDK.

## CI artifacts ownership
- `boot.log`, criterion reports, RSS samples, visual diffs: artifacts only, never
  committed.

## Relationship to other repos
- `PLANETA9091/c-neopaper` — **the mod-launching engine of record** (extracted
  from this repo, snapshot `f4271e7f`). The lab's CI checks it out at
  `neopaper/` and builds module/bootstrap/plugin from it; `crates/cim-f2v`
  consumes its foundation crates as git dependencies (`branch = "main"`).
  The `scripts/cimscene/census-diff.py` and `scripts/f2v/visual-*.tsv` copies
  under c-neopaper's `scripts/` are snapshots for its engine e2e — the
  canonical copies live HERE; sync them in the same commit that changes
  engine expectations.
- `PLANETA9091/CRUSSTY` — the engine platform (upstream). Engine bugs →
  CRUSSTY, mod-launching bugs → c-neopaper, visual-parity bugs → here.
- `jefthebuilder/F2V` — read-only reference. **Never** push code, tests, or issues
  there; its docs are mirrored as needed under `docs/` (NOTICES in `third_party/`).
