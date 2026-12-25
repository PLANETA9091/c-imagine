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
    i = 0
    while i < len(argv):
        if argv[i] == "--wall":
            wall_arg = argv[i + 1]
            i += 2
        elif argv[i] == "--only-families":
            only_families = {f.strip() for f in argv[i + 1].split(",") if f.strip()}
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
        # the orbit pivots on the JOIN's own camera pivot: (CAM_X, EYE_Y,
        # wall plane). The wall plane z rides the cells' face plane
        # (block z + 0.5) — the depth the join models as DIST.
        z = max(float(r["z"]) for r in wr) + 0.5
        return CAM_X, EYE_Y, z

    def orbit_positions(w):
        c = wall_center(w)
        return [(name, yaw, pitch, camera_position(c, yaw, pitch))
                for name, yaw, pitch in ORBIT_SET]

    def move(x, y, z, yaw, pitch):
        cmd = f"tp {player} {x:.2f} {y:.2f} {z:.2f} {yaw:.1f} {pitch:.1f}"
        if transport.startswith("rcon:"):
            _, host, port, pw = transport.split(":")
            resp = rcon_cmd(host, int(port), pw, cmd)
            line = resp.strip().splitlines()[-1] if resp.strip() else "?"
            print(f"{player}: {cmd} -> {line}")
            if "Teleported" not in line:
                raise RuntimeError(f"tp failed for {player!r}: {line}")
        else:
            with open(transport[5:], "w") as f:
                f.write(cmd + "\n")

    # SPECTATOR + WARM-UP: the standing gallery-walk laws verbatim — a
    # survival viewer falls below the contract eye band; the FIRST teleport
    # of a session is eaten by the terrain-download barrier (pass 1
    # teleports only, pass 2 shoots).
    if transport.startswith("rcon:"):
        _, host, port, pw = transport.split(":")
        rcon_cmd(host, int(port), pw, f"gamemode spectator {player}")
    vtools = os.environ.get("CIM_VTOOLS", "vtools")
    plan = [(w,) + ang for w in walls for ang in orbit_positions(w)]
    for w, name, yaw, pitch, (x, y, z) in plan:
        move(x, y, z, yaw, pitch)
        time.sleep(0.2)
    orbit_rows = ["wall\tangle\tyaw\tpitch\tdist\tx\ty\tz\tfile"]
    for w, name, yaw, pitch, (x, y, z) in plan:
        move(x, y, z, yaw, pitch)
        time.sleep(SETTLE)
        fname = f"wall_{w}.png" if name == "a0" else f"wall_{w}__{name}.png"
        out = os.path.join(shots, fname)
        subprocess.run(["java", "-cp", vtools, "Shot", out], check=True)
        # the orbit manifest rides the teleported positions too: the join
        # projects from THESE, never from its own re-derivation
        orbit_rows.append(f"{w}\t{name}\t{yaw:.1f}\t{pitch:.1f}\t{DIST:.2f}"
                          f"\t{x:.3f}\t{y:.3f}\t{z:.3f}\t{fname}")
    with open(os.path.join(shots, "orbit.tsv"), "w", encoding="utf-8") as f:
        f.write("\n".join(orbit_rows) + "\n")
    print(f"orbit-walk: {len(walls)} walls x {len(ORBIT_SET)} angles into {shots}")


if __name__ == "__main__":
    main()
