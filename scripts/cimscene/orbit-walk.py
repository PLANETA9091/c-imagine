#!/usr/bin/env python3
"""Orbit walk — the SAME wall shot from the ORBIT SET of angles (15-e58 leg b).

The owner directive (AGENTS.md, 2026-12-14) made acceptance for a rebuilt
lane = the same served model judged from MULTIPLE angles, never one fixed
camera. This walk rides the standing gallery-walk contract (transport,
settle, spectator, the warm-up double-pass law, the Robot shot tool) and
extends it with the ORBIT SET: per wall, the camera visits every orbit
angle around the wall's center — the anchor angle FIRST at the standard
wall_<n>.png name (the standing join keeps reading it byte-identically).

The orbit set (the named law — never per-run improvisation):
  a0        yaw 0    pitch 0   the anchor: the join contract camera
  yaw+15    yaw 15   pitch 0   the narrow yaw sweep (west)
  yaw-15    yaw -15  pitch 0   the narrow yaw sweep (east)
  yaw+35    yaw 35   pitch 0   the wide yaw sweep
  yaw-35    yaw -35  pitch 0   the wide yaw sweep
  pitch+20  yaw 0    pitch 20  the camera raised, looking down (MC pitch +)
  pitch-15  yaw 0    pitch -15 the camera lowered, looking up (MC pitch -)
Every angle rides the join's own depth: the camera sits at the wall plane's
z minus the gallery-diff DIST (8.5), centered at the join's CAM_X/EYE_Y —
so the anchor shot reproduces crop_cell's geometry exactly and every other
angle is the SAME geometry rotated (orbit-join projects per angle).

Camera position math (the MC convention the tp command speaks):
  forward = (-sin(yaw)cos(pitch), -sin(pitch), cos(yaw)cos(pitch))
  pos = center - DIST * forward(yaw, pitch)
with center = (CAM_X, EYE_Y, wall_z). At the anchor this is exactly the
standing walk's vantage law (yaw 0 pitch 0, the wall 8.5 ahead).

Usage:
  orbit-walk.py <gallery.tsv> <transport> <shots-dir> [player]
  transport = fifo:/path/to/pipe | rcon:host:port:password   (rcon preferred
  — the same law gallery-walk.py rides: the fifo tail dies on EOF)
Env: DISPLAY must point at the Xvfb session running the viewer client.
Output: <shots-dir>/wall_<n>.png (anchor) + wall_<n>__<angle>.png and
<shots-dir>/orbit.tsv (wall, angle, yaw, pitch, dist, file) — the manifest
orbit-join.py reads.
"""

import csv
import hashlib
import json
import pathlib
import re
import math
import os
import subprocess
import sys
import time

HERE = os.path.dirname(os.path.abspath(__file__))

# The join contract's own camera constants (gallery-diff.py — mirrored here
# so the walk teleports to the positions the join projects).
CAM_X = 0.5
EYE_Y = -58.38
DIST = 8.5
SETTLE = 10.0
EYE_HEIGHT = 1.62  # standing/spectator contract: tp Y is FEET, not eye Y

ORBIT_SET = [
    ("a0", 0.0, 0.0),
    ("yaw+15", 15.0, 0.0),
    ("yaw-15", -15.0, 0.0),
    ("yaw+35", 35.0, 0.0),
    ("yaw-35", -35.0, 0.0),
    ("pitch+20", 0.0, 20.0),
    ("pitch-15", 0.0, -15.0),
]


def forward(yaw_deg, pitch_deg):
    """The MC look vector (yaw 0 = south +Z, pitch + = down)."""
    yaw = math.radians(yaw_deg)
    pitch = math.radians(pitch_deg)
    return (-math.sin(yaw) * math.cos(pitch),
            -math.sin(pitch),
            math.cos(yaw) * math.cos(pitch))


def camera_position(center, yaw, pitch, dist=DIST):
    fx, fy, fz = forward(yaw, pitch)
    return (center[0] - dist * fx, center[1] - dist * fy, center[2] - dist * fz)


def teleport_pose(eye, yaw, pitch):
    """The actual command-rounded feet position and corresponding eye."""
    x, y, z = (float(f"{v:.2f}") for v in (eye[0], eye[1] - EYE_HEIGHT, eye[2]))
    return (x, y, z, float(f"{yaw:.1f}"), float(f"{pitch:.1f}")), (x, y + EYE_HEIGHT, z)


def orbit_pivot(rows, mode="legacy"):
    """Same physical orbit radius, with either the historical anchor or
    the page's actual bounding-box center. Centering avoids off-frame
    cells without shrinking models, changing FOV or changing the gate."""
    z = max(float(r["z"]) for r in rows) + 0.5
    if mode == "legacy":
        return CAM_X, EYE_Y, z
    if mode != "page-center":
        raise ValueError(f"unknown orbit pivot mode {mode}")
    xs = [float(r["x"]) + 0.5 for r in rows]
    ys = [float(r["y"]) + 0.5 for r in rows]
    return (min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2, z


def sha(path):
    return hashlib.sha256(pathlib.Path(path).read_bytes()).hexdigest()


def stage_page(manifest, stack, send, *, timeout=60, wait=time.sleep):
    """Materialize the specified page in the actual stack, never just aim at
    the shared wall left behind by a previous gallery command."""
    manifest = pathlib.Path(manifest)
    match = re.fullmatch(r"gallery-([a-z0-9_]+)-p([0-9]+)\.tsv", manifest.name)
    if not match:
        raise ValueError(f"stage requires a named gallery page: {manifest.name}")
    ns, p = match.group(1), int(match.group(2))
    before = sha(manifest)
    rows, _ = read_manifest(str(manifest))
    if stack == "truth":
        done = manifest.with_suffix(".done")
        exhausted = manifest.with_suffix(".exhausted")
        def marker(path):
            return path.read_text().strip() if path.exists() else None
        old_done, old_exhausted = marker(done), marker(exhausted)
        send("cimscene cleanup-assemblies")
        send("kill @e[type=!player]")
        command = f"cimscene gallery page {ns} {p}"
        response = send(command)
        deadline = time.monotonic() + timeout
        new_done = marker(done)
        while new_done is None or new_done == old_done:
            if marker(exhausted) != old_exhausted:
                raise RuntimeError(f"{manifest.name}: page unexpectedly exhausted")
            if time.monotonic() >= deadline:
                raise RuntimeError(f"{manifest.name}: no fresh truth done marker")
            wait(.05)
            new_done = marker(done)
        proof = {"fresh_done": new_done, "previous_done": old_done}
    elif stack == "ours":
        send("kill @e[type=!player]")
        send("cim galleryclear")
        command = f"cim gallerypage {ns} {p}"
        response = send(command)
        marker = re.search(rf"gallerypage {re.escape(ns)} p{p} -> placed=(\d+) represented=(\d+) expected=(\d+)\b", response)
        if not marker:
            raise RuntimeError(f"{manifest.name}: no matching ours placed marker")
        placed, represented, expected = map(int, marker.groups())
        if represented != len(rows) or expected != len(rows):
            raise RuntimeError(f"{manifest.name}: incomplete page placement ({represented}/{len(rows)} cells)")
        proof = {"placed": placed, "represented": represented, "expected": expected}
    else:
        raise ValueError(f"unknown stack: {stack}")
    after = sha(manifest)
    if before != after:
        raise RuntimeError(f"{manifest.name}: regenerated page differs from the selected manifest")
    online = send("list")
    if "cimviewer" not in online:
        raise RuntimeError(f"{manifest.name}: viewer is not online")
    send(f"{'cimscene' if stack == 'truth' else 'cim'} lightpoke 0 0")
    return {"schema": "orbit-scene-receipt-v3", "stack": stack,
            "wall": f"{ns}-p{p}", "manifest_sha256": after,
            "manifest_cells": len(rows), "command": command, "proof": proof}


def rcon_cmd(host, port, pw, cmd):
    out = subprocess.run(
        [sys.executable, os.path.join(HERE, "rcon.py"), host, str(port), pw, cmd],
        capture_output=True, text=True, timeout=30)
    if out.returncode != 0:
        raise RuntimeError(f"rcon {cmd!r} failed: {out.stderr.strip()}")
    return out.stdout


def read_manifest(manifest_path, wall_override=None):
    """The manifest rows, both schemas, keyed per wall (15-e92).

    The seed-era schema the e58 instrument was written against:
      wall\tcol\trow\tx\ty\tz\t[state...] — DictReader columns.
    The standing wall walk's page manifest (the schema the shards write
    today, settleBlockPage's own TSV):
      cell\tx\ty\tz\tstate\tdyn\tlight — one page = ONE wall, the wall id
      named by --wall (or derived from the gallery-<ns>-p<page>.tsv stem),
      the col/row the join derives from x/y per the standing crop law
      ((x - GALLERY_X0) // PITCH — gallery-diff.py's own parse).
    Returns (rows, walls): rows = dicts with x/y/z/state, walls = the ids.
    """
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
        # gallery-<ns>-p<page>[.light ...]: the page stem IS the wall id
        wall = stem[8:] if stem.startswith("gallery-") else stem
    rows = []
    for line in rest.splitlines():
        parts = line.split("\t")
        if not line or parts[0] != "cell":
            continue
        if len(parts) < 5:
            continue
        rows.append({"wall": wall, "x": parts[1], "y": parts[2],
                     "z": parts[3], "state": parts[4]})
    if not rows:
        raise SystemExit(f"manifest {manifest_path}: no cell rows")
    return rows, [wall]


def wall_families(rows):
    """The state rows' ns:block family prefixes (the measured-spelling law —
    the state column's own spelling, the property list stripped)."""
    out = set()
    for r in rows:
        st = r.get("state") or ""
        if ":" in st:
            ns, rest = st.split(":", 1)
            out.add(ns + ":" + rest.split("[", 1)[0])
    return out


def main():
    if len(sys.argv) < 4:
        raise SystemExit("usage: orbit-walk.py <gallery.tsv> <fifo|rcon:h:p:pw> "
                         "<shots-dir> [player] [--wall ID] [--only-families ns:block,...]")
    argv = sys.argv[1:]
    pos = []
    wall_arg = None
    only_families = set()
    stack = None
    pivot = "legacy"
    i = 0
    while i < len(argv):
        if argv[i] == "--wall":
            wall_arg = argv[i + 1]
            i += 2
        elif argv[i] == "--only-families":
            only_families = {f.strip() for f in argv[i + 1].split(",") if f.strip()}
            i += 2
        elif argv[i] == "--stack":
            stack = argv[i + 1]
            i += 2
        elif argv[i] == "--pivot":
            pivot = argv[i + 1]
            if pivot not in ("legacy", "page-center"):
                raise SystemExit("invalid --pivot (legacy or page-center)")
            i += 2
        else:
            pos.append(argv[i])
            i += 1
    if len(pos) < 3:
        raise SystemExit("usage: orbit-walk.py <gallery.tsv> <fifo|rcon:h:p:pw> "
                         "<shots-dir> [player] [--wall ID] [--only-families ns:block,...]")
    manifest, transport, shots = pos[0], pos[1], pos[2]
    player = pos[3] if len(pos) > 3 else "cimviewer"
    os.makedirs(shots, exist_ok=True)

    rows, walls = read_manifest(manifest, wall_arg)
    if only_families:
        fams = wall_families(rows)
        if not (fams & only_families):
            print(f"orbit-walk: no {sorted(only_families)} row(s) in {manifest} "
                  f"(families: {sorted(fams)}) — the honest skip")
            return
    if not walls:
        raise SystemExit("manifest has no cells")

    def wall_center(w):
        wr = [r for r in rows if str(r["wall"]) == str(w)]
        return orbit_pivot(wr, pivot)

    def orbit_positions(w):
        c = wall_center(w)
        return [(name, yaw, pitch, camera_position(c, yaw, pitch))
                for name, yaw, pitch in ORBIT_SET]

    def send(cmd):
        if not transport.startswith("rcon:"):
            raise RuntimeError("verified page staging requires RCON")
        _, host, port, pw = transport.split(":", 3)
        return rcon_cmd(host, int(port), pw, cmd)

    def move(x, y, z, yaw, pitch):
        feet, eye = teleport_pose((x, y, z), yaw, pitch)
        cmd = f"tp {player} {feet[0]:.2f} {feet[1]:.2f} {feet[2]:.2f} {feet[3]:.1f} {feet[4]:.1f}"
        if transport.startswith("rcon:"):
            resp = send(cmd)
            line = resp.strip().splitlines()[-1] if resp.strip() else "?"
            print(f"{player}: {cmd} -> {line}")
            if "Teleported" not in line:
                raise RuntimeError(f"tp failed for {player!r}: {line}")
        else:
            with open(transport[5:], "w") as f:
                f.write(cmd + "\n")
        return eye

    # SPECTATOR + WARM-UP: the standing gallery-walk laws verbatim — a
    # survival viewer falls below the contract eye band; the FIRST teleport
    # of a session is eaten by the terrain-download barrier (pass 1
    # teleports only, pass 2 shoots).
    if transport.startswith("rcon:"):
        _, host, port, pw = transport.split(":")
        rcon_cmd(host, int(port), pw, f"gamemode spectator {player}")
    receipt_path = pathlib.Path(shots) / "scene-receipt.json"
    receipt_path.unlink(missing_ok=True)
    receipt = None
    if stack:
        if len(walls) != 1:
            raise RuntimeError("one materialized page per verified orbit capture")
        receipt = stage_page(manifest, stack, send)
        if receipt["wall"] != walls[0]:
            raise RuntimeError("materialized page and orbit wall differ")
        receipt["frames"] = {}
        receipt["pivot_mode"] = pivot
        time.sleep(2.)
    vtools = os.environ.get("CIM_VTOOLS", "vtools")
    plan = [(w,) + ang for w in walls for ang in orbit_positions(w)]
    for w, name, yaw, pitch, (x, y, z) in plan:
        move(x, y, z, yaw, pitch)
        time.sleep(0.2)
    orbit_rows = ["wall\tangle\tyaw\tpitch\tdist\tx\ty\tz\tfile"]
    for w, name, yaw, pitch, (x, y, z) in plan:
        eye = move(x, y, z, yaw, pitch)
        time.sleep(SETTLE)
        fname = f"wall_{w}.png" if name == "a0" else f"wall_{w}__{name}.png"
        out = os.path.join(shots, fname)
        if stack:
            # The normal gallery overlay guard must also protect orbit frames.
            root = pathlib.Path(HERE).parents[1]
            subprocess.run(["bash", str(root / "scripts/visual/world-shot.sh"),
                            os.path.abspath(out)], cwd=root, check=True)
            receipt["frames"][name] = {"filename": fname, "sha256": sha(out)}
        else:
            subprocess.run(["java", "-cp", vtools, "Shot", out], check=True)
        orbit_rows.append(f"{w}\t{name}\t{yaw:.1f}\t{pitch:.1f}\t{DIST:.2f}"
                          f"\t{eye[0]:.3f}\t{eye[1]:.3f}\t{eye[2]:.3f}\t{fname}")
    with open(os.path.join(shots, "orbit.tsv"), "w", encoding="utf-8") as f:
        f.write("\n".join(orbit_rows) + "\n")
    if receipt is not None:
        if sha(manifest) != receipt["manifest_sha256"]:
            raise RuntimeError("scene manifest drifted during orbit")
        receipt_path.write_text(json.dumps(receipt, sort_keys=True, indent=2) + "\n")
    print(f"orbit-walk: {len(walls)} walls x {len(ORBIT_SET)} angles into {shots}")


if __name__ == "__main__":
    main()
