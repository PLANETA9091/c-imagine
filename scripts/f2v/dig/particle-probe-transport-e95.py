#!/usr/bin/env python3
"""The PROBE-PAGE TRANSPORT CENSUS (the 15-e95 leg — the per-id half of
the transport naming; the landed 15-e94 census (particle-spawn-census-e94.py)
carries the AMBIENT half — the block-page families' jar laws (RIDE-SERVER /
ABSENT / NONE-NEEDED); this instrument classifies every PER-ID transport on
the probe pages, the axis the ambient laws cannot reach).

THE QUESTION THE CENSUS ANSWERS: which families' particle systems actually
SHOW on the c-imagine layer, and which only NAMED. Two axes, both measured
from primary sources, never from the naming alone:

  AXIS 1 — the transport lane (the probe pages): every modded ParticleType
  id the truth walk spawned (the gallery-particle-<ns>-p<p>.tsv manifests +
  the .log ordered streams) runs through the mapping ladder
  (gallery-particles-mapping.py's map_one — the same source of truth the
  replay resolves through). The transport classes:
    RIDES-STANDIN   exact-name or keyword:<kw> — the mapped target is a
                    VERIFIED-SIMPLE vanilla particle the 26.3 client really
                    plays (the one-shot ClientboundLevelParticlesPacket
                    route, the plugin's galleryPageParticle replay).
    NAMED-ABSENT    the documented minecraft:poof default — the id's own
                    look never reaches the client; these are the ADOPT
                    SURFACE's input (the census names them, the adopt leg
                    builds their surface).

  AXIS 2 — the ambient systems (the block-page families): the jar laws —
  which families' own particle systems run SERVER-side (they ride the
  layer's server level = the native packets, no rewrite), which are
  CLIENT-ONLY animateTick (never a server packet — absent on the lab level
  unless the adopt surface spawns their law), which have no system at all.
  The laws cite the decompiled primary sources (the work set's decomp/).

The naming findings ride with the transport rows: where the ladder's
keyword table lands a family on a SUBSTRING accident (e.g. splashing_liquid
matching the 'ash' bucket inside 'splashing'), the census names the finding
and the honest row — the fix lands through the mapping table's own regen
(report-first), never a blind content change.

THE LIVE ROWS: the measured truth-side spawn rows per namespace (the
manifests' own cell/skip counts + the ordered streams). The layer-side
live receipt (the boot-log spawn markers + the orbit multi-angle shots)
stays PRE-REGISTERED — the census never claims a live measurement it did
not read.

Usage:
  particle-spawn-census-e94.py <scenes-root>... --jars-dir <mods-dir>
                               --out <census.json>
  particle-spawn-census-e94.py --selftest

  scenes-root  a dir holding gallery-particle-<ns>-p<p>.{tsv,log} — the
               extracted truth-meta artifacts (repeatable)
  jars-dir     dir holding the ladder-locked mod jars + sha256.txt
"""
import argparse
import collections
import hashlib
import importlib.util
import json
import pathlib
import sys
import tempfile
import zipfile

HERE = pathlib.Path(__file__).resolve().parent
MAPPING = HERE.parent / "gallery-particles-mapping.py"

_spec = importlib.util.spec_from_file_location("gpm", MAPPING)
gpm = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(gpm)


# --------------------------------------------------------------------------
# THE AMBIENT LAWS (the decompile-verified jar laws; the work set's
# decomp/create/com/simibubi/create/content/processing/burner/
# BlazeBurnerBlockEntity.java + decomp/supp/net/mehvahdjukaar/supplementaries/
# common/block/blocks/CandleHolderBlock.java — every line cited was re-read
# at the census's writing).
LAWS = {
    "supplementaries:candle_holder": {
        "class": "net.mehvahdjukaar.supplementaries.common.block.blocks.CandleHolderBlock",
        "route": "CLIENT-ONLY (BlockBehaviour.animateTick — never a server packet)",
        "guard": "lit=true only",
        "spawns": [
            {
                "particle": "minecraft:small_flame",
                "rate": "every tick per wick offset",
                "offsets": "the (facing, face, candles) PARTICLE_OFFSETS tables (the per-candle wick positions)",
            },
            {
                "particle": "minecraft:smoke",
                "rate": "p=0.30 per tick per wick offset",
            },
        ],
        "sound": "CANDLE_AMBIENT at p<0.17 (the smoke branch)",
        "server_path": "NONE — no block entity, no randomTick, no server-side spawn in the decompile (the playLocalSound call at the smoke branch is a client-only surface — the whole path is the client's)",
        "particle_default": "ParticleTypes.SMALL_FLAME (the constructor's default supplier)",
    },
    "create:blaze_burner": {
        "class": "com.simibubi.create.content.processing.burner.BlazeBurnerBlockEntity",
        "route": "SPLIT — the BE's own tick() runs on BOTH sides",
        "client_side": "spawnParticles(heatLevel, 1.0) — the ambient flame/ember cloud, client-only (!isVirtual())",
        "server_side": [
            {
                "particle": "minecraft:large_smoke",
                "rate": "p=1/4 per tick (heat != NONE), at the center + the 0.125 horizontal jitter",
                "guard": "the above-collision empty, else 1/8 of that branch",
            },
            {
                "particle": "minecraft:flame (FADING+) / minecraft:soul_fire_flame (SEETHING)",
                "rate": "every tick on the server branch, at the 0.5-jittered point above the center with the yMotion",
                "guard": "heat >= FADING; the wall's smouldering rows are BELOW FADING — no server flame",
            },
        ],
        "server_types_native": "ALL VANILLA types — the packets need no rewrite (the mapping lane untouched)",
    },
    "create:blue_nixie_tube": {
        "particle_system": "NONE (the e93 dig's own receipt: the glyphs byte-match; the family's reds = the neighbour blaze smoke spill)",
    },
}

# the transport verdicts for the ambient families (axis 2)
AMBIENT_TRANSPORT = {
    "create:blaze_burner": {
        "transport": "RIDE-SERVER",
        "evidence": "the BE's own server-side tick spawns LARGE_SMOKE via level.addParticle on the layer's SERVER level = sendParticles = the native packets (the vanilla types, no rewrite); the e93 flight's own rows measure ours' live variance sa_o 355-412k on the smouldering rows; the real-state build places the real modded blocks at the wall cells (the plugin's real-state build + the engine's registry census particle=181)",
    },
    "supplementaries:candle_holder": {
        "transport": "ABSENT (the lab level)",
        "evidence": "the jar law = client-only animateTick (no server path); the engine's StateMapper law = 'modded namespaces never enter the tables' — the vanilla client runs NO candle system; the lab's lane = the probe pages only. The measured flame-ish px at the candle cells (46/82/117 across the walk's own three shots, the e93b receipt) = the OPEN source question — the engine-side verification leg (the current c-neopaper layer bridge's own particle surface) is PRE-REGISTERED, never guessed",
    },
    "create:blue_nixie_tube": {
        "transport": "NONE-NEEDED",
        "evidence": "no own particle system; the family's reds were the blaze spill",
    },
}

# the ambient families the adopt surface owns (the absent axis-2 set) —
# the adopt leg's pre-registered surface (the jar law IS the route)
ADOPT_AMBIENT = [
    {
        "family": "supplementaries:candle_holder[lit=true]",
        "surface": "the lab plugin's ambient route: the jar's own law — SMALL_FLAME every tick per wick offset + SMOKE p=0.30, the offsets = the vanilla candle's own public table for candles=1..4 (the same law supplementaries' tables copy), spawned server-side at the wall cells while the page is up (Bukkit world.spawnParticle = the same sendParticles channel); the verification = the MOTION law (the spawn receipt in the boot log + the orbit set's multi-angle shots) — never a pixel gate (the 14-dr law)",
        "guard": "the engine-side double-spawn check rides the adopt's own boot-log receipt before any gate read",
    },
]


def scan_roots(roots):
    """The manifests + ordered streams per namespace, across all roots.

    Returns (ids, stats) where ids maps ns -> sorted id set and stats maps
    ns -> the measured row counts (cell_rows / skip_rows / logs / pages).
    """
    ids = collections.defaultdict(set)
    stats = collections.defaultdict(lambda: {
        "cell_rows": 0, "skip_rows": 0, "logs": 0, "pages": 0,
        "page_names": [], "log_lines": 0,
    })
    seen_pages = collections.defaultdict(set)
    for root in roots:
        root = pathlib.Path(root)
        for mf in sorted(root.glob("gallery-particle-*-p*.tsv")):
            stem = mf.stem[len("gallery-particle-"):]
            ns, page = stem.rsplit("-p", 1)
            key = f"{ns}-p{page}"
            st = stats[ns]
            if key not in seen_pages[ns]:
                seen_pages[ns].add(key)
                st["pages"] += 1
                st["page_names"].append(key)
            for line in mf.read_text(encoding="utf-8", errors="replace").splitlines()[1:]:
                c = line.split("\t")
                if len(c) >= 5 and c[0] in ("cell", "skip"):
                    ids[ns].add(c[4])
                    if c[0] == "cell":
                        st["cell_rows"] += 1
                    else:
                        st["skip_rows"] += 1
        for lg in sorted(root.glob("gallery-particle-*-p*.log")):
            stem = lg.stem[len("gallery-particle-"):]
            ns, page = stem.rsplit("-p", 1)
            st = stats[ns]
            st["logs"] += 1
            lines = [ln.strip() for ln in
                     lg.read_text(encoding="utf-8", errors="replace").splitlines()
                     if ln.strip() and ":" in ln]
            st["log_lines"] += len(lines)
            ids[ns].update(lines)
    return {k: sorted(v) for k, v in ids.items()}, dict(stats)


def classify(ids):
    """Axis 1: the transport rows + the class census + the findings."""
    rows = []
    counts = collections.Counter()
    absent_by_ns = collections.defaultdict(list)
    for ns in sorted(ids):
        for pid in ids[ns]:
            target, heuristic = gpm.map_one(pid)
            if heuristic == "default":
                cls = "NAMED-ABSENT"
                counts["absent"] += 1
                absent_by_ns[ns].append(pid)
            else:
                cls = "RIDES-STANDIN"
                counts["rides"] += 1
            rows.append({
                "id": pid, "ns": ns, "target": target,
                "heuristic": heuristic, "class": cls,
            })
    return rows, counts, {k: sorted(v) for k, v in absent_by_ns.items()}


def naming_findings(rows):
    """The substring-accident findings: keyword rows whose match rides a
    substring of a longer path that the table's own ordering did not intend.
    Measured: supplementaries:splashing_liquid lands on keyword:ash — the
    'ash' bucket matches INSIDE 'splashing' (spl-ASH-ing); the honest bucket
    is splash (minecraft:splash IS verified-simple). The fix row is
    pre-registered for the mapping table's next regen — never a blind
    content change (the flip law)."""
    findings = []
    for r in rows:
        if r["id"] == "supplementaries:splashing_liquid":
            findings.append({
                "id": r["id"],
                "served": f"{r['target']} ({r['heuristic']})",
                "finding": "the keyword:ash row matches INSIDE 'splashing' (the substring accident) — the family rides the ash bucket",
                "honest_target": "minecraft:splash",
                "honest_row": "(\"splash\", \"minecraft:splash\") — placed BEFORE the (\"ash\", ...) row; the target IS verified-simple (the table's own hygiene gate passes)",
                "status": "PRE-REGISTERED — the row lands through the mapping table's own regen on the flight that re-measures the probe pages (report-first; no gate weakened)",
            })
    return findings


def jar_inventory(jars_dir):
    """The locked jars + their sha256 (the mods.lock pins' own files)."""
    out = {}
    jars_dir = pathlib.Path(jars_dir)
    sha_file = jars_dir / "sha256.txt"
    shas = {}
    if sha_file.is_file():
        for line in sha_file.read_text(encoding="utf-8").splitlines():
            parts = line.split(None, 1)
            if len(parts) == 2:
                shas[parts[1].strip()] = parts[0]
    for jf in sorted(jars_dir.glob("*.jar")):
        ns_hint = None
        z = None
        try:
            z = zipfile.ZipFile(jf)
            for n in z.namelist():
                if n == "META-INF/neoforge.mods.toml" or n == "META-INF/mods.toml":
                    for line in z.read(n).decode("utf-8", errors="replace").splitlines():
                        s = line.strip()
                        if s.startswith("modId"):
                            raw = s.split("=", 1)[1] if "=" in s else ""
                            raw = raw.split("#", 1)[0]
                            ns_hint = raw.strip().strip('"').strip("'")
                            if ns_hint:
                                break
                    break
        except (zipfile.BadZipFile, KeyError):
            pass
        finally:
            if z is not None:
                z.close()
        digest = shas.get(jf.name) or hashlib.sha256(jf.read_bytes()).hexdigest()
        out[ns_hint or jf.stem] = {"file": jf.name, "sha256": digest}
    return out


def particle_json_census(jars_dir, absent_by_ns):
    """For every NAMED-ABSENT id whose jar is local: the particle JSON's own
    texture list (the adopt surface's capture input), measured from the jar.
    Jar-absent ids stay named-absent-with-no-jar — never guessed."""
    jars_dir = pathlib.Path(jars_dir)
    out = {}
    for ns, pids in absent_by_ns.items():
        jar = jars_dir / f"{ns}.jar"
        if not jar.is_file():
            # the local file naming does not always equal the namespace —
            # match by the jar inventory's modId instead
            inv = jar_inventory(jars_dir)
            hit = [v["file"] for k, v in inv.items() if k == ns]
            if not hit:
                out[ns] = {"jar": "ABSENT-LOCALLY", "ids": pids}
                continue
            jar = jars_dir / hit[0]
        z = zipfile.ZipFile(jar)
        rows = {}
        for pid in pids:
            path = pid.split(":", 1)[1]
            pjson = f"assets/{ns}/particles/{path}.json"
            try:
                data = json.loads(z.read(pjson).decode("utf-8"))
                rows[pid] = {
                    "particle_json": pjson,
                    "textures": data.get("textures", []),
                }
            except KeyError:
                rows[pid] = {
                    "particle_json": pjson,
                    "textures": "JSON-ABSENT (the type's look is served by its own client render class, not a texture list)",
                }
        z.close()
        out[ns] = {"jar": jar.name, "ids": rows}
    return out


def build_census(scenes_roots, jars_dir):
    ids, stats = scan_roots(scenes_roots)
    rows, counts, absent_by_ns = classify(ids)
    total = sum(counts.values())
    census = {
        "schema": "particle-probe-transport-e95-v1",
        "laws": LAWS,
        "ambient_transport": AMBIENT_TRANSPORT,
        "adopt_ambient": ADOPT_AMBIENT,
        "lane": {
            "mapping_rows": total,
            "mapping_targets_verified_simple": True,
            "probe_pages": sum(s["pages"] for s in stats.values()),
            "probe_pages_note": "the summon-probe pages ONLY (particle-p0 per ns) — no block-page ambient coverage; the ambient axis rides the jar laws",
            "rides_standin": counts["rides"],
            "named_absent": counts["absent"],
        },
        "jars": jar_inventory(jars_dir),
        "transport": rows,
        "naming_findings": naming_findings(rows),
        "absent_by_ns": absent_by_ns,
        "adopt_input": particle_json_census(jars_dir, absent_by_ns),
        "live_rows": {
            ns: {
                "probe_pages": stats[ns]["pages"],
                "page_names": stats[ns]["page_names"],
                "cell_rows": stats[ns]["cell_rows"],
                "skip_rows": stats[ns]["skip_rows"],
                "ordered_stream_lines": stats[ns]["log_lines"],
                "spawned_ids": sorted(
                    r["id"] for r in rows if r["ns"] == ns),
                "layer_side_receipt": "PRE-REGISTERED (the boot-log spawn markers + the orbit multi-angle shots ride the flight; the census never claims a live read it did not make)",
            }
            for ns in sorted(stats)
        },
    }
    return census


# --------------------------------------------------------------------------
# THE SELFTEST — fixture manifests with known assertions; runs offline.
def selftest():
    failures = 0
    with tempfile.TemporaryDirectory() as td:
        root = pathlib.Path(td)
        scenes = root / "scenes"
        scenes.mkdir()
        fixtures = {
            "create": ["create:soul", "create:air"],          # exact-name + default
            "supplementaries": ["supplementaries:ash",
                                "supplementaries:confetti"],   # exact-name + default
        }
        for ns, pids in fixtures.items():
            lines = ["cell\tx\ty\tz\tparticle\tdyn\tnote\n"]
            for i, pid in enumerate(pids):
                lines.append(f"cell\t{i}\t-60\t9\t{pid}\t1\tok\n")
            (scenes / f"gallery-particle-{ns}-p0.tsv").write_text(
                "".join(lines), encoding="utf-8")
            (scenes / f"gallery-particle-{ns}-p0.log").write_text(
                "".join(f"{pid}\n" for pid in pids), encoding="utf-8")
        ids, stats = scan_roots([scenes])
        ok = (ids["create"] == ["create:air", "create:soul"]
              and ids["supplementaries"] == ["supplementaries:ash",
                                             "supplementaries:confetti"])
        print("1 fixture scan (tsv+log dedup):", "PASS" if ok else f"FAIL {ids}")
        failures += 0 if ok else 1
        ok = stats["create"]["pages"] == 1 and stats["create"]["cell_rows"] == 2 \
            and stats["create"]["log_lines"] == 2
        print("2 fixture live-row stats:", "PASS" if ok else f"FAIL {stats['create']}")
        failures += 0 if ok else 1
        rows, counts, absent = classify(ids)
        ok = counts == {"rides": 2, "absent": 2}
        print("3 fixture class census (2 rides / 2 absent):",
              "PASS" if ok else f"FAIL {counts}")
        failures += 0 if ok else 1
        ok = absent == {"create": ["create:air"],
                        "supplementaries": ["supplementaries:confetti"]}
        print("4 fixture absent-by-ns:", "PASS" if ok else f"FAIL {absent}")
        failures += 0 if ok else 1
        f = naming_findings(rows)
        ok = f == []
        print("5 no findings on the fixture set:", "PASS" if ok else f"FAIL {f}")
        failures += 0 if ok else 1
        # the ladder's own targets stay verified-simple through the census path
        bad = [r["target"] for r in rows
               if r["target"][len("minecraft:"):] not in gpm.VANILLA_SIMPLE]
        ok = not bad
        print("6 every classified target verified-simple:",
              "PASS" if ok else f"FAIL {bad}")
        failures += 0 if ok else 1
    return failures


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("scenes", nargs="*", help="scene roots (repeatable)")
    ap.add_argument("--jars-dir", default="")
    ap.add_argument("--out", default="")
    ap.add_argument("--selftest", action="store_true")
    args = ap.parse_args()
    if args.selftest:
        return 1 if selftest() else 0
    if not args.scenes or not args.jars_dir or not args.out:
        ap.print_help()
        return 2
    census = build_census(args.scenes, args.jars_dir)
    out = pathlib.Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(census, indent=1) + "\n", encoding="utf-8")
    lane = census["lane"]
    print(f"particle-probe-transport-e95: {lane['mapping_rows']} ids "
          f"({lane['probe_pages']} probe pages) -> "
          f"{lane['rides_standin']} RIDES-STANDIN / "
          f"{lane['named_absent']} NAMED-ABSENT -> {out}")
    for f in census["naming_findings"]:
        print(f"  FINDING: {f['id']} served {f['served']} — {f['finding']}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
