#!/usr/bin/env python3
"""Orbit join — the O6 multi-angle acceptance harness (agent-110 spec).

Zero-Java pilot: this joiner reuses the gallery isolate grammar generalised
to both legs. The workflow shoots one subject per leg at six camera angles
(front/back/left/right/top/iso, defined here by camera-offset azimuth /
elevation and the derived tp yaw/pitch law — tp pitch is POSITIVE looking
down, so agent-80's elevation labels must never reach a tp line verbatim),
then this tool:

  * projects the subject bbox through the general pinhole (spec §1.3),
  * scores truth-vs-ours crops with gallery-diff's hypothesis-set AE
    (`best_ae`, ALIGN shift search, luma hypotheses) imported unchanged,
  * gates per angle by an inner-area-scaled budget (block 60000 AE over
    the pitch-1 reference inner area ≈ 1572 px² → ≈38.2 AE/px; entity
    240000 AE over the pitch-2 reference ≈ 9081 px² → ≈26.4 AE/px),
  * proves the served channel with receipts (block nochannel triage /
    anti-px modelRefs / quad-count served == capture − zero-area /
    facet census with LEGIT-FLAT declarations) — a pixel-green result
    with a failed receipt is ORBIT-FALSE, never green.

Verdicts: ORBIT-GREEN (rc 0) · ORBIT-RED / ORBIT-ANIMATED / ORBIT-FALSE
(rc 2, measured data) · ORBIT-STRUCTURAL (rc 3, missing shot / degenerate
crop / missing receipt input / unreadable PNG). Usage/IO setup errors
exit 1. Reports are written as `orbit-<tag>.json` — deliberately NOT
matching flip-report's `[j]oin-*.json` glob, so the gallery census is
untouched by the pilot.

CLI:
  orbit-diff.py cameras --subjects <tsv> [--kind block] [--tag <tag>]
      TSV on stdout: tag angle tpX tpY tpZ yaw pitch eyeX eyeY eyeZ
                     targetX targetY targetZ R
  orbit-diff.py join --subjects <tsv> --tag <tag>
      --truth-dir <dir> --ours-dir <dir>
      --resolved <visual-gallery.resolved.tsv>
      --quads-dir <dir containing <hash>.tsv> --pack-zip <pack.zip>
      --ours-rcon <ours-rcon-orbit-<tag>.log> --boot-log <boot.log>
      --subject-receipt <orbit-subject-<tag>.txt>
      [--diff-dir <dir>] [--anim-floor 1000] --out <orbit-<tag>.json>
  orbit-diff.py --selftest
"""
import argparse
import csv
import importlib.util
import json
import math
import pathlib
import re
import sys
import zipfile

sys.dont_write_bytecode = True
_spec = importlib.util.spec_from_file_location(
    "gallery_diff", pathlib.Path(__file__).with_name("gallery-diff.py"))
gd = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(gd)

import numpy as np
from PIL import Image

EYE_FEET = 1.62  # tp sets feet; eye = feet + 1.62 (gallery-diff EYE_Y law)

# O6 by camera-offset (azimuth, elevation). az 0 = the -Z side (the wall
# front camera); el is the offset elevation, tp pitch derives to +el.
ANGLES = [
    {"name": "front", "az": 0.0, "el": 0.0},
    {"name": "back", "az": 180.0, "el": 0.0},
    {"name": "left", "az": 90.0, "el": 0.0},
    {"name": "right", "az": 270.0, "el": 0.0},
    {"name": "top", "az": 45.0, "el": 65.0},
    {"name": "iso", "az": 45.0, "el": 30.0},
]
ANGLE_NAMES = [a["name"] for a in ANGLES]
O6_ANGLES = ANGLES

# §6.3 gate budgets, computed from gallery-diff constants at runtime (not
# float literals): reference inner areas of the pitch-1 block crop
# (60000 AE) and the pitch-2 entity crop (240000 AE).
_M = gd.ALIGN_MARGIN
_CELL_PX_REF = gd.F / gd.DIST  # DIST is the pitch-1 pin 8.5 at import
REF_BLOCK_AREA = (_CELL_PX_REF * 0.92 * 1 - 2 * _M) ** 2
REF_ENTITY_AREA = (_CELL_PX_REF * 0.92 * 2 - 2 * _M) ** 2
BUDGET_BLOCK = 60000.0 / REF_BLOCK_AREA    # ≈ 38.2 AE/px
BUDGET_ENTITY = 240000.0 / REF_ENTITY_AREA  # ≈ 26.4 AE/px

RC_BY_VERDICT = {"ORBIT-GREEN": 0, "ORBIT-RED": 2, "ORBIT-ANIMATED": 2,
                 "ORBIT-FALSE": 2, "ORBIT-STRUCTURAL": 3}


class SubjectError(ValueError):
    """subjects.tsv / receipt table bug (cameras: rc 1; join: STRUCTURAL)."""


class StructuralError(ValueError):
    """A per-angle structural failure (degenerate crop, behind camera)."""


# ---------------------------------------------------------------- subjects --

def _num(s):
    f = float(s)
    return int(f) if f.is_integer() else f


def load_subjects(path):
    """Parse + validate orbit-subjects.tsv (§7.5). Raises SubjectError."""
    try:
        text = pathlib.Path(path).read_text(encoding="utf-8")
    except OSError as e:
        raise SubjectError(f"cannot read subjects {path}: {e}") from e
    lines = [(i + 1, ln) for i, ln in enumerate(text.splitlines())
             if ln.strip() and not ln.lstrip().startswith("#")]
    if not lines:
        raise SubjectError(f"subjects {path}: empty table")
    header = [c.strip() for c in lines[0][1].split("\t")]
    required = {"tag", "kind"}
    if not required <= set(header):
        raise SubjectError(
            f"subjects {path}: header {header} missing required columns "
            f"{sorted(required - set(header))}")
    subjects = []
    seen = set()
    for lineno, line in lines[1:]:
        row = dict(zip(header, (c.strip() for c in line.split("\t"))))
        def get(k):
            return (row.get(k) or "").strip()
        tag = get("tag")
        if not tag:
            raise SubjectError(f"subjects {path}:{lineno}: empty tag")
        if tag in seen:
            raise SubjectError(f"subjects {path}:{lineno}: duplicate tag {tag}")
        seen.add(tag)
        kind = get("kind")
        if kind not in ("block", "entity", "item", "fluid"):
            raise SubjectError(
                f"subjects {path}:{lineno} tag {tag}: bad kind {kind!r} "
                "(want block|entity|item|fluid)")
        coords_raw = [get("x"), get("y"), get("z")]
        cell = None
        if any(coords_raw):
            if not all(coords_raw):
                raise SubjectError(
                    f"subjects {path}:{lineno} tag {tag}: x/y/z must be all "
                    "present or all empty (empty = manifest scan)")
            try:
                cell = [_num(v) for v in coords_raw]
            except ValueError as e:
                raise SubjectError(
                    f"subjects {path}:{lineno} tag {tag}: bad coords {coords_raw}") from e
            if kind == "block":
                x, y, z = cell
                if not (z == 9 and (x + 5) % 2 == 0 and (y + 60) % 2 == 0):
                    raise SubjectError(
                        f"subjects {path}:{lineno} tag {tag}: cell "
                        f"({x},{y},{z}) off the pitch-2 lattice "
                        "(z==9, (x+5)%2==0, (y+60)%2==0)")
        page = None
        if get("page"):
            try:
                page = _num(get("page"))
            except ValueError as e:
                raise SubjectError(
                    f"subjects {path}:{lineno} tag {tag}: bad page {get('page')!r}") from e
        bbox, bbox_seen = [], False
        for k in ("bbox_dx", "bbox_dy", "bbox_dz"):
            if get(k):
                bbox_seen = True
                try:
                    v = float(get(k))
                except ValueError as e:
                    raise SubjectError(
                        f"subjects {path}:{lineno} tag {tag}: bad {k} {get(k)!r}") from e
                if v <= 0:
                    raise SubjectError(
                        f"subjects {path}:{lineno} tag {tag}: {k} must be > 0")
                bbox.append(v)
            else:
                bbox.append(1.0)
        gate_class = get("gate_class") or ("entity" if kind == "entity" else "block")
        if gate_class not in ("block", "entity"):
            raise SubjectError(
                f"subjects {path}:{lineno} tag {tag}: bad gate_class "
                f"{gate_class!r} (want block|entity)")
        legit_raw = get("legit_flat") or "0"
        if legit_raw not in ("0", "1"):
            raise SubjectError(
                f"subjects {path}:{lineno} tag {tag}: legit_flat must be 0|1")
        legit_flat = legit_raw == "1"
        legit_reason = get("legit_reason")
        if legit_flat and not legit_reason:
            raise SubjectError(
                f"subjects {path}:{lineno} tag {tag}: legit_flat=1 with an "
                "empty legit_reason (LEGIT-FLAT requires a named reason)")
        dyn = None
        if get("dyn"):
            dyn = get("dyn") == "1"
        subjects.append({
            "tag": tag, "kind": kind, "ns": get("ns"), "page": page,
            "cell": cell, "state_match": get("state_match"),
            "bbox": bbox, "bbox_source": "subjects" if bbox_seen else "default-1",
            "gate_class": gate_class, "legit_flat": legit_flat,
            "legit_reason": legit_reason, "dyn": dyn, "note": get("note"),
        })
    if not subjects:
        raise SubjectError(f"subjects {path}: no subject rows")
    return subjects


def parse_subject_receipt(path):
    """Subject receipt written by the truth orbit step (§4): key=value
    lines (the workflow's form); key: value lines and a TSV header row
    are tolerated too. Canonicalises state/x/y/z aliases."""
    text = pathlib.Path(path).read_text(encoding="utf-8")
    lines = [ln for ln in text.splitlines() if ln.strip()]
    out = {}
    if lines and "\t" in lines[0]:
        header = [c.strip() for c in lines[0].split("\t")]
        if {"tag", "x", "y", "z", "state_exact", "state"} & set(header):
            for ln in lines[1:2]:
                vals = [c.strip() for c in ln.split("\t")]
                out.update(dict(zip(header, vals)))
    for ln in lines:
        m = re.match(r"^([A-Za-z_][A-Za-z0-9_]*)\s*(?:=|:)\s*(.*)$", ln.strip())
        if m:
            out.setdefault(m.group(1), m.group(2).strip())
            if "=" in ln.split(":", 1)[0] or ": " in ln:
                out[m.group(1)] = m.group(2).strip()
    if not out.get("state_exact"):
        for k in ("state", "exact_state", "settled_state"):
            if out.get(k):
                out["state_exact"] = out[k]
                break
    for axis in ("x", "y", "z"):
        if not out.get(axis) and out.get(f"cell_{axis}"):
            out[axis] = out[f"cell_{axis}"]
    return out


# ---------------------------------------------------------------- geometry --

def look_dir(yaw_deg, pitch_deg):
    yaw, pitch = math.radians(yaw_deg), math.radians(pitch_deg)
    return (-math.sin(yaw) * math.cos(pitch), -math.sin(pitch),
            math.cos(yaw) * math.cos(pitch))


def yaw_pitch_from_look(L):
    yaw = math.degrees(math.atan2(-L[0], L[2])) % 360.0
    pitch = math.degrees(math.asin(max(-1.0, min(1.0, -L[1]))))
    return (0.0 if yaw in (0.0, 360.0) else yaw, 0.0 if pitch == 0 else pitch)


def _cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2],
            a[0] * b[1] - a[1] * b[0])


def _norm(v):
    n = math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
    if n < 1e-12:
        raise StructuralError("degenerate vector (zero length)")
    return (v[0] / n, v[1] / n, v[2] / n)


def camera_for(subject, angle):
    """Eye/tp/target for one O6 angle (§1.2). tp pitch = +elevation."""
    x, y, z = (float(v) for v in subject["cell"])
    dx, dy, dz = (float(v) for v in subject["bbox"])
    target = (x + dx / 2.0, y + dy / 2.0, z + dz / 2.0)
    diag = math.sqrt(dx * dx + dy * dy + dz * dz)
    radius = max(8.5, 3.0 * diag)
    az, el = math.radians(angle["az"]), math.radians(angle["el"])
    off = (radius * math.sin(az) * math.cos(el),
           radius * math.sin(el),
           -radius * math.cos(az) * math.cos(el))
    eye = (target[0] + off[0], target[1] + off[1], target[2] + off[2])
    L = _norm((target[0] - eye[0], target[1] - eye[1], target[2] - eye[2]))
    yaw, pitch = yaw_pitch_from_look(L)
    feet = (eye[0], eye[1] - EYE_FEET, eye[2])
    return {"name": angle["name"], "az": angle["az"], "el": angle["el"],
            "target": target, "radius": radius, "eye": eye, "tp": feet,
            "yaw": yaw, "pitch": pitch}


def project_point(eye, yaw, pitch, point):
    """(sx, sy, zc) through the §1.3 pinhole; zc <= 0 is behind-camera."""
    L = look_dir(yaw, pitch)
    right = _norm(_cross(L, (0.0, 1.0, 0.0)))   # yaw0: (-1,0,0) (14-t law)
    up = _norm(_cross(right, L))                # yaw0/pitch0: (0,1,0)
    v = (point[0] - eye[0], point[1] - eye[1], point[2] - eye[2])
    zc = v[0] * L[0] + v[1] * L[1] + v[2] * L[2]
    sx = gd.W / 2.0 + gd.F * (v[0] * right[0] + v[1] * right[1] + v[2] * right[2]) / zc
    sy = gd.H / 2.0 - gd.F * (v[0] * up[0] + v[1] * up[1] + v[2] * up[2]) / zc
    return sx, sy, zc


project = project_point  # spec §1.3 pseudocode name


def crop_box(subject, camera):
    """Bounding box of the 8 projected bbox corners + pad (§1.3).

    Raises StructuralError: a corner behind the camera, a degenerate
    box (<= 2*ALIGN_MARGIN+8 px a side), or a box clamped by the frame
    edge (camera/target wrong — named, never silently shrunk).
    """
    x, y, z = (float(v) for v in subject["cell"])
    dx, dy, dz = (float(v) for v in subject["bbox"])
    pts = []
    for cx in (x, x + dx):
        for cy in (y, y + dy):
            for cz in (z, z + dz):
                sx, sy, zc = project_point(camera["eye"], camera["yaw"],
                                           camera["pitch"], (cx, cy, cz))
                if zc <= 0:
                    raise StructuralError(
                        f"angle {camera['name']}: subject corner "
                        f"({cx},{cy},{cz}) behind the camera (zc={zc:.3f})")
                pts.append((sx, sy))
    minx = min(p[0] for p in pts); maxx = max(p[0] for p in pts)
    miny = min(p[1] for p in pts); maxy = max(p[1] for p in pts)
    pad = max(12.0, 0.15 * max(maxx - minx, maxy - miny))
    box = [math.floor(minx - pad), math.floor(miny - pad),
           math.ceil(maxx + pad), math.ceil(maxy + pad)]
    if box[2] - box[0] <= 2 * gd.ALIGN_MARGIN + 8 or box[3] - box[1] <= 2 * gd.ALIGN_MARGIN + 8:
        raise StructuralError(
            f"angle {camera['name']}: degenerate crop {box} "
            f"(side <= {2 * gd.ALIGN_MARGIN + 8}px compares nothing)")
    if box[0] < 0 or box[1] < 0 or box[2] > gd.W or box[3] > gd.H:
        raise StructuralError(
            f"angle {camera['name']}: crop {box} would clamp to the "
            f"{gd.W}x{gd.H} frame edge (camera/target wrong)")
    return box


def inner_area(box):
    return max(0, (box[2] - box[0] - 2 * gd.ALIGN_MARGIN)
                  * (box[3] - box[1] - 2 * gd.ALIGN_MARGIN))


def gate_for(inner, gate_class):
    budget = BUDGET_ENTITY if gate_class == "entity" else BUDGET_BLOCK
    return int(round(budget * inner)), budget


def gate_angle(inner_or_box, gate_class="block"):
    """§6.3 gate int for an inner area (or a crop box)."""
    inner = (inner_area(inner_or_box) if isinstance(inner_or_box, (list, tuple))
             else inner_or_box)
    return gate_for(inner, gate_class)[0]


crop = crop_box  # spec §1.3 short name


def cameras_rows(subjects, kind=None, tag=None):
    rows = []
    for s in subjects:
        if kind and s["kind"] != kind:
            continue
        if tag and s["tag"] != tag:
            continue
        if s["cell"] is None:
            raise SubjectError(
                f"tag {s['tag']}: no x/y/z in subjects.tsv (scan case) — "
                "resolve the cell from the manifest first")
        for a in ANGLES:
            cam = camera_for(s, a)

            def f(v):
                return f"{v:.6f}"
            rows.append("\t".join([
                s["tag"], cam["name"],
                f(cam["tp"][0]), f(cam["tp"][1]), f(cam["tp"][2]),
                f(cam["yaw"]), f(cam["pitch"]),
                f(cam["eye"][0]), f(cam["eye"][1]), f(cam["eye"][2]),
                f(cam["target"][0]), f(cam["target"][1]), f(cam["target"][2]),
                f(cam["radius"])]))
    return rows


CAMERAS_HEADER = ("tag\tangle\ttpX\ttpY\ttpZ\tyaw\tpitch\t"
                  "eyeX\teyeY\teyeZ\ttargetX\ttargetY\ttargetZ\tR")


# ------------------------------------------------------------- receipt parsers --

def _fmt_coord(v):
    f = float(v)
    return str(int(f)) if f.is_integer() else ("%g" % f)


def _bare(state):
    return (state or "").split("[", 1)[0].split("#q", 1)[0]


def _state_matches(state, refs):
    for r in refs:
        if not r:
            continue
        if state == r or state.split("#q", 1)[0] == r:
            return True
        if _bare(state) == _bare(r) and _bare(r):
            # a bare-id receipt matches the bare prefix of the settled state
            if "[" not in r and "#q" not in r:
                return True
    return False


_CMD_RE = re.compile(
    r"page\s+(\S+)\s+cell\s+(-?[\d.]+),(-?[\d.]+),(-?[\d.]+)\s+"
    r"state=(\S+)\s+(?:(fullbright|extra-mesh)\s+)?cmd=([^\s]+)")
_CELL_RE = re.compile(r"cell\s+(-?[\d.]+),(-?[\d.]+),(-?[\d.]+)")


def parse_picked_cmds(boot_text, cell, state_refs):
    """Boot-log geometry lines for the subject cell (§7.1 cmd census).

    Main `cmd=`, `fullbright cmd=` and `extra-mesh cmd=` lines for the
    cell, in log order, de-duplicated by (kind, cmd, state).
    """
    out, seen = [], set()
    for m in _CMD_RE.finditer(boot_text):
        page, cx, cy, cz, state, kind, cmd = m.groups()
        if cell is not None:
            if (float(cx), float(cy), float(cz)) != tuple(float(v) for v in cell):
                continue
        elif state_refs and not _state_matches(state, state_refs):
            continue
        key = (kind or "main", cmd, state)
        if key in seen:
            continue
        seen.add(key)
        out.append({"page": page, "cell": [float(cx), float(cy), float(cz)],
                    "state": state, "kind": kind or "main", "cmd": cmd})
    return out


def parse_no_pack_warnings(boot_text, cell, state_refs):
    """`no pack CMD for <state>` lines scoped to the subject cell/state."""
    out = []
    for line in boot_text.splitlines():
        if "no pack CMD for" not in line:
            continue
        m = re.search(r"no pack CMD for\s+(\S+)", line)
        state = m.group(1) if m else ""
        cm = _CELL_RE.search(line)
        if cm and cell is not None:
            if tuple(float(v) for v in cm.groups()) != tuple(float(v) for v in cell):
                continue
        if state_refs and state and not _state_matches(state, state_refs):
            continue
        out.append(line.strip())
    return out


def _page_scoped_lines(boot_text, needle, page):
    n = 0
    for line in boot_text.splitlines():
        if needle not in line:
            continue
        if page is not None:
            m = re.search(r"\bpage\s+(\d+)\b", line)
            if not m or int(m.group(1)) != int(page):
                continue
        n += 1
    return n


def parse_resolved(path):
    """visual-gallery.resolved.tsv → {cmd_key: [rows]} (§7.2)."""
    by_cmd = {}
    for ln in pathlib.Path(path).read_text(encoding="utf-8").splitlines():
        if not ln.strip() or ln.startswith("#"):
            continue
        parts = ln.split("\t")
        if len(parts) < 3:
            continue
        row = {"stateId": parts[0], "cmd": parts[1], "modelRef": parts[2],
               "xRot": parts[3] if len(parts) > 3 else "",
               "yRot": parts[4] if len(parts) > 4 else "",
               "composite": parts[5] if len(parts) > 5 else ""}
        by_cmd.setdefault(cmd_key(parts[1]), []).append(row)
    return by_cmd


def cmd_key(raw):
    try:
        f = float(raw)
    except (TypeError, ValueError):
        return str(raw)
    return str(int(f)) if f.is_integer() else ("%g" % f)


def choose_resolved_row(rows, state_exact, state_match):
    if not rows:
        return None
    for r in rows:
        if state_exact and r["stateId"] == state_exact:
            return r
    for r in rows:
        if state_exact and r["stateId"].split("#q", 1)[0] == state_exact:
            return r
    for r in rows:
        if state_match and _state_matches(r["stateId"], [state_match]):
            return r
    return rows[0]


# ------------------------------------------------------------------- quads --

def quad_points(row):
    """Vertices from a QuadDump row (0-based cols 3,8,13,18 = x, ...)."""
    c = row.split("\t")
    if len(c) < 21:
        raise ValueError(f"quad row has {len(c)} cols (want >= 21)")
    xs = [3, 8, 13, 18]; ys = [4, 9, 14, 19]; zs = [5, 10, 15, 20]
    try:
        return [(float(c[xs[i]]), float(c[ys[i]]), float(c[zs[i]]))
                for i in range(4)]
    except ValueError as e:
        raise ValueError(f"quad row positions unparseable: {e}") from e


def newell_normal(points):
    n = [0.0, 0.0, 0.0]
    for i in range(len(points)):
        a = points[i]; b = points[(i + 1) % len(points)]
        n[0] += (a[1] - b[1]) * (a[2] + b[2])
        n[1] += (a[2] - b[2]) * (a[0] + b[0])
        n[2] += (a[0] - b[0]) * (a[1] + b[1])
    return tuple(n)


def newell_length(points):
    n = newell_normal(points)
    return math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2])


def is_zero_area(points):
    return newell_length(points) < 1e-9


def read_quads(path):
    pts = []
    for ln in pathlib.Path(path).read_text(encoding="utf-8").splitlines():
        if not ln.strip() or ln.startswith("#"):
            continue
        pts.append(quad_points(ln))
    return pts


def model_entry_name(model_ref):
    ref = (model_ref or "").strip()
    if ref.startswith("assets/"):
        entry = ref
    elif ":" in ref:
        ns, p = ref.split(":", 1)
        entry = f"assets/{ns}/models/{p.lstrip('/')}"
    else:
        entry = f"assets/minecraft/models/{ref.lstrip('/')}"
    return entry if entry.endswith(".json") else entry + ".json"


def _pack_model(zf, model_ref):
    entry = model_entry_name(model_ref)
    try:
        raw = zf.read(entry)
    except KeyError:
        base = entry.rsplit("/", 1)[-1]
        cands = sorted(n for n in zf.namelist()
                       if n == base or n.endswith("/" + base))
        if not cands:
            return entry, None
        entry = cands[0]
        raw = zf.read(entry)
    return entry, json.loads(raw.decode("utf-8"))


def served_faces(model):
    n = 0
    for el in (model or {}).get("elements", []) or []:
        faces = el.get("faces") if isinstance(el, dict) else None
        if isinstance(faces, dict):
            n += sum(1 for f in faces.values()
                     if isinstance(f, dict) and "texture" in f)
        elif isinstance(faces, list):
            n += sum(1 for f in faces if isinstance(f, dict) and "texture" in f)
    return n


FACE_DIRS = {"north": (0, 0, -1), "south": (0, 0, 1), "east": (1, 0, 0),
             "west": (-1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0)}


# ----------------------------------------------------------------- receipts --

def compute_receipts(subject, state_exact, resolved_path, quads_dir,
                     pack_zip, ours_rcon, boot_log):
    """All §7 receipts. Returns (receipts, structural_errors list)."""
    structural = []
    kind = subject["kind"]
    cell = subject.get("cell")
    state_refs = [state_exact, subject.get("state_match", "")]
    boot_text = pathlib.Path(boot_log).read_text(
        encoding="utf-8", errors="replace") if boot_log else ""
    rcon_text = pathlib.Path(ours_rcon).read_text(
        encoding="utf-8", errors="replace") if ours_rcon else ""

    # --- §7.1 nochannel triage -------------------------------------------
    if kind == "block":
        placed = None
        pats = []
        if subject.get("ns") and subject.get("page") is not None:
            pats.append(r"galleryisopage\s+" + re.escape(subject["ns"])
                        + r"\s+p" + str(subject["page"]) + r"\s*->\s*placed=(\d+)")
        pats.append(r"galleryisopage[^\"\n]*placed=(\d+)")
        pats.append(r"placed=(\d+)")
        for p in pats:
            m = re.search(p, rcon_text)
            if m:
                placed = int(m.group(1)); break
        delta_n = _page_scoped_lines(boot_text, "delta gate:", subject.get("page"))
        pagelane_n = _page_scoped_lines(boot_text, "PAGE-LANE DONE", subject.get("page"))
        warnings = parse_no_pack_warnings(boot_text, cell, state_refs)
        cmds = parse_picked_cmds(boot_text, cell, state_refs)
        path_taken = None
        if placed is not None and placed >= 1:
            path_taken = "placed>=1"
        elif placed == 0 and delta_n > 0:
            path_taken = "delta-gate"
        elif placed == 0 and pagelane_n > 0:
            path_taken = "page-lane-done"
        nochannel = {
            "pass": bool(path_taken and not warnings and cmds),
            "placed": placed, "path": path_taken,
            "delta_gate_lines": delta_n, "page_lane_done_lines": pagelane_n,
            "no_pack_cmd_warnings": len(warnings),
            "no_pack_cmd_warning_lines": warnings[:3],
            "cmds": [c["cmd"] for c in cmds],
            "picked": cmds,
            "note": ("block nochannel triage: placed/delta/page-lane + "
                     "no-pack-CMD warning census + picked cmds"),
        }
    else:
        m_nc = re.search(r"nochannel=(\d+)", rcon_text)
        m_pl = re.search(r"placed=(\d+)", rcon_text)
        nochannel_val = int(m_nc.group(1)) if m_nc else None
        placed = int(m_pl.group(1)) if m_pl else None
        cmds = parse_picked_cmds(boot_text, cell, state_refs)
        nochannel = {
            "pass": bool(nochannel_val == 0 and placed is not None and placed >= 1),
            "nochannel": nochannel_val, "placed": placed,
            "cmds": [c["cmd"] for c in cmds], "picked": cmds,
            "note": f"{kind} nochannel= field triage (K==0 and placed>=1)",
        }

    # --- §7.2 anti-px ------------------------------------------------------
    px_re = re.compile(r"(?::gallery/px\d+|/px\d+)$")
    compound_re = re.compile(r"@[^:\s]+:c\d+,r\d+$")
    mapped, missing_rows = [], []
    by_cmd = {}
    if resolved_path and pathlib.Path(resolved_path).is_file():
        try:
            by_cmd = parse_resolved(resolved_path)
        except OSError as e:
            structural.append(f"resolved unreadable: {e}")
    else:
        structural.append(f"resolved missing: {resolved_path}")
    for c in nochannel["picked"]:
        rows = by_cmd.get(cmd_key(c["cmd"]), [])
        row = choose_resolved_row(rows, state_exact, subject.get("state_match", ""))
        if row is None:
            missing_rows.append(c["cmd"])
            continue
        mapped.append({"cmd": c["cmd"], "kind": c["kind"],
                       "stateId": row["stateId"], "modelRef": row["modelRef"],
                       "composite": row.get("composite", "")})
    px_refs = [m["modelRef"] for m in mapped if px_re.search(m["modelRef"] or "")]
    compound = [m["stateId"] for m in mapped if compound_re.search(m["stateId"] or "")]
    anti_px = {
        "pass": bool(mapped and not px_refs and not compound and not missing_rows),
        "refs": mapped, "px_refs": px_refs, "compound_pixel_states": compound,
        "missing_resolved_cmds": missing_rows,
    }
    if not mapped and nochannel["picked"]:
        anti_px["pass"] = False

    # --- §7.3 quad-count + §7.4 facet census -------------------------------
    hash_re = re.compile(r"#q([A-Za-z0-9_-]+)")
    zf = None
    pack_missing = not (pack_zip and pathlib.Path(pack_zip).is_file())
    if not pack_missing:
        try:
            zf = zipfile.ZipFile(pack_zip)
        except (OSError, zipfile.BadZipFile) as e:
            structural.append(f"pack zip unreadable: {e}")
            zf = None
    quad_rows = []
    capture_pts, served_total, capture_total, zero_total = [], 0, 0, 0
    qrows = [m for m in mapped if hash_re.search(m["stateId"] or "")]
    if zf is not None and qrows:
        pass
    for m in qrows:
        h = hash_re.search(m["stateId"]).group(1)
        qfile = pathlib.Path(quads_dir) / f"{h}.tsv" if quads_dir else None
        entry_info = {"cmd": m["cmd"], "stateId": m["stateId"],
                      "modelRef": m["modelRef"], "hash": h}
        if not qfile or not qfile.is_file():
            structural.append(f"quad capture missing for #q{h}: {qfile}")
            entry_info.update({"capture": None, "zero_area": None, "served": None})
            quad_rows.append(entry_info)
            continue
        pts = read_quads(qfile)
        entry_info["capture"] = len(pts)
        entry_info["zero_area"] = sum(1 for p in pts if is_zero_area(p))
        capture_total += entry_info["capture"]
        zero_total += entry_info["zero_area"]
        capture_pts.extend(pts)
        if zf is None:
            structural.append(f"pack zip missing for #q subject (entry for "
                              f"{m['modelRef']}): {pack_zip}")
            entry_info["served"] = None
        else:
            entry, model = _pack_model(zf, m["modelRef"])
            entry_info["entry"] = entry
            if model is None:
                structural.append(f"pack entry missing: {entry} (modelRef {m['modelRef']})")
                entry_info["served"] = None
            else:
                entry_info["served"] = served_faces(model)
                served_total += entry_info["served"]
        quad_rows.append(entry_info)

    if qrows:
        delta = served_total - (capture_total - zero_total)
        quad_count = {
            "pass": bool(delta == 0 and all(r.get("served") is not None for r in quad_rows)),
            "status": "pass" if delta == 0 else "mismatch",
            "capture": capture_total, "zero_area": zero_total,
            "served": served_total, "delta": delta, "rows": quad_rows,
            "note": "served == capture - zero-area (Newell < 1e-9), summed "
                    "over main+fullbright+extra cmds",
        }
        if any(r.get("served") is None for r in quad_rows):
            quad_count["status"] = "structural"
    elif mapped:
        quad_count = {
            "pass": True, "status": "N/A-named",
            "capture": None, "zero_area": None, "served": None, "delta": None,
            "rows": quad_rows, "route": "non-#q (legacy composite)",
            "refs": [m["modelRef"] for m in mapped],
            "note": "no #q picked rows — quad receipt N/A-named with route recorded",
        }
    else:
        quad_count = {"pass": False, "status": "no-cmds", "capture": None,
                      "zero_area": None, "served": None, "delta": None,
                      "rows": quad_rows}

    # facet census: capture normals/depth, else served elements
    normals, depth, facet_source = set(), 0.0, None
    if capture_pts:
        facet_source = "capture"
        xs, zs = [], []
        for p in capture_pts:
            if is_zero_area(p):
                continue
            n = newell_normal(p)
            ln = math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2])
            if ln > 0:
                normals.add(tuple(round(v / ln, 2) + 0.0 for v in n))
            for (px, py, pz) in p:
                xs.append(px); zs.append(pz)
        if xs:
            depth = max(max(xs) - min(xs), max(zs) - min(zs)) / 16.0
    elif mapped and zf is not None:
        facet_source = "served-elements"
        ex = []
        for m in mapped:
            _, model = _pack_model(zf, m["modelRef"])
            for el in (model or {}).get("elements", []) or []:
                faces = el.get("faces") if isinstance(el, dict) else None
                if isinstance(faces, dict):
                    for dname in faces:
                        if dname in FACE_DIRS:
                            normals.add(FACE_DIRS[dname])
                frm, to = el.get("from"), el.get("to")
                if isinstance(frm, list) and isinstance(to, list) and len(frm) == 3 and len(to) == 3:
                    ex.append((frm, to))
        if ex:
            depth = max((max(t[0] for _, t in [(f, t) for f, t in ex])
                         - min(f[0] for f, _ in ex)),
                        (max(t[2] for _, t in [(f, t) for f, t in ex])
                         - min(f[2] for f, _ in ex))) / 16.0
    criterion = len(normals) >= 2 or depth > 0.2
    legit_flat = bool(subject.get("legit_flat"))
    legit_reason = subject.get("legit_reason", "")
    waived = bool(legit_flat and legit_reason and not criterion)
    facet = {
        "pass": bool(criterion or waived),
        "distinct_normals": sorted([list(n) for n in normals]),
        "distinct_count": len(normals), "depth_blocks": round(depth, 4),
        "legit_flat": legit_flat, "legit_reason": legit_reason,
        "waived": waived, "source": facet_source,
        "note": "PASS iff distinct_normals>=2 or depth>0.2 blocks, unless "
                "LEGIT-FLAT declared with a reason (waives this census only)",
    }
    if legit_flat and not legit_reason:
        structural.append(f"tag {subject.get('tag')}: legit_flat=1 with empty reason")
        facet["pass"] = False

    if zf is not None:
        zf.close()
    return {"nochannel": nochannel, "anti_px": anti_px,
            "quad_count": quad_count, "facet": facet}, structural


# --------------------------------------------------------------------- join --

def _self_ae(a, b):
    """gallery-diff's exact self-pair recipe (:831-842)."""
    v1, _, _ = gd.aligned_ae(a, b)
    cn, _ = gd.normalize_luma(a, b)
    v2, _, _ = gd.aligned_ae(a, cn)
    return int(min(v1, v2))


def _shot(truth_dir, ours_dir, tag, angle, self_pair):
    suf = "-t1" if self_pair else ""
    outs = []
    for d in (truth_dir, ours_dir):
        cands = [pathlib.Path(d) / f"orbit-{tag}-{angle}{suf}.png",
                 pathlib.Path(d) / f"{tag}-{angle}{suf}.png"]
        outs.append(next((c for c in cands if c.is_file()), cands[0]))
    return outs


def join_subject(subjects_path, tag, truth_dir, ours_dir, resolved,
                 quads_dir, pack_zip, ours_rcon, boot_log, subject_receipt,
                 diff_dir=None, anim_floor=1000):
    """Returns (report, exit_code). Never raises for measured-data shapes."""
    structural = []
    subject = None
    receipt = {}
    eff_subject = None
    try:
        subjects = load_subjects(subjects_path)
        subject = next((s for s in subjects if s["tag"] == tag), None)
        if subject is None:
            structural.append(f"tag {tag} not in subjects {subjects_path}")
    except SubjectError as e:
        structural.append(str(e))
    if subject_receipt:
        if pathlib.Path(subject_receipt).is_file():
            try:
                receipt = parse_subject_receipt(subject_receipt)
            except OSError as e:
                structural.append(f"subject receipt unreadable: {e}")
        else:
            structural.append(f"subject receipt missing: {subject_receipt}")
    if receipt.get("tag") and subject and receipt["tag"] != tag:
        structural.append(f"subject receipt tag {receipt['tag']} != {tag}")

    state_exact = receipt.get("state_exact", "")
    dyn = False
    if subject is not None:
        eff_subject = dict(subject)
        # receipt coords/state override the subjects row when present (§4 scan)
        if all(receipt.get(k) for k in ("x", "y", "z")):
            try:
                eff_subject["cell"] = [_num(receipt[k]) for k in ("x", "y", "z")]
            except ValueError as e:
                structural.append(f"subject receipt coords bad: {e}")
        if receipt.get("dyn") is not None and receipt.get("dyn") != "":
            dyn = receipt["dyn"] == "1"
        elif subject.get("dyn") is not None:
            dyn = bool(subject["dyn"])
        if not state_exact:
            state_exact = subject.get("state_match", "")

    # missing receipt INPUT files are STRUCTURAL (never a silent pass)
    for label, p in (("resolved", resolved), ("ours_rcon", ours_rcon),
                     ("boot_log", boot_log)):
        if not p or not pathlib.Path(p).is_file():
            structural.append(f"{label} missing: {p}")

    angles_out = []
    red_angles, animated_angles, structural_angles = [], [], []
    cams = {}
    if eff_subject is not None and eff_subject.get("cell") is not None and not structural:
        for a in ANGLES:
            cams[a["name"]] = camera_for(eff_subject, a)
    elif eff_subject is not None and eff_subject.get("cell") is None:
        structural.append(f"tag {tag}: no resolved cell (subjects x/y/z empty "
                          "and no receipt coords)")

    for a in ANGLES:
        name = a["name"]
        rec = {"name": name, "az": a["az"], "el": a["el"], "verdict": "STRUCTURAL"}
        angles_out.append(rec)
        if name not in cams:
            continue
        cam = cams[name]
        rec.update({"tp": [round(v, 6) for v in cam["tp"]],
                    "eye": [round(v, 6) for v in cam["eye"]]})
        try:
            box = crop_box(eff_subject, cam)
        except StructuralError as e:
            structural_angles.append(name)
            rec["error"] = str(e)
            continue
        ia = inner_area(box)
        gate, budget = gate_for(ia, eff_subject["gate_class"])
        rec.update({"crop": box, "inner_area": ia, "gate": gate,
                    "budget_per_px": round(budget, 4)})
        tp_path, op_path = _shot(truth_dir, ours_dir, tag, name, False)
        tt_path, ot_path = _shot(truth_dir, ours_dir, tag, name, True)
        try:
            t_im = gd.load(str(tp_path)); o_im = gd.load(str(op_path))
            t_self = gd.load(str(tt_path)) if tt_path.is_file() else None
            o_self = gd.load(str(ot_path)) if ot_path.is_file() else None
        except (Exception, SystemExit) as e:  # gd.load raises SystemExit on size
            structural_angles.append(name)
            rec["error"] = f"unreadable shot ({tp_path} / {op_path}): {e}"
            structural.append(rec["error"])
            continue
        try:
            gdx, gdy, _gerr = gd.global_alignment(t_im, o_im)
        except (Exception, SystemExit) as e:
            structural_angles.append(name)
            rec["error"] = f"global alignment failed: {e}"
            continue
        rec["global_shift"] = [int(gdx), int(gdy)]
        if abs(gdx) > 24 or abs(gdy) > 24:
            structural_angles.append(name)
            rec["error"] = (f"global alignment shift ({gdx},{gdy}) beyond "
                            "24px half-cell law")
            continue
        tc = t_im[box[1]:box[3], box[0]:box[2]]
        oc = o_im[box[1]:box[3], box[0]:box[2]]
        best = gd.best_ae(tc, oc)
        sa_t = _self_ae(tc, t_self[box[1]:box[3], box[0]:box[2]]) if t_self is not None else None
        sa_o = _self_ae(oc, o_self[box[1]:box[3], box[0]:box[2]]) if o_self is not None else None
        animated = gd.animated_class(sa_t, sa_o, gate, anim_floor)
        verdict = gd.classify(best["v"] > gate, dyn, True, False, animated, False)
        rec.update({"ae": best["v"], "shift": [best["dx"], best["dy"]],
                    "luma": {"luma_norm": best["luma_norm"],
                             "luma_mode": best["luma_mode"],
                             "luma_fit": best["luma_fit"],
                             "luma_scale": best["luma_scale"]},
                    "best_ae": best, "self_ae": [sa_t, sa_o],
                    "verdict": verdict})
        if verdict == "RED":
            red_angles.append(name)
            if diff_dir:
                try:
                    dd = pathlib.Path(diff_dir); dd.mkdir(parents=True, exist_ok=True)
                    Image.fromarray(tc.astype(np.uint8)).save(dd / f"orbit-{tag}-{name}_truth.png")
                    Image.fromarray(oc.astype(np.uint8)).save(dd / f"orbit-{tag}-{name}_ours.png")
                    gd.highlight(t_im, o_im, box).save(dd / f"orbit-{tag}-{name}_highlight.png")
                except (Exception, SystemExit) as e:
                    rec["diff_error"] = str(e)
        elif verdict == "ANIMATED":
            animated_angles.append(name)

    # receipts (only with a resolved subject; missing inputs already structural)
    receipts = {}
    if eff_subject is not None and not any(
            s.startswith(("resolved missing", "ours_rcon missing", "boot_log missing"))
            for s in structural):
        try:
            receipts, r_struct = compute_receipts(
                eff_subject, state_exact, resolved, quads_dir, pack_zip,
                ours_rcon, boot_log)
            structural.extend(r_struct)
        except (Exception, SystemExit) as e:
            structural.append(f"receipt computation failed: {e}")

    false_receipts = [k for k, v in receipts.items()
                     if isinstance(v, dict) and v.get("pass") is False]
    # a quad receipt whose rows are structural (missing capture/pack) is
    # STRUCTURAL, already carried in `structural` via compute_receipts.
    if structural or structural_angles:
        verdict = "ORBIT-STRUCTURAL"
    elif false_receipts:
        verdict = "ORBIT-FALSE"
    elif red_angles:
        verdict = "ORBIT-RED"
    elif animated_angles:
        verdict = "ORBIT-ANIMATED"
    else:
        verdict = "ORBIT-GREEN"

    subj_report = None
    if eff_subject is not None:
        subj_report = {
            "tag": eff_subject["tag"], "kind": eff_subject["kind"],
            "ns": eff_subject["ns"], "page": eff_subject["page"],
            "cell": eff_subject["cell"], "state_exact": state_exact,
            "state_match": eff_subject["state_match"],
            "gate_class": eff_subject["gate_class"],
            "legit_flat": eff_subject["legit_flat"],
            "legit_reason": eff_subject["legit_reason"],
            "bbox": eff_subject["bbox"], "bbox_source": eff_subject["bbox_source"],
            "dyn": dyn,
        }
    report = {
        "subject": subj_report or {"tag": tag},
        "target": ([round(v, 6) for v in cams["front"]["target"]]
                   if "front" in cams else None),
        "radius": cams["front"]["radius"] if "front" in cams else None,
        "angles": angles_out,
        "receipts": receipts,
        "structural_errors": structural,
        "verdict": verdict,
        "red_angles": red_angles,
        "animated_angles": animated_angles,
        "structural_angles": structural_angles,
        "false_receipts": false_receipts,
    }
    return report, RC_BY_VERDICT[verdict]


# ------------------------------------------------------------------ selftest --

def _selftest():
    fails = []

    def check(name, cond):
        print(f"  {'OK' if cond else 'FAIL'}: {name}")
        if not cond:
            fails.append(name)

    # 1. camera vectors (§1.2 worked example, tolerance for rounded spec values)
    worked = {"cell": [0, -60, 9], "bbox": [1.0, 1.0, 1.0]}
    cams = {a["name"]: camera_for(worked, a) for a in ANGLES}
    def approx(v, want, tol=0.011):
        return all(abs(a - b) <= tol for a, b in zip(v, want))
    check("front eye/tp/yaw", approx(cams["front"]["eye"], (0.5, -59.5, 1.0), 1e-9)
          and approx(cams["front"]["tp"], (0.5, -61.12, 1.0), 1e-9)
          and (cams["front"]["yaw"], cams["front"]["pitch"]) == (0.0, 0.0))
    check("back yaw180", approx(cams["back"]["eye"], (0.5, -59.5, 18.0), 1e-9)
          and cams["back"]["yaw"] == 180.0)
    check("left yaw90 eye +X", approx(cams["left"]["eye"], (9.0, -59.5, 9.5), 1e-9)
          and cams["left"]["yaw"] == 90.0)
    check("right yaw270 eye -X", approx(cams["right"]["eye"], (-8.0, -59.5, 9.5), 1e-9)
          and cams["right"]["yaw"] == 270.0)
    check("top yaw45 pitch+65 (never -65)", approx(cams["top"]["eye"], (3.04, -51.80, 6.96))
          and approx((cams["top"]["yaw"], cams["top"]["pitch"]), (45.0, 65.0), 1e-9))
    check("iso yaw45 pitch+30", approx(cams["iso"]["eye"], (5.71, -55.25, 4.29))
          and approx((cams["iso"]["yaw"], cams["iso"]["pitch"]), (45.0, 30.0), 1e-9))
    # sign law: target -> centre all angles; +X left at yaw0, right at yaw180
    ok = True
    for name, cam in cams.items():
        sx, sy, zc = project_point(cam["eye"], cam["yaw"], cam["pitch"], cam["target"])
        ok = ok and abs(sx - gd.W / 2) < 1e-6 and abs(sy - gd.H / 2) < 1e-6 and zc > 0
    check("target projects to centre at every angle", ok)
    sx0, _, _ = project_point(cams["front"]["eye"], 0, 0,
                              (worked["cell"][0] + 1.5, -59.5, 9.5))
    sx180, _, _ = project_point(cams["back"]["eye"], 180, 0,
                                (worked["cell"][0] + 1.5, -59.5, 9.5))
    check("+X point left at yaw0, right at yaw180", sx0 < gd.W / 2 < sx180)
    # 9004 calibration anchor: back view stands south (z > cell) looking north
    check("9004 anchor: back eye south of cell, yaw180",
          cams["back"]["eye"][2] > 9.5 and cams["back"]["yaw"] == 180.0)

    # 2. gate pins (derivation in §6.3): budgets + one synthetic gate int
    check("budget_block ≈38.2 AE/px", round(BUDGET_BLOCK, 1) == 38.2)
    check("budget_entity ≈26.4 AE/px", round(BUDGET_ENTITY, 1) == 26.4)
    check("ref areas ≈1572 / ≈9081 px²",
          round(REF_BLOCK_AREA) == 1572 and round(REF_ENTITY_AREA) == 9081)
    g_block, _ = gate_for(2500, "block")
    g_entity, _ = gate_for(2500, "entity")
    check("gate int inner=2500 block=95425 entity=66071",
          (g_block, g_entity) == (95425, 66071))

    # 3. end-to-end synthetic subject (tempdir PNG pairs + receipts)
    import tempfile
    import zipfile as _zf
    exact = "testns:brace[flipped=true]"
    header = ("tag\tkind\tns\tpage\tx\ty\tz\tstate_match\tbbox_dx\tbbox_dy\t"
              "bbox_dz\tgate_class\tlegit_flat\tlegit_reason\tnote")

    def quad_row(pts):
        cols = ["testns:sprite", "0", "0"]
        for (x, y, z) in pts:
            cols += [f"{x:.4f}", f"{y:.4f}", f"{z:.4f}", "0.0000", "0.0000"]
        cols += ["0.000"] * 12
        return "\t".join(cols)

    corner = [quad_row([(0, 0, 0), (16, 0, 0), (16, 16, 0), (0, 16, 0)]),
              quad_row([(16, 0, 0), (16, 0, 16), (16, 16, 16), (16, 16, 0)]),
              quad_row([(0, 16, 0), (16, 16, 0), (16, 16, 16), (0, 16, 16)]),
              quad_row([(8, 8, 8)] * 4)]  # 1 zero-area of 4 -> served 3
    flat = [quad_row([(7, 7, 8), (9, 7, 8), (9, 9, 8), (7, 9, 8)]),
            quad_row([(7.5, 7.5, 8), (8.5, 7.5, 8), (8.5, 8.5, 8), (7.5, 8.5, 8)]),
            quad_row([(7, 7, 8), (8, 7, 8), (8, 9, 8), (7, 9, 8)])]

    with tempfile.TemporaryDirectory() as td:
        root = pathlib.Path(td)
        (root / "truth").mkdir(); (root / "ours").mkdir()
        (root / "quads").mkdir()
        subj_path = root / "subjects.tsv"

        def write_subjects(legit="0", reason=""):
            subj_path.write_text(
                header + "\n"
                f"selftest\tblock\ttestns\t226\t1\t-48\t9\t{exact}\t1\t1\t1\t"
                f"block\t{legit}\t{reason}\tselftest pilot\n")

        def write_fixtures(ref="c-imagine:gallery/g42", boot="good", quads=None):
            (root / "quads" / "deadbeef.tsv").write_text(
                "\n".join(quads if quads is not None else corner) + "\n")
            (root / "resolved.tsv").write_text(
                "# resolved\n"
                f"{exact}#qdeadbeef\t12345.0\t{ref}\t0\t0\tfalse\n")
            pack = root / "pack.zip"
            with _zf.ZipFile(pack, "w") as z:
                for entry in ("assets/c-imagine/models/gallery/g42.json",
                              "assets/c-imagine/models/gallery/px7.json"):
                    z.writestr(entry, json.dumps({"elements": [{"faces": {
                        "north": {"texture": "#0"}, "south": {"texture": "#0"},
                        "east": {"texture": "#0"}}}]}))
            if boot == "good":
                (root / "boot.log").write_text(
                    f"[INFO] f2v gallery: page 226 cell 1,-48,9 state={exact} "
                    "cmd=12345.0 uuid=x pin=15/15\n")
            else:
                (root / "boot.log").write_text(
                    f"[WARN] f2v gallery: no pack CMD for {exact} "
                    "— cell 1,-48,9 skipped\n")
            (root / "ours-rcon.log").write_text(
                "> cim galleryisopage testns 226\n"
                "galleryisopage testns p226 -> placed=1\n")
            (root / "receipt.txt").write_text(
                "tag=selftest\nns=testns\npage=226\nx=1\ny=-48\nz=9\n"
                f"state_exact={exact}\ndyn=0\n")

        def make_frames(mode="green"):
            subj = {"cell": [1, -48, 9], "bbox": [1.0, 1.0, 1.0]}
            for a in ANGLES:
                cam = camera_for(subj, a)
                box = crop_box(subj, cam)
                def frame(value, angle=a["name"]):
                    arr = np.full((gd.H, gd.W, 3), 120, dtype=np.int64)
                    x0, y0, x1, y1 = box
                    mx0, my0 = x0 + (x1 - x0) // 4, y0 + (y1 - y0) // 4
                    mx1, my1 = x1 - (x1 - x0) // 4, y1 - (y1 - y0) // 4
                    arr[my0:my1, mx0:mx1] = value
                    return arr
                tv, ov, tv1 = 200, 200, 200
                if mode == "red" and a["name"] == "front":
                    ov = 30
                if mode == "anim" and a["name"] == "front":
                    ov, tv1 = 40, 80
                for d, v, suf in ((root / "truth", tv, ""), (root / "ours", ov, ""),
                                  (root / "truth", tv1, "-t1"),
                                  (root / "ours", ov, "-t1")):
                    Image.fromarray(frame(v).astype(np.uint8)).save(
                        d / f"orbit-selftest-{a['name']}{suf}.png")

        def run_join():
            return join_subject(
                str(subj_path), "selftest", str(root / "truth"),
                str(root / "ours"), str(root / "resolved.tsv"),
                str(root / "quads"), str(root / "pack.zip"),
                str(root / "ours-rcon.log"), str(root / "boot.log"),
                str(root / "receipt.txt"))

        write_subjects(); write_fixtures(); make_frames("green")
        rep, rc = run_join()
        check("synthetic identical -> ORBIT-GREEN rc0",
              rc == 0 and rep["verdict"] == "ORBIT-GREEN"
              and all(r["pass"] for r in rep["receipts"].values()))
        make_frames("red")
        rep, rc = run_join()
        check("one angle shifted -> ORBIT-RED rc2 naming front",
              rc == 2 and rep["verdict"] == "ORBIT-RED" and rep["red_angles"] == ["front"])
        make_frames("anim")
        rep, rc = run_join()
        check("truth t1 differs, ours static -> ORBIT-ANIMATED rc2",
              rc == 2 and rep["verdict"] == "ORBIT-ANIMATED"
              and rep["animated_angles"] == ["front"])
        make_frames("green")
        write_fixtures(ref="c-imagine:gallery/px7")
        rep, rc = run_join()
        check("px7 ref -> ORBIT-FALSE rc2", rc == 2 and rep["verdict"] == "ORBIT-FALSE")
        write_fixtures(boot="nocmd")
        rep, rc = run_join()
        check("bootlog no-CMD warning -> ORBIT-FALSE rc2",
              rc == 2 and rep["verdict"] == "ORBIT-FALSE")
        # facet variants at the receipt level (no image re-join needed)
        subj0 = load_subjects(str(subj_path))[0]
        write_fixtures(quads=flat)
        recs, structs = compute_receipts(
            subj0, exact, str(root / "resolved.tsv"), str(root / "quads"),
            str(root / "pack.zip"), str(root / "ours-rcon.log"),
            str(root / "boot.log"))
        check("flat 1-normal capture, no declaration -> facet FALSE",
              recs["facet"]["pass"] is False and not structs)
        subj_flat = dict(subj0); subj_flat["legit_flat"] = True
        subj_flat["legit_reason"] = "selftest flat plaque"
        recs, structs = compute_receipts(
            subj_flat, exact, str(root / "resolved.tsv"), str(root / "quads"),
            str(root / "pack.zip"), str(root / "ours-rcon.log"),
            str(root / "boot.log"))
        check("flat capture + LEGIT-FLAT declaration -> facet pass (waived)",
              recs["facet"]["pass"] is True and recs["facet"]["waived"] is True)

    print(f"orbit-diff selftest {'ALL OK' if not fails else 'FAILED: ' + str(fails)}")
    return not fails


# ---------------------------------------------------------------------- main --

class _Parser(argparse.ArgumentParser):
    """§6.1 exit law: usage errors exit 1 (argparse's default 2 would
    collide with the measured-data code)."""

    def error(self, message):
        self.print_usage(sys.stderr)
        print(f"{self.prog}: error: {message}", file=sys.stderr)
        sys.exit(1)


def main(argv=None):
    argv = list(sys.argv[1:] if argv is None else argv)
    if "--selftest" in argv:
        return 0 if _selftest() else 1
    ap = _Parser(description="O6 orbit join (agent-110 pilot)")
    sub = ap.add_subparsers(dest="cmd", required=True, parser_class=_Parser)
    pc = sub.add_parser("cameras")
    pc.add_argument("--subjects", required=True)
    pc.add_argument("--kind", default=None)
    pc.add_argument("--tag", default=None)
    pj = sub.add_parser("join")
    pj.add_argument("--subjects", required=True)
    pj.add_argument("--tag", required=True)
    pj.add_argument("--truth-dir", required=True)
    pj.add_argument("--ours-dir", required=True)
    pj.add_argument("--resolved", required=True)
    pj.add_argument("--quads-dir", required=True)
    pj.add_argument("--pack-zip", required=True)
    pj.add_argument("--ours-rcon", required=True)
    pj.add_argument("--boot-log", required=True)
    pj.add_argument("--subject-receipt", required=True)
    pj.add_argument("--diff-dir", default=None)
    pj.add_argument("--anim-floor", type=int, default=1000)
    pj.add_argument("--out", required=True)
    args = ap.parse_args(argv)

    if args.cmd == "cameras":
        try:
            subjects = load_subjects(args.subjects)
            rows = cameras_rows(subjects, kind=args.kind, tag=args.tag)
        except SubjectError as e:
            print(f"orbit-diff cameras: {e}", file=sys.stderr)
            return 1
        print(CAMERAS_HEADER)
        for r in rows:
            print(r)
        return 0

    # join
    out_path = pathlib.Path(args.out)
    if out_path.name.startswith("join-"):
        print("orbit-diff join: --out must be orbit-<tag>.json, never "
              "join-*.json (flip-report census invisibility law)",
              file=sys.stderr)
        return 1
    try:
        report, rc = join_subject(
            args.subjects, args.tag, args.truth_dir, args.ours_dir,
            args.resolved, args.quads_dir, args.pack_zip, args.ours_rcon,
            args.boot_log, args.subject_receipt, diff_dir=args.diff_dir,
            anim_floor=args.anim_floor)
    except (OSError, ValueError) as e:
        # setup/IO failure with no reportable subject: still try to write
        report = {"subject": {"tag": args.tag}, "verdict": "ORBIT-STRUCTURAL",
                  "structural_errors": [str(e)], "angles": [], "receipts": {}}
        rc = 3
    try:
        out_path.parent.mkdir(parents=True, exist_ok=True)
        out_path.write_text(json.dumps(report, indent=1, sort_keys=True) + "\n",
                            encoding="utf-8")
    except OSError as e:
        print(f"orbit-diff join: cannot write --out {args.out}: {e}",
              file=sys.stderr)
        return 1
    print(f"orbit-diff: {report.get('verdict')} tag={args.tag} "
          f"red={report.get('red_angles')} animated={report.get('animated_angles')} "
          f"structural={report.get('structural_angles')} "
          f"false_receipts={report.get('false_receipts')} -> {args.out}")
    return rc


if __name__ == "__main__":
    sys.exit(main())
