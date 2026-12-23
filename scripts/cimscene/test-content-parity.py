#!/usr/bin/env python3
"""The content-parity instrument selftests: census-diff's --registry filter,
contract-diff's three contract shapes (collision / occlusion / entity
construct) and both flip modes. The fixtures are synthetic TSVs — the join
must be exact, never invented (the census-diff law).
"""
import os
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = tempfile.mkdtemp(prefix="content-parity-test-")
FAILURES = []


def run(cmd):
    return subprocess.run([sys.executable] + cmd, capture_output=True, text=True)


def write(name, text):
    p = os.path.join(ROOT, name)
    with open(p, "w", encoding="utf-8") as fh:
        fh.write(text)
    return p


def check(name, cond, detail=""):
    if cond:
        print(f"PASS {name}")
    else:
        FAILURES.append(name)
        print(f"FAIL {name} {detail}")


# ---------------------------------------------------------------- census-diff
main_counts = "registry\tnamespace\tcount\nblock\tcreate\t643\nitem\tcreate\t800\n"
alt_counts = "registry\tnamespace\tcount\nblock\tcreate\t643\nblock\tjade\t0\nitem\tcreate\t799\n"
main_entries = ("registry\tnamespace\tid\nblock\tcreate\tcogwheel\n"
                "item\tcreate\twrench\n")
alt_entries = ("registry\tnamespace\tid\nblock\tcreate\tcogwheel\n"
               "item\tcreate\twrench\nitem\tjade\tnoop\n")
T = write("truth.tsv", main_counts)
L = write("layer.tsv", alt_counts)
TE = write("truth-entries.tsv", main_entries)
LE = write("layer-entries.tsv", alt_entries)

r = run([os.path.join(HERE, "census-diff.py"), T, L])
check("census-diff legacy invocation reds on the delta", r.returncode == 1
      and "CENSUS PARITY: RED" in r.stdout, r.stdout + r.stderr)
# the green scoped case: block rows IDENTICAL (item carries the delta)
Tb = write("truth-blocks.tsv", "registry\tnamespace\tcount\nblock\tcreate\t643\nitem\tcreate\t800\n")
Lb = write("layer-blocks.tsv", "registry\tnamespace\tcount\nblock\tcreate\t643\nitem\tcreate\t799\n")
r = run([os.path.join(HERE, "census-diff.py"), "--registry", "block", Tb, Lb])
check("census-diff --registry block greens identical block rows", r.returncode == 0
      and "CENSUS PARITY: GREEN" in r.stdout
      and "item" not in r.stdout, r.stdout + r.stderr)
Te = write("truth-entries.tsv", main_entries)
Le = write("layer-entries.tsv", alt_entries)
r = run([os.path.join(HERE, "census-diff.py"), "--registry", "block",
         Tb, Lb, Te, Le])
check("census-diff --registry scopes the entry join too", r.returncode == 0
      and "SET-OK\tblock" in r.stdout
      and "jade" not in r.stdout, r.stdout + r.stderr)
r = run([os.path.join(HERE, "census-diff.py"), "--registry", "sound", T, L])
check("census-diff --registry sound names the absence honestly", r.returncode == 0
      and "absent from BOTH stacks" in r.stdout
      and "CENSUS PARITY: GREEN" in r.stdout, r.stdout + r.stderr)

# ------------------------------------------------------------- contract-diff
collision_t = ("namespace\tblock\tstate\tboxes\n"
               "create\tcogwheel\tcogwheel[axis=x]\t0.0,0.0,0.0,1.0,1.0,1.0\n"
               "create\trope\trope[vertical=true]\t0.25,0.0,0.25,0.75,1.0,0.75\n"
               "minecraft\tair\tair\t\n")
collision_l = ("namespace\tblock\tstate\tboxes\n"
               "create\tcogwheel\tcogwheel[axis=x]\t0.0,0.0,0.0,1.0,1.0,1.0\n"
               "create\trope\trope[vertical=true]\t0.25,0.0,0.25,0.75,1.0,0.75\n"
               "minecraft\tair\tair\t\n")
CT = write("collision-truth.tsv", collision_t)
CL = write("collision-layer.tsv", collision_l)

CD = os.path.join(HERE, "contract-diff.py")
r = run([CD, "--key-cols", "3", "--mode", "gate", CT, CL])
check("contract-diff gate greens identical collision rows", r.returncode == 0
      and "CONTRACT PARITY: GREEN" in r.stdout, r.stdout + r.stderr)

collision_bad = collision_l.replace("0.25,0.0,0.25,0.75,1.0,0.75",
                                    "0.0,0.0,0.0,1.0,1.0,1.0")
CB = write("collision-bad.tsv", collision_bad)
r = run([CD, "--key-cols", "3", "--mode", "gate", CT, CB])
check("contract-diff gate reds on a payload delta", r.returncode == 1
      and "CONTRACT PARITY: RED" in r.stdout
      and "PAYLOAD-DELTA" in r.stdout, r.stdout + r.stderr)
r = run([CD, "--key-cols", "3", "--mode", "report", CT, CB])
check("contract-diff report names the gap and exits 0", r.returncode == 0
      and "CONTRACT PARITY: REPORT" in r.stdout
      and "PAYLOAD-DELTA" in r.stdout, r.stdout + r.stderr)

occ_t = ("namespace\tblock\tstate\trenderShape\tcanOcclude\tlightBlock\tskylightDown\t"
         "solidRender\tviewBlocking\tfluid\n"
         "biomesoplenty\twillow_vine\twillow_vine[north=true]\tMODEL\tFalse\t0\tTrue\tFalse\tFalse\tnone\n")
occ_l = occ_t.replace("MODEL\tFalse\t0\tTrue", "MODEL\tTrue\t1\tTrue")
OT = write("occ-truth.tsv", occ_t)
OL = write("occ-layer.tsv", occ_l)
r = run([CD, "--key-cols", "3", "--mode", "report", OT, OL])
check("contract-diff joins the occlusion contract column-wise", r.returncode == 0
      and "PAYLOAD-DELTA" in r.stdout
      and "willow_vine" in r.stdout, r.stdout + r.stderr)

ent_t = ("namespace\tentity\tresult\n"
         "create\tpotato_projectile\tok\n"
         "minecraft\tplayer\tnull\n"
         "mekanism\tballoon\tfailed:NoClassDefFoundError\n")
ent_l = ent_t.replace("failed:NoClassDefFoundError", "ok")
ET = write("ent-truth.tsv", ent_t)
EL = write("ent-layer.tsv", ent_l)
r = run([CD, "--key-cols", "2", "--mode", "gate", ET, EL])
check("contract-diff entity-construct keys 2 cols and reds on failure drift",
      r.returncode == 1 and "PAYLOAD-DELTA" in r.stdout
      and "balloon" in r.stdout, r.stdout + r.stderr)

r = run([CD, "--key-cols", "3", "--mode", "gate", CT, os.path.join(ROOT, "absent.tsv")])
check("contract-diff missing file fails loudly", r.returncode != 0
      and "absent" in (r.stderr + r.stdout).lower(), r.stdout + r.stderr)

print()
if FAILURES:
    print(f"CONTENT-PARITY BATTERY: {len(FAILURES)} FAIL: {', '.join(FAILURES)}")
    sys.exit(1)
print("CONTENT-PARITY BATTERY: ALL OK")
