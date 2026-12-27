# c-imagine

![ci](https://github.com/PLANETA9091/c-imagine/actions/workflows/ci.yml/badge.svg)
![visual](https://github.com/PLANETA9091/c-imagine/actions/workflows/visual.yml/badge.svg)
![gallery](https://github.com/PLANETA9091/c-imagine/actions/workflows/gallery.yml/badge.svg)
![parity-diff](https://github.com/PLANETA9091/c-imagine/actions/workflows/parity-diff.yml/badge.svg)
![mod-matrix](https://github.com/PLANETA9091/c-imagine/actions/workflows/mod-matrix.yml/badge.svg)

**CIM Render: the c-imagine visual-parity lab: vanilla 26.3 clients see NeoForge 1.21.1 mod content —
and the picture is proven honest, mod by mod.**

`c-imagine` is the visual-translation and real-mod-parity program built on top of
[`PLANETA9091/c-neopaper`](https://github.com/PLANETA9091/c-neopaper) — the CRUSSTY
native engine that runs NeoForge 1.21.1 mods inside a **Paper 26.3** server (extracted
from this repo, snapshot `f4271e7f`). The engine loads the mods; this repo makes
vanilla clients *see* them: **CIM Render**, the packet-level modded→vanilla visual
translation layer, plus the dual-stack measurement rig that judges the result against
a real NeoForge 1.21.1 client.

## Project name and attribution

**CIM Render** is c-imagine's own visual translation layer and verification
project. It is not an official release or successor of F2V. The original
F2V project belongs to its creator, jefthebuilder. See the upstream
[analysis](docs/F2V_ANALYSIS.md) and [provenance notice](third_party/f2v/NOTICE.md)
for reference/derived code attribution.

Legacy internal paths and protocol/configuration identifiers such as
`cim-f2v`, `dev.cim.f2v` and `cim.f2v` remain compatible; they are not the
public name. Historical work logs and original source credits remain intact.

## The split, one screen

| | c-neopaper (engine) | c-imagine (this lab) |
|---|---|---|
| Runs NeoForge 1.21.1 mods on Paper 26.3 | ✅ | consumes it |
| Mod loader / mini-NeoForge layer / registries / bridge | ✅ | — |
| CIM Render translation tables & plans (Rust `cim-f2v`) | — | ✅ |
| CIM Render pack serving (inside the Paper plugin) | ✅ ships it | drives its parity |
| Real-mod parity ladder, gallery, orbit instruments | — | ✅ |
| Install | `crussty install PLANETA9091/c-neopaper` | research repo |

The lab's CI checks the engine out (`actions/checkout` → `neopaper/`) and builds the
module/bootstrap/plugin from it; the `cim-f2v` Rust crate consumes the engine's
foundation crates (`cim-core`, `cim-proto`, `cim-registry`, `cim-bus`) as git
dependencies of `c-neopaper@main`, so the translation plans speak the exact types the
engine runs with.

## Repository layout

```
crates/cim-f2v/      CIM Render: modded→vanilla visual translation tables and plans (Rust)
parity/              parity proofs and keyboard/capability checks
scene-mod/           the ordinary-mod harness (NeoForge 1.21.1, drives real scenes)
truth-ctl/           truth-side control tooling
tools/ground-truth/  upstream ground-truth artifacts
scripts/
  cimscene/          the scene harness + the gallery/orbit instruments + contracts
  f2v/               pack-side probes, manifests, bake tools
  visual/            client drivers, pixel diffs, xvfb forensics
  truth/             truth-client fetch + gallery runs
  hud/               menu shards
docs/
  F2V_ANALYSIS.md    comparison with the original F2V project
  MODPACK.md         the real-mod parity ladder (Tier 0 → full Aged pack)
  runtime-analysis/  measured upstream analysis: vanilla MC 26.3, Paper 26.3,
                     NeoForge 1.21.1, CRUSSTY, cross-version gap;
                     f2f2-parity-matrix = comparison and visual-parity contract
```

The engine's own docs (`ARCHITECTURE.md`, `ROADMAP.md`) live in c-neopaper.

## CI

- **ci** — the lab's fast guard: cimscene/f2v contract tests (incl. the probe
  selftests that used to ride the engine's plugin job) + the `cim-f2v` crate.
- **visual** — the calibrated manual harness: the stock vanilla 26.3 client renders
  the pack under xvfb and the pixel contract asserts per channel (range_dispatch,
  select, postfx, equipment, block-in-world, display rig, camera-lock, palette).
- **gallery** — the real-mod pixel gate: real NeoForge 1.21.1 client vs the engine's
  layer on the vanilla 26.3 client, every ladder namespace walked to exhaustion.
- **parity-diff** — the F2F identity proof: a real modded client capture pixel-diffed
  against the same scene on the stock client.
- **mod-matrix** — the real-mod ladder: P0 Create census parity (truth vs layer),
  the P1 ladder, the Tier 2 census legs (AE2, Mekanism, Sophisticated Backpacks, Jade).
- **menus / survival / live / diagnostic-light** — the menu gate, the survival smoke,
  the live-menu dual-stack run, the display-light diagnostic shard.
- **ground-truth** — upstream vanilla 26.3 / 1.21.1 census + decompile artifacts.

The engine repo carries **ci / integration / profiling / package / local-bootstrap**.

## GOAL — honest models under ANY angle (owner directive 2026-12-14)

- **The goal is honest models under any viewing angle.** The served content
  must be a real 3D model that is correct from arbitrary camera positions,
  through state changes and motion — not a flat picture of the truth.
- The pixel-capture route (`scripts/f2v/pixelroute-e52.py`) replays
  truth-client screenshots as flat tiles in gallery scenes only. It closes
  the gallery pixel ledger, but it is **not** model parity and must never be
  reported or counted as a lane/mod being done.
- Per-lane 100% therefore means: live dual-stack parity of the actual model
  (geometry, textures, lighting, state/motion behavior) under arbitrary
  camera — gallery pixel green alone does not satisfy it.
- **The PNG-tile route is rejected as the served architecture.** Rebuild the
  capture as MODEL-SPACE capture and rebuild a real 3D model in the pack from
  that capture. Screenshot crops remain diagnostics/reference only, never
  served tiles. Acceptance for a rebuilt lane = the same served model judged
  from multiple angles (orbit set), never one fixed camera.
- Any report, receipt or handoff that claims progress toward 100% must
  state which of the two it measured: gallery pixels, or honest models.

## Real-mod parity law (owner directive 2026-10-29)

- First-party rigs are scaffolding, **not proof**. Features are proven on REAL
  mods — Tier 0 of `docs/MODPACK.md`: Create first (**100% identical is the top
  priority**), then Biomes O' Plenty, Dynamic Trees, Combat Roll, then the full
  Aged modpack.
- Every comparison is **dual-stack**: real NeoForge 1.21.1 client (screenshot +
  profile everything) vs the engine's layer on the vanilla 26.3 client (same
  scenes, same captures). Judged by profile numbers **AND by eye**.
- Per-mod coverage is **census-driven**: every block/item/entity/particle/sound
  a mod registers gets an automated `cimscene` scene on both stacks.

## Install / run the engine

See the [c-neopaper README](https://github.com/PLANETA9091/c-neopaper#install-on-a-crussty-server):
`crussty install PLANETA9091/c-neopaper` — the module id stays `imagine`
(`modules/imagine/`, `[c-imagine]` boot markers), so existing servers keep working.

## Conventions

See [AGENTS.md](AGENTS.md). Repo language: EN; conventional commits;
author `PLANETA9091 <247359227+PLANETA9091@users.noreply.github.com>`.
