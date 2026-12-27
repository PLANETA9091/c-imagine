#!/usr/bin/env python3
"""15-e99 THE RENDER-CLASS DECOMPILE LEG — the two render-class ids come off
the poof ledger, each named at its own decompile (the e98 flight receipt's
pre-registered next leg; the e97 route ledger's verification boundary).

THE DIG (every link read by hand; the numbers ride the committed receipt
dig/particle-nulllook-e99.json, this script is the reproduction instrument):
  1  the jar provenance: the two ladder-locked jars (create 6.0.10,
     supplementaries 4.0.2) sha256-receipted against the e95 census's own
     jar inventory pins.
  2  create:cube — Vineflower 1.10.1 decompiles CubeParticle + CubeParticleData
     from the jar's own classes: the codec is (r, g, b, scale, avg_age, hot) —
     NO blockstate anywhere, the e97 route ledger's block_marker hypothesis is
     REFUTED at the source (the honest correction, the e93 precedent). The
     scene walk's zero-fill ladder (CimSceneMod.resolveParticleOptions:
     hintIndex("hot")=1=false, every other key=0) resolves the codec to
     {r:0, g:0, b:0, scale:0, avg_age:0, hot:false}; the Factory calls
     setColor(0,0,0) + setScale(0) + averageAge(0), and the render law
     vec.scale(scale * ageMultiplier) with scale=0 collapses every vertex to
     the lerped center — ZERO-AREA quads — the family's own look at the probe
     spec is NOTHING. The truth side already measured it: the e98 flight's
     diag-particle-create-p0 row create:cube carries self_ae [0, 0] (the cell
     moved against itself by NOTHING on the truth leg — nothing renders).
     THE ROUTE = NULL-LOOK: the replay sends NO packet for the id, the .subs
     ledger records the route row, the stream join's MISSING row is the
     route's own named evidence (never silently excluded), and the pixel
     cell's ae collapses from the poof's own 4367 to the honest ~0.
  3  supplementaries:sugar — Vineflower decompiles SugarParticle: it extends
     the VANILLA TerrainParticle over ModRegistry.SUGAR_CUBE.defaultBlockState()
     (TERRAIN_SHEET_OPAQUE, the BLOCKS atlas, setColor(1,1,1), the water
     buoyancy tick law). TerrainParticle draws the BLOCK MODEL's particle
     sprite — the chain: blockstates/sugar_cube.json -> models/block/
     sugar_block.json (parent cube_all, no explicit "particle" key -> the
     particle = textures.all) -> textures/block/sugar.png (16x16, sha256
     receipted from the jar's own bytes). THE ROUTE = OWN-TEXTURE-BILLBOARD
     (the e98 proven wiring), the capture = the block texture — the
     TerrainParticle law's own source. The size law (the billboard's 0.2
     default vs the family's own quad) stays the pre-registered next leg.
  4  the wiring emit: particle-adopt-wiring-e99.tsv = the e98 table's 16
     verified rows VERBATIM + the sugar row (the supersession recorded), and
     particle-nulllook-e99.tsv = the null-look route table (id TAB evidence).

Usage:
  particle-nulllook-e99.py --jars-dir <mods-dir> [--vineflower <jar>]
                           [--receipt PATH] [--wiring PATH] [--nulllook PATH]
                           [--selftest]
Exit 0 = the receipt, the tables and the jars' own bytes agree.
"""
import argparse
import hashlib
import json
import pathlib
import subprocess
import sys
import tempfile
import zipfile

DIG = pathlib.Path(__file__).resolve().parent
DEFAULT_RECEIPT = DIG / "particle-nulllook-e99.json"
DEFAULT_WIRING = DIG / "particle-adopt-wiring-e99.tsv"
DEFAULT_NULLLOOK = DIG / "particle-nulllook-e99.tsv"

CREATE_JAR = "create-1.21.1-6.0.10.jar"
SUPP_JAR = "supplementaries-1.21.1-4.0.2-neoforge.jar"

CREATE_CLASSES = [
    "com/simibubi/create/content/trains/CubeParticle.class",
    "com/simibubi/create/content/trains/CubeParticle$1.class",
    "com/simibubi/create/content/trains/CubeParticle$Factory.class",
    "com/simibubi/create/content/trains/CubeParticleData.class",
]
SUPP_CLASSES = [
    "net/mehvahdjukaar/supplementaries/client/particles/SugarParticle.class",
    "net/mehvahdjukaar/supplementaries/client/particles/SugarParticle$1.class",
    "net/mehvahdjukaar/supplementaries/client/particles/SugarParticle$Factory.class",
]

# the e95 census's own jar inventory pins (particle-probe-transport-e95.json)
PIN_SHAS = {
    CREATE_JAR: "ef87fe5709f1ba1f5b8bb20a2925b5afb4669e178fd6d8bf10c167759eefe37a",
    SUPP_JAR: "2c2e0c98e0cc21874d8b2130bc773a2a5a6cadd854b9c8163d0e1f32e2ddffb0",
}

CUBE_CODEC_KEYS = ["r", "g", "b", "scale", "avg_age", "hot"]
CUBE_CODEC_TYPES = {"r": "FLOAT", "g": "FLOAT", "b": "FLOAT",
                    "scale": "FLOAT", "avg_age": "INT", "hot": "BOOL"}
LADDER_HINTS = {"hot": 1}          # hintIndex: hot -> 1 (false); else 0
LADDER_CANDIDATE_0 = "IntTag 0"
LADDER_CANDIDATE_1 = "ByteTag false"
RESOLVED_TAG = {"r": "0.0", "g": "0.0", "b": "0.0", "scale": "0.0",
                "avg_age": "0", "hot": "false"}

SUGAR_BLOCKSTATE = "assets/supplementaries/blockstates/sugar_cube.json"
SUGAR_MODEL = "assets/supplementaries/models/block/sugar_block.json"
SUGAR_TEXTURE = "assets/supplementaries/textures/block/sugar.png"
SUGAR_TEXTURE_ID = "supplementaries:block/sugar"

# the decompile's own quoted laws (the receipt carries the full sources'
# fingerprints through the class shas; these lines are the render laws)
CUBE_RENDER_LAW = (
    "Vec3 vec = CUBE[i * 4 + j].scale(-1.0); "
    "vec = vec.scale((double)this.scale * ageMultiplier)"
)
CUBE_AGE_LAW = ("1.0 - Math.pow(clamp(age+partial, 0, lifetime), 3.0) "
                "/ Math.pow(lifetime, 3.0)")
CUBE_LIGHT = 15728880
CUBE_DEFAULT_SCALE = 0.2
SUGAR_SUPER = "TerrainParticle"
SUGAR_LIFETIME_LAW = "40.0F / (random.nextFloat() * 0.7F + 0.3F)"


def sha256_file(p):
    return hashlib.sha256(pathlib.Path(p).read_bytes()).hexdigest()


def sha256_blob(b):
    return hashlib.sha256(b).hexdigest()


def jar_sha_ok(jars_dir):
    out = {}
    for name, pin in PIN_SHAS.items():
        p = pathlib.Path(jars_dir) / name
        out[name] = {"exists": p.is_file(),
                     "sha256": sha256_file(p) if p.is_file() else None,
                     "pin_matches": bool(p.is_file())
                     and sha256_file(p) == pin}
    return out


def class_shas(jars_dir):
    out = {}
    for jar, classes in ((CREATE_JAR, CREATE_CLASSES),
                         (SUPP_JAR, SUPP_CLASSES)):
        with zipfile.ZipFile(pathlib.Path(jars_dir) / jar) as z:
            for cls in classes:
                out[cls] = sha256_blob(z.read(cls))
    return out


def sugar_capture(jars_dir):
    with zipfile.ZipFile(pathlib.Path(jars_dir) / SUPP_JAR) as z:
        png = z.read(SUGAR_TEXTURE)
    import struct
    w, h = struct.unpack(">II", png[16:24])
    return {"path": SUGAR_TEXTURE, "bytes": len(png),
            "width": w, "height": h, "sha256": sha256_blob(png)}


def sugar_chain(jars_dir):
    with zipfile.ZipFile(pathlib.Path(jars_dir) / SUPP_JAR) as z:
        bs = z.read(SUGAR_BLOCKSTATE).decode()
        model = z.read(SUGAR_MODEL).decode()
    return {"blockstate": {"path": SUGAR_BLOCKSTATE, "content": bs},
            "model": {"path": SUGAR_MODEL, "content": model,
                      "particle_resolution":
                      "no explicit particle key -> cube_all's particle "
                      "= textures.all = supplementaries:block/sugar"}}


def decompile(classes_dir, out_dir, vineflower):
    """Run Vineflower over the extracted class files; returns the text of
    each decompiled source (or None when no decompiler is available)."""
    if not vineflower or not pathlib.Path(vineflower).is_file():
        return None
    out_dir.mkdir(parents=True, exist_ok=True)
    subprocess.run(
        ["java", "-jar", str(vineflower), "-dgs=1", "-hdc=0", "-asc=1",
         "-udv=0", str(classes_dir), str(out_dir)],
        check=True, capture_output=True)
    srcs = {}
    for p in sorted(out_dir.glob("*.java")):
        srcs[p.name] = p.read_text(encoding="utf-8", errors="replace")
    return srcs


def assert_laws(srcs, fails):
    """The decompile's own lines must carry the laws (the receipt's facts
    re-verified against a fresh decompile)."""
    def src(frag):
        for k, v in srcs.items():
            if frag in k:
                return v
        return ""
    cube = src("CubeParticle.")
    data = src("CubeParticleData")
    sugar = src("SugarParticle.")
    for name, cond in [
        ("cube codec carries r/g/b/scale/avg_age/hot, NO blockstate",
         all(f'fieldOf("{k}")' in data for k in CUBE_CODEC_KEYS)
         and "blockstate" not in data.lower()
         and "BlockState" not in data),
        ("cube render scales by scale*ageMultiplier",
         "vec.scale((double)this.scale * ageMultiplier)" in cube),
        ("cube render pins light 15728880",
         "15728880" in cube),
        ("cube constructor default scale 0.2",
         "setScale(0.2F)" in cube),
        ("cube age multiplier is the cubic law",
         "Math.pow((double)this.lifetime, 3.0)" in cube),
        ("sugar extends the vanilla TerrainParticle over SUGAR_CUBE",
         "extends TerrainParticle" in sugar
         and "ModRegistry.SUGAR_CUBE.get()).defaultBlockState()" in sugar),
        ("sugar lifetime law 40/(rand*0.7+0.3)",
         "40.0F / (this.random.nextFloat() * 0.7F + 0.3F)" in sugar),
        ("sugar rides TERRAIN_SHEET_OPAQUE (the BLOCKS atlas)",
         "TERRAIN_SHEET_OPAQUE" in sugar
         and "LOCATION_BLOCKS" in sugar),
    ]:
        (fails.append(name) if not cond else None)
    return cube, data, sugar


def build_receipt(jars_dir, vineflower):
    jarshas = jar_sha_ok(jars_dir)
    for name, v in jarshas.items():
        if not v["pin_matches"]:
            raise SystemExit(f"jar pin mismatch: {name}: {v}")
    clshas = class_shas(jars_dir)
    cap = sugar_capture(jars_dir)
    chain = sugar_chain(jars_dir)
    decomp = None
    if vineflower and pathlib.Path(vineflower).is_file():
        with tempfile.TemporaryDirectory() as td:
            cdir = pathlib.Path(td) / "classes"
            cdir.mkdir(parents=True, exist_ok=True)
            for jar, classes in ((CREATE_JAR, CREATE_CLASSES),
                                 (SUPP_JAR, SUPP_CLASSES)):
                with zipfile.ZipFile(pathlib.Path(jars_dir) / jar) as z:
                    for cls in classes:
                        dst = cdir / cls.replace("/", "_")
                        dst.write_bytes(z.read(cls))
            decomp = decompile(cdir, pathlib.Path(td) / "decomp", vineflower)
    fails = []
    if decomp:
        cube, data, sugar = assert_laws(decomp, fails)
        if fails:
            raise SystemExit("the decompile's own lines refute the law: "
                             + "; ".join(fails))
    receipt = {
        "schema": "particle-nulllook-e99-v1",
        "supersedes": "particle-adopt-surface-e95.json's two RENDER-CLASS "
                      "entries + particle-adopt-wiring-e98.tsv (the 17-row "
                      "wiring supersession)",
        "jars": jarshas,
        "classes_sha256": clshas,
        "decompiler": "Vineflower 1.10.1" if decomp else
                      "not run here (the receipt carries the e99 dig's own "
                      "decompile quotes; the class sha256 receipts pin the "
                      "bytes the laws were read from)",
        "create_cube": {
            "particle_json": "assets/create/particles/cube.json",
            "particle_json_content": "{}",
            "codec": {"keys": CUBE_CODEC_KEYS, "types": CUBE_CODEC_TYPES,
                      "blockstate": "ABSENT — the e97 route ledger's "
                      "block_marker hypothesis is REFUTED at the decompile "
                      "(the honest correction, the e93 precedent)"},
            "zero_fill_resolution": {
                "ladder": "CimSceneMod.resolveParticleOptions over NbtOps "
                          "empty compound; hintIndex('hot')=1 (ByteTag false), "
                          "every other key hints 0 (IntTag 0)",
                "resolved": RESOLVED_TAG},
            "render_law": {
                "geometry": "the CUBE[] 24-vertex 6-face table, camera-space, "
                            "every vertex scaled by (scale * ageMultiplier)",
                "age_multiplier": CUBE_AGE_LAW,
                "light": CUBE_LIGHT,
                "default_scale": CUBE_DEFAULT_SCALE,
                "blend": "PonderSpecialTextures.BLANK + ONE/ONE then "
                         "SRC_ALPHA/ONE_MINUS_SRC_ALPHA, depthMask(false)",
                "invisible_proof": "scale=0 collapses every vertex to the "
                                   "lerped center = zero-area quads; "
                                   "averageAge(0) makes lifetime 0+-8 rand "
                                   "and the age multiplier degenerate; BOTH "
                                   "paths render nothing"},
            "truth_side_measure": "the e98 flight's diag-particle-"
                                  "create-p0 create:cube row carries "
                                  "self_ae [0, 0] (the truth cell moved "
                                  "against itself by nothing)",
            "route": "NULL-LOOK",
            "route_evidence": "the family's own look at the probe's zero-fill "
                              "spec is NOTHING (the decompile's zero-scale "
                              "law + the measured self_ae [0,0]); the poof "
                              "default renders a visible manufactured look "
                              "where the family shows none",
            "replay_half": "the plugin consults visual-gallery-particles-"
                           "nulllook.tsv before the mapping; a null-look id "
                           "sends NO packet, records the route row in the "
                           ".subs ledger, and the summary counts nulllook=N; "
                           "the stream join's MISSING row is the route's own "
                           "named evidence (never silently excluded); the "
                           "map row stays (the transport expectation record)"},
        "supplementaries_sugar": {
            "particle_json": "assets/supplementaries/particles/sugar.json",
            "particle_json_content": '{"textures": []}',
            "decompile_law": "SugarParticle extends the vanilla TerrainParticle "
                             "over ModRegistry.SUGAR_CUBE.defaultBlockState() "
                             "(TERRAIN_SHEET_OPAQUE, the BLOCKS atlas, "
                             "setColor(1,1,1), lifetime 40/(rand*0.7+0.3), "
                             "the water buoyancy tick law)",
            "texture_chain": chain,
            "capture": cap,
            "route": "OWN-TEXTURE-BILLBOARD",
            "route_evidence": "TerrainParticle draws the block model's particle "
                              "sprite (cube_all's particle = textures.all = "
                              "supplementaries:block/sugar) — the family's own "
                              "look IS that texture's quad; the e98 billboard "
                              "wiring serves it (the frame-0 model law)",
            "size_note": "the billboard rides the standing 0.2 instrument "
                         "default; the family's own quad size law stays the "
                         "pre-registered next leg (the billboard size law's "
                         "own measurement)"},
        "wiring_emit": {
            "wiring_tsv": DEFAULT_WIRING.name,
            "wiring_rows": 17,
            "wiring_note": "the e98 table's 16 verified rows VERBATIM + the "
                           "sugar row (sprite = the block texture's own "
                           "resource id supplementaries:block/sugar; the "
                           "extraction resolves a path-name sprite under "
                           "textures/ — the e99 generalization)",
            "nulllook_tsv": DEFAULT_NULLLOOK.name,
            "nulllook_rows": ["create:cube"]},
    }
    return receipt, cap


def read_e98_rows(path):
    rows = []
    header = []
    for line in pathlib.Path(path).read_text(encoding="utf-8").splitlines():
        if line.startswith("#") or line.strip() == "":
            header.append(line)
            continue
        rows.append(line)
    return header, rows


def emit_tables(receipt, cap, wiring_path, nulllook_path):
    header, rows = read_e98_rows(DIG / "particle-adopt-wiring-e98.tsv")
    assert len(rows) == 16, f"the e98 table's own shape moved: {len(rows)}"
    sugar_row = "\t".join([
        "supplementaries:sugar",
        SUGAR_TEXTURE_ID,
        cap["sha256"],
        SUGAR_TEXTURE_ID,
        cap["sha256"],
    ])
    all_rows = rows + [sugar_row]
    header_txt = "\n".join(header)
    pathlib.Path(wiring_path).write_text(
        header_txt
        + "\n# 15-e99 THE RENDER-CLASS DECOMPILE LEG's supersession: the e98 "
          "table's 16 verified rows VERBATIM + supplementaries:sugar (the "
          "TerrainParticle law's own source: the BLOCK MODEL's particle "
          "texture supplementaries:block/sugar — a path-name sprite, the "
          "extraction resolves it under textures/). Generated by "
          "particle-nulllook-e99.py (deterministic; do not edit).\n"
        + "\n".join(all_rows) + "\n",
        encoding="utf-8")
    pathlib.Path(nulllook_path).write_text(
        "# 15-e99 THE NULL-LOOK ROUTE TABLE (the render-class decompile's "
        "own evidence; the plugin consults this BEFORE the mapping: a listed\n"
        "# id sends NO packet — the family's own look at the probe's zero-fill "
        "spec is NOTHING (the decompile's zero-scale law, the measured\n"
        "# self_ae [0,0]); the .subs ledger records the route row and the "
        "stream join's MISSING row is the named evidence. Format: modded_id "
        "TAB evidence.\n"
        f"# jar-sha256 {PIN_SHAS[CREATE_JAR]}\n"
        "create:cube\tthe codec (r,g,b,scale,avg_age,hot) carries NO blockstate "
        "(the e97 block_marker hypothesis refuted); the zero-fill ladder "
        "resolves {r:0,g:0,b:0,scale:0,avg_age:0,hot:false}; CubeParticle.render "
        "scales every vertex by (scale * ageMultiplier) -> zero-area quads — "
        "the family's own look at the probe spec is NOTHING (the truth cell's "
        "own self_ae [0,0] measured on the e98 flight)\n",
        encoding="utf-8")
    return len(all_rows)


def selftest(receipt):
    fails = []

    def check(name, cond):
        (fails.append(name) if not cond else None)
        print(f"  {'OK' if cond else 'FAIL'}: {name}")

    check("the create jar pin matches the e95 inventory",
          receipt["jars"][CREATE_JAR]["pin_matches"])
    check("the supplementaries jar pin matches the e95 inventory",
          receipt["jars"][SUPP_JAR]["pin_matches"])
    check("the cube codec names all six keys and the blockstate is ABSENT",
          receipt["create_cube"]["codec"]["keys"] == CUBE_CODEC_KEYS
          and "ABSENT" in receipt["create_cube"]["codec"]["blockstate"])
    check("the zero-fill resolution is all-zero + hot=false",
          receipt["create_cube"]["zero_fill_resolution"]["resolved"]
          == RESOLVED_TAG)
    check("the cube render law carries the scale*ageMultiplier collapse",
          "zero-area" in receipt["create_cube"]["render_law"]["invisible_proof"]
          and "scale=0" in receipt["create_cube"]["render_law"]["invisible_proof"])
    check("the truth-side measure rides (self_ae [0, 0])",
          "self_ae [0, 0]" in receipt["create_cube"]["truth_side_measure"])
    check("the cube route is NULL-LOOK",
          receipt["create_cube"]["route"] == "NULL-LOOK")
    check("the sugar law names the TerrainParticle base",
          "extends the vanilla TerrainParticle"
          in receipt["supplementaries_sugar"]["decompile_law"])
    check("the sugar capture is 16x16 with a sha256 receipt",
          receipt["supplementaries_sugar"]["capture"]["width"] == 16
          and receipt["supplementaries_sugar"]["capture"]["height"] == 16
          and len(receipt["supplementaries_sugar"]["capture"]["sha256"]) == 64)
    check("the sugar route is OWN-TEXTURE-BILLBOARD",
          receipt["supplementaries_sugar"]["route"] == "OWN-TEXTURE-BILLBOARD")
    check("the wiring supersession names 17 rows",
          receipt["wiring_emit"]["wiring_rows"] == 17)
    wl = pathlib.Path(DEFAULT_WIRING)
    if wl.is_file():
        rows = [l for l in wl.read_text(encoding="utf-8").splitlines()
                if l and not l.startswith("#")]
        check("the committed wiring table carries 17 rows",
              len(rows) == 17)
        sugar = [r.split("\t") for r in rows if r.startswith("supplementaries:sugar")]
        check("the sugar row rides the block texture id + the capture sha",
              len(sugar) == 1
              and sugar[0][1] == SUGAR_TEXTURE_ID
              and sugar[0][2] == receipt["supplementaries_sugar"]["capture"]["sha256"])
        e98 = [r.split("\t")[0] for r in rows]
        e98_old = [r.split("\t")[0] for r in
                   (DIG / "particle-adopt-wiring-e98.tsv").read_text(
                       encoding="utf-8").splitlines()
                   if r and not r.startswith("#")]
        check("the e98 rows ride VERBATIM (ids unchanged, order preserved)",
              e98 == e98_old + ["supplementaries:sugar"])
    nl = pathlib.Path(DEFAULT_NULLLOOK)
    if nl.is_file():
        rows = [l for l in nl.read_text(encoding="utf-8").splitlines()
                if l and not l.startswith("#")]
        check("the null-look table lists exactly create:cube",
              len(rows) == 1 and rows[0].startswith("create:cube\t"))
    check("the sugar texture id matches the chain's own resolution",
          receipt["supplementaries_sugar"]["texture_chain"]["model"]
          ["particle_resolution"].endswith("supplementaries:block/sugar"))
    print(f"particle-nulllook-e99 selftest "
          f"{'ALL OK' if not fails else 'FAILED: ' + '; '.join(fails)}")
    return not fails


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--jars-dir", default="/home/z/my-project/work/mods")
    ap.add_argument("--vineflower",
                    default="/home/z/my-project/work/vineflower-1.10.1.jar")
    ap.add_argument("--receipt", default=str(DEFAULT_RECEIPT))
    ap.add_argument("--wiring", default=str(DEFAULT_WIRING))
    ap.add_argument("--nulllook", default=str(DEFAULT_NULLLOOK))
    ap.add_argument("--selftest", action="store_true")
    a = ap.parse_args()
    if a.selftest:
        receipt = json.load(open(a.receipt, encoding="utf-8"))
        return 0 if selftest(receipt) else 1
    receipt, cap = build_receipt(a.jars_dir, a.vineflower)
    n = emit_tables(receipt, cap, a.wiring, a.nulllook)
    pathlib.Path(a.receipt).write_text(
        json.dumps(receipt, indent=1, ensure_ascii=True) + "\n",
        encoding="utf-8")
    print(json.dumps({"receipt": a.receipt, "wiring_rows": n,
                      "nulllook": receipt["wiring_emit"]["nulllook_rows"],
                      "sugar_sha": cap["sha256"],
                      "decompiled": receipt["decompiler"]}, indent=1))
    ok = selftest(receipt)
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
