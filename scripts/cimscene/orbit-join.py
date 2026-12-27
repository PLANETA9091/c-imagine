#!/usr/bin/env python3
"""Orbit join — the per-angle read over the orbit set (15-e58 leg b).

Reads the truth and ours shot dirs (orbit-walk.py output: the anchor
wall_<n>.png + wall_<n>__<angle>.png + orbit.tsv), projects every gallery
cell per angle with the angle's OWN camera (the orbit manifest's teleported
positions — never a re-derivation), crops truth vs ours per cell and runs
the standing best_ae chain (gallery-diff.py, imported — the hypothesis-set
AE with the +-ALIGN shift search and the luma hypotheses).

THE ORBIT ACCEPTANCE LAW (the owner directive, 2026-12-14): a rebuilt cell
passes ONLY if its AE lands in the green band at the anchor angle AND at
EVERY orbit angle — the same served model judged from multiple angles.
Per-angle exclusions (a cell projecting off-frame or crop-degenerate at an
angle) are named honestly and count against the orbit verdict's coverage,
never silently dropped.

THE JUDGE PER FAMILY (15-e63 leg (a)'s readiness, rides the shot budget's
return): the report also groups the cells by their state's ns:block FAMILY
prefix (the same measured-spelling law the fidelity census and the
lightGradientScope scope law speak) — the gradient's measured leaders + the
barnacles widening are judged PER FAMILY, the scope extends on named wins
(a family whose every measured cell is orbit-green with complete coverage),
the flip rides. The per-family table never hides a partial or excluded
cell — the exclusions count against the family's own coverage.

The projection (verified to reproduce gallery-diff.crop_cell byte-exactly
at the anchor): camera basis from the MC look vector,
  forward = (-sin(yaw)cos(pitch), -sin(pitch), cos(yaw)cos(pitch))
  right   = normalize(cross(worldUp, forward))   # east at the anchor (14-t)
  up      = cross(forward, right)
  depth   = dot(cell - cam, forward)
  sx      = W/2 - F * dot(cell - cam, right) / depth
  sy      = H/2 - F * dot(cell - cam, up)    / depth
  cell_px = F / depth
with (W, H, F, CAM_X, EYE_Y, DIST) mirrored from gallery-diff.py.

Usage:
  orbit-join.py --truth <dir> --ours <dir> --manifest <gallery.tsv>
                [--gate 60000] [--out report.json]
"""

import argparse
import csv
import importlib.util
import json
import math
import os
import pathlib
import sys

sys.dont_write_bytecode = True
_spec = importlib.util.spec_from_file_location(
    "gallery_diff", pathlib.Path(__file__).with_name("gallery-diff.py"))
gd = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(gd)

import numpy as np
from PIL import Image

# the join contract's own constants (mirrored; orbit-walk rides the same)
CAM_X = gd.CAM_X
EYE_Y = gd.EYE_Y
DIST = gd.DIST
W, H = gd.W, gd.H
F = gd.F
PITCH = gd.PITCH
SPILL_HALF = 0.92 * PITCH / 2.0

# Import the capture plan rather than deriving the denominator from whichever
# screenshots happen to arrive. An anchor-only or truncated flight is not
# model parity.
_orbit_spec = importlib.util.spec_from_file_location(
    "orbit_walk", pathlib.Path(__file__).with_name("orbit-walk.py"))
ow = importlib.util.module_from_spec(_orbit_spec)
_orbit_spec.loader.exec_module(ow)
EXPECTED_ANGLES = {name: (yaw, pitch) for name, yaw, pitch in ow.ORBIT_SET}
# The manifest stores xyz to three decimal places; the command uses two.
POSE_TOLERANCE = 0.012
ANGLE_TOLERANCE = 0.051


def forward(yaw_deg, pitch_deg):
    yaw = math.radians(yaw_deg)
    pitch = math.radians(pitch_deg)
    return (-math.sin(yaw) * math.cos(pitch),
            -math.sin(pitch),
            math.cos(yaw) * math.cos(pitch))


def camera_basis(yaw, pitch):
    """(forward, right, up) — east/right and up at the anchor (14-t law)."""
    f = forward(yaw, pitch)
    rx = f[2]           # worldUp x forward = (-fz*? ...) resolved: (fz, 0, -fx)/n
    rz = -f[0]
    n = math.sqrt(rx * rx + rz * rz) or 1.0
    r = (rx / n, 0.0, rz / n)
    u = (f[1] * r[2] - f[2] * r[1],
         f[2] * r[0] - f[0] * r[2],
         f[0] * r[1] - f[1] * r[0])
    return f, r, u


def project(cam, yaw, pitch, point):
    """(sx, sy, depth) of a world point from the angle's camera."""
    f, r, u = camera_basis(yaw, pitch)
    px, py, pz = point[0] - cam[0], point[1] - cam[1], point[2] - cam[2]
    depth = px * f[0] + py * f[1] + pz * f[2]
    sx = W / 2.0 - F * (px * r[0] + py * r[1] + pz * r[2]) / depth
    sy = H / 2.0 - F * (px * u[0] + py * u[1] + pz * u[2]) / depth
    return sx, sy, depth


def crop_at(im, cam, yaw, pitch, cell_center):
    """The per-angle cell crop (the 0.92 spill law at the cell's own depth).

    The box rides crop_cell's own int() truncation so the anchor angle
    reproduces the standing crop byte-exactly (the equivalence test pins
    it in test-orbit-instrument.py).
    """
    f = forward(yaw, pitch)
    if sum((cell_center[i] - cam[i]) * f[i] for i in range(3)) <= 0.0:
        return None
    sx, sy, depth = project(cam, yaw, pitch, cell_center)
    half = (F / depth) * SPILL_HALF
    x0, y0 = int(sx - half), int(sy - half)
    x1, y1 = int(sx + half), int(sy + half)
    if x0 < 0 or y0 < 0 or x1 > W or y1 > H or x1 - x0 < 8 or y1 - y0 < 8:
        return None  # off-frame or degenerate — an honest exclusion
    return im[y0:y1, x0:x1]


def read_manifest(manifest_path, wall_override=None):
    """The manifest rows, both schemas, keyed per wall (15-e92 — the same
    dual-schema law orbit-walk.py rides; see its docstring for the two
    shapes). Returns (rows, walls): rows = dicts with x/y/z/state (the
    col/row the join derives from x/y per the standing crop law when the
    schema carries none — gallery-diff.py's own parse), walls = the ids."""
    with open(manifest_path, encoding="utf-8") as f:
        header = f.readline().rstrip("\n").split("\t")
        rest = f.read()
    if header[:1] == ["wall"]:
        rows = [r for r in csv.DictReader(rest.splitlines(), delimiter="\t",
                                          fieldnames=header) if r.get("wall")]
        walls = sorted({str(r["wall"]) for r in rows},
                       key=lambda w: (0, int(w)) if w.lstrip("-").isdigit() else (1, w))
        if wall_override:
            rows = [r for r in rows if str(r["wall"]) == wall_override]
            walls = [wall_override]
        return rows, walls
    if header[:1] != ["cell"]:
        raise SystemExit(f"manifest {manifest_path}: unknown schema {header[:3]}")
    wall = wall_override
    if wall is None:
        stem = os.path.basename(manifest_path)[:-4]
        wall = stem[8:] if stem.startswith("gallery-") else stem
    rows = []
    for line in rest.splitlines():
        parts = line.split("\t")
        if not line or parts[0] != "cell":
            continue
        if len(parts) < 5:
            continue
        rows.append({"wall": wall, "col": str((int(parts[1]) - gd.GALLERY_X0) // gd.PITCH),
                     "row": str((int(parts[2]) - gd.GALLERY_Y0) // gd.PITCH),
                     "x": parts[1], "y": parts[2], "z": parts[3], "state": parts[4]})
    if not rows:
        raise SystemExit(f"manifest {manifest_path}: no cell rows")
    return rows, [wall]


def load_shots(shots_dir):
    """wall -> {angle: path} from the orbit manifest + the anchor names."""
    shots_dir = pathlib.Path(shots_dir)
    by_wall = {}
    manifest = shots_dir / "orbit.tsv"
    if manifest.exists():
        with open(manifest, encoding="utf-8") as f:
            for r in csv.DictReader(f, delimiter="\t"):
                w = r["wall"]
                by_wall.setdefault(w, {})[r["angle"]] = {
                    "file": str(shots_dir / r["file"]),
                    "yaw": float(r["yaw"]), "pitch": float(r["pitch"]),
                    "cam": (float(r["x"]), float(r["y"]), float(r["z"])),
                }
    else:
        # legacy anchor-only shots: the standing names, the join camera
        for p in sorted(shots_dir.glob("wall_*.png")):
            w = p.stem.split("_")[1]
            by_wall.setdefault(w, {})["a0"] = {
                "file": str(p), "yaw": 0.0, "pitch": 0.0, "cam": None}
    return by_wall


def anchor_camera_for(wall_cells):
    z = max(float(r["z"]) for r in wall_cells) + 0.5
    return (CAM_X, EYE_Y, z - DIST)


def family_of(state):
    """The state's ns:block family prefix (the measured-spelling law).

    The same grouping the fidelity census (quad-fidelity-inventory-e58)
    and the scope laws (lightRatioScope / lightGradientScope) speak: the
    compound state's ns:block, the property list stripped — the MEASURED
    spelling only, never a contains() guess (the e47 wrong-surface
    lesson's own law).
    """
    if not state or ":" not in state:
        return None
    ns, rest = state.split(":", 1)
    block = rest.split("[", 1)[0]
    if not block:
        return None
    return ns + ":" + block


def cell_centers(wall_cells):
    out = {}
    for r in wall_cells:
        col, row = int(r["col"]), int(r["row"])
        # the col/row the standing crop law derives (or the manifest's own
        # when the seed schema carries them) name the SAME grid cell the
        # walk placed — the geometry math is unchanged from here on.
        out[(col, row)] = (gd.GALLERY_X0 + col * gd.PITCH + 0.5,
                           gd.GALLERY_Y0 + row * gd.PITCH + 0.5,
                           float(r["z"]) + 0.5)
    return out


def read_frame(path):
    im = Image.open(path).convert("RGB")
    if im.size != (W, H):
        raise SystemExit(f"unexpected screenshot size {im.size} in {path} (want {W}x{H})")
    return np.asarray(im).astype(np.int64)


def join(truth_dir, ours_dir, manifest_path, gate, wall_override=None, require_receipts=False, pivot="legacy"):
    rows, walls = read_manifest(manifest_path, wall_override)
    truth = load_shots(truth_dir)
    ours = load_shots(ours_dir)

    report = {"gate": gate, "walls": [], "totals": {},
              "expected_angles": list(EXPECTED_ANGLES), "capture_gaps": [], "pivot_mode": pivot, "orbit_distance": DIST,
              "receipt_mode": "required" if require_receipts else "diagnostic-unverified"}
    per_angle = {}
    per_cell = {"orbit_green": 0, "cells": 0, "coverage_complete": 0,
                "measured_green": 0, "raw_rgb_identical": 0}
    per_family = {}
    families = {}
    for r in rows:
        st = r.get("state") or ""
        if st:
            families[(str(r["wall"]), int(r["col"]), int(r["row"]))] = st

    def missing(side, w, angle, reason):
        report["capture_gaps"].append({"wall": w, "angle": angle,
                                       "side": side, "reason": reason})

    def receipt_error(directory, side, w, angle, shot):
        try:
            r = json.loads((pathlib.Path(directory) / "scene-receipt.json").read_text())
            allowed = {"orbit-scene-receipt-v3"}
            if side == "truth":
                # v2 truth already proves fresh scene staging and frame hashes.
                # Only the ours placement receipt was strengthened in v3.
                allowed.add("orbit-scene-receipt-v2")
            if (r["schema"] not in allowed or r["stack"] != side
                    or r["wall"] != w or r["manifest_sha256"] != ow.sha(manifest_path)
                    or r.get("pivot_mode", "legacy") != pivot):
                return "wrong-scene-receipt"
            proof = r["proof"]
            if side == "truth" and (not proof["fresh_done"] or proof["fresh_done"] == proof["previous_done"]):
                return "stale-truth-page"
            if side == "ours":
                expected = sum(str(row["wall"]) == w for row in rows)
                if (not isinstance(proof["placed"], int) or proof["placed"] < 0
                        or proof["represented"] != expected or proof["expected"] != expected
                        or r["manifest_cells"] != expected):
                    return "incomplete-ours-placement"
            frame = r["frames"][angle]
            if frame["filename"] != pathlib.Path(shot["file"]).name or frame["sha256"] != ow.sha(shot["file"]):
                return "frame-receipt-mismatch"
        except (OSError, KeyError, TypeError, ValueError):
            return "missing-or-invalid-scene-receipt"
        return None

    def pose_error(shot, angle, wall_cells):
        yaw, pitch = EXPECTED_ANGLES[angle]
        if not (math.isfinite(shot["yaw"]) and math.isfinite(shot["pitch"])):
            return "nonfinite-camera"
        if abs(shot["yaw"] - yaw) > ANGLE_TOLERANCE or abs(shot["pitch"] - pitch) > ANGLE_TOLERANCE:
            return "wrong-angle-pose"
        # Anchor-only legacy data may still be read diagnostically, but it
        # can never substitute for the remaining six named angles.
        center = ow.orbit_pivot(wall_cells, pivot)
        anchor = ow.camera_position(center, 0.0, 0.0)
        expected = ow.camera_position(center, yaw, pitch)
        cam = shot["cam"] or (anchor if angle == "a0" else None)
        if cam is None or any(not math.isfinite(x) for x in cam):
            return "missing-or-nonfinite-camera"
        if math.dist(cam, expected) > POSE_TOLERANCE:
            return "wrong-camera-position"
        return None

    for w in walls:
        wall_cells = [r for r in rows if str(r["wall"]) == str(w)]
        centers = cell_centers(wall_cells)
        angles = list(EXPECTED_ANGLES)
        wall_entry = {"wall": w, "angles": {}, "cells": {},
                      "angle_list": angles}
        records = {}
        for (col, row), center in centers.items():
            fam = family_of(families.get((w, col, row)))
            records[(col, row)] = {"col": col, "row": row, "angles": {},
                                   "family": fam}
        # Decode each image only once per wall/angle (rather than once per
        # cell), preserving identical crops and the standing AE metric.
        for angle in angles:
            shots = {}
            reason = None
            for side, stack in (("truth", truth), ("ours", ours)):
                shot = stack.get(w, {}).get(angle)
                error = ("missing-angle" if shot is None
                         else pose_error(shot, angle, wall_cells))
                if not error and not pathlib.Path(shot["file"]).is_file():
                    error = "missing-frame"
                if not error and require_receipts:
                    error = receipt_error(truth_dir if side == "truth" else ours_dir,
                                          side, w, angle, shot)
                if error:
                    missing(side, w, angle, error)
                    reason = reason or error
                else:
                    shots[side] = shot
            if reason is None:
                ta, oa = shots["truth"], shots["ours"]
                anchor = ow.camera_position(ow.orbit_pivot(wall_cells, pivot), 0.0, 0.0)
                tc = ta["cam"] or anchor
                oc = oa["cam"] or anchor
                if math.dist(tc, oc) > POSE_TOLERANCE:
                    reason = "mismatched-camera-position"
                    missing("pair", w, angle, reason)
                else:
                    try:
                        ti, oi = read_frame(ta["file"]), read_frame(oa["file"])
                    except (OSError, SystemExit) as exc:
                        reason = "unreadable-or-invalid-frame"
                        missing("pair", w, angle, reason)
            counters = per_angle.setdefault(angle, {"green": 0, "red": 0, "excluded": 0, "raw_rgb_identical": 0})
            for key, center in centers.items():
                rec = records[key]
                excluded = reason
                if excluded is None:
                    t_crop = crop_at(ti, tc, ta["yaw"], ta["pitch"], center)
                    o_crop = crop_at(oi, oc, oa["yaw"], oa["pitch"], center)
                    if t_crop is None or o_crop is None:
                        excluded = "off-frame-or-degenerate"
                    elif t_crop.shape != o_crop.shape:
                        excluded = "mismatched-crop-shape"
                if excluded:
                    rec["angles"][angle] = {"excluded": excluded}
                    counters["excluded"] += 1
                else:
                    ae = gd.best_ae(t_crop, o_crop)
                    # Raw comparison is intentionally separate from the
                    # historical shifted/luma-adjusted tolerance metric.
                    # Identical visible pixels alone do not prove a model
                    # is present; report this as image equality, not geometry.
                    raw = np.abs(t_crop - o_crop)
                    different = int(np.count_nonzero(np.any(raw != 0, axis=2)))
                    ae["raw_rgb"] = {
                        "pixels": int(raw.shape[0] * raw.shape[1]),
                        "different_pixels": different,
                        "max_channel_delta": int(raw.max()),
                        "mean_channel_delta": float(raw.mean()),
                        "identical": different == 0,
                    }
                    counters["raw_rgb_identical"] += int(different == 0)
                    rec["angles"][angle] = ae
                    counters["green" if ae["v"] <= gate else "red"] += 1
        for key, rec in records.items():
            # The full set is the denominator, even if BOTH stacks omit an
            # angle. Partial greens remain useful diagnostic evidence only.
            measured = [v["v"] <= gate for v in rec["angles"].values()
                        if "excluded" not in v]
            complete = len(measured) == len(EXPECTED_ANGLES)
            rec["measured_green"] = bool(measured) and all(measured)
            rec["coverage_complete"] = complete
            rec["orbit_green"] = complete and rec["measured_green"]
            rec["raw_rgb_identical"] = complete and all(
                v["raw_rgb"]["identical"] for v in rec["angles"].values())
            per_cell["orbit_green"] += int(rec["orbit_green"])
            per_cell["raw_rgb_identical"] += int(rec["raw_rgb_identical"])
            per_cell["coverage_complete"] += int(complete)
            per_cell["measured_green"] += int(rec["measured_green"])
            per_cell["cells"] += 1
            fam = rec["family"]
            if fam:
                pf = per_family.setdefault(fam, {"cells": 0, "orbit_green": 0,
                    "coverage_complete": 0, "excluded_angles": 0, "raw_rgb_identical": 0})
                pf["cells"] += 1
                pf["orbit_green"] += int(rec["orbit_green"])
                pf["raw_rgb_identical"] += int(rec["raw_rgb_identical"])
                pf["coverage_complete"] += int(complete)
                pf["excluded_angles"] += len(EXPECTED_ANGLES) - len(measured)
            wall_entry["cells"]["c%d,r%d" % key] = rec
        report["walls"].append(wall_entry)
    report["per_angle"] = per_angle
    # THE JUDGE PER FAMILY (the e63 leg (a) readiness): the scope extends on
    # named wins — a family whose every measured cell is orbit-green with
    # complete coverage; partial and red families name their gaps, the
    # exclusions never silently dropped (the acceptance law's own text).
    for fam, pf in per_family.items():
        if pf["cells"] and pf["orbit_green"] == pf["cells"] \
                and pf["coverage_complete"] == pf["cells"]:
            pf["verdict"] = "named-win"
        elif pf["orbit_green"]:
            pf["verdict"] = "partial"
        else:
            pf["verdict"] = "red"
    report["per_family"] = {
        "law": ("the judge per family: the scope extends on named wins, the"
                " flip rides (the e63 leg (a) readiness, the shot budget's"
                " return); the MEASURED spelling only, the exclusions named"),
        "families": dict(sorted(per_family.items())),
    }
    report["orbit_acceptance"] = {
        "law": "green at the anchor AND all six named orbit angles with complete coverage; exclusions never credited",
        "cells": per_cell["cells"],
        "orbit_green_cells": per_cell["orbit_green"],
        "coverage_complete_cells": per_cell["coverage_complete"],
        "measured_green_cells": per_cell["measured_green"],
        "raw_rgb_identical_cells": per_cell["raw_rgb_identical"],
        "raw_rgb_law": "unshifted RGB crop equality at all seven angles; not geometry or full-scene proof",
        "capture_gaps": len(report["capture_gaps"]),
    }
    return report


def main():
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--truth", required=True)
    ap.add_argument("--ours", required=True)
    ap.add_argument("--manifest", required=True)
    ap.add_argument("--gate", type=int, default=60000)
    ap.add_argument("--wall", default=None,
                    help="the wall id when the manifest is one page's cell schema "
                         "(default: derived from the gallery-<ns>-p<page>.tsv stem)")
    ap.add_argument("--out", default=None)
    ap.add_argument("--pivot", choices=("legacy","page-center"), default="legacy",
                    help="must match capture pivot; both retain the same 8.5-block radius")
    ap.add_argument("--require-angles", action="store_true",
                    help="fail structural missing/mismatched captures after writing the report")
    args = ap.parse_args()
    report = join(args.truth, args.ours, args.manifest, args.gate, args.wall,
                  require_receipts=args.require_angles, pivot=args.pivot)
    text = json.dumps(report, indent=2, sort_keys=True)
    if args.out:
        with open(args.out, "w", encoding="utf-8") as f:
            f.write(text)
        acc = report["orbit_acceptance"]
        print("orbit-join: %d/%d tolerance-green (gate %d); %d/%d raw RGB identical crops" % (
            acc["orbit_green_cells"], acc["cells"], args.gate,
            acc["raw_rgb_identical_cells"], acc["cells"]))
    else:
        print(text)
    if args.require_angles and report["capture_gaps"]:
        raise SystemExit(f"orbit-join: {len(report['capture_gaps'])} missing or invalid required captures")


if __name__ == "__main__":
    main()
