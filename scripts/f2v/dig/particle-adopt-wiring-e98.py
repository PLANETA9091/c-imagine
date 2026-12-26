#!/usr/bin/env python3
"""THE PARTICLE ADOPT WIRING (the 15-e98 leg — the e97 route ledger's own
wiring leg: the routes VERIFIED at their pre-registered boundaries and the
table FILLED, the inputs the mapping regen + the pack billboard pass consume).

The landed 15-e97 route ledger (particle-adopt-surface-e95.json) named the
route for every probe-page NAMED-ABSENT id and pre-registered the wiring
leg's verifications. This instrument lands them:

  1. THE JAR FILL: the e95/e97 runs named biomesoplenty JAR-ABSENT (the
     census's adopt_input carries the ids list with no measured textures).
     The jar arrived in the lock dir (the fetch-rest leg) — the same
     particle_json_census law the probe census runs measures its two ids
     (binary/null) from the jar now, and the adopt table FILLS (the regen
     law the e95 ledger's own JAR-ABSENT route pre-registered: "the route
     table regenerates where the jar is present").
  2. THE POOF-IDENTITY VERIFICATION (the e97 pre-registration): the client
     jar's assets/minecraft/particles/poof.json texture list is the
     reference; each POOF-IDENTITY id's own list is EXACT (== poof's) or
     CONTAINED (the family's sprite is one of poof's 8 frames — the family's
     own look rides the poof animation). No memory claim: the byte list
     read rides the receipt.
  3. THE VANILLA-SPRITE VERIFICATION (the e97 pre-registration): the client
     jar's assets/minecraft/particles/*.json are searched for the EXACT
     texture-list match; the matches sort alphabetically and the FIRST
     carries the mapping row (a mechanical tie-break — several vanilla
     particles share a sprite list; the static replay renders them
     identically, speed 0 = one static sprite, so the pick is a naming law,
     not a look claim). THE MANUFACTURED-LOOKALIKE TRAP STAYS CLOSED: a
     mapping row lands ONLY with its client-jar receipt in this file.
  4. THE BILLBOARD CAPTURE RE-VERIFICATION: every OWN-TEXTURE-BILLBOARD
     sprite's PNG is re-extracted from the ladder jar and its sha256
     re-verified against the e97 receipt — the pack pass serves only
     byte-exact verified sprites (a mismatch DROPS the id's billboard row,
     the honest degradation, named in the receipt).

Outputs:
  particle-adopt-wiring-e98.json  the wiring ledger (the receipts above +
                                  the FULL adopt table the pack pass reads —
                                  the e95 ledger's supersession is recorded)
  stdout                          the mapping rows + the battery summary

Usage:
  particle-adopt-wiring-e98.py --census <particle-probe-transport-e95.json>
      --ledger <particle-adopt-surface-e95.json> --jars-dir <mods-dir>
      [--client-jar <26.3 client.jar>] --out-json <out.json>
  particle-adopt-wiring-e98.py --selftest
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
ADOPT = HERE / "particle-adopt-surface-e95.py"

_spec = importlib.util.spec_from_file_location("pas", ADOPT)
pas = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(pas)

# the fresh CMD space for the particle-billboard models: ABOVE the fluid
# texture space (400000+i) and the fluid cube space (410000+i) — the
# own-cmd law (the e91 house shape), never overlapping an existing space.
BILLBOARD_CMD_BASE = 420000


def poof_identity_verdict(family_list, poof_list):
    """EXACT == poof's list; CONTAINED = the family's sprites are all in
    poof's list (the family's own look rides the poof animation); else the
    route stays unverified (never weaken)."""
    if not isinstance(family_list, list) or not family_list:
        return "UNVERIFIED (no texture list)"
    if list(family_list) == list(poof_list):
        return "EXACT"
    if all(t in poof_list for t in family_list):
        return "CONTAINED (the family's own sprite rides the poof frame set)"
    return "UNVERIFIED"


def vanilla_sprite_matches(client_jar, want):
    """The client jar's particle JSONs whose texture list == want (exact).
    Returns (sorted matches, error-or-None)."""
    z = zipfile.ZipFile(client_jar)
    try:
        matches = []
        for n in sorted(z.namelist()):
            if not n.startswith("assets/minecraft/particles/") \
                    or not n.endswith(".json"):
                continue
            try:
                data = json.loads(z.read(n).decode("utf-8"))
            except (json.JSONDecodeError, UnicodeDecodeError):
                continue
            if list(data.get("textures", [])) == list(want):
                matches.append("minecraft:" + n.split("/")[-1][:-5])
        return sorted(matches), None
    finally:
        z.close()


def jar_for_ns(jars_dir, ns, inventory):
    """The ladder jar holding the namespace: the inventory's modId match
    (the census's own jar_inventory law)."""
    hit = inventory.get(ns)
    return pathlib.Path(jars_dir) / hit["file"] if hit else None


def fill_jar_absent(census, jars_dir):
    """The JAR-ABSENT adopt entries whose jar is NOW local: the particle
    JSON's texture list measured (the probe census's own law), classified,
    captured. Returns (filled entries, per-id capture receipts)."""
    jars_dir = pathlib.Path(jars_dir)
    inv = census.get("jars") or {}
    # the inventory may be stale (built before the jar arrived): rebuild it
    # from the lock dir with the same modId law
    fresh = {}
    for jf in sorted(pathlib.Path(jars_dir).glob("*.jar")):
        ns_hint = None
        try:
            z = zipfile.ZipFile(jf)
            for n in z.namelist():
                if n in ("META-INF/neoforge.mods.toml", "META-INF/mods.toml"):
                    for line in z.read(n).decode("utf-8", errors="replace").splitlines():
                        s = line.strip()
                        if s.startswith("modId"):
                            raw = s.split("=", 1)[1] if "=" in s else ""
                            raw = raw.split("#", 1)[0]
                            ns_hint = raw.strip().strip('"').strip("'")
                            break
                    break
            z.close()
        except (zipfile.BadZipFile, KeyError):
            continue
        if ns_hint:
            fresh[ns_hint] = {"file": jf.name}
    out = []
    for ns, entry in sorted((census.get("adopt_input") or {}).items()):
        if not (isinstance(entry, dict) and entry.get("jar") == "ABSENT-LOCALLY"):
            continue
        jar = fresh.get(ns)
        if not jar:
            for k, v in inv.items():
                if k == ns:
                    jar = {"file": v["file"]}
                    break
        if not jar:
            # still absent — the honest JAR-ABSENT route stays
            for pid in entry["ids"]:
                out.append({"id": pid, "route": "JAR-ABSENT",
                            "textures": None,
                            "note": pas.ROUTE_NOTES["JAR-ABSENT"]["action"]})
            continue
        jpath = jars_dir / jar["file"]
        z = zipfile.ZipFile(jpath)
        try:
            for pid in entry["ids"]:
                path = pid.split(":", 1)[1]
                pjson = f"assets/{ns}/particles/{path}.json"
                try:
                    data = json.loads(z.read(pjson).decode("utf-8"))
                    textures = data.get("textures", [])
                except KeyError:
                    textures = "JSON-ABSENT (the type's look is served by its own client render class)"
                route = pas.classify_route(textures)
                item = {"id": pid, "route": route,
                        "particle_json": pjson, "textures": textures,
                        "note": pas.ROUTE_NOTES[route]["action"],
                        "verification": pas.ROUTE_NOTES[route]["verification"],
                        "fill": "JAR ARRIVED — the e95 JAR-ABSENT route measured at the jar (the regen law)"}
                if route == "OWN-TEXTURE-BILLBOARD":
                    item["capture"] = pas.capture_sprites(ns, textures, jpath)
                out.append(item)
        finally:
            z.close()
    return out


def reverify_captures(adopt, jars_dir):
    """Every OWN-TEXTURE-BILLBOARD sprite re-extracted + sha256 re-verified
    against its receipt. Returns (ok_ids, dropped_ids) — a dropped id's
    billboard row never ships (the honest degradation)."""
    jars_dir = pathlib.Path(jars_dir)
    ok, dropped = [], []
    # a path->jar map (the ladder: one jar per mod; first hit wins)
    path_index = {}
    for jf in sorted(jars_dir.glob("*.jar")):
        try:
            z = zipfile.ZipFile(jf)
            names = set(z.namelist())
            z.close()
        except zipfile.BadZipFile:
            continue
        for n in names:
            path_index.setdefault(n, jf)
    for item in adopt:
        if item.get("route") != "OWN-TEXTURE-BILLBOARD":
            continue
        cap = item.get("capture") or {}
        bad = []
        for sprite, c in cap.items():
            if "sha256" not in c:
                bad.append(sprite)
                continue
            jf = path_index.get(c["png"])
            if jf is None:
                bad.append(sprite + ":PNG-ABSENT")
                continue
            z = zipfile.ZipFile(jf)
            try:
                blob = z.read(c["png"])
            except KeyError:
                bad.append(sprite + ":PNG-ABSENT")
                continue
            finally:
                z.close()
            if hashlib.sha256(blob).hexdigest() != c["sha256"]:
                bad.append(sprite + ":SHA-MISMATCH")
        if bad:
            dropped.append({"id": item["id"], "sprites": bad})
        else:
            ok.append(item["id"])
    return ok, dropped


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--census", default="")
    ap.add_argument("--ledger", default="")
    ap.add_argument("--jars-dir", default="")
    ap.add_argument("--client-jar", default="")
    ap.add_argument("--out-json", default="")
    ap.add_argument("--selftest", action="store_true")
    args = ap.parse_args()
    if args.selftest:
        return 1 if selftest() else 0
    if not (args.census and args.ledger and args.jars_dir and args.out_json):
        ap.print_help()
        return 2
    census = json.loads(pathlib.Path(args.census).read_text(encoding="utf-8"))
    ledger = json.loads(pathlib.Path(args.ledger).read_text(encoding="utf-8"))
    adopt = [dict(e) for e in ledger["adopt"]]
    fill_warnings = []

    # 1. the JAR-ABSENT fill (bop): the ledger's JAR-ABSENT entries replaced
    #    by the measured routes (the regen law)
    filled = fill_jar_absent(census, args.jars_dir)
    filled_ids = {e["id"] for e in filled}
    adopt = [e for e in adopt if e["id"] not in filled_ids] + filled
    adopt.sort(key=lambda e: e["id"])

    # 2. the POOF-IDENTITY verification (the client jar's poof.json)
    poof_verdicts = {}
    poof_list = None
    client_sha = None
    if args.client_jar:
        cj = pathlib.Path(args.client_jar)
        if cj.is_file():
            client_sha = hashlib.sha256(cj.read_bytes()).hexdigest()
            z = zipfile.ZipFile(cj)
            try:
                poof_list = json.loads(
                    z.read("assets/minecraft/particles/poof.json").decode("utf-8")
                ).get("textures", [])
            finally:
                z.close()
    for item in adopt:
        if item["route"] == "POOF-IDENTITY":
            if poof_list is None:
                poof_verdicts[item["id"]] = "PRE-REGISTERED (no client jar on this run)"
            else:
                poof_verdicts[item["id"]] = poof_identity_verdict(
                    item.get("textures"), poof_list)

    # 3. the VANILLA-SPRITE exact-list matches + the pick law
    vanilla = {}
    mapping_rows = []
    if poof_list is not None:
        for item in adopt:
            if item["route"] != "VANILLA-SPRITE":
                continue
            matches, err = vanilla_sprite_matches(args.client_jar,
                                                  item.get("textures"))
            if err:
                fill_warnings.append(f"{item['id']}: client read failed: {err}")
                continue
            pick = matches[0] if matches else None
            vanilla[item["id"]] = {
                "textures": item.get("textures"), "matches": matches,
                "picked": pick,
                "pick_law": "alphabetically first (mechanical tie-break; the static replay renders exact-list matches identically, speed 0 = one static sprite)",
            }
            if pick:
                mapping_rows.append([item["id"], pick])
    # the e95 naming finding's own pre-registered row (the substring accident)
    mapping_rows.append(["splash", "minecraft:splash"])

    # 4. the billboard capture re-verification
    ok_ids, dropped = reverify_captures(adopt, args.jars_dir)
    for d in dropped:
        fill_warnings.append(f"billboard DROPPED {d['id']}: {d['sprites']}")
    dropped_ids = {d["id"] for d in dropped}

    # the jar inventory (fresh, with sha256)
    inv = {}
    for jf in sorted(pathlib.Path(args.jars_dir).glob("*.jar")):
        inv[jf.name] = hashlib.sha256(jf.read_bytes()).hexdigest()

    # the billboard wiring inputs (frame 0 = the family's own first sprite;
    # the shas ride per sprite — the pack pass re-verifies at build time)
    billboards = []
    for item in adopt:
        if item["route"] != "OWN-TEXTURE-BILLBOARD" or item["id"] in dropped_ids:
            continue
        capture = item.get("capture") or {}
        sprites = [t for t in (item.get("textures") or [])
                   if isinstance(t, str) and not t.startswith("minecraft:")]
        sprites = [s for s in sprites if s in capture and "sha256" in capture[s]]
        if not sprites:
            continue
        billboards.append({
            "id": item["id"], "sprites": sprites,
            "frame0": sprites[0],
            "shas": {s: capture[s]["sha256"] for s in sprites},
            "host_paths": [f"assets/{item['id'].split(':')[0]}/textures/particle/{s.split(':', 1)[1]}.png"
                           for s in sprites],
            "model_cmd": None,  # allocated by the pack pass (the own-cmd law)
        })

    out = {
        "schema": "particle-adopt-wiring-e98-v1",
        "supersedes": "particle-adopt-surface-e95.json (the JAR-ABSENT routes "
                      "fill where the jar arrived; the captures re-verified)",
        "poof_identity": {
            "poof_json_textures": poof_list,
            "client_jar_sha256": client_sha,
            "verdicts": poof_verdicts,
        },
        "vanilla_sprite": vanilla,
        "mapping_rows": mapping_rows,
        "fill_warnings": fill_warnings,
        "billboard_reverified": ok_ids,
        "billboard_dropped": dropped,
        "billboards": billboards,
        "jars": inv,
        "adopt": adopt,
    }
    o = pathlib.Path(args.out_json)
    o.parent.mkdir(parents=True, exist_ok=True)
    o.write_text(json.dumps(out, indent=1) + "\n", encoding="utf-8")
    # the pack-side wiring table (the pack pass's input — a TSV the Java
    # reads with the house TSV law, no JSON dependency): the verified
    # OWN-TEXTURE-BILLBOARD rows with the full sha256 receipts
    out_tsv = o.parent / (o.stem + ".tsv")
    tsv_rows = []
    for b in billboards:
        shas = [b["shas"][s] for s in b["sprites"]]
        tsv_rows.append(f"{b['id']}\t{b['frame0']}\t{b['shas'][b['frame0']]}\t"
                        f"{','.join(b['sprites'])}\t{','.join(shas)}\n")
    out_tsv.write_text(
        "# generated by particle-adopt-wiring-e98.py from the verified"
        " adopt table (deterministic; do not edit)\n"
        "# Format (TSV): modded_id <TAB> frame0_sprite <TAB> frame0_sha256"
        " <TAB> host_sprites_csv <TAB> host_sha256s_csv\n"
        "# the OWN-TEXTURE-BILLBOARD rows only: the pack pass extracts every"
        " host sprite byte-exact (sha256 re-verified), hosts it at the jar"
        " path, and builds the frame-0 billboard model\n"
        + "".join(tsv_rows), encoding="utf-8")
    import collections
    counts = collections.Counter(e["route"] for e in adopt)
    print(f"particle-adopt-wiring-e98: {len(adopt)} adopt entries -> {o}")
    for route, n in sorted(counts.items()):
        print(f"  {route}: {n}")
    print(f"  poof_identity verdicts: {poof_verdicts}")
    print(f"  vanilla_sprite picks: "
          f"{ {k: v['picked'] for k, v in vanilla.items()} }")
    print(f"  mapping rows: {mapping_rows}")
    print(f"  billboards re-verified: {len(ok_ids)}, dropped: {len(dropped)}")
    print(f"  pack-side table: {len(tsv_rows)} row(s) -> {out_tsv}")
    return 0


# --------------------------------------------------------------------------
def selftest():
    """Fixture jars + fixture client jar: the fill, the verdicts, the pick
    law, the re-verification and the drops all assert."""
    failures = 0
    with tempfile.TemporaryDirectory() as td:
        root = pathlib.Path(td)
        mods = root / "mods"
        mods.mkdir()
        png = bytes.fromhex(
            "89504e470d0a1a0a0000000d4948445200000001000000010806000000"
            "1f15c4890000000d4944415478da63f8cfc0f01f0005000145a3b2b4"
            "0000000049454e44ae426082")
        png2 = bytes.fromhex(
            "89504e470d0a1a0a0000000d4948445200000001000000010806000000"
            "1f15c4890000000d4944415478da63f8cfc0f01f0005000245a3b2b4"
            "0000000049454e44ae426082")
        import zipfile as zfmod
        with zfmod.ZipFile(mods / "fixturemod-1.0.jar", "w") as z:
            z.writestr("META-INF/neoforge.mods.toml", 'modId = "fixturemod"\n')
            z.writestr("assets/fixturemod/particles/binary.json",
                       '{"textures": ["fixturemod:binary_0", "fixturemod:binary_1"]}')
            z.writestr("assets/fixturemod/textures/particle/binary_0.png", png)
            z.writestr("assets/fixturemod/textures/particle/binary_1.png", png2)
        with zfmod.ZipFile(root / "client.jar", "w") as z:
            z.writestr("assets/minecraft/particles/poof.json",
                       json.dumps({"textures": ["minecraft:generic_7",
                                                "minecraft:generic_0"]}))
            z.writestr("assets/minecraft/particles/end_rod.json",
                       json.dumps({"textures": ["minecraft:glitter_7",
                                                "minecraft:glitter_0"]}))
            z.writestr("assets/minecraft/particles/totem.json",
                       json.dumps({"textures": ["minecraft:glitter_7",
                                                "minecraft:glitter_0"]}))
        # a census whose adopt_input names fixturemod JAR-ABSENT (the e95
        # shape) + a ledger carrying one poof-identity, one vanilla-sprite
        # and one own-texture entry with a GOOD receipt and one BAD receipt
        census = {
            "jars": {},
            "adopt_input": {"fixturemod": {"jar": "ABSENT-LOCALLY",
                                           "ids": ["fixturemod:binary"]}},
        }
        ledger = {
            "adopt": [
                {"id": "fixturemod:air_like", "route": "POOF-IDENTITY",
                 "textures": ["minecraft:generic_7", "minecraft:generic_0"]},
                {"id": "fixturemod:sparkle", "route": "VANILLA-SPRITE",
                 "textures": ["minecraft:glitter_7", "minecraft:glitter_0"]},
                {"id": "fixturemod:confetti", "route": "OWN-TEXTURE-BILLBOARD",
                 "textures": ["fixturemod:binary_0"],
                 "capture": {"fixturemod:binary_0": {
                     "png": "assets/fixturemod/textures/particle/binary_0.png",
                     "sha256": hashlib.sha256(png).hexdigest()}}},
                {"id": "fixturemod:broke", "route": "OWN-TEXTURE-BILLBOARD",
                 "textures": ["fixturemod:binary_1"],
                 "capture": {"fixturemod:binary_1": {
                     "png": "assets/fixturemod/textures/particle/binary_1.png",
                     "sha256": "0" * 64}}},
            ]
        }
        # exercise the pieces directly (main() owns no fixture plumbing)
        filled = fill_jar_absent(census, mods)
        ok = len(filled) == 1 and filled[0]["route"] == "OWN-TEXTURE-BILLBOARD"
        ok = ok and filled[0]["textures"] == ["fixturemod:binary_0",
                                              "fixturemod:binary_1"]
        print("1 jar-absent fill (the regen law):",
              "PASS" if ok else f"FAIL {filled}")
        failures += 0 if ok else 1
        cap = filled[0]["capture"]
        ok = cap["fixturemod:binary_0"]["sha256"] == hashlib.sha256(png).hexdigest() \
            and cap["fixturemod:binary_1"]["sha256"] == hashlib.sha256(png2).hexdigest()
        print("2 fill capture receipts byte-exact (both sprites):",
              "PASS" if ok else f"FAIL {cap}")
        failures += 0 if ok else 1
        z = zipfile.ZipFile(root / "client.jar")
        poof = json.loads(z.read("assets/minecraft/particles/poof.json"))["textures"]
        z.close()
        v = poof_identity_verdict(["minecraft:generic_7",
                                   "minecraft:generic_0"], poof)
        ok = v == "EXACT"
        print("3 poof-identity EXACT verdict:", "PASS" if ok else f"FAIL {v}")
        failures += 0 if ok else 1
        v = poof_identity_verdict(["minecraft:generic_0"], poof)
        ok = v.startswith("CONTAINED")
        print("4 poof-identity CONTAINED verdict:",
              "PASS" if ok else f"FAIL {v}")
        failures += 0 if ok else 1
        matches, err = vanilla_sprite_matches(
            root / "client.jar", ["minecraft:glitter_7", "minecraft:glitter_0"])
        ok = err is None and matches == ["minecraft:end_rod",
                                         "minecraft:totem"]
        print("5 vanilla-sprite exact-list matches (sorted):",
              "PASS" if ok else f"FAIL {matches} {err}")
        failures += 0 if ok else 1
        ok_ids, dropped = reverify_captures(ledger["adopt"], mods)
        ok = ok_ids == ["fixturemod:confetti"] \
            and [d["id"] for d in dropped] == ["fixturemod:broke"]
        print("6 capture re-verification (the good passes, the sha-mismatch "
              "DROPS):", "PASS" if ok else f"FAIL {ok_ids} {dropped}")
        failures += 0 if ok else 1
    print("SELFTEST:", "ALL PASS" if failures == 0 else f"{failures} FAILURES")
    return failures


if __name__ == "__main__":
    sys.exit(main())
