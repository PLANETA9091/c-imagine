#!/usr/bin/env python3
"""The PARTICLE ADOPT SURFACE LEDGER (the 15-e97 leg — the route table for
the probe-page absent set; the landed 15-e94 adopt surface (the GalleryPlugin
ambient route) is the FIRST adopt implementation — the candle_holder jar law
spawning server-side; this ledger names the route for EVERY probe-page id the
census classifies NAMED-ABSENT, with the byte-exact capture receipts the
billboard wiring leg consumes).

The census (particle-probe-transport-e95.py) named 23 probe-page particle ids
NAMED-ABSENT: their transport rides the documented minecraft:poof default —
the modded id's OWN look never reaches the vanilla 26.3 client. This
instrument builds each absent family's ADOPT SURFACE from primary sources
(the ladder-locked jars' own particle JSONs + texture PNGs — the same
capture law the mesh lane runs) and emits:

  particle-adopt-surface-e95.json  the adopt ledger (per id: the route,
                                   the measured texture list, the capture
                                   receipts, the verification boundary)
  particle-adopt-surface-e95.tsv   the pack-side adopt table: modded_id,
                                   route, capture (the sprite list), guard

THE ROUTES (each measured from the jar, never guessed):

  POOF-IDENTITY        the particle JSON's textures are ALL
                       minecraft:generic_* — the poof family's own sprite
                       set. The default poof ALREADY serves the family's
                       real look; the adopt entry verifies the identity at
                       the flight (the client jar's own
                       assets/minecraft/particles/poof.json carries the
                       same generic list) and flips the census class to
                       RIDES-IDENTITY. No new content, no new gate.
  VANILLA-SPRITE       every texture is a vanilla-namespaced sprite
                       (e.g. the glitter_* set, drip_hang). The adopt
                       surface names the sprite list; the exact vanilla
                       particle whose own JSON carries the same list is
                       verified at the flight (the client jar's
                       assets/minecraft/particles/*.json) and the mapping
                       row lands through the table's own regen
                       (report-first) — the manufactured-lookalike trap is
                       closed by construction: nothing ships without the
                       client-jar read.
  OWN-TEXTURE-BILLBOARD the textures are the mod's OWN sprites: the adopt
                       surface captures them byte-exact from the locked
                       jar (the sha256 receipts below) and serves them as
                       a REAL billboard quad through the pack (the mesh
                       lane's hostSprite law — the pack hosts the captured
                       PNG, the replay spawns the display at the cell).
                       The MOTION gap (the modded particle's client-side
                       physics) stays the named gap — the orbit set's
                       multi-angle shots judge the look, never a pixel
                       gate (the 14-dr law).
  RENDER-CLASS         the particle JSON carries NO texture list (an empty
                       object/empty array): the look is served by the
                       type's own client render class fed by OPTIONS data.
                       The adopt route is the data route: the replay
                       rebuilds the vanilla-side equivalent options it
                       already knows (e.g. block_marker carrying the cell's
                       own blockstate — the manifest cell names it), else
                       the poof ledger stays and the render-class decompile
                       rides the flight. Named, never faked.
  JAR-ABSENT           the family's jar is not in the local lock dir — the
                       census names it honestly and the adopt entry rides
                       the flight's jar (the route table regenerates there).

Usage:
  particle-adopt-surface-e95.py --census <particle-probe-transport-e95.json>
                                --jars-dir <mods-dir>
                                --out-json <adopt.json> --out-tsv <adopt.tsv>
  particle-adopt-surface-e95.py --selftest
"""
import argparse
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


def texture_png(ns, sprite, jar):
    """The sprite id's own PNG path inside the jar:
    <ns>:<name> -> assets/<ns>/textures/particle/<name>.png."""
    name = sprite.split(":", 1)[1]
    return f"assets/{ns}/textures/particle/{name}.png"


def classify_route(textures):
    """The route from the MEASURED texture list (the jar's own JSON)."""
    if isinstance(textures, str) or not textures:
        return "RENDER-CLASS"
    if all(t.startswith("minecraft:generic_") for t in textures):
        return "POOF-IDENTITY"
    if all(t.startswith("minecraft:") for t in textures):
        return "VANILLA-SPRITE"
    return "OWN-TEXTURE-BILLBOARD"


ROUTE_NOTES = {
    "POOF-IDENTITY": {
        "action": "the default poof already plays the family's own sprite set — no new content; the census class flips to RIDES-IDENTITY once the flight's client-jar read verifies poof.json carries the same generic list",
        "verification": "the flight reads the client jar's assets/minecraft/particles/poof.json and byte-compares the texture list",
    },
    "VANILLA-SPRITE": {
        "action": "the adopt names the measured vanilla sprite list; the matching vanilla particle (the one whose own JSON carries the same list) lands through the mapping table's regen on the flight that verifies it",
        "verification": "the flight reads the client jar's assets/minecraft/particles/*.json and finds the exact list match — nothing ships on a memory claim (the manufactured-lookalike trap)",
    },
    "OWN-TEXTURE-BILLBOARD": {
        "action": "the captured sprites ride the pack as byte-exact PNGs (the mesh lane's hostSprite law) and the replay serves the billboard quad at the cell — the REAL look on the vanilla client",
        "verification": "the capture receipts below (sha256 per sprite) + the orbit set's multi-angle shots judge the served look; the MOTION gap stays the named gap (the 14-dr law), never a pixel gate",
    },
    "RENDER-CLASS": {
        "action": "no texture list exists — the data route: the replay rebuilds the vanilla-side equivalent options it already knows (block_marker carrying the cell's own blockstate where the family names one), else the poof ledger stays and the render-class decompile rides the flight",
        "verification": "the render-class decompile + the options route receipt on the flight; the poof ledger stays honest until then",
    },
    "JAR-ABSENT": {
        "action": "the family's jar is not in the local lock dir — the route table regenerates where the jar is present (the flight's ladder checkout)",
        "verification": "the same classification runs on the flight's own jars; nothing is guessed here",
    },
}


def capture_sprites(ns, textures, jar_path):
    """Byte-exact capture of the OWN-TEXTURE sprites: the extracted PNG +
    its sha256 + size — the pack's hostSprite inputs."""
    out = {}
    z = zipfile.ZipFile(jar_path)
    try:
        for sprite in textures:
            png_path = texture_png(ns, sprite, jar_path)
            try:
                blob = z.read(png_path)
                out[sprite] = {
                    "png": png_path,
                    "bytes": len(blob),
                    "sha256": hashlib.sha256(blob).hexdigest(),
                }
            except KeyError:
                out[sprite] = {"png": png_path, "capture": "PNG-ABSENT (the JSON names a sprite the jar does not carry — the flight's capture receipts decide)"}
    finally:
        z.close()
    return out


def build_adopt(census, jars_dir):
    jars_dir = pathlib.Path(jars_dir)
    inv = census.get("jars") or {}
    adopt = []
    rows = []
    for ns, entry in sorted(census.get("adopt_input", {}).items()):
        jar_file = None
        if entry.get("jar") != "ABSENT-LOCALLY":
            jar_file = entry["jar"]
        else:
            # match by the inventory's modId (the census keyed it)
            j = inv.get(ns)
            if j:
                jar_file = j["file"]
        jar_path = jars_dir / jar_file if jar_file else None
        ids = entry["ids"]
        if isinstance(ids, list):
            # the jar-absent shape: the ids carry no measured textures
            for pid in ids:
                adopt.append({
                    "id": pid, "route": "JAR-ABSENT",
                    "textures": None,
                    "note": ROUTE_NOTES["JAR-ABSENT"]["action"],
                })
                rows.append(f"{pid}\tJAR-ABSENT\t-\tno local jar; regen on the flight")
            continue
        for pid, meas in sorted(ids.items()):
            textures = meas["textures"]
            route = classify_route(textures)
            item = {
                "id": pid, "route": route,
                "particle_json": meas["particle_json"],
                "textures": textures,
                "note": ROUTE_NOTES[route]["action"],
                "verification": ROUTE_NOTES[route]["verification"],
            }
            if route == "OWN-TEXTURE-BILLBOARD":
                item["capture"] = capture_sprites(
                    ns, textures, jars_dir / jar_file)
            adopt.append(item)
            cap = "-"
            if route == "OWN-TEXTURE-BILLBOARD":
                caps = []
                for sprite, c in item["capture"].items():
                    caps.append(f"{sprite}={c['sha256'][:12]}"
                                if "sha256" in c else f"{sprite}=ABSENT")
                cap = ",".join(caps)
            rows.append(f"{pid}\t{route}\t{cap}")
    return adopt, rows


# --------------------------------------------------------------------------
def selftest():
    """Fixture jar in a temp dir: one own-texture particle + one generic
    poof-identity + one render-class + the census-shaped input; the
    classification, the capture and the TSV shape all assert."""
    failures = 0
    with tempfile.TemporaryDirectory() as td:
        root = pathlib.Path(td)
        mods = root / "mods"
        mods.mkdir()
        # a 1x1 PNG (the smallest valid one) for the fixture sprite
        png = bytes.fromhex(
            "89504e470d0a1a0a0000000d4948445200000001000000010806000000"
            "1f15c4890000000d4944415478da63f8cfc0f01f0005000145a3b2b4"
            "0000000049454e44ae426082")
        jar = mods / "fixturemod-1.0.jar"
        with zipfile.ZipFile(jar, "w") as z:
            z.writestr("META-INF/neoforge.mods.toml",
                       'modId = "fixturemod"\n')
            z.writestr("assets/fixturemod/particles/confetti.json",
                       '{"textures": ["fixturemod:confetti_0"]}')
            z.writestr("assets/fixturemod/textures/particle/confetti_0.png",
                       png)
            z.writestr("assets/fixturemod/particles/poof_like.json",
                       '{"textures": ["minecraft:generic_7",'
                       ' "minecraft:generic_0"]}')
            z.writestr("assets/fixturemod/particles/render_class.json",
                       "{}")
        census = {
            "jars": {"fixturemod": {"file": "fixturemod-1.0.jar",
                                    "sha256": "x"}},
            "adopt_input": {"fixturemod": {"jar": "fixturemod-1.0.jar", "ids": {
                "fixturemod:confetti": {
                    "particle_json": "assets/fixturemod/particles/confetti.json",
                    "textures": ["fixturemod:confetti_0"]},
                "fixturemod:poof_like": {
                    "particle_json": "assets/fixturemod/particles/poof_like.json",
                    "textures": ["minecraft:generic_7", "minecraft:generic_0"]},
                "fixturemod:render_class": {
                    "particle_json": "assets/fixturemod/particles/render_class.json",
                    "textures": []},
            }}},
        }
        adopt, rows = build_adopt(census, mods)
        routes = {a["id"]: a["route"] for a in adopt}
        ok = routes == {
            "fixturemod:confetti": "OWN-TEXTURE-BILLBOARD",
            "fixturemod:poof_like": "POOF-IDENTITY",
            "fixturemod:render_class": "RENDER-CLASS",
        }
        print("1 fixture route classification:", "PASS" if ok else f"FAIL {routes}")
        failures += 0 if ok else 1
        cap = adopt[0]["capture"]["fixturemod:confetti_0"]
        ok = cap["bytes"] > 0 and len(cap["sha256"]) == 64
        print("2 fixture capture receipt (sha256 + size):",
              "PASS" if ok else f"FAIL {cap}")
        failures += 0 if ok else 1
        ok = len(rows) == 3 and all(len(r.split("\t")) == 3 for r in rows)
        print("3 fixture TSV shape (3 rows, 3 cols):",
              "PASS" if ok else f"FAIL {rows}")
        failures += 0 if ok else 1
        census2 = dict(census)
        census2["adopt_input"] = {"bop": {"jar": "ABSENT-LOCALLY",
                                          "ids": ["bop:binary"]}}
        adopt2, rows2 = build_adopt(census2, mods)
        ok = adopt2[0]["route"] == "JAR-ABSENT"
        print("4 fixture jar-absent route:", "PASS" if ok else f"FAIL {adopt2}")
        failures += 0 if ok else 1
    return failures


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--census", default="")
    ap.add_argument("--jars-dir", default="")
    ap.add_argument("--out-json", default="")
    ap.add_argument("--out-tsv", default="")
    ap.add_argument("--selftest", action="store_true")
    args = ap.parse_args()
    if args.selftest:
        return 1 if selftest() else 0
    if not (args.census and args.jars_dir and args.out_json and args.out_tsv):
        ap.print_help()
        return 2
    census = json.loads(pathlib.Path(args.census).read_text(encoding="utf-8"))
    adopt, rows = build_adopt(census, args.jars_dir)
    ledger = {
        "schema": "particle-adopt-surface-e95-v1",
        "census": census.get("schema"),
        "routes": {k: {"action": v["action"], "verification": v["verification"]}
                   for k, v in ROUTE_NOTES.items()},
        "adopt": adopt,
    }
    out_json = pathlib.Path(args.out_json)
    out_json.parent.mkdir(parents=True, exist_ok=True)
    out_json.write_text(json.dumps(ledger, indent=1) + "\n", encoding="utf-8")
    out_tsv = pathlib.Path(args.out_tsv)
    out_tsv.write_text(
        "# generated by particle-adopt-surface-e95.py from the census's"
        " named-absent set (deterministic; do not edit)\n"
        "# Format (TSV): modded_particle_id <TAB> route <TAB> capture\n"
        "# route: POOF-IDENTITY / VANILLA-SPRITE / OWN-TEXTURE-BILLBOARD /"
        " RENDER-CLASS / JAR-ABSENT\n"
        "# capture: sprite=sha256-12 per own-texture sprite; '-' otherwise\n"
        + "".join(r + "\n" for r in rows) + "",
        encoding="utf-8")
    import collections
    counts = collections.Counter(a["route"] for a in adopt)
    print(f"particle-adopt-surface-e95: {len(adopt)} absent ids adopted ->"
          f" {out_json} + {out_tsv}")
    for route, n in sorted(counts.items()):
        print(f"  {route}: {n}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
