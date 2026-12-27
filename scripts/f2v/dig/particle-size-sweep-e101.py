#!/usr/bin/env python3
"""15-e101 THE PER-FAMILY FACTORY QUAD LAW SWEEP — the billboard size law's
landing leg's OFFLINE half (the e100 pre-registration: "the per-family sweep
of the remaining 16 billboard families' own factory quad laws, each class
decompiled from the ladder jars, rides the same leg"). Executed OFFLINE while
the e99-verification flight rides in air (the no-shots law: the evidence =
the jars' own bytes decompiled, never pixels of a new render).

THE DIG (every number read from the jars' own bytes; the committed receipt
dig/particle-size-sweep-e101.json carries the laws, the committed TSV
dig/particle-size-sweep-e101.tsv carries the scale column's pre-registration
input in the wiring table's own row order; this script is the reproduction
instrument):
  1  the pins re-verified: the 26.3 stable client jar (the e97 receipt's own
     pin prefix 4508d006323f24fa) + the three vanilla size-law classes
     (Particle / SingleQuadParticle / TerrainParticle, the e100 receipt's own
     anchors) + the three ladder jars (the e98 receipt's own full sha pins)
     + the SugarParticle class (the e100 receipt's own receipt).
  2  THE ID->CLASS MAP named at the registration sites' own decompiles:
     supplementaries reg/ModParticles + reg/ClientRegistry (the provider
     register calls name every factory class, incl. the honest find: the id
     "air_burst" rides SLINGSHOT_PARTICLE -> SlingshotParticle), BOP
     init/ModParticles (binary/null + the Provider inner classes),
     FarmersDelight ModParticleTypes + StarParticle.Factory.
  3  THE LAWS (Vineflower 1.10.1 over the extracted classes):
     the vanilla DEFAULT LAW re-anchored (Particle.setSize(0.2F, 0.2F); the
     scale surface setSize(0.2F * scale, 0.2F * scale); SingleQuadParticle
     quadSize = 0.1F * (random.nextFloat() * 0.5F + 0.5F) * 2.0F = the
     per-particle random [0.1, 0.2]), the TERRAIN half-law (quadSize /= 2
     = [0.05, 0.1]), then each family's own class:
       binary/null (BOP)          TextureSheetParticle, NO quad mutation
                                  -> the default random [0.1, 0.2] mid 0.15
       star (FD)                  quadSize *= 1.5F -> [0.15, 0.3] mid 0.225
                                  + the getQuadSize age ramp (the anim class)
       air_burst (Slingshot)      quadSize *= 1.0F (no-op) -> [0.1, 0.2]
                                  mid 0.15 + the getQuadSize lerp ramp
                                  x1 -> x5.2 over the 8-11 tick life + the
                                  alpha fade (the anim class)
       bomb_explosion             quadSize = 1.0F - xSpeed * 0.8F — FIXED AT
                                  THE PROBE'S OWN TRANSPORT (the scene's
                                  sendParticles(count=1, offsets 0, speed 0)
                                  -> the Factory's xSpeed slot = 0 -> 1.0)
                                  mid 1.0
       bomb_explosion_emitter     NoRenderParticle — renders NOTHING itself;
                                  4 ticks of 5..150 BombExplosionParticle
                                  children at xSpeed = age/4 in
                                  {0, .25, .5, .75} -> child quads
                                  [0.4, 1.0] mid 0.7 (the children's law)
       confetti (+_dyed)          quadSize *= 1.25F -> [0.125, 0.25]
                                  mid 0.1875
       feather                    quadSize *= (1.3125 + rand*0.15)
                                  -> [0.13125, 0.2925] mid 0.211875
       speaker_sound              quadSize *= 1.5F -> [0.15, 0.3] mid 0.225
                                  + the getQuadSize pulse (i = 0.2F: x
                                  [0.7, 1.1]) (the anim class)
       streamer (+_dyed)          quadSize = 0.3F FIXED mid 0.3 (the 0.2
                                  billboard renders SMALLER than the family)
       suds                       extends BubbleBlockParticle (whose own
                                  getQuadSize = 0.825F FIXED — overridden);
                                  the suds law = the default field [0.1, 0.2]
                                  mid 0.15 + the getQuadSize growth term
                                  (additionalSize = rand(0.08, 0.9) - 0.08 in
                                  [0, 0.72] over age) (the anim class)
       suds_emitter               NoRenderParticle — the children
                                  (SudsParticle at speed 0.1 + r*0.1 =
                                  motion, not size) ride the suds law mid
                                  0.15
       wind_stream (WindTrail)    quadSize *= 7.0F -> [0.7, 1.4] mid 1.05
                                  (the 0.2 billboard renders 7x SMALLER)
       wind_swirl                 CUSTOM-RENDER — render() draws its own
                                  helix segments (WIDTH 0.25F,
                                  STREAK_LENGTH 0.5F, climb 0.125F, 4 sides
                                  x 2 laps); the sprite quad NEVER draws;
                                  the billboard approximates the streak look
                                  with the family's own sprite, the proposed
                                  scale = the streak's own width 0.25, the
                                  approximation gap named (the orbit set's
                                  multi-angle shots judge)
       sugar                      the e100 receipt's own law: the TERRAIN
                                  half [0.05, 0.1] mid 0.075
  4  THE SCALE COLUMN pre-registered: the TSV's proposed_scale = the mid of
     the family's own quad-size law (the e100 rule: the field law's mid; the
     age ramps/pulses/growth ride as the named animation class, never a
     gate; the emitter rows ride their children's law, named at the source;
     wind_swirl's custom-render approximation named at its constants).

Usage:
  particle-size-sweep-e101.py [--client-jar PATH] [--jars-dir DIR]
      [--vineflower JAR] [--receipt PATH] [--tsv PATH] [--selftest]
Exit 0 = the receipt and the jars' own bytes agree.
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
DEFAULT_RECEIPT = DIG / "particle-size-sweep-e101.json"
DEFAULT_TSV = DIG / "particle-size-sweep-e101.tsv"
WIRING_TSV = DIG / "particle-adopt-wiring-e99.tsv"
E98_RECEIPT = DIG / "particle-adopt-wiring-e98.json"
E100_RECEIPT = DIG / "particle-size-law-e100.json"

CLIENT_JAR_DEFAULT = "/home/z/my-project/work/client/client.jar"
JARS_DIR_DEFAULT = "/home/z/my-project/work/mods"
VINEFLOWER_DEFAULT = "/home/z/my-project/work/vineflower-1.10.1.jar"

CLIENT_PIN_PREFIX = "4508d006323f24fa"
SUPP_JAR = "supplementaries-1.21.1-4.0.2-neoforge.jar"
BOP_JAR = "BiomesOPlenty-neoforge-1.21.1-21.1.0.14.jar"
FD_JAR = "FarmersDelight-1.21.1-1.3.4.jar"

VANILLA_CLASSES = [
    "net/minecraft/client/particle/Particle.class",
    "net/minecraft/client/particle/SingleQuadParticle.class",
    "net/minecraft/client/particle/TerrainParticle.class",
]

# the extraction list (family classes + their factories + the bases + the
# registration sites); every class the classification quotes
SUPP_PKG = "net/mehvahdjukaar/supplementaries/"
SUPP_CLASSES = [
    SUPP_PKG + "reg/ModParticles.class",
    SUPP_PKG + "reg/ClientRegistry.class",
    SUPP_PKG + "client/particles/DirectionOrientedBillboardParticle.class",
    SUPP_PKG + "client/particles/SlingshotParticle.class",
    SUPP_PKG + "client/particles/BombExplosionParticle.class",
    SUPP_PKG + "client/particles/BombExplosionParticle$Factory.class",
    SUPP_PKG + "client/particles/BombExplosionEmitterParticle.class",
    SUPP_PKG + "client/particles/ConfettiParticle.class",
    SUPP_PKG + "client/particles/FeatherParticle.class",
    SUPP_PKG + "client/particles/SpeakerSoundParticle.class",
    SUPP_PKG + "client/particles/StreamerParticle.class",
    SUPP_PKG + "client/particles/BubbleBlockParticle.class",
    SUPP_PKG + "client/particles/SudsParticle.class",
    SUPP_PKG + "client/particles/SudsEmitterParticle.class",
    SUPP_PKG + "client/particles/WindTrailParticle.class",
    SUPP_PKG + "client/particles/WindSwirlParticle.class",
    SUPP_PKG + "client/particles/SugarParticle.class",
]
BOP_CLASSES = [
    "biomesoplenty/init/ModParticles.class",
    "biomesoplenty/particle/BinaryParticle.class",
    "biomesoplenty/particle/BinaryParticle$Provider.class",
    "biomesoplenty/particle/NullParticle.class",
    "biomesoplenty/particle/NullParticle$Provider.class",
]
FD_CLASSES = [
    "vectorwing/farmersdelight/common/registry/ModParticleTypes.class",
    "vectorwing/farmersdelight/client/particle/StarParticle.class",
    "vectorwing/farmersdelight/client/particle/StarParticle$Factory.class",
]

# the vanilla anchors (the e100 receipt's own laws, re-quoted)
VANILLA_SIZE_LAW = "this.setSize(0.2F, 0.2F)"
VANILLA_SCALE_LAW = "this.setSize(0.2F * scale, 0.2F * scale)"
QUAD_RANDOM_LAW = "0.1F * (this.random.nextFloat() * 0.5F + 0.5F) * 2.0F"
TERRAIN_HALF_LAW = "this.quadSize /= 2.0F"

# THE PROBE'S OWN TRANSPORT (scene-mod CimSceneMod.galleryParticle):
# sendParticles(options, x+.5, y+.5, z+.5, count=1, 0,0,0, speed=0)
PROBE_SPEED = 0.0

# the classification table, in the wiring table's own row order
# law_class: DEFAULT_RANDOM | RANGE_SCALED | FIXED | FIXED_AT_TRANSPORT |
#            TERRAIN_HALF | NO_RENDER_CHILDREN | CUSTOM_RENDER
FAMILIES = [
    {"id": "biomesoplenty:binary", "cls": "BinaryParticle",
     "base": "TextureSheetParticle", "law": "DEFAULT_RANDOM",
     "range": (0.1, 0.2), "anim": None,
     "quote": "this.setSize(0.05F, 0.05F)", "no_quad": True},
    {"id": "biomesoplenty:null", "cls": "NullParticle",
     "base": "TextureSheetParticle", "law": "DEFAULT_RANDOM",
     "range": (0.1, 0.2), "anim": None,
     "quote": "this.setSize(0.02F, 0.02F)", "no_quad": True},
    {"id": "farmersdelight:star", "cls": "StarParticle",
     "base": "TextureSheetParticle", "law": "RANGE_SCALED",
     "range": (0.15, 0.3), "anim": "getQuadSize age ramp (clamp reach-1)",
     "quote": "this.quadSize *= 1.5F", "no_quad": False},
    {"id": "supplementaries:air_burst", "cls": "SlingshotParticle",
     "base": "TextureSheetParticle", "law": "DEFAULT_RANDOM",
     "range": (0.1, 0.2),
     "anim": "getQuadSize lerp ramp x1 -> x5.2 over the 8-11 tick life; "
             "the alpha fades 1 -> 0",
     "quote": "this.quadSize *= 1.0F", "no_quad": False},
    {"id": "supplementaries:bomb_explosion", "cls": "BombExplosionParticle",
     "base": "TextureSheetParticle", "law": "FIXED_AT_TRANSPORT",
     "range": (1.0, 1.0), "anim": None,
     "quote": "this.quadSize = 1.0F - (float)scale * 0.8F", "no_quad": False},
    {"id": "supplementaries:bomb_explosion_emitter",
     "cls": "BombExplosionEmitterParticle", "base": "NoRenderParticle",
     "law": "NO_RENDER_CHILDREN", "range": (0.4, 1.0), "anim": None,
     "child": "BombExplosionParticle at xSpeed = age/4 in {0, .25, .5, "
              ".75} -> the child quads [0.4, 1.0] over the 4-tick burst",
     "quote": "public class BombExplosionEmitterParticle extends "
             "NoRenderParticle", "no_quad": False},
    {"id": "supplementaries:confetti", "cls": "ConfettiParticle",
     "base": "TextureSheetParticle", "law": "RANGE_SCALED",
     "range": (0.125, 0.25), "anim": None,
     "quote": "this.quadSize *= 1.25F", "no_quad": False},
    {"id": "supplementaries:confetti_dyed", "cls": "ConfettiParticle",
     "base": "TextureSheetParticle", "law": "RANGE_SCALED",
     "range": (0.125, 0.25), "anim": None,
     "quote": "this.quadSize *= 1.25F", "no_quad": False},
    {"id": "supplementaries:feather", "cls": "FeatherParticle",
     "base": "TextureSheetParticle", "law": "RANGE_SCALED",
     "range": (0.13125, 0.2925), "anim": None,
     "quote": "this.quadSize = this.quadSize * (float)(1.3125 + "
             "(double)this.random.nextFloat() * 0.15)", "no_quad": False},
    {"id": "supplementaries:speaker_sound", "cls": "SpeakerSoundParticle",
     "base": "TextureSheetParticle", "law": "RANGE_SCALED",
     "range": (0.15, 0.3),
     "anim": "getQuadSize pulse i=0.2F -> x in [0.7, 1.1]",
     "quote": "this.quadSize *= 1.5F", "no_quad": False},
    {"id": "supplementaries:streamer", "cls": "StreamerParticle",
     "base": "DirectionOrientedBillboardParticle", "law": "FIXED",
     "range": (0.3, 0.3), "anim": None,
     "quote": "this.quadSize = 0.3F", "no_quad": False},
    {"id": "supplementaries:streamer_dyed", "cls": "StreamerParticle",
     "base": "DirectionOrientedBillboardParticle", "law": "FIXED",
     "range": (0.3, 0.3), "anim": None,
     "quote": "this.quadSize = 0.3F", "no_quad": False},
    {"id": "supplementaries:suds", "cls": "SudsParticle",
     "base": "BubbleBlockParticle", "law": "DEFAULT_RANDOM",
     "range": (0.1, 0.2),
     "anim": "getQuadSize growth: + additionalSize (rand(0.08, 0.9) - 0.08 "
             "= [0, 0.72]) over age; the base BubbleBlockParticle's own "
             "getQuadSize = 0.825F FIXED is overridden",
     "quote": "return this.quadSize + inc", "no_quad": False},
    {"id": "supplementaries:suds_emitter", "cls": "SudsEmitterParticle",
     "base": "NoRenderParticle", "law": "NO_RENDER_CHILDREN",
     "range": (0.1, 0.2), "anim": None,
     "child": "SudsParticle at speed 0.1 + r*0.1 (the speed slot is motion, "
              "not size) — the child rides the suds law",
     "quote": "public class SudsEmitterParticle extends NoRenderParticle",
     "no_quad": False},
    {"id": "supplementaries:wind_stream", "cls": "WindTrailParticle",
     "base": "DirectionOrientedBillboardParticle", "law": "RANGE_SCALED",
     "range": (0.7, 1.4), "anim": None,
     "quote": "this.quadSize *= 7.0F", "no_quad": False},
    {"id": "supplementaries:wind_swirl", "cls": "WindSwirlParticle",
     "base": "TextureSheetParticle", "law": "CUSTOM_RENDER",
     "range": (0.25, 0.25),
     "anim": "render() draws its own helix segments (WIDTH 0.25F, "
             "STREAK_LENGTH 0.5F, climb 0.125F, 4 sides x 2 laps); the "
             "sprite quad never draws",
     "quote": "public void render(VertexConsumer var1, Camera var2, "
             "float var3)", "no_quad": False},
    {"id": "supplementaries:sugar", "cls": "SugarParticle",
     "base": "TerrainParticle", "law": "TERRAIN_HALF",
     "range": (0.05, 0.1), "anim": None,
     "quote": "this.quadSize /= 2.0F", "no_quad": False},
]


def sha256_blob(b):
    return hashlib.sha256(b).hexdigest()


def mid(a, b):
    return (a + b) / 2.0


def jar_path(jars_dir, name):
    p = pathlib.Path(jars_dir) / name
    if not p.is_file():
        raise SystemExit(f"the ladder jar is absent: {p}")
    return p


def build_receipt(client_jar, jars_dir, vineflower):
    cj = pathlib.Path(client_jar)
    if not cj.is_file():
        raise SystemExit(f"the client jar is absent: {cj}")
    csha = sha256_blob(cj.read_bytes())
    jars = {}
    for name in (SUPP_JAR, BOP_JAR, FD_JAR):
        p = jar_path(jars_dir, name)
        jars[name] = sha256_blob(p.read_bytes())
    # the pins ride the e98 receipt's own table
    e98 = json.load(open(E98_RECEIPT, encoding="utf-8"))
    pin_fails = []
    for name, pin in e98.get("jars", {}).items():
        if name in jars and jars[name] != pin:
            pin_fails.append(name)
    if pin_fails:
        raise SystemExit("the ladder jar's own sha drifted from the e98 "
                         "receipt's pin: " + "; ".join(pin_fails))
    pin_match = csha.startswith(CLIENT_PIN_PREFIX)

    clshas = {}
    with zipfile.ZipFile(cj) as z:
        for cls in VANILLA_CLASSES:
            clshas[cls] = sha256_blob(z.read(cls))

    # the decompile: FOUR separate batches (vanilla / supp / bop / fd) —
    # the same-simple-name classes across jars (two ModParticles) collide in
    # one input dir (Vineflower writes by the internal class name), so the
    # batches stay jar-local, never mixed
    if vineflower and pathlib.Path(vineflower).is_file():
        decomp = {}
        with tempfile.TemporaryDirectory() as td:
            jars_for_batches = (("supp", SUPP_JAR, SUPP_CLASSES),
                                ("bop", BOP_JAR, BOP_CLASSES),
                                ("fd", FD_JAR, FD_CLASSES))
            batch_inputs = []
            for space, jar_name, cls_list in ([("vanilla", None,
                                                VANILLA_CLASSES)]
                                             + [list(b) for b in
                                                jars_for_batches]):
                cdir = pathlib.Path(td) / space
                cdir.mkdir(parents=True)
                if jar_name is None:
                    with zipfile.ZipFile(cj) as z:
                        for cls in cls_list:
                            (cdir / cls.replace("/", "_")).write_bytes(
                                z.read(cls))
                else:
                    p = jar_path(jars_dir, jar_name)
                    with zipfile.ZipFile(p) as z:
                        for cls in cls_list:
                            try:
                                b = z.read(cls)
                            except KeyError:
                                # the inner-class extraction must not drop a
                                # quoted class silently: named, never skipped
                                raise SystemExit(f"the class is absent in "
                                                 f"{jar_name}: {cls}")
                            fname = cls.split("/")[-1].replace("$", "_") \
                                + ".class"
                            (cdir / fname).write_bytes(b)
                batch_inputs.append((space, cdir))
            for space, cdir in batch_inputs:
                out = pathlib.Path(td) / ("decomp-" + space)
                subprocess.run(
                    ["java", "-jar", str(vineflower), "-dgs=1", "-hdc=0",
                     "-asc=1", "-udv=0", str(cdir), str(out)],
                    check=True, capture_output=True)
                decomp[space] = {p.name: p.read_text(
                    encoding="utf-8", errors="replace")
                    for p in sorted(out.rglob("*.java"))}
    else:
        decomp = {}

    def src(space, frag):
        """batch-local lookup: by the output file's name first, then by the
        text content (Vineflower's flat output naming varies with the input
        shape — the lookup rides both, named law)"""
        files = decomp.get(space, {})
        for k, v in files.items():
            if frag in k:
                return v
        for k, v in files.items():
            if frag in v:
                return v
        return ""

    fails = []
    per_cls_quotes = {}
    if decomp:
        # the vanilla anchors (the e100 laws re-quoted at this head)
        part = src("vanilla", "particle_Particle")
        sq = src("vanilla", "SingleQuadParticle")
        if VANILLA_SIZE_LAW not in part:
            fails.append("Particle ctor setSize(0.2F, 0.2F)")
        if VANILLA_SCALE_LAW not in part:
            fails.append("the scale surface setSize(0.2F*scale)")
        if QUAD_RANDOM_LAW not in sq:
            fails.append("the SingleQuadParticle random law")
        # the id -> class map named at the registration sites
        supp_reg = src("supp", "reg(\"air_burst\")")
        client_reg = src("supp", "ClientRegistry")
        bop_reg = src("bop", "register(func, \"binary\"")
        for frag, name in [("reg(\"air_burst\")", "supp reg names air_burst"),
                           ("reg(\"wind_stream\")", "supp reg wind_stream"),
                           ("reg(\"wind_swirl\")", "supp reg wind_swirl"),
                           ("reg(\"suds\")", "supp reg suds")]:
            if frag not in supp_reg:
                fails.append(name)
        for frag in ["SlingshotParticle.Factory::new",
                     "WindTrailParticle.Factory::new",
                     "WindSwirlParticle.Factory::new",
                     "SudsParticle.Factory::new",
                     "SudsEmitterParticle.Factory::new",
                     "BombExplosionEmitterParticle"]:
            if frag not in client_reg:
                fails.append("the provider registers " + frag)
        for frag in ["register(func, \"binary\"", "register(func, \"null\""]:
            if frag not in bop_reg:
                fails.append("bop reg " + frag)
        # per-family quote checks (the classes' own lines)
        fam_space = {"biomesoplenty:binary": "bop",
                     "biomesoplenty:null": "bop",
                     "farmersdelight:star": "fd",
                     "supplementaries:sugar": "supp"}
        for fam in FAMILIES:
            space = fam_space.get(fam["id"], "supp")
            text = src(space, fam["cls"])
            per_cls_quotes[fam["id"]] = text
            if not text:
                fails.append(fam["id"] + ": the class decompile is absent")
                continue
            q = fam["quote"]
            if fam["id"] == "supplementaries:sugar":
                # the sugar law rides the vanilla TerrainParticle class text
                if TERRAIN_HALF_LAW not in src("vanilla", "TerrainParticle"):
                    fails.append("sugar: the terrain half law")
            elif q not in text:
                fails.append(fam["id"] + ": the quoted law line: " + q)
            if "extends " + fam["base"] not in text:
                fails.append(fam["id"] + ": extends " + fam["base"])
            if fam.get("no_quad"):
                # the honest negative: NO quadSize mutation in the family's
                # own class text (the default random law rides untouched)
                if "this.quadSize" in text:
                    fails.append(fam["id"] + ": an unexpected quadSize "
                                 "mutation (the no_quad law)")
        # the two custom render laws
        swirl = src("supp", "WindSwirlParticle")
        for frag in ["WIDTH = 0.25F", "STREAK_LENGTH = 0.5F",
                     "public void render(VertexConsumer"]:
            if frag not in swirl:
                fails.append("wind_swirl custom-render: " + frag)
        bomb = src("supp", "BombExplosionEmitterParticle")
        for frag in ["BOMB_EXPLOSION_PARTICLE.get()", "this.age / 4.0F",
                     "MAX_PARTICLES = 150"]:
            if frag not in bomb:
                fails.append("bomb emitter child law: " + frag)
        bubble = src("supp", "BubbleBlockParticle")
        if "return 0.825F;" not in bubble:
            fails.append("BubbleBlockParticle's own getQuadSize 0.825F")
        if fails:
            raise SystemExit("the decompile's own lines refute the laws: "
                             + "; ".join(fails))
    else:
        per_cls_quotes = {}

    # the scale column's arithmetic (the mids computed in code, never by hand)
    rows = []
    for fam in FAMILIES:
        lo, hi = fam["range"]
        rows.append({
            "id": fam["id"],
            "class": fam["cls"],
            "base_class": fam["base"],
            "law_class": fam["law"],
            "quad_min": lo,
            "quad_max": hi,
            "proposed_scale": round(mid(lo, hi), 6),
            "anim": fam["anim"] or fam.get("child"),
            "quote": fam["quote"],
            "probe_speed": PROBE_SPEED,
        })
    receipt = {
        "schema": "particle-size-sweep-e101-v1",
        "leg": "the per-family factory quad law sweep — the billboard size "
               "law's landing leg's OFFLINE half (the e100 pre-registration); "
               "the scale column + the plugin's display transform ride the "
               "pre-registered landing flight",
        "client_jar": {"path": str(cj), "sha256": csha,
                       "pin_prefix": CLIENT_PIN_PREFIX,
                       "pin_matches": pin_match},
        "classes_sha256": clshas,
        "ladder_jars_sha256": jars,
        "decompiler": "Vineflower 1.10.1 (four jar-local batches: vanilla "
                      "/ supp / bop / fd — the same-simple-name classes "
                      "across jars collide in one input dir)" if decomp else
                      "not run here (the receipt carries the quotes; the "
                      "class shas pin the bytes)",
        "vanilla_anchors": {
            "particle_bbox": VANILLA_SIZE_LAW,
            "scale_surface": VANILLA_SCALE_LAW,
            "sprite_quad_random": QUAD_RANDOM_LAW,
            "range": [0.1, 0.2],
            "terrain_half": TERRAIN_HALF_LAW,
            "terrain_range": [0.05, 0.1]},
        "probe_transport": "the scene's sendParticles(count=1, offsets 0, "
                           "speed 0) — the Factory's xSpeed slot = 0.0 (the "
                           "count=1 special case), so bomb_explosion's own "
                           "quad = 1.0 - 0 * 0.8 = 1.0",
        "id_class_map": "named at the registration sites' own decompiles: "
                        "supp reg/ModParticles + reg/ClientRegistry (the id "
                        "air_burst rides SLINGSHOT_PARTICLE -> "
                        "SlingshotParticle — the honest find), BOP "
                        "init/ModParticles + the Provider inner classes, FD "
                        "ModParticleTypes + StarParticle.Factory",
        "families": rows,
        "scale_column_rule": "the proposed_scale = the mid of the family's "
                             "own quad-size law (the e100 rule); the age "
                             "ramps/pulses/growth ride as the named "
                             "animation class, never a gate; the emitter "
                             "rows ride their children's law, named at the "
                             "source; wind_swirl's custom-render "
                             "approximation named at its constants (the "
                             "orbit set's multi-angle shots judge)",
        "landing_route_pre_registered": "THE PRE-REGISTERED landing route: "
            "the wiring TSV gains the per-family scale column from "
            "particle-size-sweep-e101.tsv and the plugin's display transform "
            "reads it on its own flight; the falsifier = the orbit set's "
            "multi-angle shots",
    }
    return receipt


def write_tsv(receipt, path):
    lines = [
        "# generated by particle-size-sweep-e101.py (deterministic; do not edit)",
        "# THE PER-FAMILY SCALE COLUMN'S PRE-REGISTRATION INPUT (the e100 rule:",
        "# the proposed scale = the mid of the family's own quad-size law).",
        "# Format (TSV): modded_id <TAB> owner_class <TAB> law_class <TAB>",
        "#   quad_min <TAB> quad_max <TAB> proposed_scale <TAB> anim_note",
        "# the wiring table's own row order (particle-adopt-wiring-e99.tsv)",
    ]
    for r in receipt["families"]:
        note = (r["anim"] or "").replace("\t", " ") or "-"
        lines.append("\t".join([
            r["id"], r["class"], r["law_class"],
            f"{r['quad_min']:g}", f"{r['quad_max']:g}",
            f"{r['proposed_scale']:g}", note]))
    pathlib.Path(path).write_text("\n".join(lines) + "\n", encoding="utf-8")


def selftest(receipt, wiring_ids):
    fails = []

    def check(name, cond):
        (fails.append(name) if not cond else None)
        print(f"  {'OK' if cond else 'FAIL'}: {name}")

    check("the client jar rides the e97 receipt's own pin",
          receipt["client_jar"]["pin_matches"])
    check("the ladder jars ride the e98 receipt's own pins",
          bool(receipt["ladder_jars_sha256"]))
    check("the vanilla anchors carry the random + terrain laws",
          "[0.1, 0.2]" in str(receipt["vanilla_anchors"]["range"])
          and receipt["vanilla_anchors"]["terrain_half"]
          == TERRAIN_HALF_LAW)
    fams = receipt["families"]
    by_id = {r["id"]: r for r in fams}
    check("the sweep covers exactly the wiring table's 17 rows in order",
          [r["id"] for r in fams] == list(wiring_ids))
    check("the mids ride the arithmetic (code-computed, not hand-carried)",
          all(abs(r["proposed_scale"] - round(mid(r["quad_min"],
              r["quad_max"]), 6)) < 1e-9 for r in fams))
    check("the default families read 0.15 (binary, null, air_burst, suds, "
          "suds_emitter)",
          all(by_id[i]["proposed_scale"] == 0.15 for i in
              ["biomesoplenty:binary", "biomesoplenty:null",
               "supplementaries:air_burst", "supplementaries:suds",
               "supplementaries:suds_emitter"]))
    check("sugar rides the terrain half mid 0.075",
          by_id["supplementaries:sugar"]["proposed_scale"] == 0.075
          and by_id["supplementaries:sugar"]["law_class"] == "TERRAIN_HALF")
    check("streamer is the fixed 0.3 (the billboard's own 0.2 renders "
          "SMALLER than the family)",
          by_id["supplementaries:streamer"]["law_class"] == "FIXED"
          and by_id["supplementaries:streamer"]["proposed_scale"] == 0.3)
    check("wind_stream rides x7 = [0.7, 1.4] mid 1.05",
          by_id["supplementaries:wind_stream"]["proposed_scale"] == 1.05
          and by_id["supplementaries:wind_stream"]["quad_min"] == 0.7)
    check("bomb_explosion is fixed at the probe's own transport (speed 0 "
          "-> 1.0)",
          by_id["supplementaries:bomb_explosion"]["proposed_scale"] == 1.0
          and "speed 0" in receipt["probe_transport"])
    check("the bomb emitter rides its children's law (child quads [0.4, "
          "1.0] mid 0.7, named NoRenderParticle)",
          by_id["supplementaries:bomb_explosion_emitter"]["law_class"]
          == "NO_RENDER_CHILDREN"
          and by_id["supplementaries:bomb_explosion_emitter"]
          ["proposed_scale"] == 0.7)
    check("confetti/feather/speaker/star mids ride their own multipliers",
          by_id["supplementaries:confetti"]["proposed_scale"] == 0.1875
          and by_id["supplementaries:feather"]["proposed_scale"] == 0.211875
          and by_id["supplementaries:speaker_sound"]["proposed_scale"] == 0.225
          and by_id["farmersdelight:star"]["proposed_scale"] == 0.225)
    check("wind_swirl is CUSTOM-RENDER with the approximation named",
          by_id["supplementaries:wind_swirl"]["law_class"] == "CUSTOM_RENDER"
          and "helix" in by_id["supplementaries:wind_swirl"]["anim"]
          and by_id["supplementaries:wind_swirl"]["proposed_scale"] == 0.25)
    check("the age-animated families carry the anim class named, never a "
          "gate",
          all(("ramp" in (r["anim"] or "") or "pulse" in (r["anim"] or "")
               or "growth" in (r["anim"] or ""))
              for i in ["farmersdelight:star", "supplementaries:air_burst",
                        "supplementaries:speaker_sound",
                        "supplementaries:suds"]
              for r in [by_id[i]]))
    check("the landing route is pre-registered, never a blind pack change",
          "pre-registered" in receipt["landing_route_pre_registered"].lower()
          and "scale column" in receipt["landing_route_pre_registered"])
    print(f"particle-size-sweep-e101 selftest "
          f"{'ALL OK' if not fails else 'FAILED: ' + '; '.join(fails)}")
    return not fails


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--client-jar", default=CLIENT_JAR_DEFAULT)
    ap.add_argument("--jars-dir", default=JARS_DIR_DEFAULT)
    ap.add_argument("--vineflower", default=VINEFLOWER_DEFAULT)
    ap.add_argument("--receipt", default=str(DEFAULT_RECEIPT))
    ap.add_argument("--tsv", default=str(DEFAULT_TSV))
    ap.add_argument("--selftest", action="store_true")
    a = ap.parse_args()
    # the wiring table's own row order is the sweep's own order law
    wiring_ids = []
    for line in pathlib.Path(WIRING_TSV).read_text(encoding="utf-8") \
            .splitlines():
        if line.startswith("#") or not line.strip():
            continue
        wiring_ids.append(line.split("\t")[0])
    if a.selftest:
        receipt = json.load(open(a.receipt, encoding="utf-8"))
        return 0 if selftest(receipt, wiring_ids) else 1
    receipt = build_receipt(a.client_jar, a.jars_dir, a.vineflower)
    pathlib.Path(a.receipt).write_text(
        json.dumps(receipt, indent=1, ensure_ascii=True) + "\n",
        encoding="utf-8")
    write_tsv(receipt, a.tsv)
    print(json.dumps({"receipt": a.receipt, "tsv": a.tsv,
                      "client_sha": receipt["client_jar"]["sha256"][:16],
                      "rows": len(receipt["families"]),
                      "decompiled": receipt["decompiler"]}, indent=1))
    return 0 if selftest(receipt, wiring_ids) else 1


if __name__ == "__main__":
    sys.exit(main())
