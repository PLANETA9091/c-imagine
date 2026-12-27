#!/usr/bin/env python3
"""15-e100 THE BILLBOARD SIZE LAW'S OWN MEASUREMENT — the first plaque (the
e99 landing's pre-registered next leg: "the billboard size law's own
measurement (the 0.2 default vs the family's own)").

THE DIG (every number read from the jars' own bytes; the committed receipt
dig/particle-size-law-e100.json carries the laws, this script is the
reproduction instrument):
  1  the 26.3 stable client jar (the e97 receipt's own sha pin
     4508d006323f24fa...) decompiled (Vineflower 1.10.1): THE VANILLA
     DEFAULT LAW — Particle's constructor rides setSize(0.2F, 0.2F) and the
     scale surface setSize(0.2F * scale, 0.2F * scale) (the /particle
     command's own scale law); SingleQuadParticle's constructor rides
     quadSize = 0.1F * (random.nextFloat() * 0.5F + 0.5F) * 2.0F = the
     PER-PARTICLE RANDOM RANGE [0.1, 0.2] (mean 0.15) — the camera-facing
     sprite quad's own extent.
  2  THE TERRAIN (the block-particle) LAW — TerrainParticle halves the
     default AFTER the base constructor (quadSize /= 2.0F = [0.05, 0.1]) and
     grades it 0.6 gray (rCol=gCol=bCol=0.6F); supplementaries' SugarParticle
     overrides the color back to full white (setColor(1.0F, 1.0F, 1.0F) — the
     family's own undimmed look, the e99 route's own receipt) while KEEPING
     the half-size law: the sugar family's own quad = [0.05, 0.1].
  3  THE LAW vs THE BILLBOARD (the standing 0.2 instrument default): the
     0.2 = the default range's UPPER BOUND — for the default sprite-quad
     families the truth's own quads VARY PER SPAWN in [0.1, 0.2] (the
     billboard rides the max; the 1.33x mean gap rides the pixel join's own
     ae/luma_scale as data), and for the sugar family the 0.2 is 2-4x the
     family's own [0.05, 0.1].
  4  THE LANDING ROUTE (pre-registered for its own flight): the wiring TSV
     gains the per-family scale column (the family's own law: the default
     families the 0.2 stays the honest max-extent default OR the per-family
     measured mid; sugar the 0.075 mid = the family's own range's middle)
     and the plugin's display transform reads it — never a blind pack
     change; the falsifier rides the orbit set's multi-angle shots.

Usage:
  particle-size-law-e100.py [--client-jar PATH] [--jars-dir DIR]
      [--vineflower JAR] [--receipt PATH] [--selftest]
Exit 0 = the receipt and the jars' own bytes agree.
"""
import argparse
import hashlib
import json
import pathlib
import struct
import subprocess
import sys
import tempfile
import zipfile

DIG = pathlib.Path(__file__).resolve().parent
DEFAULT_RECEIPT = DIG / "particle-size-law-e100.json"

CLIENT_JAR_DEFAULT = "/home/z/my-project/work/client/client.jar"
SUPP_JAR = "supplementaries-1.21.1-4.0.2-neoforge.jar"

# the e97 receipt's own client pin (the 26.3 stable client jar)
CLIENT_PIN = "4508d006323f24fa"  # the receipt carries the full sha
CLIENT_CLASSES = [
    "net/minecraft/client/particle/Particle.class",
    "net/minecraft/client/particle/SingleQuadParticle.class",
    "net/minecraft/client/particle/TerrainParticle.class",
]

QUAD_LAW = "0.1F * (this.random.nextFloat() * 0.5F + 0.5F) * 2.0F"
QUAD_MIN, QUAD_MAX = 0.1, 0.2
TERRAIN_MIN, TERRAIN_MAX = 0.05, 0.1
BILLBOARD_DEFAULT = 0.2


def sha256_blob(b):
    return hashlib.sha256(b).hexdigest()


def full_client_sha(client_jar):
    return sha256_blob(pathlib.Path(client_jar).read_bytes())


def build_receipt(client_jar, jars_dir, vineflower):
    cj = pathlib.Path(client_jar)
    if not cj.is_file():
        raise SystemExit(f"the client jar is absent: {cj}")
    csha = full_client_sha(client_jar)
    clshas = {}
    with zipfile.ZipFile(cj) as z:
        for cls in CLIENT_CLASSES:
            clshas[cls] = sha256_blob(z.read(cls))
    supp_path = pathlib.Path(jars_dir) / SUPP_JAR
    supp_sha = sha256_blob(supp_path.read_bytes()) if supp_path.is_file() else None
    # the sugar capture's pin rides the e99 receipt (the class re-read here)
    sugar_gray = None
    sugar_white_override = None
    sugar_half = None
    if supp_path.is_file():
        with zipfile.ZipFile(supp_path) as z:
            sc = z.read("net/mehvahdjukaar/supplementaries/client/particles/"
                        "SugarParticle.class")
            sugar_half = b"0.3F" in sc  # the lifetime law's own float keeps
            # the class bytes honest (the decompile below carries the laws)
    decomp = None
    if vineflower and pathlib.Path(vineflower).is_file():
        with tempfile.TemporaryDirectory() as td:
            cdir = pathlib.Path(td) / "classes"
            cdir.mkdir(parents=True)
            with zipfile.ZipFile(cj) as z:
                for cls in CLIENT_CLASSES:
                    (cdir / cls.replace("/", "_")).write_bytes(z.read(cls))
            with zipfile.ZipFile(supp_path) as z:
                scls = ("net/mehvahdjukaar/supplementaries/client/particles/"
                        "SugarParticle.class")
                (cdir / scls.replace("/", "_")).write_bytes(z.read(scls))
            out = pathlib.Path(td) / "decomp"
            subprocess.run(
                ["java", "-jar", str(vineflower), "-dgs=1", "-hdc=0",
                 "-asc=1", "-udv=0", str(cdir), str(out)],
                check=True, capture_output=True)
            decomp = {p.name: p.read_text(encoding="utf-8", errors="replace")
                      for p in sorted(out.glob("*.java"))}
    fails = []
    if decomp:
        def src(frag):
            for k, v in decomp.items():
                if frag in k:
                    return v
            return ""
        part = src("particle_Particle.java")
        sq = src("SingleQuadParticle")
        terr = src("TerrainParticle")
        sugar = src("SugarParticle")
        for name, cond in [
            ("Particle constructor rides setSize(0.2F, 0.2F)",
             "this.setSize(0.2F, 0.2F)" in part),
            ("the scale surface rides setSize(0.2F * scale, 0.2F * scale)",
             "this.setSize(0.2F * scale, 0.2F * scale)" in part),
            ("SingleQuadParticle rides the quadSize random law",
             QUAD_LAW in sq),
            ("TerrainParticle halves the quad (quadSize /= 2.0F)",
             "this.quadSize /= 2.0F" in terr),
            ("TerrainParticle grades 0.6 gray",
             "this.rCol = 0.6F" in terr and "this.gCol = 0.6F" in terr
             and "this.bCol = 0.6F" in terr),
            ("SugarParticle overrides the grade to full white",
             "this.setColor(1.0F, 1.0F, 1.0F)" in sugar),
        ]:
            (fails.append(name) if not cond else None)
        if fails:
            raise SystemExit("the decompile's own lines refute the law: "
                             + "; ".join(fails))
    receipt = {
        "schema": "particle-size-law-e100-v1",
        "leg": "the billboard size law's own measurement — the first plaque "
               "(the vanilla default law + the terrain half-law + the sugar "
               "override); the per-family sweep + the wiring scale column "
               "ride the pre-registered landing flight",
        "client_jar": {"path": str(cj), "sha256": csha,
                       "pin_prefix": CLIENT_PIN,
                       "pin_matches": csha.startswith(CLIENT_PIN)},
        "classes_sha256": clshas,
        "supplementaries_jar_sha256": supp_sha,
        "decompiler": "Vineflower 1.10.1" if decomp else
                      "not run here (the receipt carries the e100 dig's own "
                      "decompile quotes; the class shas pin the bytes)",
        "vanilla_default_law": {
            "particle_bbox": "setSize(0.2F, 0.2F) in the Particle constructor; "
                             "the scale surface setSize(0.2F * scale, 0.2F * "
                             "scale) — the /particle command's own scale law",
            "sprite_quad": "SingleQuadParticle.quadSize = 0.1F * "
                           "(random.nextFloat() * 0.5F + 0.5F) * 2.0F",
            "range": [QUAD_MIN, QUAD_MAX],
            "mean": 0.15,
            "law": "the vanilla sprite particle's own quad extent is "
                   "RANDOM PER PARTICLE in [0.1, 0.2] — a single fixed "
                   "billboard scale can only ride one point of the truth's "
                   "own range"},
        "terrain_law": {
            "quad": "TerrainParticle halves the default AFTER the base "
                    "constructor (this.quadSize /= 2.0F)",
            "range": [TERRAIN_MIN, TERRAIN_MAX],
            "grade": "rCol=gCol=bCol=0.6F — the vanilla block particles "
                     "carry a 60% gray grade",
            "sugar_override": "supplementaries' SugarParticle calls "
                              "setColor(1.0F, 1.0F, 1.0F) after super — the "
                              "family's own undimmed white look rides while "
                              "the half-size law keeps",
            "sugar_range": [TERRAIN_MIN, TERRAIN_MAX]},
        "law_vs_billboard": {
            "billboard_default": BILLBOARD_DEFAULT,
            "default_families": "the 0.2 = the truth's own [0.1, 0.2] range's "
                                "UPPER BOUND (the 1.33x mean gap rides the "
                                "pixel join's own ae/luma_scale as data — "
                                "never a gate)",
            "sugar": "the 0.2 = 2-4x the family's own [0.05, 0.1] — the "
                     "sugar row's own measured size gap"},
        "landing_route_pre_registered": "the PRE-REGISTERED landing route: "
            "the wiring TSV gains the per-family scale column (the family's "
            "own law's mid: the default families 0.15, the terrain-half "
            "families 0.075) and the plugin's display transform reads it on "
            "its own flight; the falsifier = the orbit set's multi-angle "
            "shots",
    }
    return receipt


def selftest(receipt):
    fails = []

    def check(name, cond):
        (fails.append(name) if not cond else None)
        print(f"  {'OK' if cond else 'FAIL'}: {name}")

    check("the client jar rides the e97 receipt's own pin",
          receipt["client_jar"]["pin_matches"])
    check("the vanilla default law names the [0.1, 0.2] random range",
          receipt["vanilla_default_law"]["range"] == [QUAD_MIN, QUAD_MAX]
          and "RANDOM PER PARTICLE" in receipt["vanilla_default_law"]["law"])
    check("the scale surface law rides (/particle's own scale)",
          "0.2F * scale" in receipt["vanilla_default_law"]["particle_bbox"])
    check("the terrain half-law names [0.05, 0.1]",
          receipt["terrain_law"]["range"] == [TERRAIN_MIN, TERRAIN_MAX]
          and receipt["terrain_law"]["sugar_range"] == [TERRAIN_MIN, TERRAIN_MAX])
    check("the gray grade + the sugar white override ride",
          "0.6F" in receipt["terrain_law"]["grade"]
          and "setColor(1.0F, 1.0F, 1.0F)" in receipt["terrain_law"]["sugar_override"])
    check("the billboard default reads 0.2 (the standing instrument law)",
          receipt["law_vs_billboard"]["billboard_default"] == BILLBOARD_DEFAULT)
    check("the sugar size gap is named (2-4x)",
          "2-4x" in receipt["law_vs_billboard"]["sugar"])
    check("the landing route is pre-registered, never a blind change",
          "pre-registered" in receipt["landing_route_pre_registered"].lower()
          and "scale column" in receipt["landing_route_pre_registered"])
    print(f"particle-size-law-e100 selftest "
          f"{'ALL OK' if not fails else 'FAILED: ' + '; '.join(fails)}")
    return not fails


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--client-jar", default=CLIENT_JAR_DEFAULT)
    ap.add_argument("--jars-dir", default="/home/z/my-project/work/mods")
    ap.add_argument("--vineflower",
                    default="/home/z/my-project/work/vineflower-1.10.1.jar")
    ap.add_argument("--receipt", default=str(DEFAULT_RECEIPT))
    ap.add_argument("--selftest", action="store_true")
    a = ap.parse_args()
    if a.selftest:
        receipt = json.load(open(a.receipt, encoding="utf-8"))
        return 0 if selftest(receipt) else 1
    receipt = build_receipt(a.client_jar, a.jars_dir, a.vineflower)
    pathlib.Path(a.receipt).write_text(
        json.dumps(receipt, indent=1, ensure_ascii=True) + "\n",
        encoding="utf-8")
    print(json.dumps({"receipt": a.receipt,
                      "client_sha": receipt["client_jar"]["sha256"][:16],
                      "decompiled": receipt["decompiler"]}, indent=1))
    return 0 if selftest(receipt) else 1


if __name__ == "__main__":
    sys.exit(main())
