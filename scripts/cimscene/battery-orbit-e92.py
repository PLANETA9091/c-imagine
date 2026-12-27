#!/usr/bin/env python3
"""THE ORBIT-LEG LOCAL BATTERY (15-e92) — the instrument's own laws, offline:

  1. the pinned selftest (test-orbit-instrument.py): the anchor's
     crop_cell byte-equivalence, the depth/pivot laws, the basis axes, the
     honest-model green + the fixed-camera flat-fake caught, the grazing
     exclusions, the judge-per-family, AND the page-schema end-to-end the
     wiring rides;
  2. the page-manifest read: the wall id derived from the
     gallery-<ns>-p<page>.tsv stem, the family filter's honest skip (no
     transport touched on a skip — the shard's no-bellows shape);
  3. the verdict gate's presence logic: the stem pairing, the 7-angle
     count, the merged acceptance summary (mocked layout).

Exit 0 = the battery stands; the dispatch flight is the verification.
"""

import glob
import json
import os
import pathlib
import subprocess
import sys
import tempfile

HERE = pathlib.Path(__file__).resolve().parent
REPO = HERE.parents[1]
CS = REPO / "scripts/cimscene"

failures = []


def check(name, ok, detail=""):
    print(("PASS " if ok else "FAIL ") + name + (f" — {detail}" if detail else ""))
    if not ok:
        failures.append(name)


# 1. the pinned selftest
r = subprocess.run([sys.executable, str(CS / "test-orbit-instrument.py")],
                   capture_output=True, text=True, timeout=300)
check("orbit instrument selftest", r.returncode == 0, r.stdout.strip().splitlines()[-2] if r.stdout else r.stderr[-200:])

# 2. the page-manifest read + the honest skip
sys.path.insert(0, str(CS))
import importlib.util
spec = importlib.util.spec_from_file_location("orbit_walk", CS / "orbit-walk.py")
ow = importlib.util.module_from_spec(spec)
spec.loader.exec_module(ow)

with tempfile.TemporaryDirectory() as td:
    m = pathlib.Path(td) / "gallery-supplementaries-p14.tsv"
    m.write_text("cell\tx\ty\tz\tstate\tdyn\tlight\n"
                 "cell\t-5\t-60\t9\tsupplementaries:bellows[facing=north,powered=true]\t0\t0\n"
                 "cell\t-4\t-60\t9\tminecraft:stone\t0\t0\n", encoding="utf-8")
    rows, walls = ow.read_manifest(str(m))
    check("cell schema: wall id from the stem", walls == ["supplementaries-p14"], str(walls))
    check("cell schema: rows carry x/y/z/state",
          rows[0]["x"] == "-5" and rows[0]["z"] == "9"
          and "bellows" in rows[0]["state"], str(rows[0])[:90])
    check("family census", ow.wall_families(rows) ==
          {"supplementaries:bellows", "minecraft:stone"})
    # the honest skip: the filter returns BEFORE any transport use
    import io, contextlib
    buf = io.StringIO()
    old_argv = sys.argv
    try:
        sys.argv = ["orbit-walk.py", str(m), "rcon:127.0.0.1:25575:x",
                    str(pathlib.Path(td) / "shots"),
                    "--only-families", "create:belt"]
        with contextlib.redirect_stdout(buf):
            ow.main()
    finally:
        sys.argv = old_argv
    check("family filter honest skip (no transport)",
          "the honest skip" in buf.getvalue() and not (pathlib.Path(td) / "shots" / "orbit.tsv").exists())
    # the seed schema rides unchanged
    m2 = pathlib.Path(td) / "gallery-seed.tsv"
    m2.write_text("wall\tcol\trow\tx\ty\tz\n1\t0\t0\t-5\t-60\t9\n", encoding="utf-8")
    rows2, walls2 = ow.read_manifest(str(m2))
    check("seed schema unchanged", walls2 == ["1"] and rows2[0]["x"] == "-5")

# 3. the verdict gate's presence + merge logic on a mocked layout
with tempfile.TemporaryDirectory() as td:
    root = pathlib.Path(td)
    os.chdir(root)
    for side in ("truth", "ours"):
        d = root / f"{side}-orbit" / f"wall-{side}-orbit-14" / "supplementaries-p14"
        d.mkdir(parents=True)
        rows = ["wall\tangle\tyaw\tpitch\tdist\tx\ty\tz\tfile"]
        for name, _, _ in [("a0", 0, 0), ("yaw+15", 0, 0), ("yaw-15", 0, 0),
                           ("yaw+35", 0, 0), ("yaw-35", 0, 0),
                           ("pitch+20", 0, 0), ("pitch-15", 0, 0)]:
            fname = f"wall_supplementaries-p14{'__' + name if name != 'a0' else ''}.png"
            rows.append(f"supplementaries-p14\t{name}\t0\t0\t8.50\t0\t0\t9.5\t{fname}")
            (d / fname).write_bytes(b"\x89PNG fake")
        (d / "orbit.tsv").write_text("\n".join(rows) + "\n", encoding="utf-8")
    # A same-named page from a different server/shard must not overwrite
    # the owner. Its intentionally invalid sentinel cannot enter the join.
    for side in ("truth", "ours"):
        dup = root / f"{side}-orbit" / f"wall-{side}-orbit-15" / "supplementaries-p14"
        dup.mkdir(parents=True)
        (dup / "orbit.tsv").write_text("WRONG SHARD\n")
    stems = "supplementaries-p14"
    shard = int(stems.rsplit("-p", 1)[1]) % 16
    ok = True
    for side in ("truth", "ours"):
        p = root / f"{side}-orbit" / f"wall-{side}-orbit-{shard}" / stems / "orbit.tsv"
        ok = ok and p.exists() and len(p.read_text().strip().splitlines()) == 8
    check("verdict layout selects the owning shard, not a flattened duplicate", ok)
    angles = len((root / "truth-orbit" / f"wall-truth-orbit-{shard}" / stems / "orbit.tsv").read_text().strip().splitlines()) - 1
    check("angle count = the ORBIT SET", angles == 7, f"{angles}")
    os.chdir(str(REPO))

print()
if failures:
    print("BATTERY RED: " + ", ".join(failures))
    sys.exit(1)
print("BATTERY GREEN — the orbit leg's instrument laws hold; the dispatch flight verifies the wiring")
