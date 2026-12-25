#!/usr/bin/env python3
"""15-e90 THE BELLOWS STRUCTURAL DIG — the BE-animation gap named at its
source (the e89 receipt's own pre-registered next leg: "the bellows
structural class's own dig = the pack channel's BE-animation gap").

THE DIG (every link read by hand; the numbers ride the committed receipt
dig/bellows-dig-e90.json, this script is the reproduction instrument):
  1  the jar provenance: the mods.lock pin's jar (fetched from the Modrinth
     cdn), sha256-receipted; Vineflower decompiles the BER + the BE + the
     config and names the animation law EXACTLY.
  2  the law: BellowsBlockTile.tick — while power != 0 (read from the state
     EVERY tick), height = 0.0625*cos(2PI*((t-t0)/period mod 1)) - 0.0625
     with period = 78 - (power-1)*3 (base_period=78, power_scaling=3) and
     startTime = the BE's own first-powered tick — a FREE-RUNNING per-BE
     clock; BellowsBlockTileRenderer — center (fixed), top rendered TWICE
     at y(dh) / y(-0.8125-dh), leather 14x10x14 Y-scaled (1 + 3.2*dh); the
     block model json is particle-only (the whole render is the BER).
  3  the wall census: the resolved manifest's 96 bellows rows = 6 facings x
     16 powers; 35 byte-distinct capture files cluster into 6 span
     signatures = ONE captured pose per facing; the leather's native 10.0
     y-spans mark the rest pose on the down/north/west classes, no 6.0
     full-compression span exists anywhere, and the pose question is
     secondary (the served model is static per facing either way).
  4  the lanes: the sm (mesh-replay) join reads 83 RED / 13 GREEN (ae
     61609..558253, no self frames — the 14-dw floor law cannot fire); the
     tile join reads 88 GREEN + 8 ANIMATED (the self-pair law fired there)
     with the truth's movement riding as data (self_ae truth-side 31-41k,
     ours-side ~0 = the static served model) — the same physical class
     rides three verdicts across two lanes under different evidence
     channels, and the mesh lane's 83 REDs read as a fidelity failure
     while the delta is the animation phase.
  5  the fix: THE BE-ANIM LAW (the 14-dx-f animated-sprite law's BER
     analog) — the dig emits scripts/cimscene/visual-gallery-beanim.tsv
     (state TAB evidence, the jar's own law verbatim) and the join demotes
     RED -> BE-ANIM on the table's evidence, zero heuristics; GREEN rows
     never flip; MOTION PARITY STAYS THE NAMED GAP until the adopt surface
     (the pre-registered pack-channel BE-animation route) lands.

Usage:
  bellows-dig-e90.py [--receipt PATH] [--table PATH] [--emit-table PATH]
                     [--selftest]
Exit 0 = the receipt, the committed table and the law agree.
"""
import argparse
import json
import math
import pathlib
import sys

DIG = pathlib.Path(__file__).resolve().parent
REPO = DIG.parents[2]
DEFAULT_RECEIPT = DIG / "bellows-dig-e90.json"
DEFAULT_TABLE = REPO / "scripts" / "cimscene" / "visual-gallery-beanim.tsv"

# ---- the law (the decompile's own constants, asserted by the selftest) ----
BASE_PERIOD = 78          # CommonConfigs$Redstone base_period
POWER_SCALING = 3         # CommonConfigs$Redstone power_scaling
HALF = 0.0625             # the tick law's half-amplitude
MAX_COMPRESSION = 0.125   # BellowsBlockTile.MAX_COMPRESSION
LEATHER_SCALE_J = 3.2     # the BER's leather Y-scale factor
TOP_DROP = 0.8125         # the second plank's fixed drop


def period_for_power(power):
    return BASE_PERIOD - (power - 1) * POWER_SCALING


def height_at(arg):
    return HALF * math.cos(arg) - HALF


def leather_scale(dh):
    return 1.0 + LEATHER_SCALE_J * dh


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--receipt", default=str(DEFAULT_RECEIPT))
    ap.add_argument("--table", default=str(DEFAULT_TABLE))
    ap.add_argument("--emit-table", default="",
                    help="re-emit the evidence table from the receipt's own "
                         "law (deterministic; the committed table is the "
                         "standing artifact)")
    ap.add_argument("--selftest", action="store_true")
    a = ap.parse_args()
    receipt = json.load(open(a.receipt, encoding="utf-8"))
    if a.selftest:
        ok = selftest(receipt, a.table)
        print(f"bellows-dig-e90 selftest {'ALL OK' if ok else 'FAILED'}")
        return 0 if ok else 1
    if a.emit_table:
        emit_table(receipt, a.emit_table)
        print(f"table emitted: {a.emit_table}")
        return 0
    print(json.dumps({"jar_sha256": receipt["jar"]["sha256"],
                      "mesh_lane": receipt["mesh_lane"]["red"],
                      "tile_lane": receipt["tile_lane"]["verdicts"]}, indent=1))
    return 0


def emit_table(receipt, path):
    sha = receipt["jar"]["sha256"]
    ev = ("BellowsBlockTile.tick: power!=0 -> height=0.0625*cos(2PI*((t-t0)/period mod 1))"
          "-0.0625, period=78-(power-1)*3 (base_period=78, power_scaling=3), free-running "
          "per-BE clock (startTime set on first powered tick); BER BellowsBlockTileRenderer: "
          "leather 14x10x14 Y-scale (1+3.2*dh), top plank rendered twice at y(dh) and "
          "y(-0.8125-dh), entitySolid over the 64x64 bellows atlas; the served pack model "
          "is ONE captured pose per facing (the dump's own phase) — a static model cannot "
          "carry this animation; motion parity = the named structural gap (the adopt "
          "surface is the pre-registered fix); jar sha256=" + sha)
    pathlib.Path(path).write_text(
        "# 15-e90 THE BE-ANIM EVIDENCE TABLE (the 14-dx-f law's BER analog)\n"
        "# one row per BE-animated state family: state TAB evidence\n"
        "# generated by scripts/f2v/dig/bellows-dig-e90.py from the jar at the sha below;\n"
        "# the join demotes RED -> BE-ANIM on this table's evidence (zero heuristics —\n"
        "# the jar's own tick/BER law), never un-greens a GREEN, and the missing file\n"
        "# is the empty law. MOTION PARITY STAYS THE NAMED GAP until the adopt surface.\n"
        f"# jar-sha256 {sha}\n"
        f"supplementaries:bellows\t{ev}\n",
        encoding="utf-8")


def selftest(receipt, table_path):
    fails = []

    def check(name, cond, _want=True):
        (fails.append(name) if not cond else None)
        print(f"  {'OK' if cond else 'FAIL'}: {name}")

    # leg 1: the law's own math (the decompile's constants)
    periods = receipt["law"]["period_table"]
    check("leg 1 the period table is 78-(p-1)*3 for powers 1..15",
          periods == {str(p): period_for_power(p) for p in range(1, 16)}
          and period_for_power(1) == 78 and period_for_power(15) == 36)
    check("leg 1b the height law oscillates [-0.125, 0]",
          abs(height_at(0.0)) < 1e-9
          and abs(height_at(math.pi) + MAX_COMPRESSION) < 1e-9
          and abs(height_at(math.pi / 2) + HALF) < 1e-9
          and receipt["law"]["tick"]["height_range"] == [-0.125, 0.0])
    check("leg 1c the leather breathes scale [0.6, 1.0] (spans 6..10)",
          abs(leather_scale(-MAX_COMPRESSION) - 0.6) < 1e-9
          and abs(leather_scale(0.0) - 1.0) < 1e-9, True)
    check("leg 1d the planks part ±dh around the fixed drop",
          "translate(0, dh, 0)" in receipt["law"]["parts"]["top"]
          and str(TOP_DROP) in receipt["law"]["parts"]["top"])

    # leg 2: the receipt's wall census is internally consistent
    wc = receipt["wall_census"]
    check("leg 2 the lattice is 96 rows = 6 facings x 16 powers",
          wc["rows_total"] == 96
          and sum(wc["hashes_per_facing"].values()) == wc["distinct_quad_hashes"]
          and all(v == 1 for v in wc["span_signatures_per_facing"].values())
          and len(wc["span_signatures_per_facing"]) == 6, True)
    check("leg 2b no full-compression span exists on any facing class",
          all(v == 0 for v in wc["leather_6.0_span_count_per_facing"].values()), True)

    # leg 3: the lane numbers reproduce the e89 flight's own artifacts
    ml, tl = receipt["mesh_lane"], receipt["tile_lane"]
    check("leg 3 the mesh lane reads 83 RED + 13 GREEN (ae sum the census's own)",
          ml["red"] == 83 and ml["green"] == 13
          and sum(ml["red_by_power"].values()) == 83
          and ml["red_ae"]["sum"] == 21077638, True)
    check("leg 3b the tile lane reads 88 GREEN + 8 ANIMATED and zero RED",
          tl["verdicts"] == {"GREEN": 88, "ANIMATED": 8} and tl["red"] == 0)
    check("leg 3c the truth moves on the tile side while ours stays static "
          "(the static served model, honestly recorded)",
          tl["self_ae_truth_range"][0] >= 0 and tl["self_ae_truth_range"][1] > 1000
          and tl["self_ae_ours_range"][1] <= 1000)

    # leg 4: the committed table matches the receipt's law and sha
    lines = pathlib.Path(table_path).read_text(encoding="utf-8").splitlines()
    data = [l for l in lines if l and not l.startswith("#")]
    check("leg 4 the table carries exactly one evidence row",
          len(data) == 1 and data[0].startswith("supplementaries:bellows\t"))
    ev = data[0].split("\t", 1)[1]
    check("leg 4b the evidence string names the jar's own law + sha",
          "0.0625*cos" in ev and "78 - (power-1)*3" in receipt["law"]["tick"]["period"]
          and receipt["jar"]["sha256"] in ev)
    check("leg 4c the table matches --emit-table byte-for-byte",
          emit_table_bytes(receipt) == pathlib.Path(table_path).read_text(encoding="utf-8"),
          True)

    # leg 5: the falsifiers ride (the flight's own verification contract)
    check("leg 5 the falsifiers pre-register the flight's checks",
          len(receipt["falsifiers"]) == 5
          and any("BE-ANIM not RED" in f for f in receipt["falsifiers"])
          and any("stable-x2 clock restarts" in f for f in receipt["falsifiers"]))
    return not fails


def emit_table_bytes(receipt):
    import io, contextlib
    buf = io.StringIO()
    with contextlib.redirect_stdout(io.StringIO()):
        # emit to a temp path and read back (the emitter writes a file)
        import tempfile
        with tempfile.NamedTemporaryFile(mode="w+", suffix=".tsv", delete=False) as tf:
            tmp = tf.name
        emit_table(receipt, tmp)
        data = pathlib.Path(tmp).read_text(encoding="utf-8")
        pathlib.Path(tmp).unlink()
    return data


if __name__ == "__main__":
    sys.exit(main())
