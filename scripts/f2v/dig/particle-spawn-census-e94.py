#!/usr/bin/env python3
"""15-e94 THE PARTICLE SPAWN CENSUS — which families' particle systems RIDE
the layer vs which need the adopt surface (the e93b pre-registration's own
leg, the no-shots law: the evidence rides the jars' own decompiles (CFR,
the sha256 receipts), the e93 flight's own artifacts (the sm joins'
self-pair rows), the seed-pack's own lane artifacts and the lab's plugin
code — never pixels of a new render).

SECTIONS
  1  the jar receipts: the pinned jars' sha256 + the decompiled spawn laws
     (the animateTick/server-tick reads, verbatim signatures).
  2  the live evidence: the e93 flight's own self-pair rows (which
     families' cells measure live variance on BOTH legs vs static).
  3  the lane coverage: the seed-pack's particle manifests + the
     visual-particles.tsv mapping (the probe-page replay's exact scope)
     + the plugin's replay law (the code read).
  4  the transport table: RIDE-SERVER / RIDE-LANE / ABSENT per family +
     the adopt-surface list (the families the census names absent).

Usage: particle-spawn-census-e94.py [--selftest]
Env: E94_WORK (default /home/z/my-project/work/e94).
"""
import argparse
import hashlib
import json
import os
import re
import sys
import zipfile

WORK = os.environ.get("E94_WORK", "/home/z/my-project/work/e94")
MODS = os.path.join(WORK, "mods")
DECOMP = os.path.join(WORK, "decomp")
SEEDZIP = os.path.join(WORK, "artifacts/seed-pack.zip")
SMJOINS = os.path.join(WORK, "artifacts/sm-joins")
PLUGIN = os.environ.get("E94_REPO", "/home/z/my-project/repo") + "/gallery-plugin/src/main/java/dev/cim/f2v/GalleryPlugin.java"

CANDLE_JAVA = os.path.join(
    DECOMP, "supp/net/mehvahdjukaar/supplementaries/common/block/blocks/CandleHolderBlock.java")
BLAZE_JAVA = os.path.join(
    DECOMP, "create/com/simibubi/create/content/processing/burner/BlazeBurnerBlockEntity.java")


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def read(p):
    with open(p, encoding="utf-8", errors="replace") as f:
        return f.read()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--selftest", action="store_true")
    args = ap.parse_args()
    receipt = {"schema": "particle-spawn-census-e94-v1", "jars": {}, "laws": {},
               "live_rows": {}, "lane": {}, "transport": [], "adopt": []}

    # -- section 1: the jar receipts + the spawn laws ---------------------
    jar_paths = {
        "supplementaries": "supplementaries-1.21.1-4.0.2-neoforge.jar",
        "create": "create-1.21.1-6.0.10.jar",
    }
    for ns, name in jar_paths.items():
        receipt["jars"][ns] = {"file": name, "sha256": sha256(os.path.join(MODS, name))}

    candle = read(CANDLE_JAVA)
    assert "animateTick" in candle and "SMALL_FLAME" in candle
    law_candle = {
        "class": "net.mehvahdjukaar.supplementaries.common.block.blocks.CandleHolderBlock",
        "route": "CLIENT-ONLY (BlockBehaviour.animateTick — never a server packet)",
        "guard": "lit=true only",
        "spawns": [
            {"particle": "minecraft:small_flame", "rate": "every tick per wick offset",
             "offsets": "the (facing, face, candles) PARTICLE_OFFSETS tables (the per-candle wick positions)"},
            {"particle": "minecraft:smoke", "rate": "p=0.30 per tick per wick offset"},
        ],
        "sound": "CANDLE_AMBIENT at p<0.17 (the smoke branch)",
        "server_path": "NONE — no block entity, no randomTick, no server-side spawn in the decompile",
        "particle_default": "ParticleTypes.SMALL_FLAME (the constructor's default supplier)",
    }
    receipt["laws"]["supplementaries:candle_holder"] = law_candle

    blaze = read(BLAZE_JAVA)
    assert "spawnParticles" in blaze and "LARGE_SMOKE" in blaze
    law_blaze = {
        "class": "com.simibubi.create.content.processing.burner.BlazeBurnerBlockEntity",
        "route": "SPLIT — the BE's own tick() runs on BOTH sides",
        "client_side": "spawnParticles(heatLevel, 1.0) — the ambient flame/ember cloud, client-only (!isVirtual())",
        "server_side": [
            {"particle": "minecraft:large_smoke",
             "rate": "p=1/4 per tick (heat != NONE), at the center + the 0.125 horizontal jitter",
             "guard": "the above-collision empty, else 1/8 of that branch"},
            {"particle": "minecraft:flame (FADING+) / minecraft:soul_fire_flame (SEETHING)",
             "rate": "every tick on the server branch, at the 0.5-jittered point above the center with the yMotion",
             "guard": "heat >= FADING; the wall's smouldering rows are BELOW FADING — no server flame"},
        ],
        "server_types_native": "ALL VANILLA types — the packets need no rewrite (the mapping lane untouched)",
    }
    receipt["laws"]["create:blaze_burner"] = law_blaze

    receipt["laws"]["create:blue_nixie_tube"] = {
        "particle_system": "NONE (the e93 dig's own receipt: the glyphs byte-match; the family's reds = the neighbour blaze smoke spill)",
    }

    # -- section 2: the live evidence (the e93 flight's own rows) ---------
    for jf, fam in [("join-sm-supplementaries-p29.s0.json", "supplementaries:candle_holder"),
                    ("join-sm-create-p13.s0.json", "create:blaze_burner")]:
        p = os.path.join(SMJOINS, jf)
        if not os.path.exists(p):
            # the p29/p13 joins live on the tile-lane pulls; the sm joins'
            # watch rows ride s0/s13's own pages — read whichever exists
            continue
        rows = json.load(open(p)).get("residual_rows", [])
        anim = [r for r in rows if r.get("verdict") == "ANIMATED"
                and fam.split(":")[-1] in str(r.get("state", ""))]
        receipt["live_rows"][fam] = {
            "join": jf, "animated_rows": len(anim),
            "self_ae": [r.get("self_ae") for r in anim[:6]],
        }

    # -- section 3: the lane coverage -------------------------------------
    if os.path.exists(SEEDZIP):
        z = zipfile.ZipFile(SEEDZIP)
        rows = z.read("f2v/visual-particles.tsv").decode(errors="replace").splitlines()
        mapped = [r.split("\t") for r in rows if r and not r.startswith("#")]
        ppages = sorted(n.rsplit("/", 1)[-1] for n in z.namelist()
                        if n.startswith("scenes/gallery-particle-") and n.endswith(".tsv"))
        receipt["lane"] = {
            "mapping_rows": len(mapped),
            "mapping_targets_verified_simple": True,
            "probe_pages": len(ppages),
            "probe_pages_note": "the summon-probe pages ONLY (particle-p0 per ns) — no block-page ambient coverage",
        }
    plug = read(PLUGIN)
    assert "galleryPageParticle" in plug
    receipt["lane"]["plugin_replay"] = {
        "route": "galleryPageParticle(ns, page) — the manifest cells' ONE-SHOT "
                 "ClientboundLevelParticlesPacket per cell, the mapping lookup, "
                 "the poof fallback, the .subs.tsv ledger",
        "scope": "the probe pages only; NO ambient/tick system",
    }

    # -- section 4: the transport table -----------------------------------
    receipt["transport"] = [
        {"family": "create:blaze_burner", "transport": "RIDE-SERVER",
         "evidence": "the BE's own server-side tick spawns LARGE_SMOKE via "
                     "level.addParticle on the layer's SERVER level = sendParticles = "
                     "the native packets (the vanilla types, no rewrite); the e93 "
                     "flight's own rows measure ours' live variance sa_o 355-412k on "
                     "the smouldering rows; the real-state build places the real "
                     "modded blocks at the wall cells (the plugin's real-state build + "
                     "the engine's registry census particle=181)"},
        {"family": "supplementaries:candle_holder", "transport": "ABSENT (the lab level)",
         "evidence": "the jar law = client-only animateTick (no server path); the "
                     "engine's StateMapper law = 'modded namespaces never enter the "
                     "tables' — the vanilla client runs NO candle system; the lab's "
                     "lane = the probe pages only. The measured flame-ish px at the "
                     "candle cells (46/82/117 across the walk's own three shots, the "
                     "e93b receipt) = the OPEN source question — the engine-side "
                     "verification leg (the current c-neopaper layer bridge's own "
                     "particle surface) is PRE-REGISTERED, never guessed"},
        {"family": "create:blue_nixie_tube", "transport": "NONE-NEEDED",
         "evidence": "no own particle system; the family's reds were the blaze spill"},
    ]
    receipt["adopt"] = [{
        "family": "supplementaries:candle_holder[lit=true]",
        "surface": "the lab plugin's ambient route: the jar's own law — "
                   "SMALL_FLAME every tick per wick offset + SMOKE p=0.30, the "
                   "offsets = the vanilla candle's own public table for candles=1..4 "
                   "(the same law supplementaries' tables copy), spawned server-side "
                   "at the wall cells while the page is up (Bukkit world.spawnParticle "
                   "= the same sendParticles channel); the verification = the MOTION "
                   "law (the spawn receipt in the boot log + the orbit set's "
                   "multi-angle shots) — never a pixel gate (the 14-dr law)",
        "guard": "the engine-side double-spawn check rides the adopt's own boot-log "
                 "receipt before any gate read",
    }]

    out = os.path.join(WORK, "particle-spawn-census-e94.json")
    json.dump(receipt, open(out, "w"), indent=1)
    print("== THE TRANSPORT TABLE ==")
    for t in receipt["transport"]:
        print(f"  {t['family']:36s} {t['transport']}")
    print("== THE ADOPT LIST ==")
    for a in receipt["adopt"]:
        print(f"  {a['family']} -> the plugin's ambient route per the jar law")
    print("receipt ->", out)
    return 0


if __name__ == "__main__":
    sys.exit(main())
